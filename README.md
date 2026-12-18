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

## 模组简介

**GT-Interesting-Thing (GTIT)** 是为 GTNH 2.9.0–2.9.3 制作的综合趣味与实用模组，包含多方块贸易系统（猫猫售货机、签到、抽奖、邮件）、便携存储与探索道具（次元口袋、浮空/探矿核心、无限存储单元）、Baubles 戒指栏扩展与 8 枚功能戒指、礼包中心、单人周目轮回玩法以及 GT5U 机器音效静音配置。

| 核心模块 | 主要内容 | 关键特性 |
| --- | --- | --- |
| **猫猫售货机 V2** | `5×4×2` GT5U 多方块 + ME 上行链路仓 + 便携终端 | 双币种团队钱包、BQ 解锁货架、可视化编辑、签到/抽奖/邮件 |
| **实用核心与存储** | 浮空核心、电力浮空核心、念力共振探矿核心、猫猫无限存储单元、猫猫次元口袋 | `19×19` 区块探矿、1 槽位存全类型、物品/流体/源质随身口袋 |
| **饰品戒指系统** | Baubles 戒指栏由 **2 格扩至 10 格** + 8 枚功能戒指 | 遥握、凌步、御风、饕餮、磐躯、龙息、裂山、疾风 |
| **新手宝箱与礼包中心** | 开局新手宝箱 + 7 份时代礼包（蒸汽–LuV）+ 节日/四季礼盒 | `/gifts` 或按 `O` 随时领取 |
| **周目轮回** | 轮回水晶 + 16 格跨周目寄存栏 | 仅单人世界（不含局域网），不可逆删档重生 |
| **机器音效静音** | `config/gtit/gtit_mute.json` 两项 QoL 开关 | 可默认静音新机器，或强拦锅炉/管道无按钮音效 |

## 猫猫售货机（5×4×2 多方块）

猫猫售货机 V2 基于 GT5U `MTEEnhancedMultiBlockBase` 独立实现，可连接 **ME 上行链路仓**直接从 AE 网络扣货/出货。货币分为**猫猫币**与**闪烁猫猫币**（团队钱包核算，钓鱼亦有概率获得）。支持 BetterQuesting 任务解锁货架、多重/矿词匹配、内置可视化编辑模式与便携终端跨维度交易。

<table>
  <tr>
    <td align="center" width="50%"><a href="README/renders/neko-vending-structure.png"><img src="README/renders/neko-vending-structure.png" width="100%" alt="猫猫售货机完整柜体"></a><br><sub><b>完整柜体</b> · 5 × 4 × 2 多方块结构</sub></td>
    <td align="center" width="50%"><a href="README/screenshots/v2.0.20/me-uplink-connection.png"><img src="README/screenshots/v2.0.20/me-uplink-connection.png" width="100%" alt="ME 上行链路仓与 AE 网络"></a><br><sub><b>ME 上行链路仓</b> · 直连 AE2 网络自动收发物资</sub></td>
  </tr>
</table>

<p align="center">
  <a href="README/ui/trade-zh.png"><img src="README/ui/trade-zh.png" width="760" alt="猫猫售货机交易界面"></a><br>
  <sub><em>交易单、库存与出货区（支持猫猫贸易机便携终端远程打开）</em></sub>
</p>

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/miao_coin.webp"><img src="README/items/miao_coin.webp" width="64" alt="猫猫币"></a><br><sub><b>猫猫币</b><br>日常贸易货币</sub></td>
    <td align="center" width="25%"><a href="README/items/neko_vending_terminal.webp"><img src="README/items/neko_vending_terminal.webp" width="64" alt="猫猫贸易机便携终端"></a><br><sub><b>便携终端</b><br>跨维度打开售货机</sub></td>
    <td align="center" width="25%"><a href="README/items/gui-signin-paw_stamp.webp"><img src="README/items/gui-signin-paw_stamp.webp" width="64" alt="每日签到爪印"></a><br><sub><b>每日签到</b><br>连签 7/14/30 天领宝箱</sub></td>
    <td align="center" width="25%"><a href="README/items/gui-mail-icon_unread.webp"><img src="README/items/gui-mail-icon_unread.webp" width="64" alt="邮件系统"></a><br><sub><b>邮件与附件</b><br>支持首登/一次性/定向发放</sub></td>
  </tr>
</table>

### 抽奖与签到/邮件组件

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/gui-signin-chest_7.webp"><img src="README/items/gui-signin-chest_7.webp" width="64" alt="木制签到宝箱"></a><br><sub><b>7 天宝箱</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gui-signin-chest_14.webp"><img src="README/items/gui-signin-chest_14.webp" width="64" alt="缎带签到宝箱"></a><br><sub><b>14 天宝箱</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gui-signin-chest_30.webp"><img src="README/items/gui-signin-chest_30.webp" width="64" alt="金色签到宝箱"></a><br><sub><b>30 天宝箱</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gui-mail-write.webp"><img src="README/items/gui-mail-write.webp" width="64" alt="写邮件"></a><br><sub><b>公告 / 奖励信箱</b></sub></td>
  </tr>
</table>

<p align="center">
  <a href="README/ui/lottery-zh.png"><img src="README/ui/lottery-zh.png" width="760" alt="抽奖转盘与奖池"></a><br>
  <sub><em>自定义抽奖转盘 · 支持保底计数与单抽 / 十连（MiaoVision 出货展示）</em></sub>
</p>

## 猫猫次元口袋

按 **`B` 键**打开穿戴中的猫猫次元口袋，可随身存放**物品、流体与源质**（含储罐、五排物品栏与十二种源质栏），支持外观状态切换（合口 / 张口 / 工作高亮）。

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/neko_dimension_pocket.webp"><img src="README/items/neko_dimension_pocket.webp" width="68" alt="猫猫次元口袋"></a><br><sub><b>默认状态</b></sub></td>
    <td align="center" width="25%"><a href="README/items/neko_dimension_pocket_open.webp"><img src="README/items/neko_dimension_pocket_open.webp" width="68" alt="张开袋口"></a><br><sub><b>开启状态</b></sub></td>
    <td align="center" width="25%"><a href="README/items/neko_dimension_pocket_work.webp"><img src="README/items/neko_dimension_pocket_work.webp" width="68" alt="亮起的口袋"></a><br><sub><b>工作状态</b></sub></td>
    <td align="center" width="25%"><a href="README/items/neko_dimension_pocket_work_open.webp"><img src="README/items/neko_dimension_pocket_work_open.webp" width="68" alt="发光的袋口"></a><br><sub><b>工作开启</b></sub></td>
  </tr>
</table>

<p align="center">
  <a href="README/ui/pocket-zh.png"><img src="README/ui/pocket-zh.png" width="760" alt="次元口袋界面"></a><br>
  <sub><em>流体储罐、五排物品栏与十二种源质栏</em></sub>
</p>

## 浮空、探矿与无限存储

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/float_core.webp"><img src="README/items/float_core.webp" width="68" alt="浮空核心"></a><br><sub><b>浮空核心</b><br>消耗食物维持飞行</sub></td>
    <td align="center" width="25%"><a href="README/items/electric_float_core.webp"><img src="README/items/electric_float_core.webp" width="68" alt="电力浮空核心"></a><br><sub><b>电力浮空核心</b><br>消耗电量维持飞行</sub></td>
    <td align="center" width="25%"><a href="README/items/telekinesis_ore_scanner_core.webp"><img src="README/items/telekinesis_ore_scanner_core.webp" width="68" alt="念力共振探矿核心"></a><br><sub><b>念力共振探矿核心</b><br>在旅行地图标出 19×19 区块矿脉/流体</sub></td>
    <td align="center" width="25%"><a href="README/items/neko_infinity_unit.webp"><img src="README/items/neko_infinity_unit.webp" width="68" alt="猫猫无限存储单元"></a><br><sub><b>猫猫无限存储单元</b><br>1 槽位存物品、流体与源质</sub></td>
  </tr>
</table>

## Baubles 戒指栏扩展与八枚戒指

GTIT 将 Baubles 戒指栏从 **2 格扩展到 10 格**（每手 5 枚），并新增以下 8 枚功能戒指：

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/ring_distant_grasp.webp"><img src="README/items/ring_distant_grasp.webp" width="68" alt="戒指·遥握"></a><br><sub><b>戒指·遥握</b><br>增加交互距离</sub></td>
    <td align="center" width="25%"><a href="README/items/ring_skywalk.webp"><img src="README/items/ring_skywalk.webp" width="68" alt="戒指·凌步"></a><br><sub><b>戒指·凌步</b><br>自动跨上 1 格高度</sub></td>
    <td align="center" width="25%"><a href="README/items/ring_windrider.webp"><img src="README/items/ring_windrider.webp" width="68" alt="戒指·御风"></a><br><sub><b>戒指·御风</b><br>提供创造式飞行</sub></td>
    <td align="center" width="25%"><a href="README/items/ring_gluttony.webp"><img src="README/items/ring_gluttony.webp" width="68" alt="戒指·饕餮"></a><br><sub><b>戒指·饕餮</b><br>持续回复饱食度</sub></td>
  </tr>
  <tr>
    <td align="center" width="25%"><a href="README/items/ring_ironheart.webp"><img src="README/items/ring_ironheart.webp" width="68" alt="戒指·磐躯"></a><br><sub><b>戒指·磐躯</b><br>额外提供 10 颗心</sub></td>
    <td align="center" width="25%"><a href="README/items/ring_dragon_breath.webp"><img src="README/items/ring_dragon_breath.webp" width="68" alt="戒指·龙息"></a><br><sub><b>戒指·龙息</b><br>抗火与夜视</sub></td>
    <td align="center" width="25%"><a href="README/items/ring_mountainbreaker.webp"><img src="README/items/ring_mountainbreaker.webp" width="68" alt="戒指·裂山"></a><br><sub><b>戒指·裂山</b><br>力量与急迫</sub></td>
    <td align="center" width="25%"><a href="README/items/ring_tempest.webp"><img src="README/items/ring_tempest.webp" width="68" alt="戒指·疾风"></a><br><sub><b>戒指·疾风</b><br>提升移速与跳跃高度</sub></td>
  </tr>
</table>

## 新手宝箱与礼包中心

新世界提供包含固定物资与随机奖励的**新手宝箱**；礼包中心按 BQ 任务进度解锁从**蒸汽到 LuV** 的 **7 份时代礼包**，另有节庆与四季主题礼盒（按 `O` 或输入 `/gifts` 打开）。

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/starter_gift.webp"><img src="README/items/starter_gift.webp" width="68" alt="新手宝箱"></a><br><sub><b>新手宝箱</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gifts-mail.webp"><img src="README/items/gifts-mail.webp" width="68" alt="猫爪快递礼盒"></a><br><sub><b>猫爪快递礼盒</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gifts-birthday.webp"><img src="README/items/gifts-birthday.webp" width="68" alt="生日蛋糕礼盒"></a><br><sub><b>生日蛋糕礼盒</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gifts-lottery.webp"><img src="README/items/gifts-lottery.webp" width="68" alt="幸运抽奖礼盒"></a><br><sub><b>幸运抽奖礼盒</b></sub></td>
  </tr>
  <tr>
    <td align="center" width="25%"><a href="README/items/gifts-spring.webp"><img src="README/items/gifts-spring.webp" width="68" alt="春日繁花礼盒"></a><br><sub><b>春日繁花礼盒</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gifts-summer.webp"><img src="README/items/gifts-summer.webp" width="68" alt="夏日青柠礼盒"></a><br><sub><b>夏日青柠礼盒</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gifts-autumn.webp"><img src="README/items/gifts-autumn.webp" width="68" alt="秋日南瓜礼盒"></a><br><sub><b>秋日南瓜礼盒</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gifts-winter.webp"><img src="README/items/gifts-winter.webp" width="68" alt="暖冬雪花礼盒"></a><br><sub><b>暖冬雪花礼盒</b></sub></td>
  </tr>
</table>

## 周目轮回

使用**轮回水晶**可在单人世界结束时将最多 **16 叠**物品寄存至下一周目（按蒸汽至 MAX 进度解锁栏位）。

> **重要警告**：周目轮回**仅限单人世界（不含局域网联机）**，触发后会**永久删除原存档**，且寄存物不保留附魔等自定义数据。

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/reincarnation_crystal.webp"><img src="README/items/reincarnation_crystal.webp" width="68" alt="轮回水晶"></a><br><sub><b>轮回水晶</b><br>开启跨周目寄存</sub></td>
    <td align="center" width="75%"><a href="README/ui/reincarnation-zh.png"><img src="README/ui/reincarnation-zh.png" width="100%" alt="轮回寄存栏"></a><br><sub><b>两行寄存格（蒸汽 → MAX），最多 16 叠物品</b></sub></td>
  </tr>
</table>

## 机器音效静音（QoL）

配置文件：`config/gtit/gtit_mute.json`（两项默认均为 `false`）：

- **`mute_machine_working_sounds`**：设为 `true` 时，新放置或未保存静音状态的 GT5U 机器默认静音，玩家仍可在 GUI 右上角单独取消静音（同时涵盖砖高炉火焰音、黑洞压缩机循环音）。
- **`extra_mute`**：设为 `true` 时，强制拦截**无静音按钮**的机器音效，包括锅炉满罐排汽音、锅炉沸腾/加热循环音、流体管道蒸汽泄漏音。

## 命令速查

**玩家入口（无需 OP）**：`/gifts [ui|claim <ID>|help|tutorial]`（或按 `O`）查看/领取礼包；按 `B` 打开穿戴中的猫猫次元口袋。

> **不可逆命令警告**：以下管理命令会直接覆盖或清空数据且无法撤销，执行前请先备份 `config/gtit/` 与存档：`/gtit nekovm defultreset`、`timereset`、`/gtit gift reset` / `claimreset`、`/gtit signin admin reset`、`/gtit mail first` / `firstclear`、`/gtitpockettransfer settle-consumed`。

| 模块 | 常用管理员命令（默认 OP 2；部分需 OP 4 / 单人拥有者） |
| --- | --- |
| **猫猫售货机** | `/gtit nekovm edit on\|off`（可视化编辑）、`reload`、`timereset`、`defultreset`（OP4）、`/gtit presets` |
| **礼包** | `/gtit gift reset`、`claimlist`、`claimreset [all\|玩家名]` |
| **每日签到** | `/gtit signin info [玩家名]`、`reload`、`admin set <玩家名> <天数>`、`admin reset <玩家名>` |
| **抽奖** | `/gtit lottery reload`、`help` |
| **邮件** | `/gtit mail send <玩家名> <标题> [正文...]`（附件=手持物）、`first`、`firstclear`、`once <ID> <标题> [正文...]` |
| **终端与裁定** | `/gtit terminal`（仅游戏内 OP2，物理服不可用）；`/gtitpockettransfer inspect <player>` / `settle-consumed <player> <token>`（OP4） |

支持 `/gtit help [模块]` 与 `/gtit tutorial [模块]` 查看完整语法（模块：`gift` / `nekovm` / `presets` / `signin` / `lottery` / `mail`）。

## 下载与版本需求

当前源码版本：**v2.1.51** · [最新发布版](https://github.com/MIAOKATZE/GT-Interesting-Thing/releases/latest) · [中文 Wiki](https://miaokatze.com/guide/gtit)

| 项目 | 要求 |
| --- | --- |
| **目标整包** | GTNH **2.9.0–2.9.3**（主测 **2.9.3**） |
| **游戏与加载器** | Minecraft **1.7.10** · Forge **10.13.4.1614** |
| **安装位置** | **客户端与服务端均需安装** |
| **必需前置** | [MIAOKATZE Core](https://github.com/MIAOKATZE/MIAOKATZE-Core) **1.0.9**（最低），GregTech，VendingMachine `0.4.103+` |

> 安装时请使用普通运行包 `gtit-v2.1.51.jar` 与 `miaokatzecore-v1.0.9.jar`（切勿放入 `-dev.jar` 或 `-sources.jar`）。

## 许可证与致谢

代码采用 [AGPLv3](LICENSE) 及[合理附加条款](AGPL-ADDITIONAL-TERMS.zh-CN.md)，指定独立素材采用 [CC BY-NC-ND 4.0](ASSET-LICENSE.zh-CN.md)。两项许可自 v2.1.11 起分别适用，既有有效授权不受影响。[署名、第三方例外与合规声明](NOTICE.zh-CN.md) · [素材范围](LICENSES/asset-scope.json)

三段音乐 `neko_bgm_1.ogg`、`neko_bgm_2.ogg`、`neko_bgm_3.ogg` 保持 AGPL-3.0-only，音效采用 CC BY-NC-ND 4.0。

- [AE2Things](https://github.com/asdflj/AE2Things) 提供了早期无限存储元件实现参考。
- 猫猫无限存储单元的超大数量精确计数机制参考了 [GTNH ECO](https://github.com/Yang120231/GTNH-ECO-1.7.10)。
- 感谢 [VendingMachine](https://github.com/GTNewHorizons/VendingMachine) 的售货机框架与灵感。猫猫售货机 V2 基于 GT5U 独立实现。
