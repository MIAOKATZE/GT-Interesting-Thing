// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.io.IOException;
import java.io.InputStream;
import java.nio.IntBuffer;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LatteActor;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.api.animation.TimelineTimebase;
import com.miaokatze.miaokatzecore.api.miaovision.SceneBounds;
import com.miaokatze.miaokatzecore.api.miaovision.ScenePresentation;
import com.miaokatze.miaokatzecore.api.miaovision.SceneSnapshot;
import com.miaokatze.miaokatzecore.client.miaomodel.ModelCache;
import com.miaokatze.miaokatzecore.client.miaomodel.ModelInstance;
import com.miaokatze.miaokatzecore.client.miaovision.MiaoVisionRenderer;
import com.miaokatze.miaokatzecore.client.miaovision.SceneCamera;
import com.miaokatze.miaokatzecore.client.miaovision.SceneModelResolver;
import com.miaokatze.miaokatzecore.client.miaovision.SceneViewport;
import com.miaokatze.miaokatzecore.client.miaovisonlite.MiaoVisonLiteMaterialBatch;

import cpw.mods.fml.client.registry.RenderingRegistry;

/** Shared immutable MiaoModel resources. No shared animation clocks, entities or inventory mutation for HUD draws. */
final class LatteModels {

    static final float BOOK_YAW = 3F;
    private static final ResourceLocation ATLAS = new ResourceLocation("gtit", "textures/latte/materials.png");
    private static final ResourceLocation SWATCHES = new ResourceLocation("gtit", "textures/latte/paw.png");
    private static final ModelCache<Integer, LatteRig> RIGS = new ModelCache<>(LatteRig.NAMES.length, unused -> {});
    private static final boolean[] FAILED = new boolean[LatteRig.NAMES.length];
    private static final Map<Integer, Slot> ACTORS = new HashMap<>();
    private static final Slot PORTRAIT = new Slot();
    private static final Slot[] CARDS = new Slot[Form.values().length];
    private static final SceneSnapshot EMPTY = new SceneSnapshot("gtit.latte", 0, 0, Collections.emptyList());
    private static MiaoVisionRenderer renderer;

    private LatteModels() {}

    static void install() {
        RenderingRegistry.registerEntityRenderingHandler(LatteActor.class, new ActorRenderer());
    }

    static void prune() {
        Iterator<Map.Entry<Integer, Slot>> iter = ACTORS.entrySet()
            .iterator();
        while (iter.hasNext()) {
            Map.Entry<Integer, Slot> e = iter.next();
            if (Minecraft.getMinecraft().theWorld.getEntityByID(e.getKey()) instanceof LatteActor) continue;
            e.getValue()
                .close();
            iter.remove();
        }
    }

    static void clear() {
        for (Slot value : ACTORS.values()) value.close();
        ACTORS.clear();
        PORTRAIT.close();
        for (Slot card : CARDS) if (card != null) card.close();
        RIGS.clear();
        java.util.Arrays.fill(FAILED, false);
        if (renderer != null) renderer.close();
        renderer = null;
    }

    private static LatteRig load(Integer id) throws IOException {
        ResourceLocation path = new ResourceLocation("gtit", "latte/" + LatteRig.NAMES[id] + ".ltv");
        try (InputStream input = Minecraft.getMinecraft()
            .getResourceManager()
            .getResource(path)
            .getInputStream()) {
            return LatteRig.read(id, input);
        }
    }

    static long clock(float partial) {
        Entity player = Minecraft.getMinecraft().thePlayer;
        return player == null ? 0
            : TimelineTimebase.fromLegacyTicks20(player.ticksExisted)
                + (long) (partial * TimelineTimebase.UNITS_PER_LEGACY_TICK_20HZ);
    }

    /** Coordinates are framebuffer pixels with a bottom-left origin. */
    static boolean portrait(int style, LattePose pose, boolean interested, float yaw, float pitch, float partial, int x,
        int y, int width, int height) {
        return portrait(PORTRAIT, style, pose, interested, yaw, pitch, partial, 0, x, y, width, height);
    }

    static void thumbnail(Form form, int x, int y, int width, int height) {
        int style = form.ordinal();
        if (CARDS[style] == null) CARDS[style] = new Slot(true);
        portrait(CARDS[style], style, LattePose.IDLE, false, 0, 0, 0, 0, x, y, width, height);
    }

    static boolean portrait(Slot slot, int style, LattePose pose, boolean interested, float yaw, float pitch,
        float partial, float rotation, int x, int y, int width, int height) {
        if (x < 0 || y < 0
            || width < 2
            || height < 2
            || !slot.prepare(style, pose, 0, yaw, pitch, partial, LatteClient.elapsed(pose), interested)) return false;
        if (renderer == null) renderer = new MiaoVisionRenderer();
        boolean book = slot != PORTRAIT && slot.batches == null;
        SceneBounds bounds = book ? Slot.STANDING : slot.bust(pose);
        // Keep the whole silhouette inside the viewport even halfway through a turn on a narrow page.
        double aspect = (double) width / height;
        // A 10:9 portrait shows the upper 20.7 units and leaves a little air beyond both waving sleeves.
        double zoom = book ? 1.30 / Math.min(1, Math.max(.68, aspect)) : 1.73;
        renderer.render(
            EMPTY,
            bounds,
            new SceneViewport(x, y, width, height),
            new SceneCamera(book ? BOOK_YAW + rotation : 9, book ? 1.5 : 3.5, zoom),
            slot,
            ScenePresentation.VISIBLE);
        return true;
    }

    static boolean project(Slot slot, LatteProjection.Lens lens, SceneViewport viewport, int cutoff) {
        if (renderer == null) renderer = new MiaoVisionRenderer();
        slot.lens = lens;
        slot.crop = cutoff;
        slot.viewport = viewport;
        slot.submitted = false;
        try {
            renderer.render(EMPTY, lens.bounds, viewport, lens.camera, slot, ScenePresentation.VISIBLE);
            return slot.submitted;
        } finally {
            slot.lens = null;
            slot.viewport = null;
            slot.crop = 0;
        }
    }

    static final class Slot implements SceneModelResolver {

        private static final IntBuffer CLIP = BufferUtils.createIntBuffer(16);
        private static final SceneBounds BUST = new SceneBounds(-9, 14, -8, 9, 36, 8);
        private static final SceneBounds LAP = new SceneBounds(-9, 6, -8, 9, 28, 8);
        private static final SceneBounds REST = new SceneBounds(-9, 4.8, -8, 9, 26.8, 8);
        private static final SceneBounds STANDING = new SceneBounds(-10, 0, -10, 10, 35.5, 10);

        private final MiaoVisonLiteMaterialBatch[] batches;
        private int style = -1;
        private ModelInstance<LatteRig, LatteMotion> instance;
        private boolean entering;
        private boolean eating;
        private LatteProjection.Lens lens;
        private SceneViewport viewport;
        private boolean submitted;
        private int crop;

        Slot() {
            this(false);
        }

        private Slot(boolean still) {
            batches = still ? new MiaoVisonLiteMaterialBatch[2] : null;
        }

        void enterBook() {
            // The resource stays cached. Don't carry a hidden page's gaze or half-finished action into a new visit.
            entering = true;
        }

        void close() {
            if (batches != null) {
                for (int i = 0; i < batches.length; i++) {
                    if (batches[i] != null) batches[i].close();
                    batches[i] = null;
                }
            }
            if (instance != null) instance.close();
            instance = null;
            style = -1;
        }

        private SceneBounds bust(LattePose pose) {
            if (!pose.seated() && pose != LattePose.SIT && pose != LattePose.RISE) return BUST;
            SceneBounds lower = style == Form.SOLDIER.ordinal() ? REST : LAP;
            if (pose.seated()) return lower;
            double t = Math.min(
                1,
                instance.pose()
                    .elapsedTicks() * TimelineTimebase.UNITS_PER_LEGACY_TICK_20HZ
                    / (double) instance.resource().clips.get(pose).duration);
            t = t * t * (3 - 2 * t);
            double height = BUST.minY + (lower.minY - BUST.minY) * (pose == LattePose.RISE ? 1 - t : t);
            return new SceneBounds(-9, height, -8, 9, height + 22, 8);
        }

        private boolean bind(int form) {
            if (form < 0 || form >= FAILED.length || FAILED[form]) return false;
            if (entering || style != form || instance == null || !instance.valid()) {
                close();
                try {
                    LatteRig loaded = RIGS.getOrLoad(form, LatteModels::load);
                    instance = RIGS.instance(form, () -> new LatteMotion(loaded));
                    style = form;
                } catch (IOException | RuntimeException e) {
                    FAILED[form] = true;
                    GTInterestingThing.LOG.warn("Unable to load Latte model {}", LatteRig.NAMES[form], e);
                    return false;
                }
            }
            return true;
        }

        LatteMotion animate(int form, int row, double phase, float yaw, float pitch, float turn) {
            if (!bind(form)) return null;
            LatteRig rig = instance.resource();
            if (rig.cursor[row] == null) return null;
            LatteMotion motion = instance.pose();
            motion.cursor(rig, rig.cursor[row], phase, yaw, pitch, turn);
            return motion;
        }

        boolean prepare(int form, LattePose pose, int outfit, float yaw, float pitch, float partial, int leadTicks,
            boolean interested) {
            if (batches != null && !entering && style == form && instance != null && instance.valid()) return true;
            if (!bind(form)) return false;
            LatteMotion motion = instance.pose();
            LatteRig rig = instance.resource();
            long now = clock(partial);
            if (entering && pose == LattePose.IDLE) {
                // Start partway into the natural idle so the first blink follows shortly after she looks up.
                double phase = form <= Form.COMPANION.ordinal() ? .27 : .125;
                long lead = (long) (rig.clips.get(pose).duration * phase);
                motion.update(rig, pose, outfit, now - lead, yaw, pitch, 0, false);
            }
            entering = false;
            // The bite is authored against the mouth. Let the eyes return to the cursor after she swallows.
            eating = pose.eating() && rig.clips.get(pose) != rig.clips.get(LattePose.IDLE);
            if (eating) yaw = pitch = 0;
            motion.update(rig, pose, outfit, now, yaw, pitch, leadTicks, interested);
            return true;
        }

        @Override
        public ItemStack resolve(String id) {
            return null;
        }

        @Override
        public void beforeBodies(SceneSnapshot snapshot) {
            submitted = true;
            draw(1F, eating && LatteClient.view() != null ? LatteClient.view().serving : null);
        }

        void draw(float light, ItemStack serving) {
            LatteRig rig = instance.resource();
            LatteMotion motion = instance.pose();
            GL11.glPushAttrib(
                GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT
                    | GL11.GL_CURRENT_BIT
                    | GL11.GL_COLOR_BUFFER_BIT
                    | GL11.GL_DEPTH_BUFFER_BIT);
            try {
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glDisable(GL11.GL_CULL_FACE);
                GL11.glEnable(GL11.GL_TEXTURE_2D);
                GL11.glEnable(GL11.GL_ALPHA_TEST);
                GL11.glAlphaFunc(GL11.GL_GREATER, 0.45F);
                GL11.glEnable(GL11.GL_DEPTH_TEST);
                GL11.glDepthMask(true);
                GL11.glColor4f(1, 1, 1, 1);
                // Only the hands cross the top of the key. Keep the cuffs in front of its lip.
                if (crop > 0) {
                    GL11.glPushAttrib(GL11.GL_SCISSOR_BIT);
                    try {
                        // Core has already intersected the viewport with its parent. Only raise the lower edge.
                        GL11.glGetInteger(GL11.GL_SCISSOR_BOX, CLIP);
                        int floor = Math.max(CLIP.get(1), viewport.y + crop);
                        int remaining = Math.max(0, CLIP.get(1) + CLIP.get(3) - floor);
                        GL11.glScissor(CLIP.get(0), floor, CLIP.get(2), remaining);
                        for (int pass = 0; pass < 2; pass++) drawPass(rig, motion, pass, light, false);
                    } finally {
                        GL11.glPopAttrib();
                    }
                }
                for (int pass = 0; pass < 2; pass++) drawPass(rig, motion, pass, light, crop > 0);
                if (serving != null) LatteBite.draw(rig, motion, serving);
            } finally {
                GL11.glPopAttrib();
            }
        }

        /** Only the fixed card poses retain geometry. Live poses always submit their current transforms. */
        private void drawPass(LatteRig rig, LatteMotion motion, int pass, float light, boolean hands) {
            Tessellator tess = Tessellator.instance;
            MiaoVisonLiteMaterialBatch.Frame frame = null;
            int vertices = 0;
            for (int i = 0; i < rig.bones.length; i++) {
                LatteRig.Bone bone = rig.bones[i];
                if (!motion.visible[i] || bone.palette != (pass == 1) || bone.mesh.length == 0) continue;
                if (crop > 0 && (bone.modifier == 4) != hands) continue;
                if (vertices == 0) {
                    Minecraft.getMinecraft()
                        .getTextureManager()
                        .bindTexture(pass == 1 ? (style >= LatteRig.CURSOR_BASE ? SWATCHES : ATLAS) : rig.texture);
                    if (batches != null) frame = MiaoVisonLiteMaterialBatch.currentFrame(tess);
                    tess.startDrawingQuads();
                    if (frame != null && batches[pass] != null) {
                        if (batches[pass].replay(tess, frame)) return;
                        if (!batches[pass].belongsTo(frame)) {
                            batches[pass].close();
                            batches[pass] = null;
                        }
                    }
                }
                geometry(tess, motion.transforms, i * 12, bone.mesh, light, lens, style == LatteRig.FLAT_CAT);
                vertices += bone.mesh.length / LatteRig.FACE * 4;
            }
            if (vertices == 0) return;
            if (frame != null && batches[pass] == null) {
                batches[pass] = MiaoVisonLiteMaterialBatch.record(tess, frame, vertices);
                if (batches[pass] != null) {
                    batches[pass].draw();
                    return;
                }
            }
            tess.draw();
        }
    }

    private static void geometry(Tessellator tess, float[] m, int o, float[] mesh, float light,
        LatteProjection.Lens lens, boolean flat) {
        float a = m[o], b = m[o + 1], c = m[o + 2], tx = m[o + 3];
        float d = m[o + 4], e = m[o + 5], f = m[o + 6], ty = m[o + 7];
        float g = m[o + 8], h = m[o + 9], i = m[o + 10], tz = m[o + 11];
        for (int j = 0; j < mesh.length; j += LatteRig.FACE) {
            float nx = mesh[j], ny = mesh[j + 1], nz = mesh[j + 2];
            float l = flat ? 1F
                : lens != null
                    ? lens.light(a * nx + b * ny + c * nz, d * nx + e * ny + f * nz, g * nx + h * ny + i * nz)
                    : light * Math.min(
                        1.14F,
                        Math.max(
                            .46F,
                            .83F + .18F * (d * nx + e * ny + f * nz)
                                + .09F * ((g - a) * nx + (h - b) * ny + (i - c) * nz)));
            int gray = Math.min(255, (int) (l * 255));
            tess.setColorOpaque(gray, gray, gray);
            for (int k = j + 3; k < j + LatteRig.FACE; k += 5) {
                float x = mesh[k], y = mesh[k + 1], z = mesh[k + 2];
                tess.addVertexWithUV(
                    a * x + b * y + c * z + tx,
                    d * x + e * y + f * z + ty,
                    g * x + h * y + i * z + tz,
                    mesh[k + 3],
                    mesh[k + 4]);
            }
        }
    }

    private static final class ActorRenderer extends Render {

        ActorRenderer() {
            shadowSize = 0.38F;
        }

        @Override
        public void doRender(Entity entity, double x, double y, double z, float yaw, float partial) {
            if (!(entity instanceof LatteActor actor)) return;
            int form = actor.style();
            // The entity watcher keeps the historical tabby id. Only live companions consume rig slots.
            if (form != LatteActor.TABBY && (form < 0 || form >= LatteRig.TABBY_RIG)) return;
            if (LatteTotem.inTransit(actor)) return;
            Slot slot = ACTORS.computeIfAbsent(actor.getEntityId(), k -> new Slot());
            boolean owned = LatteClient.view() != null && LatteClient.view().actor == actor.getEntityId();
            int rigId = form == LatteActor.TABBY ? LatteRig.TABBY_RIG : form;
            if (!slot.prepare(
                rigId,
                actor.pose(),
                actor.outfit(),
                0,
                actor.rotationPitch * .4F,
                partial,
                owned ? LatteClient.elapsed(actor.pose()) : 0,
                false)) {
                func_147906_a(actor, actor.getCommandSenderName(), x, y + actor.height, z, 48);
                return;
            }
            float scale = LatteRig.visualHeight(rigId) / slot.instance.resource().height;
            GL11.glPushMatrix();
            try {
                GL11.glTranslated(x, y, z);
                GL11.glRotatef(-yaw, 0, 1, 0);
                GL11.glScalef(scale, scale, scale);
                slot.draw(actor.hurtTime > 0 ? .83F : 1F, slot.eating ? actor.serving() : null);
            } finally {
                GL11.glPopMatrix();
            }
            if (owned) LatteClient.worldReply(
                actor,
                x,
                y,
                z,
                scale * slot.instance.resource().height,
                renderManager.playerViewY,
                renderManager.playerViewX);
            if (actor.pose() == LattePose.RESCUE) {
                LatteTotem.summon(
                    actor.getEntityId(),
                    slot.instance.pose()
                        .elapsedTicks(),
                    x,
                    y,
                    z,
                    partial);
            }
        }

        @Override
        protected ResourceLocation getEntityTexture(Entity actor) {
            return ATLAS;
        }
    }
}
