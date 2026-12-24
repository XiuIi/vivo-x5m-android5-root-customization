#!/usr/bin/env bash
# Modify an ext4 system image without mounting it.
#
# Usage:
#   system-debugfs.sh replace <image> <local-file> <image-path>
#   system-debugfs.sh remove  <image> <image-path>
#   system-debugfs.sh check   <image>
#
# Example:
#   system-debugfs.sh replace system-work.img bootanimation.zip /media/bootanimation.zip
set -euo pipefail

cmd="${1:-}"
img="${2:-}"

usage() {
    echo "usage: $0 replace <image> <local-file> <image-path>" >&2
    echo "       $0 remove  <image> <image-path>" >&2
    echo "       $0 check   <image>" >&2
    exit 2
}

[ -n "$cmd" ] && [ -n "$img" ] || usage
[ -f "$img" ] || { echo "image not found: $img" >&2; exit 1; }

case "$cmd" in
    replace)
        src="${3:-}"; dst="${4:-}"
        [ -n "$src" ] && [ -n "$dst" ] || usage
        [ -f "$src" ] || { echo "source not found: $src" >&2; exit 1; }
        debugfs -w -R "rm $dst" "$img" 2>/dev/null || true
        debugfs -w -R "write $src $dst" "$img"
        ;;
    remove)
        dst="${3:-}"
        [ -n "$dst" ] || usage
        debugfs -w -R "rm $dst" "$img"
        ;;
    check)
        e2fsck -fn "$img"
        ;;
    *)
        usage
        ;;
esac

e2fsck -fn "$img"
