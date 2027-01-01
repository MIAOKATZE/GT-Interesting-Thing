// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.Vec3;

import com.miaokatze.gtit.latte.LatteActor.Beat;
import com.miaokatze.gtit.latte.LatteGrowth.Form;

/** One encounter per owner. Only observed attacks can nominate an opponent. */
final class LatteCombat {

    static final int SELF = 1, ASSIST = 2, GUARD = 3, RESCUE = 4;
    private static final int FORGET = 240, SWITCH = 8;
    private final LatteSession s;
    private EntityLivingBase focus, alternative;
    private long lastHit, lockUntil, otherHit, progressAt, nextMove, nextStrike, nextShot;
    private int reason, otherReason;
    private long outside = -1, blocked = -1, retreatUntil, restUntil, comfortUntil;
    private double closest;
    private boolean close, stepRight;

    LatteCombat(LatteSession s) {
        this.s = s;
    }

    static int interval(Form form, int agility) {
        // A regular vanilla target accepts another equal hit after ten ticks.
        int trained = Math.max(0, Math.min(100, agility));
        return switch (form) {
            case SOLDIER -> 12 - Math.round(trained * .02F);
            case COMPANION -> 22 - Math.round(trained * .08F);
            case KITTEN -> 24 - Math.round(trained * .08F);
        };
    }

    static int retreat(int guard) {
        return 40 - guard / 5;
    }

    static int leash(Form form) {
        return form == Form.KITTEN ? 4 : 8;
    }

    /** Stable even when two projectiles reach the owner in the same tick. */
    static boolean nearer(EntityPlayerMP owner, EntityLivingBase candidate, EntityLivingBase current) {
        if (current == null) return true;
        double a = owner.getDistanceSqToEntity(candidate), b = owner.getDistanceSqToEntity(current);
        return a < b || a == b && candidate.getEntityId() < current.getEntityId();
    }

    private boolean legal(EntityLivingBase e, boolean requirePresent) {
        return LatteWeapons.opponent(s, e) && e.worldObj == s.owner.worldObj
            && (!requirePresent && !e.addedToChunk || e.worldObj.getEntityByID(e.getEntityId()) == e)
            && e.getDistanceSqToEntity(s.owner) <= (s.bond.charm(LatteCharm.Kind.LENS) ? 576 : 324);
    }

    boolean candidate(EntityLivingBase e) {
        return legal(e, true);
    }

    private boolean valid(EntityLivingBase e, long hit, long time) {
        return e != null && time >= hit && time - hit <= FORGET && legal(e, s.handingTotem(time));
    }

    private int priority(EntityLivingBase e, int why, long hit, long now) {
        if (why == RESCUE && e == focus && now < lockUntil) return 6;
        if (now - hit > 40) return SELF;
        if (why >= GUARD && e.getDistanceSqToEntity(s.owner) <= 9) return 5;
        return Math.min(why, GUARD);
    }

    void reserve(EntityLivingBase e, int why, long time) {
        if (e == focus) return;
        if (!valid(alternative, otherHit, time)
            || priority(e, why, time, time) >= priority(alternative, otherReason, otherHit, time)) {
            alternative = e;
            otherReason = why;
            otherHit = time;
        }
    }

    boolean offer(EntityLivingBase e, int why, long time, int hold) {
        if (e == null || s.bond.stay || s.growth.trial.busy() || !legal(e, s.handingTotem(time))) return false;
        if (focus == e && s.threat == e) {
            if (why > reason || time - lastHit > 40 && time >= lockUntil) reason = why;
            lastHit = time;
            return true;
        }
        boolean live = focus == s.threat && valid(focus, lastHit, time);
        if (live) {
            int prior = priority(focus, reason, lastHit, time);
            int score = priority(e, why, time, time);
            if (score < prior || score == prior
                && (time < lockUntil || reason == RESCUE && (score < 5 || !nearer(s.owner, e, focus)))) {
                reserve(e, why, time);
                return false;
            }
            alternative = focus;
            otherReason = reason;
            otherHit = lastHit;
        } else if (alternative == e || s.threat == null) alternative = null;
        select(e, why, time, time, hold);
        return true;
    }

    private void select(EntityLivingBase e, int why, long hit, long time, int hold) {
        s.weapons.cancelAim();
        s.threat = focus = e;
        reason = why;
        lastHit = hit;
        lockUntil = time + hold;
        progressAt = nextMove = time;
        closest = Double.POSITIVE_INFINITY;
        outside = blocked = -1;
        close = false;
        if (s.body != null && why != RESCUE && !s.handingTotem(time)) ready(time);
        if (s.body != null && !s.body.getNavigator()
            .noPath()) s.body.getNavigator()
                .clearPathEntity();
    }

    // Lock-on and the end of a transient animation may occur between two AI decisions.
    void ready(long time) {
        boolean melee = close || !LatteSession.beyondReach(s.body.getDistanceSqToEntity(s.threat));
        s.body.combat(Beat.READY, s.weapons.carry(s, s.threat, time, melee));
    }

    boolean engaged(EntityLivingBase e) {
        return e != null && (e == s.threat || e == alternative && valid(e, otherHit, s.now()));
    }

    boolean defending(EntityLivingBase e) {
        return e != null && e == focus && e == s.threat && reason >= GUARD;
    }

    boolean attackedPair(EntityLivingBase e, long time) {
        return e == focus && e == s.threat && reason != ASSIST && valid(e, lastHit, time)
            || e == alternative && otherReason != ASSIST && valid(e, otherHit, time);
    }

    void effectiveHit(EntityLivingBase target, long time) {
        if (target == focus && target == s.threat) lastHit = progressAt = time;
    }

    /** A different owner or an isolated encounter must start without a pending action. */
    void reset() {
        clear();
        nextStrike = nextShot = nextMove = retreatUntil = restUntil = comfortUntil = lockUntil = 0;
        stepRight = false;
    }

    void clear() {
        if (focus != null && s.body != null)
            s.body.combat(s.body.pose() == LattePose.RESCUE ? Beat.NONE : Beat.EASE, null);
        s.threat = focus = alternative = null;
        outside = blocked = -1;
        close = false;
        s.weapons.cancelAim();
    }

    void stopGuarding(long time) {
        if (otherReason >= GUARD) alternative = null;
        if (focus == null || reason < GUARD) return;
        if (s.body != null && valid(alternative, otherHit, time)) {
            select(alternative, otherReason, otherHit, time, 20);
            alternative = null;
        } else {
            clear();
            if (s.body != null) s.body.getNavigator()
                .clearPathEntity();
        }
    }

    void check(long time) {
        if (s.threat == null) {
            if (focus != null) clear();
            return;
        }
        if (focus != s.threat) select(s.threat, SELF, time, time, 20);
        if (valid(focus, lastHit, time) && (time - progressAt <= 60 || s.weapons.winding(time) || s.weapons.due(time)))
            return;
        if (valid(alternative, otherHit, time)) {
            select(alternative, otherReason, otherHit, time, 20);
            alternative = null;
            return;
        }
        clear();
        s.body.getNavigator()
            .clearPathEntity();
    }

    void fired(long time) {
        nextStrike = Math.max(nextStrike, time + SWITCH);
        progressAt = time;
    }

    boolean due(long time) {
        return s.threat != null && (close && time == nextStrike || time == retreatUntil || s.weapons.due(time));
    }

    void comfort(long time) {
        comfortUntil = time + 600;
    }

    /** Only the impact remaining after shield and armor can interrupt a fight. Health never enters the decision. */
    void injured(float impact, long time) {
        if (s.threat == null || !(impact >= 8) || time < restUntil) return;
        if (time < comfortUntil && s.bond.charm(LatteCharm.Kind.CLOVER)) {
            comfortUntil = 0;
            return;
        }
        if (!s.growth.trial.busy() && s.bond.life.event(LatteLife.HIT, false)) s.bond.changed();
        int ticks = retreat(s.growth.guard);
        retreatUntil = time + (s.bond.charm(LatteCharm.Kind.SCARF) ? (ticks + 1) / 2 : ticks);
        restUntil = time + 200;
        nextMove = time;
        s.weapons.cancelAim();
    }

    boolean retreating(long time) {
        return time < retreatUntil;
    }

    private static boolean primed(EntityLivingBase e) {
        return e instanceof EntityCreeper creeper && (creeper.getCreeperState() > 0 || creeper.func_146078_ca());
    }

    void fight(long time) {
        LatteActor body = s.body;
        EntityLivingBase enemy = s.threat;
        Form form = s.growth.form();
        LatteSession.face(body, enemy);
        double sq = body.getDistanceSqToEntity(enemy);
        double gap = Math.sqrt(sq);
        if (gap < closest - .5) {
            closest = gap;
            progressAt = time;
        }
        if (retreating(time) || sq < 25 && primed(enemy)) {
            s.weapons.cancelAim();
            body.combat(Beat.RETREAT, s.weapons.carry(s, enemy, time, close || sq <= 9));
            returnToOwner(time, true);
            return;
        }
        if (!LatteSession.beyondReach(sq)) {
            close = true;
            outside = blocked = -1;
            s.weapons.cancelAim();
            if (!body.canEntityBeSeen(enemy)) {
                ready(time);
                pursue(time);
                return;
            }
            boolean striking = time >= nextStrike;
            if (striking) {
                nextStrike = time + interval(form, s.growth.agility);
                nextShot = time + SWITCH;
                progressAt = time;
                s.strike(enemy);
            } else ready(time);
            if (form == Form.SOLDIER && gap < 2.45) {
                // Stay just inside real reach. On a ledge the checked step can fail without a blind fallback.
                space(time, enemy, gap, 2.72);
            } else if (form == Form.KITTEN && striking && body.getDistanceSqToEntity(s.owner) > 6.25) {
                returnToOwner(time, true);
            } else if (!body.getNavigator()
                .noPath())
                body.getNavigator()
                    .clearPathEntity();
            return;
        }
        if (close) {
            if (sq < 16) outside = -1;
            else if (outside < 0) outside = time;
            if (outside < 0 || time - outside < SWITCH) {
                ready(time);
                if (sq < 16) pursue(time);
                return;
            }
            close = false;
        }
        if (time < nextShot) {
            ready(time);
            return;
        }
        if (s.weapons.ranged(s, enemy, time)) {
            // A trained shooter can give ground while aiming. Never advance through a good firing line.
            if (form == Form.SOLDIER && gap < 5.5) space(time, enemy, gap, Math.min(6, gap + 1.15));
            blocked = -1;
            return;
        }
        // Keep the actual selected ranged weapon while repositioning around a wall or a friendly.
        if (s.weapons.obstructedWeapon() != null) body.combat(Beat.WARN, s.weapons.obstructedWeapon());
        else body.combat(Beat.READY, s.weapons.carry(s, enemy, time, true));
        if (s.weapons.blockedLane()) {
            if (blocked < 0) blocked = time;
            if (time - blocked < 8) return;
            if (time - blocked < 32) {
                flank(time, enemy);
                return;
            }
        } else blocked = -1;
        pursue(time);
    }

    private void pursue(long time) {
        LatteActor b = s.body;
        EntityLivingBase enemy = s.threat;
        Form form = s.growth.form();
        int limit = leash(form);
        if (primed(enemy) || enemy.getDistanceSqToEntity(s.owner) > (limit + 3) * (limit + 3)
            || b.getDistanceSqToEntity(s.owner) > limit * limit) {
            returnToOwner(time, false);
            return;
        }
        if (time < nextMove) return;
        if (form == Form.COMPANION && enemy.getDistanceSqToEntity(s.owner) <= 25
            && b.getDistanceSqToEntity(s.owner) > 9) {
            double x = enemy.posX - s.owner.posX, z = enemy.posZ - s.owner.posZ;
            double d = Math.hypot(x, z);
            if (d > 1) {
                double side = x * (b.posZ - s.owner.posZ) - z * (b.posX - s.owner.posX) > 0 ? 1.2 : -1.2;
                double towards = Math.min(2, d * .67);
                Vec3 shoulder = LatteLanding
                    .offset(s.owner, b, form, (x * towards - side * z) / d, (z * towards + side * x) / d);
                if (shoulder != null && LatteLanding.walkTo(b, shoulder, 1.42)) {
                    nextMove = time + 8;
                    return;
                }
            }
        }
        double pace = form == Form.SOLDIER ? 1.38 : form == Form.KITTEN ? 1.16 : 1.3;
        if (form == Form.SOLDIER && b.canEntityBeSeen(enemy) && space(time, enemy, b.getDistanceToEntity(enemy), 2.68))
            return;
        nextMove = time + 12;
        LatteLanding.approach(b, enemy, pace);
    }

    private boolean space(long time, EntityLivingBase e, double gap, double reach) {
        if (time < nextMove || gap < .01) return false;
        nextMove = time + 6;
        LatteActor b = s.body;
        Vec3 p = Vec3.createVectorHelper(
            e.posX + (b.posX - e.posX) * reach / gap,
            b.posY,
            e.posZ + (b.posZ - e.posZ) * reach / gap);
        return b.getDistanceSq(p.xCoord, p.yCoord, p.zCoord) > .25 && safeStep(p, 1.34);
    }

    private void flank(long time, EntityLivingBase e) {
        if (time < nextMove) return;
        nextMove = time + 12;
        LatteActor b = s.body;
        double dx = e.posX - b.posX, dz = e.posZ - b.posZ;
        double span = Math.hypot(dx, dz);
        if (span < .01) return;
        stepRight = !stepRight;
        double offset = (stepRight ? 2 : -2) / span;
        safeStep(Vec3.createVectorHelper(b.posX + dz * offset, b.posY, b.posZ - dx * offset), 1.22);
    }

    private boolean safeStep(Vec3 p, double speed) {
        int radius = s.growth.form() == Form.SOLDIER ? 10 : leash(s.growth.form());
        return s.owner.getDistanceSq(p.xCoord, p.yCoord, p.zCoord) <= radius * radius
            && LatteLanding.adjust(s.body, p, speed);
    }

    private void returnToOwner(long time, boolean back) {
        if (time < nextMove) return;
        nextMove = time + 12;
        EntityPlayerMP owner = s.owner;
        LatteActor b = s.body;
        b.getNavigator()
            .clearPathEntity();
        if (!back && b.getDistanceSqToEntity(owner) < 9) return;
        Vec3 spot = LatteLanding.beside(owner, b, s.growth.form(), false);
        if (spot != null && (!back
            || s.threat.getDistanceSq(spot.xCoord, spot.yCoord, spot.zCoord) > s.threat.getDistanceSqToEntity(b)))
            LatteLanding.walkTo(b, spot, 1.28);
    }
}
