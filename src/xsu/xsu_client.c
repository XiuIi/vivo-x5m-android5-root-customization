static long sc6(long n, long a, long b, long c, long d, long e, long f) {
    register long r7 asm("r7") = n; register long r0 asm("r0") = a;
    register long r1 asm("r1") = b; register long r2 asm("r2") = c;
    register long r3 asm("r3") = d; register long r4 asm("r4") = e;
    register long r5 asm("r5") = f;
    asm volatile("svc #0" : "+r"(r0) : "r"(r1),"r"(r2),"r"(r3),"r"(r4),"r"(r5),"r"(r7) : "memory");
    return r0;
}
static int slen(const char *s){ int n=0; while(s[n]) n++; return n; }
static int seq(const char *a, const char *b){ while(*a && *a==*b){a++;b++;} return *a==*b; }
static long xopen(const char *p, long flags, long mode){ return sc6(5,(long)p,flags,mode,0,0,0); }
static long xread(long fd, void *b, long n){ return sc6(3,fd,(long)b,n,0,0,0); }
static long xwrite(long fd, const void *b, long n){ long off=0; while(off<n){ long w=sc6(4,fd,(long)b+off,n-off,0,0,0); if(w<=0) break; off+=w; } return off; }
static void sleepms(long ms){ long ts[2]; ts[0]=ms/1000; ts[1]=(ms%1000)*1000000L; sc6(162,(long)ts,0,0,0,0,0); }
static const char tmpbase[] = "/data/local/tmp/xsu_tmp.";
static const char reqp[] = "/data/local/tmp/xsu_req";
static const char outp[] = "/data/local/tmp/xsu_out";
static const char donep[] = "/data/local/tmp/xsu_done";
static char tmpp[64];
static char buf[4096];
void c_main(long *sp){
    long argc = sp[0]; char **argv = (char **)&sp[1];
    if (argc > 1 && (seq(argv[1], "-v") || seq(argv[1], "-V") || seq(argv[1], "--version") || seq(argv[1], "-h") || seq(argv[1], "--help"))) {
        const char *m = "custom-su 1.0 (xsu)\n"; xwrite(1, m, slen(m)); sc6(1,0,0,0,0,0,0);
    }
    const char *cmd = 0;
    for (long i=1;i+1<argc;i++) if (seq(argv[i], "-c")) { cmd = argv[i+1]; break; }
    if (!cmd && argc > 1) cmd = argv[1];
    if (!cmd) { const char *m = "usage: xsu -c command\n"; xwrite(2,m,slen(m)); sc6(1,2,0,0,0,0,0); }
    /* build tmp path with pid */
    long pid = sc6(20,0,0,0,0,0,0);
    int n = slen(tmpbase); for(int i=0;i<n;i++) tmpp[i]=tmpbase[i];
    for(int b=12;b>=0;b-=4){ int d=(int)((pid>>b)&15); tmpp[n++]=(char)(d<10?'0'+d:'a'+d-10); }
    tmpp[n]=0;
    long fd = xopen(tmpp, 0x241, 0666); /* trunc create write */
    if (fd < 0) { const char *m="xsu: cannot write request\n"; xwrite(2,m,slen(m)); sc6(1,3,0,0,0,0,0); }
    long clen = slen(cmd);
    xwrite(fd, cmd, clen);
    sc6(6, fd,0,0,0,0,0);
    sc6(15, (long)tmpp, 0666, 0,0,0,0);
    sc6(10, (long)donep, 0,0,0,0,0);
    sc6(10, (long)outp, 0,0,0,0,0);
    sc6(38, (long)tmpp, (long)reqp, 0,0,0,0);
    for (int t=0; t<3000; t++) {
        long d = xopen(donep, 0, 0);
        if (d >= 0) { sc6(6, d,0,0,0,0,0); break; }
        sleepms(10);
    }
    long of = xopen(outp, 0, 0);
    if (of >= 0) {
        for(;;){ long r=xread(of, buf, sizeof(buf)); if(r<=0) break; xwrite(1, buf, r); }
        sc6(6, of,0,0,0,0,0);
    } else {
        const char *m="xsu: timeout\n"; xwrite(2,m,slen(m)); sc6(1,4,0,0,0,0,0);
    }
    sc6(10, (long)donep,0,0,0,0,0);
    sc6(10, (long)outp,0,0,0,0,0);
    sc6(1,0,0,0,0,0,0);
}
__attribute__((naked)) void _start(void){ asm volatile("mov r0, sp\nbl c_main\nmov r7,#1\nsvc #0\n"); }
