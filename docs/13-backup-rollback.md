# 备份与回滚

## 备份内容

至少保留：

- 原厂 `boot-stock.img`
- 原厂 `system-stock.img`
- 修改前的 `data` 快照
- 修改后的当前 `boot-current.img`、`system-current.img`
- `SHA256SUMS.txt`
- hosts、开机动画、账户数据库、SystemUI/字体等单项备份

## 导出镜像

查看分区：

```sh
adb shell "su -c 'ls -l /dev/block/bootdevice/by-name'"
```

导出：

```sh
adb exec-out "su -c 'cat /dev/block/bootdevice/by-name/boot'" > boot-current.img
adb exec-out "su -c 'cat /dev/block/bootdevice/by-name/system'" > system-current.img

adb shell "su -c stop"
sleep 5
adb exec-out "su -c 'cat /dev/block/bootdevice/by-name/userdata'" > data-current.img
adb reboot
```

校验：

```sh
sha256sum boot-current.img system-current.img data-current.img > SHA256SUMS.txt
```

## 恢复分区

进入 fastboot：

```sh
adb reboot bootloader
fastboot devices
```

刷入：

```sh
fastboot flash boot boot-current.img
fastboot flash system system-current.img
fastboot flash userdata data-current.img
fastboot reboot
```

注意：

- `userdata` 恢复会覆盖当前 data 内容，确认里面没有需要保留的新数据
- 分区名和镜像大小必须匹配
- 操作前确认 fastboot 设备序列号正确

## 逐项回滚

| 改动 | 回滚方式 |
|---|---|
| Bootloader 解锁 | 不建议重新上锁；刷回原厂镜像即可 |
| root boot / 内核补丁 | `fastboot flash boot boot-stock.img` |
| xsu root 通道 | 刷回原厂 boot 或旧 root boot |
| su 客户端/守护进程 | 删除 `/system/xbin/su`、`/system/bin/su`、`/system/xbin/su_daemon` |
| system 修改 | `fastboot flash system system-stock.img` |
| hosts | 恢复备份的 hosts |
| 根证书 | 删除新增的 `/system/etc/security/cacerts/<hash>.0` |
| 开机动画 | 恢复备份的 `bootanimation.zip` |
| 预装冻结 | `pm enable --user 0 <包名>` |
| 本地账户名 | 停止框架后恢复 `accounts.db` 备份 |
| 锁屏名片 | 恢复 `/data/bbkcore/lock_screen_nature/icon` 和 `custom_settings.xml` 备份 |
| Xposed 手势模块 | 删除 `modules.list` 后重启 |
| 整个 Xposed | 恢复原厂 system 镜像 |

## 救砖顺序

1. 长按电源键 10–15 秒强制关机
2. 按住音量下 + 电源键进入 fastboot；或关机后按住音量上再插 USB
3. 刷回原厂 boot：
   ```sh
   fastboot flash boot boot-stock.img
   fastboot reboot
   ```
4. 如果 boot 恢复了但还是无法开机，刷回原厂 system/system 和 userdata
5. 如果 fastboot 都进不去，再考虑完整官方固件恢复

## 发布仓库前的清理

不要把以下文件提交到 Git：

```text
*.img
*.apk
*.zip
*.db
*.log
firmware/
backup/
dumps/
```

仓库的 `.gitignore` 已覆盖这些路径。
