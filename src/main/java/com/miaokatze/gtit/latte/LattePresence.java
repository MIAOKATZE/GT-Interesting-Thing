// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

/** Session-only reactions. No timers here can award memories, consume food or affect combat. */
final class LattePresence {

    static final int CALM = 12 * 20;
    static final int NAVIGATION = 12;
    private long followedAt = -1, stalledAt;
    private double gap, goalX, goalY, goalZ;
    private long routedAt = -1;
    private int routeDelay;
    private boolean yielding;
    private float facing;
    private double routeX, routeY, routeZ, routeGap;
    private long sampled = -1;
    private float before;
    private long lastLoss = -1;
    private boolean warned;
    private long quietSince = -1;
    private long pointedAt = -1;
    private double x, y, z;

    /** Forge's hurt callback precedes armor, absorption and even cancellation by later handlers. */
    void sample(long time, float health) {
        if (!(health > 0) || !Float.isFinite(health)) return;
        if (sampled < 0 || time < sampled || time - sampled > 1) {
            sampled = time;
            before = health;
        }
    }

    void rescued(long time) {
        sampled = -1;
        warned = true;
        lastLoss = time;
        wake();
    }

    void clear() {
        sampled = lastLoss = quietSince = pointedAt = -1;
        arrived();
        warned = false;
    }

    void arrived() {
        followedAt = routedAt = -1;
    }

    /** Sample actual movement independently of path requests. A working route keeps its vanilla timeout. */
    boolean routeDue(long time, int phase, boolean obstructing, boolean active, double distanceSq, double px, double py,
        double pz, float yaw) {
        boolean fresh = routedAt < 0 || time < routedAt || time - routedAt > 100;
        double dx = px - routeX, dy = py - routeY, dz = pz - routeZ;
        boolean changed = obstructing != yielding || dx * dx + dy * dy + dz * dz > 1
            || obstructing && Math.abs(Math.IEEEremainder(yaw - facing, 360)) > 25;
        if (fresh) {
            // Spread the first search over three routine ticks, even after a server-wide dimension transfer.
            if (Math.floorMod(time / 4 + phase, 3L) != 0) return false;
        } else if (!changed && active || time - routedAt < NAVIGATION) return false;
        double distance = Math.sqrt(distanceSq);
        boolean resume = fresh || changed || Math.abs(distance - routeGap) >= .5;
        if (!resume && time - routedAt < routeDelay) return false;
        routeDelay = resume ? NAVIGATION : Math.min(80, routeDelay * 2);
        routedAt = time;
        yielding = obstructing;
        routeX = px;
        routeY = py;
        routeZ = pz;
        facing = yaw;
        routeGap = distance;
        return true;
    }

    boolean pending() {
        return sampled >= 0;
    }

    LattePose resolve(long time, float health, float max, float absorption) {
        long start = sampled;
        sampled = -1;
        if (start < 0 || time < start
            || time - start > 1
            || !(max > 0)
            || !Float.isFinite(max)
            || !(health > 0 && health < before)
            || !Float.isFinite(absorption)) return null;
        boolean fresh = lastLoss < 0 || time < lastLoss || time - lastLoss > CALM;
        if (fresh) warned = false;
        lastLoss = time;
        wake();
        if (warned) return null;
        if (before - health >= max * .25F || health + Math.max(0, absorption) <= max * .3F) {
            warned = true;
            return LattePose.WORRY;
        }
        return fresh ? LattePose.LISTEN : null;
    }

    boolean calm(long time) {
        return lastLoss < 0 || time - lastLoss >= CALM;
    }

    void wake() {
        quietSince = -1;
    }

    /** Use displacement from the start of the pause so even a slow walk wakes her. */
    boolean resting(long time, double px, double py, double pz, int delay) {
        double dx = px - x, dy = py - y, dz = pz - z;
        if (quietSince < 0 || time < quietSince || dx * dx + dy * dy + dz * dz > .25) {
            x = px;
            y = py;
            z = pz;
            quietSince = time;
        }
        return time - quietSince >= delay;
    }

    /** Partial paths can be "successful" forever across a factory ceiling. Measure actual progress. */
    boolean stranded(long time, double distanceSq, double px, double py, double pz) {
        if (!(distanceSq > 36) || !Double.isFinite(distanceSq)) {
            followedAt = -1;
            return false;
        }
        double dx = px - goalX, dy = py - goalY, dz = pz - goalZ;
        // Make a fresh attempt after a break, real progress, or a shove that put her further away.
        double distance = Math.sqrt(distanceSq);
        if (followedAt < 0 || time < followedAt
            || time - followedAt > NAVIGATION
            || dx * dx + dy * dy + dz * dz > 1
            || distance <= gap - .5
            || distance >= gap + 2) {
            stalledAt = time;
            gap = distance;
            goalX = px;
            goalY = py;
            goalZ = pz;
        }
        followedAt = time;
        if (time - stalledAt < 3 * 20) return false;
        // Bound the landing search even when there is no safe ground.
        stalledAt = time;
        return true;
    }

    /** One short pause per approach. Holding the crosshair still must eventually free the block behind her. */
    boolean pauseForHand(long time, boolean aimed) {
        if (!aimed) {
            pointedAt = -1;
            return false;
        }
        if (pointedAt < 0 || time < pointedAt) pointedAt = time;
        return time - pointedAt < 32;
    }

    /** Only yield when standing on the owner or in the narrow corridor in front of the crosshair. */
    static boolean obstructs(double dx, double dz, float yaw) {
        double distance = dx * dx + dz * dz;
        if (distance < .81) return true;
        if (distance > 9) return false;
        double radians = Math.toRadians(yaw);
        return dz * Math.cos(radians) - dx * Math.sin(radians) > 0
            && Math.abs(dx * Math.cos(radians) + dz * Math.sin(radians)) < .7;
    }
}
