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

public final class PocketUpgradeSwitchTest {

    private PocketUpgradeSwitchTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("upgrade_bitmap_five_legs_idempotent_roundtrip", PocketUpgradeSwitchTest::upgradeBitmapFiveLegsRoundTripAndIdempotence);
        cases.put("upgrade_cell_accepts_single_source_only", PocketUpgradeSwitchTest::upgradeCellAcceptsSingleSourceTypeOnly);
        cases.put("upgrade_switch_defaults_all_on_and_round_trip", PocketUpgradeSwitchTest::upgradeSwitchDefaultsAllOnAndRoundTrip);
        cases.put("upgrade_switch_gates_all_effect_readpoints", PocketUpgradeSwitchTest::upgradeSwitchGatesAllEffectReadpoints);
        cases.put("switch_write_refuses_three_cases", PocketUpgradeSwitchTest::switchWriteRefusesThreeCases);
        cases.put("upgrade_cell_readouts_follow_the_switch", PocketUpgradeSwitchTest::upgradeCellReadoutsFollowTheSwitch);
        cases.put("stack_modules_64_dynamic_limits_and_legacy", PocketUpgradeSwitchTest::stackModulesDynamicLimits);
        cases.put("capacity_modules_64_growth_legacy_and_default_persist_off", PocketUpgradeSwitchTest::capacityModulesGrowthAndLegacy);
        cases.put("upgrade_native_click_append_and_capacity_text", PocketUpgradeSwitchTest::upgradeNativeClickAppendAndCapacityText);
        TestRunner.run(PocketUpgradeSwitchTest.class, cases);
    }

    private static void upgradeNativeClickAppendAndCapacityText() {
        final List<String> source = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketContainer.java");
        SimpleAssert.that(source != null, "container source required for native delegation contract");
        final String containerSource = String.join("\n", source);
        final int clickStart = containerSource.indexOf("public ItemStack slotClick(");
        final int clickEnd = containerSource.indexOf("protected void syncUpgradePlacement", clickStart);
        final String clickBody = containerSource.substring(clickStart, clickEnd)
            .replaceAll("\\s+", " ");
        SimpleAssert
            .that(clickBody.contains("if (mode == 0 && slotId >= 0"), "dedicated placement only handles PICKUP");
        SimpleAssert.that(
            clickBody.contains("return super.slotClick(slotId, mouseButton, mode, player);"),
            "other modes preserve native drag lifecycle and extraction gates");
        final int[] counts = { 0, 1, 63, 64 };
        final String[] per = { "20M", "50M", "1.91G", "2G" };
        final String[] total = { "600M", "1.5G", "57.3G", "60G" };
        for (int i = 0; i < counts.length; i++) {
            SimpleAssert.eq(
                per[i],
                com.miaokatze.gtit.gui.pocket.PocketCapacityText.format(PocketConstants.fluidTankCapacityMl(counts[i])),
                "exact per tank compact");
            SimpleAssert.eq(
                total[i],
                com.miaokatze.gtit.gui.pocket.PocketCapacityText
                    .format(PocketConstants.fluidTotalCapacityMl(counts[i])),
                "exact total compact");
        }
        SimpleAssert.eq(
            "1.500000001G",
            com.miaokatze.gtit.gui.pocket.PocketCapacityText.format(1500000001L),
            "compact does not round away precision");
        for (PocketUpgradeType type : new PocketUpgradeType[] { PocketUpgradeType.STACK, PocketUpgradeType.CAPACITY }) {
            final PocketInventory inventory = PocketInventory.readFrom(new NBTTagCompound());
            final ItemStack carrier = new ItemStack(FakePlainItem.INSTANCE);
            final Item item = new ItemPocketUpgrade(type);
            final ModularSlot slot = new PocketSlots().upgradeCell(inventory, type.ordinal());
            final int[] callbacks = { 0 };
            slot.changeListener((stack, amount, client, init) -> {
                callbacks[0]++;
                if (type == PocketUpgradeType.STACK) PocketUpgrades.installStackCount(carrier, stack.stackSize);
                else PocketUpgrades.installCapacityCount(carrier, stack.stackSize);
            });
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
            // Only the packet transport is replaced; actual ItemSlotSH.onSlotUpdate invokes native slot callbacks.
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
                protected void syncUpgradePlacement(ModularSlot changed, EntityPlayer player) {
                    notifications[0]++;
                }
            };
            container.inventorySlots.add(slot);
            final EntityPlayer player = magePlayerShell(UUID.randomUUID(), mageServerWorldShell());
            player.inventory.setItemStack(new ItemStack(item, 1));
            container.slotClick(0, 0, 0, player);
            SimpleAssert.eq(1, slot.getStack().stackSize, "first native click installs one");
            player.inventory.setItemStack(new ItemStack(item, 1));
            container.slotClick(0, 0, 0, player);
            SimpleAssert.eq(2, slot.getStack().stackSize, "occupied native left click appends one");
            SimpleAssert.that(player.inventory.getItemStack() == null, "exactly one cursor consumed");
            container.slotClick(0, 0, 0, player);
            SimpleAssert.eq(2, slot.getStack().stackSize, "repeat with empty cursor cannot duplicate");
            player.inventory.setItemStack(new ItemStack(item, 62));
            container.slotClick(0, 1, 0, player);
            SimpleAssert.eq(3, slot.getStack().stackSize, "right click adds one only");
            SimpleAssert.eq(61, player.inventory.getItemStack().stackSize, "right click cursor remainder");
            player.inventory.setItemStack(new ItemStack(item, 60));
            container.slotClick(0, 0, 0, player);
            SimpleAssert.eq(63, slot.getStack().stackSize, "left click appends batch");
            player.inventory.setItemStack(new ItemStack(item, 2));
            container.slotClick(0, 0, 0, player);
            SimpleAssert.eq(64, slot.getStack().stackSize, "63 to64 respects limit");
            SimpleAssert.eq(1, player.inventory.getItemStack().stackSize, "overflow retained on cursor");
            final int before = callbacks[0];
            container.slotClick(0, 0, 0, player);
            SimpleAssert.eq(before, callbacks[0], "full slot does not emit mutation callback");
            SimpleAssert.eq(1, player.inventory.getItemStack().stackSize, "full slot does not consume");
            final int installed = type == PocketUpgradeType.STACK ? PocketUpgrades.stackUpgradeCount(carrier)
                : PocketUpgrades.capacityUpgradeCount(carrier);
            SimpleAssert.eq(64, installed, "native SH callback commits count64");
            inventory.upgradeGroup()
                .setStackInSlot(type.ordinal(), new ItemStack(item, 2));
            for (ItemStack invalid : new ItemStack[] { new ItemStack(new ItemPocketUpgrade(PocketUpgradeType.MAGE), 1),
                new ItemStack(item, 1, 1), new ItemStack(item, 1) }) {
                if (invalid.getItem() == item && invalid.getItemDamage() == 0) {
                    invalid.setTagCompound(new NBTTagCompound());
                    invalid.getTagCompound()
                        .setInteger("different", 1);
                }
                player.inventory.setItemStack(invalid);
                container.slotClick(0, 0, 0, player);
                SimpleAssert.eq(2, slot.getStack().stackSize, "wrong type/meta/NBT does not merge or swap");
                SimpleAssert.eq(1, player.inventory.getItemStack().stackSize, "invalid cursor unconsumed");
            }
            player.inventory.setItemStack(null);
            for (int mode : new int[] { 0 }) {
                container.slotClick(0, 0, mode, player);
                SimpleAssert.eq(2, slot.getStack().stackSize, "installed modules cannot leave slot");
                SimpleAssert.that(player.inventory.getItemStack() == null, "no extraction to cursor");
            }
            SimpleAssert.that(
                !slot.canTakeStack(player) && !slot.canDragIntoSlot(),
                "native take and drag gates remain closed");
            SimpleAssert.that(notifications[0] > 0, "dedicated branch schedules slot and cursor sync");
        }
    }

    private static void capacityModulesGrowthAndLegacy() {
        final long[] expected = { 20000000L, 50000000L, 1910000000L, 2000000000L };
        final int[] counts = { 0, 1, 63, 64 };
        for (int index = 0; index < counts.length; index++) {
            SimpleAssert
                .eq(expected[index], PocketConstants.fluidTankCapacityMl(counts[index]), "capacity curve endpoint");
            SimpleAssert.eq(
                expected[index] * PocketConstants.FLUID_TANK_TOTAL,
                PocketConstants.fluidTotalCapacityMl(counts[index]),
                "total long capacity");
            SimpleAssert
                .eq((int) expected[index], PocketWorldFluidTap.tankCapacityFor(counts[index]), "world tap same cap");
        }
        final ItemStack carrier = new ItemStack(FakePlainItem.INSTANCE);
        PocketUpgrades.installCapacityCount(carrier, 1);
        SimpleAssert.eq(1, PocketUpgrades.capacityUpgradeCount(carrier), "new first install avoids legacy fallback64");
        final PocketInventory inventory = PocketInventory.readFrom(carrier.getTagCompound());
        SimpleAssert.eq(50000000L, inventory.fluidTankCapacity(), "one module supplier cap");
        PocketUpgrades.installCapacityCount(carrier, 63);
        SimpleAssert.eq(1910000000L, inventory.fluidTankCapacity(), "live same-root count63 raises supplier");
        PocketUpgrades.installCapacityCount(carrier, 64);
        PocketUpgrades.installCapacityCount(carrier, 1);
        SimpleAssert.eq(64, PocketUpgrades.capacityUpgradeCount(carrier), "installed count cannot decrease");
        SimpleAssert.eq(
            64,
            inventory.upgradeGroup()
                .getSlotLimit(PocketUpgradeType.CAPACITY.ordinal()),
            "CAPACITY cell64");
        final NBTTagCompound legacy = new NBTTagCompound();
        PocketUpgrades.install(legacy, PocketUpgradeType.CAPACITY);
        SimpleAssert.eq(64, PocketUpgrades.capacityUpgradeCount(legacy), "old boolean2G migrates64");
        SimpleAssert.that(!legacy.hasKey(PocketConstants.CAPACITY_UPGRADE_COUNT_KEY), "legacy read has no mutation");
        SimpleAssert.eq(
            2000000000L,
            PocketInventory.readFrom(legacy)
                .fluidTankCapacity(),
            "legacy2G remains");
        final int step = PocketGhostRequest
            .nextCapEffective(Kind.FLUID, PocketConstants.FILTER_CAP_UNSET, 50000000, 1, UpOrDown.DOWN, false);
        SimpleAssert.eq(49500000, step, "one module ghost step tracks500000 rather than20M");
        final NBTTagCompound channel = new NBTTagCompound();
        PocketUpgrades.install(channel, PocketUpgradeType.CHANNEL_PERSIST);
        SimpleAssert.that(
            !PocketUpgradeSwitches.isActive(channel, PocketUpgradeType.CHANNEL_PERSIST),
            "new persist defaults off");
        PocketUpgradeSwitches.setOff(channel, PocketUpgradeType.CHANNEL_PERSIST, false);
        PocketUpgrades.install(channel, PocketUpgradeType.CHANNEL_PERSIST);
        SimpleAssert.that(
            PocketUpgradeSwitches.isActive(channel, PocketUpgradeType.CHANNEL_PERSIST),
            "reinstallation preserves on choice");
        final NBTTagCompound oldChannel = new NBTTagCompound();
        oldChannel.setByte(PocketConstants.UPGRADES_KEY, (byte) (1 << PocketUpgradeType.CHANNEL_PERSIST.ordinal()));
        PocketUpgrades.install(oldChannel, PocketUpgradeType.CHANNEL_PERSIST);
        SimpleAssert.that(
            PocketUpgradeSwitches.isActive(oldChannel, PocketUpgradeType.CHANNEL_PERSIST),
            "legacy configured-on channel preserved");
        capacityLegacyCellRoundTripAndFullReject();
    }

    private static void capacityLegacyCellRoundTripAndFullReject() {
        final Item fixture = new ItemPocketUpgrade(PocketUpgradeType.CAPACITY);
        try {
            final java.lang.reflect.Field integerMap = net.minecraft.util.RegistryNamespaced.class
                .getDeclaredField("underlyingIntegerMap");
            integerMap.setAccessible(true);
            ((net.minecraft.util.ObjectIntIdentityMap) integerMap.get(Item.itemRegistry)).func_148746_a(fixture, 32001);
            final java.lang.reflect.Field objects = net.minecraft.util.RegistrySimple.class
                .getDeclaredField("registryObjects");
            objects.setAccessible(true);
            ((java.util.Map) objects.get(Item.itemRegistry)).put("gtit:test_capacity_legacy", fixture);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("native capacity fixture registry", error);
        }
        final NBTTagCompound root = new NBTTagCompound();
        PocketUpgrades.install(root, PocketUpgradeType.CAPACITY);
        final PocketInventory oldInventory = PocketInventory.readFrom(root);
        final int cell = PocketUpgradeType.CAPACITY.ordinal();
        oldInventory.upgradeGroup()
            .setStackInSlot(cell, new ItemStack(fixture, 1));
        oldInventory.writeTo(root);
        final String beforeRead = root.toString();
        final PocketInventory migrated = PocketInventory.readFrom(root);
        SimpleAssert.eq(beforeRead, root.toString(), "legacy migration read does not mutate source NBT");
        SimpleAssert.eq(
            64,
            migrated.upgradeGroup()
                .getStackInSlot(cell).stackSize,
            "old physical1 presents installed64");
        SimpleAssert.eq(2000000000L, migrated.fluidTankCapacity(), "legacy full capacity preserved");
        final ItemStack extra = new ItemStack(fixture, 1);
        final ItemStack remainder = migrated.upgradeGroup()
            .insertItem(cell, extra, false);
        SimpleAssert.that(
            remainder != null && remainder.stackSize == 1,
            "full legacy slot refuses rather than consumes extra module");
        SimpleAssert.eq(1, extra.stackSize, "incoming extra module remains whole");
        final NBTTagCompound saved = new NBTTagCompound();
        PocketUpgrades.install(saved, PocketUpgradeType.CAPACITY);
        migrated.writeTo(saved);
        final PocketInventory reopened = PocketInventory.readFrom(saved);
        SimpleAssert.eq(
            64,
            reopened.upgradeGroup()
                .getStackInSlot(cell).stackSize,
            "normalized display survives handler NBT roundtrip");
        SimpleAssert.eq(64, PocketUpgrades.capacityUpgradeCount(saved), "legacy effect stays full on reopen");
    }

    private static void stackModulesDynamicLimits() {
        final ItemStack carrier = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        PocketUpgrades.install(carrier, PocketUpgradeType.STACK);
        SimpleAssert.eq(1, PocketUpgrades.stackUpgradeCount(carrier), "legacy bitmap reads as one module");
        PocketUpgrades.installStackCount(carrier, 64);
        PocketUpgrades.installStackCount(carrier, 2);
        SimpleAssert.eq(64, PocketUpgrades.stackUpgradeCount(carrier), "installed modules cannot decrease");
        SimpleAssert.eq(
            65536,
            PocketInventory.effectiveStorageLimit(64, new ItemStack(FakePlainItem.INSTANCE)),
            "64 modules item cap");
        SimpleAssert.eq(
            1024,
            PocketInventory.effectiveStorageLimit(1, new ItemStack(FakeStack16Item.INSTANCE)),
            "stackable16 gets absolute 1024 cap");
        SimpleAssert.eq(
            1,
            PocketInventory.effectiveStorageLimit(64, new ItemStack(FakeUnstackableItem.INSTANCE)),
            "unstackable remains one");
        final PocketInventory inventory = PocketInventory.readFrom(new NBTTagCompound());
        inventory.setUpgradeProbes(() -> false, () -> true);
        inventory.setStackCountProbe(() -> 64);
        inventory.storage()
            .setStackInSlot(206, new ItemStack(FakePlainItem.INSTANCE, 65536));
        SimpleAssert.eq(65536, inventory.storageStack(206).stackSize, "handler does not clamp int endpoint");
        SimpleAssert.eq(
            64,
            inventory.upgradeGroup()
                .getSlotLimit(PocketUpgradeType.STACK.ordinal()),
            "STACK install cell holds64");
        SimpleAssert.eq(
            64,
            inventory.upgradeGroup()
                .getSlotLimit(PocketUpgradeType.CAPACITY.ordinal()),
            "CAPACITY install cell holds64");
        SimpleAssert.eq(4096, PocketConstants.essenceCapPerTag(true), "essentia retains existing upgraded cap");
    }

    // ================================================================== ★R95 S6 收尾批：升级体系五条判据
    //
    // 共同口径：功能已由 S1–S5 落地，本批只补"改坏了没人知道"的钉。本 JVM 拿不到的真实对象
    // （World / EntityPlayer / EntityItem / MUI2 面板）一律走 {@link #fillOwnTankMarksDirty} 那套
    // 「源码半边机检 + 能驱动的半边真驱动 + 不能驱动的显式声明实机项」；读不到源 ⇒ NOTE，不算通过。

    /**
     * ★R95 升级效果位图（读写单源 {@link PocketUpgrades}）：五型逐位落档（位序 = {@code ordinal()}）、
     * 空态三查（null 栈 / 无 NBT 栈 / 空根 ⇒ 一律 false 且<b>读路径不建档</b>）、重复 install 幂等
     * （只置不清 ⇒ 字节不变）、{@code readFrom → writeTo} 走同一活根时位图零损失，以及位图确实驱动尺
     * （STACK 位 ⇒ 源质每格上限 4096；无位 ⇒ 256）。
     */
    private static void upgradeBitmapFiveLegsRoundTripAndIdempotence() {
        final PocketUpgradeType[] all = PocketUpgradeType.values();
        SimpleAssert.eq(5, all.length, "★五类效果是 R95 的裁定面，多一型少一型都得先动台账");
        // ---- 空态：null 栈 / 无 NBT 栈 / 空根，逐型 false，且读侧不建档 ----
        SimpleAssert.that(!PocketUpgrades.hasUpgrade((ItemStack) null, PocketUpgradeType.CAPACITY), "null 栈 ⇒ false");
        final ItemStack bare = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        for (final PocketUpgradeType t : all) {
            SimpleAssert.that(!PocketUpgrades.hasUpgrade(bare, t), "无 NBT 的栈查 " + t + " ⇒ false");
        }
        SimpleAssert.that(bare.getTagCompound() == null, "★hasUpgrade 不建档（R53c 读路径纪律）");
        PocketUpgrades.install((ItemStack) null, PocketUpgradeType.MAGNET);
        SimpleAssert.that(bare.getTagCompound() == null, "install(null 栈) 只 return，不给别的栈造档");
        final NBTTagCompound empty = new NBTTagCompound();
        SimpleAssert.that(!empty.hasKey(PocketConstants.UPGRADES_KEY), "★空档没有 upgrades 键（键名走单源常量）");
        for (final PocketUpgradeType t : all) {
            SimpleAssert.that(!PocketUpgrades.hasUpgrade(empty, t), "空根逐型查 ⇒ false");
        }
        // ---- 逐位单装：字节 = 1<<ordinal()（落档后位序不可再改）----
        for (final PocketUpgradeType t : all) {
            final NBTTagCompound one = new NBTTagCompound();
            PocketUpgrades.install(one, t);
            SimpleAssert.eq(
                (byte) (1 << t.ordinal()),
                one.getByte(PocketConstants.UPGRADES_KEY),
                "★只装 " + t + " ⇒ 字节 = 1<<ordinal()");
            for (final PocketUpgradeType q : all) {
                SimpleAssert.eq(q == t, PocketUpgrades.hasUpgrade(one, q), "单装 " + t + " 时查 " + q);
            }
        }
        // ---- 五型全装 + 重复 install 幂等 ----
        final NBTTagCompound root = new NBTTagCompound();
        for (int pass = 0; pass < 3; pass++) {
            for (final PocketUpgradeType t : all) {
                PocketUpgrades.install(root, t);
            }
        }
        final byte full = root.getByte(PocketConstants.UPGRADES_KEY);
        SimpleAssert.eq((byte) 0b11111, full, "★三轮重复 install 后字节仍是 0b11111（只置不清 ⇒ 幂等）");
        for (final PocketUpgradeType t : all) {
            SimpleAssert.that(PocketUpgrades.hasUpgrade(root, t), "全装后查 " + t + " ⇒ true");
        }
        // ---- 栈版与根版同一条真相（栈版薄委派根版）----
        final ItemStack carrier = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        PocketUpgrades.install(carrier, PocketUpgradeType.STACK);
        SimpleAssert.that(PocketUpgrades.hasUpgrade(carrier, PocketUpgradeType.STACK), "栈版 install ⇒ 栈版读到");
        SimpleAssert.eq(
            carrier.getTagCompound()
                .getByte(PocketConstants.UPGRADES_KEY),
            (byte) (1 << PocketUpgradeType.STACK.ordinal()),
            "★栈版写的就是根层那一个字节（两版共享一份真相，不是第二处位图）");
        // ---- readFrom → writeTo 同一活根：位图零损失，且 STACK 位真的驱动尺 ----
        final PocketInventory inv = PocketInventory.readFrom(root);
        SimpleAssert.eq(4096, inv.essenceCapPerTag(), "★STACK 位 ⇒ 源质每格上限 4096（位图是唯一输入）");
        inv.writeTo(root);
        SimpleAssert.eq(full, root.getByte(PocketConstants.UPGRADES_KEY), "★写档路径不冲掉位图（只写自己的键）");
        for (final PocketUpgradeType t : all) {
            SimpleAssert.that(PocketUpgrades.hasUpgrade(root, t), "往返后查 " + t + " 仍 true");
        }
        SimpleAssert.eq(
            256,
            PocketInventory.readFrom(new NBTTagCompound())
                .essenceCapPerTag(),
            "无位根读档 ⇒ 256（旧档逐字不变）");
    }

    /**
     * ★R95 升级槽交互：准入判据单源（第 N 格只收第 N 型；对型入 / 错型拒 / 非插件拒 / 越界拒），
     * 以及"放入即固化 ⇒ 不可取出"的 accessibility 形状（{@code accessibility(true, false)} +
     * {@code canDragInto(false)}），与"全仓没有清升级位的口"（固化不可逆的位图侧）。
     */
    private static void upgradeCellAcceptsSingleSourceTypeOnly() {
        final PocketUpgradeType[] all = PocketUpgradeType.values();
        SimpleAssert.eq(PocketConstants.UPGRADE_SLOTS, all.length, "★格数 = 型数（槽号 = 位图位 = ordinal 三空间同下标）");
        // ---- 行为半边：真实插件物品（本 JVM 造得出就判真值表，造不出退源码半边 + NOTE）----
        ItemPocketUpgrade[] cells = null;
        try {
            cells = new ItemPocketUpgrade[all.length];
            for (final PocketUpgradeType t : all) {
                cells[t.ordinal()] = new ItemPocketUpgrade(t);
            }
        } catch (Throwable constructionFailure) {
            cells = null;
        }
        if (cells == null) {
            System.out.println("[NOTE] 本 JVM 造不出 ItemPocketUpgrade（注册表/创造页静态链）⇒ 真值表半边【未验】，只走源码半边");
        } else {
            for (int slot = 0; slot < PocketConstants.UPGRADE_SLOTS; slot++) {
                for (final PocketUpgradeType t : all) {
                    SimpleAssert.eq(
                        t.ordinal() == slot,
                        PocketInventory.acceptsUpgradeCell(slot, new ItemStack(cells[t.ordinal()], 1, 0)),
                        "★格 " + slot + " 对 " + t + " 的判定必须等于「ordinal == slot」（多一格少一格都红）");
                }
                SimpleAssert.that(
                    !PocketInventory.acceptsUpgradeCell(slot, new ItemStack(FakePlainItem.INSTANCE, 1, 0)),
                    "格 " + slot + " 拒非插件物品（元件/流体/源质都进不来）");
                SimpleAssert.that(!PocketInventory.acceptsUpgradeCell(slot, null), "格 " + slot + " 对 null ⇒ false");
            }
            SimpleAssert.that(!PocketInventory.acceptsUpgradeCell(-1, new ItemStack(cells[0], 1, 0)), "负槽越界拒");
            SimpleAssert.that(
                !PocketInventory.acceptsUpgradeCell(PocketConstants.UPGRADE_SLOTS, new ItemStack(cells[0], 1, 0)),
                "上界越界拒（格号空间 0…4）");
            SimpleAssert.eq(64, new ItemStack(cells[0], 64, 0).getMaxStackSize(), "CAPACITY natural max64");
            SimpleAssert.eq(
                64,
                new ItemStack(cells[PocketUpgradeType.STACK.ordinal()]).getMaxStackSize(),
                "STACK natural max64");
            SimpleAssert.eq(
                1,
                new ItemStack(cells[PocketUpgradeType.MAGE.ordinal()]).getMaxStackSize(),
                "other modules remain natural max1");
        }
        // ---- 源码半边①：GUI 侧只经单源判据，且形状是"可放不可取 + 不可拖入"----
        final java.util.List<String> slots = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/PocketSlots.java");
        final java.util.List<String> inventory = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketInventory.java");
        if (slots == null || inventory == null) {
            System.out.println("[NOTE] 读不到 PocketSlots / PocketInventory ⇒ 「固化不可取出」的源码半边【未验】（★不是通过）");
        } else {
            final int cell = methodStart(slots, "public ModularSlot upgradeCell(PocketInventory inv, int index) {");
            final int cellEnd = methodEnd(slots, cell);
            SimpleAssert.that(cell >= 0, "★必须按签名定位 upgradeCell 装配口");
            SimpleAssert.that(
                regionContainsCode(slots, cell, cellEnd, "PocketInventory.acceptsUpgradeCell(index, stack)"),
                "filter 只经单源判据（不含第二份 instanceof/ordinal）");
            SimpleAssert.that(
                regionContainsCode(slots, cell, cellEnd, "accessibility(true, false)"),
                "★可放不可取 = 固化的 accessibility 形状（取出那一条在装配层就没有口）");
            SimpleAssert.that(regionContainsCode(slots, cell, cellEnd, "canDragInto(false)"), "不许中间按钮拖入（绕过单手势的路）");
            final int accepts = methodStart(
                inventory,
                "public static boolean acceptsUpgradeCell(int slot, ItemStack stack) {");
            final int acceptsEnd = methodEnd(inventory, accepts);
            SimpleAssert.that(accepts >= 0, "定位 acceptsUpgradeCell（准入单源）");
            SimpleAssert.eq(
                1,
                countRegionCode(inventory, accepts, acceptsEnd, "type.ordinal() == slot"),
                "★槽号 = 位序这条判据在单源里恰一处");
            SimpleAssert.eq(
                0,
                countRegionCode(inventory, accepts, acceptsEnd, "instanceof"),
                "判据不自己 instanceof（型由 ItemPocketUpgrade.getType 反解，仍是单源）");
            final int group = methodStart(inventory, "private ItemStackHandler newUpgradeGroup(final int size) {");
            final int groupEnd = methodEnd(inventory, group);
            SimpleAssert.that(
                regionContainsCode(inventory, group, groupEnd, "acceptsUpgradeCell(slot, stack)"),
                "★执法落在 handler 的 isItemValid（开屏即生效，不靠 GUI 体验层）");
            SimpleAssert.that(regionContainsCode(inventory, group, groupEnd, "dirty = true"), "落格即置脏（固化跟着档走）");
        }
        // ---- 源码半边②：位图只置不清（全仓没有卸升级的口）----
        final int orFormula = countMainJavaCodeLinesMatching("\\| \\(1 << type\\.ordinal\\(\\)\\)\\)");
        final int clearSite = countMainJavaCodeLinesMatching("removeTag\\((PocketConstants\\.)?UPGRADES_KEY\\)");
        if (orFormula < 0 || clearSite < 0) {
            System.out.println("[NOTE] 读不到 src/main/java ⇒ 「只置不清」的两条计数【未验】（★不是通过）");
        } else {
            SimpleAssert.that(orFormula >= 1, "SELFTEST-HIT 同位判据：置位算式（| 1<<ordinal）在场 ⇒ 下面那条 0 不是空转");
            SimpleAssert.eq(0, clearSite, "★全仓零个清升级位的口（install 只置不清 = 固化不可逆）");
        }
    }

    // ================================================================== ★R96 S1 开关层：off-mask + 两条关闭守卫 + 组合谓词收 8 个读点
    //
    // 共同口径：本批每条判据都分两条腿——能纯 JVM 驱动的<b>真驱动到执法点</b>（中栏槽位上限、tank long
    // 真值、光泽谓词、读档钳制），不能驱动的（World / EntityPlayer / MUI2 面板 / 渲染帧）走<b>点名具体
    // 方法</b>的源码腿（按签名定位方法体，再在体内数符号），绝不写"整个文件 grep 一下有就好"的恒绿形状
    // （R95 C3 的教训：用例全绿而实机什么都没发生）。读不到源 ⇒ NOTE，不算通过。

    /** off-mask 效果读点所在的五个主源文件（源码腿与「直调位图」计数都用这一份名单 = 单源）。 */
    private static final String[] R96_READPOINT_FILES = {
        "src/main/java/com/miaokatze/gtit/common/items/pocket/ItemNekoDimensionPocket.java",
        "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketInventory.java",
        "src/main/java/com/miaokatze/gtit/common/items/pocket/channel/PocketChannelDriver.java",
        "src/main/java/com/miaokatze/gtit/common/items/pocket/distill/PocketDistillDriver.java",
        "src/main/java/com/miaokatze/gtit/common/items/pocket/magnet/PocketMagnetDriver.java" };

    /** 某文件代码位里直调 {@code PocketUpgrades.hasUpgrade(} 的行数；读不到源 ⇒ −1（调用方按"未验"处理）。 */
    private static int directBitmapReadsIn(String relativePath) {
        final java.util.List<String> lines = sourceLinesOrNull(relativePath);
        return lines == null ? -1 : countCodeLinesIn(lines, "PocketUpgrades.hasUpgrade(");
    }

    /**
     * ★R96 S1 验收 1：正交启用位图（off-mask）的默认态、可置可清与往返安全。
     * <p>
     * 钉四件事：① 新档无 {@code upgradesOff} 键 ⇒ 五型 {@code isActive == hasUpgrade}（缺键 = 全开 ⇒
     * R95 老档逐字不变）；② 逐位可置可清、位序 = {@code ordinal()}、同值再写返 {@code false}（零写入 ⇒
     * 连点不刷整栈包）、掩码归零 {@code removeTag}（不留 0 值壳）；③ 读路径不建档（R53c）；④
     * {@code readFrom → writeTo} 往返<b>既不冲掉</b> {@code upgrades} <b>也不冲掉</b> {@code upgradesOff}
     * （R95 那条"位图唯一真相、只置不清"的门禁化身 {@code 0b11111} 一并复钉）。
     */
    private static void upgradeSwitchDefaultsAllOnAndRoundTrip() {
        final PocketUpgradeType[] all = PocketUpgradeType.values();
        SimpleAssert.eq("upgradesOff", PocketConstants.UPGRADES_OFF_KEY, "★键名字面量一经落档即冻结（改它 = 玩家档里的关闭位读不回来，且零日志）");
        SimpleAssert.that(
            !PocketConstants.UPGRADES_OFF_KEY.equals(PocketConstants.UPGRADES_KEY),
            "★off-mask 与效果位图必须异值（同键异型互踩：一个是 byte 一个是 compound 时也照样互踩）");
        SimpleAssert
            .that(!PocketConstants.UPGRADES_OFF_KEY.equals(PocketConstants.UPGRADE_SLOT_GROUP), "★off-mask 与插件槽组必须异值");
        // ---- ① 缺键 = 全开：逐型 isActive == hasUpgrade ----
        final NBTTagCompound fresh = new NBTTagCompound();
        SimpleAssert.that(!fresh.hasKey(PocketConstants.UPGRADES_OFF_KEY), "新档没有 upgradesOff 键");
        for (final PocketUpgradeType t : all) {
            SimpleAssert.that(!PocketUpgradeSwitches.isOff(fresh, t), "缺键 ⇒ " + t + " 不视为关");
            SimpleAssert.eq(
                Boolean.valueOf(PocketUpgrades.hasUpgrade(fresh, t)),
                PocketUpgradeSwitches.isActive(fresh, t),
                "无 off 键 ⇒ isActive 与位图逐型同值：" + t);
        }
        SimpleAssert.that(!PocketUpgradeSwitches.anyActive(fresh), "空根 ⇒ 没有任何一型开着（从未固化过插件）");
        // ---- 固化一位后：开 ⇒ isActive；关掉 ⇒ !isActive 且位图不动 ----
        PocketUpgrades.install(fresh, PocketUpgradeType.CAPACITY);
        SimpleAssert.that(PocketUpgradeSwitches.isActive(fresh, PocketUpgradeType.CAPACITY), "固化后默认开");
        SimpleAssert.that(PocketUpgradeSwitches.anyActive(fresh), "★有一型生效 ⇒ anyActive（光泽腿的唯一输入）");
        SimpleAssert.that(PocketUpgradeSwitches.setOff(fresh, PocketUpgradeType.CAPACITY, true), "首次置关 ⇒ 本次真改变了");
        SimpleAssert.that(PocketUpgradeSwitches.isOff(fresh, PocketUpgradeType.CAPACITY), "置关后 isOff");
        SimpleAssert.that(!PocketUpgradeSwitches.isActive(fresh, PocketUpgradeType.CAPACITY), "★关掉后 isActive 翻转");
        SimpleAssert
            .that(PocketUpgrades.hasUpgrade(fresh, PocketUpgradeType.CAPACITY), "★关开关不清效果位图（R95「放入即固化不可取出」一字未动）");
        SimpleAssert.that(!PocketUpgradeSwitches.anyActive(fresh), "★唯一一型被关掉 ⇒ anyActive 落 false");
        SimpleAssert.that(
            !PocketUpgradeSwitches.setOff(fresh, PocketUpgradeType.CAPACITY, true),
            "同值再写 ⇒ false（零写入：连点同一格不得刷出 N 包整栈同步）");
        SimpleAssert.that(PocketUpgradeSwitches.setOff(fresh, PocketUpgradeType.CAPACITY, false), "清位也算真改变");
        SimpleAssert.that(
            !fresh.hasKey(PocketConstants.UPGRADES_OFF_KEY),
            "★掩码归零 ⇒ removeTag 不留 0 值壳（缺键与 0 同义，形状同 setOpenFlag / tickDown）");
        SimpleAssert.that(PocketUpgradeSwitches.isActive(fresh, PocketUpgradeType.CAPACITY), "清位 ⇒ 回开");
        // ---- ② 逐位落档：off 字节 = 1<<ordinal()，与效果位图同一套位序 ----
        for (final PocketUpgradeType t : all) {
            final NBTTagCompound one = new NBTTagCompound();
            PocketUpgrades.install(one, t);
            PocketUpgradeSwitches.setOff(one, t, true);
            SimpleAssert.eq(
                (byte) (1 << t.ordinal()),
                one.getByte(PocketConstants.UPGRADES_OFF_KEY),
                "★只关 " + t + " ⇒ off 字节 = 1<<ordinal()（位序与 upgrades 同生共死，不新增位序概念）");
            for (final PocketUpgradeType q : all) {
                SimpleAssert.eq(Boolean.valueOf(q == t), PocketUpgradeSwitches.isOff(one, q), "单关 " + t + " 时查 " + q);
            }
        }
        // ---- ③ 读路径不建档 + 栈版与根版同一真相 ----
        final ItemStack bare = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        for (final PocketUpgradeType t : all) {
            SimpleAssert.that(!PocketUpgradeSwitches.isOff(bare, t), "无 NBT 的栈查 " + t + " ⇒ 视为开");
            SimpleAssert.that(!PocketUpgradeSwitches.isActive(bare, t), "无 NBT 的栈 ⇒ 无位 ⇒ 不生效");
        }
        SimpleAssert.that(!PocketUpgradeSwitches.anyActive(bare), "无档栈 anyActive=false");
        SimpleAssert.that(bare.getTagCompound() == null, "★三条读腿都不建档（R53c 读路径纪律）");
        SimpleAssert.that(
            !PocketUpgradeSwitches.setOff(null, PocketUpgradeType.MAGNET, true),
            "setOff(null 根) ⇒ 不写、返 false（建档责任在调用方，本类不越俎）");
        final ItemStack carrier = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        PocketUpgrades.install(carrier, PocketUpgradeType.MAGNET);
        SimpleAssert.that(PocketUpgradeSwitches.isActive(carrier, PocketUpgradeType.MAGNET), "栈版 install ⇒ 栈版生效");
        PocketUpgradeSwitches.setOff(carrier.getTagCompound(), PocketUpgradeType.MAGNET, true);
        SimpleAssert.that(
            !PocketUpgradeSwitches.isActive(carrier, PocketUpgradeType.MAGNET),
            "★根版写的位栈版立刻读到（同一个活 compound，不是第二份真相）");
        // ---- ④ 往返不冲掉任何一张位图 ----
        final NBTTagCompound root = new NBTTagCompound();
        for (int pass = 0; pass < 3; pass++) {
            for (final PocketUpgradeType t : all) {
                PocketUpgrades.install(root, t);
            }
        }
        PocketUpgradeSwitches.setOff(root, PocketUpgradeType.STACK, true);
        final byte upgradesBefore = root.getByte(PocketConstants.UPGRADES_KEY);
        final byte offBefore = root.getByte(PocketConstants.UPGRADES_OFF_KEY);
        SimpleAssert.eq((byte) 0b11111, upgradesBefore, "锚（R95 原样）：三轮全装后 upgrades 字节仍是 0b11111");
        final PocketInventory inv = PocketInventory.readFrom(root);
        inv.writeTo(root);
        SimpleAssert.eq(
            upgradesBefore,
            root.getByte(PocketConstants.UPGRADES_KEY),
            "★readFrom→writeTo 不冲掉 upgrades（关开关更不是卸插件）");
        SimpleAssert.eq(
            offBefore,
            root.getByte(PocketConstants.UPGRADES_OFF_KEY),
            "★readFrom→writeTo 不冲掉 upgradesOff（写档侧只写自己那几张键）");
        for (final PocketUpgradeType t : all) {
            SimpleAssert.eq(
                Boolean.valueOf(PocketUpgrades.hasUpgrade(root, t) && !PocketUpgradeSwitches.isOff(root, t)),
                PocketUpgradeSwitches.isActive(root, t),
                "往返后逐型组合谓词仍自洽：" + t);
        }
    }

    /**
     * ★★R96 S1 验收 2（本轮头号风险的防线）：<b>调用方在场</b>型判据 —— 8 个效果读点逐个必须在 off 置起后
     * 翻转行为，一个都不许"只钉算式"。分派见每一段的段头：能真驱动的真驱动（且驱动到<b>执法点</b>，如
     * {@code getSlotLimit}），不能驱动的按签名定位方法体走源码腿；⑦ 组（面板 + 底部带）里
     * {@code NekoPocketBottomBand} 的两处按源码腿钉"只经面板单源 accessor"，而面板自身那三处
     * <b>不在本切片允许清单内</b> ⇒ 按本仓纪律打 {@code [NOTE] …【未验】}，不拿 NOTE 冒充绿灯。
     */
    private static void upgradeSwitchGatesAllEffectReadpoints() {
        // ================= 读点①：ItemNekoDimensionPocket.isWorkActive（行为腿）=================
        // ★★R96 S5 改口（断言改、用例名不动，验收 B4）：判据从 isWorkActive 换成持续化那一腿本身
        // isChannelWorkLive —— S5 之后 isWorkActive 还含"倒计时在跑"那条腿（短效通道本来就该亮，与
        // 持续化的开关无关），拿整体当翻转判据会把"通道在跑所以还亮"误读成"开关无效"。
        // ★配套的第二问（有活通道在场）由 s5 那组用例钉，本处仍只管 S1 那一刀的开关翻转。
        final ItemStack pocket = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        PocketUpgrades.install(pocket, PocketUpgradeType.CHANNEL_PERSIST);
        PocketUpgradeSwitches.setOff(pocket.getTagCompound(), PocketUpgradeType.CHANNEL_PERSIST, false);
        ItemNekoDimensionPocket.startWorkTicks(pocket, PocketConstants.CHANNEL_TICK_PERIOD);
        SimpleAssert.that(ItemNekoDimensionPocket.isChannelWorkLive(pocket), "读点①有位且开着（且有活通道在场）⇒ 常亮");
        SimpleAssert.that(ItemNekoDimensionPocket.isWorkActive(pocket), "读点①同一态下帧带也亮（两个消费面同源）");
        PocketUpgradeSwitches.setOff(pocket.getTagCompound(), PocketUpgradeType.CHANNEL_PERSIST, true);
        SimpleAssert.that(
            !ItemNekoDimensionPocket.isChannelWorkLive(pocket),
            "★读点① off 置起 ⇒ 常亮腿翻转（关了还常亮 = 开关对光泽与帧带无效 = R57/C3 同族）");
        SimpleAssert
            .that(ItemNekoDimensionPocket.isWorkActive(pocket), "★倒计时那条腿不吃 CHANNEL_PERSIST 的开关（通道在跑就该亮，★不许顺手把它一起砍掉）");
        SimpleAssert.that(
            pocket.getTagCompound()
                .hasKey(PocketConstants.UPGRADES_KEY),
            "关掉后位图仍在（关开关 ≠ 卸插件）");
        PocketUpgradeSwitches.setOff(pocket.getTagCompound(), PocketUpgradeType.CHANNEL_PERSIST, false);
        SimpleAssert.that(ItemNekoDimensionPocket.isChannelWorkLive(pocket), "★读点① 清位 ⇒ 常亮回来（可置可清双向都验）");
        // ================= 读点②⑦：ItemNekoDimensionPocket 的 tooltipArgs 与 hasEffect（源码腿）=================
        final java.util.List<String> item = sourceLinesOrNull(R96_READPOINT_FILES[0]);
        if (item == null) {
            System.out.println("[NOTE] 读不到 ItemNekoDimensionPocket.java ⇒ 读点②⑦的源码腿【未验】（★不是通过）");
        } else {
            final int tip = methodStart(item, "private static Object[] tooltipArgs(ItemStack carrier) {");
            SimpleAssert.that(tip >= 0, "★必须按签名定位 tooltipArgs（改名/挪签名即红，不接受全文件 grep）");
            final int tipEnd = methodEnd(item, tip);
            SimpleAssert.that(
                regionContainsCode(
                    item,
                    tip,
                    tipEnd,
                    "PocketUpgradeSwitches.isActive(carrier, PocketUpgradeType.CAPACITY)"),
                "★读点② tooltip 的 20M/2G 双口径读组合谓词（关掉开关 tooltip 必须跟着回落，否则玩家第一处读数就撒谎）");
            SimpleAssert.eq(
                0,
                countRegionCode(item, tip, tipEnd, "PocketUpgrades.hasUpgrade("),
                "★阳性对照就位：把读点②改回 hasUpgrade ⇒ 本行立刻红");
            for (final String sig : new String[] { "public boolean hasEffect(ItemStack stack) {",
                "public boolean hasEffect(ItemStack stack, int pass) {" }) {
                final int at = methodStart(item, sig);
                SimpleAssert.that(at >= 0, "★hasEffect 两个重载都还在（只覆一个 = 部分渲染路径完全无效）：" + sig);
                SimpleAssert.that(
                    regionContainsCode(
                        item,
                        at,
                        methodEnd(item, at),
                        "isWorkActive(stack) || PocketUpgradeSwitches.anyActive(stack)"),
                    "读点⑦ 附魔特效定案 = isWorkActive ∨ anyActive（并集，只加不减，不删 R37 那条作业信号）：" + sig);
            }
            SimpleAssert.eq(
                2,
                countCodeLinesIn(item, "isWorkActive(stack) || PocketUpgradeSwitches.anyActive(stack)"),
                "并集判据恰 2 处（两个重载各一处 ⇒ 两条渲染路径同一个说法，不多不少）");
            SimpleAssert.eq(
                0,
                countCodeLinesIn(item, "return isWorkActive(stack);"),
                "★旧的裸 isWorkActive return 必须归零（留着 = 有一条渲染路永远不吃开关）");
        }
        // ================= 读点③：PocketChannelDriver.onItemTick（源码腿 + 谓词行为腿）=================
        final java.util.List<String> driver = sourceLinesOrNull(R96_READPOINT_FILES[2]);
        if (driver == null) {
            System.out.println("[NOTE] 读不到 PocketChannelDriver.java ⇒ 读点③【未验】");
        } else {
            final int tick = methodStart(
                driver,
                "public static void onItemTick(ItemStack stack, World world, EntityPlayer player, int slot, boolean isHeld) {");
            final int tickEnd = methodEnd(driver, tick);
            SimpleAssert.that(tick >= 0, "按签名定位 driver.onItemTick");
            SimpleAssert.that(
                regionContainsCode(
                    driver,
                    tick,
                    tickEnd,
                    "PocketUpgradeSwitches.isActive(stack, PocketUpgradeType.CHANNEL_PERSIST)"),
                "★读点③ 批边界回满受开关管：关掉持续化 ⇒ 回满不再发生（★R98 改判：停道不再等 30 批自然衰减，"
                    + "改由服务端开关写点在同一拍即刻执行，见 channel_persist_switch_off_stops_channel_immediately；"
                    + "本行只证「开着时不断」这条腿还在，不在此处停道的理由是这一支对所有 SHORT 通道都成立）");
            SimpleAssert.eq(
                0,
                countRegionCode(driver, tick, tickEnd, "PocketUpgrades.hasUpgrade("),
                "★阳性对照：读点③改回 hasUpgrade ⇒ 本行红");
            SimpleAssert.eq(
                1,
                countRegionCode(driver, tick, tickEnd, "state.activate("),
                "回满仍只走 activate 这一个装填单点（R95 那条判据不因本批松动）");
        }
        // 谓词侧的行为腿（World/EntityPlayer 本 JVM 不可构造 ⇒ 驱动到"回满条件"的那半个布尔上）
        final NBTTagCompound persistRoot = new NBTTagCompound();
        PocketUpgrades.install(persistRoot, PocketUpgradeType.CHANNEL_PERSIST);
        PocketUpgradeSwitches.setOff(persistRoot, PocketUpgradeType.CHANNEL_PERSIST, false);
        SimpleAssert
            .that(PocketUpgradeSwitches.isActive(persistRoot, PocketUpgradeType.CHANNEL_PERSIST), "读点③驱动腿：开着 ⇒ 回满条件成立");
        PocketUpgradeSwitches.setOff(persistRoot, PocketUpgradeType.CHANNEL_PERSIST, true);
        SimpleAssert.that(
            !PocketUpgradeSwitches.isActive(persistRoot, PocketUpgradeType.CHANNEL_PERSIST),
            "★读点③驱动腿：off 置起 ⇒ 回满条件不成立（源码腿已证明那一行读的就是它）");
        // ================= 读点④：PocketDistillDriver.distillIntervalOf（源码腿 + 节拍行为腿）=================
        final java.util.List<String> distill = sourceLinesOrNull(R96_READPOINT_FILES[3]);
        if (distill == null) {
            System.out.println("[NOTE] 读不到 PocketDistillDriver.java ⇒ 读点④【未验】");
        } else {
            final int io = methodStart(distill, "private static int distillIntervalOf(PocketSession session) {");
            final int ioEnd = methodEnd(distill, io);
            SimpleAssert.that(io >= 0, "按签名定位 distillIntervalOf（节拍只在装填点读一次位图）");
            SimpleAssert.that(
                regionContainsCode(
                    distill,
                    io,
                    ioEnd,
                    "PocketUpgradeSwitches.isActive(carrier, PocketUpgradeType.MAGE)"),
                "★读点④ 蒸馏节拍读组合谓词（关掉加速 ⇒ 下一轮回基档）");
            SimpleAssert.eq(0, countRegionCode(distill, io, ioEnd, "PocketUpgrades.hasUpgrade("), "★阳性对照：读点④不许退回位图直读");
        }
        final NBTTagCompound fastRoot = new NBTTagCompound();
        PocketUpgrades.install(fastRoot, PocketUpgradeType.MAGE);
        SimpleAssert.eq(
            20,
            TaumDistillRules.distillIntervalTicks(PocketUpgradeSwitches.isActive(fastRoot, PocketUpgradeType.MAGE)),
            "读点④行为腿：开着 ⇒ 加速档 20 tick（★R96 S8 定速 1 秒）");
        PocketUpgradeSwitches.setOff(fastRoot, PocketUpgradeType.MAGE, true);
        SimpleAssert.eq(
            TaumDistillRules.DISTILL_INTERVAL_TICKS,
            TaumDistillRules.distillIntervalTicks(PocketUpgradeSwitches.isActive(fastRoot, PocketUpgradeType.MAGE)),
            "★读点④行为腿：off 置起 ⇒ 同一个装填算式换回基档（不是「位图还在所以一直加速」）");
        // ================= 读点⑤⑥：PocketInventory 两条探针播种（驱动到执法点）=================
        final NBTTagCompound probeRoot = new NBTTagCompound();
        PocketUpgrades.install(probeRoot, PocketUpgradeType.CAPACITY);
        PocketUpgrades.install(probeRoot, PocketUpgradeType.STACK);
        final PocketInventory on = PocketInventory.readFrom(probeRoot);
        SimpleAssert.that(on.capacityUpgradeActive(), "读点⑤起点：CAPACITY 生效 ⇒ 容量走升级档");
        SimpleAssert.that(on.storageStackUpgraded(), "读点⑥起点：STACK 生效");
        SimpleAssert.eq(
            1024,
            on.storage()
                .getSlotLimit(0),
            "★读点⑥落到执法点：getSlotLimit 真按生效位给 1024（钉执法点，不是钉算式）");
        PocketUpgradeSwitches.setOff(probeRoot, PocketUpgradeType.CAPACITY, true);
        PocketUpgradeSwitches.setOff(probeRoot, PocketUpgradeType.STACK, true);
        SimpleAssert.that(!on.capacityUpgradeActive(), "★读点⑤ off 置起 ⇒ 同一实例的容量探针翻转（探针捕获的是活根，不是快照）");
        SimpleAssert.that(!on.storageStackUpgraded(), "★读点⑥ off 置起 ⇒ 堆叠探针翻转");
        SimpleAssert.eq(
            64,
            on.storage()
                .getSlotLimit(0),
            "★读点⑥落到执法点：关掉以后中栏槽位上限真的回 64");
        final ItemStack rulerSample = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        SimpleAssert.eq(1024, PocketInventory.effectiveStorageLimit(true, rulerSample), "尺子本身两档都在（未升级 64 / 升级 1024）");
        SimpleAssert.eq(64, PocketInventory.effectiveStorageLimit(false, rulerSample), "★守卫与执法点共用这把 false 档尺子");
        // ================= 读点⑧：PocketMagnetDriver.onItemTick（源码腿）=================
        final java.util.List<String> mag = sourceLinesOrNull(R96_READPOINT_FILES[4]);
        if (mag == null) {
            System.out.println("[NOTE] 读不到 PocketMagnetDriver.java ⇒ 读点⑧【未验】");
        } else {
            final int mtick = methodStart(
                mag,
                "public static void onItemTick(ItemStack stack, World world, EntityPlayer player) {");
            final int mtickEnd = methodEnd(mag, mtick);
            SimpleAssert.that(mtick >= 0, "按签名定位磁力的一拍");
            SimpleAssert.that(
                regionContainsCode(
                    mag,
                    mtick,
                    mtickEnd,
                    "!PocketUpgradeSwitches.isActive(stack, PocketUpgradeType.MAGNET)"),
                "★读点⑧ MAGNET 早退读组合谓词。EVA-1 §4 末行那条「磁力不在四条里 ⇒ 门禁须显式豁免」已被计划 §3 撤销：" + "磁五是五位之一，关掉开关必须让每 tick 的早退真的早退");
            SimpleAssert
                .eq(0, countRegionCode(mag, mtick, mtickEnd, "PocketUpgrades.hasUpgrade("), "★阳性对照：MAGNET 不再享有直读豁免");
        }
        // ================= 读点⑦：NekoPocketPanel 三处 + NekoPocketBottomBand 两处 =================
        final java.util.List<String> band = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketBottomBand.java");
        final java.util.List<String> panel = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketPanel.java");
        if (band == null || panel == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel / NekoPocketBottomBand ⇒ GUI 侧两个读点组【未验】");
        } else {
            SimpleAssert.eq(
                1,
                countCodeLinesIn(band, "ui.channelPersistActive()"),
                "live state is a tooltip note, not a click blocker");
            SimpleAssert.eq(
                0,
                countCodeLinesIn(band, "PocketUpgrades.hasUpgrade("),
                "★Band 不直读位图 ⇒ 面板那一处改成 isActive 之后这两处<b>不需要各自再改</b>、也不会留下第二处真相");
            final int directPanel = countCodeLinesIn(panel, "PocketUpgrades.hasUpgrade(");
            if (directPanel > 0) {
                System.out.println(
                    "[NOTE] ★R96-S1 越界未验：NekoPocketPanel 仍有 " + directPanel
                        + " 处直读位图（channelPersistActive / capacityUpgradeActiveNow / storageStackUpgraded 三个读口"
                        + " + setUpgradeProbes 注入的两条 lambda）⇒ 面板会话内的开关会被注入侧旁路。"
                        + "这两组读点的授权在 R96-S2（NekoPocketPanel.java 不在本切片允许清单内），"
                        + "注入侧应照 PocketInventory#setUpgradeProbes 的 javadoc 换成 isActive。");
            }
            SimpleAssert.that(directPanel <= 5, "★棘轮：面板类内直读位图的处数不得长出第 6 处（S2 落地后这 5 处应归零，那时改本判据的期望值）");
        }
        // ================= 全仓直调位图的净读数（八条读点的总闸 = 阳性对照）=================
        int reads = 0;
        boolean readable = true;
        for (final String path : R96_READPOINT_FILES) {
            final int hit = directBitmapReadsIn(path);
            if (hit < 0) {
                readable = false;
            } else {
                reads += hit;
            }
        }
        if (!readable) {
            System.out.println("[NOTE] 读不到效果读点五个文件 ⇒ 「直调位图」总闸【未验】");
            return;
        }
        final int exempt = countMainJavaCodeLinesMatching(
            "PocketUpgrades\\.hasUpgrade\\(inventory\\.carrierRoot, PocketUpgradeType\\.STACK\\)");
        if (exempt < 0) {
            System.out.println("[NOTE] 读不到 src/main/java ⇒ P-4 豁免腿计数【未验】");
            return;
        }
        SimpleAssert.that(exempt >= 1, "SELFTEST-HIT 豁免检法认得 P-4 那条直读腿的形状 ⇒ 下面的 1 不是空转");
        SimpleAssert.eq(1, exempt, "★off-mask 门禁的豁免恰 1 处（P-4：源质读档钳制只吃 installed，走 isActive 反而是错的）");
        SimpleAssert.eq(2, reads, "Installed-only reads are essence load and legacy capacity display migration");
        final List<String> inventorySource = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketInventory.java");
        final int load = methodStart(inventorySource, "public static PocketInventory readFrom(NBTTagCompound root) {");
        SimpleAssert.eq(
            1,
            countRegionCode(
                inventorySource,
                load,
                methodEnd(inventorySource, load),
                "PocketUpgrades.hasUpgrade(root, PocketUpgradeType.CAPACITY)"),
            "capacity installed-only read belongs to legacy display normalization");
    }

    /**
     * ★R96 S2 验收 2：三种拒绝情形<b>不写档、各回一条粘性回执</b>（数据面真跑，★不是钉文本）。
     * <p>
     * 三情形 = 未固化该型 / 守卫拒绝（容量与堆叠各一条）/ 载体身份不符（这一判要读 {@code Container}
     * 与玩家对象 ⇒ 纯 JVM 造不出来 ⇒ 走"结构 + 顺序"的源码腿，并在台账里如实标为未验的那半条）。
     * 另钉两条协议面：arg 越界一律丢弃、回执键族内不得撞车。
     */
    private static void switchWriteRefusesThreeCases() {
        // ================= 情形一：未固化该型 ⇒ 不写档 =================
        final ItemStack onlyCapacity = carrierWithUpgrades(PocketUpgradeType.CAPACITY);
        SimpleAssert.eq(
            PocketConfigPanel.Outcome.NOT_ON_RECORD,
            PocketConfigPanel.commitSwitch(onlyCapacity, PocketUpgradeType.STACK, true, null, null),
            "★只装了 CAPACITY ⇒ 切 STACK 判「这一型没在档上」");
        SimpleAssert.eq(-1, offMaskOf(onlyCapacity), "★★不写档：off-mask 键根本没被建出来（R53c 的读路径纪律同形）");
        SimpleAssert.eq(
            PocketConfigPanel.Outcome.TURNED_OFF,
            PocketConfigPanel.commitSwitch(onlyCapacity, PocketUpgradeType.CAPACITY, true, null, null),
            "★防恒真：同一张档上把<b>已固化</b>那一型关掉是成交的 ⇒ 上面那条拒不是「一律拒」");
        SimpleAssert.eq(1, offMaskOf(onlyCapacity), "成交后才落键（位 = 1<<ordinal）");
        // 无根载体（口袋从未写过 NBT）⇒ 同样不建档
        final ItemStack bare = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        SimpleAssert.eq(
            PocketConfigPanel.Outcome.NOT_ON_RECORD,
            PocketConfigPanel.commitSwitch(bare, PocketUpgradeType.CAPACITY, true, null, null),
            "★无 NBT 的口袋 ⇒ 不建档、判不在档上");
        SimpleAssert.that(bare.getTagCompound() == null, "★★写腿不给无根载体凭空建 compound（建档责任在调用方）");
        // ================= 情形二：守卫拒绝 ⇒ 不写档 =================
        final ItemStack fatCarrier = carrierWithUpgrades(PocketUpgradeType.CAPACITY);
        // 同一张档上再加一罐真值 5G 的流体条（★容量守卫读的是 long 真值，见 S1 验收 3）
        final NBTTagCompound fatRoot = fatCarrier.getTagCompound();
        final NBTTagList bar = new NBTTagList();
        final NBTTagCompound entry = new NBTTagCompound();
        entry.setString(PocketConstants.FLUID_BAR_FLUID_NAME, "water");
        entry.setInteger(PocketConstants.FLUID_BAR_AMOUNT, 1000);
        entry.setLong(PocketConstants.FLUID_BAR_AMOUNT_L, 5_000_000_000L);
        bar.appendTag(entry);
        fatRoot.setTag(PocketConstants.FLUID_BAR, bar);
        SimpleAssert.eq(
            PocketConfigPanel.Outcome.REFUSE_CAPACITY,
            PocketConfigPanel.commitSwitch(fatCarrier, PocketUpgradeType.CAPACITY, true, null, null),
            "★守卫拒：关掉容量以后 5G 装不下");
        SimpleAssert.eq(-1, offMaskOf(fatCarrier), "★★拒了就不写档（写了就是「开关显示已关、内容还在超容量」的第二处真相）");
        final ItemStack stackCarrier = carrierWithUpgrades(PocketUpgradeType.STACK);
        final ItemStack cursorBig = new ItemStack(FakePlainItem.INSTANCE, 100, 0);
        SimpleAssert.eq(
            PocketConfigPanel.Outcome.REFUSE_STACK,
            PocketConfigPanel.commitSwitch(stackCarrier, PocketUpgradeType.STACK, true, null, cursorBig),
            "★守卫拒：游标上 100 件的堆在关闭后的尺子（64）里无处安放");
        SimpleAssert.eq(-1, offMaskOf(stackCarrier), "★同样一档不写");
        SimpleAssert.eq(
            PocketConfigPanel.Outcome.TURNED_OFF,
            PocketConfigPanel.commitSwitch(stackCarrier, PocketUpgradeType.STACK, true, null, null),
            "★防恒真：同一张档、只把游标撤掉就放行 ⇒ 上面那条拒来自游标扫描面，不是恒拒");
        // ================= 情形三：载体身份不符 ⇒ 结构半边（真判据属服务端 + 实机）=================
        final java.util.List<String> sheet = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketServerHandler.java");
        if (sheet == null) {
            System.out.println("[NOTE] 读不到 NekoPocketServerHandler.java ⇒ 「载体身份不符不写档」的半边【未验】");
        } else {
            final int toggle = methodStart(sheet, "void performUpgradeSwitchToggle(int arg) {");
            final int toggleEnd = methodEnd(sheet, toggle);
            SimpleAssert.that(toggle >= 0, "按签名定位开关入口");
            // ★检法（空白无关）：三条读数原来靠"行号先后"，而 spotless 会把 `PocketConfigPanel` 与
            // `.commitSwitch(` 拆到两行 ⇒ 逐行找写腿那一头拿到 −1，整条判序假阴。这里把顺序直接写进
            // 正则，在拼回的方法体文本上匹配 ⇒ 三条判据一条不减：身份判必须在自己的 if 块里带一条
            // 回执 + 立刻 `return;`（不静默、走不到写腿），且整块必须排在写腿<b>之前</b>。
            final String identityBlock = "serverGuardOk\\s*\\(\\s*\\)\\s*\\)\\s*\\{[^{}]*identityReceiptKey\\s*\\(\\s*\\)"
                + "[^{}]*return\\s*;[^{}]*\\}";
            final String writeLeg = "PocketConfigPanel\\s*\\.\\s*commitSwitch\\s*\\(";
            SimpleAssert.that(
                textMatches(sheet.subList(toggle, toggleEnd), identityBlock),
                "★身份不过 ⇒ 打完回执就 return，<b>走不到写腿</b>（★不复用 S1 那条「写完再回滚」的形状：回滚多打一包、留一帧脏态）");
            SimpleAssert.that(
                textMatches(sheet.subList(toggle, toggleEnd), identityBlock + "[\\s\\S]*" + writeLeg),
                "★身份这一判<b>在写腿之前</b>，且它自己带一条回执（不静默）");
            SimpleAssert.eq(
                0,
                countRegionCode(sheet, toggle, toggleEnd, "setByte("),
                "★入口自己不碰 off-mask 键（写只经 commitSwitch 一条腿）");
            SimpleAssert.eq(
                0,
                countRegionCode(sheet, toggle, toggleEnd, "addChatMessage("),
                "★不发消息洪泛：口袋域零聊天包（R88 既有裁定），拒绝只走面板粘性回执");
        }
        // ================= 协议面：arg 越界丢弃 + 回执键族不撞车 =================
        SimpleAssert.that(PocketConfigPanel.typeOfArg(-1) == null, "arg = −1（非法编码）⇒ 丢弃");
        SimpleAssert.that(PocketConfigPanel.typeOfArg(0) == PocketUpgradeType.CAPACITY, "arg 0 ⇒ 型 0 关=false");
        SimpleAssert.that(PocketConfigPanel.typeOfArg(1) == PocketUpgradeType.CAPACITY, "arg 1 ⇒ 型 0 关=true");
        SimpleAssert.that(PocketConfigPanel.typeOfArg(9) == PocketUpgradeType.MAGE, "arg 9 ⇒ 末型（2*4+1）");
        SimpleAssert.that(PocketConfigPanel.typeOfArg(10) == null, "★arg 10 越界 ⇒ 丢弃（码空间恰 = 型数 × 2）");
        SimpleAssert.eq(-1, PocketConfigPanel.encode(null, true), "空型编不出码 ⇒ −1（调用方不发这条）");
        SimpleAssert.eq(0, PocketConfigPanel.encode(PocketUpgradeType.CAPACITY, false), "编码真值表①");
        SimpleAssert.eq(9, PocketConfigPanel.encode(PocketUpgradeType.MAGE, true), "编码真值表②");
        final java.util.Set<String> keys = new java.util.HashSet<>();
        for (final PocketConfigPanel.Outcome outcome : PocketConfigPanel.Outcome.values()) {
            final String key = PocketConfigPanel.receiptKey(outcome);
            SimpleAssert
                .that(key != null && key.startsWith("gtit.pocket.receipt.upgrade."), "每种结论各一条回执键，且同族：" + outcome);
            SimpleAssert.that(keys.add(key), "★★回执键族内不撞车（撞车 = 三种拒绝被读成同一句话）");
        }
        SimpleAssert.that(keys.add(PocketConfigPanel.identityReceiptKey()), "★身份那条也独占一键");
        SimpleAssert.eq(7, keys.size(), "七条键（六种结论 + 身份）彼此不同");
        // 三态读数：没装 ≠ 关着（★"已关闭"挂在没买过的型上就是假读数）
        final ItemStack none = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        SimpleAssert.eq(
            PocketConfigPanel.SwitchState.ABSENT,
            PocketConfigPanel.switchState(none, PocketUpgradeType.MAGNET),
            "没装 ⇒ ABSENT");
        // ★三态闭合：ABSENT 有「没装」的现场，OFF 与 ON 各取本用例里已有的两张档 —— 缺任何一态，
        // 「三态而不是两态」这句就只是注释。★两个现场都是真读数，不是把期望值写进表达式。
        SimpleAssert.eq(
            PocketConfigPanel.SwitchState.OFF,
            PocketConfigPanel.switchState(onlyCapacity, PocketUpgradeType.CAPACITY),
            "★装过又被关掉 ⇒ OFF（关着 ≠ 没装，上面那条 ABSENT 才是没装）");
        SimpleAssert.eq(
            PocketConfigPanel.SwitchState.ON,
            PocketConfigPanel.switchState(fatCarrier, PocketUpgradeType.CAPACITY),
            "★守卫拒的那一型一档没写 ⇒ 仍是 ON（★「拒了不写档」在读数面也可见）");
    }

    /**
     * ★R96 S2 验收 1 的另一半：面板会话内"格 → 面板 → 开关 → 读口 → 执法点"这条<b>读</b>链在场
     * （写链由 {@code config_panel_action_reaches_guard} 钉，六处旁路的归零由
     * {@code panel_readpoints_close_the_six_bypasses} 钉，本条钉中间那截"面板读数确实接到格件"）。
     */
    private static void upgradeCellReadoutsFollowTheSwitch() {
        final ItemStack carrier = carrierWithUpgrades(PocketUpgradeType.CAPACITY);
        SimpleAssert.eq(
            PocketConfigPanel.SwitchState.ON,
            PocketConfigPanel.switchState(carrier, PocketUpgradeType.CAPACITY),
            "起点：装上即 ON（缺键 = 全开，S1 的默认态）");
        SimpleAssert.that(PocketConfigPanel.nextOff(carrier, PocketUpgradeType.CAPACITY), "ON 时下一次点击请求的是「关掉」");
        SimpleAssert.eq(
            PocketConfigPanel.Outcome.TURNED_OFF,
            PocketConfigPanel.commitSwitch(carrier, PocketUpgradeType.CAPACITY, true, null, null),
            "关掉成交");
        SimpleAssert.eq(
            PocketConfigPanel.SwitchState.OFF,
            PocketConfigPanel.switchState(carrier, PocketUpgradeType.CAPACITY),
            "★同一份载体上读数翻成 OFF");
        SimpleAssert.that(
            !PocketConfigPanel.nextOff(carrier, PocketUpgradeType.CAPACITY),
            "OFF 时下一次点击请求的是「打开」（可置可清，双向都在读数里可见）");
        SimpleAssert.eq(
            PocketConfigPanel.SwitchState.ABSENT,
            PocketConfigPanel.switchState(carrier, PocketUpgradeType.MAGNET),
            "没装的型 = ABSENT（★不是 OFF）");
        SimpleAssert.eq(
            PocketConfigPanel.Outcome.NOT_ON_RECORD,
            PocketConfigPanel.commitSwitch(carrier, PocketUpgradeType.MAGNET, true, null, null),
            "★ABSENT 上点开关 ⇒ 拒（不是「帮你打开一个没买的东西」）");
        SimpleAssert.eq(1, offMaskOf(carrier), "拒之后 off-mask 没多一位");
        // 逐型独立：关掉 CAPACITY 不影响其余四型的默认开态
        for (final PocketUpgradeType type : PocketUpgradeType.values()) {
            if (type == PocketUpgradeType.CAPACITY) {
                continue;
            }
            SimpleAssert.that(
                PocketConfigPanel.switchState(carrier, type) == PocketConfigPanel.SwitchState.OFF
                    || PocketConfigPanel.switchState(carrier, type) == PocketConfigPanel.SwitchState.ABSENT,
                "非 CAPACITY 型不会被这一次切换误伤（★误伤 = 一位变五位）");
        }
    }

}
