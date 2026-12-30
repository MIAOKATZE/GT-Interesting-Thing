// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade.api;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.trade.NekoTradeConfig;
import com.miaokatze.gtit.trade.NekoTradeEntry;

import cpw.mods.fml.common.DummyModContainer;
import cpw.mods.fml.common.LoadController;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;
import cpw.mods.fml.common.ModMetadata;
import cpw.mods.fml.common.registry.GameData;

/** 真实 Forge 物品、已存别名与生产贸易管线；仅在 Gradle scratch 目录运行。 */
public final class GtmbProjectorCompatibilityTest {

    private static final String TRADE_ID = "d7f5e8f2-247c-49af-b19b-d2f726ce34d0";
    private static final String CUSTOM_ID = "2f0c54f4-9f4c-47a5-a819-d462585dd899";
    private static final String GROUP_ID = "gtit-neko-hologram-projector";
    private static final String OLD_ITEM_ID = "gtit:neko_hologram_projector";
    private static final String GTMB_ITEM_ID = "gtmb:neko_hologram_projector";
    private static Item projector;

    private GtmbProjectorCompatibilityTest() {}

    public static void main(String[] args) throws Exception {
        if (!Boolean.getBoolean("gtit.projector.testScratch")) throw new IllegalStateException("scratch required");
        if (!MinecraftTestBootstrap.enter(GtmbProjectorCompatibilityTest.class, args)) return;
        projector = new Item();
        BundledTradeGroups.prepareDefaultSuppression();
        NekoCurrencyRegistrar.nekoCoinItem = Items.gold_nugget;
        NekoCurrencyRegistrar.shimmeringNekoCoinItem = Items.emerald;
        setPresence(false);
        check(
            JarAssetManifest.parse(JarAssetManifest.readJsonResource("assets/gtit/gtit/trade/index.json"))
                .getGroups()
                .isEmpty(),
            "GTIT no longer declares any GTMB trade injection");
        check(
            JarAssetManifest.readJsonResource("assets/gtit/gtit/trade/groups/neko_hologram_projector.json") == null,
            "retired projector exchange asset is absent");
        check(
            JarAssetManifest.readJsonResource("assets/gtit/bqtrades/base_trades.json")
                .get("version")
                .getAsInt() == 9,
            "main default group version unchanged");
        check(
            JarAssetManifest.readJsonResource("assets/gtit/bqtrades/base_trades.json")
                .getAsJsonArray("trades")
                .size() == 114,
            "base group includes the cat box, thirteen charms, three supplies and two coffee ingredients");
        check(
            !JarAssetManifest.readJsonResource("assets/gtit/bqquests/index.json")
                .toString()
                .contains("NekoHologramProj"),
            "projector quest no longer bundled");

        NekoTradeConfig.NekoTradeData data = new NekoTradeConfig.NekoTradeData();
        NekoTradeEntry custom = new NekoTradeEntry();
        custom.setId(CUSTOM_ID);
        custom.getToItems()
            .add(new NekoTradeEntry.ItemEntry("minecraft:paper", 0, 1));
        NekoTradeEntry legacy = new NekoTradeEntry();
        legacy.setId(TRADE_ID);
        legacy.getToItems()
            .add(new NekoTradeEntry.ItemEntry(OLD_ITEM_ID, 0, 1));
        legacy.setCurrency(new NekoTradeEntry.NekoCurrencyCost("shimmeringNeko", 1));
        data.getTrades()
            .add(custom);
        data.getTrades()
            .add(legacy);
        NekoTradeConfig.save(data);
        NekoTradeIntegrationAPI.GroupRecord oldRecord = new NekoTradeIntegrationAPI.GroupRecord(GROUP_ID, 2);
        oldRecord.tradeIds.add(TRADE_ID);
        oldRecord.save();
        NekoTradeIntegrationAPI.GroupRecord unrelated = new NekoTradeIntegrationAPI.GroupRecord("unit-custom", 7);
        unrelated.tradeIds.add(CUSTOM_ID);
        unrelated.save();
        byte[] unrelatedRecord = Files.readAllBytes(unrelated.path());
        retiredBridgeRemainsQuiescent();
        BundledTradeGroups.applyBundledGroups();
        check(find(TRADE_ID) == null && find(CUSTOM_ID) != null, "without GTMB removes only retired managed exchange");
        check(
            NekoTradeIntegrationAPI.GroupRecord.load(GROUP_ID) == null,
            "retired group leaves no registration record");

        setPresence(true);
        register(projector, GTMB_ITEM_ID);
        persistedAlias();
        // GTMB present and fully registered: remove the prior exchange rather than upgrading it.
        NekoTradeConfig.save(data);
        oldRecord.save();
        BundledTradeGroups.applyBundledGroups();
        check(find(TRADE_ID) == null && find(CUSTOM_ID) != null, "installed GTMB also retires the managed exchange");
        applyAssetQueue();
        BundledTradeGroups.applyBundledGroups();
        check(find(TRADE_ID) == null, "restart never reinjects retired exchange");
        check(
            java.util.Arrays.equals(unrelatedRecord, Files.readAllBytes(unrelated.path())),
            "unrelated group record unchanged");

        // Losing the integration receipt must not strand the original fixed UUID or remove custom trades.
        NekoTradeConfig.save(data);
        BundledTradeGroups.applyBundledGroups();
        check(
            find(TRADE_ID) == null && find(CUSTOM_ID) != null,
            "lost-record cleanup only targets stable managed UUID");
        setPresence(false);
        System.out.println("GtmbProjectorCompatibilityTest passed");
    }

    private static void retiredBridgeRemainsQuiescent() throws Exception {
        String id = BundledTradeGroups.BASE_GROUP_ID;
        NekoTradeIntegrationAPI.GroupRecord record = new NekoTradeIntegrationAPI.GroupRecord(id, 1);
        record.handledUpdateTag = "1.0.0";
        record.tradeIds.add("MIAO1");
        record.save();
        try {
            byte[] before = Files.readAllBytes(record.path());
            BundledTradeGroups.applyBundledGroups();
            BundledTradeGroups.dismissDefaultGroupUpdate();
            check(
                BundledTradeGroups.PROMPT_NONE.equals(BundledTradeGroups.getPromptState())
                    && java.util.Arrays.equals(before, Files.readAllBytes(record.path())),
                "Startup and dismissal never reinstall a legacy base group or advance its receipt");
            BundledTradeGroups.markUpdateTagHandled();
            check(
                BundledTradeGroups.UPDATE_TAG.equals(NekoTradeIntegrationAPI.GroupRecord.load(id).handledUpdateTag),
                "Explicit acknowledgement still persists to the legacy receipt");
        } finally {
            record.delete();
        }
    }

    private static void applyAssetQueue() {
        NekoTradeIntegrationAPI.registerTradeAssetsFromJar("gtit");
        NekoTradeIntegrationAPI.applyQueuedGroups();
    }

    private static NekoTradeEntry find(String id) {
        for (NekoTradeEntry entry : NekoTradeConfig.load()
            .getTrades()) if (id.equals(entry.getId())) return entry;
        return null;
    }

    private static void setPresence(boolean present) throws Exception {
        Loader loader = Loader.instance();
        Field names = ReflectTestHelper.field(Loader.class, "namedMods");
        Map<String, ModContainer> mods = new HashMap<>();
        if (present) {
            ModMetadata metadata = new ModMetadata();
            metadata.modId = "gtmb";
            mods.put("gtmb", new DummyModContainer(metadata));
        }
        names.set(loader, mods);
        ReflectTestHelper.set(Loader.class, loader, "modController", new LoadController(loader));
    }

    private static void register(Item item, String id) throws Exception {
        Method main = ReflectTestHelper.method(GameData.class, "getMain");
        Method register = ReflectTestHelper.method(GameData.class, "registerItem", Item.class, String.class, int.class);
        register.invoke(main.invoke(null), item, id, -1);
    }

    /** A saved 2.1.x world uses the GTMB name in ItemData and the old spelling only in ItemAliases. */
    private static void persistedAlias() throws Exception {
        Method main = ReflectTestHelper.method(GameData.class, "getMain");
        GameData current = (GameData) main.invoke(null);
        Constructor<GameData> copy = GameData.class.getDeclaredConstructor(GameData.class);
        copy.setAccessible(true);
        GameData original = copy.newInstance(current);
        GameData.GameDataSnapshot snapshot = GameData.buildItemDataList();
        check(!snapshot.idMap.containsKey("\u0002" + OLD_ITEM_ID), "old name is not a live registration");
        check(snapshot.idMap.put("\u0002" + GTMB_ITEM_ID, 24001) != null, "registered GTMB item");
        Method replace = ReflectTestHelper.method(GameData.class, "set", GameData.class);
        try {
            check(
                GameData
                    .injectWorldIDMap(
                        snapshot.idMap,
                        Collections.emptySet(),
                        Collections.emptyMap(),
                        Collections.singletonMap(OLD_ITEM_ID, GTMB_ITEM_ID),
                        snapshot.blockSubstitutions,
                        snapshot.itemSubstitutions,
                        false,
                        true)
                    .isEmpty(),
                "2.1.x saved alias reloads without any missing mapping");
            NBTTagCompound saved = new NBTTagCompound();
            saved.setShort("id", (short) 24001);
            saved.setByte("Count", (byte) 2);
            saved.setShort("Damage", (short) 7);
            NBTTagCompound tool = new NBTTagCompound();
            NBTTagCompound draft = new NBTTagCompound();
            draft.setString("preset", "preserved-user-draft");
            tool.setTag("gtitHologramDraft", draft);
            saved.setTag("tag", tool);
            ItemStack loaded = ItemStack.loadItemStackFromNBT(saved);
            check(loaded != null && loaded.getItem() == projector, "saved numeric ID loads real GTMB item");
            check(
                loaded.stackSize == 2 && loaded.getItemDamage() == 7 && tool.equals(loaded.stackTagCompound),
                "Forge keeps count, damage and complete tool NBT");
            check(Item.itemRegistry.getObject(OLD_ITEM_ID) == projector, "native Forge restores saved alias");
            GameData.GameDataSnapshot next = GameData.buildItemDataList();
            check(
                Integer.valueOf(24001)
                    .equals(next.idMap.get("\u0002" + GTMB_ITEM_ID)) && !next.idMap.containsKey("\u0002" + OLD_ITEM_ID)
                    && GTMB_ITEM_ID.equals(
                        GameData.getItemRegistry()
                            .getAliases()
                            .get(OLD_ITEM_ID)),
                "next save keeps one canonical item and a separate alias");
        } finally {
            replace.invoke(current, original);
        }
    }

}
