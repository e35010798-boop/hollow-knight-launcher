# 空洞骑士启动器（Hollow Knight Launcher，测试版）

在 Android 手机上，用你自己拥有的 **Hollow Knight 1.5.12620** Steam 文件运行游戏。启动器界面沿用我们做的中文丝之歌启动器，游戏后端使用现成的 Android 原生移植 [igawa6/dualsouls](https://github.com/igawa6/dualsouls) 1.0.3。

> 这是个人测试项目，不是 Team Cherry 的官方产品。
> 《Hollow Knight》的代码、美术与音频归 Team Cherry 所有。

## 当前版本与状态

- 当前测试版：`0.1.9`
- 应用包名：`dev.hollowknight.launcher`
- 桌面只显示一个入口：
  - **空洞骑士启动器**：主界面；游戏文件的下载和重新下载在 **设置 → 游戏文件（Steam）**，首次缺少游戏数据时“开始游戏”会自动进入对应页面。
- 正常启动游戏不会再进入双魂后端；需要时可在 **设置 → 进入双魂后端** 手动进入 Hub。

### 已经实现

- 中文暗色卡片式启动器界面，使用 PC 版原图标；桌面只保留一个入口
- Steam 登录（二维码/账号密码）与 Hollow Knight Windows depot 367521 下载
  - Steam App ID：367520
  - 游戏版本：1.5.12620
- 下载完成后自动下载双魂数据补丁（`hk-android-gog.xdelta`，约 882MB，来自 dualsouls 1.0.3 release）
- 自动在本机编译 OBB，并显示“准备文件 → 编译数据 → 校验 → 安装”的进度；不需要手动选择文件夹
- 已有 OBB 时，主界面“开始游戏”直接进入空洞骑士，自动跳过 Hub
- Steam 云存档：同步 4 个存档槽的 `userN.dat` 和 `userN_1.5.12620.dat`，支持手动拉取/上传、启动前自动拉取、退出后自动上传和冲突选择
  - 上传前会确认是否可能覆盖已有云存档
  - 上传后读回并逐字节校验；失败时后台自动切换 Steam 线路重传，校验通过后才提示成功（上传静默容错）
- 本地存档传输：导出/导入 zip；导入前自动备份，只覆盖压缩包中的存档槽，并自动补齐版本后缀文件
- 游戏壳沿用本项目的 Android 层：
  - 虚拟手柄叠加层（图片按键、摇杆、布局与大小编辑器）
  - 实体蓝牙/有线手柄检测与虚拟手柄自动隐藏
- 设置里保留“进入双魂后端”，用于手动进入 Hub 的 Save Files、Skins、Mod menu 等功能

### 已知限制 / 尚未适配

- 只支持 **Hollow Knight 1.5.12620** 的文件；Steam 更新游戏后需要同步更新双魂补丁和清单。
- 没有接 GOG 下载。
- 云存档目前只支持 Steam；`shared.dat`、`.bak` 和 Mods 不参与 Steam 云同步。
- **Mods 与皮肤**：首页的 Mods 按钮尚未适配，请在“设置 → 进入双魂后端”的 Hub 里使用自带的 Mod menu / Skins。
- 双魂的游戏内触摸/手柄使用该移植自带的实现；我们的虚拟手柄叠加层已能显示，但按键映射和与双魂自带触摸层的同时启用仍需要继续实测。
- 双魂自带的振动逻辑会同时驱动手机振动器和外接手柄；首页的“体感振动源（仅手机/仅手柄）”尚未控制到空洞骑士后端。
- 首页“设置”中仍有一些丝之歌专用选项，在空洞骑士上不生效或未验证。
- 静默容错只处理仍然可以继续操作的情况；如果 Steam 登录本身已经失效，仍会退出登录。
- 构建需要外部 Unity 6000.0.61f1 Android player 模块；本项目没有把它和双魂运行时二进制提交进 git。

## 安装与使用

测试 APK 在仓库的 **Releases** 中。

1. 安装 APK（与丝之歌启动器包名不同，可共存）。
2. 首次没有游戏数据时，点主界面的 **开始游戏**；也可以从 **设置 → 游戏文件（Steam）** 重新下载。登录拥有 Hollow Knight 的 Steam 账号。
   - 如果已有从其他来源准备好的游戏文件，也可以放在 `Download/DSH-Go/HollowKnightPC` 或应用自己的 depot 目录中；程序会检查 `hollow_knight_Data`/`Hollow Knight_Data`。
3. 下载游戏本体。下载完成后会进入本地编译进度页；缺少补丁时会自动下载。
4. 编译完成后可点“开始游戏”，或回到主界面点“开始游戏”。

### Steam 云存档与本地存档传输

- 首页“Steam 与云存档”中的按钮可手动下载/上传；自动下载和自动上传开关在设置中。上传前会提示可能覆盖云端存档。
- 上传成功后，应用会在后台读回云文件并逐字节校验；如果校验失败会自动换线路重传，全部通过后才显示成功。
- “存档传输”可以导出/导入 zip：导入前会自动备份，只覆盖压缩包中出现的槽位，并补齐版本后缀文件。

> 双魂项目（igawa6/dualsouls）的**源代码**是 MIT 开源；但 MIT 只覆盖他们自己写的源文件。它的发行 APK 还包含 Team Cherry 的编译游戏代码（`libil2cpp.so`、`global-metadata.dat`），他们自己的 REDISTRIBUTION-AUDIT 把这类发行包标为“Gray — published knowingly”。所以“双魂开源”不等于“发行 APK 里的所有内容都可以随意再分发”。

## 从源码构建

依赖：

- JDK 17、Android SDK（本项目使用 build-tools 36 / compileSdk 36）
- Unity 6000.0.61f1 Android player 模块（和丝之歌启动器构建环境相同）
- 双魂 1.0.3 安卓运行时 APK（`tools/fetch-dualsouls.sh` 可下载并校验 SHA-256）

```sh
# 1. 获取双魂运行时
bash tools/fetch-dualsouls.sh

# 2. 构建启动器 AAR
cd src/SilksongLauncher.Launcher
gradle :app:assembleRelease :app:collectRuntimeDeps

# 3. 合成 APK
cd ../..
AP=/path/to/unity-player/android \
HK_BACKEND_APK="$PWD/build/dualsouls-v1.0.3-thor-arm64.apk" \
ANDROID_SDK=/path/to/Android/Sdk \
JDK=/path/to/jdk-17 \
bash tools/depot-to-apk/build.sh
```

本测试版 APK 的来源和改动说明见 [INTEGRATION.md](INTEGRATION.md)。

## 致谢与许可

- 启动器界面与基础：本仓库的丝之歌启动器 fork（MIT）与上游 [jakobkhansen/SilksongAndroid](https://github.com/jakobkhansen/SilksongAndroid)
- Hollow Knight 安卓运行时与补丁：[igawa6/dualsouls](https://github.com/igawa6/dualsouls)（MIT 源文件；release APK 含 Team Cherry 编译产物）
- 虚拟手柄：基于 BilVaD1/SilksongAndroidFold 的 MIT 代码
- xdelta3 3.3.0（Apache-2.0）与 liblzma 5.8.5（0BSD）仅用于应用本地补丁解码，许可文本在 `third_party/`
- 第三方组件见 [NOTICE.md](NOTICE.md)
