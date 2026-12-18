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

## Overview

**GT-Interesting-Thing (GTIT)** adds a multi-feature suite of fun and QoL tools to GTNH 2.9.0–2.9.3: the Neko Vending Machine V2 multiblock (trading, daily sign-in, lottery, mail), portable utilities (Dimensional Pocket, Float/Scanner Cores, Infinity Storage Unit), Baubles ring slot expansion with 8 functional rings, Gift Center, single-player Reincarnation, and GT5U machine sound muting.

| Module | Contents | Key Features |
| --- | --- | --- |
| **Neko Vending Machine V2** | `5×4×2` GT5U multiblock + ME Uplink Hatch + portable terminal | Dual-currency team wallet, BQ unlocks, visual editor, sign-in/lottery/mail |
| **Utility Cores &amp; Storage** | Float Core, Electric Float Core, Telekinesis Ore Scanner Core, Neko Infinity Unit, Dimensional Pocket | `19×19` chunk ore scan, 1-slot multi-type cell, portable items/fluids/essentia |
| **Rings** | Expands Baubles ring slots from **2 to 10** + 8 new rings | Reach, step-assist, flight, hunger, +10 hearts, fire-res/NV, strength/haste, speed/jump |
| **Starter Gift &amp; Gift Center** | Starter box + 7 era gifts (Steam–LuV) + seasonal/holiday boxes | Press `O` or run `/gifts` to claim |
| **Reincarnation** | Reincarnation Crystal + 16-slot carryover bank | Single-player only (no LAN); permanently deletes old save |
| **Machine Sound Mute** | `config/gtit/gtit_mute.json` with 2 QoL toggles | Default-mute new machines or force-silence boilers &amp; pipes |

## Neko Vending Machine (5×4×2 Multiblock)

Built directly on GT5U's `MTEEnhancedMultiBlockBase`, the Neko Vending Machine connects via an **ME Uplink Hatch** to pull and deliver items straight through AE2. Uses **Neko Coins** and **Shimmering Neko Coins** in a team wallet (coins can also be fished). Supports BetterQuesting progression gates, alternative/ore-dict matching, an in-game visual editor, and a portable terminal for cross-dimension access.

<table>
  <tr>
    <td align="center" width="50%"><a href="README/renders/neko-vending-structure.png"><img src="README/renders/neko-vending-structure.png" width="100%" alt="Neko Vending Machine structure"></a><br><sub><b>Full Structure</b> · 5 × 4 × 2 multiblock</sub></td>
    <td align="center" width="50%"><a href="README/screenshots/v2.0.20/me-uplink-connection.png"><img src="README/screenshots/v2.0.20/me-uplink-connection.png" width="100%" alt="ME Uplink Hatch connection"></a><br><sub><b>ME Uplink Hatch</b> · Direct AE2 network link</sub></td>
  </tr>
</table>

<p align="center">
  <a href="README/ui/trade-zh.png"><img src="README/ui/trade-zh.png" width="760" alt="Vending machine trade UI"></a><br>
  <sub><em>Trade list, inventory, and output bay (also accessible via the portable terminal)</em></sub>
</p>

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/miao_coin.webp"><img src="README/items/miao_coin.webp" width="64" alt="Neko Coin"></a><br><sub><b>Neko Coin</b><br>Standard trade currency</sub></td>
    <td align="center" width="25%"><a href="README/items/neko_vending_terminal.webp"><img src="README/items/neko_vending_terminal.webp" width="64" alt="Portable Terminal"></a><br><sub><b>Portable Terminal</b><br>Cross-dimension shop</sub></td>
    <td align="center" width="25%"><a href="README/items/gui-signin-paw_stamp.webp"><img src="README/items/gui-signin-paw_stamp.webp" width="64" alt="Daily Sign-In"></a><br><sub><b>Daily Sign-In</b><br>7/14/30-day streak chests</sub></td>
    <td align="center" width="25%"><a href="README/items/gui-mail-icon_unread.webp"><img src="README/items/gui-mail-icon_unread.webp" width="64" alt="Mail"></a><br><sub><b>Mail &amp; Attachments</b><br>First-login, once &amp; direct</sub></td>
  </tr>
</table>

### Sign-In Chests, Mail &amp; Lottery

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/gui-signin-chest_7.webp"><img src="README/items/gui-signin-chest_7.webp" width="64" alt="7-day chest"></a><br><sub><b>7-Day Chest</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gui-signin-chest_14.webp"><img src="README/items/gui-signin-chest_14.webp" width="64" alt="14-day chest"></a><br><sub><b>14-Day Chest</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gui-signin-chest_30.webp"><img src="README/items/gui-signin-chest_30.webp" width="64" alt="30-day chest"></a><br><sub><b>30-Day Chest</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gui-mail-write.webp"><img src="README/items/gui-mail-write.webp" width="64" alt="Mail composer"></a><br><sub><b>Inbox &amp; Rewards</b></sub></td>
  </tr>
</table>

<p align="center">
  <a href="README/ui/lottery-zh.png"><img src="README/ui/lottery-zh.png" width="760" alt="Lottery wheel"></a><br>
  <sub><em>Custom lottery wheel with pity counter and 1×/10× pulls (MiaoVision display)</em></sub>
</p>

## Neko Dimensional Pocket

Press **`B`** to open a worn Dimensional Pocket carrying **items, fluids, and essentia** (fluid tanks, 5 rows of items, and 12 essentia slots) with distinct open/closed/active icons.

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/neko_dimension_pocket.webp"><img src="README/items/neko_dimension_pocket.webp" width="68" alt="Pocket default"></a><br><sub><b>Default</b></sub></td>
    <td align="center" width="25%"><a href="README/items/neko_dimension_pocket_open.webp"><img src="README/items/neko_dimension_pocket_open.webp" width="68" alt="Pocket open"></a><br><sub><b>Open</b></sub></td>
    <td align="center" width="25%"><a href="README/items/neko_dimension_pocket_work.webp"><img src="README/items/neko_dimension_pocket_work.webp" width="68" alt="Pocket active"></a><br><sub><b>Active</b></sub></td>
    <td align="center" width="25%"><a href="README/items/neko_dimension_pocket_work_open.webp"><img src="README/items/neko_dimension_pocket_work_open.webp" width="68" alt="Pocket active open"></a><br><sub><b>Active + Open</b></sub></td>
  </tr>
</table>

<p align="center">
  <a href="README/ui/pocket-zh.png"><img src="README/ui/pocket-zh.png" width="760" alt="Dimensional Pocket UI"></a><br><sub><em>Fluid tanks, 5 rows of items, and 12 essentia slots</em></sub>
</p>

## Flight, Ore Scanning &amp; Infinity Storage

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/float_core.webp"><img src="README/items/float_core.webp" width="68" alt="Float Core"></a><br><sub><b>Float Core</b><br>Food-powered flight</sub></td>
    <td align="center" width="25%"><a href="README/items/electric_float_core.webp"><img src="README/items/electric_float_core.webp" width="68" alt="Electric Float Core"></a><br><sub><b>Electric Float Core</b><br>EU-powered flight</sub></td>
    <td align="center" width="25%"><a href="README/items/telekinesis_ore_scanner_core.webp"><img src="README/items/telekinesis_ore_scanner_core.webp" width="68" alt="Telekinesis Ore Scanner Core"></a><br><sub><b>Ore Scanner Core</b><br>Marks 19×19 chunks on JourneyMap</sub></td>
    <td align="center" width="25%"><a href="README/items/neko_infinity_unit.webp"><img src="README/items/neko_infinity_unit.webp" width="68" alt="Neko Infinity Unit"></a><br><sub><b>Neko Infinity Unit</b><br>1-slot item/fluid/essentia cell</sub></td>
  </tr>
</table>

## Baubles Ring Slot Expansion &amp; Eight Rings

Expands Baubles ring slots from **2 to 10** (5 per hand) and adds 8 functional rings:

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/ring_distant_grasp.webp"><img src="README/items/ring_distant_grasp.webp" width="68" alt="Distant Grasp"></a><br><sub><b>Distant Grasp</b><br>Extended reach</sub></td>
    <td align="center" width="25%"><a href="README/items/ring_skywalk.webp"><img src="README/items/ring_skywalk.webp" width="68" alt="Skywalk"></a><br><sub><b>Skywalk</b><br>1-block step assist</sub></td>
    <td align="center" width="25%"><a href="README/items/ring_windrider.webp"><img src="README/items/ring_windrider.webp" width="68" alt="Windrider"></a><br><sub><b>Windrider</b><br>Creative flight</sub></td>
    <td align="center" width="25%"><a href="README/items/ring_gluttony.webp"><img src="README/items/ring_gluttony.webp" width="68" alt="Gluttony"></a><br><sub><b>Gluttony</b><br>Passive saturation</sub></td>
  </tr>
  <tr>
    <td align="center" width="25%"><a href="README/items/ring_ironheart.webp"><img src="README/items/ring_ironheart.webp" width="68" alt="Ironheart"></a><br><sub><b>Ironheart</b><br>+10 max hearts</sub></td>
    <td align="center" width="25%"><a href="README/items/ring_dragon_breath.webp"><img src="README/items/ring_dragon_breath.webp" width="68" alt="Dragon Breath"></a><br><sub><b>Dragon Breath</b><br>Fire resistance &amp; night vision</sub></td>
    <td align="center" width="25%"><a href="README/items/ring_mountainbreaker.webp"><img src="README/items/ring_mountainbreaker.webp" width="68" alt="Mountainbreaker"></a><br><sub><b>Mountainbreaker</b><br>Strength &amp; haste</sub></td>
    <td align="center" width="25%"><a href="README/items/ring_tempest.webp"><img src="README/items/ring_tempest.webp" width="68" alt="Tempest"></a><br><sub><b>Tempest</b><br>Speed &amp; jump boost</sub></td>
  </tr>
</table>

## Starter Gift &amp; Gift Center

New worlds grant a **Starter Gift** with fixed and random supplies. The **Gift Center** unlocks **7 era gifts** (Steam–LuV) via BetterQuesting plus holiday/seasonal boxes (`O` or `/gifts`).

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/starter_gift.webp"><img src="README/items/starter_gift.webp" width="68" alt="Starter Gift"></a><br><sub><b>Starter Gift</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gifts-mail.webp"><img src="README/items/gifts-mail.webp" width="68" alt="Mail Gift Box"></a><br><sub><b>Mail Box</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gifts-birthday.webp"><img src="README/items/gifts-birthday.webp" width="68" alt="Birthday Gift Box"></a><br><sub><b>Birthday Box</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gifts-lottery.webp"><img src="README/items/gifts-lottery.webp" width="68" alt="Lottery Gift Box"></a><br><sub><b>Lottery Box</b></sub></td>
  </tr>
  <tr>
    <td align="center" width="25%"><a href="README/items/gifts-spring.webp"><img src="README/items/gifts-spring.webp" width="68" alt="Spring Box"></a><br><sub><b>Spring Box</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gifts-summer.webp"><img src="README/items/gifts-summer.webp" width="68" alt="Summer Box"></a><br><sub><b>Summer Box</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gifts-autumn.webp"><img src="README/items/gifts-autumn.webp" width="68" alt="Autumn Box"></a><br><sub><b>Autumn Box</b></sub></td>
    <td align="center" width="25%"><a href="README/items/gifts-winter.webp"><img src="README/items/gifts-winter.webp" width="68" alt="Winter Box"></a><br><sub><b>Winter Box</b></sub></td>
  </tr>
</table>

## Reincarnation

Use a **Reincarnation Crystal** to carry up to **16 stacks** of items into a new single-player world (slots unlock from Steam to MAX).

> **Warning**: **Single-player only (no LAN).** Reincarnation **permanently deletes the original save**, and stored items strip enchantments and custom NBT data.

<table>
  <tr>
    <td align="center" width="25%"><a href="README/items/reincarnation_crystal.webp"><img src="README/items/reincarnation_crystal.webp" width="68" alt="Reincarnation Crystal"></a><br><sub><b>Reincarnation Crystal</b><br>Starts next cycle</sub></td>
    <td align="center" width="75%"><a href="README/ui/reincarnation-zh.png"><img src="README/ui/reincarnation-zh.png" width="100%" alt="Reincarnation bank UI"></a><br><sub><b>Two rows of carryover slots (Steam → MAX), up to 16 stacks</b></sub></td>
  </tr>
</table>

## Machine Sound Mute (QoL)

Config file: `config/gtit/gtit_mute.json` (both default to `false`):

- **`mute_machine_working_sounds`**: Newly placed or unsaved GT5U machines default to muted; players can still unmute per-machine via the GUI button (also covers Bricked Blast Furnace and Black Hole Compressor loops).
- **`extra_mute`**: Force-cancels sounds on machines **without** a GUI mute button, including boiler steam vents, boiling/heating loops, and fluid pipe steam leaks.

## Commands

**Player Entry (No OP)**: `/gifts [ui|claim <ID>|help|tutorial]` (or `O`) to browse/claim gifts; press `B` to open a worn Dimensional Pocket.

> **Irreversible Command Warning**: Back up `config/gtit/` and your world before running `/gtit nekovm defultreset`, `timereset`, `/gtit gift reset` / `claimreset`, `/gtit signin admin reset`, `/gtit mail first` / `firstclear`, or `/gtitpockettransfer settle-consumed`.

| Module | Admin Commands (Default OP 2; some require OP 4 / SP owner) |
| --- | --- |
| **NekoVM** | `/gtit nekovm edit on\|off`, `reload`, `timereset`, `defultreset` (OP4), `/gtit presets` |
| **Gifts** | `/gtit gift reset`, `claimlist`, `claimreset [all\|player]` |
| **Sign-In** | `/gtit signin info [player]`, `reload`, `admin set <player> <days>`, `admin reset <player>` |
| **Lottery** | `/gtit lottery reload`, `help` |
| **Mail** | `/gtit mail send <player> <title> [body...]` (attaches held item), `first`, `firstclear`, `once <ID> <title> [body...]` |
| **Terminal &amp; Pocket** | `/gtit terminal` (in-game OP2 only; not on dedicated servers); `/gtitpockettransfer inspect <player>` / `settle-consumed <player> <token>` (OP4) |

Use `/gtit help [module]` or `/gtit tutorial [module]` for syntax (`gift` / `nekovm` / `presets` / `signin` / `lottery` / `mail`).

## Download &amp; Requirements

Current source version: **v2.1.51** · [Latest Release](https://github.com/MIAOKATZE/GT-Interesting-Thing/releases/latest) · [Wiki (ZH)](https://miaokatze.com/guide/gtit)

| Requirement | Version / Notes |
| --- | --- |
| **Target Pack** | GTNH **2.9.0–2.9.3** (tested on **2.9.3**) |
| **Game &amp; Loader** | Minecraft **1.7.10** · Forge **10.13.4.1614** |
| **Install On** | **Both client and server** |
| **Required Mods** | [MIAOKATZE Core](https://github.com/MIAOKATZE/MIAOKATZE-Core) **1.0.9** (min), GregTech, VendingMachine `0.4.103+` |

> Install the regular runtime JARs `gtit-v2.1.51.jar` and `miaokatzecore-v1.0.9.jar` (never `-dev.jar` or `-sources.jar`).

## License &amp; Credits

Code is licensed under [AGPLv3](LICENSE) with [reasonable additional terms](AGPL-ADDITIONAL-TERMS.md). Designated independent assets are licensed under [CC BY-NC-ND 4.0](ASSET-LICENSE.md). Applies from v2.1.11. See [NOTICE](NOTICE.md) and [asset-scope.json](LICENSES/asset-scope.json).

Music tracks `neko_bgm_1.ogg`, `neko_bgm_2.ogg`, and `neko_bgm_3.ogg` remain AGPL-3.0-only. Sound effects are CC BY-NC-ND 4.0.

- [AE2Things](https://github.com/asdflj/AE2Things) provided early reference code for the Infinity Cell.
- [GTNH ECO](https://github.com/Yang120231/GTNH-ECO-1.7.10) inspired exact large-number counting for the Neko Infinity Unit.
- Thanks to [VendingMachine](https://github.com/GTNewHorizons/VendingMachine) for the original vending concept and framework.
