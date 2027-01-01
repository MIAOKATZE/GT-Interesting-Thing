// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteService.say;

import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.stats.StatList;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.event.entity.living.LivingDeathEvent;

import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.Topic;
import com.miaokatze.gtit.latte.LatteCharm.Kind;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.main.GTInterestingThing;

/** World lifetime, motion and rescue for a single connected owner. */
final class LatteSession {

    private static final int COMPANY_RANGE = 12;
    // Only connected sessions that missed a Forge lease. Woken by a release or a natural chunk load.
    private static final Set<LatteSession> WAITING = new HashSet<>();

    final EntityPlayerMP owner;
    final Bond bond;
    final LatteGrowth growth;
    final LatteEncounter battle;
    private final LatteTrust trust = new LatteTrust();
    private final LattePresence presence = new LattePresence();
    private final LatteActionGate actionGate = new LatteActionGate();
    final LatteWeapons weapons = new LatteWeapons();
    final LatteActivities actions;
    LatteActor body;
    EntityLivingBase threat;
    private ForgeChunkManager.Ticket ticket;
    private ChunkCoordIntPair forced;
    private boolean triedTicket;
    private boolean spawning, closed;
    private long repeatUseUntil = -1;
    private long hintedMeal;
    final LatteFishing fishing = new LatteFishing();
    final LatteConversation conversation = new LatteConversation();
    private boolean resting;
    private long poseStart, poseEnd;
    final LatteCombat combat = new LatteCombat(this);
    private long rescueBy = -1, arrivedAt = -1, lastArrivalTick = -1;
    private EntityLivingBase fatalAttacker, arrivalTarget;
    private WeakReference<Chunk> temporaryHome;
    private EntityLivingBase pendingAttacker, confirmedAttacker, secondAttacker;
    private float beforeAttack;
    private long attackAt, guardAgain, guardRetry = -1;
    private EntityLivingBase guardTarget;
    private long nextCatchUp;
    private boolean pendingLanding, wasGrounded;
    private double retryX, retryY, retryZ;
    private int lastWalked = -1;
    // Quarter-centimetres preserve the maple bonus between samples without rounding short walks away.
    private int walkRemainder;
    private boolean lastManage;
    private boolean lastBusy;
    private boolean lastTogether;
    private boolean lastReturn;
    private boolean lastRescuePosition;
    private boolean sitting;
    private boolean homecoming;

    LatteSession(EntityPlayerMP owner, Bond bond) {
        this.owner = owner;
        this.bond = bond;
        growth = bond.growth;
        actions = new LatteActivities(this);
        battle = new LatteEncounter(this);
        // Even a save taken mid-match needs a new invitation after login or respawn.
        leaveArena();
    }

    long now() {
        WorldServer world = DimensionManager.getWorld(0);
        return (world != null ? world : owner.worldObj).getTotalWorldTime();
    }

    // Vanilla armor and charms affect rules only. The model's permanent decorations are part of its skin.
    int outfit() {
        return 0;
    }

    boolean canManage() {
        return !growth.trial.busy() && owner.isEntityAlive()
            && body != null
            && !body.isDead
            && owner.worldObj == body.worldObj
            && owner.getDistanceSqToEntity(body) <= 36
            && (threat == null || !threat.isEntityAlive());
    }

    /** A nearby owner can still give travel orders during a rescue. Social prompts wait until she is free. */
    boolean busy() {
        return growth.trial.busy() || threat != null && threat.isEntityAlive()
            || body != null && body.pose() == LattePose.RESCUE && now() < poseEnd;
    }

    boolean ticketed() {
        return forced != null;
    }

    boolean travelling() {
        return !bond.stay && together();
    }

    boolean together() {
        return owner.isEntityAlive() && nearby();
    }

    // LivingDeathEvent normally sees zero health. The owner's health must not change the distance test.
    private boolean nearby() {
        return body != null && !body.isDead
            && body.worldObj == owner.worldObj
            && body.getDistanceSqToEntity(owner) <= COMPANY_RANGE * COMPANY_RANGE;
    }

    void toggleWard() {
        bond.wardDisabled = !bond.wardDisabled;
        if (!bond.wardDisabled) return;
        // Drop pending interception, but keep an earned rescue, its cooldown and the trip home.
        pendingAttacker = confirmedAttacker = secondAttacker = guardTarget = fatalAttacker = null;
        guardRetry = -1;
        combat.stopGuarding(now());
    }

    boolean rescuePosition() {
        return !bond.wardDisabled && bond.stay
            && !returning()
            && !growth.trial.busy()
            && !owner.isDead
            && owner.posY >= 0
            && !missing(body)
            && !nearby();
    }

    boolean canRescue(long time) {
        return time >= bond.rescue && rescuePosition();
    }

    boolean rescueArrived() {
        return arrivedAt >= 0 && rescuing(now());
    }

    /** Zero denotes locomotion. A timed pose carries its age plus one, independent of its duration. */
    int posePhase() {
        long time = now();
        return time < poseStart || time >= poseEnd ? 0 : (int) Math.min(255, time - poseStart + 1);
    }

    int poseRemaining() {
        return (int) Math.max(0, poseEnd - now());
    }

    boolean returning() {
        return bond.returnAt > 0;
    }

    void cancelReturn() {
        if (!returning()) return;
        abandonDelivery();
        temporaryHome = null;
        bond.returnAt = 0;
        bond.changed();
    }

    private void abandonDelivery() {
        rescueBy = -1;
        fatalAttacker = null;
    }

    /** Chunk load callbacks can run before the chunk is usable. Wake only the matching seats on the next tick. */
    static void loaded(World world, int cx, int cz) {
        if (WAITING.isEmpty()) return;
        for (LatteSession s : WAITING) {
            if (s.body == null && s.bond.stay
                && s.bond.dimension == world.provider.dimensionId
                && MathHelper.floor_double(s.bond.x) >> 4 == cx
                && MathHelper.floor_double(s.bond.z) >> 4 == cz) s.nextCatchUp = 0;
        }
    }

    private static void released(World world) {
        for (LatteSession s : WAITING) {
            if (s.body != null) {
                if (s.body.worldObj == world) s.triedTicket = false;
            } else if (s.bond.stay && s.bond.dimension == world.provider.dimensionId) s.nextCatchUp = 0;
        }
    }

    void pinSeat() {
        if (ticket == null) triedTicket = false;
        pin();
    }

    private void pin() {
        if (body == null) return;
        if (!triedTicket) {
            triedTicket = true;
            if (ForgeChunkManager.ticketCountAvailableFor(GTInterestingThing.instance, body.worldObj) > 0)
                ticket = ForgeChunkManager
                    .requestTicket(GTInterestingThing.instance, body.worldObj, ForgeChunkManager.Type.NORMAL);
            if (ticket != null) WAITING.remove(this);
            else if (WAITING.add(this)) say(owner, "ticket");
        }
        enteredChunk(MathHelper.floor_double(body.posX) >> 4, MathHelper.floor_double(body.posZ) >> 4);
    }

    // Forge fires before updating chunkCoordX/Z. A walking companion keeps her existing lease, even on a border.
    void enteredChunk(int cx, int cz) {
        if (ticket == null || forced != null && forced.chunkXPos == cx && forced.chunkZPos == cz) return;
        if (forced != null) ForgeChunkManager.unforceChunk(ticket, forced);
        forced = new ChunkCoordIntPair(cx, cz);
        ForgeChunkManager.forceChunk(ticket, forced);
    }

    private void remove() {
        WAITING.remove(this);
        lastWalked = -1;
        fishing.clear();
        resting = false;
        presence.clear();
        trust.reset();
        weapons.retire();
        if (body != null) body.retire();
        if (ticket != null) {
            ForgeChunkManager.releaseTicket(ticket);
            released(ticket.world);
        }
        body = null;
        ticket = null;
        forced = null;
        triedTicket = false;
        combat.clear();
        pendingAttacker = confirmedAttacker = secondAttacker = guardTarget = arrivalTarget = null;
        guardRetry = arrivedAt = -1;
        sitting = false;
        poseEnd = 0;
    }

    /** The clue is permanent. A match belongs only to this online visit to the arena. */
    void leaveArena() {
        battle.clear();
        if (!growth.withdraw()) return;
        weapons.cancelAim();
        bond.changed();
    }

    void close() {
        if (closed) return;
        closed = true;
        // /stop closes sessions before vanilla's final player save. It need not deliver a logout event first.
        try {
            LatteService.closeHandbook(owner);
        } finally {
            leaveArena();
            if (bond.temporarySeat) {
                cancelReturn();
                bond.temporarySeat = bond.stay = false;
            } else if (returning() && presence.pending()) postponeReturn(now());
            abandonDelivery();
            bond.changed();
            remove();
        }
    }

    void restore() {
        if (closed || spawning) return;
        abandonDelivery();
        if (bond.temporarySeat && returning()) {
            cancelReturn();
            bond.temporarySeat = false;
        }
        limitDeadlines(now());
        if (!bond.stay || growth.trial.busy()
            || bond.temporarySeat && (missing(body) || owner.worldObj != body.worldObj)
            || !sitAtHome()) recall();
        battle.resume();
        send(Cue.SYNC);
    }

    /** A legacy cooldown or a rolled-back world clock must not extend either remaining wait. */
    void limitDeadlines(long time) {
        long rescue = Math.min(bond.rescue, time + LattePose.RESCUE_COOLDOWN);
        long home = Math.min(bond.returnAt, time + LattePresence.CALM);
        if (rescue == bond.rescue && home == bond.returnAt) return;
        bond.rescue = rescue;
        bond.returnAt = home;
        bond.changed();
    }

    /** A saved instruction survives a temporary shortage. Never wake an unloaded seat just to lose it again. */
    private boolean sleepingSeat() {
        World home = DimensionManager.getWorld(bond.dimension);
        if (home == null) return DimensionManager.isDimensionRegistered(bond.dimension)
            && ForgeChunkManager.getMaxTicketLengthFor(GTInterestingThing.MODID) <= 0;
        return (ticket == null || body == null || body.worldObj != home)
            && !home.blockExists(
                MathHelper.floor_double(bond.x),
                MathHelper.floor_double(bond.y),
                MathHelper.floor_double(bond.z))
            && ForgeChunkManager.ticketCountAvailableFor(GTInterestingThing.instance, home) <= 0;
    }

    private boolean sitAtHome() {
        if (sleepingSeat()) {
            if (bond.temporarySeat) return false;
            bond.stay = true;
            boolean announce = !WAITING.contains(this);
            park();
            WAITING.add(this);
            nextCatchUp = Long.MAX_VALUE;
            if (announce) say(owner, "ticket");
            return true;
        }
        World home = LatteLanding.home(bond, body);
        if (home == null) return false;
        bond.stay = true;
        return appear(home, bond.x, bond.y, bond.z);
    }

    private boolean returnToSeat(long time) {
        if (!returning() || time < bond.returnAt
            || !presence.calm(time)
            || time < poseEnd
            || owner.openContainer instanceof LatteContainer) return false;
        Chunk original = temporaryHome == null ? null : temporaryHome.get();
        boolean available = !bond.temporarySeat
            || original != null && original.isChunkLoaded && original.worldObj == owner.worldObj;
        cancelReturn();
        if (available && sitAtHome()) act(LattePose.SIT, 50, Cue.SYNC);
        else {
            recall();
            send(Cue.SYNC);
        }
        return true;
    }

    void recall() {
        recall(false);
    }

    private boolean recall(boolean emergency) {
        if (closed || spawning) return false;
        if (!returning()) bond.temporarySeat = false;
        bond.stay = false;
        bond.changed();
        Vec3 spot = owner.isEntityAlive() ? LatteLanding.beside(owner, body, growth.form(), emergency) : null;
        if (spot != null && appear(owner.worldObj, spot.xCoord, spot.yCoord, spot.zCoord)) {
            if (!emergency || !missing(body) && body.worldObj == owner.worldObj
                && body.getDistanceSq(spot.xCoord, spot.yCoord, spot.zCoord) == 0
                && LatteLanding.free(body.worldObj, body.posX, body.posY, body.posZ, growth.form(), body)) return true;
            park();
        }
        // Keep the old safe body while the owner is airborne. Never put her inside the player as a fallback.
        if (missing(body) || body.worldObj != owner.worldObj
            || !LatteLanding.free(body.worldObj, body.posX, body.posY, body.posZ, growth.form(), body)) park();
        else body.getNavigator()
            .clearPathEntity();
        pendingLanding = true;
        nextCatchUp = now() + 60;
        wasGrounded = owner.onGround;
        retryX = owner.posX;
        retryY = owner.posY;
        retryZ = owner.posZ;
        return false;
    }

    private void park() {
        remove();
        pendingLanding = false;
        nextCatchUp = now() + 60;
    }

    private boolean retryDue(long time) {
        return time >= nextCatchUp || pendingLanding && time >= nextCatchUp - 48
            && owner.onGround
            && (!wasGrounded || owner.getDistanceSq(retryX, retryY, retryZ) > 1);
    }

    boolean unbox(World world, int meta) {
        // A join listener can move the kitten or change the floor without cancelling the spawn.
        double x = bond.x, y = bond.y, z = bond.z;
        return appear(world, x, y, z, meta & 1) && body != null
            && body.worldObj == world
            && !missing(body)
            && body.getDistanceSq(x, y, z) == 0
            && LatteLanding.free(world, x, y, z, growth.form(), body);
    }

    boolean appear(World world, double x, double y, double z) {
        return appear(world, x, y, z, -1);
    }

    private boolean appear(World world, double x, double y, double z, int boxAxis) {
        if (closed || spawning) return false;
        boolean create = missing(body) || body.worldObj != world;
        boolean distant = !create && world instanceof WorldServer server && needsNewId(server, x, y, z);
        if (create || distant) {
            // A watch can end and start in one tick when both move. Vanilla sends its queued destroy
            // afterwards, so a distant arrival needs its own entity ID even within the same dimension.
            LatteActor old = body;
            if (create) remove();
            body = new LatteActor(world);
            body.bind(this, false);
            if (distant) body.continueFrom(old);
            body.setLocationAndAngles(x, y, z, bond.stay ? bond.seatYaw : owner.rotationYaw + 180, 0);
            if (boxAxis >= 0) {
                // The first tracking packet must already contain the closed parcel, even for observers.
                body.faceEntity(owner, 180, 40);
                body.emerge(boxAxis);
                body.rotationYawHead = body.renderYawOffset = body.rotationYaw;
            }
            LatteActor candidate = body;
            boolean spawned = false;
            spawning = true;
            try {
                pin();
                spawned = world.spawnEntityInWorld(candidate) && body == candidate && !missing(candidate);
                if (!spawned) return false;
            } finally {
                spawning = false;
                // A throwing join listener must release the same ticket and body as a cancelled spawn.
                if (!spawned) {
                    if (candidate != body) {
                        candidate.retire();
                        if (distant) old.retire();
                    } else if (distant) {
                        candidate.retire();
                        body = old;
                        pin();
                        nextCatchUp = now() + 60;
                    } else park();
                }
            }
            if (distant) {
                old.retire();
                weapons.cancelAim();
                fishing.clear();
                finishWatching(now());
                send(Cue.SYNC);
            }
        } else {
            body.getNavigator()
                .clearPathEntity();
            body.setPositionAndUpdate(x, y, z);
            pin();
        }
        if (bond.stay) body.rotationYaw = bond.seatYaw;
        body.motionX = body.motionY = body.motionZ = body.fallDistance = 0;
        presence.arrived();
        pendingLanding = false;
        nextCatchUp = 0;
        return true;
    }

    private boolean needsNewId(WorldServer world, double x, double y, double z) {
        // The owner can already be outside the old square even when the landing spot is just inside it.
        // A remote seat adjustment, on the other hand, has no arriving observer.
        double observer = owner.worldObj == world && owner.getDistanceSq(x, y, z) <= 144
            ? Math.max(Math.abs(owner.posX - body.posX), Math.abs(owner.posZ - body.posZ))
            : 0;
        int range = world.func_73046_m()
            .getConfigurationManager()
            .getEntityViewDistance();
        return crossesWatchRange(x - body.posX, z - body.posZ, observer, range);
    }

    /** Vanilla checks a square, truncated to whole blocks around the previous encoded location. */
    static boolean crossesWatchRange(double dx, double dz, double observer, int serverRange) {
        int limit = Math.min(LatteActor.TRACKING_RANGE, serverRange);
        return Math.abs(dx) >= limit || Math.abs(dz) >= limit || observer >= limit - 1;
    }

    static boolean missing(LatteActor actor) {
        return actor == null || actor.isDead
            || actor.worldObj == null
            || actor.worldObj.getEntityByID(actor.getEntityId()) != actor;
    }

    void recover(LatteActor actor) {
        if (closed || spawning) return;
        if (actor != body) {
            if (actor.style() == LatteActor.TABBY) battle.resetTabby();
            return;
        }
        // Keep an already granted totem delivery, but never take her back to a dangerous seat.
        temporaryHome = null;
        bond.returnAt = 0;
        if (rescueBy >= 0 && owner.isEntityAlive()) {
            if (!deliver(now(), Cue.ARRIVAL) && body != null) park();
        } else recall(true);
        send(Cue.SYNC);
    }

    boolean leavingPost() {
        return bond.stay;
    }

    void dislodge(LatteActor actor) {
        if (actor != body || !leavingPost()) return;
        recover(actor);
        if (body == null || body == actor || actor.hurtTime <= 0) return;
        // The owner's client never saw the hit on the old entity in a different dimension or tracking area.
        body.hurtTime = actor.hurtTime;
        body.maxHurtTime = actor.maxHurtTime;
        body.hurtResistantTime = actor.hurtResistantTime;
        body.worldObj.setEntityState(body, (byte) 2);
        act(LattePose.HURT, 10, Cue.SYNC);
    }

    void send(Cue cue) {
        lastManage = canManage();
        lastBusy = busy();
        lastTogether = together();
        // Record the return on the next simulation boundary, never recursively send from a view callback.
        if (conversation.distance(lastTogether, bond.stay, now()) && body != null) homecoming = true;
        if (homecoming && cue == Cue.SYNC && !lastBusy && body != null) {
            face(body, owner);
            // A proper homecoming wakes her on the same snapshot. Leave active gestures and chat alone.
            if (body.pose() == LattePose.NAP) {
                presence.wake();
                resting = false;
                body.pose(LattePose.SEATED);
            }
        }
        lastReturn = returning();
        lastRescuePosition = rescuePosition();
        if (bond.life.refresh(bond)) bond.changed();
        LatteChannel.send(this, cue);
    }

    void eat(ItemStack serving, boolean automatic) {
        bond.hunger.feed(this, serving, automatic);
        body.serving(serving);
        act(LattePose.EAT, 40, automatic ? Cue.SYNC : Cue.FEED);
    }

    void act(LattePose pose, int ticks, Cue cue) {
        conversation.notice(cue, now());
        if (body != null) {
            // Travel orders take effect immediately. Let the landing and rise finish.
            if ((cue == Cue.STAY || cue == Cue.FOLLOW) && handingTotem(now())) {
                send(Cue.SYNC);
                return;
            }
            presence.wake();
            resting = false;
            if (bond.stay && !growth.trial.busy()) pose = pose.seatedVariant();
            if (pose == LattePose.SIT || pose == LattePose.RISE) ticks = transitionTicks(pose);
            if (pose.eating() || pose.serving() || pose.facingOwner() && canManage()) {
                body.getNavigator()
                    .clearPathEntity();
                if (body.worldObj == owner.worldObj) face(body, owner);
            }
            body.style(
                growth.appearance()
                    .ordinal(),
                growth.form()
                    .ordinal());
            body.pose(pose);
            poseStart = now();
            poseEnd = poseStart + ticks;
            sitting = pose == LattePose.SIT || pose.seated();
        }
        send(cue);
    }

    private int transitionTicks(LattePose pose) {
        boolean sit = pose == LattePose.SIT;
        return switch (growth.appearance()) {
            case KITTEN -> sit ? 22 : 24;
            case COMPANION -> sit ? 23 : 24;
            case SOLDIER -> sit ? 23 : 22;
        };
    }

    void interact(EntityPlayerMP player) {
        if (owner != player) return;
        // Held use repeats every four ticks. Do not turn the same press into a gift, a pat or a new screen.
        long time = now();
        boolean repeating = time <= repeatUseUntil;
        repeatUseUntil = time + 5;
        if (repeating || body == null || body.pose() == LattePose.EMERGE) return;
        boolean sneak = player.isSneaking();
        if (!sneak && (!canManage() || busy())) return;
        ItemStack hand = player.getHeldItem();
        Action action = LatteActivities.heldAction(sneak, hand);
        if (action != null) request(action);
        else actions.showHeld(hand);
    }

    void request(Action action) {
        request(action, null);
    }

    void interactDaily(boolean talk) {
        if (body == null || busy() || atTable(now()) || body.pose() == LattePose.EMERGE) return;
        boolean close = canManage();
        if (!close && !bond.mounted && !(owner.openContainer instanceof LatteContainer)) return;
        Topic invitation = conversation.invitation(now());
        if (invitation == Topic.NONE || invitation == Topic.HOME && !together()) {
            if (talk || !close) actions.talk();
            else actions.run(Action.PET);
            return;
        }
        if (!actions.beginReply()) return;
        actions.topic = conversation.take(now(), body.pose(), together(), fishing.watching());
        act(LattePose.reply(actions.topic), LattePose.REPLY_TICKS, Cue.TALK);
        remember(LatteGrowth.REPLY);
    }

    void observe(Topic topic) {
        if (body == null || body.isDead
            || busy()
            || !owner.isEntityAlive()
            || !(bond.mounted || together())
            || body.pose() == LattePose.EMERGE) return;
        conversation.remember(topic, now());
        if (topic == Topic.CRAFT || topic == Topic.SMELT) remember(LatteGrowth.CRAFT);
    }

    private boolean atTable(long time) {
        return body != null && time < poseEnd
            && (body.pose()
                .eating()
                || body.pose()
                    .serving());
    }

    private boolean rescuing(long time) {
        return body != null && time < poseEnd && body.pose() == LattePose.RESCUE;
    }

    boolean handingTotem(long time) {
        return rescuing(time);
    }

    /** Protect the delivery before an appearance change, equipment swap or trial can spend anything. */
    static boolean duringHandoff(Action action) {
        return switch (action) {
            case OPEN, MOUNT, VOICE, CAMERA, WARD, PICKUP, TRAIN_POWER, TRAIN_GUARD, TRAIN_AGILITY, FOLLOW, STAY, RECALL, WITHDRAW -> true;
            default -> false;
        };
    }

    boolean allowOffer() {
        if (owner.isDead || body == null || body.isDead) return false;
        long time = now();
        return actionGate.check(Action.FEED, time) == LatteActionGate.Decision.ALLOW && !atTable(time)
            && !rescuing(time);
    }

    void order(LatteCoffee cup) {
        if (allow(Action.FEED) && !cup.brew(this)) say(owner, "cafe_changed");
    }

    void request(Action action, LatteMeal meal) {
        if (!allow(action)) return;
        // Holding right-click resends the same meal request. Allow one countdown per actual feeding.
        // Coffee uses order(), so brewing is independent of the meal cooldown.
        if (action == Action.FEED && now() < bond.meal) {
            if (hintedMeal == bond.meal) return;
            hintedMeal = bond.meal;
        }
        actions.run(action, meal);
    }

    void journal(Action action, int number) {
        if (!(owner.openContainer instanceof LatteContainer) || !owner.isEntityAlive() || !allow(action)) return;
        boolean changed = switch (action) {
            case ACCEPT, LATER, SKIP -> bond.life.wishes.choose(action, number, bond.life.seconds);
            case SAVE_PAGE, REMOVE_PAGE -> bond.life.star(action == Action.SAVE_PAGE, number);
            default -> false;
        };
        if (changed) {
            bond.changed();
            send(Cue.SYNC);
        }
    }

    private boolean allow(Action action) {
        if (owner.isDead) return false;
        if (action == Action.WITHDRAW && growth.trial.duelling()) return true;
        long time = now();
        LatteActionGate.Decision decision = actionGate.check(action, time);
        if (decision == LatteActionGate.Decision.WARN) {
            switch (action) {
                case TALK, INTERACT, RESPOND, PET, FEED, WAVE, BOW, STRETCH, POSE -> {}
                default -> say(owner, "too_fast");
            }
        }
        if (decision != LatteActionGate.Decision.ALLOW) return false;
        // A pending meal or coffee request must not spend inventory or replace the totem in her hand.
        if (rescuing(time)) {
            if (handingTotem(time) && !duringHandoff(action)) return false;
            switch (action) {
                case FEED, PET, TALK, INTERACT, RESPOND, WAVE, BOW, STRETCH, POSE -> {
                    return false;
                }
                default -> {}
            }
        }
        return (action != Action.TALK && action != Action.FEED) || !atTable(time);
    }

    // Close the previous sample before another hit (including a fully absorbed one) can replace it.
    private void confirmAttack(long time) {
        EntityLivingBase e = pendingAttacker;
        pendingAttacker = null;
        if (e == null || time < attackAt
            || time - attackAt > 1
            || owner.getHealth() <= 0
            || owner.getHealth() >= beforeAttack
            || !combat.candidate(e)
            || e == confirmedAttacker) return;
        // Do not take a focus or cancel an existing draw before the primary threat is known.
        if (LatteCombat.nearer(owner, e, confirmedAttacker)) {
            secondAttacker = confirmedAttacker;
            confirmedAttacker = e;
        } else if (LatteCombat.nearer(owner, e, secondAttacker)) {
            secondAttacker = e;
        }
    }

    void worry(DamageSource source, float amount) {
        long time = now();
        confirmAttack(time);
        if (growth.trial.busy() || body == null && !returning() || !(amount > 0) || !LatteService.noticeable(source))
            return;
        presence.sample(time, owner.getHealth());
        if (!bond.wardDisabled && body != null && !bond.stay && rescueBy < 0) {
            pendingAttacker = LatteService.assailant(source);
            beforeAttack = owner.getHealth();
            attackAt = time;
        }
    }

    private void postponeReturn(long time) {
        if (returning() && presence.lostHealth(time, owner.getHealth())) bond.extendReturn(time);
    }

    private boolean resolveInjury(long time) {
        postponeReturn(time);
        LattePose reaction = presence
            .resolve(time, owner.getHealth(), owner.getMaxHealth(), owner.getAbsorptionAmount());
        confirmAttack(time);
        EntityLivingBase attacker = confirmedAttacker, other = secondAttacker;
        confirmedAttacker = secondAttacker = null;
        if (body == null || growth.trial.busy() || rescueBy >= 0) return false;
        if (!bond.wardDisabled && !bond.stay && owner.isEntityAlive()) {
            if (!combat.candidate(attacker)) attacker = other;
            if (combat.candidate(attacker)) {
                boolean chosen = rescuing(time) ? combat.offer(attacker, LatteCombat.GUARD, time, 20)
                    : intercept(attacker, time);
                if (chosen && other != attacker && combat.candidate(other))
                    combat.reserve(other, LatteCombat.GUARD, time);
                return chosen;
            }
        }
        if (reaction == null || atTable(time) || rescuing(time)) return false;
        if (reaction == LattePose.WORRY) act(reaction, 36, Cue.WORRY);
        else if (time >= poseEnd) act(reaction, 18, Cue.SYNC);
        else if (together()) face(body, owner);
        return false;
    }

    /** Only the first blow of a fight moves her. Repeated hits must not reset a draw or a melee cooldown. */
    private boolean intercept(EntityLivingBase attacker, long time) {
        boolean first = guardTarget == null || threat == null || !threat.isEntityAlive();
        if (!combat.offer(attacker, LatteCombat.GUARD, time, 20)) return false;
        if (!first) return true;
        guardTarget = attacker;
        guardRetry = -1;
        if (time >= guardAgain) guardStep(attacker, time);
        if (body == null) return false;
        fishing.clear();
        LatteRescue.faceOut(body, owner, attacker);
        body.interpose(attacker);
        act(LattePose.LISTEN, 10, Cue.SYNC);
        return true;
    }

    private void guardStep(EntityLivingBase attacker, long time) {
        boolean retry = guardRetry >= 0;
        guardRetry = -1;
        if (attacker instanceof EntityCreeper || body.getDistanceSqToEntity(attacker) <= 9) return;
        Vec3 spot = LatteLanding.interpose(owner, body, growth.form(), attacker);
        if (spot != null && appear(owner.worldObj, spot.xCoord, spot.yCoord, spot.zCoord)
            && !missing(body)
            && body.getDistanceSq(spot.xCoord, spot.yCoord, spot.zCoord) < .01) {
            guardAgain = time + 60;
        } else if (!retry && body != null) guardRetry = time + LattePresence.NAVIGATION;
    }

    boolean retaliating(EntityLivingBase mob) {
        return combat.defending(mob);
    }

    boolean engaged(EntityLivingBase mob) {
        return combat.engaged(mob);
    }

    void fired(long time) {
        combat.fired(time);
    }

    void joined(EntityLivingBase target) {
        if (target instanceof IMob) combat.offer(target, LatteCombat.ASSIST, now(), 20);
    }

    void trust(EntityLivingBase foe, boolean ownerAttacked, long time) {
        if (growth.trial.busy() || !travelling() || foe.worldObj != owner.worldObj) {
            trust.reset();
            return;
        }
        if (foe.isEntityAlive() && !LatteWeapons.opponent(this, foe)) return;
        int delta = ownerAttacked ? trust.assist(foe.getEntityId(), time)
            : trust.injured(
                foe.getEntityId(),
                time,
                presence.calm(time) && !LatteTrust.teamAid(owner, foe) && LatteTrust.witnessed(owner, body, foe),
                owner.rotationYaw,
                owner.rotationPitch);
        if (delta > 0) remember(LatteGrowth.HELP);
        else if (delta < 0 && time >= bond.nextNeglect) {
            bond.nextNeglect = time + 60 * 60 * 20L;
            if (growth.affection(-1)) {
                say(owner, "neglect");
                send(Cue.SYNC);
            }
            bond.changed();
        }
    }

    void sharedHit(EntityLivingBase target) {
        long time = now();
        combat.effectiveHit(target, time);
        if (!growth.trial.busy() && travelling() && trust.struck(target.getEntityId(), time))
            remember(LatteGrowth.HELP);
    }

    void defend(EntityLivingBase entity) {
        if (entity instanceof IMob) combat.offer(entity, LatteCombat.SELF, now(), 20);
    }

    boolean rescue(DamageSource source) {
        return rescue(source, null);
    }

    boolean rescue(DamageSource source, LivingDeathEvent death) {
        long time = now();
        if (!canRescue(time) || !LatteService.ordinary(source)) return false;
        bond.rescue = time + LattePose.RESCUE_COOLDOWN;
        bond.stay = false;
        bond.returnAt = time + LattePresence.CALM;
        bond.changed();
        bond.life.rescue();
        LatteRescue.protect(owner, bond);
        if (death != null) death.setCanceled(true);

        // Everything below is optional delivery. Neither a missing floor nor a rejected spawn can undo the save.
        if (bond.temporarySeat) {
            int x = MathHelper.floor_double(bond.x), z = MathHelper.floor_double(bond.z);
            if (body.worldObj.blockExists(x, MathHelper.floor_double(bond.y), z))
                temporaryHome = new WeakReference<>(body.worldObj.getChunkFromBlockCoords(x, z));
        }
        combat.clear();
        fishing.clear();
        pendingAttacker = confirmedAttacker = secondAttacker = guardTarget = null;
        guardRetry = arrivedAt = -1;
        fatalAttacker = LatteService.assailant(source);
        rescueBy = time + 60;
        if (!deliver(time, Cue.RESCUE)) send(Cue.RESCUE);
        presence.rescued(time);
        return true;
    }

    private boolean deliver(long time, Cue cue) {
        boolean placed = false;
        boolean sheltered = true;
        try {
            placed = recall(true) && together();
            if (placed) sheltered = LatteLanding.lowCeiling(body);
        } catch (RuntimeException error) {
            GTInterestingThing.LOG.warn("Could not place Latte during rescue for {}", bond.owner, error);
        }
        if (!placed) {
            nextCatchUp = time + LattePresence.NAVIGATION;
            return false;
        }
        arrivedAt = time;
        lastArrivalTick = -1;
        if (combat.candidate(fatalAttacker))
            combat.offer(fatalAttacker, LatteCombat.RESCUE, time, LattePose.RESCUE_STAND);
        abandonDelivery();
        LatteRescue.face(body, owner);
        arrivalTarget = threat;
        body.arrival(sheltered, threat);
        act(LattePose.RESCUE, LattePose.RESCUE_STAND, cue);
        return true;
    }

    /** A retry may create a new actor, so this runs even if the original one has already been parked. */
    private boolean waitingForDelivery(long time) {
        if (bond.stay || growth.trial.busy() || time > rescueBy) {
            abandonDelivery();
            return false;
        }
        if (time < nextCatchUp && time < rescueBy) return true;
        if (deliver(time, Cue.ARRIVAL)) return false;
        if (time >= rescueBy) abandonDelivery();
        return true;
    }

    private void advanceArrival(long time) {
        if (lastArrivalTick == time) return;
        lastArrivalTick = time;
        long age = time - arrivedAt;
        if (missing(body) || !together()
            || body.pose() != LattePose.RESCUE
            || age < 0
            || age == LattePose.RESCUE_LAND
                && !LatteLanding.free(body.worldObj, body.posX, body.posY, body.posZ, growth.form(), body)) {
            arrivedAt = -1;
            arrivalTarget = null;
            if (body != null && body.pose() == LattePose.RESCUE) {
                body.pose(LattePose.IDLE);
                poseEnd = time;
                send(Cue.SYNC);
            }
            return;
        }
        combat.check(time);
        if (age == LattePose.RESCUE_LAND || age == LattePose.RESCUE_STAND) {
            LatteRescue.survey(this, time, age == LattePose.RESCUE_LAND);
        }
        if (age >= LattePose.RESCUE_STAND) {
            arrivedAt = -1;
            arrivalTarget = null;
            if (threat != null) LatteRescue.face(body, threat);
            return;
        }
        boolean changed = threat != arrivalTarget;
        if (age == 18) LatteRescue.face(body, owner);
        if (age == LattePose.RESCUE_LAND || age == 18 || age == 22 || changed) {
            arrivalTarget = threat;
            body.arrivalTarget(threat);
        }
        if (threat != null && (age == 22 || age > 22 && changed)) combat.ready(time);
    }

    boolean hit(LatteActor actor, DamageSource source, float damage) {
        if (actor != body) return battle.hit(actor, source, damage);
        EntityLivingBase attacker = LatteService.assailant(source);
        if (attacker instanceof IMob && LatteWeapons.opponent(this, attacker)) {
            defend(attacker);
            trust(attacker, false, now());
        }
        if (body.pose() == LattePose.EMERGE || now() >= poseEnd) act(LattePose.HURT, 10, Cue.SYNC);
        return true;
    }

    void tick() {
        if (closed) return;
        long time = now();
        boolean intercept = presence.pending() && resolveInjury(time);
        if (rescueBy >= 0 && waitingForDelivery(time)) return;
        if (body == null) {
            if (retryDue(time)) restore();
            return;
        }
        if (!triedTicket && !missing(body)) {
            pin();
            if (ticketed()) send(Cue.SYNC);
        }
        if (body.pose() == LattePose.EMERGE) greet(time);
        if (arrivedAt >= 0) advanceArrival(time);
        if (returning() && (bond.stay || growth.trial.busy())) cancelReturn();
        weapons.tick(this, time);
        if (intercept || combat.due(time)
            || (time & 3) == 0
            || guardRetry >= 0 && time >= guardRetry
            || time == poseEnd && body.pose() == LattePose.RESCUE) {
            if (missing(body) || !body.addedToChunk || (!bond.stay && body.worldObj != owner.worldObj)) {
                restore();
                return;
            }
            if (lastManage != canManage() || lastBusy != busy()
                || lastTogether != together()
                || lastRescuePosition != rescuePosition()
                || lastReturn != returning()) send(Cue.SYNC);
            if (!growth.trial.busy()) routine(time);
        }
        if (body != null && !body.isDead) {
            bond.hunger.tick(this, time, time >= poseEnd && owner.isEntityAlive());
            if (body.pose()
                .eating() && (poseEnd - time == 26 || poseEnd - time == 17))
                body.playSound("random.eat", 0.16F, poseEnd - time == 26 ? 1.24F : 1.38F);
        }
        if (growth.trial.duelling()) {
            // Rebase the walking statistic after a trial so arena movement cannot finish a trip.
            lastWalked = -1;
            battle.tick(time);
        } else if (body != null) {
            if (bond.pickup) LattePickup.tick(this);
            if (growth.recording() && (bond.mounted || !bond.stay || canManage())) {
                if (++bond.counterTicks == 20) {
                    bond.counterTicks = 0;
                    accompany();
                }
            } else lastWalked = -1;
        }
        if (time >= poseEnd && body != null) pose(time);
        if (homecoming) {
            homecoming = false;
            if (bond.stay && together()) remember(LatteGrowth.HOME);
        }
        if (conversation.waiting(time) && body != null
            && time >= poseEnd
            && !busy()
            && owner.openContainer == owner.inventoryContainer
            && owner.inventory.getItemStack() == null
            && !owner.isUsingItem()
            && (bond.mounted || canManage())
            && LatteConversation.free(body.pose())
            && conversation.offer(time)) send(Cue.INVITE);
    }

    private void greet(long time) {
        // An interruption cannot defer the first greeting until a later login or rescue.
        if (!together() || threat != null || missing(body)) {
            poseEnd = time;
            return;
        }
        if (time >= poseEnd) {
            if (!bond.mounted) say(owner, "adopt");
            act(LattePose.HELLO, 48, Cue.WELCOME);
            return;
        }
        if (bond.voice == 2) return;
        // One soft tap from inside, then the clasp, paws on the lip, push-off and landing.
        switch ((int) (time - poseStart)) {
            case 2 -> body.playSound("gtit:latte.paw", .24F, .88F);
            case 6 -> body.playSound("gtit:latte.latch", .34F, 1.03F);
            case 14 -> body.playSound("gtit:latte.paw", .18F, 1.17F);
            case LattePose.EMERGE_RELEASE - 2 -> body.playSound("gtit:latte.spring", .28F, 1.16F);
            case LattePose.EMERGE_LAND -> body.playSound("gtit:latte.settle", .35F, .9F);
        }
    }

    void remember(int event) {
        remember(event, -1);
    }

    void remember(int event, int detail) {
        if (event == LatteGrowth.HELP && !growth.trial.busy()) conversation.remember(LatteChannel.Topic.FIGHT, now());
        if (growth.trial.busy() || !growth.recording()) return;
        boolean reacted = bond.life.activity(event, detail);
        if (growth.experienced() && (reacted || (growth.care & event) == 0)) {
            sharedScene = event;
            sceneUntil = bond.life.seconds + 90;
        }
        if ((growth.care & event) != 0) {
            if (reacted) {
                bond.changed();
                send(Cue.SYNC);
            }
            return;
        }
        if (event == LatteGrowth.JOURNEY) conversation.remember(Topic.WALK, now());
        recordCare(event);
    }

    private void recordCare(int event) {
        boolean full = growth.bond >= LatteGrowth.MAX;
        boolean ready = growth.experience >= LatteGrowth.MAX;
        int before = growth.minutes();
        boolean settled = event == 0 ? growth.accompany(bond.charm(Kind.BELL)) : growth.remember(event);
        if (settled) {
            bond.life.settled();
            if (!full && growth.bond >= LatteGrowth.MAX) say(owner, "close_enough");
            if (!ready && growth.experience >= LatteGrowth.MAX) say(owner, "grown");
            send(Cue.MEMORY);
        } else if (event != 0 || before != growth.minutes()) send(Cue.SYNC);
        bond.changed();
    }

    private int nextGesture;
    private int sharedScene;
    private int sceneUntil;

    private void company(int seconds) {
        if (!growth.experienced() || seconds < nextGesture) return;
        boolean anniversary = seconds % 3600 == 0 && LatteLife.anniversary(seconds / 3600) == seconds / 3600;
        if (!anniversary && seconds % 30 != 0) return;
        long time = now();
        if (body == null || !body.onGround
            || !canManage()
            || !together()
            || busy()
            || rescuing(time)
            || time < poseEnd
            || resting
            || owner.openContainer != owner.inventoryContainer
            || owner.isUsingItem()
            || owner.isSprinting()
            || owner.inventory.getItemStack() != null
            || fishing.watching()
            || conversation.waiting(time)
            || conversation.invitation(time) != Topic.NONE
            || body.pose() != LattePose.IDLE && body.pose() != LattePose.SEATED) return;
        LattePose gesture;
        if (anniversary) gesture = bond.stay ? LattePose.NUZZLE : LattePose.SPECIAL;
        else if (seconds < sceneUntil) gesture = switch (sharedScene) {
            case LatteGrowth.CRAFT, LatteGrowth.CATCH -> LattePose.INSPECT;
            case LatteGrowth.HELP -> LattePose.REASSURE;
            case LatteGrowth.MEAL, LatteGrowth.COFFEE -> LattePose.SMELL;
            case LatteGrowth.HOME -> LattePose.NUZZLE;
            case LatteGrowth.PLAY -> LattePose.TEASE;
            default -> LattePose.TAP;
        };
        else if (seconds % 600 == 0) gesture = growth.mood >= 60 ? LattePose.NUZZLE : LattePose.YAWN;
        else return;
        if (gesture == LattePose.YAWN) bond.life.feel(LatteLife.Feeling.SLEEPY);
        if (gesture == LattePose.REASSURE) bond.life.feel(LatteLife.Feeling.RELIEVED);
        nextGesture = seconds + 180;
        sceneUntil = 0;
        act(gesture, gesture == LattePose.SPECIAL ? 64 : LattePose.REPLY_TICKS, Cue.SYNC);
    }

    private void accompany() {
        boolean refresh = bond.life.second();
        if (bond.life.wishes.tick(this, bond.life)) refresh = true;
        if (growth.clockRunning()) recordCare(0);
        else bond.changed();
        if (refresh) send(Cue.SYNC);
        company(bond.life.seconds);
        // Vanilla accounts for walking separately from riding, flight, teleports and time played.
        if (!travelling() || (growth.care & LatteGrowth.JOURNEY) != 0 && !bond.life.wishes.travelling()
            || owner.func_147099_x() == null) {
            lastWalked = -1;
            return;
        }
        int walked = owner.func_147099_x()
            .writeStat(StatList.distanceWalkedStat);
        int delta = walked - lastWalked;
        if (lastWalked >= 0 && delta > 0 && delta <= 6400) {
            int units = walkRemainder + delta * (bond.charm(Kind.MAPLE) ? 5 : 4);
            walkRemainder = units % 400;
            if (units >= 400) {
                growth.journey += units / 400;
                bond.changed();
                if (growth.journey >= 256) {
                    growth.journey -= 256;
                    remember(LatteGrowth.JOURNEY);
                }
            }
        }
        lastWalked = walked;
    }

    private void pose(long time) {
        LattePose previous = body.pose();
        boolean seated = bond.stay && !growth.trial.busy();
        if (seated && !sitting) {
            sitting = true;
            act(LattePose.SIT, 50, Cue.SYNC);
            return;
        }
        if (!seated && sitting) {
            sitting = false;
            act(LattePose.RISE, 48, Cue.SYNC);
            return;
        }
        boolean moving = body.limbSwingAmount > (previous == LattePose.WALK ? 0.06F : 0.13F);
        // The authored fishing clip is a short greeting. Continue blinking and breathing while she watches.
        LattePose next = !seated && !moving && body.onGround && fishing.attentive(time) ? LattePose.WATCH_FLOAT
            : resting && !moving && !growth.trial.busy() ? (seated ? LattePose.NAP : LattePose.DOZE)
                : seated ? LattePose.SEATED
                    : !body.onGround && body.motionY > 0.14 ? LattePose.JUMP
                        : moving ? body.limbSwingAmount > 0.72F ? LattePose.RUN : LattePose.WALK : LattePose.IDLE;
        if (next != previous) {
            if ((previous == LattePose.DOZE || previous == LattePose.NAP)
                && (next == LattePose.IDLE || next == LattePose.SEATED || next == LattePose.WALK)
                && together()
                && !homecoming) observe(Topic.WAKE);
            body.pose(next);
            send(Cue.SYNC);
        }
    }

    private void routine(long time) {
        if (handingTotem(time)) {
            if (nearby() && time - poseStart < 18) LatteRescue.face(body, owner);
            return;
        }
        if (bond.stay) {
            guardTarget = null;
            guardRetry = -1;
            combat.clear();
            if (atTable(time) && body.worldObj == owner.worldObj) face(body, owner);
            if (body.getDistanceSq(bond.x, bond.y, bond.z) > 3 || body.onGround && Math.abs(body.posY - bond.y) > .5) {
                if (!sitAtHome()) recall();
                send(Cue.SYNC);
                return;
            }
            if (fishing.watch(this, time, body.getDistanceSqToEntity(owner))) return;
            if (time >= poseEnd) rest(time, together());
            return;
        }
        double distance = owner.getDistanceSqToEntity(body);
        if (pendingLanding || distance > 22 * 22 || body.posY < 1) {
            if (!retryDue(time)) return;
            recall();
            if (body == null || time < nextCatchUp) return;
            distance = owner.getDistanceSqToEntity(body);
        }
        combat.check(time);
        if (threat != null) {
            if (guardRetry >= 0 && time >= guardRetry) {
                if (guardTarget == threat) guardStep(threat, time);
                else guardRetry = -1;
                if (body == null || threat == null) return;
            }
            resting = false;
            presence.wake();
            fishing.clear();
            finishWatching(time);
            combat.fight(time);
        } else {
            weapons.cancelAim();
            if (guardTarget != null) {
                guardTarget = null;
                guardRetry = -1;
                if (distance <= 16 && owner.openContainer == owner.inventoryContainer
                    && !owner.isUsingItem()
                    && !owner.isSprinting()
                    && !pendingLanding
                    && (time >= poseEnd || body.pose() == LattePose.ATTACK || body.pose() == LattePose.LISTEN))
                    body.relief();
            }
            if (returnToSeat(time)) return;
            if (atTable(time) || time < poseEnd && (distance <= 36 || body.pose() == LattePose.EMERGE)
                && body.pose()
                    .facingOwner()) {
                face(body, owner);
                return;
            }
            if (fishing.watch(this, time, distance)) return;
            follow(time, distance);
        }
    }

    private void rest(long time, boolean near) {
        // A stationary owner is interesting once. Afterwards she can nap until something actually changes.
        resting = body.onGround && presence.resting(
            time,
            near ? owner.posX : bond.x,
            near ? owner.posY : bond.y,
            near ? owner.posZ : bond.z,
            45 * 20 + (bond.owner.hashCode() & 255));
    }

    void finishWatching(long time) {
        if (body.pose() == LattePose.FISH) poseEnd = time;
    }

    void watchFloat() {
        resting = false;
        presence.wake();
        if (!body.getNavigator()
            .noPath())
            body.getNavigator()
                .clearPathEntity();
    }

    private void follow(long time, double distance) {
        if (distance > 9) {
            resting = false;
            presence.wake();
            if (time >= poseEnd && !returning()
                && owner.ridingEntity == null
                && presence.stranded(time, distance, owner.posX, owner.posY, owner.posZ)) {
                Vec3 clear = LatteLanding.beside(owner, body, growth.form(), false);
                // Never use an overlap fallback for a routine catch-up. She can keep walking until it is safe.
                if (clear != null) {
                    appear(owner.worldObj, clear.xCoord, clear.yCoord, clear.zCoord);
                    if (body != null) face(body, owner);
                    send(Cue.SYNC);
                    return;
                }
            }
            if (!presence.routeDue(
                time,
                bond.owner.hashCode(),
                !body.getNavigator()
                    .noPath(),
                distance,
                owner.posX,
                owner.posY,
                owner.posZ)) return;
            double pace = 1.05 + growth.agility / 250D;
            if (bond.charm(Kind.PLUME)) pace *= 1.2;
            if (!followShoulder(pace)) LatteLanding.approach(body, owner, pace);
        } else {
            presence.arrived();
            if (!body.getNavigator()
                .noPath())
                body.getNavigator()
                    .clearPathEntity();
            if (time >= poseEnd) rest(time, true);
            if (!resting) face(body, owner);
        }
    }

    /** Only called when catching up from outside the follow radius. */
    private boolean followShoulder(double pace) {
        double yaw = Math.toRadians(owner.rotationYaw);
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        double side = (body.posX - owner.posX) * cos + (body.posZ - owner.posZ) * sin >= 0 ? 1.65 : -1.65;
        for (int i = 0; i < 2; i++, side = -side) {
            Vec3 spot = LatteLanding.offset(owner, body, growth.form(), sin + side * cos, side * sin - cos);
            if (spot != null && LatteLanding.walkTo(body, spot, pace)) return true;
        }
        return false;
    }

    static boolean beyondReach(double distanceSquared) {
        return distanceSquared > 3 * 3;
    }

    void strike(EntityLivingBase target) {
        int damage = 5 + growth.power / 6 + (bond.charm(Kind.RIBBON) ? 5 : 0);
        weapons.melee(this, target, damage);
        if (!handingTotem(now())) act(LattePose.ATTACK, 9, Cue.SYNC);
    }

    static void face(LatteActor actor, EntityLivingBase target) {
        actor.getLookHelper()
            .setLookPositionWithEntity(target, 35, 25);
        actor.faceEntity(target, 35, 25);
    }

    static void burst(EntityLivingBase actor, String name, int count) {
        if (actor.worldObj instanceof WorldServer server) {
            server.func_147487_a(
                name,
                actor.posX,
                actor.posY + actor.height * 0.6,
                actor.posZ,
                count,
                0.45,
                0.5,
                0.45,
                0.04);
        }
    }
}
