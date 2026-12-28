// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteService.say;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.stats.StatList;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.ForgeChunkManager;

import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.Topic;
import com.miaokatze.gtit.latte.LatteCharm.Kind;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.main.GTInterestingThing;

/** World lifetime, motion and rescue for a single connected owner. */
final class LatteSession {

    private static final int COMPANY_RANGE = 12;
    private static final double[][] STEPS = { { 1, 1.65 }, { 1, -1.65 }, { 2, 0 }, { 2.75, 0 }, { 0, 1 }, { 0, -1 } };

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
    private long nextOtherHint;
    private long repeatUseUntil = -1;
    private long hintedMeal;
    final LatteFishing fishing = new LatteFishing();
    final LatteConversation conversation = new LatteConversation();
    private boolean resting;
    private long poseStart, poseEnd;
    final LatteCombat combat = new LatteCombat(this);
    private long impactAt = -1;
    private EntityLivingBase pendingAttacker, confirmedAttacker;
    private float beforeAttack;
    private long attackAt, guardAgain;
    private long nextCatchUp;
    private boolean pendingLanding, wasGrounded;
    private double retryX, retryY, retryZ;
    private float waitingHealth;
    private int lastWalked = -1;
    // Quarter-centimetres preserve the maple bonus between samples without rounding short walks away.
    private int walkRemainder;
    private boolean lastManage;
    private boolean lastBusy;
    private boolean lastTogether;
    private boolean lastReturn;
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

    boolean canRescue(long time) {
        return bond.stay && !returning()
            && !growth.trial.busy()
            && !owner.isDead
            && owner.posY >= 0
            && time >= bond.rescue
            && body != null
            && !body.isDead
            && !nearby();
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
        bond.returnAt = 0;
        bond.changed();
    }

    /** A full ticket pool may have freed up since login. Retry on the owner's order, never on a timer. */
    void pinSeat() {
        if (ticket == null && body != null) {
            if (ForgeChunkManager.ticketCountAvailableFor(GTInterestingThing.instance, body.worldObj) <= 0) {
                say(owner, "ticket");
                return;
            }
            triedTicket = false;
        }
        pin();
    }

    private void pin() {
        if (body == null) return;
        if (!triedTicket) {
            triedTicket = true;
            ticket = ForgeChunkManager
                .requestTicket(GTInterestingThing.instance, body.worldObj, ForgeChunkManager.Type.NORMAL);
            if (ticket == null) say(owner, "ticket");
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
        lastWalked = -1;
        fishing.clear();
        resting = false;
        presence.clear();
        trust.reset();
        weapons.retire();
        if (body != null) body.retire();
        if (ticket != null) ForgeChunkManager.releaseTicket(ticket);
        body = null;
        ticket = null;
        forced = null;
        triedTicket = false;
        combat.clear();
        pendingAttacker = confirmedAttacker = null;
        impactAt = -1;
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
        // /stop closes sessions before vanilla's final player save. It need not deliver a logout event first.
        LatteService.closeHandbook(owner);
        leaveArena();
        if (bond.temporarySeat) bond.temporarySeat = bond.stay = false;
        bond.changed();
        remove();
    }

    void restore() {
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
        return home != null && (ticket == null || body == null || body.worldObj != home)
            && !home.blockExists(MathHelper.floor_double(bond.x), 64, MathHelper.floor_double(bond.z))
            && ForgeChunkManager.ticketCountAvailableFor(GTInterestingThing.instance, home) <= 0;
    }

    private boolean sitAtHome() {
        if (sleepingSeat()) {
            if (bond.temporarySeat) return false;
            bond.stay = true;
            park();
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
        cancelReturn();
        if (sitAtHome()) act(LattePose.SIT, 50, Cue.SYNC);
        else {
            recall();
            send(Cue.SYNC);
        }
        return true;
    }

    void recall() {
        recall(false);
    }

    private void recall(boolean emergency) {
        bond.temporarySeat = false;
        bond.stay = false;
        bond.changed();
        Vec3 spot = LatteLanding.beside(owner, body, growth.form(), emergency);
        if (spot != null && appear(owner.worldObj, spot.xCoord, spot.yCoord, spot.zCoord)) return;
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
    }

    private void park() {
        if (body != null) waitingHealth = body.getHealth();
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
        boolean create = missing(body) || body.worldObj != world;
        boolean distant = !create && world instanceof WorldServer server && needsNewId(server, x, y, z);
        if (create || distant) {
            // A watch can end and start in one tick when both move. Vanilla sends its queued destroy
            // afterwards, so a distant arrival needs its own entity ID even within the same dimension.
            LatteActor old = body;
            if (create) remove();
            body = new LatteActor(world);
            body.bind(this, false);
            if (old != null) body.setHealth(Math.min(body.getMaxHealth(), old.getHealth()));
            else if (waitingHealth > 0) body.setHealth(Math.min(body.getMaxHealth(), waitingHealth));
            if (distant) body.continueFrom(old);
            body.setLocationAndAngles(x, y, z, bond.stay ? bond.seatYaw : owner.rotationYaw + 180, 0);
            if (boxAxis >= 0) {
                // The first tracking packet must already contain the closed parcel, even for observers.
                body.faceEntity(owner, 180, 40);
                body.emerge(boxAxis);
                body.rotationYawHead = body.renderYawOffset = body.rotationYaw;
            }
            pin();
            if (!world.spawnEntityInWorld(body)) {
                if (distant) {
                    body.retire();
                    body = old;
                    pin();
                    nextCatchUp = now() + 60;
                } else park();
                return false;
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
        waitingHealth = 0;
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
        return actor == null || actor.isDead || actor.worldObj.getEntityByID(actor.getEntityId()) != actor;
    }

    void recover(LatteActor actor) {
        if (actor == body) recall();
        else battle.resetTabby();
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
        if (owner != player) {
            if (now() >= nextOtherHint) {
                say(player, "other");
                nextOtherHint = now() + 100;
            }
            return;
        }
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
            case OPEN, MOUNT, VOICE, CAMERA, PICKUP, TRAIN_POWER, TRAIN_GUARD, TRAIN_AGILITY, FOLLOW, STAY, RECALL, WITHDRAW -> true;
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
            || !LatteWeapons.opponent(this, e)) return;
        if (confirmedAttacker == null) confirmedAttacker = e;
        else if (confirmedAttacker != e) {
            if (owner.getDistanceSqToEntity(e) < owner.getDistanceSqToEntity(confirmedAttacker)) {
                EntityLivingBase swap = confirmedAttacker;
                confirmedAttacker = e;
                e = swap;
            }
            combat.offer(e, LatteCombat.GUARD, time, 0);
        }
    }

    void worry(DamageSource source, float amount) {
        long time = now();
        confirmAttack(time);
        if (growth.trial.busy() || body == null || !(amount > 0) || !LatteService.noticeable(source)) return;
        presence.sample(time, owner.getHealth());
        if (!bond.stay && !rescuing(time)) {
            pendingAttacker = LatteService.assailant(source);
            beforeAttack = owner.getHealth();
            attackAt = time;
        }
    }

    private boolean resolveInjury(long time) {
        LattePose reaction = presence
            .resolve(time, owner.getHealth(), owner.getMaxHealth(), owner.getAbsorptionAmount());
        confirmAttack(time);
        EntityLivingBase attacker = confirmedAttacker;
        confirmedAttacker = null;
        if (growth.trial.busy() || rescuing(time)) return false;
        if (attacker != null && !bond.stay && owner.isEntityAlive() && LatteWeapons.opponent(this, attacker))
            return intercept(attacker, time);
        if (reaction == null || atTable(time)) return false;
        if (reaction == LattePose.WORRY) act(reaction, 36, Cue.WORRY);
        else if (time >= poseEnd) act(reaction, 18, Cue.SYNC);
        else if (together()) face(body, owner);
        return false;
    }

    /** Only the first blow of a fight moves her. Repeated hits must not reset a draw or a melee cooldown. */
    private boolean intercept(EntityLivingBase attacker, long time) {
        boolean moving = time >= guardAgain && (threat == null || !threat.isEntityAlive())
            && body.getDistanceSqToEntity(attacker) > 9;
        if (!combat.offer(attacker, LatteCombat.GUARD, time, 20)) return false;
        if (moving && !(attacker instanceof EntityCreeper)) {
            double yaw = Math.toDegrees(Math.atan2(owner.posX - attacker.posX, attacker.posZ - owner.posZ));
            if (owner.isUsingItem() || owner.getDistanceSqToEntity(attacker) < 6.25) yaw += 80;
            Vec3 spot = LatteLanding.beside(owner, body, growth.form(), yaw);
            guardAgain = time + 60;
            if (spot != null && spot.squareDistanceTo(attacker.posX, attacker.posY, attacker.posZ) > .81)
                appear(owner.worldObj, spot.xCoord, spot.yCoord, spot.zCoord);
            if (body == null) return false;
        }
        if (!moving) return true;
        fishing.clear();
        LatteRescue.faceOut(body, owner, attacker);
        act(LattePose.LISTEN, 10, Cue.SYNC);
        return true;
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
        long time = now();
        if (!canRescue(time) || !LatteService.ordinary(source)) return false;
        bond.rescue = time + LattePose.RESCUE_COOLDOWN;
        bond.changed();
        LatteRescue.protect(owner, bond);
        weapons.cancelAim();
        fishing.clear();
        recall(true);
        presence.rescued(time);
        bond.returnAt = time + LattePresence.CALM;
        bond.changed();
        combat.clear();
        pendingAttacker = confirmedAttacker = null;
        // A denied spawn must not undo the rescue or knock creatures away from a distant, abandoned seat.
        impactAt = -1;
        if (nearby()) {
            LatteRescue.faceOwner(body, owner);
            impactAt = time + LattePose.RESCUE_LAND;
            combat.offer(LatteService.assailant(source), LatteCombat.RESCUE, time, LattePose.RESCUE_STAND + 60);
        }
        act(LattePose.RESCUE, LattePose.RESCUE_STAND, Cue.RESCUE);
        if (!bond.mounted) say(owner, "rescued");
        return true;
    }

    boolean hit(LatteActor actor, DamageSource source, float damage) {
        if (actor != body) return battle.hit(actor, source, damage);
        if (LatteWeapons.foreignPlayerHit(owner, source)) return false;
        if (source.getEntity() == owner || LatteWeapons.shooter(source.getSourceOfDamage()) == owner) {
            actor.combat(LatteActor.Beat.STARTLE, null);
            return false;
        }
        EntityLivingBase attacker = LatteService.assailant(source);
        if (attacker instanceof IMob && LatteWeapons.opponent(this, attacker)) {
            defend(attacker);
            trust(attacker, false, now());
        }
        if (body.pose() == LattePose.EMERGE || now() >= poseEnd) act(LattePose.HURT, 10, Cue.SYNC);
        return true;
    }

    void tick() {
        if (body == null) {
            long time = now();
            if (retryDue(time)) {
                if (bond.stay && sleepingSeat()) nextCatchUp = time + 60;
                else restore();
            }
            return;
        }
        long time = now();
        boolean intercept = presence.pending() && resolveInjury(time);
        if (body == null) return;
        if (body.pose() == LattePose.EMERGE) greet(time);
        if (impactAt >= 0 && time >= impactAt) {
            impactAt = -1;
            if (rescuing(time)) LatteRescue.land(this);
        }
        if (returning() && (bond.stay || growth.trial.busy())) cancelReturn();
        weapons.tick(this, time);
        combat.recovered(time);
        if (intercept || combat.due(time) || (time & 3) == 0 || time == poseEnd && body.pose() == LattePose.RESCUE) {
            if (missing(body) || (!bond.stay && body.worldObj != owner.worldObj)) {
                restore();
                return;
            }
            if (lastManage != canManage() || lastBusy != busy()
                || lastTogether != together()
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
        if (event == LatteGrowth.HELP && !growth.trial.busy()) conversation.remember(LatteChannel.Topic.FIGHT, now());
        if ((growth.care & event) != 0 || growth.trial.busy() || !growth.recording()) return;
        if (event == LatteGrowth.JOURNEY) conversation.remember(Topic.WALK, now());
        recordCare(event);
    }

    private void recordCare(int event) {
        boolean full = growth.bond >= LatteGrowth.MAX;
        boolean ready = growth.experience >= LatteGrowth.MAX;
        int before = growth.minutes();
        boolean settled = event == 0 ? growth.accompany(bond.charm(Kind.BELL)) : growth.remember(event);
        if (settled) {
            if (!full && growth.bond >= LatteGrowth.MAX) say(owner, "close_enough");
            if (!ready && growth.experience >= LatteGrowth.MAX) say(owner, "grown");
            send(Cue.MEMORY);
        } else if (event != 0 || before != growth.minutes()) send(Cue.SYNC);
        bond.changed();
    }

    private void accompany() {
        if (growth.clockRunning()) recordCare(0);
        // Vanilla accounts for walking separately from riding, flight, teleports and time played.
        if (!travelling() || (growth.care & LatteGrowth.JOURNEY) != 0 || owner.func_147099_x() == null) {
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
            if (nearby()) LatteRescue.faceOwner(body, owner);
            return;
        }
        if (bond.stay) {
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
            resting = false;
            presence.wake();
            fishing.clear();
            finishWatching(time);
            combat.fight(time);
        } else {
            weapons.cancelAim();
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
        boolean yieldSpace = distance <= 9 && owner.fishEntity == null
            && Math.abs(body.posY - owner.posY) < 1.5
            && LattePresence.obstructs(body.posX - owner.posX, body.posZ - owner.posZ, owner.rotationYaw);
        if (!yieldSpace) presence.pauseForHand(time, false);
        else if (presence.pauseForHand(time, pointedAt())) {
            presence.arrived();
            body.getNavigator()
                .clearPathEntity();
            face(body, owner);
            return;
        }
        if (distance > 9 || yieldSpace) {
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
                yieldSpace,
                !body.getNavigator()
                    .noPath(),
                distance,
                owner.posX,
                owner.posY,
                owner.posZ,
                owner.rotationYaw)) return;
            double pace = 1.05 + growth.agility / 250D;
            if (bond.charm(Kind.PLUME)) pace *= 1.2;
            if (!stepAside(pace, yieldSpace) && distance > 9) LatteLanding.approach(body, owner, pace);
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

    private boolean pointedAt() {
        Vec3 eye = Vec3.createVectorHelper(owner.posX, owner.posY + owner.getEyeHeight(), owner.posZ);
        Vec3 look = owner.getLook(1F);
        // Match vanilla's pick margin without relying on the client picking API on a dedicated server.
        AxisAlignedBB box = body.boundingBox.expand(.1, .1, .1);
        return box.isVecInside(eye)
            || box.calculateIntercept(eye, eye.addVector(look.xCoord * 4, look.yCoord * 4, look.zCoord * 4)) != null;
    }

    /** Prefer a walkable place behind one shoulder. Never teleport or dig to get out of a player's way. */
    private boolean stepAside(double pace, boolean yielding) {
        double yaw = Math.toRadians(owner.rotationYaw);
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        double side = (body.posX - owner.posX) * cos + (body.posZ - owner.posZ) * sin >= 0 ? 1 : -1;
        // Shoulders first, then straight back along a narrow corridor, finally an adjacent doorway.
        int searches = 0;
        for (int i = 0; i < (yielding ? STEPS.length : 2); i++) {
            double back = STEPS[i][0], lateral = side * STEPS[i][1];
            Vec3 spot = LatteLanding
                .offset(owner, body, growth.form(), back * sin + lateral * cos, lateral * sin - back * cos);
            if (spot == null
                || LattePresence.obstructs(spot.xCoord - owner.posX, spot.zCoord - owner.posZ, owner.rotationYaw))
                continue;
            if (LatteLanding.walkTo(body, spot, pace)) return true;
            if (++searches == 2) break;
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
