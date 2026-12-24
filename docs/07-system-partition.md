# system 分区修改

## 两种修改方式

### 在线修改（测试用）

完成内核 VRS 补丁后，`/system` 可以临时 remount 为可写：

```sh
su -c 'mount -o remount,rw /system'
# 修改文件
su -c 'mount -o remount,ro /system'
```

适合快速验证。注意：这些修改不会自动进入 `system-work.img`，需要手动同步或之后重新从手机导出。

### 离线修改（推荐持久化）

在 `system-work.img` 上修改，再刷入：

```bash
debugfs -w -R "rm /path/to/file" system-work.img
debugfs -w -R "write local-file /path/to/file" system-work.img
e2fsck -fn system-work.img
fastboot flash system system-work.img
fastboot reboot
```

原厂 `system-stock.img` 始终保留用于回滚。

## hosts 去广告

备份原 hosts：

```sh
adb exec-out "su -c 'cat /system/etc/hosts'" > hosts-stock
```

使用 AdAway 或其他 hosts 生成工具后，`/system/etc/hosts` 会包含大量屏蔽记录。验证：

```sh
wc -l /system/etc/hosts
head -5 /system/etc/hosts
```

可用域名解析检查：

```sh
adb shell "ping -c 1 ad.doubleclick.net"
adb shell "ping -c 1 example.com"
```

广告域名应解析到 `127.0.0.1`，正常网站仍能解析。

回滚：

```sh
adb push hosts-stock /data/local/tmp/hosts
adb shell su -c 'mount -o remount,rw /system && cp /data/local/tmp/hosts /system/etc/hosts && mount -o remount,ro /system'
```

## 系统根证书

Android 5 的系统根证书库较旧，缺少新根证书时，部分 HTTPS 源会报：

```text
SSLHandshakeException: Trust anchor for certification path not found
```

以 Let's Encrypt `ISRG Root X1` 为例：

1. 获取 PEM 格式根证书
2. 计算 subject hash：
   ```bash
   openssl x509 -in isrg-root-x1.pem -noout -subject_hash_old
   ```
3. 复制为：
   ```text
   /system/etc/security/cacerts/<hash>.0
   ```
4. 权限 0644

验证：

```sh
openssl x509 -in /system/etc/security/cacerts/<hash>.0 -noout -subject -issuer -dates
```

回滚：删除新增的 `<hash>.0` 文件，重启。

注意：只添加你信任的公开根证书，不要导入来源不明的证书。

## 字体

相关位置：

```text
/system/etc/fonts.xml
/system/fonts/DroidSansFallback.ttf
/system/fonts/DroidSansFallbackBBK.ttf
/system/fonts/VivoFont.ttf
```

案例中中文字体入口关系：

- `DroidSansFallback.ttf`：中文主字体
- `DroidSansFallbackBBK.ttf`：厂商定制中文字体
- `DroidSans.ttf` 指向 `VivoFont.ttf`
- `/data/fonts/VivoFont.ttf` 可能存在运行时软链接，可以优先尝试在 data 侧验证（未在所有固件上验证）

替换字体需要自己提供有合法授权的字体文件。开源仓库不附带字体文件。

## 开机动画

见 [08-appearance.md](08-appearance.md)。

## SystemUI / 状态栏

不建议直接修改 `SystemUI.apk` 或 odex 文件：

- SystemUI 是系统共享 UID 应用
- 重签名和 odex 修改容易导致状态栏崩溃或无法开机
- 更合适的方式是 Xposed 模块 Hook，见 [11-xposed-gesture-module.md](11-xposed-gesture-module.md)

## 刷入前确认

1. 镜像大小与分区大小匹配
2. `e2fsck -fn` 无严重错误
3. 保留原厂 `system-stock.img` 和校验值
4. 知道如何进 fastboot 以及刷回 system

```bash
fastboot flash system system-stock.img
fastboot reboot
```
