# 丝之歌启动器（Silksong Launcher）· 中文 Fork

基于 [jakobkhansen/SilksongAndroid](https://github.com/jakobkhansen/SilksongAndroid) v2.5.0（MIT）的本地 Fork。
界面风格参考 [ModinMobileSTS/SlayTheAmethystModded](https://github.com/ModinMobileSTS/SlayTheAmethystModded)（杀戮尖塔 1 安卓启动器，MIT）。

- 应用名：**丝之歌启动器**
- Application ID：`dev.silksong.launcher`
- 版本：`1.3.0`

## GitHub 仓库简介（About）

> 《丝之歌》Android 原生启动器（非模拟器）：用自备的 Steam/GOG 正版文件在手机上编译运行；中文界面，支持 Steam 登录、云存档、BepInEx 模组与存档导入导出。不含游戏本体。

**一句话版本：** 用你自己的正版《丝之歌》，在 Android 上编译出原生版本，不再用模拟器。

**建议 Topics：** `android`、`hollow-knight`、`silksong`、`unity`、`il2cpp`、`android-port`、`launcher`、`steam`、`cloud-save`、`bepinex`、`chinese`

## 和上游相比改了什么

1. **界面**
   - 首页改成暗色卡片布局：开始游戏、Steam 与云存档、存档传输、模组、设置与日志；
     大按钮、圆角卡片、玫瑰色强调色，整体接近 Amethyst 的 Material 3 暗色风格。
   - 登录页改成纵向卡片布局，二维码在上、账号密码在下，竖屏也能正常使用。
   - 所有启动器 Activity 使用新的 `Theme.SilksongLauncher` 暗色主题。
2. **汉化**
   - 启动器界面、对话框、按钮、设置、首次启动/移植说明、模组与日志界面均为简体中文。
   - 游戏本身使用官方中文（由你导入的游戏本体决定）。
   - 引擎/Unity/IL2CPP 等底层工具输出的实时技术进度和日志仍保留英文，便于排查；
     顶层步骤标题、按钮和用户提示已经汉化。
3. **Steam / GOG**
   - 保留上游的 Steam 二维码/账号密码登录、GOG 登录、SteamPipe / GOG 下载游戏本体。
   - Steam Cloud 与 GOG 云存档；**自动下载/自动上传默认开启**，可在设置中关闭。
4. **云存档导入导出**
   - 首页新增「存档传输」卡片：
     - **导出存档**：把本机存档打包成 zip，通过系统文件选择器保存到任意位置。
     - **导入存档**：选择 zip 后确认即可恢复。导入会覆盖当前存档，导入前会把当前存档自动备份
       到应用内部目录 `save-backups/`；导入失败时会尝试自动还原。
   - 仍保留上云的「下载云存档 / 上传云存档」以及冲突时的三方选择。
5. **模组**
   - 继续支持 BepInEx 5 插件（Beta）：从文件夹安装、启用/停用、按需重新构建；界面与提示汉化。
6. **应用身份 / 构建**
   - 使用独立的包名、应用名和版本号，可以和上游版同时安装。
   - 本 Fork 在 arm64 手机上构建：由于 Android NDK 官方只提供 x86-64 主机工具链，
     `app/build.gradle.kts` 改为直接使用上游 2.5.0 APK 中编译好的两个小 JNI 库
     （`libmonojni.so`、`libdirectpresent.so`，MIT），C 源码没有改动。
   - Unity Android 播放器模块在部分网络下无法从官方 CDN 获取，因此为 APK 外壳编译准备了
     仅存在于编译期的 Unity API 存根（`tools/unity-player-stub/`）。**存根不会被打进 APK**；
     应用在设备上仍然从 Unity 官方源下载并 dex 真实的播放器类。
7. **Steam 登录体验（本 Fork 增强）**
   - 保留 Steam 二维码和账号密码登录；账号密码流程可选择「手动输入 Steam 令牌验证码」，
     用于在手机令牌确认方式下改为输入 5 位验证码。
   - 登录期间在 `:launcher` 进程运行低优先级前台保活服务并显示通知，切换到 Steam App
     获取验证码或确认后返回，登录会话不会因为后台进程被回收而中断。
   - 连接失败时在后台自动轮换 Steam CM 登录线路（自动、亚洲、美东、欧洲等），最长持续
     3 分钟；界面不显示线路选择，也不需要反复点击登录。只有 3 分钟后仍失败才显示错误；
     账号 / 密码错误会立即提示，不进入循环。
   - 二维码失败提示、账号 / 密码错误和尝试次数过多均已汉化；二维码位图改到后台线程生成，
     并优化像素填充。
8. **屏幕虚拟手柄（本 Fork 新增）**
   - 使用 `BilVaD1/SilksongAndroidFold`（MIT）的屏幕触控实现：左侧浮动摇杆、右侧动作按键，
     按键映射到游戏的 PC 默认键盘键位，不是重新设计的键位。
   - 按键与摇杆图案用豆包 Seedream 生成：白色镂空纹饰边框，配动作图标；不再使用纯文字圆按钮。
   - 设置中可打开/关闭「屏幕虚拟手柄」，默认开启；设置页提供「调整手柄布局与按键大小」：
     点选按钮后拖动位置，双指捏合或点 − / ＋ 调整大小，可一键重置为默认，完成后保存；下次启动游戏生效。
   - 游戏内自动检测实体手柄（蓝牙或有线，通过 InputManager）：手柄接入时隐藏虚拟手柄并松开触控按键，
     断开后恢复；启动器外层不显示检测状态或提示。
   - 设置中新增「体感振动源」（自动 / 仅手机 / 仅手柄）：自动模式在实体手柄接入后把游戏振动转到手柄，
     断开后恢复手机；也可固定使用手机或手柄。
   - 当前版本内置九个动作（跳跃、攻击、冲刺、施法、超冲、梦钉、背包、地图、暂停）；GameHub 主题导入尚未接入。

## 使用

1. 安装 APK，准备自己合法拥有的《Hollow Knight: Silksong》PC 版文件（Steam 的 Linux depot
   或 GOG 的 Linux 安装程序 `.sh`；Steam 的 Windows/macOS depot 不行）。
2. 首次移植会从 Unity 官方下载工具链，需要约 8 GB 空闲空间；以骁龙 8 Gen 2 为参考约
   20–30 分钟，具体取决于设备和网速。运行期间请保持应用在前台。
3. 也可以直接登录 Steam/GOG 让应用下载游戏本体并同步云存档。
4. 迁移存档：先在一台设备上「导出存档」，在另一台设备上「导入存档」；或者直接使用
   Steam Cloud / GOG 云存档自动同步。
5. 需要访问 Unity 官方下载源。若所在网络被重定向到无法提供该模块的镜像，
   请切换网络或使用代理/VPN 后再试。

> APK 不包含任何游戏文件、Unity 引擎或游戏资源；《Slay the Spire》《Hollow Knight: Silksong》
> 及相关商标归各自权利人所有。

## 构建（本机 arm64 手机）

已安装：JDK 17、Android SDK（platform 36、build-tools 36）、.NET 8 SDK、Gradle 8.11。
在 Ubuntu proot 中通过 qemu-x86_64 运行 `aapt2` / `zipalign` / `dexdump`。

```sh
# 1. 启动器 AAR
cd src/SilksongLauncher.Launcher
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64 \
  /root/gradle/gradle-8.11/bin/gradle --no-daemon \
  :app:assembleRelease :app:collectRuntimeDeps

# 2. 制作编译期 Unity 存根（见 tools/unity-player-stub/README.md）
#    放到 <player-root>/android/Variations/il2cpp/Release/Classes/classes.jar

# 3. 打包、对齐、签名
cd ../../..
ANDROID_SDK=/root/Android/Sdk JDK=/usr/lib/jvm/java-17-openjdk-arm64 \
  AP=<player-root>/android PKG=dev.silksong.launcher \
  bash tools/depot-to-apk/build.sh
```

在 x86-64 电脑上可以用官方方式重新启用 `externalNativeBuild` 并运行 `make player`
下载真实 Unity 模块，再用 `make dev` 构建；APK 的内容与本机方式相同（除调试签名外）。

## 许可与致谢

- 本 Fork 沿用上游 MIT 许可；版权声明与许可文本见 `LICENSE`、`NOTICE.md`。
- 感谢 [jakobkhansen/SilksongAndroid](https://github.com/jakobkhansen/SilksongAndroid)
  （整个移植与构建系统）、[ModinMobileSTS/SlayTheAmethystModded](https://github.com/ModinMobileSTS/SlayTheAmethystModded)
  （Steam 协议/云存档思路与界面风格参考），以及 JavaSteam、BepInEx、Mono、Unity 等开源/第三方组件。
- 本项目不隶属于 Team Cherry、Mega Crit、Unity、Valve 或 GOG。
