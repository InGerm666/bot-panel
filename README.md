# Bot Panel 假人看板

按 V 打开看板，用鼠标指挥 Carpet 假人，也可以放自己的常用指令。纯客户端 mod，Minecraft 26.3 + Fabric。

*A click-to-run board for Carpet bots and everyday commands. Client-side, Minecraft 26.3, Fabric. The UI follows the game language (Chinese or English).*

![假人页](docs/bots.png)

## 功能

- **照我的样子召唤**：假人出现在你的位置，朝向和你一样。你坐在矿车上时，等你下车它会自动坐上去。
- **看我看的地方**：假人对准你准星指着的那个点。
- **动作**：右键、左键，可以单次、一直按、定时；还有潜行、上下车、下线。
- **物品**：切换手持的格子、换到副手、扔出手上这组或所有东西。
- **搬运**：一组假人（默认 4 个）一键全部生成、全部消失、全部扔出，或者生成并卸货：来到你身边，扔出所有东西，马上消失。面板按服务器的实际状态走，延迟高也不会乱，也不会因为发指令太快被踢。名字和数量可以改。
- **记录点**：把假人的位置、朝向和一串操作存下来，下次一键恢复。操作可以在看板里增删、排序，中间可以加等待。每个世界、每个服务器分开存。
- **开关**：别的 mod 里不常用、又不想设快捷键的功能，放在一页里点一下开、再点一下关，开着的会亮。支持 [Tweakeroo](https://modrinth.com/mod/tweakeroo)、[TweakerMore](https://modrinth.com/mod/tweakermore) 和 [MiniHUD](https://modrinth.com/mod/minihud)，装了哪个就显示哪个的按钮，都没装就没有这一页。
- **tick 和飞行速度**：单人档的页面里有两个滑条，拖动或者填数字再点设置。tick 调低只让世界变慢，你自己照常走、照常飞。飞行速度只在单人档的创造模式生效，不写进存档。
- **自己的指令**：在看板里加按钮、改名、排序、分类。一个按钮可以依次执行多条指令。

![搬运页](docs/haul.png)

![开关页](docs/switches.png)

![滑条](docs/sliders.png)

![编辑记录点的操作](docs/steps.png)

## 安装

需要 [Fabric Loader](https://fabricmc.net/) 0.19.5 以上和 [Fabric API](https://modrinth.com/mod/fabric-api)。把 jar 放进 `mods` 文件夹。

假人功能需要服务器（或你的单人游戏）装了 [Carpet](https://modrinth.com/mod/carpet)，并且允许你用 `/player`。

## 配置

所有内容都在 `config/bot-panel.json`，每次打开看板都会重新读取，手动改完不用重启游戏。`language` 可以填 `zh`、`en` 或 `auto`。

指令里可以用这些占位符：

| 占位符 | 内容 |
|---|---|
| `{x}` `{y}` `{z}` | 我的坐标 |
| `{yaw}` `{pitch}` | 我的朝向 |
| `{lx}` `{ly}` `{lz}` | 我准星指着的点 |
| `{bot}` | 当前选中的假人 |

## 编译

需要 JDK 25：

```
./gradlew build
```

`./gradlew runClientGameTest` 会启动一个测试客户端，真的去点看板。把 Carpet 的 jar 放进 `libs-test/`，假人部分也会一起测；再放上 malilib、Tweakeroo、TweakerMore、MiniHUD、Litematica 和 Item Scroller，开关页也会测。

## License

MIT
