# su 守护进程

## 为什么需要

仅关闭内核拦截还不够，普通 root App 还需要一个名为 `su` 的可执行文件。

即使把 `su` 设为 setuid root，Android App 进程的 bounding capabilities 为 0，`su` 也只能拿到 `uid=0`，没有 `CAP_DAC_OVERRIDE`、`CAP_SYS_ADMIN` 等能力，读 `/data/data` 或 remount `/system` 仍会失败。

因此采用守护进程方案：

- root 守护进程拥有完整 capabilities
- 客户端只负责把请求通过 Unix socket 发给守护进程
- 守护进程 fork 后执行 `/system/bin/sh`，把结果和退出码回传

## 文件

源码位于 `src/su/`：

| 文件 | 安装位置 | 作用 |
|---|---|---|
| `su_daemon.c` | `/system/xbin/su_daemon` | root 守护进程 |
| `su_client.c` | `/system/bin/su`、`/system/xbin/su` | 客户端 |

权限均为 `0755`，属主 `root:root`。

## 编译

```bash
clang --target=armv7-linux-gnueabihf -O2 -ffreestanding -fno-builtin \
  -nostdlib -static -fno-stack-protector -fuse-ld=lld -Wl,-e,_start \
  -o su_daemon src/su/su_daemon.c

clang --target=armv7-linux-gnueabihf -O2 -ffreestanding -fno-builtin \
  -nostdlib -static -fno-stack-protector -fuse-ld=lld -Wl,-e,_start \
  -o su src/su/su_client.c
```

两个程序均为无 libc 静态 ARMv7 二进制，直接使用系统调用。

## 自动启动

客户端首次执行时：

1. 尝试连接 `/data/local/tmp/su.sock`
2. 失败则 fork 并执行：
   ```text
   /sbin/xsu -c "/system/xbin/su_daemon -d"
   ```
3. 轮询重连 socket，直到守护进程启动
4. 发送请求并等待输出

注意：`su_daemon` 源码内部固定执行 daemonize，`-d` 参数只是为了命令行语义一致。

## 协议

### 请求头（24 字节，小端）

| 偏移 | 长度 | 字段 |
|---|---|---|
| 0 | 4 | magic `0x31535553`（字节 `SUS1`） |
| 4 | 4 | token，一般为客户端 pid |
| 8 | 4 | mode：0 = shell 交互，1 = `-c` 命令 |
| 12 | 4 | shell 路径长度 |
| 16 | 4 | 命令长度 |
| 20 | 4 | 环境变量块长度 |

之后依次发送：

- shell 路径字节
- 命令字节
- 环境变量块（多条 `KEY=VALUE\0` 连接）

如果 shell 路径不是绝对路径，默认使用 `/system/bin/sh`。

### 处理流程

守护进程：

1. 创建监听 socket `/data/local/tmp/su.sock`，权限 0666
2. accept 后 fork 子进程
3. 子进程把 socket dup2 到 stdin/stdout/stderr
4. `mode=1` 执行 `shell -c cmd`
5. `mode=0` 执行 shell
6. 父进程 `wait4` 等待子进程结束，把退出码写入 `/data/local/tmp/su_status.<token>`
7. 客户端读取状态文件并以其值退出

## 支持的命令形式

```sh
su -c 'id'
su -c 'ls /data/data'
su
su root -c 'id'
su 0 id
echo 'id' | su
su -v
su -h
```

验证：

```sh
su -c id
su -c 'grep CapEff /proc/self/status'
su -c 'ls /data/data' | head
su -c 'mount -o remount,rw /system'
su -c 'exit 7'; echo $?
```

预期：

- `uid=0(root) gid=0(root)`
- `CapEff: 0000001fffffffff`
- `/data/data` 可列出
- `/system` remount 成功
- 退出码正确回传

## 安装

```sh
mount -o remount,rw /system
cp su /system/xbin/su
cp su /system/bin/su
cp su_daemon /system/xbin/su_daemon
chown root:root /system/xbin/su /system/bin/su /system/xbin/su_daemon
chmod 755 /system/xbin/su /system/bin/su /system/xbin/su_daemon
mount -o remount,ro /system
```

重启后首次调用 `su` 会自动拉起守护进程。

## 安全警告

- socket 权限 `0666`
- 没有授权弹窗、没有白名单
- 设备上任何本地 App 都可以调用 `su` 获取完整 root

只适合隔离测试机。生产设备请使用带授权机制的 root 方案。

## 卸载与回滚

```sh
mount -o remount,rw /system
rm -f /system/xbin/su /system/bin/su /system/xbin/su_daemon
mount -o remount,ro /system
```

如需完全回到未修改状态，刷回原厂 boot 和 system 镜像。
