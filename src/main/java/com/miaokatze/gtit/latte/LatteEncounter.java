// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteService.say;
import static com.miaokatze.gtit.latte.LatteSession.face;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.play.server.S2APacketParticles;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteWeapons.Fire;

/** Each trial is personal. Only the owner or that owner's companion can advance its health ledger. */
final class LatteEncounter {

    private final LatteSession s;
    private final LatteGrowth g;
    private final EntityPlayerMP player;
    private final Round round = new Round();
    private LatteActor tabby;
    private long nextLatte;
    private DamageSource claw;
    private int markerY;
    private Pounce line;

    LatteEncounter(LatteSession s) {
        this.s = s;
        g = s.growth;
        player = s.owner;
    }

    LattePose pose() {
        return tabby == null ? LattePose.IDLE : round.pose;
    }

    int remaining() {
        return tabby == null ? 0 : round.remaining(s.now());
    }

    /** One short match. Only a new invitation resets the clock and healing budget. */
    static final class Round {

        static final int LIMIT = 120 * 20;
        static final int CONTACT = 8;
        static final int OPENING_PAUSE = 9;
        LattePose pose = LattePose.IDLE;
        private long until;
        private long deadline;
        private boolean armed;
        private int healing;

        void start(long now) {
            deadline = now + LIMIT;
            healing = 36;
            enter(LattePose.YOWL, now);
        }

        private void enter(LattePose next, long now) {
            pose = next;
            until = now + next.sparTicks();
            armed = next == LattePose.POUNCE;
        }

        void rest(long now) {
            int pause = pose == LattePose.YOWL ? OPENING_PAUSE : 20;
            enter(LattePose.IDLE, now);
            until = now + pause;
        }

        boolean expired(long now) {
            return now >= deadline;
        }

        int remaining(long now) {
            return (int) Math.max(0, Math.min(255, until - now));
        }

        boolean advance(long now, LatteGrowth growth) {
            if (now < until) return false;
            // Never skip over a warning to catch up after a clock jump.
            switch (pose) {
                case IDLE -> enter(LattePose.HISS, now);
                case HISS -> enter(LattePose.POUNCE, now);
                case POUNCE -> enter(LattePose.CHEW, now);
                case CHEW -> {
                    int gain = Math.min(Math.min(12, healing), LatteGrowth.TABBY_HP - growth.health);
                    healing -= gain;
                    growth.health += gain;
                    rest(now);
                }
                default -> rest(now);
            }
            return true;
        }

        boolean contact(long now) {
            if (!armed || now < until - pose.sparTicks() + CONTACT || now >= until) return false;
            armed = false;
            return true;
        }

        boolean interrupt(long now) {
            if (pose != LattePose.CHEW || now >= until) return false;
            enter(LattePose.STAGGER, now);
            return true;
        }

        float damage(float base, long now) {
            // Keep non-finite input invalid and leave the per-hit cap in the health ledger.
            if (pose != LattePose.STAGGER || now >= until || !Float.isFinite(base)) return base;
            return Math.min(Float.MAX_VALUE, base * 1.5F);
        }
    }

    /** A fixed aim line in the XZ plane, shared by the warning, launch and contact test. */
    static final class Pounce {

        final double x, z, dx, dz, travel;

        Pounce(double x, double z, double targetX, double targetZ) {
            this.x = x;
            this.z = z;
            double length = Math.hypot(targetX - x, targetZ - z);
            dx = length < .001 ? 0 : (targetX - x) / length;
            dz = length < .001 ? 1 : (targetZ - z) / length;
            travel = Math.max(0, Math.min(6, length - 1.75));
        }

        boolean reaches(double catX, double catZ, double px, double pz, double height) {
            double u = px - x, v = pz - z;
            double along = u * dx + v * dz;
            double offset = Math.abs(u * dz - v * dx);
            return Math.abs(height) <= 2 && along >= 0
                && along <= travel + 3
                && offset <= 1.5
                && (catX - px) * (catX - px) + (catZ - pz) * (catZ - pz) <= 9;
        }
    }

    void visit(int x, int z) {
        if (player.dimension != 0 || !g.ready()) return;
        g.targetX = x;
        g.targetZ = z;
        s.bond.changed();
        if (near()) {
            BattlefieldMap.get(player.worldObj)
                .remember(x, z, markerY);
            s.actions.open();
        }
    }

    private double distance() {
        double x = player.posX - g.targetX - 0.5;
        double z = player.posZ - g.targetZ - 0.5;
        return x * x + z * z;
    }

    boolean near() {
        if (g.targetX == LatteGrowth.NO_CLUE || player.dimension != 0 || distance() > 144) return false;
        World w = player.worldObj;
        if (!w.blockExists(g.targetX, 64, g.targetZ)) return false;
        if (BattlefieldMap.isMarker(w, g.targetX, markerY, g.targetZ)) return Math.abs(markerY - 1 - player.posY) < 5;
        int foot = (int) player.posY;
        return findMarker(w, foot - 3, foot + 5);
    }

    private boolean findMarker(World w, int from, int to) {
        for (int y = Math.max(1, from); y <= Math.min(255, to); y++) {
            if (!BattlefieldMap.isMarker(w, g.targetX, y, g.targetZ)) continue;
            markerY = y;
            return true;
        }
        return false;
    }

    /** The fighting area is wider than the entry gate. */
    private boolean insideArena() {
        World world = player.worldObj;
        return inBounds(player.dimension, distance(), markerY - player.posY)
            && world.blockExists(g.targetX, markerY, g.targetZ)
            && BattlefieldMap.isMarker(world, g.targetX, markerY, g.targetZ);
    }

    static boolean inBounds(int dimension, double distanceSquared, double height) {
        return dimension == 0 && distanceSquared <= 38 * 38 && Math.abs(height) <= 16;
    }

    void choose(Action action) {
        if (action == Action.WITHDRAW) {
            withdraw();
            return;
        }
        if (action != Action.DUET || !g.ready()) return;
        if (!near() || s.bond.stay || !s.together() || LatteSession.missing(s.body) || !g.start(g.targetX, g.targetZ)) {
            say(player, "bring");
            return;
        }
        s.threat = null;
        s.weapons.cancelAim();
        s.bond.changed();
        s.body.getNavigator()
            .clearPathEntity();
        if (!spawn()) {
            withdraw();
            return;
        }
        long now = s.now();
        round.start(now);
        tabby.pose(round.pose);
        nextLatte = now + round.remaining(now) + Round.OPENING_PAUSE + 16;
        s.act(LattePose.SPECIAL, 40, Cue.START);
    }

    void clear() {
        if (tabby != null) tabby.retire();
        tabby = null;
        line = null;
    }

    void resume() {
        if (!g.trial.duelling()) return;
        // Same-session body recovery only. Login and dimension changes already ended the match.
        // LatteSession.restore() sends the resulting view once after the body is ready.
        if (s.body == null || !insideArena() || round.expired(s.now()) || LatteSession.missing(tabby) && !replace())
            s.leaveArena();
    }

    private void withdraw() {
        if (g.withdraw()) end(false);
    }

    private void end(boolean won) {
        clear();
        s.weapons.cancelAim();
        if (s.body != null) s.body.getNavigator()
            .clearPathEntity();
        s.bond.changed();
        if (won && s.body != null && !s.handingTotem(s.now())) s.act(LattePose.WIN, 55, Cue.SYNC);
        else s.send(Cue.SYNC);
    }

    /** Only the synchronous claw strike from this owner's live opponent may end a match instead of killing. */
    boolean spare(DamageSource source) {
        // The exact source is held only during this owner's strike. Reflected damage may already have retired it.
        if (source == null || source != claw) return false;
        player.setHealth(1);
        player.deathTime = 0;
        withdraw();
        return true;
    }

    void resetTabby() {
        if (!g.trial.duelling()) return;
        if (!insideArena() || round.expired(s.now()) || !replace()) withdraw();
        else s.send(Cue.SYNC);
    }

    private boolean replace() {
        if (!spawn()) return false;
        s.weapons.cancelAim();
        round.rest(s.now());
        return true;
    }

    private boolean spawn() {
        clear();
        World world = player.worldObj;
        tabby = new LatteActor(world);
        tabby.bind(s, true);
        // The north aisle faces the gate. Keep the center free and never spawn inside player additions.
        boolean found = false;
        for (int dx : new int[] { -4, 4, -9, 9 }) {
            tabby.setLocationAndAngles(g.targetX + .5 + dx, markerY - 1, g.targetZ - 7.5, 0, 0);
            if (world.getCollidingBoundingBoxes(tabby, tabby.boundingBox)
                .isEmpty() && world.checkNoEntityCollision(tabby.boundingBox)) {
                found = true;
                break;
            }
        }
        if (!found || !world.spawnEntityInWorld(tabby)) {
            clear();
            return false;
        }
        face(tabby, player);
        effect("largesmoke", 14);
        return true;
    }

    boolean hit(LatteActor actor, DamageSource source, float damage) {
        if (actor == null || actor != tabby
            || actor.session != s
            || !player.isEntityAlive()
            || player.worldObj != actor.worldObj
            || source.getEntity() != player
            || !insideArena()) return false;
        long now = s.now();
        if (round.expired(now) || !g.hit(round.damage(damage, now))) return false;
        if (g.trial.duelling() && round.interrupt(now)) {
            actor.pose(LattePose.STAGGER);
            effect("crit", 12);
        }
        afterHit(false);
        return true;
    }

    private void afterHit(boolean companion) {
        if (!g.trial.duelling()) {
            effect("explode", 16);
            end(true);
            return;
        }
        s.bond.changed();
        if (companion) s.act(LattePose.ATTACK, 11, Cue.SYNC);
        else s.send(Cue.SYNC);
    }

    static int interval(LatteGrowth g) {
        return 26 - g.agility / 12;
    }

    static int force(LatteGrowth g, boolean ranged) {
        return Math.round((9 + g.power / 6) * LatteWeapons.multiplier(g.training, ranged));
    }

    boolean canShoot(EntityLivingBase target) {
        return g.trial.duelling() && tabby != null
            && target == tabby
            && tabby.session == s
            && !LatteSession.missing(tabby)
            && s.body != null
            && s.body.worldObj == tabby.worldObj
            && player.worldObj == tabby.worldObj
            && player.isEntityAlive();
    }

    void tick(long time) {
        if (round.expired(time) || !insideArena()) {
            withdraw();
            return;
        }
        if (LatteSession.missing(tabby) || tabby.getDistanceSq(g.targetX + .5, markerY - 1, g.targetZ + .5) > 32 * 32) {
            resetTabby();
            return;
        }
        int before = g.health;
        boolean changed = round.advance(time, g);
        if (changed) {
            tabby.pose(round.pose);
            if (round.pose == LattePose.HISS) warn();
            if (round.pose == LattePose.POUNCE) launch();
            if (g.health > before) {
                s.bond.changed();
                effect("heart", 5);
            }
        }
        if (round.pose == LattePose.IDLE) face(tabby, player);
        if (round.contact(time)) {
            land();
            if (tabby == null || !player.isEntityAlive() || s.body == null) return;
        }
        boolean delivering = s.handingTotem(time);
        face(s.body, delivering ? player : tabby);
        // A hit already carries this tick's pose and timer. Do not send a second update for the same transition.
        if (!delivering && time >= nextLatte && assist(time)) return;
        if (changed) s.send(Cue.SYNC);
    }

    private void warn() {
        line = new Pounce(tabby.posX, tabby.posZ, player.posX, player.posZ);
        float yaw = (float) Math.toDegrees(Math.atan2(-line.dx, line.dz));
        tabby.rotationYaw += MathHelper.wrapAngleTo180_float(yaw - tabby.rotationYaw);
        tabby.rotationYawHead = tabby.rotationYaw;

        // A few embers along the committed direction, visible only to this owner and stopping at solid cover.
        double length = line.travel + 3;
        double y = tabby.posY + .2;
        Vec3 from = Vec3.createVectorHelper(line.x, y, line.z);
        Vec3 to = Vec3.createVectorHelper(line.x + line.dx * length, y, line.z + line.dz * length);
        MovingObjectPosition wall = tabby.worldObj.rayTraceBlocks(from, to);
        if (wall != null) length = Math.hypot(wall.hitVec.xCoord - line.x, wall.hitVec.zCoord - line.z);
        for (double d = 1.5; d <= length; d += .9) {
            particles("flame", line.x + d * line.dx, y, line.z + d * line.dz, .03F, 1);
        }
    }

    private void launch() {
        // Eight ticks of vanilla gravity and drag on the arena floor. Let moveEntity clip motion at walls.
        tabby.motionX = line.dx * line.travel * .25;
        tabby.motionZ = line.dz * line.travel * .25;
        tabby.motionY = .28;
        tabby.velocityChanged = true;
    }

    private void land() {
        tabby.motionX = tabby.motionZ = 0;
        tabby.velocityChanged = true;
        particles("cloud", tabby.posX, tabby.posY + .15, tabby.posZ, .6F, 6);
        if (!line.reaches(tabby.posX, tabby.posZ, player.posX, player.posZ, player.posY - tabby.posY)
            || !tabby.canEntityBeSeen(player)) return;
        // A tall model may see over a wall which its paws cannot reach through.
        Vec3 from = Vec3.createVectorHelper(tabby.posX, tabby.posY + .6, tabby.posZ);
        Vec3 to = Vec3.createVectorHelper(player.posX, player.posY + .6, player.posZ);
        if (tabby.worldObj.rayTraceBlocks(from, to) != null) return;
        claw = DamageSource.causeMobDamage(tabby);
        try {
            player.attackEntityFrom(claw, 9);
        } finally {
            claw = null;
        }
    }

    private boolean assist(long time) {
        double distance = s.body.getDistanceSqToEntity(tabby);
        Fire shot = Fire.CLOSE;
        if (LatteSession.beyondReach(distance)) shot = s.weapons.duet(s, tabby, time);
        else s.weapons.cancelAim();
        if (shot == Fire.DRAW) {
            nextLatte = time + 4;
            return false;
        }
        boolean ranged = shot == Fire.RELEASE;
        if (!ranged && (distance > 18 || !s.body.canEntityBeSeen(tabby))) {
            boolean walking = s.body.getNavigator()
                .tryMoveToEntityLiving(tabby, 1.45);
            if ((!walking || distance > 144) && s.body.canEntityBeSeen(tabby)) closeDistance();
            nextLatte = time + 8;
            return false;
        }
        nextLatte = time + interval(g);
        if (!g.hit(round.damage(force(g, ranged), time))) return false;
        if (ranged) tracer();
        effect("crit", 6);
        afterHit(true);
        return true;
    }

    private void closeDistance() {
        // Keep the existing catch-up move on her own side of the opponent. Never put her inside a wall or a player.
        double dx = s.body.posX - tabby.posX, dz = s.body.posZ - tabby.posZ;
        double range = Math.hypot(dx, dz);
        if (range < 2.1) return;
        double x = tabby.posX + dx * 2.1 / range, z = tabby.posZ + dz * 2.1 / range;
        World world = tabby.worldObj;
        int floor = MathHelper.floor_double(tabby.posY) - 1;
        if (!World.doesBlockHaveSolidTopSurface(world, MathHelper.floor_double(x), floor, MathHelper.floor_double(z)))
            return;
        AxisAlignedBB space = s.body.boundingBox
            .getOffsetBoundingBox(x - s.body.posX, tabby.posY - s.body.posY, z - s.body.posZ);
        if (world.getCollidingBoundingBoxes(s.body, space)
            .isEmpty() && world.checkNoEntityCollision(space, s.body)) s.appear(world, x, tabby.posY, z);
    }

    private void tracer() {
        double eye = s.body.posY + s.body.getEyeHeight();
        for (int i = 1; i <= 5; i++) {
            double t = i / 6.0;
            particles(
                "crit",
                s.body.posX + (tabby.posX - s.body.posX) * t,
                eye + (tabby.posY + tabby.height * .55 - eye) * t,
                s.body.posZ + (tabby.posZ - s.body.posZ) * t,
                0,
                1);
        }
    }

    private void effect(String name, int count) {
        particles(name, tabby.posX, tabby.posY + tabby.height * .6, tabby.posZ, .45F, count);
    }

    private void particles(String name, double x, double y, double z, float spread, int count) {
        if (player.playerNetServerHandler == null) return;
        player.playerNetServerHandler.sendPacket(
            new S2APacketParticles(name, (float) x, (float) y, (float) z, spread, spread * .3F, spread, .02F, count));
    }
}
