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
            .orElseThrow(() -> new AssertionError("No companion lease before the move"));
        previous = s.body;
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
        s.bond.meal = 0;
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
