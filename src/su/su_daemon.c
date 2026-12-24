/* Minimal root su daemon for vivo X5M (ARMv7 static, no libc) */
static long sc6(long n, long a, long b, long c, long d, long e, long f) {
    register long r7 asm("r7") = n;
    register long r0 asm("r0") = a;
    register long r1 asm("r1") = b;
    register long r2 asm("r2") = c;
    register long r3 asm("r3") = d;
    register long r4 asm("r4") = e;
    register long r5 asm("r5") = f;
    asm volatile("svc #0" : "+r"(r0) : "r"(r1), "r"(r2), "r"(r3), "r"(r4), "r"(r5), "r"(r7) : "memory");
    return r0;
}
static int slen(const char *s){ int n=0; while(s[n]) n++; return n; }
static void cpyn(char *d, const char *s, int n){ int i=0; for(;i<n && s[i];i++) d[i]=s[i]; d[i]=0; }
static long wstr(int fd, const char *s){ long n=slen(s), off=0; while(off<n){ long w=sc6(4,fd,(long)s+off,n-off,0,0,0); if(w<=0) break; off+=w;} return off; }
static void logmsg(const char *s){ long fd=sc6(5,(long)"/data/local/tmp/su_daemon.log",0x241,0644,0,0,0); if(fd>=0){ wstr(fd,s); wstr(fd,"\n"); sc6(6,fd,0,0,0,0,0);} }

#define SOCK_PATH "/data/local/tmp/su.sock"
#define MAGIC 0x31535553u
struct sockaddr_un { unsigned short sun_family; char sun_path[108]; };

static int read_full(int fd, char *buf, int len){
    int got=0;
    while(got<len){ long r=sc6(3,fd,(long)buf+got,len-got,0,0,0); if(r<=0) return -1; got+=(int)r; }
    return got;
}
static unsigned int get32(const unsigned char *p){ return (unsigned)p[0] | ((unsigned)p[1]<<8) | ((unsigned)p[2]<<16) | ((unsigned)p[3]<<24); }
static void put32(unsigned char *p, unsigned int v){ p[0]=v&0xff; p[1]=(v>>8)&0xff; p[2]=(v>>16)&0xff; p[3]=(v>>24)&0xff; }
static void u32_to_dec(unsigned int v, char *out){ char t[12]; int i=0; if(!v){out[0]='0';out[1]=0;return;} while(v){ t[i++]='0'+(v%10); v/=10;} int j=0; while(i) out[j++]=t[--i]; out[j]=0; }
static long write_all(int fd, const char *buf, int len){ int off=0; while(off<len){ long w=sc6(4,fd,(long)buf+off,len-off,0,0,0); if(w<=0) return -1; off+=(int)w;} return off; }

static char shell_buf[256];
static char cmd_buf[2048];
static char env_buf[16384];
static char *argv_buf[8];

static void handle_conn(int conn){
    unsigned char hdr[24];
    if(read_full(conn,(char*)hdr,24)<0){ sc6(6,conn,0,0,0,0,0); sc6(1,0,0,0,0,0,0); }
    if(get32(hdr)!=MAGIC){ sc6(6,conn,0,0,0,0,0); sc6(1,1,0,0,0,0,0); }
    unsigned int token=get32(hdr+4), mode=get32(hdr+8), sl=get32(hdr+12), cl=get32(hdr+16), el=get32(hdr+20);
    if(sl>=sizeof(shell_buf)) sl=sizeof(shell_buf)-1;
    if(cl>=sizeof(cmd_buf)) cl=sizeof(cmd_buf)-1;
    if(el>=sizeof(env_buf)) el=sizeof(env_buf)-1;
    if(read_full(conn,shell_buf,(int)sl)<0){ sc6(6,conn,0,0,0,0,0); sc6(1,2,0,0,0,0,0); }
    shell_buf[sl]=0;
    if(read_full(conn,cmd_buf,(int)cl)<0){ sc6(6,conn,0,0,0,0,0); sc6(1,3,0,0,0,0,0); }
    cmd_buf[cl]=0;
    if(read_full(conn,env_buf,(int)el)<0){ sc6(6,conn,0,0,0,0,0); sc6(1,4,0,0,0,0,0); }
    env_buf[el]=0;
    if(shell_buf[0]!='/' ) cpyn(shell_buf,"/system/bin/sh",sizeof(shell_buf));

    /* build envp */
    static char *envp[64];
    int ne=0;
    if(el>0){
        int off=0;
        while(off<el && ne<63){
            envp[ne++]=(char*)(env_buf+off);
            while(off<el && env_buf[off]) off++;
            if(off>=el) break;
            off++;
        }
    }
    if(ne==0){
        envp[0]="PATH=/sbin:/vendor/bin:/system/sbin:/system/bin:/system/xbin";
        envp[1]="HOME=/";
        envp[2]="USER=root";
        envp[3]="ANDROID_ROOT=/system";
        envp[4]="ANDROID_DATA=/data";
        ne=5;
    }
    envp[ne]=0;

    long pid=sc6(2,0,0,0,0,0,0); /* fork */
    if(pid==0){
        /* child: run shell with socket as stdio */
        sc6(63,conn,0,0,0,0,0);
        sc6(63,conn,1,0,0,0,0);
        sc6(63,conn,2,0,0,0,0);
        if(conn>2) sc6(6,conn,0,0,0,0,0);
        if(mode==1){
            argv_buf[0]=shell_buf;
            argv_buf[1]=(char*)"-c";
            argv_buf[2]=cmd_buf;
            argv_buf[3]=0;
        } else {
            argv_buf[0]=shell_buf;
            argv_buf[1]=0;
        }
        sc6(11,(long)shell_buf,(long)argv_buf,(long)envp,0,0,0);
        wstr(2,"su_daemon: exec shell failed\n");
        sc6(1,127,0,0,0,0,0);
    }
    /* worker parent */
    sc6(6,conn,0,0,0,0,0);
    long st=0;
    sc6(114,pid,(long)&st,0,0,0,0); /* wait4 */
    int code=0;
    if(st>=0){
        int lo=(int)(st & 0xffff);
        if((lo & 0x7f)==0) code=(lo>>8)&0xff;
        else code=128+(lo & 0x7f);
    } else code=1;
    char path[80]; cpyn(path,"/data/local/tmp/su_status.",sizeof(path));
    char num[16]; u32_to_dec(token,num); 
    int plen=slen(path); for(int i=0; num[i] && plen<79; i++) path[plen++]=num[i]; path[plen]=0;
    long fd=sc6(5,(long)path,0x241,0666,0,0,0);
    if(fd>=0){ unsigned char sb[4]; put32(sb,(unsigned)code); write_all(fd,(char*)sb,4); sc6(6,fd,0,0,0,0,0); sc6(15,(long)path,0666,0,0,0,0); }
    sc6(1,0,0,0,0,0,0);
}

void c_main(long *sp){
    (void)sp;
    /* daemonize */
    long p=sc6(2,0,0,0,0,0,0);
    if(p>0) sc6(1,0,0,0,0,0,0);
    sc6(66,0,0,0,0,0,0); /* setsid */
    p=sc6(2,0,0,0,0,0,0);
    if(p>0) sc6(1,0,0,0,0,0,0);
    /* redirect stdio to /dev/null */
    long dn=sc6(5,(long)"/dev/null",2,0,0,0,0);
    if(dn>=0){ sc6(63,dn,0,0,0,0,0); sc6(63,dn,1,0,0,0,0); sc6(63,dn,2,0,0,0,0); if(dn>2) sc6(6,dn,0,0,0,0,0); }

    long s=sc6(281,1,1,0,0,0,0); /* AF_UNIX, SOCK_STREAM */
    if(s<0) sc6(1,1,0,0,0,0,0);
    struct sockaddr_un sa;
    for(unsigned i=0;i<sizeof(sa);i++) ((char*)&sa)[i]=0;
    sa.sun_family=1;
    cpyn(sa.sun_path, SOCK_PATH, sizeof(sa.sun_path));
    int alen=2+slen(SOCK_PATH)+1;
    long r=sc6(282,s,(long)&sa,alen,0,0,0);
    if(r<0){
        long c=sc6(281,1,1,0,0,0,0);
        long cr=(c>=0)?sc6(283,c,(long)&sa,alen,0,0,0):-1;
        if(c>=0) sc6(6,c,0,0,0,0,0);
        if(cr==0){ sc6(6,s,0,0,0,0,0); sc6(1,0,0,0,0,0,0); }
        sc6(10,(long)SOCK_PATH,0,0,0,0,0);
        r=sc6(282,s,(long)&sa,alen,0,0,0);
        if(r<0){ logmsg("bind failed"); sc6(1,2,0,0,0,0,0); }
    }
    sc6(15,(long)SOCK_PATH,0666,0,0,0,0); /* chmod */
    if(sc6(284,s,16,0,0,0,0)<0){ logmsg("listen failed"); sc6(1,3,0,0,0,0,0); }
    logmsg("su_daemon started");
    for(;;){
        long c=sc6(285,s,0,0,0,0,0);
        if(c<0){ continue; }
        long w=sc6(2,0,0,0,0,0,0);
        if(w==0){ sc6(6,s,0,0,0,0,0); handle_conn((int)c); sc6(1,0,0,0,0,0,0); }
        sc6(6,c,0,0,0,0,0);
        while(1){ long st=0; long pp=sc6(114,-1,(long)&st,1,0,0,0); if(pp<=0) break; }
    }
}
__attribute__((naked)) void _start(void) {
    asm volatile("mov r0, sp\nbl c_main\nmov r7,#1\nsvc #0\n");
}
