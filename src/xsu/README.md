# xsu

Minimal root channel for the boot ramdisk.

- `xsu_client.c` -> `/sbin/xsu`
- `xsu_daemon.c` -> `/sbin/xsu_daemon` (started by `init.rc` as root)

The daemon polls a file-based request queue under `/data/local/tmp`
(`xsu_req`, `xsu_run`, `xsu_out`, `xsu_done`) and executes the command with
`/system/bin/sh` as root.

Build (ARMv7, static, no libc):

```bash
clang --target=armv7a-linux-gnueabi -march=armv7-a \
  -nostdlib -static -fno-pie -fno-stack-protector \
  -ffreestanding -fno-builtin -fuse-ld=lld -Wl,-e,_start \
  -o xsu_daemon xsu_daemon.c
clang --target=armv7a-linux-gnueabi -march=armv7-a \
  -nostdlib -static -fno-pie -fno-stack-protector \
  -ffreestanding -fno-builtin -fuse-ld=lld -Wl,-e,_start \
  -o xsu xsu_client.c
```

See `docs/04-root-boot-selinux.md`.
