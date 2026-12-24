# vivo X5M Android 5 Root Customization

旧款 vivo X5M（PD1401CL，Android 5.0.2 / API 21 / ARMv7）Bootloader 解锁、自定义 root、内核补丁、system 分区改造、Xposed 手势模块、预装精简与状态监控的完整实践。

Bootloader unlock, custom root boot, kernel patch, system customization, Xposed gesture module, debloat and monitor for vivo X5M (PD1401CL, Android 5.0.2, ARMv7).

> 仅限自有测试设备。刷机有变砖、丢数据风险，操作前请阅读 [DISCLAIMER.md](DISCLAIMER.md) 并备份原厂镜像。

## 适用设备

- 机型：vivo X5M / PD1401CL
- 系统：Android 5.0.2（API 21），ARMv7
- 固件案例：PD1401CL_A_1.18.0
- 其他机型、其他版本不能照搬内核地址和分区布局

## 功能

- Bootloader 解锁与持久化验证
- 固件提取、`boot.img` / `system.img` 处理与备份
- 自定义 boot：SELinux Permissive + `xsu` root 通道
- 内核 VRS 补丁：解除 `su` 执行、`/system` remount 和块设备读取限制
- `su` 守护进程：普通 root App 可用的 `su -c`
- system 分区修改：hosts 去广告、根证书、开机动画、字体
- 本地账户显示名、锁屏名片与锁屏壁纸
- 预装应用冻结与发热、后台进程排查
- Xposed 手势模块：顶部左右分区下拉、底部运行应用列表、边缘返回
- 独立手机状态监控 APK（CPU/内存/网络/电池/存储）
- 完整备份与回滚方案

## 文档导航

| 文档 | 内容 |
|---|---|
| [00-overview.md](docs/00-overview.md) | 项目总览、路线与风险 |
| [01-usb-adb.md](docs/01-usb-adb.md) | USB/ADB 连接、授权与 udev 权限 |
| [02-bootloader-unlock.md](docs/02-bootloader-unlock.md) | Bootloader 解锁、验证与失败经验 |
| [03-firmware-and-images.md](docs/03-firmware-and-images.md) | 固件提取、boot/system 镜像与备份 |
| [04-root-boot-selinux.md](docs/04-root-boot-selinux.md) | boot ramdisk 修改、SELinux Permissive、xsu |
| [05-kernel-vrs-patch.md](docs/05-kernel-vrs-patch.md) | 内核解压、VRS 补丁、重压缩与校验 |
| [06-su-daemon.md](docs/06-su-daemon.md) | su 守护进程协议与普通 root App 支持 |
| [07-system-partition.md](docs/07-system-partition.md) | system 镜像修改、hosts、根证书、字体、动画 |
| [08-appearance.md](docs/08-appearance.md) | 开机动画格式、生成与刷入 |
| [09-debloat-power.md](docs/09-debloat-power.md) | 后台进程排查、发热分析与预装冻结 |
| [10-account-lockscreen.md](docs/10-account-lockscreen.md) | 本地账户显示名、锁屏名片与壁纸 |
| [11-xposed-gesture-module.md](docs/11-xposed-gesture-module.md) | Xposed 安装与手势模块实现 |
| [12-phone-monitor.md](docs/12-phone-monitor.md) | 状态监控 APK 实现与构建 |
| [13-backup-rollback.md](docs/13-backup-rollback.md) | 分区备份、恢复与逐项回滚 |

## 仓库结构

```text
docs/                 技术文档
scripts/              可复用脚本
src/xsu/              ramdisk root 通道源码
src/su/               普通 root App 可用的 su 客户端与守护进程
src/gesture-module/   Xposed SystemUI 手势模块
src/phone-monitor/    状态监控 APK
```

## 快速开始

1. 阅读 [DISCLAIMER.md](DISCLAIMER.md)
2. 阅读 [00-overview.md](docs/00-overview.md) 了解整体流程
3. 按顺序执行：USB/ADB → Bootloader 解锁 → 备份与固件准备 → root boot → 内核补丁 → su → system/data 修改
4. 每一步都保留原厂镜像和可回滚路径

## 构建

- C 组件（`src/xsu`、`src/su`）：使用 clang 交叉编译为 ARMv7 静态、无 libc 可执行文件，参考 [04-root-boot-selinux.md](docs/04-root-boot-selinux.md) 和 [06-su-daemon.md](docs/06-su-daemon.md)
- Xposed 模块（`src/gesture-module`）：使用 Android SDK `android.jar`、`aapt`、`d8` 构建，参考 [11-xposed-gesture-module.md](docs/11-xposed-gesture-module.md)
- 状态监控 APK（`src/phone-monitor`）：标准 Android APK 构建流程，参考 [12-phone-monitor.md](docs/12-phone-monitor.md)

## 仓库不包含

- 厂商固件包、整机镜像、分区备份
- Magisk / Xposed / AdAway 等第三方 APK
- 个人数据、个人截图、设备序列号、账号信息

## 安全说明

`src/su` 的 root socket 不弹授权框，任何本地 App 都能获取 root，仅适合隔离的测试机。不要在日常主力设备上使用。

## 许可证

MIT License，详见 [LICENSE](LICENSE)。
