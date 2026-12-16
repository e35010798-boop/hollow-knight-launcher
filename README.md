# 丝之歌启动器（Silksong Launcher）

在 Android 上原生运行你自己拥有的《Hollow Knight: Silksong》，不需要模拟器。

<p align="center">
  <img src="docs/icon.png" alt="丝之歌启动器图标" width="160" />
  <br />
  <em>图标与原始设计素材来自上游项目；感谢 Kaz Kirigiri。</em>
</p>

- 原生 ARM64，不是模拟器：游戏用 IL2CPP 编译到 arm64，并使用 Vulkan 着色器
- 登录 Steam / GOG 下载游戏文件，或导入自己电脑上的 Linux 版游戏文件
- 首次在手机上构建原生版本（约 20–30 分钟，以骁龙 8 Gen 2 为参考），之后直接启动
- 中文界面与暗色卡片式首页；Steam / GOG 云存档；存档 zip 导入导出
- 支持 BepInEx 5 模组（Beta）
- 屏幕虚拟手柄：无需实体手柄即可触控游玩
- 需要 Android 8+ / arm64，并自备正版游戏；APK 不含游戏本体、Unity 引擎或任何游戏资源

**当前版本下载：** [GitHub Releases v1.0.5](https://github.com/e35010798-boop/silksong-launcher/releases/tag/v1.0.5)

**详细改动与构建说明：** [FORK.md](FORK.md)  
**本项目基于：** [jakobkhansen/SilksongAndroid](https://github.com/jakobkhansen/SilksongAndroid)（MIT）的中文增强 Fork，界面风格参考 [Slay the Amethyst](https://github.com/ModinMobileSTS/SlayTheAmethystModded)。

> 本项目不是 Team Cherry、Valve、GOG、Unity 或 Mega Crit 的官方项目。
> 《Hollow Knight: Silksong》的代码、美术与音频归 Team Cherry 所有；本仓库不包含这些内容。

## 功能

- **双屏支持**：实现了游戏内菜单的完整双屏界面，可看地图、使用道具、更换纹章等
- **Steam / GOG 集成（可选）**：登录后由应用下载游戏文件并同步云存档
- **高性能**：IL2CPP 编译为原生 arm64，并使用 Vulkan
- **开源合规**：可手动提供自己的游戏文件，也可登录 Steam / GOG 让应用下载
- **设备上编译**：下载 APK 并放入游戏文件，移植过程在手机上进行（骁龙 8 Gen 2 约 20–30 分钟）
- **模组支持（Beta）**：支持 BepInEx 5 插件和配置菜单
- **便捷设置**：跳过开场、调整分辨率、自动上传/下载云存档等
- **单屏也玩**：单屏 Android 设备同样可用

## 下载与安装

1. 从 [Releases](https://github.com/e35010798-boop/silksong-launcher/releases/tag/v1.0.5) 下载最新 APK 并安装。
2. 准备你的正版游戏文件：
   - 登录 Steam 或 GOG，让应用下载；
   - 或把自己 PC 上的 Linux 版游戏文件复制到手机；
   - 也可提供 GOG 的 Linux 安装程序 `.sh`，应用会自行解开。
3. 按应用内提示开始移植，等待完成。
4. 进入游戏。

上游在 AYN Thor 和 Retroid Pocket Flip 2 上测试过；其他 Android 设备通常也可用。若你的设备无法运行，欢迎反馈。

### 手动提供 Steam 的 Linux 文件

如果不想在手机上登录 Steam，可以在电脑上用
[DepotDownloader](https://github.com/SteamRE/DepotDownloader) 下载游戏的 **Linux** depot：

```sh
DepotDownloader -app 1030300 -depot 1030303 -username <你的账号> -password <你的密码> -dir silksong
```

注意：Windows（1030301）和 macOS（1030302）的 depot 不适用，应用会拒绝。把整个 `silksong` 文件夹复制到手机存储中，然后在应用里选择“手动提供”，选中这个文件夹：

```text
silksong/                          ← 选择这一层
├── Hollow Knight Silksong.x86_64
├── UnityPlayer.so
└── Hollow Knight Silksong_Data/
    ├── Managed/
    ├── MonoBleedingEdge/
    ├── Plugins/
    ├── Resources/
    ├── StreamingAssets/
    ├── globalgamemanagers
    ├── resources.assets
    └── ...
```

开始移植时，应用会把游戏文件复制到自己的存储目录，因此需要约 **8 GB** 的可用空间。移植完成后就不再需要这份原始文件，可以删除以释放空间。

如果使用 GOG 的 Linux 安装程序（`hollow_knight_silksong_<版本>.sh`），把它复制到手机，在应用里选择“手动提供 → GOG 的 Linux 安装程序”，选中 `.sh` 文件即可。不要自己运行或解包安装程序，应用会处理。

### 在手机上登录 Steam 下载

应用支持两种 Steam 登录方式：

- **二维码**：用 Steam 手机 App 扫描登录二维码
- **账号密码**：输入账号名和密码，按 Steam 要求完成确认

如果账号启用了 Steam 手机令牌，但你想手动输入 5 位验证码，可勾选 **「手动输入 Steam 令牌验证码」**，再输入账号密码并点击登录。

登录过程中切到 Steam App 拿验证码或确认时，启动器会显示一条低优先级通知并保持登录进程存活；返回应用后会话继续。登录异常时会自动在后台切换不同的 Steam CM 线路重试，最多持续 3 分钟；界面不显示具体线路，也不需要你反复点登录。**只有所有线路都失败后**才会显示网络错误。

使用 VPN 或加速器时，请确保它确实代理了本应用；部分网络需要全局模式才能连接 Steam CM。登录成功后，Steam / GOG 的 refresh token 只保存在本机，用于后续云存档等功能。

## 更新游戏

当《丝之歌》发布更新时：

1. 打开 **设置 → 重置并重新移植**，勾选 **同时删除游戏文件**。
2. 重新从 Steam / GOG 下载游戏，或选择带新 Linux 文件的文件夹 / GOG 安装程序。
3. 点击 **开始移植**。

存档和 Steam / GOG 登录信息会保留；应用设置和游戏内设置会重置。

## 释放空间

游戏移植完成后，可在 **设置 → 清除构建缓存** 中删除移植工具（Unity、C++ 编译器和 Android sysroot，下载体积约 1.4 GB）及 C++ 编译缓存。游戏仍可正常运行；下次重新移植或重建时会重新下载工具并编译，所需时间会更长。

## 存档与云存档

### Steam Cloud / GOG 云存档

登录 Steam 或 GOG 后，可使用对应账号的云存档。游戏前拉取、游戏后上传，或者让启动器自动完成（本 Fork 默认开启自动下载和自动上传，可在设置中关闭）。

同一时间只能使用一个账号的云存档：登录 Steam 会自动退出 GOG，反之亦然，包括为了下载游戏而登录时。要切换账号，请先退出当前账号再登录另一个。

### 本地存档导入导出

首页的 **「存档传输」** 提供：

- **导出存档**：把本机存档打包为 zip，用系统文件选择器保存到任意位置
- **导入存档**：选择 zip 后确认恢复；导入前会把当前存档自动备份到应用内部的 `save-backups/`，导入失败时会尝试还原

## 模组支持（Beta）

支持 BepInEx 5 插件，但由于游戏最终会编译为 C++ 代码，安装或移除模组后需要重新构建；启用和停用模组不需要重新构建。

1. 在启动器中打开 **模组**，点击 **从文件夹安装模组**，选择模组下载时的文件夹。
2. 应用会询问是否立即重新构建；也可以稍后在模组页触发。
3. 首次启动后，配置文件会出现在 `mods/config`。

模组页会列出找到的模组，标记为“已构建”或“未构建”，并说明成功应用的补丁以及无法应用的补丁。重新构建是增量式的，安装新模组通常不会太久。

**不支持的情况**：transpiler、运行时计算的补丁目标、`Reflection.Emit`，以及运行时才发现的 DLL。游戏运行时已经没有 IL，不能在这些阶段打补丁。应用会在构建开始前列出无法应用的补丁；缺少必要 API 或依赖的插件会被标记失败，而不会拖垮其他模组。

### 配置菜单

需要设置项的模组通常要求安装 [BepInEx 的 Configuration Manager](https://github.com/BepInEx/BepInEx.ConfigurationManager/releases)。按安装普通模组的方式安装它即可。

在游戏内按 **L3 + R3** 打开配置菜单；这个快捷键位于 `mods/config/BepInEx.cfg`，也可以在高级设置中找到。

### 上游测试过的模组

以下模组在上游项目的设备上构建并游玩过；链接指向下载页面，供参考：

- [BepInEx 5 + Configuration Manager](https://www.nexusmods.com/hollowknightsilksong/mods/26)（只有配置菜单需要）
- [AutoMap](https://www.nexusmods.com/hollowknightsilksong/mods/31)
- [SaveScopedConfig](https://www.nexusmods.com/hollowknightsilksong/mods/1123)（AutoMap 需要）
- [Bonfire Teleport](https://www.nexusmods.com/hollowknightsilksong/mods/156)
- [Stakes of Marika – Rebirth Anywhere](https://www.nexusmods.com/hollowknightsilksong/mods/46)（部分支持，没有自定义保存点）
- [Healthbar & Damage Show](https://www.nexusmods.com/hollowknightsilksong/mods/28)
- [Completionist Map](https://www.nexusmods.com/hollowknightsilksong/mods/675)

如果某个模组无法使用，欢迎反馈，但无法保证所有模组都能支持。

## 本 Fork 的中文界面与登录改进

本 Fork 在上游基础上增加了：

- 简体中文界面和暗色 Amethyst 风格卡片式布局
- 屏幕虚拟手柄（默认开启，可在设置关闭）：使用 `BilVaD1/SilksongAndroidFold`（MIT）的触控层和键位，映射到游戏的 PC 默认键盘键位；按键与摇杆图案用豆包 Seedream 生成，白色镂空纹饰风格；设置中可打开布局编辑器，拖动调整位置、缩放调整按键大小并可重置；游戏内检测到实体手柄（蓝牙/有线）会自动隐藏虚拟手柄；设置中可选体感振动源（自动/手机/手柄），自动模式下接入的手柄会接管游戏振动
- 首页「存档传输」：本地存档 zip 导入导出
- 自动云同步默认开启
- Steam 二维码在后台线程生成；网络失败时提供中文提示和重试按钮
- 账号名 / 密码错误、尝试次数过多的中文提示
- 可选的 Steam 令牌验证码手动输入
- 登录期间的前台保活服务，以及后台自动切换 Steam CM 线路
- 独立的包名 `dev.silksong.launcher`，可与上游版本同时安装

更完整的改动清单和 arm64 手机上的构建方式见 [FORK.md](FORK.md)。

## 从源码构建

上游的常规构建流程需要 Android SDK、JDK 17+ 和 .NET 8 SDK：

```bash
make player     # 首次：下载 Unity Android Player 模块（约 642 MB）
make surgery    # 首次：构建 bundle-surgery
make dev        # 重新构建、打包并安装
```

在 Windows 上请使用 Git Bash；`make docker-apk` 可在容器中完成同样的构建。完整开发说明见 [COPILOT.md](COPILOT.md)。

本 Fork 的构建环境与改动（包括没有 Android NDK 时在 arm64 手机上使用的预编译 JNI 库和编译期 Unity API 存根）见 [FORK.md](FORK.md)。

## 许可证与致谢

- 代码采用 **MIT** 许可证；见 [LICENSE](LICENSE)。本 Fork 的版权与上游版权行都保留在其中。
- APK 中的第三方开源组件及其许可证见 [NOTICE.md](NOTICE.md)。
- 本仓库及其 APK **不包含游戏内容或 Unity 引擎**。Silksong 的代码、美术和音频归 Team Cherry 所有；APK 只是一个构建系统，会在你自己的设备上使用你自己的游戏文件进行编译。
- 感谢 [jakobkhansen/SilksongAndroid](https://github.com/jakobkhansen/SilksongAndroid) 提供整套移植与构建系统，感谢
  [ModinMobileSTS/SlayTheAmethystModded](https://github.com/ModinMobileSTS/SlayTheAmethystModded) 提供界面风格和实现思路参考，以及 JavaSteam、BepInEx、Mono、Unity 等第三方组件。
- 图标和原始设计素材来自上游；感谢 Kaz Kirigiri。  
- 本项目的开发、汉化和文档使用了 AI 辅助；发布前由维护者检查。

## 问题反馈

使用中遇到问题，请在 [Issues](https://github.com/e35010798-boop/silksong-launcher/issues) 反馈，并尽量附上：

- 手机型号、Android 版本
- 应用版本和安装来源
- 出错前执行了哪一步
- 首页「查看日志」中的相关片段（请先确认不含个人敏感信息）

当前发布版本使用调试签名；由于签名与之前的测试版一致，可以直接覆盖安装。若以后计划长期公开发布，建议固定发布签名密钥。
