# Root Boot 与 SELinux Permissive

## 思路

案例设备上 Magisk 多个版本（v16、v18、v23、v25）无法正常启动或 daemon 无法启动，最终采用自定义 ramdisk root 方案：

1. 解包原厂 `boot.img`
2. 修改 ramdisk 中的 `/sepolicy`，允许 `init` 进入 permissive
3. 在 `init.rc` 中执行 `setenforce 0`
4. 加入 `/sbin/xsu_daemon` 和 `/sbin/xsu`
5. 重新打包 boot 并刷入
6. 用 `/sbin/xsu -c '命令'` 获取完整 root

## 准备工具

- `magiskboot`（来自 Magisk，仅作为本机解包/重打包工具，不随仓库分发）
- `magiskpolicy`（用于修改 sepolicy）
- clang（交叉编译 ARMv7 静态二进制）

## 修改 sepolicy

从原厂 boot ramdisk 中提取 `/sepolicy`：

```bash
unzip -o magiskboot.zip
# 在手机上或本机用 magiskboot 解包
magiskboot --unpack boot-stock.img
```

给 `init` 增加 permissive 规则：

```bash
magiskpolicy --load sepolicy --save sepolicy-new 'permissive init'
```

把 `sepolicy-new` 放回 ramdisk 的 `/sepolicy`，权限 0644。

## 修改 init.rc

找到：

```text
setcon u:r:init:s0
```

在它后面增加：

```text
setenforce 0
```

并删除或注释 `selinux.reload_policy` 行，避免系统重新加载回 Enforcing。

同时增加 xsu 服务：

```text
on boot
    start xsu_daemon

service xsu_daemon /sbin/xsu_daemon
    user root
```

## 编译 xsu 二进制

仓库中的源码位于 `src/xsu/`：

- `xsu_client.c` → `/sbin/xsu`
- `xsu_daemon.c` → `/sbin/xsu_daemon`

编译命令：

```bash
clang --target=armv7a-linux-gnueabi -march=armv7-a \
  -nostdlib -static -fno-pie -fno-stack-protector \
  -ffreestanding -fno-builtin -fuse-ld=lld -Wl,-e,_start \
  -o xsu_daemon src/xsu/xsu_daemon.c

clang --target=armv7a-linux-gnueabi -march=armv7-a \
  -nostdlib -static -fno-pie -fno-stack-protector \
  -ffreestanding -fno-builtin -fuse-ld=lld -Wl,-e,_start \
  -o xsu src/xsu/xsu_client.c
```

## xsu 工作方式

早期版本通过 `/data/local/tmp` 下的文件队列通信：

- 客户端把命令写入临时文件 `/data/local/tmp/xsu_tmp.<pid>`，重命名为 `/data/local/tmp/xsu_req`
- daemon 轮询 `xsu_req`，读取命令并写入 `/data/local/tmp/xsu_run`
- daemon 创建子进程执行 `/system/bin/sh /data/local/tmp/xsu_run`，stdout/stderr 重定向到 `/data/local/tmp/xsu_out`
- 子进程结束后创建 `/data/local/tmp/xsu_done`
- 客户端轮询 `xsu_done`，输出 `xsu_out` 内容

注意：

- daemon 由 init 以 root 身份启动，因此子进程拥有完整 capabilities
- `/sbin` 目录权限需要允许普通进程执行，例如改为 0755
- 普通非 root 进程不能执行名为 `su` 的程序（在打内核补丁前），所以客户端命名为 `xsu`

## 打包 boot

把修改后的 `init.rc`、`sepolicy`、`sbin/xsu`、`sbin/xsu_daemon` 放回 ramdisk，然后：

```bash
magiskboot --repack boot-stock.img
```

检查生成的 `new-boot.img` 大小不为 0，并记录 sha256。

## 刷入与验证

```bash
adb reboot bootloader
fastboot flash boot boot-root.img
fastboot reboot
```

开机后检查：

```bash
adb shell getenforce
adb shell "/sbin/xsu -c id"
adb shell "/sbin/xsu -c 'cat /proc/self/status'" | grep -E "Uid|Gid|Cap"
```

预期：

- `getenforce` 返回 `Permissive`
- `id` 返回 `uid=0(root) gid=0(root)`
- `CapEff` 为完整权限，例如 `0000001fffffffff`

## 失败与回滚

- 开机卡在动画或黑屏：进 fastboot 刷回原厂 `boot-stock.img`
- 刷回命令：
  ```bash
  fastboot flash boot boot-stock.img
  fastboot reboot
  ```
- Magisk 在本机不兼容，不要把它作为该机型的必需依赖

## 已知限制（打内核补丁前）

- 普通 root App 直接调用 `su` 会被内核拒绝
- `/system` 不能 remount rw
- root 也读不了块设备
- SELinux Permissive 降低安全隔离，仅适合测试机

这些问题在完成内核 VRS 补丁（[05-kernel-vrs-patch.md](05-kernel-vrs-patch.md)）后解决。
