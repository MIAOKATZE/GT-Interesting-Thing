// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.util.MovementInput;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import org.lwjgl.opengl.Display;

import com.miaokatze.gtit.latte.LatteActor;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.View;
import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.api.camera.CameraRay;
import com.miaokatze.miaokatzecore.client.camera.CameraSettings;
import com.miaokatze.miaokatzecore.client.camera.WorldCameras;

/** Brief, revocable shots. A higher priority camera always wins. Never moves the player. */
final class LatteCamera implements WorldCameras.Source {

    static final int END = LattePose.RESCUE_STAND;
    private static final CameraSettings SHOT = CameraSettings.builder()
        .guiPolicy(WorldCameras.GuiPolicy.RELEASE)
        .render(
            CameraSettings.Render.builder()
                .hideHand(true)
                .renderPlayerBody(true)
                .disableVanillaFrustum(true)
                .build())
        .build();
    private WorldCameras.Lease lease;
    private EntityPlayerSP owner;
    private String ownerId;
    private World world;
    private LatteActor subject;
    private int perspective;
    private int dimension;
    private int actor;
    private int age;
    private float yaw, pitch;
    private double bearing;
    private int side;

    void start(View state) {
        stop();
        Minecraft mc = Minecraft.getMinecraft();
        if (state.cue != Cue.RESCUE && state.cue != Cue.ARRIVAL || !state.arrived
            || state.sheltered
            || !state.camera
            || mc.theWorld == null
            || mc.thePlayer == null
            || mc.currentScreen != null
            || WorldCameras.currentOwnerId() != null) return;
        world = mc.theWorld;
        owner = mc.thePlayer;
        ownerId = owner.getUniqueID()
            .toString();
        dimension = state.dimension;
        perspective = mc.gameSettings.thirdPersonView;
        // The same client tick ends with tick() after LatteTotem.start() set age zero.
        age = -1;
        actor = state.actor;
        yaw = owner.rotationYaw;
        pitch = owner.rotationPitch;
    }

    void tick() {
        if (owner == null) return;
        if (++age >= END || LatteCursorSettings.current().reducedMotion || interrupted(Minecraft.getMinecraft())) {
            stop();
            return;
        }
        if (lease != null) {
            if (!lease.active() || !ready()) stop();
            return;
        }
        // The cue may beat the native spawn, teleport and watcher packets. Never reserve a blind shot.
        if (age > 6 || WorldCameras.currentOwnerId() != null) {
            stop();
            return;
        }
        if (!ready()) return;
        LatteRescueShot shot = positions(1);
        // Entity interpolation must have caught up with the teleport on both ends of the frame.
        if (!shot.separated() || !positions(0).separated()) return;
        bearing = shot.bearing();
        side = shot.chooseSide(LatteRig.visualHeight(subject.style()), this::clearRay);
        if (side == 0) {
            stop();
            return;
        }
        lease = WorldCameras.tryAcquire("gtit:latte", world, 1, this, this::clear);
        if (lease == null) clear();
    }

    private boolean ready() {
        Entity e = world.getEntityByID(actor);
        if (!(e instanceof LatteActor latte) || subject != null && subject != latte
            || latte.worldObj != world
            || !latte.isEntityAlive()
            || latte.style() == LatteActor.TABBY
            || !ownerId.equals(latte.owner())) return false;
        if (latte.pose() != LattePose.RESCUE || !(latte.getDistanceSqToEntity(owner) <= 25)) return false;
        subject = latte;
        return true;
    }

    /** Read already sampled vanilla input. Do not consume key presses, grab the cursor or rotate the player. */
    private boolean interrupted(Minecraft mc) {
        if (mc.theWorld != world || mc.thePlayer != owner
            || mc.renderViewEntity != owner
            || owner.worldObj != world
            || owner.dimension != dimension
            || !owner.isEntityAlive()
            || mc.currentScreen != null
            || !mc.inGameHasFocus
            || !Display.isCreated()
            || !Display.isActive()
            || perspective != mc.gameSettings.thirdPersonView
            || changedAim(yaw, pitch, owner.rotationYaw, owner.rotationPitch)) return true;
        return busy(mc);
    }

    static boolean busy(Minecraft mc) {
        EntityPlayerSP owner = mc.thePlayer;
        if (owner == null || mc.currentScreen != null
            || !mc.inGameHasFocus
            || owner.isUsingItem()
            || owner.isSwingInProgress
            || owner.isRiding()
            || owner.isPlayerSleeping()
            || mc.mouseHelper.deltaX != 0
            || mc.mouseHelper.deltaY != 0) return true;
        MovementInput move = owner.movementInput;
        if (move != null && (move.moveForward != 0 || move.moveStrafe != 0 || move.jump || move.sneak)) return true;
        GameSettings keys = mc.gameSettings;
        return keys.hideGUI || keys.showDebugInfo
            || keys.keyBindAttack.getIsKeyPressed()
            || keys.keyBindUseItem.getIsKeyPressed()
            || keys.keyBindPickBlock.getIsKeyPressed()
            || keys.keyBindForward.getIsKeyPressed()
            || keys.keyBindBack.getIsKeyPressed()
            || keys.keyBindLeft.getIsKeyPressed()
            || keys.keyBindRight.getIsKeyPressed()
            || keys.keyBindJump.getIsKeyPressed()
            || keys.keyBindSneak.getIsKeyPressed()
            || keys.keyBindSprint.getIsKeyPressed();
    }

    void stop() {
        WorldCameras.Lease old = lease;
        clear();
        if (old != null) old.close();
    }

    private void clear() {
        lease = null;
        owner = null;
        ownerId = null;
        world = null;
        subject = null;
    }

    @Override
    public WorldCameras.View sample(float partial, int width, int height) {
        if (lease == null || !lease.active()) return null;
        if (height <= 0 || width <= 0
            || LatteCursorSettings.current().reducedMotion
            || interrupted(Minecraft.getMinecraft())
            || !ready()) {
            stop();
            return null;
        }
        LatteRescueShot shot = positions(partial);
        if (!shot.separated()) {
            stop();
            return null;
        }
        return shot.frame(width, height, bearing, side, Math.min(1, (age + partial) / END));
    }

    private boolean clearRay(CameraRay ray, double x, double y, double z) {
        return world.func_147447_a(
            Vec3.createVectorHelper(x, y, z),
            Vec3.createVectorHelper(ray.originX(), ray.originY(), ray.originZ()),
            false,
            true,
            false) == null;
    }

    private LatteRescueShot positions(float partial) {
        return new LatteRescueShot(
            mix(owner.lastTickPosX, owner.posX, partial),
            mix(owner.lastTickPosY, owner.posY, partial) + owner.boundingBox.minY - owner.posY,
            mix(owner.lastTickPosZ, owner.posZ, partial),
            mix(subject.lastTickPosX, subject.posX, partial),
            mix(subject.lastTickPosY, subject.posY, partial),
            mix(subject.lastTickPosZ, subject.posZ, partial));
    }

    @Override
    public CameraSettings settings() {
        return SHOT;
    }

    static boolean changedAim(float yaw, float pitch, float currentYaw, float currentPitch) {
        return !(Math.abs(Math.IEEEremainder(currentYaw - yaw, 360)) < .25 && Math.abs(currentPitch - pitch) < .25);
    }

    private static double mix(double previous, double current, float partial) {
        return previous + (current - previous) * partial;
    }
}
