// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.util.function.Consumer;

import net.minecraft.block.material.Material;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.network.play.server.S18PacketEntityTeleport;
import net.minecraft.util.Vec3;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.testlab.ProbeContext;
import com.miaokatze.gtit.testlab.ProbeTask;

/** A real shore, an empty reel, then a natural catch. Runs only in the disposable playthrough world. */
final class LatteLakeProbe implements ProbeTask {

    private final ProbeContext c;
    private final LatteSession s;
    private final EntityPlayerMP p;
    private final WorldServer w;
    private final LatteGrowth g;
    private final LatteRodProbe rod = new LatteRodProbe();
    private final Consumer<String> capture;
    private LatteTransferProbe travel;
    private int step, age;
    private long bankTime;
    private int bankCounter;
    private boolean waiting;
    private int waterX, waterY, waterZ, pagesBeforeFishing;

    LatteLakeProbe(ProbeContext context, LatteSession session, Consumer<String> capture) {
        c = context;
        s = session;
        p = s.owner;
        w = (WorldServer) p.worldObj;
        g = s.growth;
        this.capture = capture;
    }

    boolean shore(int x, int z) {
        for (int a = x - 128; a <= x + 128; a++) for (int b = z - 128; b <= z + 128; b++) {
            if (Math.max(Math.abs(a - x), Math.abs(b - z)) < 60 || !w.blockExists(a, 64, b)) continue;
            int y = w.getHeightValue(a, b);
            if (y < 2 || y > 250
                || w.getBlock(a, y - 1, b)
                    .getMaterial() != Material.water)
                continue;
            for (int side = 0; side < 4; side++) {
                int dx = side == 1 ? -1 : side == 3 ? 1 : 0;
                int dz = side == 0 ? 1 : side == 2 ? -1 : 0;
                if (!water(a - dx, y, b - dz) || !water(a - dx * 2, y, b - dz * 2)) continue;
                int bankX = a - dx * 3, bankZ = b - dz * 3;
                for (int level = y; level <= y + 1; level++) {
                    int ownerX = bankX - dx * 2 + dz, ownerZ = bankZ - dz * 2 - dx;
                    if (!dry(bankX, level, bankZ) || !dry(ownerX, level, ownerZ)
                        || !dry(bankX - dx, level, bankZ - dz)
                        || !dry(bankX - dx + dz, level, bankZ - dz - dx)) continue;
                    // A plant, overhang or lip between the bank and the float would make the cast ineligible.
                    if (!w.canBlockSeeTheSky(a, y, b) || w.getBlockMetadata(a, y - 1, b) != 0
                        || w.rayTraceBlocks(
                            Vec3.createVectorHelper(bankX + .5, level + s.body.getEyeHeight(), bankZ + .5),
                            Vec3.createVectorHelper(a + .5, y - .12, b + .5)) != null)
                        continue;
                    double span = Math.max(Math.abs(s.body.posX - (bankX + .5)), Math.abs(s.body.posZ - (bankZ + .5)));
                    if (LattePlaythrough.LAKE && span <= LatteActor.TRACKING_RANGE) continue;
                    c.metric("bankHop", span);
                    waterX = a;
                    waterY = y;
                    waterZ = b;
                    if (LattePlaythrough.LAKE) {
                        travel = new LatteTransferProbe(c, s);
                        travel.rejectSeat(bankX + .5, level, bankZ + .5);
                    }
                    s.actions.run(Action.FOLLOW);
                    p.playerNetServerHandler.setPlayerLocation(ownerX + .5, level, ownerZ + .5, side * 90 + 4, 19);
                    LatteActor before = s.body;
                    before.setHealth(before.getMaxHealth() - 3);
                    float health = before.getHealth();
                    var pack = s.bond.pack;
                    s.appear(w, bankX + .5, level, bankZ + .5);
                    c.check(
                        "bank-hop",
                        s.body != null && !s.body.isDead
                            && (s.body == before || before.isDead && before.getEntityId() != s.body.getEntityId())
                            && (!LattePlaythrough.LAKE || s.body != before)
                            && s == LatteService.active(p)
                            && pack == s.bond.pack
                            && health == s.body.getHealth()
                            && s.ticketed(),
                        "The owner kept one companion, pack, health and lease after moving together");
                    c.metric("bankOldActor", before.getEntityId());
                    c.metric("bankNewActor", s.body.getEntityId());
                    int hand = p.inventory.currentItem;
                    ItemStack previous = p.inventory.getStackInSlot(hand);
                    c.onCleanup(() -> p.inventory.setInventorySlotContents(hand, previous));
                    p.inventory.setInventorySlotContents(hand, c.mark(new ItemStack(Items.fishing_rod)));
                    p.inventory.markDirty();
                    p.inventoryContainer.detectAndSendChanges();
                    bankTime = s.now();
                    bankCounter = s.bond.counterTicks;
                    return true;
                }
            }
        }
        return false;
    }

    private boolean dry(int px, int y, int pz) {
        return w.blockExists(px, y, pz) && w.getHeightValue(px, pz) == y
            && net.minecraft.world.World.doesBlockHaveSolidTopSurface(w, px, y - 1, pz)
            && w.isAirBlock(px, y, pz)
            && w.isAirBlock(px, y + 1, pz);
    }

    private boolean water(int px, int y, int pz) {
        return w.blockExists(px, y, pz) && w.getHeightValue(px, pz) == y
            && w.getBlock(px, y - 1, pz)
                .getMaterial() == Material.water;
    }

    private void cast() {
        rod.cast(c, s, waterX, waterY, waterZ);
        // The spawn left the hand before the test placed the hook. Mirror that one correction for the angler.
        p.playerNetServerHandler.sendPacket(new S18PacketEntityTeleport(p.fishEntity));
        p.playerNetServerHandler.sendPacket(new S12PacketEntityVelocity(p.fishEntity));
    }

    private String bank() {
        return "bank=" + waterX
            + ","
            + waterY
            + ","
            + waterZ
            + " rod="
            + p.getHeldItem()
            + " owner="
            + p.posX
            + ","
            + p.posY
            + ","
            + p.posZ
            + " body="
            + s.body.posX
            + ","
            + s.body.posY
            + ","
            + s.body.posZ
            + " busy="
            + s.busy()
            + " watching="
            + s.fishing.watching()
            + " stand="
            + !s.body.isInWater()
            + " source="
            + w.getBlock(waterX, waterY - 1, waterZ)
            + " session="
            + (s == LatteService.active(p));
    }

    private boolean sawCatch() {
        return ((g.memories == pagesBeforeFishing ? g.care : g.lastMemory) & LatteGrowth.CATCH) != 0;
    }

    private void next() {
        age = 0;
        step++;
    }

    @Override
    public boolean tick() {
        age++;
        // A quiet client can send zero or several movement packets per server tick.
        if (LattePlaythrough.LAKE && (s.now() - bankTime + bankCounter) % 20 != s.bond.counterTicks)
            throw new AssertionError(
                "Wrong company clock after " + (s.now() - bankTime)
                    + " server ticks: "
                    + bankCounter
                    + " -> "
                    + s.bond.counterTicks);
        switch (step) {
            case 0 -> {
                if (LattePlaythrough.LAKE && (age == 2 || age == 10 || age == 38)) {
                    boolean watches = w.getPlayerManager()
                        .isPlayerWatchingChunk(p, s.body.chunkCoordX, s.body.chunkCoordZ);
                    boolean tracks = w.getEntityTracker()
                        .getTrackingPlayers(s.body)
                        .contains(p);
                    c.metric("bankChunk" + age, watches ? 1 : 0);
                    c.metric("bankActor" + age, tracks ? 1 : 0);
                    if (age == 38) {
                        travel.checkArrival("bank-registry");
                        c.check(
                            "bank-tracked",
                            watches && tracks,
                            "A stationary owner tracks her after a long joint teleport");
                        capture.accept("fishing-ready");
                    }
                }
                if (age < 60 || age < 160 && s.poseRemaining() > 0) break;
                if (!s.body.onGround || s.bond.stay
                    || p.fishEntity != null
                    || p.getHeldItem() == null
                    || p.getHeldItem()
                        .getItem() != Items.fishing_rod)
                    throw new AssertionError("Unsettled bank");
                pagesBeforeFishing = g.memories;
                cast();
                next();
            }
            case 1 -> {
                if (age <= 4) rod.sample(s, s.now());
                if (age == 4) {
                    boolean fishing = s.fishing.watching() && s.body.pose() == LattePose.FISH
                        && p.fishEntity != null
                        && !p.fishEntity.isDead
                        && s.body.canEntityBeSeen(p.fishEntity);
                    c.check("natural-fishing", fishing, bank() + rod.trace);
                    if (!fishing) throw new AssertionError("First poll missed: " + bank() + rod.trace);
                }
                if (age >= 12) {
                    if (s.body.pose() != LattePose.FISH) throw new AssertionError("Lost the float: " + bank());
                    capture.accept("fishing");
                    next();
                }
            }
            case 2 -> {
                if (p.fishEntity == null) throw new AssertionError("Bobber disappeared before reeling in");
                Items.fishing_rod.onItemRightClick(p.getHeldItem(), w, p);
                next();
            }
            case 3 -> {
                if (age < 4) break;
                c.check(
                    "natural-reel",
                    p.fishEntity == null && s.body.pose() != LattePose.FISH,
                    "Reeling in ended the reaction on the bank");
                if (!LattePlaythrough.LAKE) return true;
                c.check("empty-line", !sawCatch(), "An empty cast earned no shared catch");
                cast();
                next();
            }
            case 4 -> {
                if (age > 1300 || p.fishEntity == null) throw new AssertionError("No bite at the lake");
                if (!waiting && age >= 72) {
                    c.check(
                        "waiting-at-the-lake",
                        s.body.pose() == LattePose.WATCH_FLOAT && s.fishing.watching()
                            && s.poseRemaining() == 0
                            && LatteConversation.free(s.body.pose()),
                        "Watching is still visible after the opening animation, without blocking interaction");
                    waiting = true;
                    capture.accept("fishing-wait");
                    break;
                }
                if (!LatteRodProbe.biting(p.fishEntity)) break;
                c.metric("biteTicks", age);
                c.check(
                    "bank-clock",
                    waiting && s.body.pose() == LattePose.WATCH_FLOAT && s.now() > bankTime + 100,
                    "Companionship kept server time over " + (s.now() - bankTime) + " ticks through the bite");
                Items.fishing_rod.onItemRightClick(p.getHeldItem(), w, p);
                next();
            }
            case 5 -> {
                if (age < 4) break;
                c.check(
                    "landed-together",
                    p.fishEntity == null && sawCatch()
                        && (s.body.pose() == LattePose.WIN || s.body.pose() == LattePose.LISTEN),
                    "The native catch statistic after a bite made one memory contribution and a quiet reaction");
                capture.accept("fishing-catch");
                next();
            }
            case 6 -> {
                if (age < 40 || s.poseRemaining() > 0) break;
                travel.headHome();
                next();
            }
            case 7 -> {
                if (age < 45) break;
                travel.checkArrival("bank-return");
                capture.accept("fishing-home");
                next();
            }
            case 8 -> {
                return true;
            }
        }
        return false;
    }
}
