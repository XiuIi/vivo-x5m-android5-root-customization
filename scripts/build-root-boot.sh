#!/usr/bin/env bash
# Build a root boot image from a stock boot image.
#
# Required tools (not shipped in this repo):
#   magiskboot, magiskpolicy  (from Magisk release)
#
# Usage:
#   build-root-boot.sh <boot-stock.img> <sepolicy> <init.rc> \
#                      <xsu> <xsu_daemon> <boot-root.img>
set -euo pipefail

if [ "$#" -ne 6 ]; then
    echo "usage: $0 <boot-stock.img> <sepolicy> <init.rc> <xsu> <xsu_daemon> <boot-root.img>" >&2
    exit 2
fi

BOOT_IN="$1"
SEPOLICY_IN="$2"
INITRC_IN="$3"
XSU_BIN="$4"
XSU_DAEMON_BIN="$5"
BOOT_OUT="$6"

command -v magiskboot >/dev/null || { echo "magiskboot not found" >&2; exit 1; }
command -v magiskpolicy >/dev/null || { echo "magiskpolicy not found" >&2; exit 1; }

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
cp "$BOOT_IN" "$WORK/boot.img"

# 1. Patch sepolicy: allow init to run permissive.
magiskpolicy --load "$SEPOLICY_IN" --save "$WORK/sepolicy.new" 'permissive init'

# 2. Patch init.rc: add setenforce 0 and xsu service.
python3 - "$INITRC_IN" "$WORK/init.rc.new" <<'PY'
import sys
src, dst = sys.argv[1], sys.argv[2]
s = open(src).read()
lines = [l for l in s.splitlines() if 'selinux.reload_policy' not in l]
s = '\n'.join(lines) + '\n'
old = "    setcon u:r:init:s0\n"
if old in s and 'setenforce 0' not in s:
    s = s.replace(old, old + "    setenforce 0\n", 1)
if 'service xsu_daemon' not in s:
    s += '\nservice xsu_daemon /sbin/xsu_daemon\n    user root\n'
if 'start xsu_daemon' not in s:
    if 'on boot\n' in s:
        s = s.replace('on boot\n', 'on boot\n    start xsu_daemon\n', 1)
    else:
        s += '\non boot\n    start xsu_daemon\n'
open(dst, 'w').write(s)
PY

# 3. Unpack ramdisk and replace/add files.
(
    cd "$WORK"
    magiskboot --unpack boot.img >/dev/null
    cp "$XSU_BIN" xsu.bin
    cp "$XSU_DAEMON_BIN" xsu_daemon.bin
    magiskboot --cpio ramdisk.cpio \
        'rm init.rc' 'add 750 init.rc init.rc.new' \
        'rm sepolicy' 'add 644 sepolicy sepolicy.new' \
        'rm sbin/xsu' 'add 755 sbin/xsu xsu.bin' \
        'rm sbin/xsu_daemon' 'add 755 sbin/xsu_daemon xsu_daemon.bin'

    # magiskboot may keep /sbin non-executable; force mode 0755 on sbin entry.
    python3 - <<'PY'
data = bytearray(open('ramdisk.cpio', 'rb').read())
i = 0
while i + 110 <= len(data):
    if data[i:i+6] not in (b'070701', b'070702'):
        break
    mode = int(data[i+14:i+22], 16)
    filesize = int(data[i+54:i+62], 16)
    namesize = int(data[i+94:i+102], 16)
    name = bytes(data[i+110:i+110+namesize-1]).decode('latin1')
    if name == 'sbin':
        data[i+14:i+22] = ('%08x' % ((mode & ~0o077) | 0o755)).encode()
    nameoff = i + 110 + namesize
    i = ((nameoff + 3) // 4 * 4 + filesize + 3) // 4 * 4
    if name == 'TRAILER!!!':
        break
open('ramdisk.cpio', 'wb').write(data)
PY

    magiskboot --repack boot.img
    cp new-boot.img "$BOOT_OUT"
)

echo "wrote $BOOT_OUT"
sha256sum "$BOOT_OUT"
