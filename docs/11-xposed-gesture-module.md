# Xposed 框架与 SystemUI 手势模块

## 目标功能

模块运行在 `com.android.systemui` 进程，实现：

1. 顶部左侧 70%（0–503px）下滑：打开原通知栏
2. 顶部右侧 30%（504–719px）下滑：打开控制中心，从顶部向下展开，复用原控制中心全部功能
3. 取消原底部上滑打开控制中心入口
4. 底部上滑：弹出运行中的应用列表，支持单个关闭和全部关闭
5. 左右边缘向内滑动：返回上一步
6. 去除控制中心背景模糊

## Xposed 框架安装

案例使用 **Xposed Framework v89 / SDK21 / ARM**，手动安装到 `/system`，不安装 XposedInstaller。

替换/新增文件：

```text
/system/xposed.prop
/system/framework/XposedBridge.jar
/system/bin/app_process32_xposed
/system/bin/dex2oat
/system/bin/oatdump
/system/bin/patchoat
/system/lib/libart.so
/system/lib/libart-compiler.so
/system/lib/libart-disassembler.so
/system/lib/libsigchain.so
/system/lib/libxposed_art.so
```

原文件备份为 `*.orig.gz`，`app_process32` 改名为 `app_process32_original` 并软链到 `app_process32_xposed`。

参考安装脚本逻辑：

```sh
mount -o remount,rw /system
cp_perm() {
  cp -f "$1" "$2"
  chown "$3":"$4" "$2"
  chmod "$5" "$2"
  [ -n "$6" ] && chcon "$6" "$2" 2>/dev/null || chcon u:object_r:system_file:s0 "$2" 2>/dev/null
}
```

注意：

- 所有文件需要正确属主、权限和 SELinux context
- 首次以 Xposed 模式启动时系统会重新编译应用，耗时较长属于正常
- XposedInstaller 在本机存在 dex2oat 兼容问题，改用 `modules.list` 直接加载模块：
  ```text
  /data/data/de.robv.android.xposed.installer/conf/modules.list
  ```
- 模块 APK 放到：
  ```text
  /system/xposed-modules/GestureControl.apk
  ```

## 模块源码结构

```text
src/gesture-module/
  AndroidManifest.xml
  assets/xposed_init
  stubs/                     Xposed API 编译桩
  src/dev/legacy/android/gesture/
    GestureModule.java        入口
    TopControlCenter.java     顶部通知栏/控制中心分区
    AppListOverlay.java       底部运行应用列表
    EdgeBackOverlay.java      左右边缘返回
```

`assets/xposed_init` 内容：

```text
dev.legacy.android.gesture.GestureModule
```

## 主要 Hook 点

### 入口

`GestureModule.handleLoadPackage` 只处理 `com.android.systemui`：

```java
if (!"com.android.systemui".equals(lpparam.packageName)) return;
TopControlCenter.install(lpparam.classLoader);
AppListOverlay.installHooks(lpparam.classLoader);
```

### 顶部左右分区

原系统底部控制中心由 `UpSlideTransparentView` 和 `VivoUpSlideHelper` 处理。模块：

- 将控制中心窗口移动到顶部右侧触发区（约占 216×48）
- 保留左侧 70% 给原通知面板
- 取消原底部上滑入口
- Hook `setContentBlurBg`，清空 `mBlurView` 背景，关闭背景模糊
- Hook `onExpandStarted`，调整控制面板背景

### 底部运行应用列表

`AppListOverlay`：

- 创建全屏 overlay 窗口
- 上滑触发
- 枚举运行中的 App 进程（按 `uid >= 10000` 过滤核心系统进程）
- 每个应用显示图标、名称、进程/后台服务数量
- 单个“关闭”调用：
  ```java
  ActivityManager.forceStopPackage(pkg)
  ```
- 顶部“全部关闭”逐个停止列表中的应用
- 键盘弹出、锁屏、通知栏展开时禁用底部触发
- 面板展开时，自身识别左右边缘内滑并收起

### 边缘返回

`EdgeBackOverlay`：

- 左右各一个 16dp 宽透明 overlay 窗口（`WINDOW_TYPE=2014`）
- 距离顶部/底部各留 48px 边距，避开状态栏和控制中心触发区
- 阈值：向内滑动 ≥18dp
- 方向判定：横向位移 > 纵向位移 × 0.8
- 触发后通过 `InputManager` 注入 `KEYCODE_BACK`
- 键盘弹出时缩短触发区高度，避开键盘按键
- 锁屏时设置不可触摸
- 控制中心展开时可用边缘返回关闭
- 运行应用列表展开时由 `AppListOverlay` 内嵌的相同逻辑处理

Hook `PhoneStatusBar` 的：

```text
addUpSlideTransparentView
setBarState
setImeWindowStatus
```

同步锁屏和输入法状态。

## 构建

依赖：

- Android SDK `android.jar`
- `aapt`
- `d8`
- JDK `javac`、`java`
- `apksigner`

步骤：

```bash
# 1. 编译 Xposed 桩类
javac -source 8 -target 8 -d build/stubs $(find stubs -name '*.java')

# 2. 编译模块源码
javac -source 8 -target 8 \
  -classpath "$ANDROID_JAR:build/stubs" \
  -d build/classes \
  $(find src -name '*.java')

# 3. 转 dex
d8 --min-api 21 --lib "$ANDROID_JAR" \
  --output build/dex \
  $(find build/classes -name '*.class')

# 4. 打包资源
aapt package -f -M AndroidManifest.xml -I "$ANDROID_JAR" -F build/base.apk

# 5. 合并 classes.dex 和 assets/xposed_init，使用 zipalign/apksigner 签名
```

完整构建命令可参考仓库脚本 `scripts/build-gesture-module.sh`。

## 安装与启用

```sh
adb push GestureControl.apk /data/local/tmp/
adb shell "su -c 'mount -o remount,rw /system && mkdir -p /system/xposed-modules && cp /data/local/tmp/GestureControl.apk /system/xposed-modules/GestureControl.apk && chmod 644 /system/xposed-modules/GestureControl.apk'"
adb shell "su -c 'mkdir -p /data/data/de.robv.android.xposed.installer/conf && echo /system/xposed-modules/GestureControl.apk > /data/data/de.robv.android.xposed.installer/conf/modules.list'"
adb reboot
```

## 回滚

只关闭模块，保留 Xposed：

```sh
adb shell "su -c 'rm -f /data/data/de.robv.android.xposed.installer/conf/modules.list'"
adb reboot
```

彻底恢复：刷回原厂 `system` 和 `boot` 镜像。

## 限制

- 仅按竖屏 720×1280 适配，横屏未适配
- 全屏应用禁用状态栏展开时，顶部手势也不展开
- 与具体 SystemUI 实现强相关，其他机型/固件需要重新分析类名和字段
