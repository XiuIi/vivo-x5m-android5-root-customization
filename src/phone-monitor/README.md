# Phone Monitor

Standalone Android 5 (API 21) status monitor, no root or Xposed required.

## Features

- CPU usage, per-core bars, frequencies, load, thermal
- Memory usage and 60s graph
- Network speed and 60s graph
- Battery level, status, temperature, voltage
- Internal storage usage
- Uptime

## Build

```bash
KEYSTORE=/path/to/debug.keystore KEY_ALIAS=androiddebugkey \
KEY_PASS=android STORE_PASS=android \
../scripts/build-phone-monitor.sh
```

If `KEYSTORE` is omitted, the script outputs an unsigned aligned APK.

## Notes

If Xposed is installed on the device and its `dex2oat` breaks dexopt, see
`docs/12-phone-monitor.md` for the temporary stock `dex2oat` workaround.
