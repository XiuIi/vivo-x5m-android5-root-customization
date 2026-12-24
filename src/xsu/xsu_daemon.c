static long sc6(long n, long a, long b, long c, long d, long e, long f) {
    register long r7 asm("r7") = n; register long r0 asm("r0") = a;
    register long r1 asm("r1") = b; register long r2 asm("r2") = c;
    register long r3 asm("r3") = d; register long r4 asm("r4") = e;
    register long r5 asm("r5") = f;
    asm volatile("svc #0" : "+r"(r0) : "r"(r1),"r"(r2),"r"(r3),"r"(r4),"r"(r5),"r"(r7) : "memory");
    return r0;
}
static int slen(const char *s){ int n=0; while(s[n]) n++; return n; }
static long xopen(const char *p, long flags, long mode){ return sc6(5,(long)p,flags,mode,0,0,0); }
static long xread(long fd, void *b, long n){ return sc6(3,fd,(long)b,n,0,0,0); }
static long xwrite(long fd, const void *b, long n){ long off=0; while(off<n){ long w=sc6(4,fd,(long)b+off,n-off,0,0,0); if(w<=0) break; off+=w; } return off; }
static void sleepms(long ms){ long ts[2]; ts[0]=ms/1000; ts[1]=(ms%1000)*1000000L; sc6(162,(long)ts,0,0,0,0,0); }
static const char reqp[] = "/data/local/tmp/xsu_req";
static const char runp[] = "/data/local/tmp/xsu_run";
static const char outp[] = "/data/local/tmp/xsu_out";
static const char donep[] = "/data/local/tmp/xsu_done";
static const char tmpd[] = "/data/local/tmp";
static char buf[65536];
static char sh[] = "/system/bin/sh";
static char *shargv[3];
static char *envp[8];
void c_main(long *sp){
    (void)sp;
    sc6(15, (long)tmpd, 0777, 0,0,0,0);
    envp[0]="PATH=/sbin:/vendor/bin:/system/sbin:/system/bin:/system/xbin";
    envp[1]="HOME=/";
    envp[2]="USER=root";
    envp[3]="ANDROID_ROOT=/system";
    envp[4]="ANDROID_DATA=/data";
    envp[5]=0;
    shargv[0]=sh; shargv[1]=(char*)runp; shargv[2]=0;
    for(;;){
        long fd = xopen(reqp, 0, 0);
        if (fd < 0) { sleepms(20); continue; }
        long total = 0;
        for(;;){
            if (total >= 65000) break;
            long r = xread(fd, buf+total, 65000-total);
            if (r <= 0) break;
            total += r;
        }
        sc6(6, fd, 0,0,0,0,0);
        sc6(10, (long)reqp, 0,0,0,0,0);
        long rf = xopen(runp, 0x241, 0666); /* O_WRONLY|O_CREAT|O_TRUNC = 1|64|512 */
        if (rf >= 0) {
            xwrite(rf, buf, total);
            sc6(6, rf, 0,0,0,0,0);
            sc6(15, (long)runp, 0644, 0,0,0,0);
            long pid = sc6(2,0,0,0,0,0,0);
            if (pid == 0) {
                long of = xopen(outp, 0x241, 0666);
                long dn = xopen("/dev/null", 0, 0);
                if (dn >= 0) sc6(63, dn, 0,0,0,0,0);
                if (of >= 0) { sc6(63, of, 1,0,0,0,0); sc6(63, of, 2,0,0,0,0); }
                sc6(11, (long)sh, (long)shargv, (long)envp, 0,0,0);
                sc6(1, 127, 0,0,0,0,0);
            }
            /* wait for child */
            long st = 0;
            sc6(114, pid, (long)&st, 0, 0, 0, 0);
            sc6(6, 6,0,0,0,0,0); /* no-op */
            long df = xopen(donep, 0x241, 0666);
            if (df >= 0) { xwrite(df, "1", 1); sc6(6, df,0,0,0,0,0); }
            sc6(15, (long)outp, 0666, 0,0,0,0);
            sc6(15, (long)donep, 0666, 0,0,0,0);
            sc6(10, (long)runp, 0,0,0,0,0);
        }
        sleepms(20);
    }
}
__attribute__((naked)) void _start(void){ asm volatile("mov r0, sp\nbl c_main\nmov r7,#1\nsvc #0\n"); }
