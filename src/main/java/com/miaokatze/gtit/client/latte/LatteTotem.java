// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import java.util.WeakHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LatteActor;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.View;
import com.miaokatze.gtit.latte.LattePose;

/** The server has already rescued the owner. No inventory, world time or survival state is changed here. */
final class LatteTotem {

    private static final ResourceLocation IDOL = new ResourceLocation("gtit", "textures/latte/ward.png");
    private static final int END = 29;
    static final int STATE = GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT
        | GL11.GL_CURRENT_BIT
        | GL11.GL_COLOR_BUFFER_BIT
        | GL11.GL_DEPTH_BUFFER_BIT
        | GL11.GL_LIGHTING_BIT;
    private static int age = -1;
    private static int rescuer, impacts;
    private static boolean shader;
    private static boolean cold = true;

    private LatteTotem() {}

    private static final WeakHashMap<LatteActor, Mark> MARKS = new WeakHashMap<>();
    private static View reply;
    private static boolean arrived, compact, delayed, sounded;
    private static int dimension;

    static void start(View state) {
        Minecraft mc = Minecraft.getMinecraft();
        delayed = state.cue == Cue.ARRIVAL;
        arrived = state.arrived && state.actor >= 0
            && mc.thePlayer != null
            && mc.thePlayer.dimension == state.dimension;
        rescuer = arrived ? state.actor : -1;
        dimension = mc.thePlayer == null ? 0 : mc.thePlayer.dimension;
        age = impacts = 0;
        sounded = false;
        shader = false;
        compact = !arrived || state.sheltered || LatteCamera.busy(mc) || LatteCursorSettings.current().reducedMotion;
        reply = arrived && !delayed && !compact && state.voice != 2 ? state : null;
        if (!delayed) LatteSound.rescue(0);
    }

    static boolean compact() {
        if (active() && !compact)
            compact = LatteCursorSettings.current().reducedMotion || LatteCamera.busy(Minecraft.getMinecraft());
        return compact;
    }

    static boolean cinematic() {
        return active() && age < LattePose.RESCUE_STAND && !compact();
    }

    // Never queue a late caption behind another conversation, a control input or an active fight.
    static View takeReply() {
        if (age != LattePose.RESCUE_STAND) return null;
        View pending = reply;
        reply = null;
        return compact() ? null : pending;
    }

    public static boolean shaderUsed() {
        return shader;
    }

    public static int worldImpact() {
        return impacts;
    }

    static void reset() {
        age = -1;
        reply = null;
        arrived = false;
        MARKS.clear();
        impacts = 0;
        shader = false;
    }

    static void reload() {
        LatteRadiance.reload();
        cold = true;
    }

    static void tick() {
        if (age < 0) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.thePlayer.dimension != dimension || !mc.thePlayer.isEntityAlive()) {
            reset();
            return;
        }
        if (++age >= (arrived ? END : 15)) {
            age = -1;
            reply = null;
            return;
        }
        if (compact()) reply = null;
        if (!arrived) return;
        // A missing actor must not produce a phantom landing.
        int wind = LattePose.RESCUE_LAND - 4;
        // Vanilla teleport interpolation can take three ticks. Allow one late sample, never a second one.
        if (!sounded && (age == wind || age == wind + 1) || age == 12) {
            if (!present(mc)) return;
            LatteActor actor = (LatteActor) mc.theWorld.getEntityByID(rescuer);
            if (actor.aidAlert()) reply = null;
            if (age < 12) {
                sounded = true;
                LatteSound.rescue(wind);
            } else if (!actor.aidAlert() && !compact) LatteSound.rescue(age);
        }
    }

    private static boolean present(Minecraft mc) {
        return mc.theWorld != null && mc.theWorld.getEntityByID(rescuer) instanceof LatteActor actor
            && actor.isEntityAlive()
            && actor.pose() == LattePose.RESCUE
            && actor.getDistanceSqToEntity(mc.thePlayer) <= 25;
    }

    static boolean needsScene() {
        return cold || active();
    }

    static void scene(float partial) {
        var settings = LatteCursorSettings.current();
        if (cold) {
            // The first owned HUD after resource reload pays the texture upload and driver compilation.
            cold = false;
            GL11.glPushAttrib(GL11.GL_TEXTURE_BIT);
            try {
                Minecraft.getMinecraft()
                    .getTextureManager()
                    .bindTexture(IDOL);
            } finally {
                GL11.glPopAttrib();
            }
            if (!active() && settings.glow && !settings.reducedMotion) LatteRadiance.prepare();
        }
        if (active() && arrived && !compact() && settings.glow && present(Minecraft.getMinecraft()))
            shader |= LatteRadiance.draw(age + partial);
    }

    static boolean active() {
        return age >= 0;
    }

    /** A same-world teleport is interpolated from the distant chair. Only show the actual arrival. */
    static boolean inTransit(LatteActor actor) {
        if (age < 0 || age >= LattePose.RESCUE_LAND || actor.getEntityId() != rescuer) return false;
        var player = Minecraft.getMinecraft().thePlayer;
        return age < 2 || player == null
            || player.getDistanceSqToEntity(actor) > 25
            || player.getDistanceSq(actor.lastTickPosX, actor.lastTickPosY, actor.lastTickPosZ) > 25;
    }

    /** A seal stays where she landed even if another creature nudges her. Do not retain world entities. */
    private static final class Mark {

        private final double x, y, z;
        private final int start;

        Mark(LatteActor actor) {
            start = actor.ticksExisted - actor.aidAge();
            x = actor.posX;
            y = actor.posY;
            z = actor.posZ;
        }
    }

    static void summon(LatteActor actor, float elapsed, double x, double y, double z, float partial) {
        if (elapsed < 0 || elapsed >= LattePose.RESCUE_STAND) return;
        boolean owner = actor.getEntityId() == rescuer && active();
        var settings = LatteCursorSettings.current();
        boolean full = settings.glow && !settings.reducedMotion;
        if (owner && full && elapsed >= LattePose.RESCUE_LAND) impacts = 1;
        Mark mark = MARKS.get(actor);
        if (mark == null || actor.ticksExisted - mark.start >= LattePose.RESCUE_STAND) {
            mark = new Mark(actor);
            MARKS.put(actor, mark);
        }
        double dx = mark.x - (actor.lastTickPosX + partial * (actor.posX - actor.lastTickPosX));
        double dy = mark.y - (actor.lastTickPosY + partial * (actor.posY - actor.lastTickPosY));
        double dz = mark.z - (actor.lastTickPosZ + partial * (actor.posZ - actor.lastTickPosZ));
        if (dx * dx + dy * dy + dz * dz > 25) return;
        LatteSeal.world(elapsed, x + dx, y + dy, z + dz, full, actor.style(), actor.aidKind() == 2);
    }

    static double ease(double f) {
        f = Math.max(0, Math.min(1, f));
        return f * f * (3 - 2 * f);
    }

    static void overlay(int width, int height, float partial) {
        if (age < 0 || height <= 0 || width <= 0) return;
        var settings = LatteCursorSettings.current();
        boolean simple = compact();
        float t = age + partial;
        boolean burst = !simple && arrived
            && settings.glow
            && present(Minecraft.getMinecraft())
            && t >= LattePose.RESCUE_LAND
            && t < LattePose.RESCUE_LAND + 16;
        if (!burst && t >= 20) return;
        GL11.glPushAttrib(STATE);
        GL11.glPushMatrix();
        try {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDepthMask(false);
            GL11.glTranslated(width * .5, height * .5, 0);
            if (!simple && settings.glow && Minecraft.getMinecraft().gameSettings.particleSetting != 2) {
                sparks(burst ? (t - LattePose.RESCUE_LAND) / 16. : t / 20., height, burst);
            }
            if (delayed || t >= 15) return;
            // It is already active on the first frame. It clears the sightline as she drops in.
            double retreat = ease((t - 2) / 6);
            double diameter = Math.min(width, height)
                * (simple ? .115 : (.20 + .027 * Math.sin(2.5 * ease(t / 3.5)) - .145 * retreat));
            diameter *= 1 - ease((t - 11) / 4.);
            if (diameter <= .25) return;
            GL11.glTranslated(0, -height * (simple ? .226 : .156 + .155 * retreat), 0);
            if (!simple) {
                GL11.glRotated(-8 * Math.cos(.40 * t) * (1 - retreat), 0, 0, 1);
                GL11.glRotated(15 * Math.cos(t * .63) + 44 * ease((t - 4.5) / 7.5), 0, 1, 0);
            }
            GL11.glScaled(diameter, -diameter, diameter);
            item();
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private static void sparks(double t, int height, boolean burst) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        Tessellator out = Tessellator.instance;
        out.startDrawingQuads();
        int count = Minecraft.getMinecraft().gameSettings.particleSetting == 0 ? 42 : 16;
        for (int i = 0; i < count; i++) {
            double f = (t - .009 * (i % 13)) * (1.12 + .085 * (i % 6));
            if (f < 0 || f >= 1) continue;
            double a = i * 2.3999632297;
            double r = height * ((burst ? .18 : .085) + (.28 + i % 8 * .062) * (2 * f - f * f));
            double dx = Math.cos(a), dy = Math.sin(a);
            // The returning knight occupies the lower centre. Throw sparks to her sides, leaving her eyes clear.
            if (burst && dy > 0 && Math.abs(dx) < .68) continue;
            double x = dx * r, y = dy * r + height * f * (.24 * f - .13);
            double w = Math.max(1.2, height * (.0035 + .0015 * (i % 4))) * (1 - f * .72);
            double l = w * (1.55 + (burst ? 7 : 5) * (1 - f));
            out.setColorRGBA_I(
                i % 5 == 1 ? 0x5ce4e6 : i % 3 == 0 ? 0xffa040 : 0xffea93,
                (int) (221 * (1 - ease((f - .36) / .64))));
            out.addVertex(x - dx * l, y - dy * l, 0);
            out.addVertex(x - dy * w, y + dx * w, 0);
            out.addVertex(x + dx * l, y + dy * l, 0);
            out.addVertex(x + dy * w, y - dx * w, 0);
        }
        out.draw();
    }

    private static void item() {
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(IDOL);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, .45F);
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glTranslatef(-.5F, -.5F, .04F);
        ItemRenderer.renderItemIn2D(Tessellator.instance, 1, 0, 0, 1, 16, 16, .08F);
    }
}
