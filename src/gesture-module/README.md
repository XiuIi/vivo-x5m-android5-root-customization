# SystemUI Gesture Module

Xposed module for Android 5 / API 21 (vivid case: vivo X5M SystemUI).

## Features

- Top-left 70% swipe down: original notification shade
- Top-right 30% swipe down: original control center expanded from top
- Bottom swipe up: running app list with per-app force stop and stop-all
- Left/right edge swipe in: back key
- Control center background blur removed

## Build

```bash
KEYSTORE=/path/to/debug.keystore KEY_ALIAS=androiddebugkey \
KEY_PASS=android STORE_PASS=android \
../scripts/build-gesture-module.sh
```

If `KEYSTORE` is omitted, the script outputs an unsigned aligned APK.

## Install

See `docs/11-xposed-gesture-module.md`.

## Notes

- Ported to 720x1280 portrait; landscape is not implemented.
- Hooks specific classes in vivo SystemUI (`UpSlideTransparentView`,
  `VivoUpSlideHelper`, `PhoneStatusBar`); other ROMs need different hooks.
