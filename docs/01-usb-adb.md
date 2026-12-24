# USB 与 ADB 连接

## 排查顺序

1. 检查 USB 设备是否出现：
   ```bash
   lsusb
   ```
2. 检查 adb 是否识别：
   ```bash
   adb devices -l
   ```
3. 检查 MTP / gvfs 挂载
4. 检查内核日志：
   ```bash
   dmesg | tail -50
   ```

## 常见问题

### 完全看不到设备

- 数据线只能充电，需要能传数据的线
- 插在 USB Hub 上，优先插主板后置 USB 口
- 手机 USB 模式停留在“仅充电”，在通知栏或 USB 设置里切到“传输文件（MTP）”
- 手机接口或线接触不良

### 能看到设备但 adb 为空

- 未开启开发者选项和 USB 调试
- 未在手机上点“允许 USB 调试”
- 手机需要处于解锁亮屏状态才能看到授权弹窗

### 显示 `unauthorized`

在手机上解锁屏幕，勾选“始终允许使用这台计算机进行调试”，然后点“允许”。

### 显示 `no permissions`

Linux 当前用户对 USB 设备节点没有读写权限，需要配置 udev 规则。

## udev 规则示例

创建 `/etc/udev/rules.d/51-android.rules`：

```text
SUBSYSTEM=="usb", ATTR{idVendor}=="18d1", MODE="0666", GROUP="plugdev"
```

vivo 设备可补充：

```text
SUBSYSTEM=="usb", ATTR{idVendor}=="2d95", MODE="0666", GROUP="plugdev"
```

重新加载：

```bash
sudo udevadm control --reload-rules
sudo udevadm trigger
```

## 高通 EDL / Sahara 设备节点权限

如果需要临时访问 `05c6:9006` 或 `05c6:9008`：

```bash
printf 'SUBSYSTEM=="usb", ATTR{idVendor}=="05c6", ATTR{idProduct}=="9006", MODE="0666"\nSUBSYSTEM=="usb", ATTR{idVendor}=="05c6", ATTR{idProduct}=="9008", MODE="0666"\n' | sudo tee /etc/udev/rules.d/99-qualcomm-edl.rules
sudo udevadm control --reload-rules
sudo udevadm trigger
```

注意：本项目的解锁步骤不需要 EDL，这条规则仅用于调试高通设备模式。

## 常用基础命令

```bash
adb shell getprop ro.product.model
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.sdk
adb shell getprop ro.product.cpu.abi
adb shell getprop ro.product.cpu.abi2
adb shell wm size
adb shell wm density
```

## 关于手机助手

Linux 下 adb、fastboot 和内核 MTP 已经足够，不需要安装 Windows 版手机助手。无法识别时应先检查线、口、USB 模式和驱动/权限，而不是安装助手。
