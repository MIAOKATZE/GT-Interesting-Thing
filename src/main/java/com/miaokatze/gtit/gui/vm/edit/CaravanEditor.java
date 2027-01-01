// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm.edit;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.google.gson.JsonObject;
import com.miaokatze.gtit.client.gui.NekoVendingTheme;
import com.miaokatze.gtit.reward.StageRewards;
import com.miaokatze.gtit.trade.v2.NekoMarketWindow;

/** Client draft. Slot is a property of the route, shared order is independent of the stage. */
final class CaravanEditor {

    private int slot = -1, visit, limit, stage;
    private String order = "";
    private boolean visible;

    void load(NekoMarketWindow window) {
        visible = window != null && window.isCaravan();
        slot = visible ? window.slot() : -1;
        visit = visible ? window.visit() : -1;
        limit = visible ? window.limit() : 1;
        stage = visible && window.stage() != null ? StageRewards.stageIds()
            .indexOf(window.stage()) + 1 : 0;
        order = visible && window.order() != null ? window.order() : "";
    }

    boolean visible() {
        return visible;
    }

    void write(JsonObject draft, int cooldown) {
        if (slot < 0) return;
        JsonObject schedule = new JsonObject();
        schedule.addProperty("kind", "caravan");
        schedule.addProperty("slot", slot);
        schedule.addProperty("limit", limit);
        if (visit >= 0) schedule.addProperty("visit", visit);
        if (stage > 0) {
            schedule.addProperty(
                "stage",
                StageRewards.stageIds()
                    .get(stage - 1));
            schedule.addProperty("order", order.trim());
        }
        NekoMarketWindow.parse(schedule, cooldown);
        draft.add("market", schedule);
    }

    void attach(ParentWidget<?> owner, IntSupplier seconds, IntConsumer setSeconds) {
        owner.child(
            NekoVendingTheme.button(() -> visible ? "基础设置" : "商队设置", () -> visible = !visible)
                .name("trade_market_toggle")
                .size(82, 20)
                .horizontalCenter()
                .bottom(6)
                .setEnabledIf(w -> slot >= 0));
        ParentWidget<?> schedule = new ParentWidget<>().left(6)
            .top(82)
            .widthRelOffset(1f, -12)
            .height(64)
            .setEnabledIf(w -> visible);
        schedule.child(
            NekoVendingTheme.button(
                () -> "时代  " + (stage == 0 ? "公共"
                    : StageRewards.stageIds()
                        .get(stage - 1)),
                () -> stage = (stage + 1) % (StageRewards.stageIds()
                    .size() + 1))
                .size(86, 18)
                .pos(0, 0));
        schedule.child(
            NekoVendingTheme
                .button(
                    () -> visit < 0 ? "每趟" : "货单 " + (visit + 1) + " / 4",
                    () -> visit = visit == 3 ? -1 : visit + 1)
                .size(84, 18)
                .left(90)
                .top(0));
        schedule.child(
            NekoVendingTheme.button(() -> "每人限 " + limit + " 次", () -> limit = limit % 10 + 1)
                .left(178)
                .top(0)
                .widthRelOffset(1f, -178)
                .height(18));
        schedule.child(
            IKey.str("共享订单")
                .color(NekoVendingTheme.INK)
                .asWidget()
                .pos(2, 25));
        schedule.child(
            new TextFieldWidget().setTextColor(NekoVendingTheme.INK)
                .background(NekoVendingTheme.INPUT)
                .value(new StringValue.Dynamic(() -> order, value -> order = value))
                .setMaxLength(48)
                .hintText("小写字母、数字、下划线或短横线")
                .tooltipBuilder(
                    t -> NekoVendingTheme.tooltip(t)
                        .addLine(IKey.str("同一商队同名订单共享额度，升压不重置。")))
                .left(68)
                .top(22)
                .widthRelOffset(1f, -68)
                .height(18)
                .setEnabledIf(w -> stage > 0));
        schedule.child(
            IKey.str("公共货物面向所有时代，无需订单号")
                .color(NekoVendingTheme.INK)
                .asWidget()
                .pos(70, 25)
                .setEnabledIf(w -> stage == 0));
        schedule.child(
            NekoVendingTheme
                .button(
                    () -> "补货  " + seconds.getAsInt() / 3600 + " 小时",
                    () -> setSeconds.accept((seconds.getAsInt() / 3600 % 10 + 1) * 3600))
                .size(100, 18)
                .pos(0, 44));
        schedule.child(
            IKey.str("本趟限额不随补货重置")
                .color(NekoVendingTheme.INK)
                .asWidget()
                .pos(110, 48));
        owner.child(schedule);
    }
}
