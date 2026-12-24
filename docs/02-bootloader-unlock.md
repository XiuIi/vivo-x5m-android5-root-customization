# Bootloader 解锁

本文记录旧款 vivo 设备（案例：vivo X5M / PD1401CL / Android 5.0.2）通过 fastboot 厂商命令解锁 Bootloader 的做法、验证方式和失败经验。

> 仅用于你本人拥有、允许调试的测试设备。解锁可能清空数据、失去保修或导致无法开机，操作前请先备份。

## 适用范围

- 案例设备：vivo X5M（PD1401CL），Android 5.0.2，ARMv7
- 关键前提：bootloader（`aboot` / `emmc_appsboot.mbn`）内置 `vivo_bsp unlock_vivo` 命令
- 其他 vivo 机型、其他固件版本不一定支持同一条命令，请先用下文的探测方式确认，不要直接照搬

## 前置条件

1. 手机能正常开机，已开启「开发者选项 → USB 调试」，并已在手机上允许本机调试授权
2. Linux 能识别设备：
   ```bash
   lsusb
   adb devices -l
   ```
3. 已安装 `adb`、`fastboot`（Android SDK Platform Tools）
4. 当前用户对 USB 设备节点有读写权限（必要时配置 udev 规则）
5. 备份照片、联系人等个人数据

## 步骤 1：进入 fastboot

```bash
adb reboot bootloader
sleep 4
fastboot devices
```

看到设备序列号后继续。

如果 adb 不可用，可以用按键进入：

- 关机后按住「音量下 + 电源键」，出现 fastboot 界面后松开
- 或关机后只按住「音量上」再插入 USB 线

## 步骤 2：查询当前解锁状态

```bash
fastboot oem device-info
```

解锁前输出里的状态通常为锁定；解锁后应看到：

```text
(bootloader) 	Device unlocked: true
(bootloader) 	Device tampered: false
```

> 不要使用 `fastboot getvar unlocked` 判断解锁状态。该旧 bootloader 不支持这个变量，只会返回空值，容易误判。

## 步骤 3：发送 vivo 解锁命令

标准 `fastboot` CLI 只会把 `oem`、`flashing` 等前缀的命令发送给 bootloader，无法直接发送 `vivo_bsp unlock_vivo` 这条不带 `oem` 前缀的厂商命令。需要用一个原始 fastboot 客户端，直接往 USB bulk 端点写命令文本。

### 3.1 保存原始 fastboot 脚本

保存为 `scripts/fastboot_raw.py`：

```python
#!/usr/bin/env python3
"""
Send a raw fastboot command to a device over USB.

Usage:
    python3 fastboot_raw.py "vivo_bsp unlock_vivo"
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
```

依赖：

- Linux + `libusb-1.0`
- Python 3

### 3.2 执行解锁

确保手机处于 fastboot 模式：

```bash
fastboot devices
python3 scripts/fastboot_raw.py "vivo_bsp unlock_vivo"
```

预期返回：

```text
OKAY rebooting bootloader
```

设备随后会重新启动并回到 bootloader，USB 会短暂断开，这是正常现象。

## 步骤 4：验证解锁状态

等待设备重新出现在 fastboot：

```bash
fastboot devices
fastboot oem device-info
```

出现以下内容说明解锁成功：

```text
(bootloader) 	Device unlocked: true
(bootloader) 	Device tampered: false
```

建议再次重启并复查，确认解锁状态持久化：

```bash
fastboot reboot
```

开机后重新进入 bootloader：

```bash
adb reboot bootloader
sleep 4
fastboot oem device-info
```

如果仍然显示 `Device unlocked: true`，说明解锁已经写入并持久化。

## 步骤 5：可写性验证（可选）

```bash
fastboot erase cache
```

返回 `OKAY` 说明 bootloader 允许写入分区。

不要使用 `fastboot flash cache <测试文件>` 验证解锁。刷写命令如果被超时中断，bootloader 会停在等待数据的状态，连 `fastboot reboot` 都无法发送，只能长按电源键强制重启。正常验证只需要 `fastboot oem device-info`。

## 解锁原理

bootloader 镜像 `emmc_appsboot.mbn` 中可以找到以下字符串：

```text
vivo_bsp unlock_vivo
vivo_bsp lock_vivo
Device unlocked: %s
Device is unlocked! Skipping verification...
ANDROID-BOOT!
devinfo
```

说明：

- bootloader 内置 `vivo_bsp unlock_vivo` 和 `vivo_bsp lock_vivo` 命令
- 解锁状态保存在 `devinfo` 分区
- bootloader 通过 `devinfo` 中的 `ANDROID-BOOT!` 标志判断是否已解锁
- 解锁后 bootloader 跳过镜像签名校验，之后才能使用 `fastboot flash boot` / `fastboot flash system`

具体字符串偏移和命令地址只对应特定固件版本，不要在文档中写成通用地址。

## 失败尝试与坑点

| 尝试 | 结果 / 结论 |
|---|---|
| `fastboot oem unlock` | 返回 `unknown command or device is lock`，该旧 bootloader 不支持 |
| `fastboot bbk unlock_vivo` | 返回 unknown command |
| `fastboot getvar unlocked` | 返回空值，不能用来判断解锁状态 |
| `fastboot oem edl` / `fastboot oem reboot-edl` | 返回 unknown command，不支持 |
| `adb reboot edl` | 只是普通重启，不会进入 EDL |
| 音量上 + 音量下插入 USB | 进入 `05c6:9006`（QHSUSB_BULK / Sahara memory debug），不是可刷写的 `9008` |
| 在 9006 下上传 firehose loader | 被拒绝：`mode mismatch` 或 `invalid command received in current state` |
| 在 9006 下发送 `SWITCH_TO_STREAM_DLOAD(0x05)` | 返回 `status=0x1f`，不支持 |
| 用 `fastboot flash cache` 验证写入 | 容易超时卡住 bootloader，不建议这样做 |

结论：案例设备不需要 EDL，直接使用 fastboot 的 `vivo_bsp unlock_vivo` 完成解锁。EDL 9006 也不能当作刷写模式使用。

## 解锁后的回滚

不建议为了恢复原样执行 `vivo_bsp lock_vivo`。如果设备已经刷入非官方 boot 或 system，重新上锁可能导致无法启动；这条命令在案例中没有实际验证。

正确回滚方式是刷回原厂镜像：

```bash
fastboot flash boot boot-stock.img
fastboot flash system system-stock.img
fastboot reboot
```

解锁本身保持开启，便于后续维护。

## 开源脱敏要求

不要把以下内容写入仓库或文档：

- 设备序列号
- `fastboot oem device-id` 返回的原始设备 ID
- USB 总线号、端口号、`/dev/bus/usb/...` 路径
- 个人电脑用户名、主目录路径、下载目录
- 代理地址、个人网络配置

示例命令统一使用占位符，例如 `boot-stock.img`、`/path/to/...`。
