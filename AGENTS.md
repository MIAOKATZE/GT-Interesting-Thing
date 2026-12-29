# GTIT

- BQ 只维护 GTIT 任务和 `gtit-injected.json` 的 `gtit` 键。在 `FMLServerStartedEvent` 注入，避开其他模组启动时的整库重载。任务进度恢复和物品排序复用 Core。
- 改依赖时同时核对测试类路径与发布 POM，避免把 Thaumcraft 传递给下游。
- 实机按私仓 `MiaoTestLab/README.md` 用普通包和外置探针。

在 CodeGT 工作区给第一条命令加 `--with-mod-lint`。

```bash
python -B -X utf8 tools/verify_gtit_boundaries.py
python -B -X utf8 tools/verify_item_order_catalog.py
python -B -X utf8 -m unittest discover -s tools/tests
```
