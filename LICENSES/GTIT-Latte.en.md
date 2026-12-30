# GT-Interesting-Thing · Latte Series Adoption Notice

Starting with **GTIT v2.2.11**, MCAL 1.0 applies only to GTIT releases that include this notice and to versions of those releases with code changes that comply with section 3 of MCAL.

The [Chinese adoption notice](GTIT-Latte.zh-CN.md) and [Chinese license text](MCAL-1.0.zh-CN.md) govern interpretation. The bundled license matches the [published v1.0 text](https://github.com/MIAOKATZE/MCAL/blob/v1.0/MCAL-1.0.zh-CN.md). An [English translation](MCAL-1.0.en.md) is available for reference.

## 1. Work and versions

| Item | Designation |
| --- | --- |
| Licensor | MIAOKATZE, solely for original material it has authority to license. Material belonging to other rights holders retains its original terms. |
| Host Work | [GT-Interesting-Thing](https://github.com/MIAOKATZE/GT-Interesting-Thing) (GTIT) |
| License | [MIAOKATZE Core Asset License 1.0](MCAL-1.0.en.md), identified in this project as `LicenseRef-MCAL-1.0` |
| Covered releases | From v2.2.11, GTIT releases that include this notice and the full text of MCAL 1.0, and versions of those releases with code changes that comply with section 3 of MCAL |
| Distribution Packages | The ordinary and development JARs of GTIT. The sources JAR contains no Latte runtime assets. |

GTIT first issued a separate reservation of rights for the Latte series in v2.2.0. That version number is given for historical reference only. Releases that did not adopt MCAL remain subject to their accompanying notices and other valid grants.

## 2. Protected runtime assets

This notice designates the specific original designs of Little Latte, Latte, Latte the Soldier and the series’ cursor characters (including Block Cat), along with the associated artwork, animations and sound design listed below. **Protection includes the baked data itself.** The respective rights holders reserve all rights (ARR) except those expressly granted by MCAL or another valid authorization. Statutory exceptions remain unaffected.

Paths are relative to the JAR root. Coverage is limited to files actually included in the release. The exclusions in section 3 of this notice take priority.

| Path | Designated assets |
| --- | --- |
| `assets/gtit/latte/*.ltv` | Baked data for characters, cursors, the Cat Box and toys, including original expression in meshes, texture mapping, skeletal layouts, poses and animation tracks |
| `assets/gtit/textures/latte/*.png` | Character textures, portraits, cursors, toy animation frames and accompanying artwork for the series |
| `assets/gtit/textures/items/latte/*.png` | Icons for items, outfits and accessories in the series |
| `assets/gtit/textures/blocks/latte/*.png` | Original textures for blocks and models in the series |
| `assets/gtit/sounds/latte/*.ogg` | Original portions of character and interaction sound effects that the project has authority to license |

Under MCAL, you may repost a GTIT JAR, distribute it in a noncommercial modpack or retain the designated assets unchanged in the JAR after modifying GTIT code. You may not extract Latte assets from the GTIT JAR for separate distribution or distribute them in another project, a resource pack or a shell JAR. Section 3 of MCAL governs normal loading, rendering, caching and backups.

**Reconstructing standalone authoring assets from protected baked data is prohibited.** For example, reconstructing the geometry and animations in a `.ltv` file as an independently editable model project is subject to section 6 of MCAL and its exceptions, even if you never share the files or earn a profit.

## 3. Materials outside MCAL

| Path in the JAR | Contents | Applicable terms |
| --- | --- | --- |
| `assets/gtit/latte/paw.cam` | Camera and attachment parameters | Project default, AGPL-3.0-only |
| `assets/gtit/latte/paw.pads` | Cursor paw pad positioning parameters (left and right paw bone IDs and offset) | Project default, AGPL-3.0-only |
| `assets/gtit/latte/bogu.gtb` | Structure and block layout of the antique display shelf battlefield | Project default, AGPL-3.0-only |

All three files ship in ordinary and development JARs that include the runtime assets. The license in the table applies only to copyrightable portions that the project has authority to license. MCAL imposes no restrictions on model readers, rendering code, animation logic, shaders, asset formats, functional parameters or gameplay mechanics. You do not need this asset license to write an independent reader or independently create a replacement character.

Ordinary CC-licensed assets, other AGPL-licensed materials and third-party materials retain their respective terms and existing grants. This notice covers only original contributions that the project has authority to license. It claims no exclusive rights in real-world subjects or third-party creations.

## 4. Official presentation materials

The following paths are relative to the source tree root of the GTIT version adopting this notice. The presentation permissions in section 5 of MCAL apply only to the original Latte content in these files that the project has authority to license.

- In `README/latte/`, the files `hello.webp`, `portrait.webp`, `cursors.webp`, `forms.webp`, `handbook.webp`, `settings.webp` and `cursor-settings.webp`.
- `README/quests/latte-zh.webp` and `README/quests/latte-en.webp`.

You may share these materials with their original documentation or use them as illustrations in introductions, guides, reviews, wikis and videos, giving reasonable credit to the source. This permission does not cover extracting individual frames from the images or animations for distribution as an asset library. Section 5 of MCAL applies to players’ own gameplay recordings and screenshots. They do not thereby become official project materials.

## 5. Examples

| Use | Treatment under this license |
| --- | --- |
| A modpack author includes an unchanged GTIT JAR, keeps the notices and shares a noncommercial modpack free of charge. | Permitted. The licenses for the code and other assets must also be followed. |
| A developer changes the vending machine logic, identifies the build as modified and includes the unchanged Latte assets in the runnable GTIT modification. | Permitted. The code remains under the AGPL. |
| A creator streams the opening of the Cat Box, makes a tutorial, keeps Latte sound effects synchronized with the footage and receives platform revenue shares or viewer tips. | Permitted. Other music, assets and platform rules require separate consideration. |
| A nonprofit server accepts voluntary contributions toward hosting bills and offers nothing in return. | Permitted if all cost-sharing conditions in section 4 of MCAL are met. |
| A commercial server gives away Latte, sells memberships or items through other systems and supplies a custom client containing Latte. | Unauthorized even if the server does not sell Latte separately. |
| A client loads, decodes and renders a model in memory and calculates where each paw pad lands as the character moves. | Permitted as part of normal operation. |
| A user reconstructs a baked model as a standalone authoring project and keeps it only on their own computer. | Prohibited. Section 6 of MCAL covers reconstruction itself, subject to the exceptions in that section. |
| A developer removes all designated assets and substitutes an independently created character. | MCAL imposes no restrictions on the code or the independent replacement. Other applicable licenses still apply. |

If the same character later appears in a standalone desktop application, a website or another project, the relevant rights holder should separately designate the Host Work and Distribution Package. This GTIT notice does not automatically authorize reuse across projects.
