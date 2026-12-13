// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.infinitycell;

import java.lang.reflect.Field;
import java.util.regex.Pattern;

import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;

import com.miaokatze.gtit.testutil.NativeAeTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.testutil.SimpleAssert;

import appeng.api.AEApi;
import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.config.FuzzyMode;
import appeng.api.config.Upgrades;
import appeng.api.implementations.items.IUpgradeModule;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.integration.modules.NEIHelpers.NEICellSearchFilter;
import appeng.util.Platform;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import cpw.mods.fml.common.registry.GameRegistry;

/** Real AE2 registry/NEI calls, without a running world or client window. */
public final class InfinityCellClientQueryTest {

    private static final class Storage extends StorageManager {

        int queries;

        Storage() {
            super("infinity_query_test");
        }

        @Override
        public DataStorage getStorage(ItemStack item, IAEStackType<?> type) {
            queries++;
            if (Platform.isClient()) throw new AssertionError("Client queried server-backed storage");
            return super.getStorage(item, type);
        }
    }

    private static final class Warnings extends AbstractAppender {

        int count;

        Warnings() {
            super("infinity-query-test", null, null, true);
        }

        @Override
        public void append(LogEvent event) {
            if (event.getLevel() == Level.WARN || event.getLevel() == Level.ERROR || event.getLevel() == Level.FATAL)
                count++;
        }
    }

    public static void main(String[] args) throws Exception {
        if (!NativeAeTestBootstrap.enter(InfinityCellClientQueryTest.class, args)) return;
        cpw.mods.fml.server.FMLServerHandler.instance();
        Field instance = ReflectTestHelper.field(StorageManager.class, "instance");
        Object previous = instance.get(null);
        String oldThreadName = Thread.currentThread()
            .getName();
        org.apache.logging.log4j.core.Logger log = (org.apache.logging.log4j.core.Logger) LogManager.getLogger("gtit");
        Warnings warnings = new Warnings();
        warnings.start();
        log.addAppender(warnings);
        try {
            AEApi.instance()
                .registries()
                .cell()
                .addCellHandler(new InfinityCellHandler());
            ItemStack[] cells = { new ItemStack(new ItemNekoInfinityStorageUnit()),
                new ItemStack(new RetiredInfinityCell(StorageChannel.ITEMS)),
                new ItemStack(new RetiredInfinityCell(StorageChannel.FLUIDS)) };
            Thread.currentThread()
                .setName("NEI Item Filtering");
            SimpleAssert.that(Platform.isClient(), "NEI worker is a logical client even in a physical-server fixture");
            instance.set(null, null);
            clientQueries(cells);
            SimpleAssert.eq(0, warnings.count, "uninitialized client queries produce no storage warning");

            Storage storage = new Storage();
            clientQueries(cells);
            SimpleAssert.eq(0, storage.queries, "integrated-server singleton is inaccessible to client queries");
            SimpleAssert.eq(0, warnings.count, "client queries never enter the exception fallback");

            Thread.currentThread()
                .setName("Server thread");
            SimpleAssert.that(Platform.isServer(), "integrated and dedicated server work uses effective side");
            serverRoundTrip(cells[0]);
            verifyRetiredReaders(cells, storage);
            verifyWorkbench();
            SimpleAssert.that(storage.queries > 0, "server requests still reach real storage");
            int serverQueries = storage.queries;
            Thread.currentThread()
                .setName("NEI Item Filtering");
            clientQueries(cells);
            SimpleAssert.eq(serverQueries, storage.queries, "populated server inventories cannot leak into NEI");

            Thread.currentThread()
                .setName("Server thread");
            instance.set(null, null);
            SimpleAssert.eq(
                null,
                AEApi.instance()
                    .registries()
                    .cell()
                    .getCellInventory(cells[0], null, InfinityStackTypes.ITEM_STACK_TYPE),
                "unready server storage remains unavailable");
            SimpleAssert.eq(1, warnings.count, "real server lifecycle failure retains its warning");
            System.out.println(
                "InfinityCellClientQueryTest: 6 cases passed (native NEI, isolation, server storage, diagnostics, retired readers, workbench)");
        } finally {
            instance.set(null, previous);
            Thread.currentThread()
                .setName(oldThreadName);
            log.removeAppender(warnings);
            warnings.stop();
        }
    }

    private static void verifyRetiredReaders(ItemStack[] cells, Storage storage) {
        final String uuid = cells[0].getTagCompound()
            .getString(InfinityCellConstants.DISKUUID);
        for (int i = 1; i <= 2; i++) {
            StorageChannel channel = i == 1 ? StorageChannel.ITEMS : StorageChannel.FLUIDS;
            SimpleAssert.eq(
                null,
                AEApi.instance()
                    .registries()
                    .cell()
                    .getCellInventory(cells[i], null, channel),
                "unused carrier has no inventory");
            SimpleAssert.that(!cells[i].hasTagCompound(), "unused carrier does not allocate an identity");
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString(InfinityCellConstants.DISKUUID, uuid);
            cells[i].setTagCompound(tag);
        }
        // Both carriers deliberately share one UUID. Only the original channel may be read from each.
        verifyReader(
            cells[0],
            cells[1],
            cells[2],
            StorageChannel.ITEMS,
            AEItemStack.create(new ItemStack(Items.iron_ingot, 61)),
            storage);
        verifyReader(
            cells[0],
            cells[2],
            cells[1],
            StorageChannel.FLUIDS,
            AEFluidStack.create(new FluidStack(FluidRegistry.WATER, 1600)),
            storage);
    }

    @SuppressWarnings("unchecked")
    private static <T extends IAEStack<T>> void verifyReader(ItemStack unit, ItemStack carrier, ItemStack other,
        StorageChannel channel, T stack, Storage storage) {
        final var cells = AEApi.instance()
            .registries()
            .cell();
        final IAEStackType<T> type = (IAEStackType<T>) InfinityStackTypes.of(channel);
        final IMEInventoryHandler<T> live = cells.getCellInventory(unit, null, type);
        SimpleAssert.eq(null, live.injectItems(stack, Actionable.MODULATE, null), "new unit accepts stock");
        SimpleAssert.eq(null, cells.getCellInventory(other, null, type), "no other typed channel");
        SimpleAssert.eq(null, cells.getCellInventory(other, null, channel), "no other legacy channel");
        SimpleAssert.eq(null, storage.getStorage(other, type), "no cross-channel bucket");
        final IMEInventoryHandler<T> reader = cells.getCellInventory(carrier, null, type);
        final IMEInventoryHandler<T> legacy = cells.getCellInventory(carrier, null, channel);
        SimpleAssert.eq(AccessRestriction.READ, reader.getAccess(), "read-out only");
        SimpleAssert.that(!reader.canAccept(stack), "drive must not advertise a writable destination");
        storage.setDirty(false);
        SimpleAssert.that(reader.injectItems(stack, Actionable.SIMULATE, null) == stack, "simulation rejects writes");
        SimpleAssert.that(legacy.injectItems(stack, Actionable.MODULATE, null) == stack, "real writes rejected");
        SimpleAssert.eq(
            stack.getStackSize(),
            reader.extractItems(stack, Actionable.SIMULATE, null)
                .getStackSize(),
            "stock visible");
        SimpleAssert.that(!storage.isDirty(), "simulations and rejected writes are inert");
        SimpleAssert.eq(
            stack.getStackSize(),
            legacy.extractItems(stack, Actionable.MODULATE, null)
                .getStackSize(),
            "stock can be drained");
        SimpleAssert.that(storage.isDirty(), "drain must persist");
        SimpleAssert.eq(null, reader.extractItems(stack, Actionable.MODULATE, null), "no double withdrawal");
        SimpleAssert.eq(null, live.extractItems(stack, Actionable.SIMULATE, null), "same UUID has only one bucket");
    }

    private static final class FuzzyCard extends Item implements IUpgradeModule {

        @Override
        public Upgrades getType(ItemStack stack) {
            return Upgrades.FUZZY;
        }
    }

    private static void verifyWorkbench() {
        final ItemNekoInfinityStorageUnit unit = new ItemNekoInfinityStorageUnit();
        final ItemStack cell = new ItemStack(unit);
        final Item card = new FuzzyCard();
        GameRegistry.registerItem(card, "gtit_test_fuzzy_card");
        unit.getConfigInventory(cell)
            .setInventorySlotContents(0, new ItemStack(Items.iron_ingot));
        unit.getUpgradesInventory(cell)
            .setInventorySlotContents(1, new ItemStack(card));
        unit.setFuzzyMode(cell, FuzzyMode.PERCENT_50);
        final InfinityCellInventoryHandler handler = (InfinityCellInventoryHandler) AEApi.instance()
            .registries()
            .cell()
            .getCellInventory(cell, null, StorageChannel.ITEMS);
        SimpleAssert.that(handler.isPreformatted() && handler.isFuzzy(), "native partition and fuzzy upgrade");
        SimpleAssert.eq(FuzzyMode.PERCENT_50, unit.getFuzzyMode(cell), "mode persisted");
        final RetiredInfinityCell old = new RetiredInfinityCell(StorageChannel.ITEMS);
        final ItemStack saved = new ItemStack(old);
        saved.setTagCompound(
            (NBTTagCompound) cell.getTagCompound()
                .copy());
        SimpleAssert.that(old.isEditable(saved), "old upgrade can be recovered");
        SimpleAssert.eq(
            Items.iron_ingot,
            old.getConfigInventory(saved)
                .getStackInSlot(0)
                .getItem(),
            "partition retained");
        SimpleAssert.eq(
            card,
            old.getUpgradesInventory(saved)
                .decrStackSize(1, 1)
                .getItem(),
            "old upgrade returned");
        SimpleAssert.eq(
            null,
            old.getUpgradesInventory(saved)
                .getStackInSlot(1),
            "upgrade returned only once");
    }

    private static void clientQueries(ItemStack[] cells) {
        NEICellSearchFilter.Filter filter = new NEICellSearchFilter.Filter(Pattern.compile("iron"));
        for (ItemStack cell : cells) {
            SimpleAssert.that(
                AEApi.instance()
                    .registries()
                    .cell()
                    .isCellHandled(cell),
                "native storage-slot recognition remains available on clients");
            NBTTagCompound before = cell.hasTagCompound() ? (NBTTagCompound) cell.getTagCompound()
                .copy() : null;
            for (int repeat = 0; repeat < 100; repeat++) {
                SimpleAssert
                    .that(!filter.matches(cell), "native NEI accepts unavailable external contents as no match");
                for (StorageChannel channel : StorageChannel.values()) {
                    SimpleAssert.eq(
                        null,
                        AEApi.instance()
                            .registries()
                            .cell()
                            .getCellInventory(cell, null, channel),
                        "legacy client query cannot construct an inventory");
                }
                for (IAEStackType<?> type : InfinityStackTypes.allSupportedTypes()) {
                    SimpleAssert.eq(
                        null,
                        AEApi.instance()
                            .registries()
                            .cell()
                            .getCellInventory(cell, null, type),
                        "typed client query cannot construct an inventory");
                }
            }
            SimpleAssert.eq(before, cell.getTagCompound(), "client query neither creates nor changes cell NBT");
        }
    }

    @SuppressWarnings("unchecked")
    private static void serverRoundTrip(ItemStack cell) {
        int[] saves = { 0 };
        IMEInventoryHandler<IAEItemStack> handler = AEApi.instance()
            .registries()
            .cell()
            .getCellInventory(cell, inventory -> saves[0]++, InfinityStackTypes.ITEM_STACK_TYPE);
        SimpleAssert.that(handler instanceof InfinityCellInventoryHandler, "server item inventory is preserved");
        IAEItemStack offered = AEItemStack.create(new ItemStack(Items.iron_ingot, 9));
        StorageManager manager = StorageManager.getInstance();
        DataStorage bucket = manager.getStorage(cell);
        NBTTagCompound tag = cell.getTagCompound();
        tag.setBoolean(InfinityCellConstants.IS_EMPTY, true);
        manager.setDirty(false);
        SimpleAssert.eq(null, handler.injectItems(offered, Actionable.SIMULATE, null), "simulation can accept items");
        SimpleAssert.that(tag.getBoolean(InfinityCellConstants.IS_EMPTY), "simulation preserves legacy cell metadata");
        SimpleAssert.eq(0, saves[0], "simulation does not notify the host");
        SimpleAssert.that(!manager.isDirty(), "simulation does not mark world storage dirty");
        SimpleAssert
            .eq(null, handler.injectItems(offered, Actionable.MODULATE, null), "server stores all offered items");
        SimpleAssert.that(!tag.hasKey(InfinityCellConstants.IS_EMPTY), "actual insertion clears the legacy hint");
        SimpleAssert.eq(1, saves[0], "actual insertion notifies the host once");
        SimpleAssert.that(manager.isDirty(), "actual insertion marks world storage dirty");
        IAEItemStack request = offered.copy();
        request.setStackSize(4);
        SimpleAssert.eq(
            4L,
            handler.extractItems(request, Actionable.MODULATE, null)
                .getStackSize(),
            "real server storage extraction still works");
        SimpleAssert.that(
            cell.hasTagCompound() && !cell.getTagCompound()
                .getString(InfinityCellConstants.DISKUUID)
                .isEmpty(),
            "only the server assigns and persists storage identity");
        NBTTagList saved = (NBTTagList) bucket.writeToNBT();
        DataStorage reloaded = DataStorage.readFromNBT(bucket.getRawUUID(), saved, StorageChannel.ITEMS);
        SimpleAssert.eq(
            5L,
            reloaded.getItems()
                .findPrecise(offered)
                .getStackSize(),
            "positive count survives reload");
        manager.setDirty(false);
        SimpleAssert.eq(
            5L,
            handler.extractItems(offered, Actionable.MODULATE, null)
                .getStackSize(),
            "server can extract the last items");
        SimpleAssert.eq(3, saves[0], "each actual extraction notifies the host");
        SimpleAssert.that(manager.isDirty(), "actual extraction marks world storage dirty");
        SimpleAssert.eq(
            1,
            bucket.getItems()
                .size(),
            "extraction leaves depleted records for iteration to prune");
        IAEItemStack huge = offered.copy();
        huge.setStackSize(Long.MAX_VALUE);
        SimpleAssert.eq(
            8L,
            handler.injectItems(huge, Actionable.SIMULATE, null)
                .getStackSize(),
            "zero record receives the same new-type capacity as an absent record");
        NBTTagCompound worldData = new NBTTagCompound();
        manager.writeToNBT(worldData);
        SimpleAssert.eq(
            0,
            bucket.getItems()
                .size(),
            "world save prunes the depleted record");
        SimpleAssert.eq(
            0,
            worldData.getTagList(InfinityCellConstants.DISKLIST, 10)
                .tagCount(),
            "world save omits empty item buckets");
        SimpleAssert.eq(
            8L,
            handler.injectItems(huge, Actionable.SIMULATE, null)
                .getStackSize(),
            "capacity is independent of whether the zero record was pruned");
    }
}
