// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm.edit;

import static com.miaokatze.gtit.client.gui.NekoVendingTheme.button;
import static com.miaokatze.gtit.client.gui.NekoVendingTheme.text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.integration.recipeviewer.RecipeViewerGhostIngredientSlot;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.ObjectValue;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.miaokatze.gtit.client.gui.NekoDraggableEditPanel;
import com.miaokatze.gtit.client.gui.NekoSingleLineTextWidget;
import com.miaokatze.gtit.client.gui.NekoVendingTheme;
import com.miaokatze.gtit.reward.StageRewards;
import com.miaokatze.gtit.signin.SignInCalendarGui;
import com.miaokatze.gtit.signin.SignInClientData;
import com.miaokatze.gtit.signin.SignInPool;
import com.miaokatze.gtit.trade.v2.NekoEditActionHandler;
import com.miaokatze.gtit.trade.v2.NekoEditNetworkManager;

/** Client draft shared by the two existing edit overlays. No new container slots or cursor writes. */
final class SignInPoolEditor {

    private static final class Entry {

        int weight = 1;
        final ItemStack[] items = new ItemStack[4];
    }

    private final Runnable close;
    private final int slots;
    private final List<Entry> entries = new ArrayList<>();
    private List<SignInPool> levels = Collections.emptyList();
    private SignInPool source;
    private int index, amount, draws;
    private String currency = "neko";
    private boolean editing, dirty, local;
    private String error = "";
    private NekoDraggableEditPanel panel;
    private int x, y, width = 280, height = 220;

    SignInPoolEditor(Runnable close, int slots) {
        this.close = close;
        this.slots = slots;
    }

    void begin(String key) {
        levels = SignInClientData.pools(key);
        if ("weekday".equals(key) && levels.isEmpty()) levels = SignInClientData.pools("weekend");
        editing = !levels.isEmpty();
        source = null;
        entries.clear();
        if (!editing) return;
        SignInPool selected = levels.get(0);
        for (SignInPool pool : levels) {
            if (pool.stage.equals(SignInClientData.rewardStage())) selected = pool;
        }
        select(selected);
    }

    private void select(SignInPool pool) {
        source = pool;
        local = pool.claim.local;
        draws = pool.draws();
        currency = pool.claim.currency;
        amount = pool.claim.amount;
        index = 0;
        entries.clear();
        error = "";
        dirty = false;
        for (StageRewards.Bundle option : pool.claim.pool) {
            Entry entry = new Entry();
            entry.weight = option.weight;
            int i = 0;
            for (StageRewards.Stack stack : option.items) {
                String[] parts = stack.item.split(":", 2);
                Item item = cpw.mods.fml.common.registry.GameRegistry.findItem(parts[0], parts[1]);
                if (item == null) error = text("signin.pool_item_error");
                else entry.items[i] = new ItemStack(item, stack.amount, stack.meta);
                i++;
            }
            entries.add(entry);
        }
    }

    private boolean shared() {
        return !local && source != null && source.claim.shared;
    }

    private boolean uniform() {
        return !local && source != null && source.claim.uniform;
    }

    private boolean multiDraw() {
        return local || shared();
    }

    private String scope() {
        if (source == null) return "";
        String key = source.key;
        String title;
        if (key.startsWith("online")) title = text(
            "signin.online_tier_header",
            SignInCalendarGui.formatDuration(Integer.parseInt(key.substring(6))));
        else if (key.startsWith("streak")) title = text("signin.streak_tier_header", key.substring(6));
        else if (key.startsWith("total")) title = text("signin.cum_tier_header", key.substring(5));
        else title = text("signin.pool_" + key);
        return source.stage + " · " + title;
    }

    private void clear() {
        if (source == null) return;
        local = true;
        currency = "neko";
        amount = 1;
        entries.clear();
        index = draws = 0;
        dirty = true;
        error = "";
    }

    private void move(int offset) {
        if (editing && !dirty) select(levels.get(Math.floorMod(levels.indexOf(source) + offset, levels.size())));
    }

    private String otherDay() {
        return source != null && source.key.equals("weekday") ? "weekend" : "weekday";
    }

    private void switchDay() {
        if (dirty) return;
        for (SignInPool candidate : SignInClientData.pools(otherDay())) {
            if (!candidate.stage.equals(source.stage)) continue;
            levels = SignInClientData.pools(candidate.key);
            select(candidate);
            break;
        }
    }

    void setDockBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        if (panel == null) return;
        panel.resizer()
            .resetPosition();
        panel.pos(x, y)
            .size(width, height);
        if (panel.isValid()) panel.scheduleResize();
    }

    private Entry current() {
        return entries.isEmpty() ? null : entries.get(index);
    }

    private void change(int offset) {
        if (!entries.isEmpty()) index = Math.floorMod(index + offset, entries.size());
    }

    private String probability() {
        if (entries.isEmpty()) return "";
        if (uniform()) return SignInPool.chance(1, entries.size());
        int sum = 0;
        for (Entry entry : entries) sum += entry.weight;
        return SignInPool.chance(current().weight, sum);
    }

    private static NekoSingleLineTextWidget label(Supplier<String> content) {
        return new NekoSingleLineTextWidget(IKey.dynamic(content)).color(NekoVendingTheme.INK)
            .textAlign(Alignment.Center);
    }

    private TextFieldWidget number(IntSupplier getter, IntConsumer setter, int max) {
        return new TextFieldWidget().setTextColor(NekoVendingTheme.INK)
            .value(new StringValue.Dynamic(() -> Integer.toString(getter.getAsInt()), raw -> {
                if (!editing) return;
                try {
                    int n = Integer.parseInt(raw);
                    if (n > 0 && n <= max && getter.getAsInt() != n) {
                        setter.accept(n);
                        dirty = true;
                    }
                } catch (NumberFormatException ignored) {}
            }))
            .setNumbers(1, max);
    }

    ParentWidget<?> build(NekoDraggableEditPanel root, int legacyWidth, int legacyHeight) {
        panel = root;
        root.pos(x, y)
            .size(width, height)
            .background(NekoVendingTheme.PANEL);
        ParentWidget<?> legacy = new ParentWidget<>().size(legacyWidth, legacyHeight)
            .horizontalCenter()
            .verticalCenter()
            .setEnabledIf(w -> !editing);
        root.child(legacy);
        ParentWidget<?> view = new ParentWidget<>().size(280, 218)
            .horizontalCenter()
            .verticalCenter()
            .setEnabledIf(w -> editing);
        root.child(view);
        view.child(
            button(() -> "<", () -> move(-1), () -> false, () -> !dirty).pos(8, 6)
                .size(22, 17));
        view.child(
            label(() -> source == null ? "" : text("signin.pool_editor", source.stage) + (dirty ? " *" : "")).pos(33, 8)
                .size(214, 13));
        view.child(
            button(() -> ">", () -> move(1), () -> false, () -> !dirty).pos(250, 6)
                .size(22, 17));
        view.child(
            label(() -> text(local ? "signin.pool_local_coin" : "signin.pool_coin")).pos(6, 31)
                .size(75, 13));
        view.child(button(() -> NekoVendingTheme.coinName(currency, ""), () -> {
            currency = "neko".equals(currency) ? "shimmeringNeko" : "neko";
            dirty = true;
        }).pos(84, 29)
            .size(102, 17));
        view.child(
            number(() -> amount, v -> amount = v, Integer.MAX_VALUE).pos(190, 29)
                .size(80, 17));

        view.child(
            button(() -> "<", () -> change(-1)).pos(8, 53)
                .size(22, 18));
        view.child(
            label(() -> entries.isEmpty() ? "0 / 0" : (index + 1) + " / " + entries.size()).pos(31, 55)
                .size(50, 14));
        view.child(
            button(() -> ">", () -> change(1)).pos(82, 53)
                .size(22, 18));
        view.child(
            label(() -> text("signin.pool_weight")).pos(106, 55)
                .size(50, 14)
                .setEnabledIf(w -> !uniform() && current() != null));
        view.child(
            label(() -> text("signin.pool_uniform")).pos(106, 55)
                .size(105, 14)
                .setEnabledIf(w -> uniform()));
        view.child(
            number(
                () -> current() == null ? 1 : current().weight,
                v -> { if (current() != null) current().weight = v; },
                10000).pos(157, 53)
                    .size(54, 18)
                    .setEnabledIf(w -> !uniform() && current() != null));
        view.child(
            label(this::probability).pos(213, 55)
                .size(58, 14));
        for (int i = 0; i < slots; i++) {
            view.child(
                new PrizeSlot(i).pos(140 - slots * 13 + i * 26, 77)
                    .size(22, 22)
                    .setEnabledIf(w -> !multiDraw()));

        }
        view.child(
            new PrizeSlot(0).pos(129, 77)
                .size(22, 22)
                .setEnabledIf(w -> multiDraw() && current() != null));
        view.child(
            label(() -> text(entries.isEmpty() ? "signin.pool_coins_only" : "signin.pool_help")).pos(6, 102)
                .size(268, 12));
        view.child(
            label(() -> text("signin.pool_draws")).pos(8, 120)
                .size(107, 14)
                .setEnabledIf(w -> multiDraw() && current() != null));
        view.child(
            number(() -> Math.max(1, draws), n -> draws = Math.min(n, entries.size()), StageRewards.MAX_CLAIM_DRAWS)
                .pos(120, 118)
                .size(58, 17)
                .setEnabledIf(w -> multiDraw() && current() != null));
        view.child(
            ClearPageButton
                .draft(slots == 1 ? "online-clear-pool" : "signin-clear-pool", this::scope, () -> source, this::clear)
                .pos(8, 140)
                .size(80, 17));
        view.child(button(() -> text("signin.pool_add"), () -> {
            entries.add(new Entry());
            index = entries.size() - 1;
            if (draws == 0) draws = 1;
            dirty = true;
        }, () -> false, () -> entries.size() < StageRewards.MAX_CLAIM_OPTIONS).pos(98, 140)
            .size(80, 17)
            .setEnabledIf(w -> !shared()));
        view.child(button(() -> text("signin.pool_remove"), () -> {
            entries.remove(index);
            index = Math.max(0, Math.min(index, entries.size() - 1));
            draws = Math.min(draws, entries.size());
            dirty = true;
        }, () -> false, () -> entries.size() > (local ? 0 : 2)).pos(188, 140)
            .size(84, 17)
            .setEnabledIf(w -> !shared()));
        view.child(
            button(
                () -> source == null ? "" : text("signin.pool_" + source.key),
                this::switchDay,
                () -> false,
                () -> !dirty && !SignInClientData.pools(otherDay())
                    .isEmpty()).pos(188, 118)
                        .size(84, 17)
                        .setEnabledIf(
                            w -> source != null && ("weekday".equals(source.key) || "weekend".equals(source.key))));
        view.child(
            label(() -> error).color(0xffba4335)
                .pos(6, 161)
                .size(268, 14)
                .setEnabledIf(w -> !error.isEmpty()));
        view.child(
            label(
                () -> text(
                    local ? "signin.pool_local"
                        : uniform() ? "signin.pool_uniform_help"
                            : shared() ? "signin.pool_shared" : "signin.pool_template")).pos(6, 161)
                                .size(268, 14)
                                .setEnabledIf(w -> error.isEmpty()));
        view.child(
            button(() -> text("signin.pool_base"), () -> editing = false, () -> false, () -> !dirty).pos(8, 185)
                .size(84, 21));
        view.child(
            button(() -> text("signin.pool_save"), this::save).pos(98, 185)
                .size(84, 21));
        view.child(
            button(() -> text("signin.pool_close"), close).pos(188, 185)
                .size(84, 21));
        return legacy;
    }

    private void save() {
        JsonObject payout = new JsonObject();
        payout.addProperty("currency", currency);
        payout.addProperty("amount", amount);
        JsonArray pool = new JsonArray();
        for (Entry entry : entries) {
            JsonObject bundle = new JsonObject();
            bundle.addProperty("weight", uniform() ? 1 : entry.weight);
            JsonArray items = new JsonArray();
            for (ItemStack stack : entry.items) {
                if (stack == null) continue;
                JsonObject item = new JsonObject();
                item.addProperty("item", Item.itemRegistry.getNameForObject(stack.getItem()));
                item.addProperty("meta", stack.getItemDamage());
                item.addProperty("amount", stack.stackSize);
                items.add(item);
            }
            bundle.add("items", items);
            pool.add(bundle);
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("stage", source.stage);
        payload.addProperty("revision", source.revision());
        payload.add("payout", payout);
        payload.add("pool", pool);
        if (multiDraw()) payload.addProperty("draws", draws);
        if (local) payload.addProperty("local", true);
        String body = payload.toString();
        try {
            if (local) StageRewards.Claim.local(source.key, payout, pool, draws);
            else new StageRewards.Claim(source.key, payout, pool, shared() ? draws : 0, uniform());
            if (body.length() > NekoEditActionHandler.MAX_JSON_PAYLOAD_LENGTH) throw new IllegalArgumentException();
        } catch (IllegalArgumentException invalid) {
            error = text("signin.pool_item_error");
            return;
        }
        NekoEditNetworkManager.sendSaveSignInReward("pool:" + source.key, body);
        close.run();
    }

    private final class PrizeSlot extends ItemDisplayWidget
        implements Interactable, RecipeViewerGhostIngredientSlot<ItemStack>, NekoGhostTarget {

        private final int slot;

        PrizeSlot(int slot) {
            this.slot = slot;
            item(
                new ObjectValue.Dynamic<>(
                    ItemStack.class,
                    () -> current() == null ? null : current().items[slot],
                    v -> {}));
            displayAmount(true);
            background(NekoVendingTheme.SLOT);
        }

        @Override
        public boolean acceptNeiGhost(ItemStack stack, int button) {
            if (!areAncestorsEnabled() || current() == null || stack == null) return false;
            if (stack.hasTagCompound()) {
                error = text("signin.pool_item_error");
                return false;
            }
            ItemStack copy = stack.copy();
            copy.stackSize = Math.max(1, Math.min(64, Math.min(copy.getMaxStackSize(), copy.stackSize)));
            current().items[slot] = copy;
            dirty = true;
            error = "";
            return true;
        }

        @Override
        public boolean handleDragAndDrop(ItemStack stack, int button) {
            if (!acceptNeiGhost(stack, button)) return false;
            stack.stackSize = 0;
            return true;
        }

        @Override
        public Result onMousePressed(int button) {
            if (button == 1) {
                current().items[slot] = null;
                dirty = true;
            } else if (button == 0) {
                acceptNeiGhost(
                    net.minecraft.client.Minecraft.getMinecraft().thePlayer.inventory.getItemStack(),
                    button);
            }
            return Result.SUCCESS;
        }

        @Override
        public boolean onMouseRelease(int button) {
            return true;
        }

        @Override
        public boolean onMouseScroll(UpOrDown direction, int amount) {
            ItemStack stack = current().items[slot];
            if (stack != null) {
                int delta = direction.modifier * (Interactable.hasShiftDown() ? 8 : 1);
                stack.stackSize = Math.max(1, Math.min(64, Math.min(stack.getMaxStackSize(), stack.stackSize + delta)));
                dirty = true;
            }
            return true;
        }
    }
}
