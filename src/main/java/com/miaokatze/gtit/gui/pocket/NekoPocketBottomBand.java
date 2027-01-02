// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.SlotGroupWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeType;
import com.miaokatze.gtit.common.items.pocket.PocketUpgrades;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoDraw;
import com.miaokatze.miaoui.widget.MiaoSlots;

import codegt.mui2.v7.modules.V8ControlSurfaces.Surface;

public final class NekoPocketBottomBand {

    public static final int SLOTS_Y = 16;
    public static final int HOTBAR_Y = SLOTS_Y + 3 * NekoPocketPanel.GRID + 4;
    public static final int HEIGHT = HOTBAR_Y + NekoPocketPanel.GRID;
    public static final int TOOLTIP_ROWS = 10;
    public static final int PERSISTENT_ROWS = 1;

    private static final int LEFT = NekoPocketLeftColumn.X;
    private static final int CENTER = NekoPocketStorageColumn.X;
    private static final int RIGHT = NekoPocketEssenceColumn.X;
    private static final int CHANNEL_WIDTH = NekoPocketLeftColumn.WIDTH;

    private NekoPocketBottomBand() {}

    static ParentWidget<?> build(NekoPocketPanel ui, int rows) {
        return new ParentWidget<>().pos(0, NekoPocketStorageColumn.Y + rows * NekoPocketPanel.GRID)
            .size(NekoPocketPanel.WIDTH, HEIGHT)
            .name("pocket_bottom")
            .child(NekoPocketEssenceColumn.distillery(ui))
            .child(heading("gtit.pocket.bar.inventory", CENTER, 2, 86))
            .child(
                SlotGroupWidget.playerInventory(false)
                    .pos(CENTER, SLOTS_Y))
            .child(channel(ui))
            .child(heading("gtit.pocket.bar.upgrades", RIGHT, HOTBAR_Y - 16, 90))
            .child(upgrades(ui))
            .child(
                new Widget<>().pos(RIGHT + 95, HOTBAR_Y + 2)
                    .size(14, 14)
                    .background(
                        (ctx, x, y, w, h, theme) -> MiaoDraw.drawTintedIcon(ctx, "paw", x, y, 14, 0xffa43f1b, theme)))
            .excludeAreaInRecipeViewer();
    }

    static IWidget heading(String key, int x, int y, int width) {
        return IKey.lang(key)
            .asWidget()
            .pos(x, y)
            .size(width, 12)
            .alignment(Alignment.CenterLeft)
            .color(0xff512e22)
            .shadow(false);
    }

    private static ParentWidget<?> channel(NekoPocketPanel ui) {
        ItemSlot cell = new ItemSlot().slot(
            ui.slots()
                .bind(ui.inventory()))
            .name("bind_0")
            .tooltip(tooltip -> tooltip.addLine(IKey.lang("gtit.pocket.bind.slot_hint")));
        MiaoSlots.skinItemSlot(GtitUiSkin.SKIN, cell);
        SlotGroupWidget slot = new SlotGroupWidget().slotGroup(PocketSlots.GROUP_BIND)
            .pos(0, SLOTS_Y)
            .size(18, 18)
            .child(cell.pos(0, 0));
        slot.setSlotsSynced(PocketSlots.SYNC_BIND);
        return new ParentWidget<>().name("pocket_bind_block")
            .pos(LEFT, 0)
            .size(CHANNEL_WIDTH, HEIGHT)
            .child(heading("gtit.pocket.bar.channel", 0, 2, CHANNEL_WIDTH))
            .child(slot)
            .child(
                new MiaoButton(GtitUiSkin.SKIN).label(() -> StatCollector.translateToLocal("gtit.pocket.bind.button"))
                    .pos(21, SLOTS_Y)
                    .size(44, 18)
                    .name("pocket_bind_button")
                    .tooltip(tooltip -> tooltip.addLine(IKey.dynamic(ui::bindTooltipText)))
                    .action(ui::requestBind))
            .child(
                new MiaoButton(GtitUiSkin.SKIN).label(() -> StatCollector.translateToLocal("gtit.pocket.bar.unlink"))
                    .pos(68, SLOTS_Y)
                    .size(46, 18)
                    .name("pocket_unbind_button")
                    .availableIf(ui::hasBoundCell)
                    .tooltip(tooltip -> {
                        tooltip.addLine(IKey.lang("gtit.pocket.bind.stale_hint"));
                        tooltip.addLine(IKey.lang("gtit.pocket.bind.unbind_hint"));
                    })
                    .action(() -> {
                        if (Interactable.hasShiftDown()) ui.requestUnbindAll();
                        else ui.requestUnbindLast();
                    }))
            .child(readout("pocket_bind_row_0", 43, () -> ui.bindPersistentText(0), ui::bindTooltipText))
            .child(readout("pocket_channel_status", 57, ui::channelStatusText, ui::statusHintText))
            .child(channelButton(ui, true))
            .child(channelButton(ui, false))
            .child(persistChannelButton(ui, false))
            .child(persistChannelButton(ui, true));
    }

    private static IWidget readout(String name, int y, Supplier<String> line, Supplier<String> details) {
        return new Widget<>().pos(0, y)
            .size(CHANNEL_WIDTH, 12)
            .name(name)
            .background(
                (ctx, x, top, w, h, theme) -> UiBehaviors
                    .drawFittedSingleLine(line.get(), x, top, w, h, 0xff805332, false, Alignment.CenterLeft))
            .tooltip(tooltip -> tooltip.addLine(IKey.dynamic(details)));
    }

    private static IWidget channelButton(NekoPocketPanel ui, boolean instant) {
        return new MiaoButton(GtitUiSkin.SKIN)
            .label(() -> StatCollector.translateToLocal(instant ? "gtit.pocket.bar.burst" : "gtit.pocket.bar.short"))
            .pos(instant ? 0 : 38, HOTBAR_Y)
            .size(instant ? 36 : 76, 18)
            .name(instant ? "pocket_button_instant" : "pocket_button_timed")
            .setEnabledIf(
                widget -> !ui.upgradeInstalledNow(PocketUpgradeType.CHANNEL_PERSIST) || instant && ui.hasBoundCell())
            .availableIf(ui::hasBoundCell)
            .tooltipDynamic(tooltip -> {
                if (instant) {
                    tooltip.addLine(IKey.lang("gtit.pocket.channel.instant", PocketConstants.BURST_COST_NEKO));
                } else {
                    tooltip.addLine(
                        IKey.lang(
                            "gtit.pocket.channel.timed",
                            PocketConstants.SHORT_COST_SHIMMERING_NEKO,
                            PocketConstants.SHORT_CHANNEL_SECONDS));
                }
                tooltip.addLine(IKey.dynamic(ui::modeText));
            })
            .action(
                () -> ui.requestChannel(
                    instant ? NekoPocketPanel.ChannelRequest.BURST : NekoPocketPanel.ChannelRequest.SHORT));
    }

    private static IWidget persistChannelButton(NekoPocketPanel ui, boolean bound) {
        return new MiaoButton(GtitUiSkin.SKIN).pos(bound ? 38 : 0, HOTBAR_Y)
            .size(bound ? 76 : CHANNEL_WIDTH, 18)
            .name(bound ? "pocket_button_persist_bound" : "pocket_button_persist_toggle")
            .setEnabledIf(
                widget -> ui.upgradeInstalledNow(PocketUpgradeType.CHANNEL_PERSIST) && ui.hasBoundCell() == bound)
            .label(
                () -> StatCollector.translateToLocal(
                    persistEnabled(ui) ? "gtit.pocket.bar.persist_on" : "gtit.pocket.bar.persist_off"))
            .selectedIf(() -> persistEnabled(ui))
            .tooltipDynamic(tooltip -> {
                tooltip.addLine(IKey.lang("gtit.pocket.channel.persist.toggle.hint"));
                if (ui.channelPersistActive()) tooltip.addLine(IKey.lang("gtit.pocket.channel.always_on"));
            })
            .tooltipAutoUpdate(true)
            .action(() -> ui.requestUpgradeSwitch(PocketUpgradeType.CHANNEL_PERSIST, persistEnabled(ui)));
    }

    private static boolean persistEnabled(NekoPocketPanel ui) {
        return ui.upgradeSwitchStateNow(PocketUpgradeType.CHANNEL_PERSIST) == PocketConfigPanel.SwitchState.ON;
    }

    private static SlotGroupWidget upgrades(NekoPocketPanel ui) {
        SlotGroupWidget slots = new SlotGroupWidget().slotGroup(PocketSlots.GROUP_UPGRADE)
            .pos(RIGHT, HOTBAR_Y)
            .size(PocketInventory.UPGRADE_SLOTS * NekoPocketPanel.GRID, NekoPocketPanel.GRID);
        for (int index = 0; index < PocketInventory.UPGRADE_SLOTS; index++) {
            slots.child(upgradeCellWidget(ui, index).pos(index * NekoPocketPanel.GRID, 0));
        }
        slots.setSlotsSynced(PocketSlots.SYNC_UPGRADE);
        return slots;
    }

    private static final String[] UPGRADE_ITEM_NAME_KEYS = { "item.neko_pocket_upgrade_capacity.name",
        "item.neko_pocket_upgrade_stack.name", "item.neko_pocket_upgrade_magnet.name",
        "item.neko_pocket_upgrade_channel_persist.name", "item.neko_pocket_upgrade_mage.name" };
    private static final String[] UPGRADE_EFFECT_KEYS = { "gtit.pocket.upgrade.capacity.tooltip",
        "gtit.pocket.upgrade.stack.tooltip", "gtit.pocket.upgrade.magnet.tooltip",
        "gtit.pocket.upgrade.channel_persist.tooltip", "gtit.pocket.upgrade.mage.tooltip" };

    private static UITexture upgradeCellBackground(int index) {
        switch (index) {
            case 0:
                return PocketGuiTextures.UPGRADE_CAPACITY;
            case 1:
                return PocketGuiTextures.UPGRADE_STACK;
            case 2:
                return PocketGuiTextures.UPGRADE_MAGNET;
            case 3:
                return PocketGuiTextures.UPGRADE_CHANNEL;
            default:
                return PocketGuiTextures.UPGRADE_DISTILL;
        }
    }

    private static ItemSlot upgradeCellWidget(NekoPocketPanel ui, int index) {
        final PocketUpgradeType type = PocketUpgradeType.values()[index];
        final ModularSlot modular = ui.slots()
            .upgradeCell(ui.inventory(), index);
        modular.changeListener((newItem, onlyAmountChanged, client, init) -> {
            if (client || init || newItem == null) {
                return;
            }
            final ItemStack carrier = ui.carrierStackLive();
            if (carrier == null || carrier != ui.pocketStack()) {
                return;
            }
            if (type == PocketUpgradeType.STACK) {
                PocketUpgrades.installStackCount(carrier, newItem.stackSize);
            } else if (type == PocketUpgradeType.CAPACITY) {
                PocketUpgrades.installCapacityCount(carrier, newItem.stackSize);
            } else {
                PocketUpgrades.install(carrier, type);
            }
        });
        final ItemSlot slot = new UpgradeCellSlot(ui, index);
        slot.slot(modular);
        slot.name("pocket_upgrade_" + index);
        UITexture upgradeArt = upgradeCellBackground(index);
        slot.background(IDrawable.of(GtitUiSkin.surface(Surface.SLOT), upgradeArt));
        slot.hoverBackground(IDrawable.of(GtitUiSkin.surface(Surface.SLOT_HOVER), upgradeArt));
        slot.tooltipDynamic(tooltip -> {
            tooltip.addLine(IKey.lang("gtit.pocket.upgrade.slot.tooltip"));
            tooltip.addLine(IKey.lang(UPGRADE_ITEM_NAME_KEYS[index]));
            tooltip.addLine(IKey.lang(UPGRADE_EFFECT_KEYS[index]));
            final String offKey = PocketConfigPanel.cellOffReadoutKeyOf(ui.upgradeSwitchStateNow(type));
            if (offKey != null) {
                tooltip.addLine(IKey.lang(offKey));
            }
        });
        slot.tooltipAutoUpdate(true);
        return slot;
    }

    private static final class UpgradeCellSlot extends ItemSlot {

        private final NekoPocketPanel ui;
        private final int cellIndex;

        UpgradeCellSlot(NekoPocketPanel ui, int cellIndex) {
            this.ui = ui;
            this.cellIndex = cellIndex;
        }

        @Override
        public Interactable.Result onMousePressed(int mouseButton) {
            if (mouseButton == 0 && ui.upgradeCellFilled(cellIndex) && cursorIsEmpty()) {
                if (ui.openUpgradeConfig(cellIndex, this)) {
                    return Interactable.Result.SUCCESS;
                }
            }
            return super.onMousePressed(mouseButton);
        }

        private boolean cursorIsEmpty() {
            final ItemStack carried = ui.syncManager()
                .getCursorItem();
            return carried == null || carried.stackSize <= 0;
        }
    }

    public static final class Row {

        public static final char STATUS_UNLOCATED = 'N';
        public static final char STATUS_LOCATED = 'L';
        public static final char STATUS_STALE = 'S';

        public final String id;
        public final char status;
        public final int dim;
        public final int x;
        public final int y;
        public final int z;
        public final int slot;

        public Row(String id, char status, int dim, int x, int y, int z, int slot) {
            this.id = id;
            this.status = status;
            this.dim = dim;
            this.x = x;
            this.y = y;
            this.z = z;
            this.slot = slot;
        }

        String shortId() {
            return id.length() > 8 ? id.substring(0, 8) : id;
        }

        boolean located() {
            return status == STATUS_LOCATED;
        }

        boolean stale() {
            return status == STATUS_STALE;
        }

        public static List<Row> parse(String blob) {
            final List<Row> rows = new ArrayList<>();
            if (blob == null || blob.isEmpty()) {
                return rows;
            }
            for (String line : blob.split(";")) {
                final String[] parts = line.split("\\|");
                if (parts.length != 7 || parts[0].isEmpty() || parts[1].length() != 1) {
                    continue;
                }
                try {
                    rows.add(
                        new Row(
                            parts[0],
                            parts[1].charAt(0),
                            Integer.parseInt(parts[2]),
                            Integer.parseInt(parts[3]),
                            Integer.parseInt(parts[4]),
                            Integer.parseInt(parts[5]),
                            Integer.parseInt(parts[6])));
                } catch (NumberFormatException ignored) {}
            }
            return rows;
        }

        public static String compose(List<Row> rows) {
            final StringBuilder builder = new StringBuilder();
            for (Row row : rows) {
                if (builder.length() > 0) {
                    builder.append(';');
                }
                builder.append(row.id)
                    .append('|')
                    .append(row.status)
                    .append('|')
                    .append(row.dim)
                    .append('|')
                    .append(row.x)
                    .append('|')
                    .append(row.y)
                    .append('|')
                    .append(row.z)
                    .append('|')
                    .append(row.slot);
            }
            return builder.toString();
        }
    }
}
