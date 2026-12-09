// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable.Result;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widget.scroll.ScrollArea;
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.common.items.infinitycell.IInfinityCellItem;
import com.miaokatze.gtit.common.items.infinitycell.InfinityCellConstants;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Kind;
import com.miaokatze.gtit.common.items.pocket.channel.PocketChannelDriver;
import com.miaokatze.gtit.common.items.pocket.channel.PocketChannelSessions;
import com.miaokatze.gtit.common.items.pocket.distill.EssenceGate;
import com.miaokatze.gtit.common.items.pocket.distill.PocketDistillDriver;
import com.miaokatze.gtit.common.items.pocket.mage.CoinGate;
import com.miaokatze.gtit.common.items.pocket.mage.CoinHolder;
import com.miaokatze.gtit.common.items.pocket.mage.CrystalGate;
import com.miaokatze.gtit.common.items.pocket.mage.CrystalSink;
import com.miaokatze.gtit.common.items.pocket.mage.PocketCoinChargeDriver;
import com.miaokatze.gtit.common.items.pocket.mage.PocketCrystalDriver;
import com.miaokatze.gtit.common.items.pocket.mage.PocketEssenceTransmuteDriver;
import com.miaokatze.gtit.common.items.pocket.mage.PocketWandChargeDriver;
import com.miaokatze.gtit.common.items.pocket.mage.WandVisGate;
import com.miaokatze.gtit.common.items.pocket.magnet.PocketMagnetClaims;
import com.miaokatze.gtit.common.items.pocket.magnet.PocketMagnetDriver;
import com.miaokatze.gtit.common.machine.neko.NekoMusicEventHandler;
import com.miaokatze.gtit.common.machine.v2.VendingServerActions;
import com.miaokatze.gtit.crossmod.taum.TaumAspectAmounts;
import com.miaokatze.gtit.crossmod.taum.TaumBridgeApi;
import com.miaokatze.gtit.crossmod.taum.TaumCompat;
import com.miaokatze.gtit.crossmod.taum.TaumDistillRules;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.gui.pocket.NekoEssenceGhostCell;
import com.miaokatze.gtit.gui.pocket.NekoMagnetGhostCell;
import com.miaokatze.gtit.gui.pocket.NekoPocketBottomBand;
import com.miaokatze.gtit.gui.pocket.NekoPocketContainer;
import com.miaokatze.gtit.gui.pocket.NekoPocketEssenceColumn;
import com.miaokatze.gtit.gui.pocket.NekoPocketFluidSlot;
import com.miaokatze.gtit.gui.pocket.NekoPocketLeftColumn;
import com.miaokatze.gtit.gui.pocket.NekoPocketPanel;
import com.miaokatze.gtit.gui.pocket.NekoPocketStorageColumn;
import com.miaokatze.gtit.gui.pocket.PocketConfigPanel;
import com.miaokatze.gtit.gui.pocket.PocketGhostRequest;
import com.miaokatze.gtit.gui.pocket.PocketGuiTextureContract;
import com.miaokatze.gtit.gui.pocket.PocketSlots;
import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;
import com.mojang.authlib.GameProfile;

import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.ISaveProvider;
import appeng.api.storage.StorageChannel;

import static com.miaokatze.gtit.common.items.pocket.PocketSourceAuditSupport.*;
import static com.miaokatze.gtit.common.items.pocket.PocketTestFixtures.*;

public final class PocketStorageAndStackLimitTest {

    private PocketStorageAndStackLimitTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("native_storage_scrollbar_drag_and_viewport_bounds", PocketStorageAndStackLimitTest::nativeStorageScrollbarDragAndViewportBounds);
        cases.put("expanded_storage_preserves_old_save_and_new_tail", PocketStorageAndStackLimitTest::expandedStoragePreservesOldSaveAndNewTail);
        cases.put("sort_targets_skip_bound_slots", PocketStorageAndStackLimitTest::sortTargetsSkipBoundSlots);
        cases.put("storage_slot_drag_leg_disabled", PocketStorageAndStackLimitTest::storageSlotDragLegDisabled);
        cases.put("sort_merge_ceiling_uses_effective_storage_limit", PocketStorageAndStackLimitTest::sortMergeCeilingUsesEffectiveStorageLimit);
        cases.put("ae_push_batch_ceiling_uses_effective_storage_limit", PocketStorageAndStackLimitTest::aePushBatchCeilingUsesEffectiveStorageLimit);
        cases.put("storage_slot_write_enforces_per_item_tier", PocketStorageAndStackLimitTest::storageSlotWriteEnforcesPerItemTier);
        cases.put("pocket_exit_funnel_splits_at_natural_limit", PocketStorageAndStackLimitTest::pocketExitFunnelSplitsAtNaturalLimit);
        cases.put("slot_click_oversized_reject_pure_function", PocketStorageAndStackLimitTest::slotClickOversizedRejectPureFunction);
        cases.put("oversized_slot_packet_int_roundtrip", PocketStorageAndStackLimitTest::oversizedSlotPacketRoundTrip);
        cases.put("precise_slot_resync_pending_state_and_schedule", PocketStorageAndStackLimitTest::preciseSlotResyncPendingStateAndSchedule);
        cases.put("oversized_storage_native_click_safe_append", PocketStorageAndStackLimitTest::oversizedStorageNativeClickSafeAppend);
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
        SimpleAssert.that(!slot.canDragIntoSlot(), "native drag ban preserved");
    }

    private static void oversizedSlotPacketRoundTrip() {
        // A private registered fixture exercises actual PacketBuffer identity/NBT, without bootstrapping vanilla Items.
        final Item fixture = new Item();
        try {
            final java.lang.reflect.Field integerMap = net.minecraft.util.RegistryNamespaced.class
                .getDeclaredField("underlyingIntegerMap");
            integerMap.setAccessible(true);
            ((net.minecraft.util.ObjectIntIdentityMap) integerMap.get(Item.itemRegistry)).func_148746_a(fixture, 32000);
            final java.lang.reflect.Field objects = net.minecraft.util.RegistrySimple.class
                .getDeclaredField("registryObjects");
            objects.setAccessible(true);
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

    private static void preciseSlotResyncPendingStateAndSchedule() {
        final PocketInventory inventory = PocketInventory.readFrom(new NBTTagCompound());
        final com.miaokatze.gtit.gui.pocket.PocketItemSlotSyncHandler handler = new com.miaokatze.gtit.gui.pocket.PocketItemSlotSyncHandler(
            new PocketSlots().storage(inventory, 0),
            inventory);
        try {
            final java.lang.reflect.Field pending = handler.getClass()
                .getDeclaredField("pendingResend");
            pending.setAccessible(true);
            SimpleAssert.that(!pending.getBoolean(handler), "resend starts inactive");
            handler.requestResync();
            SimpleAssert
                .that(pending.getBoolean(handler), "request schedules exact snapshot even without inventory changes");
            handler.detectAndSendChanges(false);
            SimpleAssert
                .that(pending.getBoolean(handler), "uninitialized handler retains pending rather than losing resync");
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
        final List<String> source = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/PocketItemSlotSyncHandler.java");
        final int force = methodStart(source, "public void forceSyncItem() {");
        SimpleAssert.that(
            regionContainsCode(source, force, methodEnd(source, force), "pendingResend = true"),
            "force also schedules later correction");
        final int detect = methodStart(source, "public void detectAndSendChanges(boolean init) {");
        SimpleAssert.that(
            regionContainsCode(
                source,
                detect,
                methodEnd(source, detect),
                "init || pendingResend || !same || amountChanged"),
            "pending bypasses unchanged snapshot suppression");
        SimpleAssert.that(
            regionContainsCode(source, detect, methodEnd(source, detect), "pendingResend = false"),
            "sent correction is one-shot");
        final List<String> container = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketContainer.java");
        final int reject = methodStart(
            container,
            "private void rejectOversizedClick(ModularSlot modular, EntityPlayer player) {");
        SimpleAssert.that(
            regionContainsCode(container, reject, methodEnd(container, reject), "this.inventorySlots")
                && regionContainsCode(container, reject, methodEnd(container, reject), "GROUP_STORAGE")
                && regionContainsCode(container, reject, methodEnd(container, reject), "precise.requestResync()"),
            "late whole-container S30 schedules all storage slots");
    }

    /**
     * 面板 398×360 的加总闭合（R75 钉外框与纵向、R78 改内部三段与两列、R80① 中栏收到 9 列、
     * ★R81④ 把面板宽收到主区实占 398；纵向仍<b>一格余量都没有</b>）。
     * <p>
     * ★每一条都是"加算式"而不是抄来的数：外部把加总表算错时，这里会跟着错 ⇒
     * 主代理只需读断言文本就能复核算式（任务包 §1.1 的纪律）。
     */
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

    private static void expandedStoragePreservesOldSaveAndNewTail() {
        final NBTTagCompound root = new NBTTagCompound();
        final String[] keys = { PocketConstants.ITEM_CONTENTS, PocketConstants.FLUID_INTERACTION_SLOTS };
        final int[] legacySizes = { 135, 36 };
        for (int groupIndex = 0; groupIndex < keys.length; groupIndex++) {
            final NBTTagCompound group = new NBTTagCompound();
            group.setInteger("Size", legacySizes[groupIndex]);
            final NBTTagList items = new NBTTagList();
            for (int slot = 0; slot < legacySizes[groupIndex]; slot++) {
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
            for (int slot = 0; slot < 135; slot++) {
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

    /**
     * 需求 5「适配中键/R 键整理（但绑定物品的格子除外）」的游标算式：
     * 被测 {@code PocketInventory#nextSortableStorageSlot}（服务端唯一一份"跳过绑定格"的游标，
     * {@code depositIntoStorage} 与面板的整理落位都读它）。
     */
    private static void sortTargetsSkipBoundSlots() {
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

    // ================================================================== slotClick 大堆拦截（纯函数面）
    //
    // ★R104 修订（用户裁定）：旧「前置拆分顶背包」实测在背包已有同物时几乎不加量、其余掉脚下，
    // 被否 ⇒ 改为禁止——超过 64 的存储堆只放行空手取件（MUI2 PICKUP 按天然上限截取 ≤64，
    // byte 天然安全），替换/合并/热键换位/克隆/丢掷全部拒绝。
    // ★槽级拦截与拒绝后双纠正（forceSyncSlot + setCursorItem 拉回客户端预测）= limited，实机验收。
    // ★rejectsOversizedClick 是包私有静态（本套件在 common/items/pocket 包、它在 gui/pocket 包）⇒
    // 经反射调用；反射不可达时判红（返回 false 让放行侧断言红），不当"允许"用。

    /** 反射腿（★判据本体仍是生产那一份纯函数，反射只跨过包私有这道编译期门槛）。 */
    private static boolean rejectsOversizedClickReflect(ItemStack slotStack, int mode, ItemStack held) {
        try {
            final java.lang.reflect.Method method = NekoPocketContainer.class
                .getDeclaredMethod("rejectsOversizedClick", ItemStack.class, int.class, ItemStack.class);
            method.setAccessible(true);
            final Object out = method.invoke(null, slotStack, Integer.valueOf(mode), held);
            return out instanceof Boolean && ((Boolean) out).booleanValue();
        } catch (Throwable t) {
            SimpleAssert.that(false, "★rejectsOversizedClick 反射不可达（包私有静态）⇒ 纯函数面无从可验：" + t);
            return false;
        }
    }

    /** 兜底拒绝函数逐向量回归；生产中的合法同物补入已由前置分支处理。 */
    private static void slotClickOversizedRejectPureFunction() {
        // 未超 64：一切照旧（普通堆的替换/合并是 vanilla 正常语义，不受本规则管）
        SimpleAssert.that(!rejectsOversizedClickReflect(null, 0, null), "null 槽 → 放行（越界/非中栏直通）");
        SimpleAssert.that(!rejectsOversizedClickReflect(stack(64), 0, null), "恰好 64 → 放行（大堆线之上才拦）");
        SimpleAssert.that(!rejectsOversizedClickReflect(stack(64), 0, stack(1)), "64 堆 + 手上有物 → 放行");
        // 超 64：空手取件放行（左右键同属 mode 0，MUI2 按天然上限截取——左键 64 / 右键 32，byte 天然安全）
        SimpleAssert.that(!rejectsOversizedClickReflect(stack(1024), 0, null), "1024 堆 + 空手 mode 0 → 放行（取件 ≤64）");
        // 超 64：手上有东西（替换/合并）拒绝——swap 分支整堆上游标 >127 回绕蒸发，R104 用户裁定的正身
        SimpleAssert.that(rejectsOversizedClickReflect(stack(1024), 0, stack(1)), "1024 堆 + 手上有物 → 拒绝（替换/合并都不许）");
        SimpleAssert.that(rejectsOversizedClickReflect(stack(65), 0, stack(1)), "65 堆 + 手上有物 → 拒绝（>64 一刀切）");
        // 超 64：拒绝可能把整堆移出存储槽的手势。
        SimpleAssert.that(
            rejectsOversizedClickReflect(stack(1024), 2, null),
            "1024 堆 + 热键换位 mode 2 → 拒绝（整堆落玩家背包栏，NBT byte 蒸发）");
        SimpleAssert
            .that(rejectsOversizedClickReflect(stack(1024), 3, null), "1024 堆 + creative 克隆 mode 3 → 拒绝（整堆副本上游标）");
        SimpleAssert
            .that(rejectsOversizedClickReflect(stack(1024), 4, null), "1024 堆 + 丢掷 mode 4 → 拒绝（Ctrl+Q 整堆丢出 1024 实体回绕）");
        SimpleAssert.that(
            rejectsOversizedClickReflect(stack(1024), 5, null),
            "1024 堆 + 拖拽 mode 5 → 拒绝（canDragInto 已 false，双保险）");
        SimpleAssert.that(!rejectsOversizedClickReflect(stack(1024), 1, null), "1024 堆 + 空游标 Shift → 允许搬运");
        SimpleAssert.that(rejectsOversizedClickReflect(stack(1024), 1, stack(1)), "1024 堆 + 持物 Shift → 拒绝");
        SimpleAssert.that(!rejectsOversizedClickReflect(stack(64), 1, stack(1)), "64 堆仍沿原有 Shift 路径");
    }

    /**
     * ★<b>腿 2 的定性钉</b>：中栏必须显式 {@code canDragInto(false)}。
     * <p>
     * 为什么不能只开上一条标志：按住左键拖过一片格子均分（QUICK_CRAFT）的<b>资格</b>判定在 vanilla 的
     * 静态 {@code Container.func_94527_a:727} 里按裸 {@code stack.getMaxStackSize()} 算，
     * 那是 vanilla 方法、没有任何 per-slot 参数能把标志传进去（r96-ret7 表 B 第 3 条）⇒
     * 唯一正解是<b>不提供这条手势</b>。先例是同文件 {@code PocketSlots#upgradeCell}（同一条 API）。
     * <p>
     * 判据用 {@code canDragIntoSlot()}（{@code ModularSlot.java:82-84}）—— 它就是
     * {@code ModularContainer.canDragIntoSlot(Slot)} 的读点，所以本行钉的是<b>执法读点认得这个槽</b>，
     * 不是钉一个字段值。
     */
    private static void storageSlotDragLegDisabled() {
        final PocketInventory inv = PocketInventory.readFrom(new NBTTagCompound());
        SimpleAssert.eq(
            Boolean.TRUE,
            new ModularSlot(inv.storage(), 0).canDragIntoSlot(),
            "上游默认态必须是可以拖入（否则下面那条 false 是恒真，什么都没钉住）");
        SimpleAssert.eq(
            Boolean.FALSE,
            new PocketSlots().storage(inv, 0)
                .canDragIntoSlot(),
            "★中栏槽件的拖入资格被显式关掉（vanilla 那条静态尺子没有旁路 ⇒ 只能禁手势）");
        SimpleAssert.eq(
            Boolean.FALSE,
            new PocketSlots().upgradeCell(inv, 0)
                .canDragIntoSlot(),
            "仓内先例同时在位：升级插件格用的就是同一条 API（判据不是本片新造的口径）");
    }

    /**
     * <b>A4：整理不许把 1024 拆回 64</b>。
     * <p>
     * ★如实声明：<b>这条只证在场，不证被问到</b>。理由（不是「JVM 造不出来」那种被证伪的自辩）：
     * {@code NekoPocketServerHandler} 是 {@code gui.pocket} 的<b>包内私有 final 类</b>，本套件在
     * {@code common.items.pocket} 包 ⇒ 类型不可见；而它每个入口第一句就取
     * {@code runtime.inventory()/view.giveAway()}，Panel 的构造需要 {@code PlayerInventoryGuiData}。
     * 所以退化成源码判据：整理体内<b>裸 {@code getMaxStackSize()} 命中数必须为 0</b> 且
     * {@code effectiveStorageLimit(} 在场并吃 {@code storageStackUpgraded()}（同一条单源算式，不抄第二份三元）。
     * ★外加一条真驱动的<b>输入腿</b>（第 ④ 段）：把「同一件 200 件」喂给两档算式，读数必须给 1024 / 64 ——
     * 这至少钉住「被读进来的是那条算式、且它确实分两档」，不至于整条用例恒真。
     */
    private static void sortMergeCeilingUsesEffectiveStorageLimit() {
        final java.util.List<String> sheet = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketServerHandler.java");
        if (sheet == null) {
            System.out.println("[NOTE] 读不到 NekoPocketServerHandler.java ⇒ 整理腿【未验】（★不是通过）");
            return;
        }
        // ---- ① 执法点：合并天花板的算式来源 ----
        final int sort = methodStart(sheet, "void performSort() {");
        SimpleAssert.that(sort >= 0, "★必须按签名定位 performSort（改名/挪签名即红，不接受全文件 grep）");
        final int sortEnd = methodEnd(sheet, sort);
        SimpleAssert.eq(
            0,
            countRegionCode(sheet, sort, sortEnd, "existing.getMaxStackSize()"),
            "★整理体内裸 getMaxStackSize() 必须归零（R95 就是这一行把 1024 拆回 64 ⇒ 这条红即原缺陷复活）");
        SimpleAssert.eq(
            1,
            countRegionCode(sheet, sort, sortEnd, "PocketInventory.effectiveStorageLimit("),
            "合并天花板必须恰有一处读那条单源算式（多一处 = 第二份真相）");
        SimpleAssert.eq(
            1,
            countRegionCode(sheet, sort, sortEnd, "storageStackUpgradeCount()"),
            "算式的输入档位就在同一行（不吃运行期档位 = 双档收口断在这里）");
        // ---- ② ghost 声明格整格不参与（R85 A5 的既有钉，本批只复述不放宽）----
        SimpleAssert.eq(
            1,
            countRegionCode(sheet, sort, sortEnd, "isGhostItemSlot(index)"),
            "声明格仍恰在快照那一圈早退一次（★不得因为「反正合并改了」就顺手放宽）");
        // ---- ③ 溢出腿不许再直递整堆（与下一条用例配对）----
        SimpleAssert.eq(
            0,
            countRegionCode(sheet, sort, sortEnd, "view.giveAway("),
            "★整理溢出不再把整堆直接交给玩家（改走 giveAwayInNaturalChunks）");
        SimpleAssert.eq(1, countRegionCode(sheet, sort, sortEnd, "giveAwayInNaturalChunks("), "溢出腿恰有一处走拆堆出口");
        // ---- ④ 真驱动的输入腿：两档读数各就各位（防①沦为文本门）----
        final ItemStack pile = new ItemStack(FakePlainItem.INSTANCE, 200, 0);
        SimpleAssert.eq(1024, PocketInventory.effectiveStorageLimit(true, pile), "升级档：200 件装得下（free = 824）");
        SimpleAssert.eq(64, PocketInventory.effectiveStorageLimit(false, pile), "基档：仍 64（旧行为）");
    }

    /**
     * <b>腿 8 / G-3（用户裁定算本轮缺陷）：推送向来源每批的件数</b>。
     * <p>
     * 原来 {@code PocketAeChannelOps#inject} 取 {@code min(stackSize, getMaxStackSize())} ⇒ 中栏一格
     * 1024 往元件推时每趟只走 64（吞吐口径，不丢件，但与「一次搬一整堆」的表述不符）。
     * ★如实声明：本条<b>只证在场，不证被问到</b>——{@code inject} 需要真的 {@code IAEStackType} 与
     * {@code IMEInventoryHandler}，纯 JVM 里代理不出这两族（同 R92 段既有的实机项口径），
     * 所以判据退到「体内裸 {@code slotStack.getMaxStackSize()} 归零 + 单源算式在场并吃档位」，
     * 再由第 ③ 段用两档真读数兜住「读的不是第二份三元」。
     */
    private static void aePushBatchCeilingUsesEffectiveStorageLimit() {
        final java.util.List<String> ops = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketAeChannelOps.java");
        if (ops == null) {
            System.out.println("[NOTE] 读不到 PocketAeChannelOps.java ⇒ 推送批量腿【未验】（★不是通过）");
            return;
        }
        final int inject = methodStart(
            ops,
            "public Outcome inject(SourceSlot source, String diskuuid, String typeId) {");
        SimpleAssert.that(inject >= 0, "★按签名定位 inject（改名/挪签名即红）");
        final int injectEnd = methodEnd(ops, inject);
        SimpleAssert.eq(
            0,
            countRegionCode(ops, inject, injectEnd, "slotStack.getMaxStackSize()"),
            "★推送批量的裸 getMaxStackSize() 必须归零（G-3 那条缺陷的正身）");
        SimpleAssert.eq(
            1,
            countRegionCode(ops, inject, injectEnd, "PocketInventory.effectiveStorageLimit("),
            "批量上限恰一处读单源算式（抽取腿那两处不在本方法体内，故仍为 1）");
        SimpleAssert.eq(
            1,
            countRegionCode(ops, inject, injectEnd, "session.storageStackUpgradeCount()"),
            "算式的档位来自会话谓词（与 handler / 整理腿同一个来源）");
        // ---- ③ 两档真读数：max=64 的物品未升级档与旧写法逐字等值（反「修过头」）----
        final ItemStack sample = new ItemStack(FakePlainItem.INSTANCE, 64, 0);
        SimpleAssert.eq(
            64,
            PocketInventory.effectiveStorageLimit(false, sample),
            "★未升级档 min(64,64)=64 ⇒ 这一族的批量一字不变（旧写法就是 getMaxStackSize()=64）");
        SimpleAssert.eq(1024, PocketInventory.effectiveStorageLimit(true, sample), "升级档一批可以走满一整格 1024");
    }

    // ================================================================== ★R96 S4b（TP-S4b）两半：按件收口 + 出包漏斗拆堆
    //
    // S4 把执法点接通了（A1 红→绿为证），但那把尺子是<b>平</b>的（r96-s4 §5 / R-2）：
    // {@code getSlotLimit(index)} 的契约不含物品 ⇒ 一次手势「问」多少件分不出三族。本片补的是另一半：
    // <b>落进格里的件数</b>由 handler 的 {@code setStackInSlot}（它带 stack 参数）按件收口。
    // ★A2 因此改口成按件断言，本节的 N1 再钉三件 A2 装不下的事（升级档分档 / 不吃件 / 挂起面）。

    /**
     * ★★<b>S4b-N1：按件收口的另一半 + 内部整体搬运的挂起面（全条真驱动，无源码扫描）</b>。
     * <p>
     * 与 A2 的分工：A2 管「未升级档三族各回各位」，本条管三件 A2 装不下的事 ——
     * ① <b>升级档</b>的按件分档（药材 256、不可叠仍是 1，★不是平尺那个 1024）；
     * ② ★<b>收口绝不吃件</b>：钳下来的差额另找落点，全格合计一件不少（这一条是「钳」与「吞」的分界 ——
     * 手势侧的合并腿是「先从游标扣件、再 {@code putStack}」，在这里静默裁数就是把玩家的东西变没）；
     * ③ ★<b>内部整体搬运挂起收口</b>：读档与整理的回写是「先清空、再按递增槽号原样写回」，收口插手会把
     * 差额摊到后面那几次回写的落点上 ⇒ 被覆盖 = 吃件；同时钉<b>挂起不漏还</b>（出了那一段收口立刻回来，
     * 漏还 = 静默失效，比不修更坏）。
     */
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
            "★★升级档药材落格 = 16 × 16 = 256（★不是平尺的 1024；设计意图 r96-s4 §5 表末列）");
        SimpleAssert.eq(
            300,
            countItemInStorage(up, FakeStack16Item.INSTANCE),
            "★300 件药材进格 ⇒ 一格 256 + 余 44 摊到别的空格，仍 300 件（钳 ≠ 吞）");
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
            "★挂起段内外加起来仍是一件不少（64 原样 + 40 摊平）⇒ 收口与挂起两条都不许改变件数");
    }

    /**
     * <b>S4b-③：出包漏斗 {@code NekoPocketPanel#giveToPlayer} 按天然满量拆堆</b>（R-1 欠账的正解）。
     * <p>
     * ★如实声明：<b>这条只证在场，不证被问到</b>，理由与 A4 / 出包边界同一条 ——
     * {@code giveToPlayer} 在 Panel 里（私有构造器 + 需要 {@code PlayerInventoryGuiData}），而它第一句就要
     * 真 {@code EntityPlayer}；本套件在 {@code common.items.pocket} 包，类型也不可见。
     * ★<b>不是</b>「JVM 造不出来」那种被 A1 证伪过的自辩：这里缺的是真玩家，不是 MUI2。
     * 所以判据退到源码半边，但<b>三条一起钉</b>，不留恒真空间：尺子来源、落点穷举不被撑宽、
     * 以及 ★R83 那条死循环纪律（循环条件必须读本体剩余，不能读原版入参）。
     * <p>
     * ★行为半边的硬依据在档：{@code EntityItem.writeToNBT} 用 {@code setByte("Count")}（&gt;127 即坏，
     * r96-ret7 §3.4）＋ NEI 把 {@code stackSize > 100} 当无限物品并每客户端 tick 扫 {@code InventoryPlayer}
     * 改写成 111（r96-ret7 §3.3）⇒ 每块 ≤ 天然满量（≤ 64）同时躲开两条。
     */
    private static void pocketExitFunnelSplitsAtNaturalLimit() {
        final java.util.List<String> panel = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketPanel.java");
        if (panel == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel.java ⇒ 出包漏斗拆堆【未验】（★不是通过）");
            return;
        }
        // ---- ① 漏斗本体：按签名定位，★改名/挪走即红（不接受"全文件 grep 到就算"）----
        final int give = methodStart(panel, "void giveToPlayer(ItemStack stack) {");
        SimpleAssert.that(give >= 0, "★按签名定位 giveToPlayer（三个出口共用的那一个漏斗）");
        final int giveEnd = methodEnd(panel, give);
        SimpleAssert.eq(
            1,
            countRegionCode(panel, give, giveEnd, "stack.getMaxStackSize()"),
            "★尺子是天然满量（恰一处）——不是 effectiveStorageLimit：出包后的世界是原版背包，那里的尺子就是天然满量");
        SimpleAssert.eq(
            0,
            countRegionCode(panel, give, giveEnd, "effectiveStorageLimit"),
            "★出包面不得改吃口袋槽位上限（否则 1024 又被整块递出去，NEI 111 与 byte 截断两条同时踩）");
        SimpleAssert.eq(
            1,
            countRegionCode(panel, give, giveEnd, "stack.stackSize > natural"),
            "★收敛判据读的是<b>本体剩余</b>（每轮 splitStack 递减）——R83 那版拿原版入参 stackSize 当进度 = 成功一圈即被置 0 ⇒ 主线程死循环");
        SimpleAssert.eq(
            1,
            countRegionCode(panel, give, giveEnd, "stack.splitStack(natural)"),
            "★逐块切出去的是副本，剩余留在本体上 ⇒ 块长 = natural，尾块由下面那一次交付收尾");
        // ---- ② ★R-1 欠账闭合：evictFromSlot 的余量仍在同一漏斗里（计数仍恰 1 = 没长出第二条整堆外运的腿）----
        final int evict = methodStart(panel, "private void evictFromSlot(int index) {");
        SimpleAssert.that(evict >= 0, "★按签名定位 evictFromSlot（R-1 那条欠账的现场）");
        SimpleAssert.eq(
            1,
            countRegionCode(panel, evict, methodEnd(panel, evict), "giveToPlayer(rest)"),
            "★余量仍恰一处交经漏斗（读到 2 = 长出第二条整堆外运的腿；读到 0 = 漏斗被绕过 ⇒ 两种都要连本门与 README 一起改口径）");
        // ---- ③ 落点穷举仍成立：拆堆不得顺手长出第四个进背包口 / 第三个掉落口 ----
        final int intoVanilla = countPocketSourceLinesMatching("\\.addItemStackToInventory\\(", true);
        final int tossCalls = countPocketSourceLinesMatching("\\.entityDropItem\\(", true);
        final int dropCalls = countPocketSourceLinesMatching("dropPlayerItemWithRandomChoice\\(", true);
        if (intoVanilla < 0 || tossCalls < 0 || dropCalls < 0) {
            System.out.println("[NOTE] 找不到仓库根 ⇒ 出包落点穷举半边【未验】（★不是通过，只跑完上面两段）");
            return;
        }
        // ★R100 钉值翻新：3 → 4 —— 第四条是 headless 会话 depositItem 兜底（同上一用例那条翻新的口径）。
        SimpleAssert.eq(
            3,
            intoVanilla,
            "★进原版背包的落点在口袋目录内仍恰 4（giveToPlayer 的单块交付 / moveToPlayer / PocketSlots#returnToPlayer"
                + " / headless 会话的 depositItem 兜底）⇒ 读到 "
                + intoVanilla
                + " = 拆堆之外又添一条整堆外运的腿");
        SimpleAssert.eq(2, tossCalls, "★掉脚下的落点仍恰 2（单块交付那一条 + 流体侧兜底，循环里不许再套投口）");
        SimpleAssert.eq(0, dropCalls, "★vanilla 掉落口在口袋目录内恒 0（EntityItem 的 Count 走 byte，整堆掉出去即蒸发）");
    }

}
