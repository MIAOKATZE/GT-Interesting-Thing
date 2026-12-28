English · [简体中文](./README.zh-CN.md)

<p align="center">
  <a href="README/GTIT.png"><img src="README/GTIT.png" width="640" alt="GT-Interesting-Thing GTIT"></a>
</p>

<h1 align="center">GT-Interesting-Thing</h1>
<p align="center"><strong><em>Neko Vending Machine, Dimensional Pocket, 10-Slot Baubles Rings &amp; QoL Gadgets for GTNH</em></strong></p>

<p align="center">
  <a href="LICENSE"><img alt="License AGPL-3.0" src="https://img.shields.io/badge/License-AGPL--3.0-blue.svg"></a>
  <img alt="Minecraft 1.7.10" src="https://img.shields.io/badge/Minecraft-1.7.10-blue.svg">
  <img alt="Forge 10.13.4.1614" src="https://img.shields.io/badge/Forge-10.13.4.1614-blue.svg">
  <a href="https://github.com/GTNewHorizons/GT-New-Horizons-Modpack"><img alt="GTNH 2.9.0–2.9.3" src="https://img.shields.io/badge/GTNH-2.9.0--2.9.3-orange.svg"></a>
  <img alt="GTIT Latest Release" src="https://img.shields.io/github/v/release/MIAOKATZE/GT-Interesting-Thing?label=GTIT&amp;color=green">
</p>

<p align="center">
  <a href="https://github.com/MIAOKATZE/GT-Interesting-Thing/releases/latest">Latest Release</a> ·
  <a href="https://miaokatze.com/en/guide/gtit">Wiki</a> ·
  <a href="#vending">Vending Machine</a> ·
  <a href="#pocket">Dimensional Pocket</a> ·
  <a href="#rings">10-Slot Rings</a> ·
  <a href="#gifts">Gift Center</a>
</p>

## Basic Information

| Item | Details |
| --- | --- |
| **Source version** | [`v2.1.54`](https://github.com/MIAOKATZE/GT-Interesting-Thing/tree/v2.1.54) |
| **Target Modpack** | GTNH **2.9.0–2.9.3** (tested on **2.9.3**) |
| **Minecraft / Forge** | Minecraft **1.7.10** · Forge **10.13.4.1614** |
| **Environment** | Client and server |
| **Required Dependencies** | **[MIAOKATZE Core 1.0.27+](https://github.com/MIAOKATZE/MIAOKATZE-Core)**, GregTech, VendingMachine `0.4.103+` |

---

<a id="vending"></a>

## Neko Vending Machine V2

<p align="center">
  <a href="README/renders/neko-vending-structure.png"><img src="README/renders/neko-vending-structure.png" height="270" alt="Neko Vending Machine Structure"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/screenshots/v2.0.20/me-uplink-connection.png"><img src="README/screenshots/v2.0.20/me-uplink-connection.png" height="270" alt="ME Uplink Hatch"></a><br>
  <em>5 × 4 × 2 Multiblock Cabinet · ME Uplink Hatch Connected to AE2</em>
</p>

<p align="center">
  <a href="README/renders/neko-casing.webp"><img src="README/renders/neko-casing.webp" width="19%" alt="Neko Vending Machine Casing"></a>
  <a href="README/renders/neko-uplink.webp"><img src="README/renders/neko-uplink.webp" width="19%" alt="ME Neko Vending Uplink Hatch"></a><br>
  <em>Neko Vending Machine Casing · ME Neko Vending Uplink Hatch</em>
</p>

Standalone GT5U `5×4×2` multiblock shop with an **ME Uplink Hatch** for direct AE2 stock deduction and fulfillment.

<p align="center">
  <a href="README/ui/trade-zh.png"><img src="README/ui/trade-zh.png" width="760" alt="Neko Vending Machine Trade UI"></a><br>
  <em>Trade UI · Custom Shelves, Stock &amp; MiaoVision Output Area</em>
</p>

<p align="center">
  <a href="README/items/miao_coin.webp"><img src="README/items/miao_coin.webp" height="64" alt="Miao Coin"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_vending_terminal.webp"><img src="README/items/neko_vending_terminal.webp" height="64" alt="Portable Vending Terminal"></a><br>
  <em>Miao Coin · Portable Neko Vending Terminal</em>
</p>

The shop and NEI both display trade cooldowns in seconds.

Features a dual-currency team wallet (**Miao Coin** &amp; **Shiny Miao Coin**, also obtainable from fishing), BetterQuesting shelf unlocks, OreDict matching, in-game visual editing, and cross-dimensional access via the **Portable Neko Vending Terminal**.

### Daily Sign-In, Lottery &amp; Mail

<p align="center">
  <a href="README/items/gui-signin-paw_stamp.webp"><img src="README/items/gui-signin-paw_stamp.webp" height="60" alt="Sign-In Paw Stamp"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-signin-chest_7.webp"><img src="README/items/gui-signin-chest_7.webp" height="60" alt="7-Day Chest"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-signin-chest_14.webp"><img src="README/items/gui-signin-chest_14.webp" height="60" alt="14-Day Chest"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-signin-chest_30.webp"><img src="README/items/gui-signin-chest_30.webp" height="60" alt="30-Day Chest"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-mail-write.webp"><img src="README/items/gui-mail-write.webp" height="60" alt="Compose Mail"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-mail-icon_unread.webp"><img src="README/items/gui-mail-icon_unread.webp" height="60" alt="Unread Mail"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-mail-icon_read.webp"><img src="README/items/gui-mail-icon_read.webp" height="60" alt="Read Mail"></a><br>
  <em>Paw Stamp · 7/14/30-Day Milestone Chests · Mail &amp; Attachments</em>
</p>

- **Daily Sign-In**: Consecutive paw stamps, **7 / 14 / 30-day** milestone chests, and online-time rewards.
- **Mail System**: Player/system mail with item attachments, first-login templates, one-time server events, and an in-game admin terminal.

<p align="center">
  <a href="README/ui/lottery-zh.png"><img src="README/ui/lottery-zh.png" width="760" alt="Lottery Wheel UI"></a><br>
  <em>Custom Lottery Wheel · Pity Counter &amp; Pool Preview</em>
</p>

- **Lottery System**: Custom prize pools, pity tracking, single/10-pull rolls, and MiaoVision reward showcase.

---

<a id="pocket"></a>

## Neko Dimensional Pocket

<p align="center">
  <a href="README/items/neko_dimension_pocket.webp"><img src="README/items/neko_dimension_pocket.webp" height="64" alt="Default"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_dimension_pocket_open.webp"><img src="README/items/neko_dimension_pocket_open.webp" height="64" alt="Open"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_dimension_pocket_work.webp"><img src="README/items/neko_dimension_pocket_work.webp" height="64" alt="Working"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_dimension_pocket_work_open.webp"><img src="README/items/neko_dimension_pocket_work_open.webp" height="64" alt="Working Open"></a><br>
  <em>Closed · Open · Active · Active Open</em>
</p>

<p align="center">
  <a href="README/ui/pocket-zh.png"><img src="README/ui/pocket-zh.png" width="640" alt="Neko Dimensional Pocket UI"></a><br>
  <em>Neko Dimensional Pocket · Fluid Tanks, 5 Item Rows &amp; 12 Essentia Slots</em>
</p>

Wearable portable container holding **five rows of items, fluid tanks, and twelve essentia types** with four animated icon states.

---

## Flight, Ore Scanning &amp; Infinity Storage

<p align="center">
  <a href="README/items/float_core.webp"><img src="README/items/float_core.webp" height="68" alt="Float Core"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/electric_float_core.webp"><img src="README/items/electric_float_core.webp" height="68" alt="Electric Float Core"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/telekinesis_ore_scanner_core.webp"><img src="README/items/telekinesis_ore_scanner_core.webp" height="68" alt="Telekinesis Ore Scanner Core"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_infinity_unit.webp"><img src="README/items/neko_infinity_unit.webp" height="68" alt="Neko Infinity Storage Unit"></a><br>
  <em>Float Core · Electric Float Core · Telekinesis Ore Scanner Core · Neko Infinity Storage Unit</em>
</p>

- **Float Core / Electric Float Core**: Sustain creative-style flight using hunger or EU power.
- **Telekinesis Ore Scanner Core**: Marks ore veins and underground fluid fields across a **19 × 19 chunk** radius on JourneyMap.
- **Neko Infinity Storage Unit**: Occupies **1 ME Drive slot** while storing items, fluids, and supported essentia with exact huge-quantity counts.

---

<a id="rings"></a>

## Baubles 10-Slot Ring Expansion &amp; Eight Rings

<p align="center">
  <a href="README/items/ring_distant_grasp.webp"><img src="README/items/ring_distant_grasp.webp" height="64" alt="Distant Grasp"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_skywalk.webp"><img src="README/items/ring_skywalk.webp" height="64" alt="Skywalk"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_windrider.webp"><img src="README/items/ring_windrider.webp" height="64" alt="Windrider"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_gluttony.webp"><img src="README/items/ring_gluttony.webp" height="64" alt="Gluttony"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_ironheart.webp"><img src="README/items/ring_ironheart.webp" height="64" alt="Ironheart"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_dragon_breath.webp"><img src="README/items/ring_dragon_breath.webp" height="64" alt="Dragon Breath"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_mountainbreaker.webp"><img src="README/items/ring_mountainbreaker.webp" height="64" alt="Mountainbreaker"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ring_tempest.webp"><img src="README/items/ring_tempest.webp" height="64" alt="Tempest"></a><br>
  <em>Distant Grasp · Skywalk · Windrider · Gluttony · Ironheart · Dragon Breath · Mountainbreaker · Tempest</em>
</p>

Expands Baubles ring slots from **2 to 10** (5 per hand) and adds eight utility rings: **Distant Grasp** (reach), **Skywalk** (one-block step assist), **Windrider** (creative flight), **Gluttony** (saturation), **Ironheart** (+10 hearts), **Dragon Breath** (fire resistance &amp; night vision), **Mountainbreaker** (strength &amp; haste), and **Tempest** (speed &amp; jump boost).

---

<a id="gifts"></a>

## Starter Gift &amp; Gift Center

<p align="center">
  <a href="README/items/starter_gift.webp"><img src="README/items/starter_gift.webp" height="60" alt="Starter Gift"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-mail.webp"><img src="README/items/gifts-mail.webp" height="60" alt="Mail Box"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-birthday.webp"><img src="README/items/gifts-birthday.webp" height="60" alt="Birthday Box"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-lottery.webp"><img src="README/items/gifts-lottery.webp" height="60" alt="Lottery Box"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-festival.webp"><img src="README/items/gifts-festival.webp" height="60" alt="Festival Box"></a><br>
  <em>Starter Gift · Mail Express · Birthday Cake · Lucky Draw · Festival Lantern</em>
</p>

<p align="center">
  <a href="README/items/gifts-spring.webp"><img src="README/items/gifts-spring.webp" height="60" alt="Spring Box"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-summer.webp"><img src="README/items/gifts-summer.webp" height="60" alt="Summer Box"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-autumn.webp"><img src="README/items/gifts-autumn.webp" height="60" alt="Autumn Box"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-winter.webp"><img src="README/items/gifts-winter.webp" height="60" alt="Winter Box"></a><br>
  <em>Spring Blossom · Summer Lime · Autumn Pumpkin · Winter Snowflake</em>
</p>

New worlds receive a **Starter Gift** with fixed supplies and random surprises; the Gift Center unlocks **7 progression gift boxes from Steam to LuV** via BetterQuesting alongside seasonal and holiday boxes.

---

## Reincarnation

<p align="center">
  <a href="README/items/reincarnation_crystal.webp"><img src="README/items/reincarnation_crystal.webp" height="68" alt="Reincarnation Crystal"></a><br>
  <em>Reincarnation Crystal</em>
</p>

<p align="center">
  <a href="README/ui/reincarnation-zh.png"><img src="README/ui/reincarnation-zh.png" width="560" alt="Reincarnation Deposit UI"></a><br>
  <em>Reincarnation UI · Two Deposit Rows (Steam → MAX), Up to 16 Stacks</em>
</p>

Optional single-player (non-LAN) hardcore loop: unlock up to **16 carry-over stacks** from Steam to MAX via the **Reincarnation Crystal**. Triggering reincarnation permanently deletes the old save and strips custom item NBT.

---

## Machine Sound Mute (QoL)

Silence noisy GT5U singleblock and multiblock machines individually across busy factory floors.

---

## BetterQuesting

**37 bilingual quest nodes** cover the Neko Vending Machine, ME storage, the Dimensional Pocket, flight accessories and reincarnation. Of these, 35 count toward chapter completion.

<p align="center">
  <a href="README/BQ.png"><img src="README/BQ.png" width="900" alt="GT Interesting Thing quest line"></a><br>
  <em>GT Interesting Thing quest line</em>
</p>

---

## Developer testing

Maintainers use regular JARs with the private suite in `MiaoTestLab/README.md`. Linux sessions support script hot reload. Resubmit edits without restarting the client or server. Capture frames on demand and verify changes independently from a clean starting state.

## License &amp; Credits

Starting with v2.2.0, the [compiled Latte resource bundle](LICENSES/Latte-ARR.md) inside the runtime JAR reserves all rights in its original artwork, audio and arrangement. The code keeps its existing license. The public tree builds without models or private media. See the credits for CC0 exceptions.

Code is licensed under [AGPLv3](LICENSE) with [reasonable additional terms](AGPL-ADDITIONAL-TERMS.md); designated standalone assets are licensed under [CC BY-NC-ND 4.0](ASSET-LICENSE.md). Both licenses apply separately starting from v2.0.5; existing valid grants remain unaffected. [Attribution, Third-Party Exceptions &amp; Compliance Notice](NOTICE.md) · [Asset Scope](LICENSES/asset-scope.json)

Thanks to the GTNH team and all players who provided feedback and testing.
