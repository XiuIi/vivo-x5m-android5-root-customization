# Disclaimer

This repository documents and provides scripts and source code for modifying
legacy Android devices. It is intended **only for devices you own** and are
allowed to debug and modify.

## Risks

- Unlocking a bootloader, flashing boot/system partitions, or changing system
  settings can **void warranties, erase data, or brick the device**.
- Kernel patch offsets, boot image layouts, partition names, SELinux policy
  changes, and vendor commands in this repository are **specific to the case
  device and firmware version**. Do not copy offsets or binary patches to other
  models or firmware versions.
- The `su` implementation in this repository opens a root socket without a
  user-facing authorization prompt. Anyone with local code execution on the
  device can obtain root. **Use it only on an isolated test device.**
- Modifying system UI, framework, account databases, or lock screen data may
  cause boot loops or data loss if something goes wrong.

## What this repository does not provide

- No vendor firmware packages, full system images, or partition dumps
- No third-party APK binaries (Magisk, Xposed, AdAway, etc.)
- No tools or instructions for bypassing paid services, online accounts, or
  vendor server-side restrictions
- No personal data, screenshots, device identifiers, or credentials

## Your responsibility

1. Back up `boot`, `system`, and `data` before making changes.
2. Keep a known-good stock image and know how to enter fastboot.
3. Verify commands and partition names for your own device and firmware.
4. Comply with the laws and warranty terms that apply to you.

The authors and contributors accept no liability for damage, data loss, or
legal issues resulting from use of this repository.
