/* Minimal su client for vivo X5M: talks to root su_daemon over unix socket */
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
static int seq(const char *a, const char *b){ while(*a && *a==*b){a++;b++;} return *a==*b; }
static int ends(const char *s, const char *p){ int ls=slen(s), lp=slen(p); if(ls<lp) return 0; return seq(s+ls-lp,p); }
static void wstr(int fd, const char *s){ long n=slen(s); long off=0; while(off<n){ long w=sc6(4,fd,(long)s+off,n-off,0,0,0); if(w<=0) break; off+=w; } }
static void sleepms(long ms){ long ts[2]; ts[0]=ms/1000; ts[1]=(ms%1000)*1000000L; sc6(162,(long)ts,0,0,0,0,0); }
static void exitv(int code){ sc6(1,code,0,0,0,0,0); }
static void cpyn(char *d, const char *s, int max){ int i=0; for(; i<max-1 && s[i]; i++) d[i]=s[i]; d[i]=0; }
static void put32(unsigned char *p, unsigned int v){ p[0]=v&0xff; p[1]=(v>>8)&0xff; p[2]=(v>>16)&0xff; p[3]=(v>>24)&0xff; }
static void u32dec(unsigned int v, char *out){ char t[12]; int i=0; if(!v){out[0]='0';out[1]=0;return;} while(v){t[i++]='0'+(v%10);v/=10;} int j=0; while(i) out[j++]=t[--i]; out[j]=0; }
static long write_all(int fd, const char *buf, int len){ int off=0; while(off<len){ long w=sc6(4,fd,(long)buf+off,len-off,0,0,0); if(w<=0) return -1; off+=(int)w;} return off; }
static int read_full(int fd, char *buf, int len){ int got=0; while(got<len){ long r=sc6(3,fd,(long)buf+got,len-got,0,0,0); if(r<=0) return -1; got+=(int)r;} return got; }

#define SOCK_PATH "/data/local/tmp/su.sock"
#define MAGIC 0x31535553u
struct sockaddr_un { unsigned short sun_family; char sun_path[108]; };

static char *static_env[] = {
    "PATH=/sbin:/vendor/bin:/system/sbin:/system/bin:/system/xbin",
    "HOME=/", "USER=root", "ANDROID_ROOT=/system", "ANDROID_DATA=/data", 0
};

static long try_connect(struct sockaddr_un *sa, int alen){
    long s=sc6(281,1,1,0,0,0,0);
    if(s<0) return -1;
    if(sc6(283,s,(long)sa,alen,0,0,0)==0) return s;
    sc6(6,s,0,0,0,0,0);
    return -1;
}
static long start_daemon(struct sockaddr_un *sa, int alen, char **envp){
    long pid=sc6(2,0,0,0,0,0,0);
    if(pid==0){
        char *av[4];
        av[0]=(char*)"xsu";
        av[1]=(char*)"-c";
        av[2]=(char*)"/system/xbin/su_daemon -d";
        av[3]=0;
        sc6(11,(long)"/sbin/xsu",(long)av,(long)(envp?envp:static_env),0,0,0);
        exitv(127);
    }
    if(pid>0){ long st=0; sc6(114,pid,(long)&st,0,0,0,0); }
    for(int i=0;i<100;i++){
        long s=try_connect(sa,alen);
        if(s>=0) return s;
        sleepms(20);
    }
    return -1;
}

void c_main(long *sp){
    long argc=sp[0];
    char **argv=(char **)&sp[1];
    char **envp=(char **)&sp[1+argc+1];

    char *shell=(char*)"/system/bin/sh";
    char *cmd=0;
    char *pos[64]; int np=0;
    int login=0;
    for(long i=1;i<argc;i++){
        char *a=argv[i];
        if(seq(a,"-v")||seq(a,"--version")){ wstr(1,"1.0:SU\n"); exitv(0); }
        if(seq(a,"-V")){ wstr(1,"1\n"); exitv(0); }
        if(seq(a,"-h")||seq(a,"--help")){ wstr(1,"usage: su [options] [user [command]]\n"); exitv(0); }
        if(seq(a,"-c")){ if(i+1<argc) cmd=argv[++i]; else cmd=(char*)""; continue; }
        if(seq(a,"-s")||seq(a,"--shell")){ if(i+1<argc) shell=argv[++i]; continue; }
        if(seq(a,"-l")||seq(a,"--login")||seq(a,"-")){ login=1; continue; }
        if(seq(a,"-m")||seq(a,"-p")||seq(a,"--preserve-environment")||seq(a,"--mount-master")) continue;
        if(seq(a,"--")) continue;
        if(a[0]=='-' && a[1]!=0) continue;
        if(seq(a,"root")||seq(a,"0")) continue;
        if(np<63) pos[np++]=a;
    }
    (void)login;
    char shellbuf[256], cmdbuf[2048];
    cpyn(shellbuf, shell, sizeof(shellbuf));
    if(shellbuf[0]!='/') cpyn(shellbuf,"/system/bin/sh",sizeof(shellbuf));
    int mode=0; /* 0=shell, 1=command */
    int clen=0;
    if(cmd){
        mode=1; cpyn(cmdbuf, cmd, sizeof(cmdbuf)); clen=slen(cmdbuf);
    } else if(np>0){
        if(seq(pos[0],"sh")||ends(pos[0],"/sh")){
            if(pos[0][0]=='/') cpyn(shellbuf,pos[0],sizeof(shellbuf));
            if(np>=3 && seq(pos[1],"-c")){ mode=1; cpyn(cmdbuf,pos[2],sizeof(cmdbuf)); clen=slen(cmdbuf); }
        } else if(pos[0][0]=='/'){
            cpyn(shellbuf,pos[0],sizeof(shellbuf));
        } else {
            mode=1; int n=0;
            for(int k=0;k<np;k++){
                int l=slen(pos[k]);
                if(n+l+2>= (int)sizeof(cmdbuf)) break;
                if(k) cmdbuf[n++]=' ';
                for(int j=0;j<l;j++) cmdbuf[n++]=pos[k][j];
            }
            cmdbuf[n]=0; clen=n;
        }
    }
    int slen_s=slen(shellbuf);

    /* build env block */
    static char envblk[16000];
    int elen=0;
    if(envp){
        for(int i=0; envp[i]; i++){
            int l=slen(envp[i]);
            if(elen+l+1 >= (int)sizeof(envblk)){ elen=0; break; }
            for(int j=0;j<l;j++) envblk[elen++]=envp[i][j];
            envblk[elen++]=0;
        }
    }
    if(elen<0) elen=0;

    long token=sc6(20,0,0,0,0,0,0); /* getpid */
    char statuspath[80];
    cpyn(statuspath,"/data/local/tmp/su_status.",sizeof(statuspath));
    int splen=slen(statuspath); char num[16]; u32dec((unsigned)token,num);
    for(int i=0; num[i] && splen<(int)sizeof(statuspath)-1; i++) statuspath[splen++]=num[i];
    statuspath[splen]=0;
    sc6(10,(long)statuspath,0,0,0,0,0);

    struct sockaddr_un sa;
    for(unsigned i=0;i<sizeof(sa);i++) ((char*)&sa)[i]=0;
    sa.sun_family=1;
    cpyn(sa.sun_path, SOCK_PATH, sizeof(sa.sun_path));
    int alen=2+slen(SOCK_PATH)+1;

    long sock=try_connect(&sa,alen);
    if(sock<0) sock=start_daemon(&sa,alen,envp);
    if(sock<0){ wstr(2,"su: daemon unavailable\n"); exitv(1); }

    unsigned char hdr[24];
    put32(hdr,MAGIC); put32(hdr+4,(unsigned)token); put32(hdr+8,(unsigned)mode);
    put32(hdr+12,(unsigned)slen_s); put32(hdr+16,(unsigned)clen); put32(hdr+20,(unsigned)elen);
    if(write_all(sock,(char*)hdr,24)<0 || write_all(sock,shellbuf,slen_s)<0 ||
       (clen>0 && write_all(sock,cmdbuf,clen)<0) || (elen>0 && write_all(sock,envblk,elen)<0)){
        wstr(2,"su: request failed\n"); exitv(1);
    }

    char buf[4096];
    long cp=sc6(2,0,0,0,0,0,0);
    if(cp==0){
        for(;;){
            long r=sc6(3,0,(long)buf,sizeof(buf),0,0,0);
            if(r<=0) break;
            if(write_all(sock,buf,(int)r)<0) break;
        }
        sc6(293,sock,1,0,0,0,0); /* shutdown SHUT_WR */
        exitv(0);
    }
    for(;;){
        long r=sc6(3,sock,(long)buf,sizeof(buf),0,0,0);
        if(r<=0) break;
        if(write_all(1,buf,(int)r)<0) break;
    }
    if(cp>0) sc6(37,cp,9,0,0,0,0); /* kill stdin relay */
    sc6(6,sock,0,0,0,0,0);
    if(cp>0){ long stt=0; sc6(114,cp,(long)&stt,1,0,0,0); }

    int code=0;
    for(int i=0;i<100;i++){
        long fd=sc6(5,(long)statuspath,0,0,0,0,0);
        if(fd>=0){
            unsigned char sb[4];
            long r=sc6(3,fd,(long)sb,4,0,0,0);
            sc6(6,fd,0,0,0,0,0);
            sc6(10,(long)statuspath,0,0,0,0,0);
            if(r==4){ code=(int)(sb[0]|(sb[1]<<8)); break; }
        }
        sleepms(20);
    }
    exitv(code & 0xff);
}
__attribute__((naked)) void _start(void){
    asm volatile("mov r0, sp\nbl c_main\nmov r7,#1\nsvc #0\n");
}
