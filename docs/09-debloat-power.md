# 预装精简与发热排查

## 只读排查流程

先不修改任何设置，只采集数据。

### CPU 占用

```sh
adb shell "cat /proc/stat"
sleep 5
adb shell "cat /proc/stat"
```

用两次 `user + nice + system + ...` 的差值除以 `total` 差值，得到这段时间的 CPU 占用。

查看核心频率：

```sh
adb shell "for f in /sys/devices/system/cpu/cpu*/cpufreq/scaling_cur_freq; do echo -n \"$f \"; cat $f; done"
```

### 温度

```sh
adb shell "for z in /sys/class/thermal/thermal_zone*; do echo -n \"$z \"; cat $z/type 2>/dev/null; cat $z/temp 2>/dev/null; done"
```

电池：

```sh
adb shell "cat /sys/class/power_supply/battery/temp"
adb shell "cat /sys/class/power_supply/battery/current_now"
adb shell "cat /sys/class/power_supply/battery/status"
```

单位通常为 0.1°C 或 mA，具体按驱动定义。

### 网络与 SIM 状态

```sh
adb shell getprop gsm.sim.state
adb shell settings get global airplane_mode_on
adb shell settings get global mobile_data
adb shell settings get global stay_on_while_plugged_in
```

`stay_on_while_plugged_in=7` 表示 AC、USB、无线充电时都保持唤醒。

### 耗电和唤醒锁

```sh
adb shell dumpsys batterystats | head -100
adb shell dumpsys power | grep -i wake
```

查看进程内存：

```sh
adb shell "ps | sort -k RSS -n -r | head -20"
```

## 常见发热原因

1. 没有 SIM 卡但飞行模式没开，基带持续搜网
2. 预装应用常驻：应用商店、游戏中心、浏览器、系统更新、日志收集、定位服务
3. 充电时屏幕常亮
4. 某个应用持有唤醒锁或持续下载

## 零风险处理

- 无 SIM 卡时打开飞行模式，再手动打开 WiFi
- 关闭“充电时屏幕常亮”（开发者选项或设置项）
- 在预装应用商店中关闭自动更新和后台下载

## 冻结预装应用

使用：

```sh
adb shell "su -c 'pm disable-user --user 0 com.vivo.game'"
adb shell "su -c 'pm disable-user --user 0 com.vivo.browser'"
adb shell "su -c 'pm disable-user --user 0 com.bbk.iqoo.logsystem'"
```

验证：

```sh
adb shell "dumpsys package com.vivo.game | grep enabled"
adb shell "ps | grep -E 'vivo.game|vivo.browser|logsystem'"
```

`enabled=3` 表示 disabled-user。重启后进程应不再出现。

恢复：

```sh
adb shell "su -c 'pm enable --user 0 com.vivo.game'"
```

或进入「设置 → 应用 → 已停用」手动启用。

## 不建议禁用的组件

以下属于系统框架或管理服务，随意禁用可能导致无法开机、通话、定位或自启动管理失效：

- `com.vivo.daemonService`
- `com.vivo.abe`（应用行为引擎）
- `com.vivo.appfilter`（防自启管理）
- `com.iqoo.secure`（i管家）
- `com.vivo.findphone`
- `com.vivo.audiofx`
- `com.vivo.securedaemonservice`
- `com.qualcomm.*`（通话/定位相关）
- SystemUI 和桌面

## 建议顺序

1. 先处理飞行模式、充电常亮、应用商店自动更新
2. 观察 1–2 天温度
3. 再冻结最明确的 3 个预装应用：游戏中心、浏览器、日志收集
4. 每次只改少量项目，记录前后 CPU、温度、内存变化
