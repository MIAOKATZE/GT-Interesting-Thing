# 经典礼盒图标

39 款礼盒按 `GiftIconCatalog` 的登记顺序生成。纸盒、缎带、包边、蝴蝶结和挂件均为立体几何。原图只用来核对盒型、主色和登记顺序。正面挂件按游戏内名称分别建模。ToolGT 直接渲染 24×24 的静态透明 PNG。猫猫零食礼包由独立资源包维护。

旧版由 `gpt-image` 生成的礼盒母图裁切、缩小并整理描边，最终每枚 24×24。保留的 R4 审稿图可用来比对轮廓与配色，复建新版不需要母图。

需要 Python 3.10+、Node.js 18.3+ 和已安装依赖的 `ToolGT-像素风图标渲染`。默认在 GTIT 的同级目录查找工具，也可传 `--tool <路径>/render.js`。

从 GTIT 仓库根目录运行。第一行复建正式 PNG、清单及新手礼包回退图。第二行只检查确定性。第三行在空目录保留 GLB、渲染配方、检查结果和图标，追加 `--install` 可同时写回正式图。

```bash
python -B -X utf8 tools/artgen_catalog/gift_icons/generate.py
python -B -X utf8 tools/artgen_catalog/gift_icons/generate.py --check
python -B -X utf8 tools/artgen_catalog/gift_icons/generate.py --output build/classic-gifts
```

`palette.py` 中的 `cell` 从 1 开始，指向原始 8×4 审稿图 `approved_r4.png`。前 8 格和第 28 格与登记顺序相同，第 9 格是 `ae`，第 27 格才是 `festival`。后加的 ZPM 至 UXV 礼盒没有原图格号，主色参考 `GTValues.TIER_COLORS`。正式图和回退图按键名定位。

渲染器先执行 `--inspect`，再由 `render24.cjs` 调用 ToolGT 的投影、可见面采集和着色器。以 24×24、8 倍采样投影，合并 16 组亚像素偏移来稳定细笔画。电压字母沿盒面局部坐标挤出，透视随盒身变化。仅在全套模型和 PNG 摘要、边界、尺寸、透明断行及唯一性都通过后写入。模型和中间结果只放在被忽略的 `build/` 下。

`drawing.py` 负责盒身、折带和 GLB 封装。`enamel.py` 把轮廓挤出成镶边及釉面，`motifs.py` 按礼盒键名选择图案，科技和时令系列分别放在 `technology.py` 和 `seasonal.py`。`mount` 的三个数依次控制正面横向偏移、纵向偏移与挂件缩放。改动后应同时检查物品栏原尺寸、放大校样和实体模型。
