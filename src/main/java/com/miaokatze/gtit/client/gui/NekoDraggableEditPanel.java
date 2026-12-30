// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.gui;

import javax.annotation.Nullable;

import com.cleanroommc.modularui.api.layout.IViewport;
import com.cleanroommc.modularui.api.layout.IViewportStack;
import com.cleanroommc.modularui.api.widget.IDraggable;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.viewport.LocatedWidget;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.screen.viewport.TransformationMatrix;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.HoveredWidgetList;
import com.cleanroommc.modularui.widget.DragHandle;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.cleanroommc.modularui.widget.sizer.Area;

/**
 * 可拖拽的可视化编辑面板容器。
 * <p>
 * 顶部固定高度的 {@link DragHandle} 作为标题栏/拖拽柄，下方 {@code contentPanel}
 * 承载所有编辑内容。外部调用 {@link #child(IWidget)} 时会自动进入内容区，
 * 因此原有 8 个 {@code buildXxxEditPanel()} 方法无需调整子控件坐标。
 * <p>
 * 实现 {@link IDraggable} 与 {@link IViewport}，拖动时由 ModularUI2 的拖拽框架调用。
 *
 * @author miaokatze
 * @version 1.7.27
 */
public class NekoDraggableEditPanel extends ParentWidget<NekoDraggableEditPanel> implements IDraggable, IViewport {

    /** 标题栏/拖拽柄高度（像素） */
    public static final int DRAG_HANDLE_HEIGHT = 12;

    private final ParentWidget<?> contentPanel;
    private final Area movingArea;
    private final NekoEditDragGeometry dragPosition = new NekoEditDragGeometry();
    private boolean moving = false;
    /** 标记当前是否正在 {@link #drawMovingState} 中绘制移动状态，用于区分原位置与移动位置的绘制 */
    private boolean drawingMovingState = false;
    private final boolean draggable;

    public NekoDraggableEditPanel() {
        this(true);
    }

    /** TRADE workspace docks use the same mirrored tree container without a floating drag bar. */
    public NekoDraggableEditPanel(boolean draggable) {
        this.draggable = draggable;
        this.movingArea = getArea().createCopy();
        // 内容区容器作为面板背景的点击代理：阻止点击空白处穿透到下层物品栏/按钮。
        // 子控件（slot、textfield、button）在 hover 列表中位于 contentPanel 之前，优先处理事件；
        // 只有点击无子控件的空白处时，事件才会落到 contentPanel 并被阻断。
        this.contentPanel = new NekoEditContentPanel();
        // 内容区位于标题栏下方，四边贴齐以自动填充剩余空间
        this.contentPanel.top(draggable ? DRAG_HANDLE_HEIGHT : 0)
            .left(0)
            .right(0)
            .bottom(0);
        // 先加内容区；标题栏在 onInit 中插到索引 0，确保始终在最上层
        super.child(this.contentPanel);
    }

    @Override
    public void onInit() {
        super.onInit();
        if (!draggable) return;
        // 创建拖拽柄；DragHandle.onInit 会向上查找到本面板（IDraggable）作为被拖拽对象
        DragHandle dragHandle = new DragHandle();
        dragHandle.top(0)
            .left(0)
            .right(0)
            .height(DRAG_HANDLE_HEIGHT)
            .background(NekoVendingTheme.BUTTON);
        super.child(0, dragHandle);
    }

    /**
     * 外部添加的子控件全部进入内容区，避免与标题栏坐标冲突。
     */
    @Override
    public NekoDraggableEditPanel child(IWidget child) {
        this.contentPanel.child(child);
        return getThis();
    }

    /**
     * 外部按索引添加的子控件全部进入内容区。
     */
    @Override
    public NekoDraggableEditPanel child(int index, IWidget child) {
        this.contentPanel.child(index, child);
        return getThis();
    }

    // ==================== 启用状态：防止 setEnabledIf 覆盖 moving 禁用 ====================

    /**
     * 拒绝在 moving 状态下被重新启用。
     * <p>
     * 外部（如 {@code setEnabledIf}）会按 tick 重新评估启用条件，可能把拖动期间设置的
     * {@code false} 重新覆盖为 {@code true}，导致原位置继续绘制，形成镜像/重影。
     * 此处强制拦截：只要面板仍在拖动中，任何启用请求都被忽略。
     *
     * @param enabled 请求设置的启用状态
     */
    @Override
    public void setEnabled(boolean enabled) {
        if (isMoving() && enabled) {
            return;
        }
        super.setEnabled(enabled);
    }

    // ==================== IDraggable ====================

    @Override
    public void drawMovingState(ModularGuiContext context, float partialTicks) {
        // 设置标志，让 drawBackground/drawForeground 知道这是移动位置的绘制，允许绘制。
        // 原位置的 drawTree 调用不带此标志，因此仍会被跳过，避免镜像/重影。
        updateDragPosition(); // Also follows a resize while the mouse remains stationary.
        this.drawingMovingState = true;
        context.pushMatrix();
        try {
            // MUI invokes this under the captured DragHandle matrix, already including the old panel
            // position. Draw the tree under the CURRENT parent instead; otherwise scale/offset apply twice.
            context.peek()
                .getMatrix()
                .set(parentTransform().getMatrix());
            context.peek()
                .markDirty();
            WidgetTree.drawTree(this, context, true, true);
        } finally {
            context.popMatrix();
            this.drawingMovingState = false;
        }
    }

    /**
     * 修复拖动镜像/重影问题：跳过原位置背景绘制，但保留移动位置背景。
     * <p>
     * 处于 moving 状态时，ModularUI2 的拖拽框架已经在鼠标位置通过
     * {@link #drawMovingState(ModularGuiContext, float)} 绘制了移动中的面板；
     * 如果此时仍然调用 super.drawBackground，原位置会继续绘制一次背景，
     * 导致拖动过程中出现镜像或重影。因此 moving 状态下直接跳过原位置的 background 绘制。
     * <p>
     * 通过 {@link #drawingMovingState} 标志区分：当处于 {@link #drawMovingState} 中时，
     * 说明正在绘制移动位置，此时仍需要绘制背景，避免拖动时面板只剩子控件而底面消失。
     */
    @Override
    public void drawBackground(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        if (isMoving() && !this.drawingMovingState) {
            return;
        }
        super.drawBackground(context, widgetTheme);
    }

    /**
     * 修复拖动镜像/重影问题：跳过原位置前景绘制，但保留移动位置前景。
     * <p>
     * 与 {@link #drawBackground(ModularGuiContext, WidgetThemeEntry)} 同理，
     * moving 状态下原位置的 foreground 绘制需要跳过，移动位置的 foreground 仍正常绘制。
     */
    @Override
    public void drawForeground(ModularGuiContext context) {
        if (isMoving() && !this.drawingMovingState) {
            return;
        }
        super.drawForeground(context);
    }

    private TransformationMatrix parentTransform() {
        return LocatedWidget.of(getParent())
            .getTransformationMatrix();
    }

    @Override
    public boolean onDragStart(int mouseButton) {
        if (!draggable || mouseButton != 0) return false;
        TransformationMatrix parent = parentTransform();
        dragPosition.begin(
            getArea().rx,
            getArea().ry,
            getContext().getAbsMouseX(),
            getContext().getAbsMouseY(),
            parent::unTransformX,
            parent::unTransformY);
        movingArea.x = dragPosition.x();
        movingArea.y = dragPosition.y();
        movingArea.width = getArea().width;
        movingArea.height = getArea().height;
        return true;
    }

    @Override
    public void onDragEnd(boolean successful) {
        if (successful) {
            updateDragPosition();
            // Clear centered/relative anchors before committing the parent-local top-left.
            resizer().resetPosition();
            resizer().left(movingArea.x)
                .top(movingArea.y);
            scheduleResize();
        }
    }

    private void updateDragPosition() {
        TransformationMatrix parent = parentTransform();
        dragPosition
            .move(getContext().getAbsMouseX(), getContext().getAbsMouseY(), parent::unTransformX, parent::unTransformY);
        movingArea.x = dragPosition.x();
        movingArea.y = dragPosition.y();
    }

    @Override
    public void onDrag(int mouseButton, long timeSinceLastClick) {
        updateDragPosition();
    }

    @Override
    public @Nullable Area getMovingArea() {
        return this.movingArea;
    }

    @Override
    public boolean isMoving() {
        return this.moving;
    }

    @Override
    public void setMoving(boolean moving) {
        this.moving = moving;
        setEnabled(!moving);
    }

    // ==================== IViewport ====================

    @Override
    public void getSelfAt(IViewportStack stack, HoveredWidgetList widgets, int x, int y) {
        // v1.7.27 修正：面板背景不加入 hovered 列表，避免点击空白处触发整体拖动。
        // 拖动仅由顶部的 DragHandle 标题栏触发；面板本身仍通过 getWidgetsAt 将事件传给子控件。
    }

    @Override
    public void getWidgetsAt(IViewportStack stack, HoveredWidgetList widgets, int x, int y) {
        if (!isMoving() && hasChildren()) {
            IViewport.getChildrenAt(this, stack, widgets, x, y);
        }
    }

    @Override
    public void transform(IViewportStack stack) {
        super.transform(stack);
        if (isMoving()) {
            // super applied the original parent-local offset exactly once; replace it with the new one.
            stack.translate(movingArea.x - getArea().rx, movingArea.y - getArea().ry);
        }
    }

    /**
     * 编辑面板内容区专用容器。
     * <p>
     * 作为面板背景的点击代理，阻止点击空白处穿透到下层物品栏/按钮。
     * 子控件（slot、textfield、button）在 hover 列表中位于本容器之前，优先处理事件；
     * 只有点击无子控件的空白处时，事件才会落到本容器并被阻断。
     */
    private static class NekoEditContentPanel extends ParentWidget<NekoEditContentPanel> {

        @Override
        public boolean canClickThrough() {
            return false;
        }
    }
}
