// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gift.ui;

import java.io.IOException;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.factory.GuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.ObjectValue;
import com.cleanroommc.modularui.value.sync.BooleanSyncValue;
import com.cleanroommc.modularui.value.sync.GenericSyncValue;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.InteractionSyncHandler;
import com.cleanroommc.modularui.value.sync.LongSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncHandler;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.Dialog;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.SlotGroupWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.cleanroommc.modularui.widgets.slot.PhantomItemSlot;
import com.miaokatze.gtit.client.gui.NekoSingleLineTextWidget;
import com.miaokatze.gtit.client.gui.NekoVendingTheme;
import com.miaokatze.gtit.client.gui.NekoWorkbenchStyle;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.client.gui.utility.UtilityControls;
import com.miaokatze.gtit.client.gui.utility.UtilityUiStyle;
import com.miaokatze.gtit.gift.GiftDefinition;
import com.miaokatze.gtit.gift.GiftIconCatalog;
import com.miaokatze.gtit.gift.GiftNbt;
import com.miaokatze.gtit.gift.GiftRegistry;
import com.miaokatze.gtit.gift.GiftService;
import com.miaokatze.gtit.gift.GiftShellCatalog;
import com.miaokatze.gtit.gui.vm.edit.ClearPageButton;
import com.miaokatze.gtit.gui.vm.edit.NekoGhostSlot;
import com.miaokatze.gtit.util.ServerTaskScheduler;
import com.miaokatze.miaoui.core.UiBehaviors;

import codegt.mui2.v7.modules.DomainIconButton.KeyTone;
import codegt.mui2.v7.modules.StatusFooterDock;
import io.netty.buffer.Unpooled;

/** Fixed sync skeleton on both sides; all server mutations enter the existing tick queue. */
final class GiftPanel {

    private GiftPanel() {}

    static ModularPanel build(GuiData data, PanelSyncManager sm, UISettings settings) {
        GiftEditorSession session = new GiftEditorSession(data.getPlayer());
        sm.bindPlayerInventory(data.getPlayer());
        BooleanSyncValue admin = new BooleanSyncValue(session::admin);
        sm.syncValue("gift_admin", admin);
        StringSyncValue message = read(sm, "gift_result", () -> session.message);
        StringSyncValue selectedId = read(sm, "gift_selected_id", () -> session.selectedId);
        StringSyncValue selection = read(sm, "gift_selection", () -> {
            GiftDefinition gift = session.selected();
            return gift == null ? "" : gift.name + "\n" + gift.id + "  r" + gift.revision;
        });
        StringSyncValue trigger = read(sm, "gift_selected_trigger", () -> {
            GiftDefinition gift = session.selected();
            return gift == null ? "" : gift.triggerKey(false);
        });
        StringSyncValue selectedStatus = read(sm, "gift_selected_status", () -> session.status(session.selected()));
        StringSyncValue selectedQuest = read(sm, "gift_selected_quest", () -> {
            GiftDefinition gift = session.selected();
            return gift == null ? "" : gift.questId == null ? "" : gift.questId;
        });
        StringSyncValue rewards = read(sm, "gift_selected_rewards", () -> {
            GiftDefinition gift = session.selected();
            return gift == null ? ""
                : gift.rewards.size() + " / "
                    + gift.randomRewards.size()
                    + " \u00d7 "
                    + gift.randomCount
                    + (gift.ringCount == 0 ? "" : " / " + gift.ringRewards.size() + " × " + gift.ringCount)
                    + "     "
                    + gift.wirelessEU
                    + " EU";
        });
        BooleanSyncValue claimable = new BooleanSyncValue(
            () -> GiftEditorSession.canClaim(session.selected(), session.status(session.selected())));
        sm.syncValue("gift_claimable", claimable);
        PagedWidget.Controller navigation = new PagedWidget.Controller();
        BooleanSyncValue editing = new BooleanSyncValue(() -> session.editing);
        editing.setChangeListener(() -> {
            // Controllers are client widgets: the server only owns the synchronized page state.
            if (sm.isClient() && navigation.isInitialised()) navigation.setPage(editing.getBoolValue() ? 1 : 0);
        });
        sm.syncValue("gift_editing", editing);
        GiftLibraryPanel window = new GiftLibraryPanel();
        BooleanSyncValue close = new BooleanSyncValue(() -> session.closeRequested);
        close.setChangeListener(() -> { if (sm.isClient() && close.getBoolValue()) window.closeApproved(); });
        sm.syncValue("gift_close_approved", close);
        IPanelHandler discard = sm.syncedPanel(
            "gift_discard_confirmation",
            true,
            (child, handler) -> discardConfirmation(child, session, handler));
        InteractionSyncHandler requestClose = new InteractionSyncHandler().setOnMousePressed(mouse -> {
            if (!sm.isClient() && mouse.mouseButton == 0) action(sm, session, false, () -> {
                if (session.editing && session.dirty) {
                    session.leavingWindow = true;
                    open(discard);
                } else session.closeRequested = true;
            });
        });
        sm.syncValue("gift_request_close", requestClose);
        window.requestClose(() -> requestClose.onMousePressed(0));
        IPanelHandler preview = sm.syncedPanel("gift_preview", true, (child, handler) -> preview(child, session));
        IPanelHandler delete = sm.syncedPanel(
            "gift_delete_confirmation",
            true,
            (child, handler) -> deleteConfirmation(child, session, handler));
        IPanelHandler applyDefaults = sm.syncedPanel(
            "gift_default_confirmation",
            true,
            (child, handler) -> defaultConfirmation(child, session, handler));
        sm.addOpenListener(player -> {
            if (!sm.isClient() && session.admin()) {
                session.refresh();
                if ("ASK".equals(session.updatePrompt))
                    action(sm, session, true, () -> { if (session.prepareDefaultUpdate()) open(applyDefaults); });
            }
        });
        window.child(window.place(NekoWorkbenchStyle.section(0, 0, 768, 34), l -> l.rect(0, 0, l.width, 34)));
        window.child(
            IKey.lang("gtit.gift.ui.title")
                .color(NekoVendingTheme.INK)
                .asWidget()
                .pos(16, 10)
                .size(240, 18));
        window.child(window.place(UtilityUiStyle.closeButton(window), l -> l.rect(l.width - 29, 8, 17, 17)));
        ParentWidget<?> panel = new ParentWidget<>().sizeRel(1f);
        ParentWidget<?> library = NekoWorkbenchStyle.section(0, 0, 238, 300)
            .heightRel(1f);
        ParentWidget<?> detail = NekoWorkbenchStyle.section(246, 0, 250, 300)
            .widthRelOffset(1f, -246)
            .heightRel(1f);
        ParentWidget<?> rewardPreview = NekoWorkbenchStyle.section(12, 134, 180, 104)
            .widthRelOffset(1f, -24)
            .setEnabledIf(
                w -> !selection.getStringValue()
                    .isEmpty());
        panel.child(library);
        panel.child(detail);
        detail.child(rewardPreview);
        library.child(
            IKey.lang("gtit.gift.ui.library_heading")
                .color(NekoVendingTheme.GOLD)
                .asWidget()
                .pos(10, 9)
                .size(218, 15));
        for (int i = 0; i < 6; i++) {
            final int row = i;
            StringSyncValue name = read(sm, "gift_row_name_" + i, () -> {
                GiftDefinition gift = session.row(row);
                return gift == null ? "" : gift.name;
            });
            StringSyncValue id = read(sm, "gift_row_id_" + i, () -> {
                GiftDefinition gift = session.row(row);
                return gift == null ? "" : gift.id;
            });
            StringSyncValue status = read(sm, "gift_row_status_" + i, () -> session.status(session.row(row)));
            GenericSyncValue<net.minecraft.item.ItemStack, ?> item = GiftItemSync
                .readOnly(() -> displayItem(session.row(row)));
            sm.syncValue("gift_row_item_" + i, item);
            int y = 32 + i * 40;
            UtilityControls.ActionButton selectionButton = button(
                sm,
                session,
                "gift_select_" + i,
                "",
                7,
                y,
                224,
                false,
                () -> session.select(session.row(row))).height(36)
                    .selected(
                        () -> !id.getStringValue()
                            .isEmpty() && id.getStringValue()
                                .equals(selectedId.getStringValue()))
                    .available(
                        () -> !name.getStringValue()
                            .isEmpty());
            library.child(selectionButton);
            library.child(
                new UtilityControls.DecorativeItem().item(item)
                    .pos(13, y + 8)
                    .size(20)
                    .background(NekoVendingTheme.SLOT));
            library.child(
                new NekoSingleLineTextWidget(IKey.dynamic(() -> title(id, name.getStringValue())))
                    .color(() -> NekoVendingTheme.INK)
                    .shadow(false)
                    .pos(40, y + 5)
                    .size(184, 12)
                    .scale(.9f));
            library.child(
                new NekoSingleLineTextWidget(IKey.dynamic(() -> translatedStatus(status)))
                    .color(() -> NekoVendingTheme.MUTED)
                    .shadow(false)
                    .pos(40, y + 21)
                    .size(184, 10)
                    .scale(.75f));
        }
        library.child(
            button(
                sm,
                session,
                "gift_list_prev",
                "gtit.gift.ui.previous",
                8,
                0,
                65,
                false,
                () -> session.listPage = Math.max(0, session.listPage - 1)).bottom(10)
                    .height(22));
        library.child(button(sm, session, "gift_list_next", "gtit.gift.ui.next", 165, 0, 65, false, () -> {
            session.refresh();
            session.listPage = Math.min(Math.max(0, (session.definitions.size() - 1) / 6), session.listPage + 1);
        }).bottom(10)
            .height(22));
        StringSyncValue listPage = read(sm, "gift_list_page", () -> {
            session.refresh();
            return (session.listPage + 1) + " / " + Math.max(1, (session.definitions.size() + 5) / 6);
        });
        library.child(
            new NekoSingleLineTextWidget(IKey.dynamic(listPage::getStringValue)).left(80)
                .bottom(15)
                .size(78, 12)
                .scale(.85f));
        detail.child(
            IKey.lang("gtit.gift.ui.empty_selection")
                .color(NekoVendingTheme.MUTED)
                .asWidget()
                .pos(12, 46)
                .widthRelOffset(1f, -24)
                .height(36)
                .setEnabledIf(
                    w -> selection.getStringValue()
                        .isEmpty()));
        GenericSyncValue<net.minecraft.item.ItemStack, ?> selectedItem = GiftItemSync
            .readOnly(() -> displayItem(session.selected()));
        sm.syncValue("gift_selected_item", selectedItem);
        detail.child(
            new ItemDisplayWidget().item(selectedItem)
                .pos(12, 12)
                .size(26)
                .background(NekoVendingTheme.SLOT));
        detail.child(
            new NekoSingleLineTextWidget(
                IKey.dynamic(() -> title(selectedId, selectionLine(selection.getStringValue(), 0)))).pos(46, 10)
                    .widthRelOffset(1f, -58)
                    .height(14)
                    .scale(.9f));
        detail.child(
            new NekoSingleLineTextWidget(IKey.dynamic(() -> selectionLine(selection.getStringValue(), 1)))
                .color(NekoVendingTheme.MUTED)
                .pos(46, 27)
                .widthRelOffset(1f, -58)
                .height(12)
                .scale(.75f));
        StringSyncValue selectedShell = read(sm, "gift_selected_shell", () -> {
            GiftDefinition gift = session.selected();
            return gift == null ? "" : GiftShellCatalog.registryName(GiftShellCatalog.effectiveKey(gift));
        });
        detail.child(
            new NekoSingleLineTextWidget(IKey.dynamic(selectedShell::getStringValue)).color(NekoVendingTheme.MUTED)
                .pos(12, 52)
                .widthRelOffset(1f, -24)
                .height(20)
                .scale(.75f));
        detail.child(
            IKey.lang(trigger::getStringValue)
                .asWidget()
                .pos(12, 79)
                .widthRelOffset(1f, -24)
                .height(16)
                .scale(.9f));
        detail.child(
            new NekoSingleLineTextWidget(IKey.dynamic(() -> translatedStatus(selectedStatus)))
                .color(NekoVendingTheme.GREEN)
                .pos(12, 102)
                .widthRelOffset(1f, -24)
                .height(16)
                .scale(.9f));
        detail.child(
            new NekoSingleLineTextWidget(
                IKey.dynamic(
                    () -> selectedQuest.getStringValue()
                        .isEmpty() ? ""
                            : IKey.lang("gtit.gift.ui.quest")
                                .get() + " "
                                + selectedQuest.getStringValue())).pos(12, 117)
                                    .widthRelOffset(1f, -24)
                                    .height(12)
                                    .scale(.85f));
        rewardPreview.child(
            IKey.lang("gtit.gift.ui.reward_summary")
                .asWidget()
                .pos(8, 23)
                .widthRelOffset(1f, -16)
                .height(14)
                .scale(.8f));
        rewardPreview.child(
            new NekoSingleLineTextWidget(IKey.dynamic(rewards::getStringValue)).pos(8, 38)
                .widthRelOffset(1f, -16)
                .height(14)
                .scale(.85f));
        detail.child(button(sm, session, "gift_edit", "gtit.gift.ui.edit", 12, 0, 106, true, () -> {
            if (session.selected() != null) {
                session.select(session.selected());
                session.editing = true;
            }
        }).bottom(45)
            .height(23)
            .available(
                () -> admin.getBoolValue() && !selection.getStringValue()
                    .isEmpty()));
        detail.child(button(sm, session, "gift_new", "gtit.gift.ui.new", 0, 0, 106, true, () -> {
            session.create();
            session.editing = true;
        }).right(12)
            .bottom(45)
            .height(23)
            .available(admin::getBoolValue));
        StringSyncValue defaults = read(sm, "gift_defaults_state", () -> {
            session.refresh();
            return session.defaultsEnabled ? "gtit.gift.ui.defaults_on" : "gtit.gift.ui.defaults_off";
        });
        detail.child(button(sm, session, "gift_defaults_toggle", "", 12, 0, 200, true, () -> {
            GiftRegistry.INSTANCE.setDefaultsEnabled(!session.defaultsEnabled, session.registryRevision);
            session.invalidate();
        }).bottom(12)
            .height(23)
            .widthRelOffset(1f, -24)
            .overlay(IKey.lang(defaults::getStringValue))
            .available(admin::getBoolValue));
        rewardPreview.child(
            IKey.lang("gtit.gift.ui.rewards_heading")
                .color(NekoVendingTheme.GOLD)
                .asWidget()
                .pos(10, 10)
                .size(218, 15));
        for (int i = 0; i < 6; i++) {
            final int row = i;
            GenericSyncValue<net.minecraft.item.ItemStack, ?> item = GiftItemSync.readOnly(() -> {
                com.miaokatze.gtit.config.GiftConfig.ItemEntry entry = previewEntry(session, row);
                return entry == null ? null : entry.toItemStack();
            });
            sm.syncValue("gift_inline_preview_item_" + i, item);
            StringSyncValue description = read(sm, "gift_inline_preview_text_" + i, () -> {
                com.miaokatze.gtit.config.GiftConfig.ItemEntry entry = previewEntry(session, row);
                if (entry == null) return "";
                net.minecraft.item.ItemStack stack = entry.toItemStack();
                return (stack == null ? entry.itemId : stack.getDisplayName()) + " × " + entry.amount;
            });
            int x = 8 + (i % 3) * 151;
            int y = 55 + (i / 3) * 21;
            rewardPreview.child(
                new ItemDisplayWidget().item(item)
                    .pos(x, y)
                    .size(18)
                    .background(NekoVendingTheme.SLOT)
                    .setEnabledIf(w -> item.getValue() != null));
            rewardPreview.child(
                new NekoSingleLineTextWidget(IKey.dynamic(description::getStringValue)).pos(x + 21, y + 3)
                    .size(125, 13)
                    .scale(.8f));
        }
        detail.child(
            new UtilityControls.ActionButton().left(12)
                .bottom(80)
                .size(172, 23)
                .overlay(IKey.lang("gtit.gift.ui.preview"))
                .available(
                    () -> !selection.getStringValue()
                        .isEmpty())
                .onMousePressed(mouse -> {
                    if (mouse != 0) return false;
                    preview.openPanel();
                    return true;
                }));
        detail.child(button(sm, session, "gift_claim", "gtit.gift.ui.claim", 0, 0, 172, false, () -> {
            session.message = GiftService.INSTANCE.claim((EntityPlayerMP) session.player, session.selectedId);
            session.invalidate();
        }).right(12)
            .bottom(80)
            .height(23)
            .tone(KeyTone.PRIMARY)
            .available(claimable::getBoolValue)
            .addTooltipLine(IKey.lang("gtit.gift.ui.claim_hint")));
        window.child(
            new PagedWidget<>().sizeRel(1f)
                .controller(navigation)
                .addPage(window.place(panel, l -> l.rect(12, 47, l.width - 24, l.height - 83)))
                .addPage(window.place(editor(sm, session, discard, delete), l -> l.editor())));
        window.child(
            window.place(
                new StatusFooterDock(GtitUiSkin.SKIN, "gift-receipt")
                    .message(() -> messageText(message.getStringValue()))
                    .addTooltipLine(IKey.dynamic(() -> messageText(message.getStringValue()))),
                l -> l.rect(7, l.height - 26, l.width - 14, 20)));
        window.catalog(() -> editing.getBoolValue() && admin.getBoolValue());
        if (sm.isClient()) NekoWorkbenchStyle.style(window);
        return window;
    }

    private static String title(StringSyncValue id, String name) {
        String key = GiftIconCatalog.defaultLabelKey(id.getStringValue(), name);
        return key == null ? name
            : IKey.lang(key)
                .get();
    }

    private static String selectionLine(String text, int line) {
        int split = text.indexOf('\n');
        if (split < 0) return line == 0 ? text : "";
        return line == 0 ? text.substring(0, split) : text.substring(split + 1);
    }

    private static net.minecraft.item.ItemStack displayItem(GiftDefinition gift) {
        return gift == null ? null
            : gift.icon == null ? GiftShellCatalog.stack(GiftShellCatalog.effectiveKey(gift)) : gift.icon.toItemStack();
    }

    private static void open(IPanelHandler panel) {
        panel.openPanel();
        // A server-initiated open requires an explicit SYNC_OPEN in MUI2 2.3.92.
        ((PanelSyncHandler) panel).syncToClient(PanelSyncHandler.SYNC_OPEN);
    }

    private static ParentWidget<?> editor(PanelSyncManager sm, GiftEditorSession session, IPanelHandler discard,
        IPanelHandler delete) {
        ParentWidget<?> panel = new ParentWidget<>().sizeRel(1f)
            .background(NekoVendingTheme.PANEL)
            .excludeAreaInRecipeViewer();
        panel.child(button(sm, session, "gift_back", "gtit.gift.ui.back", 0, 8, 100, true, () -> {
            if (session.dirty) {
                session.leavingWindow = false;
                open(discard);
            } else session.editing = false;
        }).right(12)
            .height(22));
        panel.child(
            IKey.lang("gtit.gift.ui.editor")
                .asWidget()
                .pos(12, 12)
                .widthRelOffset(1f, -136)
                .height(16));
        BooleanSyncValue dirty = new BooleanSyncValue(() -> session.dirty);
        sm.syncValue("gift_draft_dirty", dirty);
        panel.child(
            IKey.lang(() -> dirty.getBoolValue() ? "gtit.gift.ui.unsaved" : "gtit.gift.ui.draft_hint")
                .color(NekoVendingTheme.MUTED)
                .asWidget()
                .left(12)
                .bottom(50)
                .size(270, 23)
                .scale(.8f));
        PagedWidget.Controller pages = new PagedWidget.Controller();
        LongSyncValue generation = new LongSyncValue(() -> session.editGeneration);
        sm.syncValue("gift_edit_generation", generation);
        sm.registerSyncedAction("gift_clear_pool", false, true, packet -> {
            if (packet.readableBytes() != 1 + Long.BYTES) return;
            int pool = packet.readUnsignedByte();
            long expected = packet.readLong();
            action(sm, session, true, () -> session.clearPool(pool, expected));
        });
        String[] titles = { "general", "required", "random", "rings" };
        for (int i = 0; i < titles.length; i++) panel.child(
            new UtilityControls.Page(i, pages).leftRel((float) i / titles.length, 12, 0f)
                .top(34)
                .widthRelOffset(1f / titles.length, -16)
                .height(24)
                .overlay(IKey.lang("gtit.gift.ui." + titles[i])));
        panel.child(
            new PagedWidget<>().pos(12, 64)
                .widthRelOffset(1f, -24)
                .heightRelOffset(1f, -150)
                .controller(pages)
                .addPage(general(sm, session))
                .addPage(items(sm, session, 0, generation))
                .addPage(items(sm, session, 1, generation))
                .addPage(items(sm, session, 2, generation)));
        panel.child(
            SlotGroupWidget.playerInventory(false)
                .right(12)
                .bottom(12));
        panel.child(
            button(sm, session, "gift_save", "gtit.gift.ui.save", 12, 0, 126, true, session::save).bottom(12)
                .height(25)
                .selected(() -> true));
        BooleanSyncValue creating = new BooleanSyncValue(() -> session.creating);
        sm.syncValue("gift_draft_creating", creating);
        panel.child(button(sm, session, "gift_request_delete", "gtit.gift.ui.delete", 146, 0, 126, true, () -> {
            session.prepareDelete();
            open(delete);
        }).bottom(12)
            .height(25)
            .available(() -> !creating.getBoolValue()));
        return panel;
    }

    private static ModularPanel discardConfirmation(PanelSyncManager sm, GiftEditorSession session,
        IPanelHandler handler) {
        ModularPanel dialog = new Dialog<>("gift_discard_confirmation", null).setDisablePanelsBelow(true)
            .setCloseOnOutOfBoundsClick(false)
            .size(304, 88)
            .background(GtitUiSkin.PANEL);
        dialog.child(
            IKey.lang("gtit.gift.ui.unsaved")
                .asWidget()
                .pos(10, 10)
                .size(280, 14));
        dialog.child(
            IKey.lang("gtit.gift.ui.discard_hint")
                .asWidget()
                .pos(10, 29)
                .size(282, 27)
                .scale(0.8f));
        dialog.child(
            new UtilityControls.ActionButton().pos(10, 63)
                .size(136, 18)
                .overlay(IKey.lang("gtit.gift.ui.continue_editing"))
                .onMousePressed(mouse -> {
                    if (mouse != 0) return false;
                    handler.closePanel();
                    return true;
                }));
        dialog.child(button(sm, session, "gift_discard", "gtit.gift.ui.discard", 158, 63, 136, false, () -> {
            boolean closeWindow = session.leavingWindow;
            session.discard();
            handler.closePanel();
            if (closeWindow) session.closeRequested = true;
        }).tone(KeyTone.DESTRUCTIVE));
        if (sm.isClient()) NekoWorkbenchStyle.style(dialog);
        return dialog;
    }

    private static ModularPanel defaultConfirmation(PanelSyncManager sm, GiftEditorSession session,
        IPanelHandler handler) {
        ModularPanel dialog = new Dialog<>("gift_default_confirmation", null).setDisablePanelsBelow(true)
            .setCloseOnOutOfBoundsClick(false)
            .size(230, 55)
            .background(GtitUiSkin.PANEL);
        dialog.child(
            IKey.lang("gtit.gift.ui.apply_confirm")
                .asWidget()
                .pos(10, 8)
                .size(210, 14));
        dialog.child(button(sm, session, "gift_default_skip", "gtit.gift.ui.skip", 10, 29, 100, true, () -> {
            try {
                session.resolveDefaultUpdate(false);
            } finally {
                handler.closePanel();
            }
        }));
        dialog.child(button(sm, session, "gift_apply_confirmed", "gtit.gift.ui.apply", 120, 29, 100, true, () -> {
            try {
                session.resolveDefaultUpdate(true);
            } finally {
                handler.closePanel();
            }
        }).tone(KeyTone.PRIMARY));
        if (sm.isClient()) NekoWorkbenchStyle.style(dialog);
        return dialog;
    }

    private static ModularPanel deleteConfirmation(PanelSyncManager sm, GiftEditorSession session,
        IPanelHandler handler) {
        ModularPanel dialog = new Dialog<>("gift_delete_confirmation", null).setDisablePanelsBelow(true)
            .setCloseOnOutOfBoundsClick(false)
            .size(304, 123)
            .background(GtitUiSkin.PANEL);
        StringSyncValue target = read(
            sm,
            "gift_delete_target",
            () -> session.deleteTargetName + " [" + session.deleteTargetId + "]");
        dialog.child(
            IKey.lang("gtit.gift.ui.delete_confirm")
                .color(NekoVendingTheme.INK)
                .asWidget()
                .pos(12, 12)
                .size(252, 14));
        dialog.child(
            new NekoSingleLineTextWidget(IKey.dynamic(target::getStringValue)).color(NekoVendingTheme.GOLD)
                .pos(12, 30)
                .size(262, 24)
                .scale(0.8f));
        dialog.child(
            IKey.lang("gtit.gift.ui.delete_hint")
                .color(NekoVendingTheme.MUTED)
                .asWidget()
                .pos(12, 52)
                .size(280, 29)
                .scale(0.8f));
        StringSyncValue message = read(sm, "gift_delete_result", () -> session.message);
        dialog.child(
            new NekoSingleLineTextWidget(IKey.dynamic(() -> messageText(message.getStringValue()))).pos(12, 82)
                .size(262, 12)
                .scale(0.65f));
        dialog.child(button(sm, session, "gift_delete", "gtit.gift.ui.delete", 155, 98, 137, true, () -> {
            session.confirmDelete();
            handler.closePanel();
        }).tone(KeyTone.DESTRUCTIVE));
        dialog.child(
            new UtilityControls.ActionButton().pos(12, 98)
                .size(137, 18)
                .overlay(IKey.lang("gtit.gift.ui.cancel"))
                .onMousePressed(mouse -> {
                    if (mouse != 0) return false;
                    dialog.closeIfOpen();
                    return true;
                }));
        dialog.child(
            UtilityUiStyle.closeButton(dialog)
                .right(6)
                .top(6));
        if (sm.isClient()) NekoWorkbenchStyle.style(dialog);
        return dialog;
    }

    private static ModularPanel preview(PanelSyncManager sm, GiftEditorSession session) {
        ModularPanel dialog = new Dialog<>("gift_preview", null).setDisablePanelsBelow(true)
            .setCloseOnOutOfBoundsClick(false)
            .size(352, 226)
            .background(GtitUiSkin.PANEL)
            .disableThemeBackground(true);
        ParentWidget<?> panel = new ParentWidget<>().size(352, 226);
        Flow required = rewardColumn(sm, session, panel, false, 7);
        Flow random = rewardColumn(sm, session, panel, true, 179);
        panel.child(
            IKey.lang("gtit.gift.ui.preview")
                .asWidget()
                .pos(12, 11));
        for (int i = 0; i < 8; i++) {
            final int row = i;
            GenericSyncValue<net.minecraft.item.ItemStack, ?> item = GiftItemSync.readOnly(() -> {
                com.miaokatze.gtit.config.GiftConfig.ItemEntry entry = previewEntry(session, row);
                return entry == null ? null : entry.toItemStack();
            });
            sm.syncValue("gift_preview_item_" + i, item);
            StringSyncValue label = read(sm, "gift_preview_label_" + i, () -> {
                com.miaokatze.gtit.config.GiftConfig.ItemEntry entry = previewEntry(session, row);
                return entry == null ? "" : entry.itemId + " × " + entry.amount;
            });
            StringSyncValue category = read(sm, "gift_preview_category_" + i, () -> {
                GiftDefinition gift = session.selected();
                if (gift == null || previewEntry(session, row) == null) return "";
                return session.previewPage * 8 + row < gift.rewards.size() ? "gtit.gift.ui.required"
                    : "gtit.gift.ui.random";
            });
            required.child(rewardRow(item, label, category, "gtit.gift.ui.required"));
            random.child(rewardRow(item, label, category, "gtit.gift.ui.random"));
        }
        panel.child(
            button(
                sm,
                session,
                "gift_preview_prev",
                "gtit.gift.ui.previous",
                12,
                204,
                99,
                false,
                () -> session.previewPage = Math.max(0, session.previewPage - 1)));
        panel.child(button(sm, session, "gift_preview_next", "gtit.gift.ui.next", 246, 204, 99, false, () -> {
            GiftDefinition gift = session.selected();
            if (gift != null) session.previewPage = Math.min(
                Math.max(0, (gift.rewards.size() + gift.randomRewards.size() + gift.ringRewards.size() - 1) / 8),
                session.previewPage + 1);
        }));
        StringSyncValue page = read(sm, "gift_preview_page", () -> {
            GiftDefinition gift = session.selected();
            int count = gift == null ? 0 : gift.rewards.size() + gift.randomRewards.size() + gift.ringRewards.size();
            return (session.previewPage + 1) + " / " + Math.max(1, (count + 7) / 8);
        });
        panel.child(
            new NekoSingleLineTextWidget(IKey.dynamic(page::getStringValue)).pos(146, 208)
                .size(64, 10)
                .scale(0.8f));
        dialog.child(panel);
        dialog.child(
            UtilityUiStyle.closeButton(dialog)
                .right(7)
                .top(6));
        if (sm.isClient()) NekoWorkbenchStyle.style(dialog);
        return UiBehaviors.fitInsideViewport(dialog, 3);
    }

    private static Flow rewardColumn(PanelSyncManager sm, GiftEditorSession session, ParentWidget<?> panel,
        boolean random, int x) {
        String kind = random ? "random" : "required";
        String key = "gtit.gift.ui." + kind;
        IntSyncValue total = new IntSyncValue(() -> {
            GiftDefinition gift = session.selected();
            return gift == null ? 0
                : (random ? gift.randomRewards.size() + gift.ringRewards.size() : gift.rewards.size());
        });
        sm.syncValue("gift_preview_" + kind + "_count", total);
        ParentWidget<?> card = UtilityUiStyle.section(x, 27, 166, 170);
        card.child(
            IKey.dynamic(
                () -> IKey.lang(key)
                    .get() + " · "
                    + total.getIntValue())
                .asWidget()
                .name("gift-preview-" + kind + "-total")
                .pos(5, 3)
                .size(156, 11));
        Flow rows = Flow.column()
            .pos(4, 15)
            .size(158, 152)
            .collapseDisabledChild(true);
        card.child(rows);
        panel.child(card);
        return rows;
    }

    private static ParentWidget<?> rewardRow(GenericSyncValue<net.minecraft.item.ItemStack, ?> item,
        StringSyncValue label, StringSyncValue category, String key) {
        return new ParentWidget<>().size(158, 19)
            .setEnabledIf(w -> key.equals(category.getStringValue()))
            .child(
                new ItemDisplayWidget()
                    .item(new ObjectValue.Dynamic<>(net.minecraft.item.ItemStack.class, item::getValue, ignored -> {}))
                    .displayAmount(false)
                    .size(17)
                    .pos(0, 1)
                    .background(NekoVendingTheme.SLOT)
                    .tooltipBuilder(t -> {
                        net.minecraft.item.ItemStack stack = item.getValue();
                        if (stack != null) {
                            t.addLine(stack.getDisplayName());
                            if (stack.hasTagCompound()) t.addLine("NBT: " + stack.getTagCompound());
                        }
                    })
                    .tooltipAutoUpdate(true))
            .child(new NekoSingleLineTextWidget(IKey.dynamic(() -> {
                net.minecraft.item.ItemStack stack = item.getValue();
                String fallback = label.getStringValue();
                int amount = fallback.lastIndexOf(" × ");
                return stack != null && amount >= 0 ? stack.getDisplayName() + fallback.substring(amount) : fallback;
            })).pos(21, 4)
                .size(134, 12)
                .scale(.85f));
    }

    private static com.miaokatze.gtit.config.GiftConfig.ItemEntry previewEntry(GiftEditorSession session, int row) {
        GiftDefinition gift = session.selected();
        if (gift == null) return null;
        int index = session.previewPage * 8 + row;
        if (index < gift.rewards.size()) return gift.rewards.get(index);
        index -= gift.rewards.size();
        if (index < gift.randomRewards.size()) return gift.randomRewards.get(index);
        index -= gift.randomRewards.size();
        return index < gift.ringRewards.size() ? gift.ringRewards.get(index) : null;
    }

    private static ParentWidget<?> general(PanelSyncManager sm, GiftEditorSession session) {
        ParentWidget<?> root = new ParentWidget<>().sizeRel(1f);
        field(
            root,
            sm,
            session,
            "gift_id",
            "gtit.gift.ui.id",
            0,
            () -> session.draft.id,
            value -> { if (session.creating) session.draft.id = value; },
            64);
        field(
            root,
            sm,
            session,
            "gift_name",
            "gtit.gift.ui.name",
            23,
            () -> session.draft.name,
            value -> session.draft.name = value,
            128);
        field(
            root,
            sm,
            session,
            "gift_quest",
            "gtit.gift.ui.quest",
            46,
            () -> session.draft.questId,
            value -> session.draft.questId = value,
            128).hintText("UUID / Base64URL")
                .tooltipBuilder(
                    t -> NekoVendingTheme.tooltip(t)
                        .addLine(IKey.lang("gtit.bq.quest_id.input_hint")));
        field(
            root,
            sm,
            session,
            "gift_eu",
            "gtit.gift.ui.eu",
            69,
            () -> session.draft.wirelessEU,
            value -> session.draft.wirelessEU = value,
            128);
        field(
            root,
            sm,
            session,
            "gift_random_count",
            "gtit.gift.ui.random_count",
            92,
            () -> Integer.toString(session.draft.randomCount),
            value -> {
                int count = Integer.parseInt(value);
                if (count < 0 || count > 128) throw new IllegalArgumentException("Random count must be 0..128");
                session.draft.randomCount = count;
            },
            3);
        root.child(button(sm, session, "gift_trigger", "", 0, 116, 218, true, () -> {
            GiftDefinition.Trigger[] values = GiftDefinition.Trigger.values();
            session.draft.trigger = values[(session.draft.trigger.ordinal() + 1) % values.length];
            session.dirty = true;
        }).widthRelOffset(.5f, -10)
            .height(20)
            .overlay(
                IKey.lang(read(sm, "gift_trigger_text", () -> session.draft.triggerKey(true))::getStringValue)
                    .scale(.9f)));
        root.child(button(sm, session, "gift_policy", "", 0, 139, 218, true, () -> {
            session.draft.updatePolicy = session.draft.updatePolicy == GiftDefinition.UpdatePolicy.FORCED
                ? GiftDefinition.UpdatePolicy.RECOMMENDED
                : GiftDefinition.UpdatePolicy.FORCED;
            session.dirty = true;
        }).widthRelOffset(.5f, -10)
            .height(20)
            .overlay(
                IKey.lang(
                    read(
                        sm,
                        "gift_policy_text",
                        () -> "gtit.gift.policy." + session.draft.updatePolicy.name())::getStringValue)
                    .scale(.9f)));
        // One anchor for the entire right column. Relative offsets on each child would also subtract
        // a fraction of that child's width and move the grid over the input fields.
        ParentWidget<?> shells = new ParentWidget<>().leftRel(.75f, 4, .5f)
            .top(0)
            .size(216, 160);
        root.child(shells);
        shells.child(button(sm, session, "gift_enabled", "", 96, 0, 88, true, () -> {
            session.draft.enabled = !session.draft.enabled;
            session.dirty = true;
        }).overlay(
            IKey.lang(
                read(
                    sm,
                    "gift_enabled_text",
                    () -> session.draft.enabled ? "gtit.gift.ui.enabled" : "gtit.gift.ui.disabled")::getStringValue)));
        shells.child(
            IKey.lang("gtit.gift.ui.shell")
                .asWidget()
                .pos(0, 0)
                .size(90, 18)
                .scale(.85f));
        StringSyncValue boundShell = read(sm, "gift_bound_shell_key", session::shellKey);
        GenericSyncValue<net.minecraft.item.ItemStack, ?> shellItem = GiftItemSync.readOnly(session::shellStack);
        sm.syncValue("gift_bound_shell_item", shellItem);
        shells.child(
            new ItemDisplayWidget().item(shellItem)
                .right(2)
                .top(0)
                .size(18)
                .background(NekoVendingTheme.SLOT)
                .addTooltipLine(IKey.lang("gtit.gift.ui.shell_hint")));
        String[] icons = GiftIconCatalog.keys();
        // Keep stable server IDs for every carrier. Only the grid scrolls, never the separate list-icon slot.
        ListWidget<IWidget, ?> carriers = new ListWidget<>().pos(0, 24)
            .size(216, 100)
            .name("gift-shell-grid");
        for (int start = 0; start < icons.length; start += 8) {
            ParentWidget<?> row = new ParentWidget<>().size(206, 25);
            for (int i = start; i < Math.min(start + 8, icons.length); i++) {
                final String icon = icons[i];
                int x = (i - start) * 26;
                row.child(
                    button(sm, session, "gift_icon_" + i, "", x, 0, 24, true, () -> session.bindShell(icon))
                        .name("gift-shell-" + icon)
                        .height(22)
                        .selected(() -> icon.equals(boundShell.getStringValue()))
                        .tooltipBuilder(t -> {
                            t.addLine(IKey.lang(GiftIconCatalog.labelKey(icon)));
                            t.addLine(GiftShellCatalog.registryName(icon));
                            t.addLine(IKey.lang("gtit.gift.ui.shell_hint"));
                        }));
                GenericSyncValue<net.minecraft.item.ItemStack, ?> carrier = GiftItemSync
                    .readOnly(() -> GiftShellCatalog.stack(icon));
                sm.syncValue("gift_shell_choice_item_" + i, carrier);
                row.child(
                    new UtilityControls.DecorativeItem().item(carrier)
                        .pos(x + 3, 2)
                        .size(18)
                        .background(com.cleanroommc.modularui.api.drawable.IDrawable.EMPTY));
            }
            carriers.child(row);
        }
        shells.child(carriers);
        shells.child(
            IKey.lang("gtit.gift.ui.list_icon")
                .asWidget()
                .pos(0, 139)
                .size(78, 18)
                .scale(.85f));
        shells.child(
            ghost(sm, session, 0).pos(82, 139)
                .addTooltipLine(IKey.lang("gtit.gift.ui.icon_hint")));
        shells.child(
            button(
                sm,
                session,
                "gift_reset_icon",
                "gtit.gift.ui.reset_icon",
                108,
                139,
                108,
                true,
                () -> session.clear(0)));
        return root;
    }

    private static ParentWidget<?> items(PanelSyncManager sm, GiftEditorSession session, int pool,
        LongSyncValue generation) {
        boolean rings = pool == 2;
        boolean random = pool == 1;
        String prefix = rings ? "gift_ring" : random ? "gift_random" : "gift_required";
        ParentWidget<?> root = new ParentWidget<>().sizeRel(1f);
        IKey tab = IKey.lang("gtit.gift.ui." + (rings ? "rings" : random ? "random" : "required"));
        IKey scope = IKey.lang(pool == 0 ? "gtit.gift.ui.clear_pool" : "gtit.gift.ui.clear_draw_pool", tab);
        root.child(
            ClearPageButton.draft(
                prefix + "_clear_pool",
                scope::get,
                generation::getLongValue,
                () -> sm.callSyncedAction("gift_clear_pool", packet -> {
                    packet.writeByte(pool);
                    packet.writeLong(generation.getLongValue());
                }))
                .left(92)
                .bottom(5)
                .size(78, 18));
        if (rings) {
            StringSyncValue count = write(
                sm,
                session,
                "gift_ring_count",
                () -> Integer.toString(session.draft.ringCount),
                value -> {
                    int n = Integer.parseInt(value);
                    if (n < 0 || n > 128) throw new IllegalArgumentException("Invalid ring count");
                    session.draft.ringCount = n;
                },
                3);
            root.child(
                new UtilityControls.Field().pos(0, 0)
                    .size(42, 14)
                    .value(count)
                    .setMaxLength(3)
                    .background(NekoVendingTheme.INPUT));
            root.child(
                IKey.lang("gtit.gift.ui.ring_count")
                    .asWidget()
                    .pos(46, 2)
                    .scale(.75f));
        } else root.child(
            IKey.lang("gtit.gift.ui.ghost_hint")
                .asWidget()
                .pos(0, 0)
                .scale(0.75f));
        for (int row = 0; row < GiftEditorSession.PAGE_SIZE; row++) {
            final int slot = 1 + row + pool * GiftEditorSession.PAGE_SIZE;
            int y = 16 + row * 29;
            root.child(
                ghost(sm, session, slot).left(0)
                    .topRelOffset(row * .19f, 16));
            StringSyncValue amount = write(
                sm,
                session,
                prefix + "_amount_" + row,
                () -> session.amount(slot),
                value -> session.amount(slot, value),
                4);
            root.child(
                new UtilityControls.Field().left(24)
                    .topRelOffset(row * .19f, 16)
                    .size(49, 18)
                    .value(amount)
                    .setMaxLength(4)
                    .background(NekoVendingTheme.INPUT)
                    .addTooltipLine(IKey.lang("gtit.gift.ui.amount")));
            StringSyncValue nbt = write(
                sm,
                session,
                prefix + "_nbt_" + row,
                () -> session.nbt(slot),
                value -> session.nbt(slot, value),
                16384);
            root.child(
                new UtilityControls.Field().left(79)
                    .topRelOffset(row * .19f, 16)
                    .widthRelOffset(1f, -104)
                    .height(18)
                    .value(nbt)
                    .setMaxLength(16384)
                    .background(NekoVendingTheme.INPUT)
                    .addTooltipLine(IKey.lang("gtit.gift.ui.nbt")));
            root.child(
                button(sm, session, prefix + "_clear_" + row, "", 434, y, 22, true, () -> session.clear(slot)).right(0)
                    .topRelOffset(row * .19f, 16)
                    .overlay(IKey.str("×")));
            StringSyncValue description = read(
                sm,
                prefix + "_item_description_" + row,
                () -> session.itemDescription(slot));
            root.child(
                new NekoSingleLineTextWidget(IKey.dynamic(description::getStringValue)).left(24)
                    .topRelOffset(row * .19f, 35)
                    .widthRelOffset(1f, -24)
                    .height(9)
                    .scale(0.6f));
        }
        root.child(button(sm, session, prefix + "_prev", "gtit.gift.ui.previous", 0, 140, 83, true, () -> {
            session.editGeneration++;
            if (rings) session.ringPage = Math.max(0, session.ringPage - 1);
            else if (random) session.randomPage = Math.max(0, session.randomPage - 1);
            else session.requiredPage = Math.max(0, session.requiredPage - 1);
        }).bottom(5));
        StringSyncValue page = read(
            sm,
            prefix + "_page",
            () -> Integer.toString(1 + (rings ? session.ringPage : random ? session.randomPage : session.requiredPage))
                + "/32");
        root.child(
            new NekoSingleLineTextWidget(IKey.dynamic(page::getStringValue)).leftRel(.5f)
                .bottom(10)
                .size(60, 12));
        root.child(button(sm, session, prefix + "_next", "gtit.gift.ui.next", 373, 140, 83, true, () -> {
            session.editGeneration++;
            if (rings) session.ringPage = Math.min(31, session.ringPage + 1);
            else if (random) session.randomPage = Math.min(31, session.randomPage + 1);
            else session.requiredPage = Math.min(31, session.requiredPage + 1);
        }).right(0)
            .bottom(5));
        return root;
    }

    private static PhantomItemSlot ghost(PanelSyncManager sm, GiftEditorSession session, int slot) {
        GiftGhostSlotSync handler = new GiftGhostSlotSync(new ModularSlot(session.visibleItems, slot) {

            @Override
            public boolean isItemValid(net.minecraft.item.ItemStack stack) {
                // The base probe temporarily clears/restores the slot, which mutates our draft.
                return stack != null && (sm.isClient() || session.admin());
            }
        }.ignoreMaxStackSize(true)) {

            @Override
            public void readOnServer(int id, PacketBuffer buffer) throws IOException {
                if (buffer.readableBytes() > GiftNbt.MAX_BYTES + 32) {
                    action(
                        sm,
                        session,
                        true,
                        () -> { throw new IllegalArgumentException("Oversized ghost item; original retained"); });
                    return;
                }
                byte[] payload = new byte[buffer.readableBytes()];
                buffer.readBytes(payload);
                final long generation = session.editGeneration;
                final int targetSlot = session.mapped(slot);
                action(sm, session, true, () -> {
                    if (generation != session.editGeneration || targetSlot != session.mapped(slot)) {
                        throw new IllegalStateException("Editor page changed; retry the item operation");
                    }
                    PacketBuffer copy = new PacketBuffer(Unpooled.wrappedBuffer(payload));
                    try {
                        if (id == REJECT_ITEM)
                            throw new IllegalArgumentException("Invalid or oversized item NBT; original retained");
                        super.readOnServer(id, copy);
                    } catch (IOException e) {
                        throw new IllegalArgumentException("Invalid ghost item payload", e);
                    } finally {
                        copy.release();
                    }
                });
            }
        };
        sm.syncValue("gift_ghost_" + slot, handler);
        PhantomItemSlot widget = new NekoGhostSlot() {

            @Override
            public boolean handleDragAndDrop(net.minecraft.item.ItemStack stack, int button) {
                try {
                    GiftNbt.encode(stack.getTagCompound());
                    if (stack.stackSize < 1 || stack.stackSize > 4096)
                        throw new IllegalArgumentException("Invalid item count");
                } catch (IllegalArgumentException e) {
                    handler.syncToServer(GiftGhostSlotSync.REJECT_ITEM);
                    return false;
                }
                return super.handleDragAndDrop(stack, button);
            }
        }.syncHandler(handler);
        widget.background(NekoVendingTheme.SLOT);
        return widget;
    }

    private static String translatedStatus(StringSyncValue status) {
        String value = status.getStringValue();
        return value.isEmpty() ? ""
            : IKey.lang("gtit.gift.status." + value)
                .get();
    }

    private static String messageText(String message) {
        if (message.isEmpty()) return IKey.lang("gtit.gift.ui.ready")
            .get();
        if (message.startsWith("gtit.")) return IKey.lang(message)
            .get();
        if ("issued".equals(message)) return IKey.lang("gtit.gift.status.ISSUED")
            .get();
        if ("pending".equals(message)) return IKey.lang("gtit.gift.status.PENDING")
            .get();
        return message;
    }

    private static StringSyncValue read(PanelSyncManager sm, String key, Supplier<String> getter) {
        StringSyncValue value = new StringSyncValue(() -> {
            String text = getter.get();
            return text == null ? "" : text;
        });
        sm.syncValue(key, value);
        return value;
    }

    private static StringSyncValue write(PanelSyncManager sm, GiftEditorSession session, String key,
        Supplier<String> getter, Consumer<String> setter, int limit) {
        StringSyncValue value = new GiftTextSync(() -> {
            String text = getter.get();
            return text == null ? "" : text;
        }, text -> {
            if (sm.isClient()) return;
            final long generation = session.editGeneration;
            action(sm, session, true, () -> {
                if (generation != session.editGeneration) {
                    throw new IllegalStateException("Editor page changed; retry the edit");
                }
                if (text == null || text.length() > limit) throw new IllegalArgumentException("Input is too long");
                setter.accept(text);
                session.dirty = true;
            });
        }, limit) {

            @Override
            public void readOnServer(int id, PacketBuffer buffer) throws IOException {
                try {
                    super.readOnServer(id, buffer);
                } catch (IOException | RuntimeException e) {
                    action(
                        sm,
                        session,
                        true,
                        () -> { throw new IllegalArgumentException("Invalid or oversized input; original retained"); });
                }
            }
        }.allowC2S();
        sm.syncValue(key, value);
        return value;
    }

    private static UtilityControls.Field field(ParentWidget<?> root, PanelSyncManager sm, GiftEditorSession session,
        String key, String label, int y, Supplier<String> getter, Consumer<String> setter, int limit) {
        root.child(
            IKey.lang(label)
                .asWidget()
                .pos(0, y + 5)
                .scale(0.8f)
                .size(64, 12));
        UtilityControls.Field input = new UtilityControls.Field();
        root.child(
            input.pos(68, y)
                .widthRelOffset(.5f, -78)
                .height(18)
                .value(write(sm, session, key, getter, setter, limit))
                .setMaxLength(limit)
                .background(NekoVendingTheme.INPUT));
        if ("gift_id".equals(key)) {
            BooleanSyncValue editable = new BooleanSyncValue(() -> session.creating);
            sm.syncValue("gift_id_editable", editable);
            input.setEnabledIf(w -> editable.getBoolValue());
            StringSyncValue savedId = read(sm, "gift_id_read_only", () -> session.draft.id);
            root.child(
                new NekoSingleLineTextWidget(IKey.dynamic(savedId::getStringValue)).pos(72, y + 4)
                    .widthRelOffset(.5f, -86)
                    .height(12)
                    .scale(0.8f)
                    .setEnabledIf(w -> !editable.getBoolValue()));
        }
        return input;
    }

    private static UtilityControls.ActionButton button(PanelSyncManager sm, GiftEditorSession session, String key,
        String label, int x, int y, int width, boolean admin, Runnable task) {
        InteractionSyncHandler handler = new InteractionSyncHandler().setOnMousePressed(mouse -> {
            if (!sm.isClient() && mouse.mouseButton == 0) {
                final long generation = session.editGeneration;
                action(sm, session, admin, () -> {
                    if (admin && generation != session.editGeneration) {
                        throw new IllegalStateException("Editor page changed; retry the action");
                    }
                    task.run();
                });
            }
        });
        sm.syncValue(key, handler);
        return new UtilityControls.ActionButton().pos(x, y)
            .size(width, 18)
            .overlay(label.isEmpty() ? IKey.str("") : IKey.lang(label))
            .syncHandler(handler);
    }

    private static void action(PanelSyncManager sm, GiftEditorSession session, boolean admin, Runnable task) {
        if (!(session.player instanceof EntityPlayerMP)) return;
        EntityPlayerMP player = (EntityPlayerMP) session.player;
        final net.minecraft.inventory.Container container = player.openContainer;
        final int windowId = container.windowId;
        ServerTaskScheduler.trySchedulePlayerRequest(player, () -> {
            net.minecraft.server.MinecraftServer server = net.minecraft.server.MinecraftServer.getServer();
            if (server == null || server.getConfigurationManager() == null
                || server.getConfigurationManager()
                    .func_152612_a(player.getCommandSenderName()) != player
                || player.isDead
                || player.playerNetServerHandler == null
                || player.openContainer != container
                || container.windowId != windowId
                || container != sm.getContainer()) return;
            try {
                if (admin) session.requireAdmin();
                session.message = "";
                task.run();
                if (session.message.isEmpty()) session.message = "gtit.gift.ui.done";
            } catch (RuntimeException e) {
                session.message = e.getMessage() == null ? e.getClass()
                    .getSimpleName() : e.getMessage();
            }
        });
    }
}
