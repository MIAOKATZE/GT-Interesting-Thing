简体中文 · [English](./README.en.md)

<p align="center">
  <a href="README/GTIT.png"><img src="README/GTIT.png" width="640" alt="GTIT"></a>
</p>

<h1 align="center">GT-Interesting-Thing</h1>
<p align="center"><strong><em>GTNH 趣味道具、猫猫售货机、次元口袋、饰品戒指与实用 QoL 模组</em></strong></p>

<p align="center">
  <a href="LICENSE"><img alt="代码许可 AGPL-3.0" src="https://img.shields.io/badge/License-AGPL--3.0-blue.svg"></a>
  <img alt="Minecraft 1.7.10" src="https://img.shields.io/badge/Minecraft-1.7.10-blue.svg">
  <img alt="Forge 10.13.4.1614" src="https://img.shields.io/badge/Forge-10.13.4.1614-blue.svg">
  <a href="https://github.com/GTNewHorizons/GT-New-Horizons-Modpack"><img alt="GTNH 2.9.0–2.9.3" src="https://img.shields.io/badge/GTNH-2.9.0--2.9.3-orange.svg"></a>
  <img alt="GTIT 最新版本" src="https://img.shields.io/github/v/release/MIAOKATZE/GT-Interesting-Thing?label=GTIT&amp;color=green">
</p>

<p align="center">
  <a href="https://github.com/MIAOKATZE/GT-Interesting-Thing/releases/latest">下载发布版</a> ·
  <a href="https://miaokatze.com/guide/gtit">中文 Wiki</a> ·
  <a href="https://miaokatze.com/entry/gtit-6cf47ac7f0a2">猫猫售货机</a> ·
  <a href="https://miaokatze.com/entry/gtit-d7c3ccc51603">猫猫次元口袋</a>
</p>

## 基本信息

**GT-Interesting-Thing (GTIT)** 是为 GTNH 打造的综合趣味与实用模组，涵盖猫猫售货机 V2 多方块生态（贸易、签到、抽奖、邮件）、猫猫次元口袋、浮空与探矿核心、猫猫无限存储单元、Baubles 10 格戒指栏与 8 枚功能戒指、新手宝箱与礼包中心、单人周目轮回以及 GT5U 机器音效静音。详细配置与指令见 [中文 Wiki](https://miaokatze.com/guide/gtit)。

| 项目 | 说明 |
| --- | --- |
| **当前版本** | `v2.1.51`（[最新发布版](https://github.com/MIAOKATZE/GT-Interesting-Thing/releases/latest)） |
| **目标整包** | GTNH **2.9.0–2.9.3**（主测 **2.9.3**） |
| **游戏与加载器** | Minecraft **1.7.10** · Forge **10.13.4.1614** |
| **安装位置** | **客户端与服务端均需安装**（请使用普通运行包，切勿安装 `-dev` / `-sources`） |
| **必需前置** | [MIAOKATZE Core](https://github.com/MIAOKATZE/MIAOKATZE-Core) **1.0.9**（最低）、GregTech、VendingMachine `0.4.103+` |

## 猫猫售货机 V2

基于 GT5U 独立实现的 `5×4×2` 多方块商店，配备 **ME 上行链路仓**直连 AE2 仓库自动扣货/出货。内置**猫猫币**与**闪烁猫猫币**双币种团队钱包（钓鱼亦有概率掉落），支持 BetterQuesting 任务解锁货架、多重/矿词匹配、游戏内可视化编辑以及**猫猫贸易机便携终端**跨维度访问。

<p align="center">
  <a href="README/renders/neko-vending-structure.png"><img src="README/renders/neko-vending-structure.png" height="270" alt="猫猫售货机完整柜体"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/screenshots/v2.0.20/me-uplink-connection.png"><img src="README/screenshots/v2.0.20/me-uplink-connection.png" height="270" alt="ME 上行链路仓与 AE 网络"></a><br>
  <em>5 × 4 × 2 完整柜体 · ME 上行链路仓直连 AE2 网络</em>
</p>

<p align="center">
  <a href="README/ui/trade-zh.png"><img src="README/ui/trade-zh.png" width="760" alt="猫猫售货机交易界面"></a><br>
  <em>贸易界面 · 自定义货架、库存与 MiaoVision 出货区</em>
</p>

<p align="center">
  <a href="README/items/miao_coin.webp"><img src="README/items/miao_coin.webp" height="64" alt="猫猫币"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_vending_terminal.webp"><img src="README/items/neko_vending_terminal.webp" height="64" alt="猫猫贸易机便携终端"></a><br>
  <em>猫猫币 · 猫猫贸易机便携终端</em>
</p>

### 每日签到、抽奖与邮件

- **每日签到**：连续签到累计爪印与 **7 / 14 / 30 天**里程碑宝箱，并附带在线时长奖励。
- **抽奖系统**：支持自定义奖池、保底计数、单抽/十连与 MiaoVision 出货展示。
- **邮件系统**：支持带附件的玩家/系统来信、首登奖励模板与全服一次性活动奖励，另附游戏内服务器管理终端。

<p align="center">
  <a href="README/items/gui-signin-paw_stamp.webp"><img src="README/items/gui-signin-paw_stamp.webp" height="60" alt="签到爪印"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-signin-chest_7.webp"><img src="README/items/gui-signin-chest_7.webp" height="60" alt="7 天木制宝箱"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-signin-chest_14.webp"><img src="README/items/gui-signin-chest_14.webp" height="60" alt="14 天缎带宝箱"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-signin-chest_30.webp"><img src="README/items/gui-signin-chest_30.webp" height="60" alt="30 天金色宝箱"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-mail-write.webp"><img src="README/items/gui-mail-write.webp" height="60" alt="写邮件"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-mail-icon_unread.webp"><img src="README/items/gui-mail-icon_unread.webp" height="60" alt="未读邮件"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-mail-icon_read.webp"><img src="README/items/gui-mail-icon_read.webp" height="60" alt="已读邮件"></a><br>
  <em>签到爪印 · 7/14/30 天签到宝箱 · 邮件与附件</em>
</p>

<p align="center">
  <a href="README/ui/lottery-zh.png"><img src="README/ui/lottery-zh.png" width="760" alt="抽奖转盘与奖池"></a><br>
  <em>自定义抽奖转盘 · 保底进度与奖池预览</em>
</p>

## 猫猫次元口袋

可随身佩戴的便携多维容器，同时容纳**五排物品、流体储罐与十二种源质**，具备合口、张口、工作高亮四种外观状态。

<p align="center">
  <a href="README/items/neko_dimension_pocket.webp"><img src="README/items/neko_dimension_pocket.webp" height="64" alt="猫猫次元口袋"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_dimension_pocket_open.webp"><img src="README/items/neko_dimension_pocket_open.webp" height="64" alt="张开袋口"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_dimension_pocket_work.webp"><img src="README/items/neko_dimension_pocket_work.webp" height="64" alt="工作高亮"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_dimension_pocket_work_open.webp"><img src="README/items/neko_dimension_pocket_work_open.webp" height="64" alt="工作开启"></a><br>
  <em>默认 · 开启 · 工作高亮 · 工作开启</em>
</p>

<p align="center">
  <a href="README/ui/pocket-zh.png"><img src="README/ui/pocket-zh.png" width="680" alt="次元口袋界面"></a><br>
  <em>猫猫次元口袋 · 流体储罐、五排物品栏与十二种源质栏</em>
</p>

## 浮空、探矿与无限存储

- **浮空核心**：消耗食物维持飞行。
- **电力浮空核心**：消耗电量维持飞行。
- **念力共振探矿核心**：在旅行地图直接标出 **19 × 19 区块**内的矿脉与地下流体。
- **猫猫无限存储单元**：仅占 ME 驱动器 **1 个槽位**，即可同时存储物品、流体与整合包支持的源质，支持超大数量精确计数。

<p align="center">
  <a href="README/items/float_core.webp"><img src="README/items/float_core.webp" height="68" alt="浮空核心"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/electric_float_core.webp"><img src="README/items/electric_float_core.webp" height="68" alt="电力浮空核心"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/telekinesis_ore_scanner_core.webp"><img src="README/items/telekinesis_ore_scanner_core.webp" height="68" alt="念力共振探矿核心"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_infinity_unit.webp"><img src="README/items/neko_infinity_unit.webp" height="68" alt="猫猫无限存储单元"></a><br>
  <em>浮空核心 · 电力浮空核心 · 念力共振探矿核心 · 猫猫无限存储单元</em>
</p>

## Baubles 戒指栏扩展与八枚戒指

将 Baubles 戒指栏从 **2 格扩展到 10 格**（每手 5 枚），并新增 8 枚功能戒指：

- **遥握**（增加交互距离）· **凌步**（自动跨上 1 格）· **御风**（创造式飞行）· **饕餮**（持续回复饱食度）
- **磐躯**（+10 颗生命值上限）· **龙息**（抗火与夜视）· **裂山**（力量与急迫）· **疾风**（移速与跳跃提升）

<p align="center">
  <a href="README/items/ring_distant_grasp.webp"><img src="README/items/ring_distant_grasp.webp" height="64" alt="戒指·遥握"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_skywalk.webp"><img src="README/items/ring_skywalk.webp" height="64" alt="戒指·凌步"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_windrider.webp"><img src="README/items/ring_windrider.webp" height="64" alt="戒指·御风"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_gluttony.webp"><img src="README/items/ring_gluttony.webp" height="64" alt="戒指·饕餮"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_ironheart.webp"><img src="README/items/ring_ironheart.webp" height="64" alt="戒指·磐躯"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_dragon_breath.webp"><img src="README/items/ring_dragon_breath.webp" height="64" alt="戒指·龙息"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_mountainbreaker.webp"><img src="README/items/ring_mountainbreaker.webp" height="64" alt="戒指·裂山"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_tempest.webp"><img src="README/items/ring_tempest.webp" height="64" alt="戒指·疾风"></a><br>
  <em>遥握 · 凌步 · 御风 · 饕餮 · 磐躯 · 龙息 · 裂山 · 疾风</em>
</p>

## 新手宝箱与礼包中心

新世界提供固定物资与随机惊喜组成的**新手宝箱**；礼包中心按 BetterQuesting 进度解锁从**蒸汽到 LuV** 共 **7 份时代礼包**，并提供节庆与四季主题礼盒。

<p align="center">
  <a href="README/items/starter_gift.webp"><img src="README/items/starter_gift.webp" height="60" alt="新手宝箱"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-mail.webp"><img src="README/items/gifts-mail.webp" height="60" alt="猫爪快递礼盒"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-birthday.webp"><img src="README/items/gifts-birthday.webp" height="60" alt="生日蛋糕礼盒"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-lottery.webp"><img src="README/items/gifts-lottery.webp" height="60" alt="幸运抽奖礼盒"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-festival.webp"><img src="README/items/gifts-festival.webp" height="60" alt="节庆灯笼礼盒"></a><br>
  <em>新手宝箱 · 猫爪快递 · 生日蛋糕 · 幸运抽奖 · 节庆灯笼</em>
</p>

<p align="center">
  <a href="README/items/gifts-spring.webp"><img src="README/items/gifts-spring.webp" height="60" alt="春日繁花礼盒"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-summer.webp"><img src="README/items/gifts-summer.webp" height="60" alt="夏日青柠礼盒"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-autumn.webp"><img src="README/items/gifts-autumn.webp" height="60" alt="秋日南瓜礼盒"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-winter.webp"><img src="README/items/gifts-winter.webp" height="60" alt="暖冬雪花礼盒"></a><br>
  <em>春日繁花 · 夏日青柠 · 秋日南瓜 · 暖冬雪花</em>
</p>

## 周目轮回

面向**单人世界（不含局域网）**的可选硬核玩法：通过**轮回水晶**按蒸汽至 MAX 进度解锁最多 **16 叠**跨周目寄存栏位；触发轮回会永久删除原存档，寄存物不保留附魔等自定义数据。

<p align="center">
  <a href="README/items/reincarnation_crystal.webp"><img src="README/items/reincarnation_crystal.webp" height="68" alt="轮回水晶"></a><br>
  <em>轮回水晶</em>
</p>

<p align="center">
  <a href="README/ui/reincarnation-zh.png"><img src="README/ui/reincarnation-zh.png" width="580" alt="周目轮回寄存栏"></a><br>
  <em>两行寄存格（蒸汽 → MAX），最多 16 叠跨周目纪念品</em>
</p>

## 机器音效静音（QoL）

通过 `config/gtit/gtit_mute.json` 提供两项独立静音开关（默认均关闭）：

- **`mute_machine_working_sounds`**：新放置机器默认静音（涵盖砖高炉火焰音、黑洞压缩机循环音），仍可在单机 GUI 中取消静音。
- **`extra_mute`**：强制拦截无静音按钮机器的音效，包括锅炉满罐排汽音、锅炉沸腾/加热循环音、流体管道蒸汽泄漏音。

## 许可证与致谢

代码采用 [AGPLv3](LICENSE) 及[合理附加条款](AGPL-ADDITIONAL-TERMS.zh-CN.md)，指定独立素材采用 [CC BY-NC-ND 4.0](ASSET-LICENSE.zh-CN.md)。两项许可自 v2.1.11 起分别适用，既有有效授权不受影响。[署名、第三方例外与合规声明](NOTICE.zh-CN.md) · [素材范围](LICENSES/asset-scope.json)

三段音乐 `neko_bgm_1.ogg`、`neko_bgm_2.ogg`、`neko_bgm_3.ogg` 保持 AGPL-3.0-only，音效采用 CC BY-NC-ND 4.0。

- [AE2Things](https://github.com/asdflj/AE2Things) 提供了早期无限存储元件参考实现。
- [GTNH ECO](https://github.com/Yang120231/GTNH-ECO-1.7.10) 启发了猫猫无限存储单元的超大数量精确计数机制。
- 感谢 [VendingMachine](https://github.com/GTNewHorizons/VendingMachine) 的框架与灵感。猫猫售货机 V2 基于 GT5U 独立实现。
