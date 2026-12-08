# GT-Interesting-Thing (GTIT) 约定与能力活地图

## 核心边界
1. 版本与依赖以 `gradle.properties`、`dependencies.gradle` 与 `GTInterestingThing.java` 的 `@Mod` 为准，不硬编码旧版本号。
2. `dependencies.gradle` 中 AE2/ModularUI/ModularUI2/GTNHLib/Baubles 故意用 `api` 供测试类路径消费；`Thaumcraft` 严格保持 `compileOnly` + `runtimeOnlyNonPublishable`，禁止升格污染发布 POM。
3. 复用 `MIAOKATZE-Core`，不在 GTIT 另造轮子：`QuestDefinitionPreflight`/`QuestPackPreflight`/`QuestProgressRecovery`、`AtomicFilePublisher`、`ItemOrderCatalog`、`MiaoVision*`、`TooltipPages`/`RecipeRegistration`。
4. `bqquests/miao/index.json` 为空承接旧综合包清理；BQ 注入在 `FMLServerStartedEvent` 执行，主类保持 `required-before:gregtech`。
5. 门禁：`python -B -X utf8 tools/verify_gtit_boundaries.py --with-mod-lint`、`python -B -X utf8 tools/verify_item_order_catalog.py`、`python -B -X utf8 -m unittest discover -s tools/tests`；实机场景见 `plan/测试维度指南.md`。

## 内部主入口
- 入口与注册：`com.miaokatze.gtit.main.GTInterestingThing`、`register.{ItemRegistrar,BlockRegistrar,MultiblockMachineRegistrar,GTITItemOrderCatalog}`、`common.api.enums.GTITItemList`
- 业务模块：`trade/*`、`gift/{GiftService,GiftShellCatalog,GiftIconCatalog}`、`reincarnation/*`、`common/items/pocket/*`、`crossmod/{bq,taum}/*`
