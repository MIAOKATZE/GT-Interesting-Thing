// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.infinitycell;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtit.util.AtomicNbtFile;

/** The manifest is the commit point. Disk revisions are immutable once named. */
final class InfinityDiskFiles {

    private static final Logger LOG = LogManager.getLogger("gtit");
    private static final int LONG_FORMAT = 2;
    private static final int EXACT_FORMAT = 3;
    private static final long NBT_BUDGET = 256L * 1024 * 1024;
    private static final String FORMAT_KEY = "format";
    private static final String DISKS = "disks";
    private static final String CHANNELS = "channels";

    private final Path directory;
    private final Path manifest;
    private Map<UUID, UUID> published = new LinkedHashMap<>();
    private int format = LONG_FORMAT;

    InfinityDiskFiles(Path directory) {
        this.directory = directory;
        this.manifest = directory.resolve("manifest.dat");
    }

    Map<UUID, NBTTagCompound> load() throws IOException {
        if (Files.notExists(manifest)) return null;
        final NBTTagCompound document = read(manifest);
        format = document.getInteger(FORMAT_KEY);
        if (!document.hasKey(FORMAT_KEY, 3) || format < LONG_FORMAT
            || format > EXACT_FORMAT
            || !document.hasKey(DISKS, 10)) {
            throw new IOException("Unknown or invalid infinity cell manifest: " + manifest);
        }
        final Map<UUID, UUID> revisions = new LinkedHashMap<>();
        final Map<UUID, NBTTagCompound> data = new LinkedHashMap<>();
        final NBTTagCompound entries = document.getCompoundTag(DISKS);
        for (final String key : entries.func_150296_c()) {
            final UUID disk = parseId(key);
            final UUID revision = parseId(entries.getString(key));
            final Path file = revisionFile(disk, revision);
            final NBTTagCompound record = read(file);
            if (!key.equals(record.getString(InfinityCellConstants.DISKUUID)) || !record.hasKey(CHANNELS, 10)) {
                throw new IOException("Invalid infinity cell disk: " + file);
            }
            revisions.put(disk, revision);
            data.put(disk, record.getCompoundTag(CHANNELS));
        }
        published = revisions;
        return data;
    }

    boolean allowsExactAmounts() {
        return format == EXACT_FORMAT;
    }

    void rejectMissingManifest() throws IOException {
        if (Files.notExists(directory)) return;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*.dat")) {
            for (final Path file : files) {
                throw new IOException("Missing infinity cell manifest with disk data present: " + file);
            }
        }
    }

    void removeAbandonedRevisions() {
        // Only after a committed manifest and all its disk files have been read successfully.
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*.dat")) {
            for (final Path file : files) {
                final String name = file.getFileName()
                    .toString();
                // <UUID>.<UUID>.dat. Ignore unrelated files and any unrecognized name.
                if (name.length() != 77 || name.charAt(36) != '.') continue;
                try {
                    final UUID disk = parseId(name.substring(0, 36));
                    final UUID revision = parseId(name.substring(37, 73));
                    if (!revision.equals(published.get(disk))) discard(file);
                } catch (IOException ignored) {}
            }
        } catch (IOException | SecurityException e) {
            LOG.warn("Could not list old infinity cell disk revisions in {}", directory, e);
        }
    }

    synchronized void save(Map<UUID, NBTTagCompound> changed, boolean writesExact) throws IOException {
        final Map<UUID, UUID> previous = published;
        publish(stage(changed), writesExact);
        // Only the successful writer owns the superseded files. Aborted stages are reclaimed on clean load.
        for (UUID disk : changed.keySet()) {
            UUID old = previous.get(disk);
            if (old != null && !old.equals(published.get(disk))) discard(revisionFile(disk, old));
        }
    }

    Map<UUID, UUID> stage(Map<UUID, NBTTagCompound> changed) throws IOException {
        Files.createDirectories(directory);
        final Map<UUID, UUID> next = new LinkedHashMap<>(published);
        final UUID revision = UUID.randomUUID();
        for (final Map.Entry<UUID, NBTTagCompound> entry : changed.entrySet()) {
            final UUID disk = entry.getKey();
            next.remove(disk);
            if (entry.getValue()
                .hasNoTags()) continue;
            final Path file = revisionFile(disk, revision);
            final NBTTagCompound record = new NBTTagCompound();
            record.setString(InfinityCellConstants.DISKUUID, disk.toString());
            record.setTag(CHANNELS, entry.getValue());
            AtomicNbtFile.writeCompressedAndSync(record, file.toFile(), InfinityDiskFiles::read);
            next.put(disk, revision);
        }
        return next;
    }

    private void publish(Map<UUID, UUID> next, boolean writesExact) throws IOException {
        final NBTTagCompound entries = new NBTTagCompound();
        for (Map.Entry<UUID, UUID> entry : next.entrySet()) {
            UUID disk = entry.getKey();
            UUID revision = entry.getValue();
            // Newly written records were also decoded before their atomic move. Never point at a missing file.
            Path path = revisionFile(disk, revision);
            if (!Files.isRegularFile(path)) throw new IOException("Missing infinity cell revision " + path);
            entries.setString(disk.toString(), revision.toString());
        }
        final NBTTagCompound document = new NBTTagCompound();
        final int nextFormat = writesExact || allowsExactAmounts() ? EXACT_FORMAT : LONG_FORMAT;
        document.setInteger(FORMAT_KEY, nextFormat);
        document.setTag(DISKS, entries);
        AtomicNbtFile.writeCompressedAndSync(document, manifest.toFile(), InfinityDiskFiles::read);
        published = next;
        format = nextFormat;
    }

    private static void discard(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException | SecurityException e) {
            LOG.warn("Could not delete old infinity cell disk revision {}", file, e);
        }
    }

    private Path revisionFile(UUID disk, UUID revision) {
        return directory.resolve(disk + "." + revision + ".dat");
    }

    static UUID parseId(String value) throws IOException {
        try {
            final UUID id = UUID.fromString(value);
            if (id.toString()
                .equals(value)) return id;
        } catch (IllegalArgumentException ignored) {}
        throw new IOException("Invalid infinity cell disk or revision ID: " + value);
    }

    static NBTTagCompound read(Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file);
            DataInputStream data = new DataInputStream(new BufferedInputStream(new GZIPInputStream(input, 8192)))) {
            final NBTTagCompound result = CompressedStreamTools.func_152456_a(data, new NBTSizeTracker(NBT_BUDGET));
            if (data.read() != -1) throw new IOException("Trailing data in infinity cell NBT: " + file);
            return result;
        } catch (RuntimeException e) {
            throw new IOException("Invalid or oversized infinity cell NBT: " + file, e);
        }
    }

    @Override
    public String toString() {
        return directory.toString();
    }
}
