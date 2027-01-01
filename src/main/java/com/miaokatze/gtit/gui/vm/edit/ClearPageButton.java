// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm.edit;

import static com.miaokatze.gtit.client.gui.NekoVendingTheme.text;

import java.util.Objects;
import java.util.function.Supplier;

import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.miaokatze.gtit.client.gui.NekoVendingTheme;

/** Two deliberate taps on the same editor target. Never retain consent across a tab or data change. */
public final class ClearPageButton extends ButtonWidget<ClearPageButton> {

    private final Confirmation confirmation = new Confirmation();

    public static ClearPageButton create(String id, Supplier<String> scope, Supplier<?> revision, Runnable action) {
        return new ClearPageButton(id, scope, revision, action, false);
    }

    public static ClearPageButton draft(String id, Supplier<String> scope, Supplier<?> revision, Runnable action) {
        return new ClearPageButton(id, scope, revision, action, true);
    }

    public static ClearPageButton draft(String id, Supplier<String> scope, Runnable action) {
        return draft(id, scope, scope, action);
    }

    private ClearPageButton(String id, Supplier<String> scope, Supplier<?> revision, Runnable action, boolean draft) {
        name("gtit-clear-" + id);
        background(NekoVendingTheme.BUTTON);
        hoverBackground(NekoVendingTheme.HOVER);
        overlay(IKey.dynamic(() -> pending() ? EnumChatFormatting.RED + text("clear.confirm") : text("clear.button")));
        tooltipAutoUpdate(true);
        tooltipBuilder(t -> {
            NekoVendingTheme.tooltip(t);
            t.addLine(IKey.str(text("clear.target", scope.get())));
            t.addLine(IKey.str(text(draft ? "clear.draft" : "clear.immediate")));
            t.addLine(IKey.str(text(pending() ? "clear.cancel" : "clear.twice")));
        });
        onMouseTapped(mouse -> {
            if (mouse != 0) confirmation.cancel();
            else if (confirmation.tap(scope.get(), revision.get(), System.nanoTime())) action.run();
            return true;
        });
    }

    boolean pending() {
        return confirmation.pending(System.nanoTime());
    }

    @Override
    public void onMouseEndHover() {
        super.onMouseEndHover();
        confirmation.cancel();
    }

    static final class Confirmation {

        private String target;
        private Object revision;
        private long started;

        boolean pending(long now) {
            return target != null && now - started < 5_000_000_000L;
        }

        boolean tap(String scope, Object key, long now) {
            if (scope == null || scope.isEmpty() || key == null) {
                cancel();
                return false;
            }
            if (!pending(now) || !scope.equals(target) || !Objects.equals(key, revision)) {
                started = now;
                target = scope;
                revision = key;
                return false;
            }
            if (now - started < 450_000_000L) return false;
            cancel();
            return true;
        }

        void cancel() {
            target = null;
            revision = null;
        }
    }
}
