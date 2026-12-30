// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade.preset.ui;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.launchwrapper.IClassTransformer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldInfo;

import com.cleanroommc.modularui.factory.GuiData;
import com.cleanroommc.modularui.factory.SimpleGuiFactory;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.ModularSyncManager;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.miaokatze.gtit.gift.GiftRegistry;
import com.miaokatze.gtit.gift.ui.GiftGuiFactory;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;
import com.miaokatze.gtit.trade.preset.TradePresetManager;

import io.netty.buffer.Unpooled;

/** Dedicated-server workbench construction, per-save reminders and the minimal key request. */
public final class TradePresetAccessTest {

    public static final class DedicatedServer implements IClassTransformer {

        @Override
        public byte[] transform(String name, String mapped, byte[] bytes) {
            if ("com.cleanroommc.modularui.screen.ClientScreenHandler".equals(name)
                || "com.miaokatze.gtit.client.gui.NekoVendingTooltip".equals(name)) {
                throw new IllegalStateException("Client screens are absent on dedicated servers");
            }
            return bytes;
        }
    }

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(TradePresetAccessTest.class, args, DedicatedServer.class.getName())) return;
        MinecraftTestBootstrap.loadGtitLanguage("en_US");
        serverBuildsWorkbenchPanels();
        Map<String, Runnable> cases = new LinkedHashMap<>();
        UUID alice = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID bob = UUID.fromString("00000000-0000-0000-0000-000000000002");
        cases.put("unseenSaveDefaultsToReminderEligible", () -> {
            TradePresetAccessHandler.NoticeData data = new TradePresetAccessHandler.NoticeData();
            data.readFromNBT(new NBTTagCompound());
            SimpleAssert.that(data.shouldNotify(alice), "A new save must retain its first reminder");
        });
        cases.put("shownReminderSurvivesSaveReload", () -> {
            TradePresetAccessHandler.NoticeData before = new TradePresetAccessHandler.NoticeData();
            before.markShown(alice);
            NBTTagCompound saved = new NBTTagCompound();
            before.writeToNBT(saved);
            TradePresetAccessHandler.NoticeData after = new TradePresetAccessHandler.NoticeData();
            after.readFromNBT(saved);
            SimpleAssert.that(!after.shouldNotify(alice), "Reloading the save must not re-enable the reminder");
            SimpleAssert.that(after.shouldNotify(bob), "One OP must not consume a second OP's reminder");
        });
        cases.put("aDifferentSaveHasIndependentRecipients", () -> {
            TradePresetAccessHandler.NoticeData first = new TradePresetAccessHandler.NoticeData();
            first.markShown(alice);
            TradePresetAccessHandler.NoticeData second = new TradePresetAccessHandler.NoticeData();
            SimpleAssert.that(second.shouldNotify(alice), "Reminder recipients belong to the current save");
        });
        cases.put("legacyGlobalFlagSeedsOnlineManagersOnlyOnce", () -> {
            NBTTagCompound legacy = new NBTTagCompound();
            legacy.setBoolean("shown", true);
            TradePresetAccessHandler.NoticeData data = new TradePresetAccessHandler.NoticeData();
            data.readFromNBT(legacy);
            data.migrateLegacy(Collections.singleton(alice));
            SimpleAssert.that(!data.shouldNotify(alice), "Do not burst reminders to current OPs on upgrade");
            SimpleAssert.that(data.shouldNotify(bob), "Future OPs still receive their own first reminder");
            data.migrateLegacy(Collections.singleton(bob));
            SimpleAssert.that(data.shouldNotify(bob), "Legacy suppression must apply only once");
        });
        cases.put("unprocessedLegacyMigrationSurvivesSaving", () -> {
            NBTTagCompound legacy = new NBTTagCompound();
            legacy.setBoolean("shown", true);
            TradePresetAccessHandler.NoticeData before = new TradePresetAccessHandler.NoticeData();
            before.readFromNBT(legacy);
            NBTTagCompound saved = new NBTTagCompound();
            before.writeToNBT(saved);
            TradePresetAccessHandler.NoticeData after = new TradePresetAccessHandler.NoticeData();
            after.readFromNBT(saved);
            after.migrateLegacy(Collections.singleton(alice));
            SimpleAssert.that(!after.shouldNotify(alice), "Pending legacy migration must survive an early save");
        });
        cases.put("openRequestCannotContainClientCatalogOrPermissions", () -> {
            new TradePresetAccessHandler.Open().fromBytes(Unpooled.EMPTY_BUFFER);
            try {
                new TradePresetAccessHandler.Open().fromBytes(Unpooled.wrappedBuffer(new byte[] { 1 }));
                throw new AssertionError("Client payload must be rejected");
            } catch (IllegalArgumentException expected) {
                // Only the identity of the authenticated connection is used by the server.
            }
        });
        cases.put("reopenedCatalogRetainsFeedbackAndPendingSelectionOnWire", () -> {
            TradePresetManager.Snapshot snapshot = new TradePresetManager.Snapshot();
            snapshot.revision = 73;
            snapshot.feedback = "目录已刷新；已应用内容保持不变。";
            snapshot.appliedIds.add("gtit-ae-basic");
            snapshot.pendingSelection = java.util.Arrays.asList("gtit-base-decoration");
            snapshot.appliedTradeCount = 7;
            snapshot.editorOpen = true;
            PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
            try {
                TradePresetPayloadCodec.writePayload(snapshot, "my_preset", buffer);
                TradePresetPayloadCodec.Payload read = TradePresetPayloadCodec.readPayload(buffer);
                SimpleAssert.that(buffer.readableBytes() == 0, "Factory payload framing must be symmetric");
                SimpleAssert.that(
                    read.snapshot.revision == 73 && read.snapshot.editorOpen && "my_preset".equals(read.editId),
                    "Reopen keeps revision and editor source");
                SimpleAssert
                    .that(snapshot.feedback.equals(read.snapshot.feedback), "Completion feedback survives reopen");
                SimpleAssert.that(
                    snapshot.pendingSelection.equals(read.snapshot.pendingSelection)
                        && snapshot.appliedIds.equals(read.snapshot.appliedIds)
                        && read.snapshot.appliedTradeCount == 7,
                    "Pending checks remain separate from applied content");
            } finally {
                buffer.release();
            }
        });
        TestRunner.run(TradePresetAccessTest.class, cases);
    }

    private static void serverBuildsWorkbenchPanels() {
        cpw.mods.fml.server.FMLServerHandler.instance();
        EntityPlayerMP player = ReflectTestHelper.allocate(EntityPlayerMP.class);
        player.inventory = new InventoryPlayer(player);
        player.worldObj = ReflectTestHelper.allocate(WorldServer.class);
        ReflectTestHelper.set(World.class, player.worldObj, "worldInfo", new WorldInfo(new NBTTagCompound()));
        TradePresetUI factory = (TradePresetUI) ReflectTestHelper.get(TradePresetUI.class, null, "FACTORY");
        for (boolean editing : new boolean[] { false, true }) {
            TradePresetManager.Snapshot snapshot = new TradePresetManager.Snapshot();
            snapshot.editorOpen = editing;
            TradePresetUI.Data data = new TradePresetUI.Data(player, snapshot, "");
            PanelSyncManager sync = new PanelSyncManager(new ModularSyncManager(false), true);
            checkCatalog(factory.createPanel(data, sync, new UISettings()));
        }
        SimpleGuiFactory gifts = (SimpleGuiFactory) ReflectTestHelper.get(GiftGuiFactory.class, null, "MANAGEMENT");
        PanelSyncManager sync = new PanelSyncManager(new ModularSyncManager(false), true);
        Object previous = ReflectTestHelper.get(GiftRegistry.INSTANCE, "state");
        try {
            ReflectTestHelper.set(GiftRegistry.INSTANCE, "state", new GiftRegistry.Snapshot());
            checkCatalog(gifts.createPanel(new GuiData(player), sync, new UISettings()));
        } finally {
            ReflectTestHelper.set(GiftRegistry.INSTANCE, "state", previous);
        }
    }

    private static void checkCatalog(ModularPanel panel) {
        TextFieldWidget search = WidgetTree.findFirstWithName(panel, "nekoCatalogSearch", TextFieldWidget.class);
        SimpleAssert.eq(
            StatCollector.translateToLocal("gtit.vending.ui.catalog_search"),
            search.getHintText(),
            "The mirrored catalog keeps its localized search hint");
    }
}
