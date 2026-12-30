// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.IWorldAccess;

/** Owned by one world, with no references from static state. World unload discards the entire view. */
final class LatteTracking implements IWorldAccess {

    private final Map<String, LatteActor> visible = new HashMap<>();

    @Override
    public void onEntityCreate(Entity entity) {
        if (!(entity instanceof LatteActor actor) || !actor.worldObj.isRemote
            || actor.isDead
            || actor.style() == LatteActor.TABBY) return;
        String owner = actor.owner();
        if (owner.isEmpty()) return;
        // FML applies the spawn watcher before insertion. Vanilla may deliver the previous body's destroy
        // packet later, or even retry an older insertion after its chunk arrives. A new body gets a fresh ID.
        LatteActor old = visible.get(owner);
        if (old == actor) return;
        if (old != null && !old.isDead) {
            if (actor.getEntityId() - old.getEntityId() < 0) {
                actor.retire();
                return;
            }
            old.retire();
        }
        visible.put(owner, actor);
    }

    @Override
    public void onEntityDestroy(Entity entity) {
        if (!(entity instanceof LatteActor actor)) return;
        if (actor.worldObj.isRemote) {
            String owner = actor.owner();
            if (visible.get(owner) == actor) visible.remove(owner);
        } else if (actor.guard != null && actor.guard.owns(actor)) {
            // World also calls this when a mod sets isDead directly. A legitimate retirement cleared guard.
            actor.guard.checkRemoval();
        }
    }

    @Override
    public void markBlockForUpdate(int x, int y, int z) {}

    @Override
    public void markBlockForRenderUpdate(int x, int y, int z) {}

    @Override
    public void markBlockRangeForRenderUpdate(int x, int y, int z, int x2, int y2, int z2) {}

    @Override
    public void playSound(String name, double x, double y, double z, float volume, float pitch) {}

    @Override
    public void playSoundToNearExcept(EntityPlayer player, String name, double x, double y, double z, float volume,
        float pitch) {}

    @Override
    public void spawnParticle(String type, double x, double y, double z, double dx, double dy, double dz) {}

    @Override
    public void playRecord(String record, int x, int y, int z) {}

    @Override
    public void broadcastSound(int type, int x, int y, int z, int data) {}

    @Override
    public void playAuxSFX(EntityPlayer player, int type, int x, int y, int z, int data) {}

    @Override
    public void destroyBlockPartially(int entity, int x, int y, int z, int progress) {}

    @Override
    public void onStaticEntitiesChanged() {}
}
