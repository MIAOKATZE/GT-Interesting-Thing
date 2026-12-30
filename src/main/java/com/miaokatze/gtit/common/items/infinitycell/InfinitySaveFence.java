// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.infinitycell;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.storage.ThreadedFileIOBase;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtit.util.AtomicNbtFile;

/** A crash between vanilla inventory persistence and the disk commit must not expose either side as verified stock. */
final class InfinitySaveFence {

    private static final Logger LOG = LogManager.getLogger("gtit");
    private final Path marker;
    private final Set<UUID> blocked = new HashSet<>();
    private final Set<UUID> pending = new HashSet<>();
    private long generation;
    private CompletableFuture<Void> completion;

    InfinitySaveFence(Path directory) throws IOException {
        marker = directory.resolve("save.pending");
        if (Files.notExists(marker)) return;
        NBTTagCompound record = InfinityDiskFiles.read(marker);
        if (record.getInteger("format") != 1 || !record.hasKey("disks", 10))
            throw new IOException("Invalid infinity cell save marker " + marker);
        for (String key : record.getCompoundTag("disks")
            .func_150296_c()) {
            blocked.add(InfinityDiskFiles.parseId(key));
        }
        if (blocked.isEmpty()) throw new IOException("Empty infinity cell save marker " + marker);
        LOG.error(
            "Interrupted infinity cell save. Access disabled for {}. Keep {} with the world backup.",
            blocked,
            marker);
    }

    boolean blocked(UUID id) {
        return blocked.contains(id);
    }

    boolean interrupted() {
        return !blocked.isEmpty();
    }

    /** Include older in-flight saves. A later completion must never discard an earlier quarantine. */
    synchronized long begin(Set<UUID> dirty) throws IOException {
        if (!pending.containsAll(dirty)) {
            Set<UUID> next = new HashSet<>(pending);
            next.addAll(dirty);
            write(next);
            pending.addAll(dirty);
        }
        return ++generation;
    }

    private void write(Set<UUID> ids) throws IOException {
        NBTTagCompound disks = new NBTTagCompound();
        for (UUID id : blocked) disks.setBoolean(id.toString(), true);
        for (UUID id : ids) disks.setBoolean(id.toString(), true);
        NBTTagCompound record = new NBTTagCompound();
        record.setInteger("format", 1);
        record.setTag("disks", disks);
        Files.createDirectories(marker.getParent());
        AtomicNbtFile.writeCompressedAndSync(record, marker.toFile(), InfinityDiskFiles::read);
    }

    synchronized void complete(long batch) throws IOException {
        if (batch != generation || pending.isEmpty()) return;
        if (blocked.isEmpty()) Files.deleteIfExists(marker);
        else write(java.util.Collections.emptySet());
        pending.clear();
    }

    /** Never wait for vanilla's chunk queue on a tick. Only the latest generation can release the marker. */
    synchronized void published(long batch) {
        if (batch == 0 || batch != generation) return;
        completion = CompletableFuture.runAsync(() -> {
            try {
                ThreadedFileIOBase.threadedIOInstance.waitForFinish();
                complete(batch);
            } catch (InterruptedException interrupted) {
                Thread.currentThread()
                    .interrupt();
                LOG.error("Interrupted waiting for world writes, retained {}", marker, interrupted);
            } catch (IOException | RuntimeException failure) {
                LOG.error("Could not confirm infinity cell save, retained {}", marker, failure);
            }
        });
    }

    void awaitCompletion() {
        if (completion != null) completion.join();
    }
}
