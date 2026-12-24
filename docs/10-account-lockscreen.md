# 本地账户显示名与锁屏定制

## 账户用户名

### 背景

旧版 vivo 账户的资料修改接口已经停用，实测返回：

```json
{"stat":"440","msg":"This function has been suspended"}
```

因此无法通过官方途径修改服务器上的用户名。但 Android 账号数据库中的本地显示名可以直接修改，只影响本机界面显示。

### 数据位置

```text
/data/system/users/0/accounts.db
```

相关表：`extras`，`key='name'`。

查看：

```sql
SELECT _id, accounts_id, key, quote(value) FROM extras WHERE key='name';
```

### 修改流程

1. 备份原数据库和 journal：
   ```sh
   adb exec-out "su -c 'cat /data/system/users/0/accounts.db'" > accounts.db.bak
   adb exec-out "su -c 'cat /data/system/users/0/accounts.db-journal'" > accounts.db-journal.bak
   ```
2. 停止 Android 框架：
   ```sh
   adb shell "su -c stop"
   sleep 5
   ```
3. 拉取数据库：
   ```sh
   adb exec-out "su -c 'cat /data/system/users/0/accounts.db'" > accounts.db
   ```
4. 本地修改并检查：
   ```sh
   sqlite3 accounts.db "UPDATE extras SET value='Your Name' WHERE accounts_id=1 AND key='name';"
   sqlite3 accounts.db "SELECT _id,accounts_id,key,quote(value) FROM extras WHERE key='name';"
   sqlite3 accounts.db "PRAGMA integrity_check;"
   ```
5. 推回并设置权限：
   ```sh
   adb push accounts.db /data/local/tmp/accounts.db
   adb shell "su -c 'cp /data/local/tmp/accounts.db /data/system/users/0/accounts.db && chown system:system /data/system/users/0/accounts.db && chmod 660 /data/system/users/0/accounts.db && rm -f /data/system/users/0/accounts.db-journal /data/local/tmp/accounts.db'"
   ```
6. 重启手机验证：
   ```sh
   adb reboot
   ```

### 注意

- 只修改本机显示名，服务器资料不变
- 退出账号重新登录后，服务器可能用空值覆盖
- 回滚：框架停止状态下把 `accounts.db.bak` 放回原位
- 不要在公开仓库中提交任何真实账号数据库

## 锁屏名片（头像 / 昵称 / 签名）

案例设备的锁屏名片由 SystemUI 自带功能提供，可以通过编辑页修改：

```sh
adb shell am start -n com.android.systemui/.vivo.common.keyguard.nature.iconset.IconSettings
```

编辑页支持：

- 头像：从相册选择或拍照
- 昵称
- 个性签名
- 签名字体
- 左右快捷方式

相关数据位置：

- 头像文件：`/data/bbkcore/lock_screen_nature/icon`
- 配置：`/data/data/com.android.systemui/shared_prefs/custom_settings.xml`

修改前建议备份这两个位置：

```sh
adb exec-out "su -c 'cat /data/bbkcore/lock_screen_nature/icon'" > lock_icon.bak
adb exec-out "su -c 'cat /data/data/com.android.systemui/shared_prefs/custom_settings.xml'" > custom_settings.xml.bak
```

修改完成后锁屏一次再唤醒，确认生效。

## 锁屏壁纸

入口：

```sh
adb shell am start -n com.bbk.theme/.mixmatch.wallpaper.SelectWallpaper -a com.bbk.theme.wallpaper
```

支持本地壁纸、在线壁纸和从相册选择。

如果系统启用了节日锁屏壁纸或“锁屏壁纸随主题更换”，自定义锁屏背景可能被覆盖。相关开关在主题应用的偏好里：

```text
/data/data/com.bbk.theme/shared_prefs/com.bbk.theme_preferences.xml
```

关闭对应开关后重新设置锁屏壁纸。具体键名可能随固件版本不同，建议先在界面上关闭并用 `grep -i holiday`、`grep -i lock` 检查配置文件确认。

## 开源注意

- 不要把个人头像、昵称、签名、壁纸和截图提交到仓库
- 示例用户名用 `Your Name`，示例图片用纯色占位图
- 文档不记录任何个人账号或 token 信息
