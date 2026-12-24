#!/usr/bin/env python3
"""
Send a raw fastboot command to a device over USB.

Usage:
    python3 fastboot_raw.py "vivo_bsp unlock_vivo"

Requires libusb-1.0 on Linux.
"""

import ctypes
import sys
import time

VID = 0x18D1
PID = 0xD00D

lib = ctypes.CDLL("libusb-1.0.so.0")

lib.libusb_init.argtypes = [ctypes.c_void_p]
lib.libusb_open_device_with_vid_pid.argtypes = [
    ctypes.c_void_p,
    ctypes.c_uint16,
    ctypes.c_uint16,
]
lib.libusb_open_device_with_vid_pid.restype = ctypes.c_void_p
lib.libusb_claim_interface.argtypes = [ctypes.c_void_p, ctypes.c_int]
lib.libusb_detach_kernel_driver.argtypes = [ctypes.c_void_p, ctypes.c_int]
lib.libusb_bulk_transfer.argtypes = [
    ctypes.c_void_p,
    ctypes.c_ubyte,
    ctypes.c_void_p,
    ctypes.c_int,
    ctypes.POINTER(ctypes.c_int),
    ctypes.c_uint,
]
lib.libusb_bulk_transfer.restype = ctypes.c_int
lib.libusb_close.argtypes = [ctypes.c_void_p]


def main():
    if len(sys.argv) != 2:
        print("usage: fastboot_raw.py <command>")
        sys.exit(2)

    cmd = sys.argv[1]

    lib.libusb_init(None)
    handle = lib.libusb_open_device_with_vid_pid(None, VID, PID)
    if not handle:
        print("fastboot device not found")
        sys.exit(1)

    lib.libusb_detach_kernel_driver(handle, 0)

    if lib.libusb_claim_interface(handle, 0) < 0:
        print("claim interface failed")
        lib.libusb_close(handle)
        sys.exit(1)

    payload = (cmd + "\n").encode()
    buf = ctypes.create_string_buffer(payload, len(payload))
    transferred = ctypes.c_int(0)

    rc = lib.libusb_bulk_transfer(
        handle,
        0x01,
        buf,
        len(payload),
        ctypes.byref(transferred),
        3000,
    )
    print(f">>> {cmd} (out rc={rc}, bytes={transferred.value})")

    time.sleep(0.2)

    try:
        resp = ctypes.create_string_buffer(512)
        n = ctypes.c_int(0)
        rc = lib.libusb_bulk_transfer(
            handle,
            0x81,
            resp,
            512,
            ctypes.byref(n),
            3000,
        )
        if rc >= 0 and n.value > 0:
            print("<<<", resp.raw[: n.value].decode(errors="replace").strip())
        else:
            print(f"<<< no response (rc={rc})")
    finally:
        lib.libusb_close(handle)


if __name__ == "__main__":
    main()
