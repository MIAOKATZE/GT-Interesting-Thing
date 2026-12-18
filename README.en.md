[简体中文](./README.md) · English

<p align="center">
  <a href="README/GTIT.png"><img src="README/GTIT.png" width="640" alt="GTIT"></a>
</p>

<h1 align="center">GT-Interesting-Thing</h1>
<p align="center"><strong><em>Utility items, Neko Vending Machine, Dimensional Pocket, Baubles rings &amp; QoL for GTNH</em></strong></p>

<p align="center">
  <a href="LICENSE"><img alt="Code license AGPL-3.0" src="https://img.shields.io/badge/License-AGPL--3.0-blue.svg"></a>
  <img alt="Minecraft 1.7.10" src="https://img.shields.io/badge/Minecraft-1.7.10-blue.svg">
  <img alt="Forge 10.13.4.1614" src="https://img.shields.io/badge/Forge-10.13.4.1614-blue.svg">
  <a href="https://github.com/GTNewHorizons/GT-New-Horizons-Modpack"><img alt="GTNH 2.9.0–2.9.3" src="https://img.shields.io/badge/GTNH-2.9.0--2.9.3-orange.svg"></a>
  <img alt="GTIT latest release" src="https://img.shields.io/github/v/release/MIAOKATZE/GT-Interesting-Thing?label=GTIT&amp;color=green">
</p>

<p align="center">
  <a href="https://github.com/MIAOKATZE/GT-Interesting-Thing/releases/latest">Download Latest</a> ·
  <a href="https://miaokatze.com/guide/gtit">Wiki (ZH)</a> ·
  <a href="https://miaokatze.com/entry/gtit-6cf47ac7f0a2">Neko Vending Machine</a> ·
  <a href="https://miaokatze.com/entry/gtit-d7c3ccc51603">Dimensional Pocket</a>
</p>

## Basic Information

**GT-Interesting-Thing (GTIT)** is a feature-packed utility and QoL mod for GTNH featuring the Neko Vending Machine V2 multiblock ecosystem (trading, sign-in, lottery, mail), Neko Dimensional Pocket, flight &amp; ore-scanning cores, Neko Infinity Storage Unit, 10-slot Baubles rings with 8 new rings, Starter Gift &amp; Gift Center, single-player Reincarnation, and GT5U machine sound muting. For configs and commands, see the [Wiki](https://miaokatze.com/guide/gtit).

| Item | Details |
| --- | --- |
| **Current Version** | `v2.1.51` ([Latest Release](https://github.com/MIAOKATZE/GT-Interesting-Thing/releases/latest)) |
| **Target Modpack** | GTNH **2.9.0–2.9.3** (tested on **2.9.3**) |
| **Game &amp; Loader** | Minecraft **1.7.10** · Forge **10.13.4.1614** |
| **Installation** | **Both client and server** (use standard runtime JARs; never `-dev` / `-sources`) |
| **Required Mods** | [MIAOKATZE Core](https://github.com/MIAOKATZE/MIAOKATZE-Core) **1.0.9** (min), GregTech, VendingMachine `0.4.103+` |

## Neko Vending Machine V2

An independent `5×4×2` GT5U multiblock shop with an **ME Uplink Hatch** linking straight to AE2 storage. Uses **Neko Coins** and **Shimmering Neko Coins** in a team wallet (coins can also be fished), with BetterQuesting progression unlocks, alternative/ore-dict matching, an in-game visual editor, and a **portable terminal** for cross-dimension access.

<p align="center">
  <a href="README/renders/neko-vending-structure.png"><img src="README/renders/neko-vending-structure.png" height="270" alt="Neko Vending Machine structure"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/screenshots/v2.0.20/me-uplink-connection.png"><img src="README/screenshots/v2.0.20/me-uplink-connection.png" height="270" alt="ME Uplink Hatch connection"></a><br>
  <em>5 × 4 × 2 full structure · ME Uplink Hatch connected to AE2</em>
</p>

<p align="center">
  <a href="README/ui/trade-en.png"><img src="README/ui/trade-en.png" width="760" alt="Trade UI"></a><br>
  <em>Trade UI · custom pages, inventory &amp; MiaoVision output bay</em>
</p>

<p align="center">
  <a href="README/items/miao_coin.webp"><img src="README/items/miao_coin.webp" height="64" alt="Neko Coin"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_vending_terminal.webp"><img src="README/items/neko_vending_terminal.webp" height="64" alt="Portable Terminal"></a><br>
  <em>Neko Coin · Neko Vending Portable Terminal</em>
</p>

### Daily Sign-In, Lottery &amp; Mail

- **Daily Sign-In**: Streak paw stamps, **7 / 14 / 30-day** milestone chests, and online-time rewards.
- **Lottery**: Custom reward pools, pity counter, 1×/10× draws, and MiaoVision display.
- **Mail**: Player/system mail with item attachments, first-login reward templates, one-time global rewards, and an in-game management terminal.

<p align="center">
  <a href="README/items/gui-signin-paw_stamp.webp"><img src="README/items/gui-signin-paw_stamp.webp" height="60" alt="Paw Stamp"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-signin-chest_7.webp"><img src="README/items/gui-signin-chest_7.webp" height="60" alt="7-day chest"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-signin-chest_14.webp"><img src="README/items/gui-signin-chest_14.webp" height="60" alt="14-day chest"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-signin-chest_30.webp"><img src="README/items/gui-signin-chest_30.webp" height="60" alt="30-day chest"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-mail-write.webp"><img src="README/items/gui-mail-write.webp" height="60" alt="Compose mail"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-mail-icon_unread.webp"><img src="README/items/gui-mail-icon_unread.webp" height="60" alt="Unread mail"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gui-mail-icon_read.webp"><img src="README/items/gui-mail-icon_read.webp" height="60" alt="Read mail"></a><br>
  <em>Sign-In Stamp · 7/14/30-Day Chests · Mail &amp; Attachments</em>
</p>

<p align="center">
  <a href="README/ui/lottery-en.png"><img src="README/ui/lottery-en.png" width="760" alt="Lottery wheel"></a><br>
  <em>Custom lottery wheel · pity counter &amp; pool preview</em>
</p>

## Neko Dimensional Pocket

Wearable multi-type pocket holding **5 rows of items, fluid tanks, and 12 essentia slots**, with four dynamic icon states (closed, open, active, active-open).

<p align="center">
  <a href="README/items/neko_dimension_pocket.webp"><img src="README/items/neko_dimension_pocket.webp" height="64" alt="Default"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_dimension_pocket_open.webp"><img src="README/items/neko_dimension_pocket_open.webp" height="64" alt="Open"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_dimension_pocket_work.webp"><img src="README/items/neko_dimension_pocket_work.webp" height="64" alt="Active"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_dimension_pocket_work_open.webp"><img src="README/items/neko_dimension_pocket_work_open.webp" height="64" alt="Active Open"></a><br>
  <em>Default · Open · Active · Active Open</em>
</p>

<p align="center">
  <a href="README/ui/pocket-en.png"><img src="README/ui/pocket-en.png" width="680" alt="Dimensional Pocket UI"></a><br>
  <em>Neko Dimensional Pocket · fluid tanks, 5 item rows &amp; 12 essentia slots</em>
</p>

## Flight, Ore Scanning &amp; Infinity Storage

- **Float Core**: Food-powered flight.
- **Electric Float Core**: EU-powered flight.
- **Telekinesis Ore Scanner Core**: Marks ore veins and underground fluids across **19 × 19 chunks** on JourneyMap.
- **Neko Infinity Storage Unit**: Takes **1 ME Drive slot** while holding items, fluids, and supported essentia with exact large-number counting.

<p align="center">
  <a href="README/items/float_core.webp"><img src="README/items/float_core.webp" height="68" alt="Float Core"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/electric_float_core.webp"><img src="README/items/electric_float_core.webp" height="68" alt="Electric Float Core"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/telekinesis_ore_scanner_core.webp"><img src="README/items/telekinesis_ore_scanner_core.webp" height="68" alt="Telekinesis Ore Scanner Core"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/items/neko_infinity_unit.webp"><img src="README/items/neko_infinity_unit.webp" height="68" alt="Neko Infinity Storage Unit"></a><br>
  <em>Float Core · Electric Float Core · Telekinesis Ore Scanner Core · Neko Infinity Storage Unit</em>
</p>

## Baubles Ring Slot Expansion &amp; Eight Rings

Expands Baubles ring slots from **2 to 10** (5 per hand) and adds 8 functional rings:

- **Distant Grasp** (reach) · **Skywalk** (1-block step assist) · **Windrider** (creative flight) · **Gluttony** (passive saturation)
- **Ironheart** (+10 max hearts) · **Dragon Breath** (fire resistance &amp; night vision) · **Mountainbreaker** (strength &amp; haste) · **Tempest** (speed &amp; jump boost)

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

## Starter Gift &amp; Gift Center

New worlds grant a **Starter Gift** with fixed and random supplies. The **Gift Center** unlocks **7 era gifts** (Steam–LuV) via BetterQuesting plus holiday and seasonal gift boxes.

<p align="center">
  <a href="README/items/starter_gift.webp"><img src="README/items/starter_gift.webp" height="60" alt="Starter Gift"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-mail.webp"><img src="README/items/gifts-mail.webp" height="60" alt="Mail Gift Box"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-birthday.webp"><img src="README/items/gifts-birthday.webp" height="60" alt="Birthday Gift Box"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-lottery.webp"><img src="README/items/gifts-lottery.webp" height="60" alt="Lottery Gift Box"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-festival.webp"><img src="README/items/gifts-festival.webp" height="60" alt="Festival Gift Box"></a><br>
  <em>Starter Gift · Mail · Birthday · Lottery · Festival</em>
</p>

<p align="center">
  <a href="README/items/gifts-spring.webp"><img src="README/items/gifts-spring.webp" height="60" alt="Spring Box"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-summer.webp"><img src="README/items/gifts-summer.webp" height="60" alt="Summer Box"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-autumn.webp"><img src="README/items/gifts-autumn.webp" height="60" alt="Autumn Box"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/gifts-winter.webp"><img src="README/items/gifts-winter.webp" height="60" alt="Winter Box"></a><br>
  <em>Spring · Summer · Autumn · Winter</em>
</p>

## Reincarnation

An optional hardcore feature for **single-player worlds only (no LAN)**: the **Reincarnation Crystal** unlocks up to **16 carryover stacks** from Steam through MAX. Triggering reincarnation permanently deletes the original save and strips enchantments/custom NBT from carried items.

<p align="center">
  <a href="README/items/reincarnation_crystal.webp"><img src="README/items/reincarnation_crystal.webp" height="68" alt="Reincarnation Crystal"></a><br>
  <em>Reincarnation Crystal</em>
</p>

<p align="center">
  <a href="README/ui/reincarnation-en.png"><img src="README/ui/reincarnation-en.png" width="580" alt="Reincarnation carryover bank"></a><br>
  <em>Two rows of carryover slots (Steam → MAX), up to 16 stacks</em>
</p>

## Machine Sound Mute (QoL)

Two optional toggles in `config/gtit/gtit_mute.json` (both `false` by default):

- **`mute_machine_working_sounds`**: Newly placed machines default to muted (including Bricked Blast Furnace and Black Hole Compressor loops) while keeping per-machine GUI unmuting.
- **`extra_mute`**: Force-silences machines without a GUI mute button, including boiler steam vents, boiling/heating loops, and fluid pipe steam leaks.

## License &amp; Credits

Code is licensed under [AGPLv3](LICENSE) with [reasonable additional terms](AGPL-ADDITIONAL-TERMS.md). Designated independent assets are licensed under [CC BY-NC-ND 4.0](ASSET-LICENSE.md). Applies from v2.1.11. See [NOTICE](NOTICE.md) and [asset-scope.json](LICENSES/asset-scope.json).

Music tracks `neko_bgm_1.ogg`, `neko_bgm_2.ogg`, and `neko_bgm_3.ogg` remain AGPL-3.0-only; sound effects are CC BY-NC-ND 4.0.

- [AE2Things](https://github.com/asdflj/AE2Things) provided early reference code for the Infinity Cell.
- [GTNH ECO](https://github.com/Yang120231/GTNH-ECO-1.7.10) inspired exact large-number counting for the Neko Infinity Storage Unit.
- Thanks to [VendingMachine](https://github.com/GTNewHorizons/VendingMachine) for the original vending framework and inspiration.
