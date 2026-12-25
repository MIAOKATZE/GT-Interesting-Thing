// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.particle.EntityCritFX;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LatteActor;
import com.miaokatze.gtit.latte.LattePose;

/** Purely visual. Never create a dropped item, decrement a stack or decide whether the player survives. */
final class LatteTotem {

    private static final ResourceLocation USE = new ResourceLocation("minecraft_1.21.10", "item.totem.use");
    private static final ResourceLocation IDOL = new ResourceLocation("gtit", "textures/latte/ward.png");
    private static final int IDOL_PIXELS = 16;
    static final int RELEASE = 13, CATCH = LattePose.TOTEM_CATCH;
    private static final int LIFE = 40;
    private static final int STATE = GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT
        | GL11.GL_CURRENT_BIT
        | GL11.GL_COLOR_BUFFER_BIT
        | GL11.GL_DEPTH_BUFFER_BIT
        | GL11.GL_LIGHTING_BIT;

    private static int age = -1;
    private static int rescuer;

    private LatteTotem() {}

    static void start(int actor) {
        rescuer = actor;
        age = 0;
    }

    static void reset() {
        age = -1;
    }

    static void tick(Minecraft mc) {
        if (age < 0) return;
        if (++age >= CATCH + LIFE) {
            reset();
            return;
        }
        if (age == CATCH) {
            ResourceLocation sound = mc.getSoundHandler()
                .getSound(USE) == null ? new ResourceLocation("random.levelup") : USE;
            mc.getSoundHandler()
                .playSound(PositionedSoundRecord.func_147674_a(sound, 1));
        }
        if (age < CATCH || age > CATCH + 12 || mc.gameSettings.particleSetting == 2) return;
        EntityPlayer player = mc.thePlayer;
        int count = mc.gameSettings.particleSetting == 1 ? 2 : 6;
        for (int i = 0; i < count; i++) {
            double a = (age * count + i) * 2.399963229728653;
            double x = Math.sin(a), z = Math.cos(a);
            EntityCritFX spark = new EntityCritFX(
                mc.theWorld,
                player.posX + .34 * x,
                player.boundingBox.minY + .25
                    + player.getRNG()
                        .nextDouble() * 1.3,
                player.posZ + .34 * z,
                x * .45,
                .35 + player.getRNG()
                    .nextDouble() * .3,
                z * .45);
            spark.setRBGColorF((i & 1) == 0 ? 1F : .26F, .93F, .21F);
            mc.effectRenderer.addEffect(spark.multipleParticleScaleBy(.45F));
        }
    }

    private static double element(float[] m, int o, float[] p) {
        return m[o] * p[0] + m[o + 1] * p[1] + m[o + 2] * (p[2] + 1.45) + m[o + 3];
    }

    /** Transform the actual palm socket from the animated rig, including body lean and forearm rotation. */
    static void hand(LatteRig rig, LatteMotion motion, LatteActor actor, double x, double y, double z, float yaw,
        float scale, float partial) {
        float t = actor != null && actor.getEntityId() == rescuer && age >= 0 ? age + partial : motion.elapsedTicks();
        if (t < 3 || t >= CATCH || (actor == null && t >= RELEASE) || rig.palm < 0 || !motion.visible[rig.palm]) return;
        Vec3 point = palm(rig, motion, x, y, z, yaw, scale);
        double f = smooth((t - RELEASE) / (CATCH - RELEASE));
        double arc = Math.sin(f * Math.PI);
        if (actor != null && f > 0) {
            String owner = actor.owner();
            for (Object candidate : actor.worldObj.playerEntities) {
                if (!(candidate instanceof EntityPlayer player) || !player.getUniqueID()
                    .toString()
                    .equals(owner)) continue;
                Vec3 look = player.getLook(partial);
                double tx = x + delta(player.lastTickPosX - actor.lastTickPosX, player.posX - actor.posX, partial);
                double ty = y + delta(player.lastTickPosY - actor.lastTickPosY, player.posY - actor.posY, partial)
                    + player.boundingBox.minY
                    - player.posY
                    + 1.55;
                double tz = z + delta(player.lastTickPosZ - actor.lastTickPosZ, player.posZ - actor.posZ, partial);
                fly(point, f, arc, tx, ty, tz, look);
                break;
            }
        }
        double size = (scale * 6 * (1 - f) + .24 * f) * smooth((t - 3) / 4);
        GL11.glPushAttrib(STATE);
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(point.xCoord, point.yCoord, point.zCoord);
            GL11.glRotatef(-yaw + (float) (360 * f), 0, 1, 0);
            GL11.glRotated(8 - 27 * arc, 0, 0, 1);
            GL11.glScaled(size, size, size);
            item(false);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    static Vec3 palm(LatteRig rig, LatteMotion motion, double x, double y, double z, float yaw, float scale) {
        float[] p = rig.bones[rig.palm].rest, m = motion.transforms;
        int o = 12 * rig.palm;
        double u = scale * element(m, o, p), v = scale * element(m, o + 4, p), w = scale * element(m, o + 8, p);
        double angle = Math.toRadians(-yaw);
        double px = x + u * Math.cos(angle) + w * Math.sin(angle);
        double py = y + v;
        double pz = z + w * Math.cos(angle) - u * Math.sin(angle);
        return Vec3.createVectorHelper(px, py, pz);
    }

    static void fly(Vec3 point, double f, double arc, double tx, double ty, double tz, Vec3 look) {
        // Swing outward on her right, keeping the face visible before the catch.
        point.xCoord += f * (tx + look.xCoord * .65 - point.xCoord) + .32 * arc * look.zCoord;
        point.yCoord += f * (ty + look.yCoord * .65 - point.yCoord) + .11 * arc;
        point.zCoord += f * (tz + look.zCoord * .65 - point.zCoord) - .32 * arc * look.xCoord;
    }

    private static double delta(double a, double b, float partial) {
        return a + (b - a) * partial;
    }

    static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /**
     * Forty ticks of screen-space activation after physical contact. Use the same gold relief throughout the flight and
     * catch.
     */
    static void overlay(int width, int height, float partial) {
        if (age < CATCH) return;
        double t = Math.min(1, (age - CATCH + partial) / LIFE);
        double pop = smooth(t * 5);
        double settle = Math.sin(Math.PI * Math.min(1, t * 2.8));
        double size = Math.min(height * .41, 112) * (.51 + .49 * pop + .32 * settle) * (1 - smooth((t - .77) / .23));
        GL11.glPushAttrib(STATE);
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(width * .5, height * .5, 90);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            if (Minecraft.getMinecraft().gameSettings.particleSetting != 2) sparks(t, height);
            GL11.glTranslated(
                (1 - pop) * width * .038,
                height * (.04 * (1 - pop) - .038 * settle + .012 * Math.sin(t * 9)),
                0);
            GL11.glRotated(14 * Math.cos(7 * t) * (1 - t), 0, 0, 1);
            GL11.glRotated(360 * smooth(t * 2.45) - 12 * Math.sin(11 * t), 0, 1, 0);
            GL11.glScaled(size, -size, size);
            item(true);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    /** Deterministic spray. No per-frame RNG and no ticking particles retained by the overlay. */
    private static void sparks(double t, int height) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        int count = Minecraft.getMinecraft().gameSettings.particleSetting == 0 ? 72 : 28;
        for (int i = 0; i < count; i++) {
            double k = (t - .014 * (i % 13)) * (1.1 + .09 * (i % 6));
            if (k < 0 || k >= 1) continue;
            double a = i * 2.399963229728653;
            double r = height * (.075 + (.31 + (i % 7) * .05) * (1 - (1 - k) * (1 - k)));
            double x = Math.cos(a) * r, y = Math.sin(a) * r + height * k * (.56 * k - .23);
            double d = Math.max(1.3, height * (.005 + .002 * (i % 4))) * (1 - k * .7);
            int color = (i % 4) < 2 ? 0xffdb45 : i % 4 == 2 ? 0x62ed3c : 0xd4ff6b;
            tess.setColorRGBA_I(color, (int) (251 * (1 - smooth((k - .56) / .44))));
            tess.addVertex(x - d, y, 0);
            tess.addVertex(x, y + d * 1.3, 0);
            tess.addVertex(x + d, y, 0);
            tess.addVertex(x, y - d * 1.3, 0);
        }
        tess.draw();
    }

    private static void item(boolean overlay) {
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(IDOL);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, .45F);
        if (!overlay) GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glTranslatef(-.5F, -.5F, .04F);
        ItemRenderer.renderItemIn2D(Tessellator.instance, 1, 0, 0, 1, IDOL_PIXELS, IDOL_PIXELS, .08F);
    }
}
