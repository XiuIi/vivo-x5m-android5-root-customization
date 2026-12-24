#!/usr/bin/env python3
"""
Patch a compressed ARM zImage inside an Android boot image.

IMPORTANT:
  Offsets and addresses passed on the command line are specific to one device
  and firmware version. The defaults below are only examples for the case
  firmware (vivo X5M / PD1401CL / Android 5.0.2 / PD1401CL_A_1.18.0).
  Always verify addresses against your own kernel.
"""

import argparse
import gzip
import hashlib
import shutil
import struct
import subprocess
import sys
import zlib


def read_boot_header(boot: bytes):
    if boot[:8] != b"ANDROID!":
        raise SystemExit("not an Android boot image")
    kernel_size = struct.unpack_from("<I", boot, 8)[0]
    ramdisk_size = struct.unpack_from("<I", boot, 16)[0]
    page_size = struct.unpack_from("<I", boot, 36)[0]
    if page_size == 0:
        raise SystemExit("invalid page size 0")
    return kernel_size, ramdisk_size, page_size


def main():
    parser = argparse.ArgumentParser(description="Patch kernel inside boot.img")
    parser.add_argument("--boot-in", required=True, help="input boot.img")
    parser.add_argument("--boot-out", required=True, help="output boot.img")
    parser.add_argument("--base", type=lambda x: int(x, 0), default=0xC0008000,
                        help="kernel virtual load base (default 0xc0008000)")
    parser.add_argument("--gzip-offset", type=lambda x: int(x, 0), default=0x3FF7,
                        help="offset of gzip stream in kernel.bin")
    parser.add_argument("--gzip-length", type=int, default=8318119,
                        help="length of original gzip stream")
    parser.add_argument("--uncompressed-size", type=int, default=20220248,
                        help="expected uncompressed size (optional sanity check, 0 to skip)")
    parser.add_argument("--patch", action="append", required=True,
                        metavar="VADDR:HEX",
                        help="patch in form 0xc09fc5b4:0000a0e31eff2fe1 (repeatable)")
    parser.add_argument("--verify-old", action="store_true",
                        help="require original bytes to match --old-hex")
    parser.add_argument("--old", action="append", default=[],
                        metavar="VADDR:HEX", help="expected original bytes")
    args = parser.parse_args()

    boot = bytearray(open(args.boot_in, "rb").read())
    kernel_size, ramdisk_size, page_size = read_boot_header(boot)

    kernel = bytes(boot[page_size:page_size + kernel_size])

    off = args.gzip_offset
    clen = args.gzip_length
    if off + clen > len(kernel):
        raise SystemExit("gzip range outside kernel")

    dec = zlib.decompressobj(31)
    raw = dec.decompress(kernel[off:off + clen]) + dec.flush()
    if not dec.eof:
        raise SystemExit("gzip stream did not finish inside declared range")

    # The payload region ends with a 4-byte little-endian uncompressed size
    # field. For a compact gzip stream it is the gzip trailer ISIZE; for a
    # shortened stream it is a separate field after zero padding.
    trailing = struct.unpack_from("<I", kernel, off + clen - 4)[0]
    if trailing != len(raw):
        raise SystemExit(
            f"trailing size field mismatch: {trailing} != {len(raw)}"
        )

    if args.uncompressed_size and len(raw) != args.uncompressed_size:
        raise SystemExit(
            f"uncompressed size mismatch: got {len(raw)}, "
            f"expected {args.uncompressed_size}"
        )

    print(f"uncompressed size: {len(raw)}")
    print(f"gzip trailer ISIZE: {struct.unpack_from('<I', kernel, off + clen - 4)[0]}")

    old_map = {}
    for item in args.old:
        addr, hexstr = item.split(":", 1)
        old_map[int(addr, 0)] = bytes.fromhex(hexstr)

    patched = bytearray(raw)
    for item in args.patch:
        addr, hexstr = item.split(":", 1)
        vaddr = int(addr, 0)
        data = bytes.fromhex(hexstr)
        pos = vaddr - args.base
        if pos < 0 or pos + len(data) > len(patched):
            raise SystemExit(f"patch address out of range: {hex(vaddr)}")
        old = bytes(patched[pos:pos + len(data)])
        if vaddr in old_map and old != old_map[vaddr]:
            raise SystemExit(
                f"old bytes mismatch at {hex(vaddr)}: got {old.hex()}, "
                f"expected {old_map[vaddr].hex()}"
            )
        print(f"patch {hex(vaddr)} offset {hex(pos)}: {old.hex()} -> {data.hex()}")
        patched[pos:pos + len(data)] = data

    if shutil.which("gzip"):
        newg = subprocess.run(
            ["gzip", "-9", "-n", "-c"],
            input=bytes(patched),
            stdout=subprocess.PIPE,
            check=True,
        ).stdout
    else:
        newg = gzip.compress(bytes(patched), compresslevel=9, mtime=0)
    if len(newg) > clen:
        raise SystemExit(
            f"new gzip is larger ({len(newg)}) than original ({clen}); "
            "cannot replace in place"
        )

    # Verify new gzip stream decompresses to patched bytes.
    check = zlib.decompressobj(31)
    out = check.decompress(newg) + check.flush()
    if out != bytes(patched):
        raise SystemExit("recompressed gzip verification failed")
    if len(newg) > clen - 4:
        raise SystemExit("new gzip stream is too long to leave the trailing size field")
    if struct.unpack_from("<I", newg, len(newg) - 4)[0] != len(patched):
        raise SystemExit("gzip trailer ISIZE mismatch")

    newk = bytearray(kernel)
    newk[off:off + len(newg)] = newg
    newk[off + len(newg):off + clen] = b"\x00" * (clen - len(newg))
    # Preserve the fixed 4-byte uncompressed size field at the end of the
    # payload region. Failing to restore this makes the kernel fail to boot.
    struct.pack_into("<I", newk, off + clen - 4, len(patched))

    isize = struct.unpack_from("<I", newk, off + clen - 4)[0]
    if isize != len(patched):
        raise SystemExit("zImage trailing size field was not preserved")

    boot[page_size:page_size + kernel_size] = newk

    ramdisk_off = page_size + ((kernel_size + page_size - 1) // page_size) * page_size
    ramdisk = bytes(boot[ramdisk_off:ramdisk_off + ramdisk_size])
    boot[576:596] = hashlib.sha1(bytes(newk) + ramdisk).digest()

    with open(args.boot_out, "wb") as f:
        f.write(boot)

    print(f"wrote {args.boot_out}")
    print(f"sha256: {hashlib.sha256(boot).hexdigest()}")


if __name__ == "__main__":
    main()
