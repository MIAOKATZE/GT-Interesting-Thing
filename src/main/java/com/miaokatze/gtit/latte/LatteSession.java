// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteService.say;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.stats.StatList;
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
import com.miaokatze.gtit.latte.LatteCharm.Kind;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.main.GTInterestingThing;

/** World lifetime, motion and rescue for a single connected owner. */
final class LatteSession {

    private static final int RESCUE_TICKS = 38;
    // Physical catch at tick 23, plus three ticks for the native entity tracker.
    private static final int HANDOFF_TICKS = LattePose.TOTEM_CATCH + 3;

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
    private long hintedMeal;
    final LatteFishing fishing = new LatteFishing();
    final LatteConversation conversation = new LatteConversation();
    private boolean resting;
    private long poseStart, poseEnd;
    private long nextStrike;
    private long lastHit;
    private long nextCatchUp;
    private int lastWalked = -1;
    // Quarter-centimetres preserve the maple bonus between samples without rounding short walks away.
    private int walkRemainder;
    private boolean lastManage;
    private boolean lastBusy;
    private boolean lastTogether;
    private boolean lastReturn;
    private boolean sitting;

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
        return body != null && !body.isDead
            && body.worldObj == owner.worldObj
            && owner.isEntityAlive()
            && body.getDistanceSqToEntity(owner) <= 144;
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
        if (ticket == null) return;
        int cx = MathHelper.floor_double(body.posX) >> 4;
        int cz = MathHelper.floor_double(body.posZ) >> 4;
        if (forced != null && forced.chunkXPos == cx && forced.chunkZPos == cz) return;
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
        weapons.reset();
        if (body != null) body.retire();
        if (ticket != null) ForgeChunkManager.releaseTicket(ticket);
        body = null;
        ticket = null;
        forced = null;
        triedTicket = false;
        threat = null;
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
        bond.changed();
        remove();
    }

    void restore() {
        if (returning() && bond.returnAt > now() + LattePresence.CALM) bond.returnAt = now() + LattePresence.CALM;
        if (!bond.stay || growth.trial.busy() || !sitAtHome()) recall();
        battle.resume();
        send(Cue.SYNC);
    }

    /** Never strand her in a sleeping chunk or repeatedly teleport her onto a removed floor. */
    private boolean sitAtHome() {
        World home = LatteLanding.home(bond, body);
        if (home == null) return false;
        bond.stay = true;
        return appear(home, bond.x, bond.y, bond.z) && ticketed();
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
        bond.stay = false;
        bond.changed();
        Vec3 spot = LatteLanding.beside(owner, body, growth.form(), emergency);
        if (spot == null) appear(owner.worldObj, owner.posX, Math.max(2, owner.posY), owner.posZ);
        else appear(owner.worldObj, spot.xCoord, spot.yCoord, spot.zCoord);
    }

    boolean appear(World world, double x, double y, double z) {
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
            if (distant) body.continueFrom(old);
            body.setLocationAndAngles(x, y, z, bond.stay ? bond.seatYaw : owner.rotationYaw + 180, 0);
            pin();
            if (!world.spawnEntityInWorld(body)) {
                if (distant) {
                    body.retire();
                    body = old;
                    pin();
                    nextCatchUp = now() + 60;
                } else remove();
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
        if (actor == body) {
            if (owner.posY < 2) {
                actor.motionY = 0;
                actor.setPositionAndUpdate(actor.posX, 128, actor.posZ);
            } else recall();
        } else battle.resetTabby();
    }

    void send(Cue cue) {
        lastManage = canManage();
        lastBusy = busy();
        lastTogether = together();
        if (conversation.distance(lastTogether, bond.stay, now()) && body != null && cue == Cue.SYNC && !busy()) {
            face(body, owner);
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
            // Travel orders take effect immediately. Keep her hands on the totem.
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

    void visit(int x, int z) {
        battle.visit(x, z);
    }

    boolean atShelf() {
        return battle.near();
    }

    void interact(EntityPlayerMP player) {
        if (owner != player) {
            if (now() >= nextOtherHint) {
                say(player, "other");
                nextOtherHint = now() + 100;
            }
            return;
        }
        if (!actions.playHeld()) request(actions.heldAction());
    }

    void request(Action action) {
        request(action, null);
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
        return rescuing(time) && time < poseEnd - (RESCUE_TICKS - HANDOFF_TICKS);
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
                case TALK, PET, FEED, WAVE, BOW, STRETCH, POSE -> {}
                default -> say(owner, "too_fast");
            }
        }
        if (decision != LatteActionGate.Decision.ALLOW) return false;
        // A pending meal or coffee request must not spend inventory or replace the totem in her hand.
        if (rescuing(time)) {
            if (handingTotem(time) && !duringHandoff(action)) return false;
            switch (action) {
                case FEED, PET, TALK, WAVE, BOW, STRETCH, POSE -> {
                    return false;
                }
                default -> {}
            }
        }
        return (action != Action.TALK && action != Action.FEED) || !atTable(time);
    }

    void worry(DamageSource source, float amount) {
        if (growth.trial.busy() || body == null || !(amount > 0) || !LatteService.noticeable(source)) return;
        if (source.getEntity() instanceof EntityLivingBase mob) defend(mob);
        presence.sample(now(), owner.getHealth());
    }

    private void resolveInjury(long time) {
        LattePose reaction = presence
            .resolve(time, owner.getHealth(), owner.getMaxHealth(), owner.getAbsorptionAmount());
        if (reaction == null || growth.trial.busy() || atTable(time) || rescuing(time)) return;
        if (reaction == LattePose.WORRY) act(reaction, 36, Cue.WORRY);
        else if (time >= poseEnd) act(reaction, 18, Cue.SYNC);
        else if (together()) face(body, owner);
    }

    void joined(EntityLivingBase target) {
        if (!(target instanceof IMob)) return;
        defend(target);
        trust(target, true, now());
    }

    void trust(EntityLivingBase foe, boolean ownerAttacked, long time) {
        if (growth.trial.busy() || !travelling() || foe.worldObj != owner.worldObj) {
            trust.reset();
            return;
        }
        if (!LatteWeapons.hostile(this, foe)) return;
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
        if (!growth.trial.busy() && travelling()
            && LatteWeapons.hostile(this, target)
            && trust.struck(target.getEntityId(), now())) remember(LatteGrowth.HELP);
    }

    void defend(EntityLivingBase entity) {
        if (body != null && !bond.stay && !growth.trial.busy() && LatteWeapons.hostile(this, entity)) {
            threat = entity;
            lastHit = now();
        }
    }

    boolean rescue(DamageSource source) {
        if (!LatteService.ordinary(source) || owner.posY < 0 || now() < bond.rescue || owner.isDead) return false;
        boolean waiting = bond.stay || returning();
        weapons.cancelAim();
        recall(true);
        presence.rescued(now());
        if (waiting) bond.returnAt = now() + LattePresence.CALM;
        bond.rescue = now() + (bond.charm(Kind.STAR) ? 3600 : 6000);
        bond.changed();
        owner.setHealth(Math.max(1, owner.getMaxHealth() * 0.30F));
        owner.deathTime = 0;
        owner.hurtResistantTime = 40;
        owner.extinguish();
        owner.fallDistance = 0;
        owner.motionY = Math.max(0, owner.motionY);
        owner.addPotionEffect(new PotionEffect(Potion.regeneration.id, 240, 1));
        owner.addPotionEffect(new PotionEffect(Potion.field_76444_x.id, 240, 1));
        int protection = growth.protectionTicks() + (bond.charm(Kind.KNOT) ? 40 : 0);
        owner.addPotionEffect(new PotionEffect(Potion.resistance.id, protection, 3));
        if (bond.charm(Kind.DEW)) {
            owner.removePotionEffect(Potion.poison.id);
            owner.removePotionEffect(Potion.wither.id);
            owner.removePotionEffect(Potion.blindness.id);
        }
        if (bond.charm(Kind.PEARL)) {
            owner.addPotionEffect(new PotionEffect(Potion.waterBreathing.id, 900, 0));
            owner.addPotionEffect(new PotionEffect(Potion.nightVision.id, 900, 0));
        }
        owner.addPotionEffect(new PotionEffect(Potion.fireResistance.id, 240, 0));
        if (source.getEntity() instanceof EntityLivingBase mob) defend(mob);
        // Other mods may deny the cross-dimensional spawn. Preserve the owner's rescue and retry the body on tick.
        if (body != null) face(body, owner);
        act(LattePose.RESCUE, RESCUE_TICKS, Cue.RESCUE);
        if (!bond.mounted) say(owner, "rescued");
        return true;
    }

    boolean hit(LatteActor actor, DamageSource source, float damage) {
        if (actor != body) return battle.hit(actor, source, damage);
        if (LatteWeapons.foreignPlayerHit(owner, source)) return false;
        if (source.getEntity() instanceof EntityLivingBase attacker && attacker instanceof IMob) {
            defend(attacker);
            trust(attacker, false, now());
        }
        if (now() >= poseEnd) act(LattePose.HURT, 10, Cue.SYNC);
        return true;
    }

    void tick() {
        if (body == null) {
            if (owner.ticksExisted % 60 == 0) restore();
            return;
        }
        long time = now();
        if (presence.pending()) resolveInjury(time);
        if (returning() && (bond.stay || growth.trial.busy())) cancelReturn();
        weapons.tick(this, time);
        if ((time & 3) == 0) {
            if (missing(body) || (!bond.stay && body.worldObj != owner.worldObj)) {
                restore();
                return;
            }
            pin();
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
    }

    void remember(int event) {
        if (event == LatteGrowth.HELP && !growth.trial.busy()) conversation.remember(LatteChannel.Topic.FIGHT, now());
        if ((growth.care & event) != 0 || growth.trial.busy() || !growth.recording()) return;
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
            body.pose(next);
            send(Cue.SYNC);
        }
    }

    private void routine(long time) {
        if (handingTotem(time)) {
            face(body, owner);
            return;
        }
        if (time % 20 == 0 && time >= poseEnd && threat == null) actions.checkLead();
        if (bond.stay) {
            weapons.cancelAim();
            if (atTable(time) && body.worldObj == owner.worldObj) face(body, owner);
            if (body.getDistanceSq(bond.x, bond.y, bond.z) > 3) {
                if (!sitAtHome()) recall();
                send(Cue.SYNC);
                return;
            }
            if (fishing.watch(this, time, body.getDistanceSqToEntity(owner))) return;
            if (time >= poseEnd) rest(time, together());
            return;
        }
        double distance = owner.getDistanceSqToEntity(body);
        if ((distance > 22 * 22 || body.posY < 1) && owner.posY >= 2) {
            if (time < nextCatchUp) return;
            recall();
            if (body == null || time < nextCatchUp) return;
            distance = owner.getDistanceSqToEntity(body);
        }
        if (threat != null && (time - lastHit > 240 || !LatteWeapons.hostile(this, threat)
            || threat.getDistanceSqToEntity(owner) > (bond.charm(Kind.LENS) ? 576 : 324))) threat = null;
        if (threat != null) {
            resting = false;
            presence.wake();
            fishing.clear();
            finishWatching(time);
            face(body, threat);
            if (beyondReach(body.getDistanceSqToEntity(threat))) {
                if (!weapons.ranged(this, threat, time)) pursue(time);
            } else {
                weapons.cancelAim();
                if (!body.canEntityBeSeen(threat)) {
                    pursue(time);
                    return;
                }
                if (!body.getNavigator()
                    .noPath())
                    body.getNavigator()
                        .clearPathEntity();
                if (time >= nextStrike) {
                    nextStrike = time + Math.max(9, 21 - growth.agility / 9);
                    strike(threat);
                }
            }
        } else {
            weapons.cancelAim();
            if (returnToSeat(time)) return;
            if (atTable(time) || time < poseEnd && distance <= 36
                && body.pose()
                    .facingOwner()) {
                face(body, owner);
                return;
            }
            if (fishing.watch(this, time, distance)) return;
            follow(time, distance);
        }
    }

    private void pursue(long time) {
        if (time % 12 == 0 && threat != null) body.getNavigator()
            .tryMoveToEntityLiving(threat, 1.3);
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
        if (distance > 9 || yieldSpace) {
            resting = false;
            presence.wake();
            if (time % LattePresence.NAVIGATION != 0) return;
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
            double pace = 1.05 + growth.agility / 250D;
            if (bond.charm(Kind.PLUME)) pace *= 1.2;
            if (!stepAside(pace) && distance > 9) body.getNavigator()
                .tryMoveToEntityLiving(owner, pace);
        } else {
            if (!body.getNavigator()
                .noPath())
                body.getNavigator()
                    .clearPathEntity();
            if (time >= poseEnd) rest(time, true);
            if (!resting) face(body, owner);
        }
    }

    /** Prefer a walkable place behind one shoulder. Never teleport or dig to get out of a player's way. */
    private boolean stepAside(double pace) {
        double yaw = Math.toRadians(owner.rotationYaw);
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        double side = (body.posX - owner.posX) * cos + (body.posZ - owner.posZ) * sin >= 0 ? 1.65 : -1.65;
        int y = MathHelper.floor_double(owner.boundingBox.minY);
        for (int attempt = 0; attempt < 2; attempt++, side = -side) {
            int x = MathHelper.floor_double(owner.posX + sin + side * cos);
            int z = MathHelper.floor_double(owner.posZ - cos + side * sin);
            World w = owner.worldObj;
            if (w.blockExists(x, y, z) && World.doesBlockHaveSolidTopSurface(w, x, y - 1, z)
                && w.isAirBlock(x, y, z)
                && w.isAirBlock(x, y + 1, z)
                && body.getNavigator()
                    .tryMoveToXYZ(x + .5, y, z + .5, pace))
                return true;
        }
        return false;
    }

    static boolean beyondReach(double distanceSquared) {
        return distanceSquared > 3 * 3;
    }

    void strike(EntityLivingBase target) {
        int damage = 5 + growth.power / 6 + (bond.charm(Kind.RIBBON) ? 5 : 0);
        weapons.melee(this, target, damage);
        if (body.pose() != LattePose.RESCUE) act(LattePose.ATTACK, 9, Cue.SYNC);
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
