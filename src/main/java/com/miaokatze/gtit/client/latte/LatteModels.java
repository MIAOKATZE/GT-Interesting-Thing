// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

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
    private static final ResourceLocation ATLAS = new ResourceLocation("gtit", "textures/blocks/latte/materials.png");
    private static final ModelCache<Integer, LatteRig> RIGS = new ModelCache<>(LatteRig.NAMES.length, unused -> {});
    private static final boolean[] FAILED = new boolean[LatteRig.NAMES.length];
    private static final Map<Integer, Slot> ACTORS = new HashMap<>();
    private static final Slot PORTRAIT = new Slot();
    private static final Slot[] CARDS = new Slot[Form.values().length];
    private static final SceneSnapshot EMPTY = new SceneSnapshot("gtit.latte", 0, 0, Collections.emptyList());
    private static MiaoVisionRenderer renderer;
    private static LattePawKey pawKey;
    private static boolean missingKey;

    private LatteModels() {}

    static void install() {
        RenderingRegistry.registerEntityRenderingHandler(LatteActor.class, new ActorRenderer());
        RenderingRegistry.registerBlockHandler(new LatteCarton());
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
        pawKey = null;
        missingKey = false;
        for (Slot card : CARDS) if (card != null) card.close();
        RIGS.clear();
        java.util.Arrays.fill(FAILED, false);
        if (renderer != null) renderer.close();
        renderer = null;
    }

    static void reloadCarton() {
        try {
            LatteCarton.bake(RIGS.getOrLoad(0, LatteModels::load));
        } catch (IOException | RuntimeException failure) {
            LatteCarton.bake(null);
            GTInterestingThing.LOG.warn("No kitten model for placed cat boxes, using the block faces", failure);
        }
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

    /** Share the cursor's immutable switch geometry, never its pose or keyboard event stream. */
    static LattePawKey pawKey() {
        if (pawKey == null && !missingKey) {
            try {
                int form = LatteClient.view() == null ? 0 : LatteClient.view().appearance.ordinal();
                int id = LatteRig.CURSOR_BASE + LatteCursorSettings.current()
                    .shape(form);
                pawKey = new LattePawKey(RIGS.getOrLoad(id, LatteModels::load));
            } catch (IOException | RuntimeException e) {
                missingKey = true;
                GTInterestingThing.LOG.warn("Unable to load Latte's portrait key", e);
            }
        }
        return pawKey;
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

    /** Keep the full lens while the portrait slips through the bottom edge of the framebuffer. */
    static boolean depart(int style, LattePose pose, float phase, int x, int y, int width, int height) {
        if (x < 0 || width < 2 || height < 2 || y <= -height || !Float.isFinite(phase) || !PORTRAIT.bind(style))
            return false;
        LatteRig rig = PORTRAIT.instance.resource();
        if (PORTRAIT.strike == null) PORTRAIT.strike = new LatteMotion(rig);
        boolean seated = pose.seated() || pose == LattePose.SIT;
        PORTRAIT.strike.depart(rig, PORTRAIT.instance.pose(), seated, phase);
        SceneBounds bounds = PORTRAIT.bust(pose);
        if (pose == LattePose.SIT || pose == LattePose.RISE) {
            double end = PORTRAIT.bust(seated ? LattePose.SEATED : LattePose.IDLE).minY;
            double bottom = bounds.minY + (end - bounds.minY) * LatteScroll.smooth(phase / .24);
            bounds = new SceneBounds(-9, bottom, -8, 9, bottom + 22, 8);
        }
        if (renderer == null) renderer = new MiaoVisionRenderer();
        SceneViewport viewport = new SceneViewport(x, Math.max(0, y), width, height);
        PORTRAIT.departure = viewport;
        PORTRAIT.grasp = phase >= LattePawKey.GRASP && rig.palm >= 0 && PORTRAIT.strike.visible[rig.palm] ? pawKey()
            : null;
        PORTRAIT.bottom = y;
        PORTRAIT.submitted = false;
        try {
            renderer
                .render(EMPTY, bounds, viewport, new SceneCamera(9, 3.5, 1.73), PORTRAIT, ScenePresentation.VISIBLE);
            return PORTRAIT.submitted;
        } finally {
            PORTRAIT.departure = null;
            PORTRAIT.grasp = null;
        }
    }

    static void thumbnail(Form form, int x, int y, int width, int height) {
        int style = form.ordinal();
        if (CARDS[style] == null) CARDS[style] = new Slot(true);
        portrait(CARDS[style], style, LattePose.IDLE, false, 0, 0, 0, 0, x, y, width, height);
    }

    static boolean portrait(Slot slot, int style, LattePose pose, boolean interested, float yaw, float pitch,
        float partial, float rotation, int x, int y, int width, int height) {
        // The unfolding cardboard belongs only to the world. An early handbook open shows her standing.
        if (pose == LattePose.EMERGE) pose = LattePose.IDLE;
        if (x < 0 || y < 0
            || width < 2
            || height < 2
            || !slot.prepare(
                style,
                pose,
                0,
                yaw,
                pitch,
                partial,
                LatteClient.elapsed(pose),
                interested,
                slot.batches == null))
            return false;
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

    static boolean project(Slot slot, LatteProjection.Lens lens, SceneViewport viewport, int material) {
        if (renderer == null) renderer = new MiaoVisionRenderer();
        slot.lens = lens;
        slot.material = material;
        slot.submitted = false;
        try {
            renderer.render(EMPTY, lens.bounds, viewport, lens.camera, slot, ScenePresentation.VISIBLE);
            return slot.submitted;
        } finally {
            slot.lens = null;
            slot.material = 0;
        }
    }

    static final class Slot implements SceneModelResolver {

        private static final SceneBounds BUST = new SceneBounds(-9, 14, -8, 9, 36, 8);
        private static final SceneBounds LAP = new SceneBounds(-9, 6, -8, 9, 28, 8);
        private static final SceneBounds REST = new SceneBounds(-9, 4.8, -8, 9, 26.8, 8);
        private static final SceneBounds STANDING = new SceneBounds(-10, 0, -10, 10, 35.5, 10);

        private final MiaoVisonLiteMaterialBatch[] batches;
        private int style = -1;
        private ModelInstance<LatteRig, LatteMotion> instance;
        private LatteMotion strike;
        private SceneViewport departure;
        private LattePawKey grasp;
        private int bottom;
        private boolean entering;
        private boolean eating;
        private LatteProjection.Lens lens;
        private boolean submitted;
        private int material;
        private int legend;
        private LatteKeyLegend.Bounds print;

        void legend(int code) {
            legend(code, null);
        }

        void legend(int code, LatteKeyLegend.Bounds bounds) {
            legend = code;
            print = bounds;
        }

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
            strike = null;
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
            if (row < 0 || row >= rig.cursor.length || rig.cursor[row] == null) return null;
            LatteMotion motion = instance.pose();
            motion.cursor(rig, rig.cursor[row], phase, yaw, pitch, turn);
            return motion;
        }

        LatteMotion perform(int form, LatteProjection projection, LatteActorPose.Frame frame) {
            if (!bind(form)) return null;
            LatteRig rig = instance.resource();
            if (frame.row < 0 || frame.row >= rig.cursor.length || rig.cursor[frame.row] == null) return null;
            if (rig.joints == null) {
                float turn = Float.isFinite(frame.heading) ? frame.heading - projection.views[frame.row].yaw : 0;
                return animate(form, frame.row, frame.phase, frame.yaw, frame.pitch, turn);
            }
            LatteMotion motion = instance.pose();
            motion.articulate(rig, projection, frame);
            return motion;
        }

        LatteMotion forecast(int form, int row) {
            return bind(form) ? landing(row) : null;
        }

        /** A single forecast at the start of a stroke. Never alter the visible pose or its clock. */
        LatteMotion landing(int row) {
            LatteRig rig = instance.resource();
            if (row < 0 || row >= rig.cursor.length || rig.cursor[row] == null) return null;
            if (strike == null) strike = new LatteMotion(rig);
            strike.cursor(rig, rig.cursor[row], LatteGesture.CONTACT, 0, 0);
            return strike;
        }

        boolean prepare(int form, LattePose pose, int outfit, float yaw, float pitch, float partial, int leadTicks,
            boolean interested, boolean live) {
            return prepare(form, pose, outfit, yaw, pitch, partial, leadTicks, interested, live, null);
        }

        private boolean prepare(int form, LattePose pose, int outfit, float yaw, float pitch, float partial,
            int leadTicks, boolean interested, boolean live, LatteActor actor) {
            if (batches != null && !entering && style == form && instance != null && instance.valid()) return true;
            if (!bind(form)) return false;
            LatteMotion motion = instance.pose();
            LatteRig rig = instance.resource();
            long now = clock(partial);
            if (actor != null && form < LatteRig.TABBY_RIG) {
                if (motion.battle == null) motion.battle = new LatteBattlePose(rig);
                int kind = actor.aidKind();
                if (kind == 0) motion.battle.aid.sample(0, 0, false, 0);
                else motion.battle.aid.sample(kind, actor.aidAge() + partial, actor.aidAlert(), actor.aidTurn());
                float turn = MathHelper.wrapAngleTo180_float(actor.prevRotationYaw - actor.rotationYaw);
                if (pose == LattePose.RESCUE && !motion.battle.aid.arrival()) pose = LattePose.IDLE;
                if (live && (actor.combatBeat() == LatteActor.Beat.EASE || kind == 4)) {
                    Entity owner = Minecraft.getMinecraft().thePlayer;
                    if (owner != null) turn = MathHelper.wrapAngleTo180_float(
                        actor.rotationYaw
                            + (float) Math.toDegrees(Math.atan2(owner.posX - actor.posX, owner.posZ - actor.posZ)));
                }
                // The server's attack cue replaces locomotion. Recover the stride under an armed action.
                if (pose == LattePose.ATTACK && actor.combatBeat() != LatteActor.Beat.NONE
                    && actor.combatGrip() != LatteActor.Grip.EMPTY) {
                    pose = !actor.onGround && actor.motionY > .14 ? LattePose.JUMP
                        : actor.limbSwingAmount > .72F ? LattePose.RUN
                            : actor.limbSwingAmount > .13F ? LattePose.WALK : LattePose.IDLE;
                }
                pose = motion.battle.begin(
                    pose,
                    now,
                    actor.combatSignal(),
                    actor.combatBeat(),
                    actor.combatGrip(),
                    actor.trainingStyle(),
                    actor.windupTicks(),
                    actor.rotationPitch,
                    turn,
                    actor.hurtTime <= 0 ? 0 : (actor.hurtTime - partial) / Math.max(1, actor.maxHurtTime));
                if (motion.battle.grip == LatteActor.Grip.GUN) motion.battle.gun.track(actor, partial);
                if (motion.battle.beat != LatteActor.Beat.NONE) leadTicks = 0;
            }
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
            if (this == PORTRAIT) {
                boolean react = LatteCursorSettings.current().portraitMotion;
                motion.mounted(react ? form : -1);
                if (!react) {
                    yaw = pitch = 0;
                    interested = false;
                }
            }
            if (live) LatteClient.emote(motion.face, form, pose, partial);
            else motion.face.rest();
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
            if (departure != null) {
                // MiaoVision owns the scissor and saves the viewport around this callback. Only GL's
                // origin can pass below zero. A shorter viewport would visibly squash her ears.
                if (bottom < 0) GL11.glViewport(departure.x, bottom, departure.width, departure.height);
                draw(strike, 1F, null, null);
            } else draw(1F, eating && LatteClient.view() != null ? LatteClient.view().serving : null);
        }

        void draw(float light, ItemStack serving) {
            draw(instance.pose(), light, serving, null);
        }

        private void draw(LatteMotion motion, float light, ItemStack serving, ItemStack weapon) {
            LatteRig rig = instance.resource();
            GL11.glPushAttrib(
                GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT
                    | GL11.GL_CURRENT_BIT
                    | GL11.GL_COLOR_BUFFER_BIT
                    | GL11.GL_DEPTH_BUFFER_BIT);
            try {
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glDisable(GL11.GL_CULL_FACE);
                GL11.glEnable(GL11.GL_TEXTURE_2D);
                if (material != 0) {
                    // Core clears the previous program when it sets up the scene camera.
                    // Bind inside that scope so the thin shell can keep sub-cutout opacity.
                    GL20.glUseProgram(material);
                    GL11.glDisable(GL11.GL_ALPHA_TEST);
                } else {
                    GL11.glEnable(GL11.GL_ALPHA_TEST);
                    GL11.glAlphaFunc(GL11.GL_GREATER, 0.45F);
                }
                GL11.glEnable(GL11.GL_DEPTH_TEST);
                GL11.glDepthMask(true);
                GL11.glColor4f(1, 1, 1, 1);
                for (int pass = 0; pass < 2; pass++) drawPass(rig, motion, pass, light);
                if (serving != null) LatteBite.draw(rig, motion, serving);
                else if (weapon != null && motion.battle != null) LatteBite.held(rig, motion, weapon);
                if (grasp != null) grasp.held(rig, motion);
            } finally {
                if (material != 0) GL20.glUseProgram(0);
                GL11.glPopAttrib();
            }
        }

        /** Only the fixed card poses retain geometry. Live poses always submit their current transforms. */
        private void drawPass(LatteRig rig, LatteMotion motion, int pass, float light) {
            Tessellator tess = Tessellator.instance;
            boolean toy = style >= LatteRig.TOY_BASE && style < LatteRig.CHEST;
            MiaoVisonLiteMaterialBatch.Frame frame = null;
            int vertices = 0;
            for (int i = 0; i < rig.bones.length; i++) {
                LatteRig.Bone bone = rig.bones[i];
                if (!motion.visible[i] || (toy ? bone.film : bone.palette) != (pass == 1) || bone.mesh.length == 0)
                    continue;
                if (vertices == 0) {
                    Minecraft.getMinecraft()
                        .getTextureManager()
                        .bindTexture(
                            !toy && pass == 1 ? (style >= LatteRig.CURSOR_BASE ? LatteRig.PAW_PALETTE : ATLAS)
                                : rig.texture);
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
                int kind = material != 0 && rig.joints != null ? rig.joints.material[i] : -1;
                vertices += geometry(tess, motion.transforms, i * 12, bone, light, lens, toy, kind, legend, print);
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

    private static int geometry(Tessellator tess, float[] m, int o, LatteRig.Bone bone, float light,
        LatteProjection.Lens lens, boolean toy, int kind, int legend, LatteKeyLegend.Bounds print) {
        float[] mesh = bone.mesh;
        boolean film = bone.film;
        LatteRig.KeyTop top = bone.keyTop;
        boolean wide = bone.modifier == LatteRig.Bone.WIDE;
        float[] mark = legend == 0 || top == null ? null : LatteKeyLegend.get(legend, wide);
        int end = mark == null ? mesh.length : top.emblem;
        float a = m[o], b = m[o + 1], c = m[o + 2], tx = m[o + 3];
        float d = m[o + 4], e = m[o + 5], f = m[o + 6], ty = m[o + 7];
        float g = m[o + 8], h = m[o + 9], i = m[o + 10], tz = m[o + 11];
        for (int j = 0; j < end; j += LatteRig.FACE) {
            float nx = mesh[j], ny = mesh[j + 1], nz = mesh[j + 2];
            if (toy || kind >= 0) {
                if (!film) normal(tess, a * nx + b * ny + c * nz, d * nx + e * ny + f * nz, g * nx + h * ny + i * nz);
            } else {
                float l = lens != null
                    ? lens.light(a * nx + b * ny + c * nz, d * nx + e * ny + f * nz, g * nx + h * ny + i * nz)
                    : light * Math.min(
                        1.14F,
                        Math.max(
                            .46F,
                            .83F + .18F * (d * nx + e * ny + f * nz)
                                + .09F * ((g - a) * nx + (h - b) * ny + (i - c) * nz)));
                int gray = Math.min(255, (int) (l * 255));
                tess.setColorOpaque(gray, gray, gray);
            }
            for (int k = j + 3; k < j + LatteRig.FACE; k += 5) {
                float x = mesh[k], y = mesh[k + 1], z = mesh[k + 2];
                // The swatch supplies colour. Preserve local coordinates in the otherwise unused RGB
                // stream so fibres rotate with the feather and yarn instead of sliding over the surface.
                if (toy) tess.setColorOpaque(channel(x), channel(y), channel(z));
                else if (kind >= 0) tess.setColorOpaque(channel(x), channel(y), kind);
                if (film) {
                    // The shell and each bead are local spheres. Use the cofactor matrix so the
                    // reflection stays round even while the palm squashes a non-uniformly scaled bone.
                    float sx = (e * i - f * h) * x + (f * g - d * i) * y + (d * h - e * g) * z;
                    float sy = (c * h - b * i) * x + (a * i - c * g) * y + (b * g - a * h) * z;
                    float sz = (b * f - c * e) * x + (c * d - a * f) * y + (a * e - b * d) * z;
                    normal(tess, sx, sy, sz);
                }
                tess.addVertexWithUV(
                    a * x + b * y + c * z + tx,
                    d * x + e * y + f * z + ty,
                    g * x + h * y + i * z + tz,
                    mesh[k + 3],
                    mesh[k + 4]);
            }
        }
        int vertices = end / LatteRig.FACE * 4;
        if (mark == null) return vertices;
        // Replace the relief instead of layering over it. Reuse the cap's pose, swatch and
        // depth pass so the paws naturally pass in front of the print as the key travels.
        if (kind >= 0) tess.setColorOpaque(128, 128, 32);
        else tess.setColorOpaque(212, 212, 212);
        float yaw = lens == null ? 0 : lens.yaw * .008F;
        for (int j = 0; j < mark.length; j += 4) {
            for (int p = 0; p < 4; p++) {
                float x = (wide ? .54F : .9F) * mark[j + (p >= 2 ? 2 : 0)];
                float v = mark[j + (p == 1 || p == 2 ? 3 : 1)];
                // Set the print ahead of the paws. Correct the foreshortened outer
                // letters on the concave keys. The wide symbol rests on a flat plane.
                float z = wide ? .47F * v + .5F : .5F * v + .35F;
                if (!wide) z = Math.min(.98F, z + .16F * LatteRig.KeyTop.curve(x, z) + yaw * x);
                float y = top.height(x, z);
                x *= top.width;
                z *= top.depth;
                float vx = a * x + b * y + c * z + tx;
                float vy = d * x + e * y + f * z + ty;
                float vz = g * x + h * y + i * z + tz;
                if (print != null) print.include(lens, vx, vy, vz);
                tess.addVertexWithUV(vx, vy, vz, top.u, top.v);
            }
        }
        return vertices + mark.length;
    }

    private static int channel(float coordinate) {
        return Math.max(0, Math.min(255, Math.round(128 + coordinate * 4)));
    }

    private static void normal(Tessellator tess, float x, float y, float z) {
        float s = 1F / (float) Math.sqrt(Math.max(1e-10F, x * x + y * y + z * z));
        tess.setNormal(x * s, y * s, z * s);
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
            boolean opening = actor.pose() == LattePose.EMERGE;
            float align = opening ? MathHelper.wrapAngleTo180_float(actor.boxYaw() - yaw) : 0;
            if (!slot.prepare(
                rigId,
                actor.pose(),
                actor.outfit(),
                align,
                actor.rotationPitch * .4F,
                partial,
                owned ? LatteClient.elapsed(actor.pose()) : 0,
                false,
                owned,
                actor)) {
                func_147906_a(actor, actor.getCommandSenderName(), x, y + actor.height, z, 48);
                return;
            }
            float age = opening ? slot.instance.pose()
                .elapsedTicks() : 0;
            float height = opening && rigId == 0 ? LatteRig.openingHeight(age) : LatteRig.visualHeight(rigId);
            float scale = height / slot.instance.resource().height;
            LatteBattlePose battle = slot.instance.pose().battle;
            if (battle != null) yaw = battle.aid.orient(yaw, clock(partial));
            GL11.glPushMatrix();
            try {
                GL11.glTranslated(x, y, z);
                if (opening) {
                    // The box stays on the block grid as she peeks out. Only swivel after the walls fold.
                    float blend = (float) LatteScroll.smooth(
                        (age - LattePose.EMERGE_RELEASE) / (LattePose.EMERGE_TICKS - LattePose.EMERGE_RELEASE - 1));
                    yaw += (1 - blend) * align;
                }
                GL11.glRotatef(-yaw, 0, 1, 0);
                GL11.glScalef(scale, scale, scale);
                slot.draw(
                    slot.instance.pose(),
                    actor.hurtTime > 0 ? .83F : 1F,
                    slot.eating ? actor.serving() : null,
                    actor.combatItem());
            } finally {
                GL11.glPopMatrix();
            }
            if (owned)
                LatteClient.worldReply(actor, x, y, z, height, renderManager.playerViewY, renderManager.playerViewX);
            if (actor.pose() == LattePose.RESCUE && battle != null && battle.aid.arrival()) {
                LatteTotem.summon(
                    actor,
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
