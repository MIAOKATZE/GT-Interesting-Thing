// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.common.items.pocket.PocketTestFixtures.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.widget.scroll.ScrollArea;
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.gui.pocket.NekoPocketContainer;
import com.miaokatze.gtit.gui.pocket.PocketSlots;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;

public final class PocketStorageAndStackLimitTest {

    private PocketStorageAndStackLimitTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put(
            "native_storage_scrollbar_drag_and_viewport_bounds",
            PocketStorageAndStackLimitTest::nativeStorageScrollbarDragAndViewportBounds);
        cases.put("storage_and_fluid_tail_round_trip", PocketStorageAndStackLimitTest::storageAndFluidTailRoundTrip);
        cases.put("deposit_targets_skip_bound_slots", PocketStorageAndStackLimitTest::depositTargetsSkipBoundSlots);
        cases.put(
            "storage_slot_write_enforces_per_item_tier",
            PocketStorageAndStackLimitTest::storageSlotWriteEnforcesPerItemTier);
        cases.put("vanilla_drag_and_double_click", PocketGestureChecks::dragAndCollect);
        cases.put("quick_move_boundaries", PocketGestureChecks::quickMove);
        cases.put("number_key_and_precise_snapshot", PocketGestureChecks::swapAndSnapshot);
        cases.put("oversized_slot_packet_int_roundtrip", PocketStorageAndStackLimitTest::oversizedSlotPacketRoundTrip);
        cases.put(
            "oversized_storage_native_click_safe_append",
            PocketStorageAndStackLimitTest::oversizedStorageNativeClickSafeAppend);
        TestRunner.run(PocketStorageAndStackLimitTest.class, cases);
    }

    /** 实际 Container 点击、工厂存储槽与原生同步回调链的超大堆补入回归。 */
    private static void oversizedStorageNativeClickSafeAppend() {
        final PocketInventory inventory = PocketInventory.readFrom(new NBTTagCompound());
        final int[] count = { 64 };
        inventory.setUpgradeProbes(() -> false, () -> count[0] > 0);
        inventory.setStackCountProbe(() -> count[0]);
        final ModularSlot slot = new PocketSlots().storage(inventory, 0);
        final int[] callbacks = { 0 };
        slot.changeListener((stack, amount, client, init) -> callbacks[0]++);
        final ModularContainer notificationContainer = new ModularContainer() {

            @Override
            public void onSlotChanged(ModularSlot changed, ItemStack stack, boolean amount) {}
        };
        final com.cleanroommc.modularui.value.sync.PanelSyncManager manager = new com.cleanroommc.modularui.value.sync.PanelSyncManager(
            new com.cleanroommc.modularui.value.sync.ModularSyncManager(false),
            false) {

            @Override
            public ModularContainer getContainer() {
                return notificationContainer;
            }
        };
        // Transport/polling is replaced; native ItemSlotSH.onSlotUpdate and ModularSlot callbacks still run.
        final com.cleanroommc.modularui.value.sync.ItemSlotSH handler = new com.cleanroommc.modularui.value.sync.ItemSlotSH(
            slot) {

            @Override
            public void checkUpdate() {
                onSlotUpdate(getSlot().getStack(), true, false, false);
            }

            @Override
            public com.cleanroommc.modularui.value.sync.PanelSyncManager getSyncManager() {
                return manager;
            }
        };
        slot.initialize(handler, false);
        final int[] notifications = { 0 };
        final NekoPocketContainer container = new NekoPocketContainer(null) {

            @Override
            protected void syncOversizedStoragePlacement(ModularSlot changed, EntityPlayer player) {
                notifications[0]++;
            }
        };
        container.inventorySlots.add(slot);
        final EntityPlayer player = magePlayerShell(UUID.randomUUID(), mageServerWorldShell());
        for (int initial : new int[] { 65, 128, 1024 }) {
            inventory.storage()
                .setStackInSlot(0, new ItemStack(FakePlainItem.INSTANCE, initial));
            final ItemStack before = slot.getStack();
            final int callbackBefore = callbacks[0];
            player.inventory.setItemStack(new ItemStack(FakePlainItem.INSTANCE, 64));
            container.slotClick(0, 0, 0, player);
            SimpleAssert.eq(initial + 64, slot.getStack().stackSize, "native left append exceeds natural64");
            SimpleAssert.eq(initial, before.stackSize, "old stack object was not mutated in place");
            SimpleAssert.that(player.inventory.getItemStack() == null, "cursor consumed exactly64");
            SimpleAssert.eq(callbackBefore + 1, callbacks[0], "native putStack emits one changed callback");
            player.inventory.setItemStack(new ItemStack(FakePlainItem.INSTANCE, 5));
            container.slotClick(0, 1, 0, player);
            SimpleAssert.eq(initial + 65, slot.getStack().stackSize, "native right appends one");
            SimpleAssert.eq(4, player.inventory.getItemStack().stackSize, "right remainder retained");
        }
        inventory.storage()
            .setStackInSlot(0, new ItemStack(FakePlainItem.INSTANCE, 65530));
        player.inventory.setItemStack(new ItemStack(FakePlainItem.INSTANCE, 64));
        container.slotClick(0, 0, 0, player);
        SimpleAssert.eq(65536, slot.getStack().stackSize, "full64 modules endpoint");
        SimpleAssert.eq(58, player.inventory.getItemStack().stackSize, "partial room consumes only6");
        final int callbackAtFull = callbacks[0];
        container.slotClick(0, 0, 0, player);
        SimpleAssert.eq(65536, slot.getStack().stackSize, "full does not change storage");
        SimpleAssert.eq(58, player.inventory.getItemStack().stackSize, "full does not consume cursor");
        SimpleAssert.eq(callbackAtFull, callbacks[0], "no mutation callback at full");
        count[0] = 1;
        inventory.storage()
            .setStackInSlot(0, new ItemStack(FakePlainItem.INSTANCE, 1020));
        player.inventory.setItemStack(new ItemStack(FakePlainItem.INSTANCE, 9));
        container.slotClick(0, 0, 0, player);
        SimpleAssert.eq(1024, slot.getStack().stackSize, "one module endpoint");
        SimpleAssert.eq(5, player.inventory.getItemStack().stackSize, "one module partial remainder");
        count[0] = 0;
        container.slotClick(0, 0, 0, player);
        SimpleAssert.eq(1024, slot.getStack().stackSize, "disabled STACK preserves existing oversized stack");
        SimpleAssert
            .eq(5, player.inventory.getItemStack().stackSize, "negative room never subtracts or enlarges cursor");
        SimpleAssert.that(inventory.storageStack(1) == null, "disabled no scatter to neighbouring cell");
        count[0] = 64;
        inventory.storage()
            .setStackInSlot(0, new ItemStack(FakePlainItem.INSTANCE, 128));
        final ItemStack tagged = new ItemStack(FakePlainItem.INSTANCE, 3);
        tagged.setTagCompound(new NBTTagCompound());
        tagged.getTagCompound()
            .setInteger("different", 1);
        for (ItemStack invalid : new ItemStack[] { new ItemStack(FakeStack16Item.INSTANCE, 3),
            new ItemStack(FakePlainItem.INSTANCE, 3, 1), tagged }) {
            player.inventory.setItemStack(invalid);
            container.slotClick(0, 0, 0, player);
            SimpleAssert.eq(128, slot.getStack().stackSize, "wrong item/meta/NBT does not swap stored pile");
            SimpleAssert.that(
                player.inventory.getItemStack() == invalid && invalid.stackSize == 3,
                "invalid cursor identity and count unchanged");
        }
        slot.filter(stack -> false);
        player.inventory.setItemStack(new ItemStack(FakePlainItem.INSTANCE, 4));
        container.slotClick(0, 0, 0, player);
        SimpleAssert.eq(128, slot.getStack().stackSize, "isItemValid false blocks append");
        SimpleAssert.eq(4, player.inventory.getItemStack().stackSize, "rejected placement preserves cursor");
        slot.filter(stack -> true);
        player.inventory.setItemStack(new ItemStack(FakePlainItem.INSTANCE, 0));
        container.slotClick(0, 0, 0, player);
        SimpleAssert.eq(128, slot.getStack().stackSize, "zero cursor cannot modify storage");
        SimpleAssert.that(notifications[0] > 0, "append and rejection both schedule precise slot/cursor correction");
        SimpleAssert.that(!container.canDragIntoSlot(slot), "oversized destination excluded from drag");
    }

    private static void oversizedSlotPacketRoundTrip() {
        // A private registered fixture exercises actual PacketBuffer identity/NBT, without bootstrapping vanilla Items.
        final Item fixture = new Item();
        try {
            java.lang.reflect.Field integerMap = ReflectTestHelper
                .field(net.minecraft.util.RegistryNamespaced.class, "underlyingIntegerMap");
            ((net.minecraft.util.ObjectIntIdentityMap) integerMap.get(Item.itemRegistry)).func_148746_a(fixture, 32000);
            java.lang.reflect.Field objects = ReflectTestHelper
                .field(net.minecraft.util.RegistrySimple.class, "registryObjects");
            ((java.util.Map) objects.get(Item.itemRegistry)).put("gtit:test_oversized_packet", fixture);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("isolated native registry fixture", error);
        }
        for (int count : new int[] { 128, 1024, 65536 }) {
            final ItemStack source = new ItemStack(fixture, count, 7);
            source.setTagCompound(new NBTTagCompound());
            source.getTagCompound()
                .setString("packet_marker", "exact");
            final net.minecraft.network.PacketBuffer buffer = new net.minecraft.network.PacketBuffer(
                io.netty.buffer.Unpooled.buffer());
            com.miaokatze.gtit.gui.pocket.PocketItemSlotSyncHandler.writeStackUpdate(buffer, source, true, false);
            SimpleAssert.that(buffer.readBoolean(), "amount-change flag roundtrip");
            final ItemStack decoded = com.miaokatze.gtit.gui.pocket.PocketItemSlotSyncHandler.readStack(buffer);
            SimpleAssert.that(decoded != null && decoded.getItem() == fixture, "packet preserves registered identity");
            SimpleAssert.eq(count, decoded.stackSize, "packet restores full int count");
            SimpleAssert.eq(7, decoded.getItemDamage(), "packet preserves damage");
            SimpleAssert.eq(
                "exact",
                decoded.getTagCompound()
                    .getString("packet_marker"),
                "packet preserves NBT");
            SimpleAssert.that(!buffer.readBoolean() && buffer.readableBytes() == 0, "init flag and packet framing");
            final PocketInventory inventory = PocketInventory.readFrom(new NBTTagCompound());
            inventory.setUpgradeProbes(() -> false, () -> true);
            inventory.setStackCountProbe(() -> 64);
            inventory.storage()
                .setStackInSlot(206, source);
            final NBTTagCompound root = new NBTTagCompound();
            inventory.writeTo(root);
            PocketUpgrades.installStackCount(carrierForRoot(root), 64);
            final PocketInventory restored = PocketInventory.readFrom(root);
            SimpleAssert.eq(count, restored.storageStack(206).stackSize, "registered handler NBT int count roundtrip");
            for (int installed : new int[] { 0, 1 }) {
                final PocketInventory clientInventory = PocketInventory.readFrom(new NBTTagCompound());
                clientInventory.setUpgradeProbes(() -> false, () -> installed > 0);
                clientInventory.setStackCountProbe(() -> installed);
                final com.miaokatze.gtit.gui.pocket.PocketItemSlotSyncHandler clientHandler = new com.miaokatze.gtit.gui.pocket.PocketItemSlotSyncHandler(
                    new PocketSlots().storage(clientInventory, 206),
                    clientInventory);
                final net.minecraft.network.PacketBuffer update = new net.minecraft.network.PacketBuffer(
                    io.netty.buffer.Unpooled.buffer());
                com.miaokatze.gtit.gui.pocket.PocketItemSlotSyncHandler.writeStackUpdate(update, source, false, true);
                clientHandler.readOnClient(0, update);
                SimpleAssert
                    .eq(count, clientInventory.storageStack(206).stackSize, "server truth bypasses stale client cap");
                SimpleAssert.eq(
                    count,
                    countItemInStorage(clientInventory, fixture),
                    "client receives one exact pile without scattering");
                SimpleAssert.that(clientInventory.storageStack(0) == null, "no overflow into another client slot");
                update.release();
            }
            buffer.release();
        }
        final net.minecraft.network.PacketBuffer empty = new net.minecraft.network.PacketBuffer(
            io.netty.buffer.Unpooled.buffer());
        com.miaokatze.gtit.gui.pocket.PocketItemSlotSyncHandler.writeStackUpdate(empty, null, false, true);
        SimpleAssert.that(!empty.readBoolean(), "empty amount flag");
        SimpleAssert.that(
            com.miaokatze.gtit.gui.pocket.PocketItemSlotSyncHandler.readStack(empty) == null,
            "empty packet clears item");
        SimpleAssert.that(empty.readBoolean() && empty.readableBytes() == 0, "empty init framing");
        empty.release();
    }

    private static ItemStack carrierForRoot(NBTTagCompound root) {
        final ItemStack carrier = new ItemStack(FakePlainItem.INSTANCE);
        carrier.setTagCompound(root);
        return carrier;
    }

    private static void nativeStorageScrollbarDragAndViewportBounds() {
        final int[][] dimensions = { { 114, 180, 432 }, { 168, 198, 414 }, { 114, 144, 360 } };
        for (int[] dimension : dimensions) {
            final ScrollArea area = new ScrollArea();
            area.width = dimension[0];
            area.height = dimension[1];
            final VerticalScrollData data = new VerticalScrollData(false, 6);
            area.setScrollDataY(data);
            data.setScrollSize(dimension[2]);
            SimpleAssert.eq(Boolean.FALSE, area.mouseClicked(0, 0), "槽网区不会开始拖动滚动条");
            SimpleAssert.that(area.mouseClicked(area.width - 3, 1), "独立右侧条区能开始拖动");
            area.drag(area.width - 3, area.height * 2);
            SimpleAssert.eq(dimension[2] - dimension[1], data.getScroll(), "拖到视窗外下沿夹持到末页");
            area.drag(area.width - 3, -area.height);
            SimpleAssert.eq(0, data.getScroll(), "拖到视窗外上沿夹持到首页");
            area.mouseReleased(0, 0);
            area.drag(area.width - 3, area.height * 2);
            SimpleAssert.eq(0, data.getScroll(), "释放后继续移动不会滚动");
            data.setScrollSize(area.height);
            SimpleAssert.eq(Boolean.FALSE, area.mouseClicked(area.width - 3, 1), "内容不超视窗时不激活滚动条");
        }
    }

    private static void storageAndFluidTailRoundTrip() {
        final NBTTagCompound root = new NBTTagCompound();
        final String[] keys = { PocketConstants.ITEM_CONTENTS, PocketConstants.FLUID_INTERACTION_SLOTS };
        final int[] sizes = { PocketInventory.STORAGE_SLOTS, 36 };
        for (int groupIndex = 0; groupIndex < keys.length; groupIndex++) {
            final NBTTagCompound group = new NBTTagCompound();
            group.setInteger("Size", sizes[groupIndex]);
            final NBTTagList items = new NBTTagList();
            final int occupied = groupIndex == 0 ? sizes[groupIndex] - 1 : sizes[groupIndex];
            for (int slot = 0; slot < occupied; slot++) {
                final NBTTagCompound entry = new NBTTagCompound();
                entry.setInteger("Slot", slot);
                entry.setInteger("id", 1);
                entry.setInteger("Count", 1);
                items.appendTag(entry);
            }
            group.setTag("Items", items);
            root.setTag(keys[groupIndex], group);
        }
        final PocketInventory expanded = PocketInventory.readFrom(root);
        SimpleAssert.eq(
            207,
            expanded.storage()
                .getSlots(),
            "Expanded inventory preserves slot data");
        SimpleAssert.eq(60, PocketInventory.FLUID_INTERACTION_SLOTS, "Expanded pocket layout  60");
        SimpleAssert.eq(null, expanded.storageStack(206), "Expanded pocket layout ");
        if (itemNbtUsable()) {
            for (int slot = 0; slot < PocketInventory.STORAGE_SLOTS - 1; slot++) {
                SimpleAssert.that(expanded.storageStack(slot) != null, "Expanded pocket layout  " + slot);
            }
            for (int slot = 0; slot < 36; slot++) {
                SimpleAssert.that(
                    expanded.fluidInteraction()
                        .getStackInSlot(slot) != null,
                    "Expanded pocket layout  " + slot);
            }
            expanded.storage()
                .setStackInSlot(
                    206,
                    expanded.storageStack(0)
                        .copy());
            final NBTTagCompound saved = new NBTTagCompound();
            expanded.writeTo(saved);
            SimpleAssert.that(
                PocketInventory.readFrom(saved)
                    .storageStack(206) != null,
                "Expanded pocket layout ");
        }
        if (fluidsUsable()) {
            for (int tank = 0; tank < 18; tank++) {
                expanded.depositFluidIntoBar(tank, new FluidStack(FluidRegistry.getFluid("water"), 100 + tank));
            }
            final NBTTagCompound oldTanks = new NBTTagCompound();
            expanded.writeTo(oldTanks);
            final PocketInventory restored = PocketInventory.readFrom(oldTanks);
            for (int tank = 0; tank < 18; tank++) {
                SimpleAssert.eq(
                    100 + tank,
                    restored.tankAt(tank)
                        .getFluidAmount(),
                    "Expanded inventory preserves slot data");
            }
            SimpleAssert.eq(
                0,
                restored.tankAt(29)
                    .getFluidAmount(),
                "Expanded inventory preserves slot data");
            restored.depositFluidIntoBar(29, new FluidStack(FluidRegistry.getFluid("water"), 999));
            restored.writeTo(oldTanks);
            SimpleAssert.eq(
                999,
                PocketInventory.readFrom(oldTanks)
                    .tankAt(29)
                    .getFluidAmount(),
                "Expanded inventory preserves slot data");
        }
    }

    private static void depositTargetsSkipBoundSlots() {
        final PocketInventory inventory = PocketInventory.readFrom(null);
        final PocketFilterConfig config = new PocketFilterConfig();
        for (int slot : new int[] { 0, 1, 4 }) {
            config.add(slot, item(slot, 2621, 7, ""));
        }
        inventory.replaceFilters(config);

        SimpleAssert.eq(2, inventory.nextSortableStorageSlot(0), "游标跳过开头两条连续声明");
        SimpleAssert.eq(2, inventory.nextSortableStorageSlot(2), "落在非绑定格上就地返回（不自增）");
        SimpleAssert.eq(3, inventory.nextSortableStorageSlot(3), "下一个可用格是 3");
        SimpleAssert.eq(5, inventory.nextSortableStorageSlot(4), "跳过单条声明");
        SimpleAssert.eq(2, inventory.nextSortableStorageSlot(-9), "负起点按 0 处理（不越界、不静默返回 -1）");
        SimpleAssert.eq(
            PocketInventory.STORAGE_SLOTS,
            inventory.nextSortableStorageSlot(PocketInventory.STORAGE_SLOTS),
            "★整段越界 ⇒ 返回格数本身（调用方据此判「没有可用格」）");

        // 一格真实格都不剩 ⇒ 游标恒为格数（整理与落点都必须"无处可放"而不是往 ghost 格里塞）
        final PocketInventory allBound = PocketInventory.readFrom(null);
        final PocketFilterConfig everywhere = new PocketFilterConfig();
        for (int index = 0; index < PocketInventory.STORAGE_SLOTS; index++) {
            everywhere.add(index, item(index, 1, 0, ""));
        }
        allBound.replaceFilters(everywhere);
        SimpleAssert.eq(PocketInventory.STORAGE_SLOTS, allBound.nextSortableStorageSlot(0), "全栏绑定 ⇒ 游标直接到底");
        SimpleAssert.eq(0, allBound.depositIntoStorage(stack(8)), "全栏绑定 ⇒ 落点回报 0（不吃件也不塞进绑定格）");
    }

    private static void storageSlotWriteEnforcesPerItemTier() {
        final NBTTagCompound upRoot = new NBTTagCompound();
        PocketUpgrades.install(upRoot, PocketUpgradeType.STACK);
        final PocketInventory up = PocketInventory.readFrom(upRoot);
        // ---- ① 升级档按件分档：平尺一律答 1024，落到格里的数由收口给 ----
        SimpleAssert.eq(
            1024,
            up.storage()
                .getSlotLimit(0),
            "前置：平尺读 1024（一次可以问 1024 件 ⇒ 问多少与落多少必须分开钉）");
        up.storage()
            .setStackInSlot(0, new ItemStack(FakeStack16Item.INSTANCE, 300, 0));
        SimpleAssert.eq(
            300,
            up.storage()
                .getStackInSlot(0).stackSize,
            "one module holds 300 stackable items in one slot");
        SimpleAssert.eq(300, countItemInStorage(up, FakeStack16Item.INSTANCE), "all 300 are present");
        // ★另起一格一份档：不可叠那一族单独验，免得与上面摊出去的药材撞格（setStackInSlot 是替换语义）
        final NBTTagCompound axeRoot = new NBTTagCompound();
        PocketUpgrades.install(axeRoot, PocketUpgradeType.STACK);
        final PocketInventory axes = PocketInventory.readFrom(axeRoot);
        axes.storage()
            .setStackInSlot(0, new ItemStack(FakeUnstackableItem.INSTANCE, 64, 0));
        SimpleAssert.eq(
            1,
            axes.storage()
                .getStackInSlot(0).stackSize,
            "★★升级档不可叠物品落格仍是 1（★S4 平尺最坏的那一族：64 把锤子挤进同一个格）");
        SimpleAssert.eq(64, countItemInStorage(axes, FakeUnstackableItem.INSTANCE), "★64 把锤子 ⇒ 64 个格各一把，一件不少");
        int stackedTwice = 0;
        for (int index = 0; index < axes.storage()
            .getSlots(); index++) {
            final ItemStack at = axes.storage()
                .getStackInSlot(index);
            if (at != null && at.getItem() == FakeUnstackableItem.INSTANCE && at.stackSize > 1) {
                stackedTwice++;
            }
        }
        SimpleAssert.eq(0, stackedTwice, "★全格扫一遍：没有任何一格把不可叠物品叠到 1 件以上（形态异常那一族已闭合）");
        // ---- ③ ★内部整体搬运挂起收口（读档 / 整理回写的形状），且挂起不漏还 ----
        final PocketInventory base = PocketInventory.readFrom(new NBTTagCompound());
        base.beginStorageRawRewrite();
        try {
            base.storage()
                .setStackInSlot(0, new ItemStack(FakeStack16Item.INSTANCE, 64, 0));
            SimpleAssert.eq(
                64,
                base.storage()
                    .getStackInSlot(0).stackSize,
                "★挂起期间原样搬回：64 件药材整堆进格，既不裁也不摊（关着 STACK 的档里存着大堆 = 这一支的真实场景）");
        } finally {
            base.endStorageRawRewrite();
        }
        base.storage()
            .setStackInSlot(1, new ItemStack(FakeStack16Item.INSTANCE, 40, 0));
        SimpleAssert.eq(
            16,
            base.storage()
                .getStackInSlot(1).stackSize,
            "★★出了那一段收口立刻回来 ⇒ 挂起只圈读档／整理那几行，漏还（忘了 end）本行必红 = 静默失效不放过");
        SimpleAssert.eq(
            104,
            countItemInStorage(base, FakeStack16Item.INSTANCE),
            "raw restore and regular insert conserve both piles⇒ 收口与挂起两条都不许改变件数");
    }

}
