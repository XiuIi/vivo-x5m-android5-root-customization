# 手机状态监控 APK

## 功能

一个独立 Android 应用，不依赖 root 和 Xposed，每秒刷新：

- CPU：总占用率、60 秒曲线、各核心占用柱条、当前/最高频率、负载、芯片温度
- 内存：已用/可用/总量、占用率、60 秒曲线
- 网络：下载/上传速度、双线 60 秒曲线、网络类型
- 电池：电量、充电状态、温度、电压
- 存储：内部存储已用/可用/总量
- 底部：系统运行时间

## 数据来源

全部为本机可直接读取的接口：

```text
/proc/stat
/proc/meminfo
/proc/loadavg
/proc/cpuinfo
/sys/devices/system/cpu/*/cpufreq/*
/sys/class/thermal/thermal_zone*
TrafficStats
ConnectivityManager
StatFs(/storage/emulated/0)
ACTION_BATTERY_CHANGED
```

## 源码结构

```text
src/phone-monitor/
  AndroidManifest.xml
  res/values/strings.xml
  res/values/colors.xml
  res/values/styles.xml
  res/mipmap-*/ic_launcher.png
  src/dev/legacy/android/phonemonitor/
    MainActivity.java
    StatusSampler.java
    SparkView.java
    CoreBarsView.java
    MeterView.java
```

## 关键实现

### CPU 采样

读取 `/proc/stat` 第一行，保存上一次的 `total` 和 `idle`，用差值计算：

```java
long total = user + nice + system + idle + iowait + irq + softirq + steal;
long busy = total - idle;
float usage = (busy - lastBusy) / (float) (total - lastTotal);
```

各核心频率读取 `scaling_cur_freq`，单位 kHz。

### 内存

读取 `/proc/meminfo` 的 `MemTotal` 和 `MemAvailable`（旧内核没有 `MemAvailable` 时用 `MemFree + Cached + Buffers` 估算）。

### 温度

读取 `/sys/class/thermal/thermal_zone*/type` 和 `temp`，筛选 CPU/SoC 相关温区。

### 网络

用 `TrafficStats.getTotalRxBytes()` / `getTotalTxBytes()` 做差值，除以采样间隔得到速度。

### 构建

标准 Android 构建流程：

```bash
aapt package -f -M AndroidManifest.xml -S res -I "$ANDROID_JAR" -F build/base.apk
javac -source 8 -target 8 -classpath "$ANDROID_JAR" -d build/classes $(find src -name '*.java')
d8 --min-api 21 --lib "$ANDROID_JAR" --output build/dex $(find build/classes -name '*.class')
# 合并 classes.dex，zipalign，apksigner 签名
```

## 与 Xposed dex2oat 的兼容问题

案例设备安装 Xposed 后，Xposed 版 `dex2oat` 生成的 odex 可能与当前 ART 不兼容，导致安装或启动新应用失败。

处理方式：

1. 安装 APK 时临时恢复原厂 ART 的 `dex2oat`（配合原厂 libart）完成 dexopt
2. 安装完成后恢复 Xposed 版 `dex2oat`
3. 如应用仍无法启动，删除该应用在 `/data/dalvik-cache/arm/` 下的 odex，让其从 `base.apk` 直接运行

这一步只针对已经安装 Xposed 的测试机；普通设备不需要。
