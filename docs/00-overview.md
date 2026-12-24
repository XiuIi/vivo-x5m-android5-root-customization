# 项目总览

本仓库记录一台旧款 vivo X5M（PD1401CL，Android 5.0.2，API 21，ARMv7）从 Bootloader 解锁到 root、内核补丁、system/data 改造、Xposed 手势增强和状态监控的完整实践。

## 目标

- 给出可复现的操作步骤、脚本和源码
- 记录失败尝试，避免重复踩坑
- 保留完整的备份与回滚路径
- 不包含厂商固件、第三方 APK 和个人数据

## 整体路线

```text
USB/ADB 连接
  ↓
Bootloader 解锁（vendor fastboot 命令）
  ↓
准备匹配版本的固件 / boot.img / system.img
  ↓
备份原厂 boot / system / data
  ↓
修改 boot：SELinux Permissive + xsu root 通道
  ↓
内核 VRS 补丁：解除 su / remount / 块设备限制
  ↓
安装 su 客户端与守护进程
  ↓
修改 system 分区（hosts、根证书、开机动画、字体、Xposed）
  ↓
修改 data 设置（账户显示名、锁屏名片/壁纸）
  ↓
冻结预装应用、排查发热
  ↓
可选：Xposed 手势模块、状态监控 APK
```

## 核心设计

| 模块 | 做法 | 文档 |
|---|---|---|
| Bootloader | 原始 fastboot 客户端发送 `vivo_bsp unlock_vivo`，用 `fastboot oem device-info` 验证 | 02 |
| boot root | 解包 boot，修改 ramdisk `/sepolicy` 和 `init.rc`，加入 `/sbin/xsu` 与 `/sbin/xsu_daemon` | 04 |
| 内核补丁 | 解压 zImage，将 `rs_verify_func` 改为返回 0、`is_op_ok` 改为返回 1，重压缩并保留解压大小字段 | 05 |
| 普通 su | root 守护进程监听 Unix socket，客户端 `su -c` 通过 socket 执行 shell 并回传退出码 | 06 |
| system 修改 | 在线 remount rw 用于测试；离线用 `debugfs` 改镜像后 `fastboot flash system` 持久化 | 07 |
| 手势模块 | Xposed Hook SystemUI 的 `UpSlideTransparentView`、`VivoUpSlideHelper` 和 `PhoneStatusBar` | 11 |

## 适用边界

- 内核补丁地址、boot 镜像偏移、分区布局只对应案例固件 `PD1401CL_A_1.18.0`
- 其他设备必须重新定位函数地址、重新分析 boot 格式和分区表
- 部分厂商在线服务（如旧账号资料修改接口）已经停用，本项目只做本地显示修改，不绕过厂商服务

## 安全提醒

- boot 含 Permissive SELinux 和 root 通道，安全性低于原厂
- `su` 守护进程无授权弹窗，本地任意 App 可获取完整 root
- 仅适合隔离测试机，不要存放敏感数据
- 修改前备份，修改后核验，失败可以刷回原厂 boot/system/data

## 文档约定

- `boot-stock.img`、`system-stock.img` 表示与当前系统版本匹配的原厂镜像
- `boot-root.img` 表示已加入 root 通道的 boot 镜像
- 所有脚本路径使用参数，不写死个人目录
