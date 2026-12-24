# 内核 VRS 补丁

## 背景

案例设备的内核带有 vivo VRS 安全模块，会拦截：

- 非 root 进程执行文件名为 `su` 的程序
- `/system` remount 为可写
- root 读取块设备

这些限制来自内核代码，不是 SELinux 策略；`setenforce 0` 无法绕过。最终通过修改内核中的两个函数解除限制。

## 适用范围

**本文中的虚拟地址、偏移和 gzip 位置只对应案例固件 `PD1401CL_A_1.18.0` 的内核。** 其他固件必须重新定位函数，不能直接套用地址。

## 处理流程

### 1. 从 boot.img 提取 kernel

Android boot v0 的 kernel 位于 `page_size` 偏移处，长度由 header 的 `kernel_size` 决定：

```python
import struct

b = open("boot-stock.img", "rb").read()
page = struct.unpack_from("<I", b, 36)[0]
ksize = struct.unpack_from("<I", b, 8)[0]
kernel = b[page:page + ksize]
open("kernel.bin", "wb").write(kernel)
```

### 2. 解压 zImage

kernel.bin 是 zImage，内部某处包含压缩的 vmlinux。可以按 gzip 魔数 `1f 8b 08` 搜索，或用脚本扫描支持的压缩格式。

案例位置：

- payload 起始偏移：`0x3ff7`
- payload 区间总长度：`8318119`（gzip 流 8318115 字节 + 末尾 4 字节解压大小字段）
- 解压后镜像大小：`20220248`

解压：

```python
import zlib

data = open("kernel.bin", "rb").read()
off = 0x3ff7
raw = zlib.decompressobj(31).decompress(data[off:])
raw += zlib.decompressobj(31).flush()
# 实际应保存同一个 decompressobj 实例的结果
```

建议写成：

```python
dec = zlib.decompressobj(31)
raw = dec.decompress(data[off:]) + dec.flush()
```

### 3. 定位 VRS 函数

Android 32 位 ARM 内核常见加载基址为 `0xc0008000`，虚拟地址减去基址得到文件偏移：

```text
file_offset = virtual_address - 0xc0008000
```

案例中两个目标函数：

| 函数 | 虚拟地址 | 作用 |
|---|---|---|
| `rs_verify_func` | `0xc09fc5b4` | VRS 函数完整性校验 |
| `is_op_ok` | `0xc09fcd98` | VRS 操作权限判断 |

定位方法：

1. 从厂商内核源码线索、函数名字符串或已知结构入手
2. 用 `llvm-objdump` 反汇编可疑区域
3. 确认函数开头和调用点后，再决定补丁地址

### 4. 写入补丁

ARM 指令：

```text
mov r0, #0      ; 00 00 a0 e3
bx  lr          ; 1e ff 2f e1

mov r0, #1      ; 01 00 a0 e3
bx  lr          ; 1e ff 2f e1
```

补丁内容：

```text
rs_verify_func: 00 00 a0 e3 1e ff 2f e1   ; 直接返回 0，跳过校验
is_op_ok:       01 00 a0 e3 1e ff 2f e1   ; 直接返回 1，全部放行
```

Python 示例：

```python
BASE = 0xc0008000
raw = bytearray(raw)

def patch(vaddr, data_hex):
    off = vaddr - BASE
    data = bytes.fromhex(data_hex)
    print(hex(vaddr), "off", hex(off), "old", raw[off:off+len(data)].hex())
    raw[off:off+len(data)] = data

patch(0xc09fc5b4, "0000a0e31eff2fe1")
patch(0xc09fcd98, "0100a0e31eff2fe1")
```

### 5. 重新压缩

```bash
gzip -9 -n -c vmlinux_patched.bin > piggy_new.gz
```

检查：

- 新 gzip 长度必须 **不大于** 原 gzip 长度
- 新 gzip 写入原 payload 区间，剩余部分补 0
- 保持 kernel.bin 总长度不变（案例中 boot header 的 `kernel_size` 不变）

### 6. 保留 gzip 尾部解压大小字段

这是最容易出错的步骤。

案例中 payload 区间的最后 4 字节是**解压后镜像大小**（小端）：

```text
payload 起始：0x3ff7
payload 区间长度：8318119
末尾 4 字节（0x7f2c9a..0x7f2c9e）：20220248（小端）
原厂 gzip 流：8318119 字节（gzip trailer 的最后 4 字节正好是该值）
重压缩后 gzip 流：8318115 字节（gzip 结束于 0x7f2c9a），最后的 4 字节字段单独写回
```

重新压缩时必须：

1. 生成完整 gzip 流（gzip 工具或带 CRC32 和 ISIZE 的压缩库）
2. 新 gzip 流长度不超过 `原区间长度 - 4`
3. gzip 流之后、区间末尾之前补 0
4. **在区间最后 4 字节写回解压后镜像大小** `struct.pack_into("<I", newk, OFF + CLEN - 4, len(raw))`

之前只补 0 而没有写回末尾 4 字节，导致该字段变为 0，内核无法启动。

验证：

```python
import struct

newk = bytearray(orig_kernel)
newk[OFF:OFF + len(newg)] = newg
newk[OFF + len(newg):OFF + CLEN] = b"\x00" * (CLEN - len(newg))
struct.pack_into("<I", newk, OFF + CLEN - 4, len(raw))

assert struct.unpack_from("<I", newk, OFF + CLEN - 4)[0] == len(raw) == 20220248
```

### 7. 更新 boot header id

替换 kernel 后，boot header 的 `id` 字段（`576..596`）必须重新计算：

```python
import hashlib, struct

boot = bytearray(open("boot-root.img", "rb").read())
ps = struct.unpack_from("<I", boot, 36)[0]
ks = struct.unpack_from("<I", boot, 8)[0]
rs = struct.unpack_from("<I", boot, 16)[0]

boot[ps:ps + ks] = newk
ro = ps + ((ks + ps - 1) // ps) * ps
rd = boot[ro:ro + rs]
boot[576:596] = hashlib.sha1(bytes(newk) + bytes(rd)).digest()

open("boot-root-vrsfix.img", "wb").write(boot)
```

### 8. 刷入和验证

```bash
adb reboot bootloader
fastboot flash boot boot-root-vrsfix.img
fastboot reboot
```

重启后验证：

```bash
# 1. 普通进程可以执行名为 su 的程序
adb shell "cp /system/bin/sh /data/local/tmp/su && chmod 755 /data/local/tmp/su && /data/local/tmp/su -c id"

# 2. /system 可 remount rw
adb shell "su -c 'mount -o remount,rw /system'"
adb shell "su -c 'mount -o remount,ro /system'"

# 3. root 可读块设备
adb shell "su -c 'dd if=/dev/block/mmcblk0p19 of=/dev/null bs=512 count=1'"
```

注意：这里测试的是内核是否还拦截 `su` 这个名字，以及是否允许 remount；普通 root App 还需要安装 `su` 客户端，见 [06-su-daemon.md](06-su-daemon.md)。

## 失败排查

| 现象 | 可能原因 |
|---|---|
| 刷入后卡开机、USB 不枚举 | zImage 解压大小字段错误、gzip 长度超出原区间、boot header id 未更新 |
| 开机正常但 `su` 仍被拒 | 补丁地址错误或只改了一处 |
| `/system` 仍不能 remount | `is_op_ok` 补丁未生效 |
| 读块设备仍被拒 | `rs_verify_func` / `is_op_ok` 补丁不完整 |

失败时进入 fastboot 刷回原厂 boot：

```bash
fastboot flash boot boot-stock.img
fastboot reboot
```

## 工具

`scripts/patch-kernel.py` 提供参数化的补丁、重压缩和 boot 重建辅助实现。脚本默认值仅作为案例示例，使用前必须核对本机内核的地址和偏移。
