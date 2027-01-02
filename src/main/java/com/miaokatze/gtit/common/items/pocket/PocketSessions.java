// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;

import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.gtit.util.AtomicNbtFile;

/**
 * Server thread only. Queue the actual writer, never a player ID which could identify a newer writer.
 * Ordinary edits publish once at END. Movement, saves and detach are synchronous barriers.
 */
public final class PocketSessions {

    private static final Map<UUID, Writer> LIVE = new LinkedHashMap<>();
    private static final Set<Writer> READY = new LinkedHashSet<>();
    private static final Set<Writer> RETRIES = new LinkedHashSet<>();
    private static final long RETRY_NS = TimeUnit.SECONDS.toNanos(1);

    private PocketSessions() {}

    private static final class Writer {

        final UUID id;
        final PocketSession session;
        final PocketRuntimeSession runtime;
        long retryAt;
        boolean flushing;

        Writer(UUID id, PocketSession session) {
            this.id = id;
            this.session = session;
            runtime = session instanceof PocketRuntimeSession active ? active : null;
        }

        boolean dirty() {
            return runtime != null && runtime.inventory()
                .isDirty();
        }

        boolean suspended() {
            return runtime != null && runtime.isDisconnected();
        }

        void wake() {
            if (LIVE.get(id) == this && !suspended() && !RETRIES.contains(this)) READY.add(this);
        }

        void unschedule() {
            READY.remove(this);
            RETRIES.remove(this);
        }

        void release() {
            if (!LIVE.remove(id, this)) return;
            unschedule();
            if (runtime != null) runtime.release();
        }

        void requirePublished() {
            if (!flush(false, System.nanoTime()))
                throw new IllegalStateException("Pocket still has pending changes, replacement denied");
        }

        boolean flush(boolean departing, long now) {
            if (flushing || suspended() || LIVE.get(id) != this) return false;
            flushing = true;
            long before = runtime == null ? 0
                : runtime.inventory()
                    .publishedRevision();
            try {
                if (departing && runtime != null && runtime.isOpen()) runtime.close();
                else session.persistFinal();
                if (LIVE.get(id) != this) return false;
                if (!dirty()) {
                    unschedule();
                    // In-place stack changes may release space without notifying a handler.
                    if (runtime != null && runtime.hasKnownRefund()) wake();
                    return true;
                }
                if (runtime.inventory()
                    .publishedRevision() != before) {
                    // A second edit arrived during encoding. Only the first was acknowledged.
                    unschedule();
                    wake();
                } else {
                    defer(now, null);
                }
            } catch (RuntimeException failure) {
                defer(now, failure);
            } finally {
                flushing = false;
            }
            return false;
        }

        void defer(long now, RuntimeException failure) {
            if (LIVE.get(id) != this || suspended()) return;
            boolean first = !RETRIES.remove(this);
            READY.remove(this);
            retryAt = now + RETRY_NS;
            RETRIES.add(this);
            if (!first) return;
            if (failure == null) GTInterestingThing.LOG.warn("[pocket] Retaining pending pocket for {}", id);
            else GTInterestingThing.LOG.error("[pocket] Failed to save pocket for " + id, failure);
        }

        void suspend(EntityPlayerMP player) {
            unschedule();
            try {
                runtime.suspendAfterLogout(player);
            } catch (RuntimeException failure) {
                GTInterestingThing.LOG.error("[pocket] Could not capture reconnect baseline for " + id, failure);
            }
        }

        void depart(boolean stopping) {
            if (flush(true, System.nanoTime())) {
                release();
                return;
            }
            if (runtime != null && runtime.player() instanceof EntityPlayerMP player) suspend(player);
            if (stopping && retainRecovery(this)) release();
        }
    }

    public static void register(PocketSession session) {
        if (session == null || session.playerId() == null) return;
        UUID id = session.playerId();
        Writer previous = LIVE.get(id);
        if (previous != null) {
            if (previous.session == session) return;
            previous.requirePublished();
            previous.release();
        }
        Writer writer = new Writer(id, session);
        LIVE.put(id, writer);
        if (writer.runtime != null) {
            writer.runtime.inventory()
                .onDirty(writer::wake);
            if (writer.dirty() || writer.runtime.hasKnownRefund()) writer.wake();
        }
    }

    public static PocketSession peek(UUID player) {
        Writer writer = LIVE.get(player);
        return writer == null ? null : writer.session;
    }

    public static int liveSessions() {
        return LIVE.size();
    }

    public static void flushBeforeReplacement(UUID player) {
        Writer writer = LIVE.get(player);
        if (writer != null) writer.requirePublished();
    }

    /** Flush the previous owner before parsing the stack or issuing a new authority token. */
    public static void flushBeforeOpening(EntityPlayerMP player) {
        retryAfterLogin(player);
        flushBeforeReplacement(playerId(player));
    }

    static boolean onLogout(UUID id, EntityPlayerMP player) {
        Writer writer = LIVE.get(id);
        if (writer == null) return true;
        if (writer.session.player() != player) return false;
        writer.depart(false);
        return true;
    }

    static boolean afterRespawn(EntityPlayerMP player) {
        Writer writer = LIVE.get(playerId(player));
        if (writer == null || writer.runtime == null) return false;
        if (writer.runtime.rebindAfterClone(player)) {
            writer.flush(false, System.nanoTime());
            return true;
        }
        retryAfterLogin(player);
        return false;
    }

    static void retryAfterLogin(EntityPlayerMP player) {
        Writer writer = LIVE.get(playerId(player));
        if (writer == null || writer.runtime == null) return;
        PocketRuntimeSession runtime = writer.runtime;
        if (!writer.suspended()) {
            if (!(runtime.player() instanceof EntityPlayerMP previous) || previous == player) return;
            // The old connection may have disappeared before receiving its logout callback.
            if (writer.dirty()) writer.suspend(previous);
        }
        try {
            if (writer.dirty()) runtime.retryAfterLogin(player);
            if (!writer.dirty()) writer.release();
        } catch (RuntimeException failure) {
            GTInterestingThing.LOG.error("[pocket] Reconnect write still pending for " + writer.id, failure);
        }
    }

    static UUID playerId(EntityPlayer player) {
        return player == null || player.getGameProfile() == null ? null
            : player.getGameProfile()
                .getId();
    }

    public static boolean mayWriteIndependently(UUID player, ItemStack carrier) {
        return !(peek(player) instanceof PocketRuntimeSession runtime) || !runtime.ownsCarrier(carrier);
    }

    public static boolean mayTickCarrier(UUID player, ItemStack carrier) {
        return !(peek(player) instanceof PocketRuntimeSession runtime) || !runtime.ownsCarrier(carrier)
            || runtime.carrierStack() == carrier;
    }

    public static boolean flushPlayer(EntityPlayerMP player) {
        Writer writer = LIVE.get(playerId(player));
        return writer == null || (writer.session.player() == player && writer.flush(false, System.nanoTime()));
    }

    public static boolean prepareCarrierMove(EntityPlayer player, ItemStack stack) {
        return !(player instanceof EntityPlayerMP server) || mayWriteIndependently(playerId(server), stack)
            || flushPlayer(server);
    }

    public static boolean prepareContainerMove(EntityPlayer player, ItemStack clicked, int button, int mode) {
        if (!(player instanceof EntityPlayerMP server) || player.inventory == null
            || !(peek(playerId(server)) instanceof PocketRuntimeSession runtime)) return true;
        return !(runtime.ownsCarrier(clicked) || runtime.ownsCarrier(player.inventory.getItemStack())
            || mode == 2 && button >= 0 && button < 9 && runtime.ownsCarrier(player.inventory.mainInventory[button]))
            || flushPlayer(server);
    }

    public static void beforePlayerSave(EntityPlayerMP player) {
        if (!flushPlayer(player)) retainRecovery(LIVE.get(playerId(player)));
    }

    /** A recovery file is evidence for reconciliation, never an automatically redeemable second copy. */
    private static boolean retainRecovery(Writer writer) {
        if (writer == null || writer.runtime == null) return false;
        try {
            MinecraftServer server = writer.runtime.recoveryServer();
            if (server == null || server.worldServerForDimension(0) == null) return false;
            Path directory = server.worldServerForDimension(0)
                .getSaveHandler()
                .getWorldDirectory()
                .toPath()
                .resolve("data/gtit-pocket-recovery");
            Files.createDirectories(directory);
            NBTTagCompound record = writer.runtime.recoverySnapshot();
            record.setString("player", writer.id.toString());
            UUID token = UUID.fromString(record.getString("sessionToken"));
            Path target = directory.resolve(writer.id + "-" + token + ".dat");
            AtomicNbtFile.writeCompressedAndSync(record, target.toFile(), path -> {
                try (InputStream input = Files.newInputStream(path)) {
                    if (!record.equals(CompressedStreamTools.readCompressed(input)))
                        throw new IOException("Pocket recovery record did not round trip");
                }
            });
            GTInterestingThing.LOG.error("[pocket] Pending inventory retained for operator recovery at {}", target);
            return true;
        } catch (IOException | RuntimeException failure) {
            GTInterestingThing.LOG.error("[pocket] Could not retain pocket recovery for " + writer.id, failure);
            return false;
        }
    }

    static void flushTick() {
        if (!READY.isEmpty() || !RETRIES.isEmpty()) flushTick(System.nanoTime());
    }

    static void flushTick(long now) {
        // All retries have the same delay and renew at the tail.
        for (Writer writer : RETRIES) {
            if (now - writer.retryAt < 0) break;
            READY.add(writer);
        }
        if (READY.isEmpty()) return;
        Writer[] batch = READY.toArray(new Writer[READY.size()]);
        READY.clear();
        for (Writer writer : batch) {
            if (writer.dirty() || writer.runtime != null && writer.runtime.hasKnownRefund()) writer.flush(false, now);
            else RETRIES.remove(writer);
        }
    }

    public static void forget(UUID player) {
        Writer writer = LIVE.get(player);
        if (writer == null) return;
        writer.requirePublished();
        writer.release();
    }

    public static void clearAll() {
        for (UUID id : new ArrayList<>(LIVE.keySet())) forget(id);
    }

    static void flushBeforeStop() {
        for (Writer writer : new ArrayList<>(LIVE.values())) writer.depart(true);
        if (!LIVE.isEmpty()) GTInterestingThing.LOG.error("[pocket] Unresolved pockets at stop: {}", LIVE.keySet());
    }

    public static void retire(UUID player, PocketSession session) {
        Writer writer = LIVE.get(player);
        if (writer == null || writer.session != session || writer.suspended()) return;
        long now = System.nanoTime();
        if (RETRIES.contains(writer) && now - writer.retryAt < 0) return;
        if (writer.flush(false, now)) writer.release();
    }

    public static int sweepOrphans() {
        int released = 0;
        for (Writer writer : new ArrayList<>(LIVE.values())) {
            if (writer.suspended()) continue;
            try {
                if (writer.session.isOpen() || writer.session.isHeldByOwner()) continue;
                retire(writer.id, writer.session);
                if (LIVE.get(writer.id) != writer) released++;
            } catch (RuntimeException failure) {
                writer.defer(System.nanoTime(), failure);
            }
        }
        return released;
    }
}
