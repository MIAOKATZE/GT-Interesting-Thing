# GT-Interesting-Thing licensing and attribution

**MIAOKATZE** publishes [GT-Interesting-Thing](https://github.com/MIAOKATZE/GT-Interesting-Thing) (GTIT, mod ID `gtit`). Each license applies to the material it designates. The [asset scope](legal/asset-scope.json) lists the file rules in order. Later matches take priority. Runtime paths below start at the JAR root.

GTIT has licensed code and assets separately since v2.1.11. This notice covers only material the identified rights holders have authority to license. Existing valid grants remain in force.

## Code and functional material

The default code license returns to AGPL-3.0-only with the project’s additional terms in v2.2.17. For v2.2.16, see the BSD-3-Clause + Additional Terms shipped with that version.

Project code and otherwise undesignated functional material use the [GNU Affero General Public License, version 3](LICENSE) (AGPL-3.0-only). The [additional terms](AGPL-ADDITIONAL-TERMS.md) apply to designated code. Preserve the unmodified AGPL text. You may modify, distribute and commercially use the code under its terms. When using assets with the code, check their permissions separately.

The project link above identifies the source for attribution. Distributors must also meet applicable AGPL Corresponding Source obligations. If you use a network address to provide source, recipients must be able to obtain the corresponding version there. Other methods permitted by the AGPL remain available.

## Independent assets (CC BY-NC-ND 4.0)

The following general rules apply subject to the specific [Latte designations](#latte-assets-mcal-10) and third-party rights.

| Path | Material | License |
| --- | --- | --- |
| `assets/gtit/textures/**/*.png` | Independent project artwork | CC-BY-NC-ND-4.0 |
| `assets/gtit/sounds/**/*.ogg` | Project sound effects to the extent the project holds the relevant rights | CC-BY-NC-ND-4.0 |
| `assets/gtit/sounds/neko_bgm_1.ogg` | Music | AGPL-3.0-only |
| `assets/gtit/sounds/neko_bgm_2.ogg` | Music | AGPL-3.0-only |
| `assets/gtit/sounds/neko_bgm_3.ogg` | Music | AGPL-3.0-only |

The [Creative Commons Attribution–NonCommercial–NoDerivatives 4.0 International license](LICENSE-CC-BY-NC-ND.txt) governs the designated CC assets. The [official legal code](https://creativecommons.org/licenses/by-nc-nd/4.0/legalcode.en) controls the meaning of NonCommercial, Adapted Material and Share.

- You may reproduce and share unadapted material for noncommercial purposes. You may make and reproduce adaptations for noncommercial purposes. Sharing adaptations requires a separate legal basis. Necessary technical changes under section 2(a)(4) are permitted. Whether sponsorship, advertising or donations affect a use depends on the circumstances.
- Synchronizing a covered musical work, performance or sound recording with moving images creates Adapted Material. Check the rights for each recording before publishing a video or stream. The video permissions for Latte assets below do not extend to CC assets.
- When sharing, follow section 3. Preserve supplied credits, copyright, license and warranty notices, link to the source where reasonably practicable, identify changes and retain prior modification notices. Include the license or its link. A clear accompanying notice can cover multiple files. Keep the asset attribution with separately shared files. Honor removal requests under section 3(a)(3) to the extent reasonably practicable.
- Do not impose terms or technical measures that restrict recipients’ licensed rights. Section 6 governs termination and reinstatement.

## Latte assets (MCAL 1.0)

**Adoption notice.** Starting with **GTIT v2.2.12**, MIAOKATZE licenses the original Latte material designated below under the [MIAOKATZE Core Asset License 1.0](LICENSE-MCAL.md) (`LicenseRef-MCAL-1.0`). The [English text](https://github.com/MIAOKATZE/MCAL/blob/f5799ed995327b66558cfa0531ec6a242d9272a2/MCAL-1.0.en.md) bundled with these releases governs interpretation. GTIT v2.2.11 retains its own MCAL 1.0 terms and adoption notice, with Chinese governing interpretation. Earlier releases retain their accompanying terms, including the separate Latte rights reservation introduced in v2.2.0.

The Host Work is GTIT. Distribution Packages are its ordinary and development JARs carrying this notice and the full license, including runnable code modifications under MCAL section 3. The sources JAR omits the runtime assets. **All rights reserved (ARR)** except as expressly granted under MCAL or another valid authorization. Statutory exceptions remain unaffected.

### Runtime assets

Coverage includes the original designs of Little Latte, Latte, Latte the Soldier and the cursor characters including Block Cat. It extends only to the designated material actually present in a package. JARs with Latte assets include a short `COPYRIGHT.txt` in each directory below.

| Path | Protected material |
| --- | --- |
| `assets/gtit/latte/*.ltv` | Baked character, cursor, Cat Box and toy data, including original expression in meshes, texture mapping, skeletal layouts, poses and animation tracks |
| `assets/gtit/textures/latte/*.png` | Character textures, portraits, cursors, toy frames and related artwork |
| `assets/gtit/textures/items/latte/*.png` | Item, outfit and accessory icons |
| `assets/gtit/textures/blocks/latte/*.png` | Block and model textures |
| `assets/gtit/sounds/latte/*.ogg` | Original character and interaction sound design |

The following files are outside MCAL. Their copyrightable project material follows AGPL-3.0-only.

| Path | Purpose |
| --- | --- |
| `assets/gtit/latte/paw.cam` | Camera and attachment parameters |
| `assets/gtit/latte/paw.pads` | Cursor paw pad positioning using bone IDs and an offset |
| `assets/gtit/latte/bogu.gtb` | Battlefield structure and block layout |

MCAL leaves readers, rendering code, shaders, formats, functional parameters, gameplay mechanics and independent replacements outside its scope.

- **Play and redistribution.** You may play, back up and redistribute the JAR, including in noncommercial modpacks. Keep any designated assets unchanged inside the package and retain credits, sources, this notice, the license and third-party notices. Identify modified builds. You may remove assets or replace them with independent work you have the right to use.
- **Servers.** You may use the assets on noncommercial servers. MCAL prohibits their use to operate or promote commercial servers, even if Latte is free. Nonprofit cost sharing must meet all conditions in section 4, including fully voluntary contributions without rewards, actual necessary costs only and refunds of any excess.
- **Baked data.** The baked data itself is protected. Normal decoding, caching and rendering are permitted. Subject to section 6 and its exceptions, you may not modify, separately distribute or transplant the assets, or reconstruct standalone authoring assets from baked data, even privately without profit.

### Official presentation materials

Section 5 covers the original Latte content in these files, relative to the source tree root.

- `README/latte/hello.webp`, `README/latte/portrait.webp`, `README/latte/cursors.webp`, `README/latte/forms.webp`, `README/latte/handbook.webp`, `README/latte/settings.webp`, `README/latte/cursor-settings.webp`
- `README/quests/latte-zh.webp`, `README/quests/latte-en.webp`

You may share them with the documentation or illustrate guides, reviews, wikis and videos. Credit the work and source where reasonably practicable. Creators may share their own gameplay recordings, streams and screenshots with in-game Latte sounds and receive platform revenue, creator payments and voluntary tips. These permissions exclude commercial server promotion and distribution of isolated sounds, frames or other reusable assets.

## Attribution and other rights

The Neko vending machine adapts the tab strip, input background, toolbar icons and cooldown overlay, along with portions of the search field, trade panel and item dispensing code from [VendingMachine](https://github.com/GTNewHorizons/VendingMachine), Copyright (c) 2025 cubefury. The [MIT license and copyright notice](LICENSES/VendingMachine-MIT.txt) accompany the source and binary distributions.

Retain project identification, source links and genuine author, modification and third-party notices. Keep scope and provenance records consistent across source and binary distributions. Identify unofficial builds and avoid implying endorsement. File names, directory locations and Git authorship alone do not establish ownership.

Third-party and unverified material, Minecraft, dependencies, public domain works and CC0 contributions retain their respective status. Each separate permission covers only the recipients, material and uses it specifies. Applicable license texts govern any conflict with these summaries, including termination and reinstatement. Statutory rights and exceptions remain intact.

## Independent legal obligations

Operators remain responsible for applicable taxes, business registrations, permits, consumer rights, privacy and protections for minors. Requirements depend on the jurisdiction and activity. The author provides no operating credentials or approvals. Fees and donations alone do not establish an AGPL violation. This paragraph and section 6 of the code additional terms create no licensing conditions, approval procedures or termination grounds.
