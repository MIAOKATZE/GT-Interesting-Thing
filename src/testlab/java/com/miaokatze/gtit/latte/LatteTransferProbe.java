// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.ForgeChunkManager.Ticket;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;

import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.gtit.testlab.ProbeContext;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Exercise rejected arrivals and a mid-meal return in the disposable lake playthrough. */
public final class LatteTransferProbe {

    private final ProbeContext c;
    private final LatteSession s;
    private final WorldServer world;
    private final EntityPlayerMP owner;
    private final Vec3 origin;
    private final Ticket lease;
    private LatteActor previous;
    private int declined;

    LatteTransferProbe(ProbeContext c, LatteSession s) {
        this.c = c;
        this.s = s;
        owner = s.owner;
        world = (WorldServer) owner.worldObj;
        origin = Vec3.createVectorHelper(owner.posX, owner.posY, owner.posZ);
        lease = world.getPersistentChunks()
            .get(location())
            .stream()
            .filter(t -> GTInterestingThing.MODID.equals(t.getModId()))
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("No companion lease before the move. " + trace()));
        previous = s.body;
        checkBoundary();
    }

    private String trace() {
        LatteActor a = s.body;
        StringBuilder ticketPositions = new StringBuilder();
        for (var entry : world.getPersistentChunks()
            .entries()) {
            if (GTInterestingThing.MODID.equals(
                entry.getValue()
                    .getModId())) {
                ticketPositions.append(entry.getKey())
                    .append(" -> ")
                    .append(
                        entry.getValue()
                            .getChunkList());
            }
        }
        return "tick=" + s.now()
            + " phase="
            + (s.now() & 3)
            + " actor="
            + a.getEntityId()
            + " pos="
            + a.posX
            + ","
            + a.posY
            + ","
            + a.posZ
            + " physical="
            + location()
            + " registered="
            + a.addedToChunk
            + ":"
            + a.chunkCoordX
            + ","
            + a.chunkCoordZ
            + " tickets="
            + ticketPositions;
    }

    /** Cross two chunk edges between consecutive manager updates. Only vanilla runs the chunk handoff. */
    private void checkBoundary() {
        long start = s.now();
        ChunkCoordIntPair home = location();
        double x = previous.posX, y = previous.posY, z = previous.posZ;
        int minX = home.chunkXPos << 4, minZ = home.chunkZPos << 4;
        for (int side = 0; side < 4; side++) {
            double destX = side == 0 ? minX - .5 : side == 1 ? minX + 16.5 : x;
            double destZ = side == 2 ? minZ - .5 : side == 3 ? minZ + 16.5 : z;
            if (!world.blockExists(
                MathHelper.floor_double(destX),
                MathHelper.floor_double(y),
                MathHelper.floor_double(destZ))) continue;
            var box = previous.boundingBox.getOffsetBoundingBox(destX - x, 0, destZ - z);
            if (world.isAnyLiquid(box) || !world.getCollidingBoundingBoxes(previous, box)
                .isEmpty()) continue;
            String there;
            boolean moved;
            ChunkCoordIntPair next;
            try {
                previous.setPosition(destX, y, destZ);
                world.updateEntityWithOptionalForce(previous, false);
                next = location();
                there = trace();
                moved = !next.equals(home) && registered(next)
                    && leased()
                    && !world.getPersistentChunks()
                        .containsEntry(home, lease);
            } finally {
                previous.setPosition(x, y, z);
                world.updateEntityWithOptionalForce(previous, false);
            }
            boolean returned = s.now() == start && registered(home)
                && leased()
                && !world.getPersistentChunks()
                    .containsEntry(next, lease);
            c.check("bank-chunk-handoff", moved && returned, there + " | returned " + trace());
            if (!returned) throw new IllegalStateException("Lease did not return to the original chunk. " + trace());
            return;
        }
        throw new IllegalStateException("No loaded clear neighbor for the boundary probe. " + trace());
    }

    private boolean registered(ChunkCoordIntPair chunk) {
        return s.body == previous && previous.addedToChunk
            && previous.chunkCoordX == chunk.chunkXPos
            && previous.chunkCoordZ == chunk.chunkZPos;
    }

    private ChunkCoordIntPair location() {
        return new ChunkCoordIntPair(
            MathHelper.floor_double(s.body.posX) >> 4,
            MathHelper.floor_double(s.body.posZ) >> 4);
    }

    private boolean leased() {
        return lease.getChunkList()
            .size() == 1 && lease.getChunkList()
                .contains(location())
            && world.getPersistentChunks()
                .containsEntry(location(), lease);
    }

    @SubscribeEvent
    public void veto(EntityJoinWorldEvent event) {
        if (event.world == world && event.entity == s.body && event.entity != previous) {
            declined++;
            event.setCanceled(true);
        }
    }

    void rejectSeat(double x, double y, double z) {
        s.bond.place(world.provider.dimensionId, x, y, z);
        s.bond.stay = true;
        MinecraftForge.EVENT_BUS.register(this);
        try {
            s.restore();
        } finally {
            MinecraftForge.EVENT_BUS.unregister(this);
        }
        c.check(
            "bank-declined",
            declined == 1 && !s.bond.stay && s.body == previous && s.together() && leased(),
            "One denied home spawn left her following, with the original ticket and no false seat");
    }

    /** The old ID must disappear from the world's actual registry, not just from the owner snapshot. */
    void checkArrival(String stage) {
        int alive = 0;
        for (Object object : world.loadedEntityList) {
            if (object instanceof LatteActor a && !a.isDead
                && a.style() != LatteActor.TABBY
                && s.bond.owner.toString()
                    .equals(a.owner()))
                alive++;
        }
        c.check(
            stage,
            alive == 1 && !LatteSession.missing(s.body)
                && previous.isDead
                && previous.session == null
                && world.getEntityByID(previous.getEntityId()) == null
                && leased(),
            "One actor in the server registry and the original ticket on exactly one current chunk");
    }

    void headHome() {
        int hand = owner.inventory.currentItem;
        ItemStack rod = owner.getHeldItem();
        owner.inventory.setInventorySlotContents(hand, c.mark(new ItemStack(Items.bread, 2)));
        LatteHungerProbe.nextMeal(s);
        s.request(Action.FEED);
        int remaining = s.poseRemaining();
        var paid = s.bond.write();
        previous = s.body;
        world.getChunkFromBlockCoords(MathHelper.floor_double(origin.xCoord), MathHelper.floor_double(origin.zCoord));
        owner.playerNetServerHandler.setPlayerLocation(origin.xCoord, origin.yCoord, origin.zCoord, 180, 8);
        s.recall();
        c.check(
            "bank-bread",
            s.body != previous && previous.isDead
                && s.body.pose() == LattePose.EAT
                && s.body.serving() != null
                && s.body.serving()
                    .getItem() == Items.bread
                && owner.getHeldItem() != null
                && owner.getHeldItem().stackSize == 1
                && remaining > 0
                && s.poseRemaining() == remaining
                && paid.equals(s.bond.write())
                && leased(),
            "Returning mid-bite preserved the paid serving, remaining animation, hunger, equipment and full ledger");
        owner.inventory.setInventorySlotContents(hand, rod);
        owner.inventory.markDirty();
        owner.inventoryContainer.detectAndSendChanges();
    }
}
