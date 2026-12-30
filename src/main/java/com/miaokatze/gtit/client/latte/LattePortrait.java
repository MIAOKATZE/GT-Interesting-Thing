// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import java.util.function.Supplier;

import net.minecraft.client.Minecraft;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.api.animation.TimelineTimebase;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The book shares Latte's rig, never her entity or the world camera. */
@SideOnly(Side.CLIENT)
public final class LattePortrait extends Widget<LattePortrait> implements Interactable {

    private static final float FLOOR = .963F;
    // Each handbook page draws one full figure. PagedWidget keeps hidden pages alive.
    private static LatteModels.Slot displayed;
    private final Supplier<Form> appearance;
    private final LatteModels.Slot model;
    private boolean preview;
    private Form shown;
    private long entered;
    private int dragButton = -1;
    private int dragStart;
    private int dragTop;
    private boolean moved;
    private Runnable conversation;
    private Runnable pet;
    private boolean share;
    private int dragWidth = 1;
    private float rotation;
    private float startAngle;

    public LattePortrait(Supplier<Form> appearance) {
        this(appearance, false);
    }

    public LattePortrait(Supplier<Form> appearance, boolean thumbnail) {
        this.appearance = appearance;
        model = thumbnail ? null : new LatteModels.Slot();
        // Scale the widget around the foot shadow. MUI2 applies the same transform to picking and drawing.
        if (!thumbnail) transform((widget, stack) -> {
            float scale = scale(appearance.get());
            if (scale == 1) return;
            stack.translate(getArea().width * .5F * (1 - scale), getArea().height * FLOOR * (1 - scale));
            stack.scale(scale, scale);
        });
    }

    private static float scale(Form form) {
        return form == null ? 1 : (float) LatteRig.portraitScale(form.ordinal());
    }

    /** The text stays at the player's GUI scale, just above the ears of the displayed look. */
    public int captionDrop() {
        float scale = scale(appearance.get());
        boolean seated = !preview && LatteClient.view() != null
            && LatteClient.pose()
                .seated();
        return Math.round(getArea().height * FLOOR * (1 - scale) + (seated ? 38 * scale : 0));
    }

    /** A standing turntable for the wardrobe and memories, independent of the companion's current action. */
    public LattePortrait preview() {
        preview = true;
        return this;
    }

    public LattePortrait onTap(Runnable talk, Runnable pet, boolean share) {
        conversation = talk;
        this.pet = pet;
        this.share = share;
        return this;
    }

    public static int seconds(int ticks) {
        return LatteClient.seconds(ticks);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        render(appearance.get(), 0, 0, getArea().width, getArea().height, context, model == null ? null : this, false);
    }

    /** A non-interactive bust in the current widget's local coordinates, including any parent transforms. */
    public static void thumbnail(Form form, int x, int y, int w, int h, ModularGuiContext ctx) {
        render(form, x, y, w, h, ctx, null, false);
    }

    /** Preview the live portrait without creating a new animation clock or an inventory drop target. */
    public static void mounted(Form form, int x, int y, int w, int h, ModularGuiContext ctx) {
        render(form, x, y, w, h, ctx, null, true);
    }

    private static void render(Form form, int left, int upper, int w, int h, ModularGuiContext context,
        LattePortrait figure, boolean mounted) {
        if (form == null || w <= 0 || h <= 0) return;
        // Inline busts do not own a widget transform. Keep the base of the crop on the panel edge.
        if (figure == null) {
            float scale = scale(form);
            int width = Math.round(w * scale), height = Math.round(h * scale);
            left += (w - width) / 2;
            upper += h - height;
            w = width;
            h = height;
        }
        Minecraft mc = Minecraft.getMinecraft();
        double sx = (double) mc.displayWidth / context.getScreenArea().width;
        double sy = (double) mc.displayHeight / context.getScreenArea().height;
        int x = (int) Math.floor(context.transformX(left, upper) * sx);
        int top = (int) Math.floor(context.transformY(left, upper) * sy);
        int right = (int) Math.ceil(context.transformX(left + w, upper) * sx);
        int bottom = (int) Math.ceil(context.transformY(left, upper + h) * sy);
        if (x < 0 || top < 0 || right > mc.displayWidth || bottom > mc.displayHeight || right <= x || bottom <= top)
            return;
        if (figure == null && !mounted) {
            LatteModels.thumbnail(form, x, mc.displayHeight - bottom, right - x, bottom - top);
            return;
        }
        double u = (context.getAbsMouseX() * sx - x) / (right - x);
        double v = (context.getAbsMouseY() * sy - top) / (bottom - top);
        if (mounted) {
            LatteModels.portrait(
                form.ordinal(),
                LatteClient.view() == null ? LattePose.IDLE : LatteClient.pose(),
                u >= 0 && u < 1 && v >= 0 && v < 1,
                LatteCompanion.yaw(u),
                LatteCompanion.pitch(v),
                context.getPartialTicks(),
                x,
                mc.displayHeight - bottom,
                right - x,
                bottom - top);
            return;
        }
        figure.dragWidth = Math.max(1, (int) Math.round((right - x) / sx));
        if (figure.share) {
            // Use the exact transformed area, including the panel padding on ultrawide and tall screens.
            LatteCompanion.gearTarget(
                (int) Math.round(x / sx),
                (int) Math.round(top / sy),
                figure.dragWidth,
                (int) Math.round((bottom - top) / sy),
                context.getAbsMouseX(),
                context.getAbsMouseY());
        }
        figure.drawFigure(form, u, v, context.getPartialTicks(), x, mc.displayHeight - bottom, right - x, bottom - top);
    }

    private void drawFigure(Form form, double u, double v, float partial, int x, int y, int width, int height) {
        long now = LatteModels.clock(partial);
        if (displayed != model || shown != form) {
            displayed = model;
            shown = form;
            entered = now;
            dragButton = -1;
            rotation = 0;
            model.enterBook();
        }
        boolean live = !preview && LatteClient.view() != null && form == LatteClient.view().appearance;
        LattePose pose = live ? LatteClient.pose() : LattePose.IDLE;
        if (preview && LatteClient.view() != null && LatteClient.bookReplyVisible()) {
            if (LatteClient.pose() == LattePose.WIN && LatteClient.view().form == form) pose = LattePose.WIN;
            if (LatteClient.pose() == LattePose.BOW && LatteClient.view().appearance == form) pose = LattePose.BOW;
        }
        double reach = switch (pose) {
            case IDLE -> preview ? .6 : 1;
            case WALK, RUN, SEATED -> .55;
            case LISTEN -> .15;
            default -> 0;
        };
        // Let the clip lead on entry and while turning. Never pull the face back around to the viewer.
        double turn = Math.abs(Math.IEEEremainder(rotation, 360));
        double fade = Math.min(1, Math.max(0, (now - entered) / (TimelineTimebase.UNITS_PER_SECOND * .45)));
        reach *= fade * fade * (3 - 2 * fade) * Math.max(0, 1 - turn / 50);
        double eyes = pose.seated() ? .51 : form == Form.KITTEN ? .39 : .34;
        // The rig faces +Z. Positive yaw turns right, positive pitch looks down.
        float yaw = (float) (reach * (17 * Math.tanh((u - .5) * 1.6) - LatteModels.BOOK_YAW));
        float pitch = (float) (reach * 8 * Math.tanh((v - eyes) * 2) - 2 * (1 - fade));
        boolean interested = share && turn < 12 && LatteCompanion.interested(LatteCompanion.gearPrompt());
        LatteModels
            .portrait(model, form.ordinal(), pose, interested, yaw, pitch, partial, rotation, x, y, width, height);
    }

    @Override
    public boolean canHover() {
        return model != null;
    }

    @Override
    public Result onMousePressed(int button) {
        if (model == null || button != 0 && button != 1) return Result.IGNORE;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) return Result.IGNORE;
        if (mc.thePlayer.inventory.getItemStack() != null) {
            if (!share) return Result.IGNORE;
            if (button == 0) LatteCompanion.shareInBook();
            return Result.SUCCESS;
        }
        dragButton = button;
        dragStart = getContext().getAbsMouseX();
        dragTop = getContext().getAbsMouseY();
        moved = false;
        startAngle = rotation;
        return Result.SUCCESS;
    }

    @Override
    public void onMouseDrag(int button, long time) {
        if (button != dragButton) return;
        int dx = getContext().getAbsMouseX() - dragStart;
        moved |= Math.abs(dx) > 2 || Math.abs(getContext().getAbsMouseY() - dragTop) > 2;
        int travel = Integer.signum(dx) * Math.max(0, Math.abs(dx) - 2);
        rotation = (startAngle + 180F * travel / dragWidth) % 360F;
    }

    @Override
    public boolean onMouseRelease(int button) {
        if (button != dragButton) return false;
        dragButton = -1;
        Runnable action = button == 0 ? conversation : pet;
        if (!moved && action != null
            && isHovering()
            && Math.abs(getContext().getAbsMouseX() - dragStart) <= 2
            && Math.abs(getContext().getAbsMouseY() - dragTop) <= 2) action.run();
        return true;
    }

    @Override
    public void dispose() {
        if (displayed == model) displayed = null;
        if (model != null) model.close();
        super.dispose();
    }
}
