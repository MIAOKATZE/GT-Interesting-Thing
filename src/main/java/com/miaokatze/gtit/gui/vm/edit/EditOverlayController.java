// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm.edit;

import java.util.EnumMap;
import java.util.function.Supplier;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.utils.item.ItemStackHandler;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.PhantomItemSlotSH;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;

/** Both sides register the same native slots. Only the client mounts an editor when it is opened. */
public final class EditOverlayController {

    /** v1.7.7 G2① 当前打开的编辑覆盖层类型（NONE=未打开） */
    public enum EditOverlayType {
        NONE,
        TRADE,
        SIGNIN,
        /** v1.7.8 任务6：逐日覆盖编辑（每月签到日期格） */
        SIGNIN_DAY,
        ONLINE_TIER,
        LOTTERY,
        LOTTERY_POOL,
        PAGE,
        BLESSING
    }

    /** v1.7.7 G2① 当前打开的编辑覆盖层类型（客户端状态，控制覆盖层显隐） */
    private EditOverlayType currentEditOverlay = EditOverlayType.NONE;

    /** v1.7.7 G2① 编辑覆盖层根节点（各编辑面板的公共父级，双端镜像构建） */
    private final ParentWidget<?> editOverlayRoot;

    private Runnable layoutListener = () -> {};

    public void setLayoutListener(Runnable listener) {
        this.layoutListener = listener == null ? () -> {} : listener;
    }

    private final EnumMap<EditOverlayType, Supplier<IWidget>> builders = new EnumMap<>(EditOverlayType.class);
    private final EnumMap<EditOverlayType, PhantomItemSlotSH[]> slots = new EnumMap<>(EditOverlayType.class);

    void registerSlots(PanelSyncManager manager, EditOverlayType type, ItemStackHandler inventory) {
        PhantomItemSlotSH[] handlers = new PhantomItemSlotSH[inventory.getSlots()];
        for (int i = 0; i < handlers.length; i++) {
            PhantomItemSlotSH handler = new PhantomItemSlotSH(new ModularSlot(inventory, i));
            // ItemSlot.onUpdate synchronises enabling when the editor first becomes visible.
            handler.setEnabled(false, false);
            manager.syncValue("nekoV2Editor." + type.name(), i, handler);
            handlers[i] = handler;
        }
        slots.put(type, handlers);
    }

    PhantomItemSlotSH slot(EditOverlayType type, int index) {
        return slots.get(type)[index];
    }

    private final class OverlayRoot extends ParentWidget<OverlayRoot> {

        @Override
        public boolean canHover() {
            return !isDockedWorkspace();
        }

        @Override
        public boolean canHoverThrough() {
            return isDockedWorkspace();
        }
    }

    public EditOverlayController() {
        // TRADE is a docked workspace, not a modal layer over the trade list or player bag.
        editOverlayRoot = new OverlayRoot();
        // The main panel already applies the sole fullscreen canvas transform.
        // Screen-relative sizing mixed logical pixels with native canvas coordinates.
        editOverlayRoot.full();
        editOverlayRoot.setEnabledIf(w -> currentEditOverlay != EditOverlayType.NONE);
    }

    public EditOverlayController registerPanel(EditOverlayType type, Supplier<IWidget> panelBuilder) {
        if (builders.putIfAbsent(type, panelBuilder) != null) {
            throw new IllegalStateException("编辑覆盖层类型重复注册: " + type);
        }
        return this;
    }

    /** Non-modal editors share the right workspace with the native NEI catalog. */
    public boolean isDockedWorkspace() {
        return currentEditOverlay == EditOverlayType.TRADE || currentEditOverlay == EditOverlayType.LOTTERY
            || currentEditOverlay == EditOverlayType.LOTTERY_POOL
            || currentEditOverlay == EditOverlayType.SIGNIN
            || currentEditOverlay == EditOverlayType.ONLINE_TIER;
    }

    /** 获取覆盖层根节点（由 NekoVMGuiV2.build 在主内容之后挂到主面板） */
    public ParentWidget<?> getRoot() {
        return editOverlayRoot;
    }

    /**
     * 打开指定类型的编辑覆盖层（v1.7.7 G2①）
     * <p>
     * 覆盖层作为主面板的直接 child，统一坐标系；
     * 打开后覆盖层根节点 setEnabledIf 生效，拦截对主内容的点击。
     *
     * @param type 要打开的编辑覆盖层类型
     */
    public void open(EditOverlayType type) {
        Supplier<IWidget> builder = builders.get(type);
        if (builder != null) {
            editOverlayRoot.child(builder.get());
            builders.remove(type);
            if (editOverlayRoot.isValid()) editOverlayRoot.scheduleResize();
        }
        this.currentEditOverlay = type;
        layoutListener.run();
    }

    /** 检查当前是否有编辑覆盖层处于打开状态（v1.7.27） */
    public boolean isOpen() {
        return this.currentEditOverlay != EditOverlayType.NONE;
    }

    /** 获取当前打开的编辑覆盖层类型（NONE=未打开） */
    public EditOverlayType getCurrent() {
        return this.currentEditOverlay;
    }

    /** 判断当前打开的覆盖层是否为指定类型（供各编辑面板 setEnabledIf 使用） */
    public boolean isCurrent(EditOverlayType type) {
        return this.currentEditOverlay == type;
    }

    /**
     * 关闭当前编辑覆盖层（v1.7.7 G2①）
     * <p>
     * 仅重置打开状态；类型相关的客户端残留清理（如交易编辑面板的 32 槽缓冲）
     * 由调用方按 {@link #getCurrent()} 的先前值自行处理。
     */
    public void close() {
        this.currentEditOverlay = EditOverlayType.NONE;
        layoutListener.run();
    }
}
