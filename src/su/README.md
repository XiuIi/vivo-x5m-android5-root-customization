# su daemon and client

Minimal `su` implementation for the root channel.

- `su_client.c` -> `/system/bin/su`, `/system/xbin/su`
- `su_daemon.c` -> `/system/xbin/su_daemon`

The daemon listens on `/data/local/tmp/su.sock`, executes a shell with full
root capabilities, and returns output and exit code to the client.

## Security warning

The socket is world-accessible and there is no authorization prompt. Any local
app can obtain root. Use only on an isolated test device.

Build:

```bash
clang --target=armv7-linux-gnueabihf -O2 -ffreestanding -fno-builtin \
  -nostdlib -static -fno-stack-protector -fuse-ld=lld -Wl,-e,_start \
  -o su_daemon su_daemon.c
clang --target=armv7-linux-gnueabihf -O2 -ffreestanding -fno-builtin \
  -nostdlib -static -fno-stack-protector -fuse-ld=lld -Wl,-e,_start \
  -o su su_client.c
```

See `docs/06-su-daemon.md`.
