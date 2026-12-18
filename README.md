# Flux Networks · Minecraft 26.3

Community NeoForge port of [SonarSonic/Flux-Networks](https://github.com/SonarSonic/Flux-Networks) by buyun14. This branch targets **Minecraft 26.3, NeoForge 26.3.0.119 and Java 25**.

[Download the alpha](https://github.com/buyun14/Flux-Networks/releases/tag/v9.0.0-alpha.1%2Bmc26.3) · [Test report](docs/TESTING.md) · [Changelog](changelogs.md)

**新世界测试版**。在客户端和服务端的 `mods` 目录放入相同的 NeoForge 主 JAR。无需安装源码包、Modern UI 或其他模组。此版使用新的存档格式，无法导入旧版通量网络。请使用新世界，保留原存档备份。

![通量网络统计](docs/screenshots/statistics-zh.png)

## 快速上手

1. 在基岩或通量方块上方留一格空气，再放黑曜石。将红石粉丢入空隙，左键敲击黑曜石，收集通量粉尘。
2. 将通量网络输入点接到能主动输出 FE 的电源，将通量网络接入点接到耗能机器。右键设备，新建网络或选择同一网络。跨维度传输需要两端区块都处于加载状态。
3. 可接入三级储能。调整优先级和传输上限后点应用。设备启用区块加载时会保留所在区块，断开网络或拆除设备即可释放。服务端可关闭该功能。
4. 每个网络最多有一台控制器。接入后，打开无线充电页，选择要充电的物品栏并应用。每名玩家同时选用一个充电网络。
5. 用配置器潜行右键复制设置，右键目标粘贴，右键空气远程管理。将配置器或已配置的设备单独放进合成栏可清空配置，储能保留。
6. 公开网络允许所有人操作设备。密码网络在验证后保留成员身份，更换密码后如需撤权，请在成员页移除该玩家。私有网络由管理员添加在线玩家。

[创建设备网络](docs/screenshots/create-zh.png) · [设备列表](docs/screenshots/devices-zh.png) · [无线充电](docs/screenshots/wireless-zh.png) · [Mekanism 联调](docs/screenshots/mekanism.png)

## Getting started

Install the same NeoForge mod JAR on both sides. Use a fresh world. This alpha has a new save format and does not import previous Flux Networks data.

Drop redstone into a one-block gap between bedrock or a flux block below and obsidian above. Left-click the obsidian to make flux dust. Attach a plug to a source that pushes FE and a point to a consumer. Select the same network on both ends. Keep both chunks loaded for interdimensional transfer.

Add storage for buffering and a single controller for [wireless charging](docs/screenshots/wireless-en.png). Sneak-use the configurator to copy, use it on a block to paste or use it in air for remote access. Craft a configured item alone to clear its settings while retaining stored energy.

Server admins can limit network creation, disable chunk loading, configure storage capacities and rates or disable superadmin access in `config/fluxnetworks-synced.toml`. The administrator command is `/fluxnetworks superadmin <targets> <true|false>`. This grants broad device access, including filling storage with the admin configurator.

## Development

The `common` module uses vanilla Minecraft and owns scheduling, network data, permissions, protocol and screens. The `neoforge` module provides block and item registration, transactional FE adapters, chunk tickets, rendering and optional integrations. The NeoForge jar includes the common code. Fabric is outside this release.

```sh
./gradlew clean build
./gradlew :neoforge:runGameTestServer
./gradlew :common:benchmark
./gradlew :neoforge:runClient
```

Use JDK 25. Find the installable file under `neoforge/build/libs/`. Optional integration APIs are compile-only. For client testing place matching runtime mods in `neoforge/run/mods/`.

## Credits and license

Flux Networks © 2017–2021 SonarSonic, BloCamLimb and contributors. See the [MIT license](LICENSE). The upstream project separately credits its 2019–2021 GUI designs and resources to BloCamLimb under [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/). This port implements new screens with Minecraft widgets and does not package the old GUI textures. Unbound and Turrets informed the layout and platform split.
