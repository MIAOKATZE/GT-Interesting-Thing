// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket.magnet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.common.items.pocket.PocketMagnetFilter.Target;

public final class PocketMagnetClaims {

    public static final int MAX_CLAIMS_PER_OWNER = 64;

    public static final int CLAIM_STALE_TICKS = 100;

    public static final class Claim {

        private final int entityId;
        private final Target destination;
        private final ItemStack carrier;
        private int hoverLeft;
        private final UUID owner;
        private final int expires;

        Claim(UUID owner, int entityId, ItemStack carrier, int hoverTicks, Target destination) {
            this.destination = destination;
            this.owner = owner;
            this.entityId = entityId;
            this.carrier = carrier;
            this.hoverLeft = hoverTicks;
            this.expires = tick + CLAIM_STALE_TICKS;
        }

        public Target destination() {
            return destination;
        }

        public int entityId() {
            return entityId;
        }

        public ItemStack carrier() {
            return carrier;
        }

        public boolean isRipe() {
            return hoverLeft <= 0;
        }

        private void advance() {
            if (hoverLeft > 0) {
                hoverLeft--;
            }
        }
    }

    private static final class Owner {

        private final Map<Integer, Claim> claims = new LinkedHashMap<>();

        private int backoffScans;
    }

    private static final Map<UUID, Owner> OWNERS = new HashMap<>();

    private static final Map<Integer, Claim> LIVE = new LinkedHashMap<>();
    private static int tick;
    private static int nextExpiry;

    private PocketMagnetClaims() {}

    public static boolean claim(UUID owner, int entityId, ItemStack carrier, int hoverTicks) {
        return claim(owner, entityId, carrier, hoverTicks, Target.POCKET);
    }

    public static boolean claim(UUID owner, int entityId, ItemStack carrier, int hoverTicks, Target destination) {
        if (owner == null || carrier == null) {
            return false;
        }
        if (LIVE.containsKey(entityId)) {
            return false;
        }
        Owner target = OWNERS.get(owner);
        if (target == null) {
            target = new Owner();
            OWNERS.put(owner, target);
        }
        if (target.claims.size() >= MAX_CLAIMS_PER_OWNER) {
            return false;
        }
        Claim claim = new Claim(owner, entityId, carrier, hoverTicks, destination);
        target.claims.put(entityId, claim);
        if (LIVE.isEmpty()) nextExpiry = claim.expires;
        LIVE.put(entityId, claim);
        return true;
    }

    public static boolean isClaimed(int entityId) {
        return LIVE.containsKey(entityId);
    }

    public static void advanceTick() {
        if (++tick != nextExpiry || LIVE.isEmpty()) return;
        Iterator<Claim> due = LIVE.values()
            .iterator();
        while (due.hasNext()) {
            Claim claim = due.next();
            if (claim.expires != tick) {
                nextExpiry = claim.expires;
                break;
            }
            due.remove();
            Owner owner = OWNERS.get(claim.owner);
            if (owner != null && owner.claims.remove(claim.entityId, claim)) pruneIfIdle(claim.owner, owner);
        }
    }

    public static void forget(UUID owner) {
        Owner removed = OWNERS.remove(owner);
        if (removed != null) for (Claim claim : removed.claims.values()) LIVE.remove(claim.entityId, claim);
    }

    public static void reset() {
        OWNERS.clear();
        LIVE.clear();
        nextExpiry = 0;
        tick = 0;
    }

    public static int ripeClaims(UUID owner, ItemStack carrier, ArrayList<Claim> out) {
        if (owner == null || carrier == null) {
            return 0;
        }
        final Owner entry = OWNERS.get(owner);
        if (entry == null) {
            return 0;
        }
        if (entry.claims.isEmpty()) {
            pruneIfIdle(owner, entry);
            return 0;
        }
        int first = out.size();
        for (Claim claim : entry.claims.values()) {
            if (claim.carrier != carrier) {
                continue;
            }
            claim.advance();
            if (claim.isRipe()) {
                out.add(claim);
            }
        }
        for (int last = out.size() - 1; first < last; first++, last--) Collections.swap(out, first, last);
        pruneIfIdle(owner, entry);
        return out.size();
    }

    public static void release(UUID owner, int entityId) {
        if (owner == null) {
            return;
        }
        final Owner entry = OWNERS.get(owner);
        if (entry != null) {
            Claim claim = entry.claims.remove(entityId);
            if (claim != null) LIVE.remove(claim.entityId, claim);
            pruneIfIdle(owner, entry);
        }
    }

    public static boolean isScanCooling(UUID owner) {
        if (owner == null) {
            return false;
        }
        final Owner entry = OWNERS.get(owner);
        if (entry == null || entry.backoffScans <= 0) {
            return false;
        }
        entry.backoffScans--;
        pruneIfIdle(owner, entry);
        return true;
    }

    public static void noteScanBackoff(UUID owner, int scans) {
        if (owner == null || scans <= 0) {
            return;
        }
        Owner entry = OWNERS.get(owner);
        if (entry == null) {
            entry = new Owner();
            OWNERS.put(owner, entry);
        }
        if (scans > entry.backoffScans) {
            entry.backoffScans = scans;
        }
    }

    public static void noteProductive(UUID owner) {
        if (owner == null) {
            return;
        }
        final Owner entry = OWNERS.get(owner);
        if (entry != null) {
            entry.backoffScans = 0;
            pruneIfIdle(owner, entry);
        }
    }

    public static int claimCount(UUID owner) {
        final Owner entry = owner == null ? null : OWNERS.get(owner);
        return entry == null ? 0 : entry.claims.size();
    }

    public static int liveClaimCount() {
        return LIVE.size();
    }

    public static int scanBackoffLeft(UUID owner) {
        final Owner entry = owner == null ? null : OWNERS.get(owner);
        return entry == null ? 0 : entry.backoffScans;
    }

    private static void pruneIfIdle(UUID owner, Owner entry) {
        if (entry.claims.isEmpty() && entry.backoffScans <= 0) {
            OWNERS.remove(owner);
        }
    }
}
