# 开机动画与外观

## 开机动画格式

Android 开机动画文件：

```text
/system/media/bootanimation.zip
```

zip 内结构：

```text
desc.txt
part0/
  000.png
  001.png
  ...
part1/
  000.png
  ...
```

`desc.txt` 格式：

```text
宽 高 帧率
p 1 0 part0
p 0 0 part1
```

含义：

- 第一行：动画宽、高、帧率，例如 `720 1280 24`
- `p <循环次数> <延迟帧数> <目录>`：循环 0 表示无限循环
- 所有帧需要按目录和文件名顺序排列

## 关键要求

- PNG 帧必须用 **STORE（不压缩）** 方式写入 zip
- 分辨率建议与屏幕一致（案例为 720×1280）
- 帧率与总帧数决定时长
- 原厂可能还有运营商版本 `bootanimation_CN_*.zip`，但如果系统使用默认 `bootanimation.zip`，只需修改默认文件
- 关机动画 `/system/media/shutanimation.zip` 结构类似

## 生成示例

使用 Pillow 生成 720×1280、24fps 的波浪旗帜动画：

- 5 条等宽竖条（每列 144px）
- 波纹幅度可调（例如 12px）
- 开头一次 0.8 秒从黑场淡入
- 淡入结束后循环播放，不反复变黑

简化流程：

```python
from PIL import Image
import math, os, zipfile

W, H = 720, 1280
FPS = 24
os.makedirs("part0", exist_ok=True)

# 生成帧
for i in range(frames):
    img = Image.new("RGB", (W, H))
    # 绘制内容 ...
    img.save(f"part0/{i:05d}.png")

with open("desc.txt", "w") as f:
    f.write(f"{W} {H} {FPS}\np 1 0 part0\np 0 0 part1\n")

with zipfile.ZipFile("bootanimation.zip", "w") as z:
    z.write("desc.txt", "desc.txt", compress_type=zipfile.ZIP_STORED)
    for name in sorted(os.listdir("part0")):
        z.write(f"part0/{name}", f"part0/{name}", compress_type=zipfile.ZIP_STORED)
```

完整可用脚本见 `scripts/gen-bootanimation.py`。

## 刷入

在线方式（已 root 且 `/system` 可写）：

```sh
adb push bootanimation.zip /data/local/tmp/bootanimation.zip
adb shell su -c 'mount -o remount,rw /system && cp /data/local/tmp/bootanimation.zip /system/media/bootanimation.zip && chmod 644 /system/media/bootanimation.zip && mount -o remount,ro /system'
```

离线方式：同步进 `system-work.img` 后 `fastboot flash system`，见 [07-system-partition.md](07-system-partition.md)。

备份原文件：

```sh
adb exec-out "su -c 'cat /system/media/bootanimation.zip'" > bootanimation-stock.zip
```

## 回滚

```sh
adb push bootanimation-stock.zip /data/local/tmp/
adb shell su -c 'mount -o remount,rw /system && cp /data/local/tmp/bootanimation-stock.zip /system/media/bootanimation.zip && chmod 644 /system/media/bootanimation.zip && mount -o remount,ro /system'
```

## 最前面的厂商开机画面

案例设备开机分两段：

1. bootloader 阶段显示厂商内置 logo
2. 内核启动后由 `bootanimation.zip` 播放动画

最前面的厂商 logo 不在内核里，也不存在独立的 splash/logo 分区。尝试过：

- 修改设备树中的 `qcom,cont-splash-enabled`：只能影响内核阶段，bootloader 阶段仍会显示厂商 logo
- 通过内核 `splash_logo` 机制覆盖：在这台设备的显示流程中导致卡开机（`unblank not complete`），最终放弃
- 修改 `aboot` 内置 logo：风险高，可能变砖，不建议

结论：最前面的厂商画面保持原样，只修改 `bootanimation.zip` 是稳定方案。

## 壁纸与桌面

- 壁纸和锁屏壁纸可以通过系统主题应用或相册选择，不需要改 system 分区
- DPI 可以临时测试：
  ```sh
  adb shell wm density 280
  ```
  重启后恢复，确认可用后再考虑持久化
- 动画速度：
  ```sh
  adb shell settings put global window_animation_scale 0.5
  adb shell settings put global transition_animation_scale 0.5
  adb shell settings put global animator_duration_scale 0.5
  ```
