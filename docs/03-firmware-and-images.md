# 固件与镜像处理

## 获取匹配版本的固件

必须使用与手机当前系统版本完全一致的官方固件，否则 boot 内核、ramdisk、system 和分区布局可能不匹配。

确认设备版本：

```bash
adb shell getprop ro.build.display.id
adb shell getprop ro.build.fingerprint
adb shell getprop ro.build.version.incremental
```

案例固件版本：

```text
PD1401CL_A_1.18.0
vivo/PD1401CL/PD1401CL:5.0.2/LRX22G/...:user/release-keys
```

## 提取 boot.img

官方卡刷包通常是 zip，内部包含 `boot.img` 或线刷目录。

```bash
unzip -l firmware.zip | head -50
unzip -p firmware.zip boot.img > boot-stock.img
sha256sum boot-stock.img
```

如果 boot 文件位于子目录，按压缩包实际路径提取。

## 提取 system.img

Android 5 的卡刷包通常使用 `system.new.dat` + `system.transfer.list`，需要先用 `sdat2img` 转换为 ext4 镜像。

```bash
mkdir -p system-work
python3 sdat2img.py system.transfer.list system.new.dat system-work/system-stock.img
```

校验：

```bash
e2fsck -fn system-work/system-stock.img
debugfs -R "ls -l /" system-work/system-stock.img
```

复制一份工作镜像，后续修改只在工作镜像上进行，原厂 `system-stock.img` 保持不动：

```bash
cp system-work/system-stock.img system-work/system-work.img
```

## boot.img 格式（Android boot header v0）

案例 boot 镜像使用标准 Android boot header v0：

| 字段 | 偏移 | 说明 |
|---|---|---|
| magic | 0 | `ANDROID!` |
| kernel_size | 8 | 内核大小 |
| kernel_addr | 12 | 内核加载地址 |
| ramdisk_size | 16 | ramdisk 大小 |
| ramdisk_addr | 20 | ramdisk 加载地址 |
| second_size | 24 | second stage 大小 |
| tags_addr | 28 | tags 地址 |
| page_size | 36 | 页大小，通常 2048 |
| id | 576..596 | `sha1(kernel + ramdisk)` |

读取示例：

```python
import struct, hashlib

b = open("boot.img", "rb").read()
page = struct.unpack_from("<I", b, 36)[0]
kernel_size = struct.unpack_from("<I", b, 8)[0]
ramdisk_size = struct.unpack_from("<I", b, 16)[0]

kernel = b[page:page + kernel_size]
ramdisk_off = page + ((kernel_size + page - 1) // page) * page
ramdisk = b[ramdisk_off:ramdisk_off + ramdisk_size]

print(b[576:596] == hashlib.sha1(kernel + ramdisk).digest())
```

## system.img 修改

推荐用 `debugfs` 不挂载直接修改 ext4 镜像：

```bash
debugfs -w -R "rm /path/inside/image" system-work.img
debugfs -w -R "write local-file /path/inside/image" system-work.img
e2fsck -fn system-work.img
```

修改后核对文件内容：

```bash
debugfs -R "cat /path/inside/image" system-work.img | sha256sum
sha256sum local-file
```

## 备份当前分区

在已有 root 的情况下，可以直接读取块设备备份：

```bash
# 先查看分区名
adb shell su -c "ls -l /dev/block/bootdevice/by-name"

# 备份 boot
adb exec-out "su -c 'cat /dev/block/bootdevice/by-name/boot'" > boot-current.img

# 备份 system
adb exec-out "su -c 'cat /dev/block/bootdevice/by-name/system'" > system-current.img
```

备份 `data` 前先停止 Android 框架，避免文件系统写入导致快照不一致：

```bash
adb shell su -c "stop"
sleep 5
adb exec-out "su -c 'cat /dev/block/bootdevice/by-name/userdata'" > data-current.img
adb reboot
```

生成校验文件：

```bash
sha256sum boot-current.img system-current.img data-current.img > SHA256SUMS.txt
```

## 重要提醒

- 不要混用不同版本的 boot.img 和 system.img
- 刷入前确认分区名，不同机型分区名可能不同
- 保留原厂镜像和校验值；出现无法开机时优先刷回原厂 boot
- 固件包、整机镜像不要提交到公开仓库
