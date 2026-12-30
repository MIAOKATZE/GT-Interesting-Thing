// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.infinitycell;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.event.world.WorldEvent;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtit.asm.GtitBackupLateMixinLoader;

import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.util.Platform;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Live inventory grouped by disk and channel. The server owns snapshots and the writer owns disk commits. */
public class StorageManager {

    private static final String DATA_NAME = "GTIT_InfinityCellStorage";
    private static final Logger LOG = LogManager.getLogger("gtit");
    private static volatile StorageManager instance;

    private final Map<UUID, Disk> disks = new ConcurrentHashMap<>();
    private final Map<UUID, DiskChanges> dirtyDisks = new LinkedHashMap<>();
    private final InfinityDiskFiles diskFiles;
    private final InfinityDiskSnapshots snapshots;
    private InfinitySaveFence fence;
    private long protection;
    private volatile boolean unprotected;
    private World world;
    private ExecutorService writer;
    private PendingSave pendingSave;
    private PendingSave closingSave;
    private boolean sealed;
    private long nextGeneration;

    private static final class PendingSave {

        final long generation;
        final Map<UUID, DiskChanges> changes;
        final Map<UUID, InfinityDiskSnapshots.Update> frozen;
        long protection;
        Future<Void> result;

        PendingSave(long generation, Map<UUID, DiskChanges> changes, Map<UUID, InfinityDiskSnapshots.Update> frozen) {
            this.generation = generation;
            this.changes = changes;
            this.frozen = frozen;
        }
    }

    private static final class DiskChanges {

        boolean replace;
        final Map<DataStorage, Map<Object, IAEStack<?>>> channels = new LinkedHashMap<>();

        void replace() {
            replace = true;
            channels.clear();
        }

        void mark(DataStorage storage, IAEStack<?> stack) {
            if (!replace) channels.computeIfAbsent(storage, ignored -> new LinkedHashMap<>())
                .put(storage.snapshotKey(stack), stack);
        }

        InfinityDiskSnapshots.Update capture() {
            final Map<String, Map<Object, NBTTagCompound>> update = new LinkedHashMap<>();
            channels.forEach((storage, entries) -> {
                final Map<Object, NBTTagCompound> changes = new LinkedHashMap<>();
                entries.forEach((key, stack) -> changes.put(key, storage.snapshot(stack)));
                update.put(storage.getTypeId(), changes);
            });
            return new InfinityDiskSnapshots.Update(false, update);
        }

        void forgetCommittedDeletions(DiskChanges newer, InfinityDiskSnapshots.Update frozen) {
            if (newer != null && newer.replace) return;
            channels.forEach((storage, entries) -> {
                final Map<Object, IAEStack<?>> latest = newer == null ? Collections.emptyMap()
                    : newer.channels.getOrDefault(storage, Collections.emptyMap());
                entries.forEach((key, stack) -> {
                    if (frozen.channels.get(storage.getTypeId())
                        .get(key) == null && !latest.containsKey(key)) {
                        storage.forgetSnapshotKey(stack, key);
                    }
                });
            });
        }
    }

    private volatile boolean dirty;
    private DataStorage lastStorage;
    private IAEStack<?> lastStack;

    StorageManager() {
        this(null);
        instance = this;
    }

    private StorageManager(InfinityDiskFiles diskFiles) {
        this.diskFiles = diskFiles;
        this.snapshots = diskFiles == null ? null : new InfinityDiskSnapshots(diskFiles);
        dirty = diskFiles == null;
    }

    public boolean isDirty() {
        return dirty;
    }

    void setDirty(boolean value) {
        dirty = value;
    }

    public static StorageManager getInstance() {
        return instance;
    }

    public static String storageName() {
        return DATA_NAME;
    }

    public static void openWorld(World world) throws IOException {
        final File location = world.getSaveHandler()
            .getMapFileFromName(DATA_NAME);
        if (location == null) throw new IOException("Missing save path for infinity cells");
        final StorageManager manager = open(
            location.toPath()
                .resolveSibling(DATA_NAME));
        manager.world = world;
        // Backup integration owns the ordering review; storage only chooses its writer from that capability.
        if (GtitBackupLateMixinLoader.canSaveInBackground()) {
            manager.startBackgroundWrites(Executors.newSingleThreadExecutor(task -> {
                final Thread thread = new Thread(task, "GTIT Infinity Cell IO");
                thread.setDaemon(true);
                return thread;
            }));
            LOG.info("Using background infinity cell saves");
        } else {
            LOG.info(
                "Using synchronous infinity cell saves because the installed ServerUtilities backup is unverified");
        }
        MinecraftForge.EVENT_BUS.register(manager);
    }

    static StorageManager open(Path directory) throws IOException {
        final InfinityDiskFiles files = new InfinityDiskFiles(directory);
        final StorageManager manager = new StorageManager(files);
        manager.fence = new InfinitySaveFence(directory);
        final Map<UUID, NBTTagCompound> committed = files.load();
        if (committed == null) {
            files.rejectMissingManifest();
        } else {
            manager.loadDisks(committed, files.allowsExactAmounts());
            if (!manager.fence.interrupted()) files.removeAbandonedRevisions();
        }
        instance = manager;
        return manager;
    }

    // A chunk may also be written on unload, outside WorldServer.saveAllChunks.
    @SubscribeEvent
    public void onChunkSave(ChunkDataEvent.Save event) {
        if (unprotected && !event.world.isRemote) protect();
    }

    public static void beforeInventorySave() {
        StorageManager manager = instance;
        if (manager != null && manager.unprotected && manager.world != null) manager.protect();
    }

    private synchronized void protect() {
        if (!unprotected || sealed || dirtyDisks.isEmpty()) return;
        try {
            protection = fence.begin(dirtyDisks.keySet());
            unprotected = false;
        } catch (IOException failure) {
            throw new IllegalStateException("Could not protect pending infinity cell writes in " + diskFiles, failure);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onWorldSave(WorldEvent.Save event) {
        if (event.world != this.world) return;
        try {
            requestSave();
        } catch (IOException | RuntimeException e) {
            LOG.error("Could not save infinity cell disks; pending changes will be retried", e);
        }
    }

    public static void flushPendingWorldSave() throws IOException {
        final StorageManager manager = instance;
        if (manager != null && manager.world != null && manager.dirty) manager.saveDisks();
    }

    /** Called after the final world save and before the server finishes shutting down. */
    public static void finishWorldSaveOnStop() {
        final StorageManager manager = instance;
        if (manager != null && manager.world != null) {
            manager.finishBeforeClose();
        }
    }

    public static synchronized void closeWorld() {
        final StorageManager manager = instance;
        try {
            if (manager != null && manager.world != null) MinecraftForge.EVENT_BUS.unregister(manager);
            if (manager != null) manager.finishBeforeClose();
        } finally {
            if (manager != null && manager.writer != null) manager.writer.shutdown();
            instance = null;
        }
    }

    synchronized void seal() {
        if (sealed) return;
        sealed = true;
        try {
            closingSave = freezeDirtyDisks();
        } catch (RuntimeException e) {
            LOG.error(
                "Could not capture final infinity cell changes in {}; prior committed disks remain intact",
                diskFiles,
                e);
        }
    }

    private synchronized void finishBeforeClose() {
        seal();
        boolean interrupted = Thread.interrupted();
        try {
            while (true) {
                try {
                    // FML may already have restored the frozen registry by SERVER_STOPPED.
                    drainFrozenSaves();
                    if (fence != null) fence.awaitCompletion();
                    if (!dirtyDisks.isEmpty()) {
                        LOG.error("Closing {} with {} uncaptured infinity cell disks", diskFiles, dirtyDisks.size());
                    }
                    return;
                } catch (InterruptedIOException e) {
                    interrupted = true;
                    Thread.interrupted();
                } catch (IOException | RuntimeException e) {
                    LOG.error("Could not commit infinity cell disks before closing this world", e);
                    return;
                }
            }
        } finally {
            if (interrupted) Thread.currentThread()
                .interrupt();
        }
    }

    void startBackgroundWrites(ExecutorService executor) {
        writer = executor;
    }

    synchronized void requestSave() throws IOException {
        if (sealed) return;
        if (writer == null) {
            saveDisks();
            return;
        }
        if (pendingSave != null && pendingSave.result != null) {
            if (!pendingSave.result.isDone()) return;
            finishPendingSave();
        }
        if (pendingSave == null) pendingSave = freezeDirtyDisks();
        if (pendingSave != null) submitPendingSave();
    }

    synchronized void saveDisks() throws IOException {
        if (diskFiles == null) return;
        drainFrozenSaves();
        if (sealed) return;
        pendingSave = freezeDirtyDisks();
        finishPendingSave();
    }

    private void drainFrozenSaves() throws IOException {
        finishPendingSave();
        if (closingSave == null) return;
        pendingSave = closingSave;
        closingSave = null;
        finishPendingSave();
    }

    Map<UUID, InfinityDiskSnapshots.Update> captureDirtyDisks() {
        final Map<UUID, InfinityDiskSnapshots.Update> changed = new LinkedHashMap<>();
        dirtyDisks.forEach((uuid, update) -> {
            final Disk disk = disks.get(uuid);
            if (disk == null) {
                changed.put(uuid, new InfinityDiskSnapshots.Update(true, Collections.emptyMap()));
                return;
            }
            changed.put(uuid, update.replace ? disk.captureAll() : update.capture());
        });
        return changed;
    }

    private PendingSave freezeDirtyDisks() {
        if (dirtyDisks.isEmpty()) return null;
        lastStorage = null;
        lastStack = null;
        final Map<UUID, InfinityDiskSnapshots.Update> changed = captureDirtyDisks();
        final PendingSave batch = new PendingSave(++nextGeneration, new LinkedHashMap<>(dirtyDisks), changed);
        batch.protection = protection;
        protection = 0;
        unprotected = false;
        dirtyDisks.clear();
        return batch;
    }

    private void submitPendingSave() throws IOException {
        final PendingSave save = pendingSave;
        try {
            save.result = writer.submit(() -> {
                commit(save);
                return null;
            });
        } catch (RuntimeException e) {
            throw saveFailure(save, e);
        }
    }

    private void commit(PendingSave save) throws IOException {
        snapshots.save(save.frozen);
        if (save.protection != 0) fence.published(save.protection);
    }

    private void finishPendingSave() throws IOException {
        final PendingSave save = pendingSave;
        if (save == null) return;
        try {
            if (writer == null) {
                commit(save);
            } else {
                if (save.result == null) submitPendingSave();
                save.result.get();
            }
        } catch (InterruptedException e) {
            Thread.currentThread()
                .interrupt();
            final InterruptedIOException failure = new InterruptedIOException(
                "Interrupted while waiting for infinity cell disks");
            failure.initCause(e);
            throw failure;
        } catch (ExecutionException e) {
            save.result = null;
            throw saveFailure(save, e.getCause());
        } catch (IOException | RuntimeException e) {
            save.result = null;
            throw saveFailure(save, e);
        }
        pendingSave = null;
        if (!sealed) {
            save.changes.forEach(
                (uuid, changes) -> changes.forgetCommittedDeletions(dirtyDisks.get(uuid), save.frozen.get(uuid)));
        }
        setDirty(!dirtyDisks.isEmpty() || closingSave != null);
    }

    private IOException saveFailure(PendingSave save, Throwable cause) {
        return new IOException(
            "Infinity cell generation " + save.generation
                + " failed for "
                + diskFiles
                + " ("
                + save.frozen.size()
                + " disks)",
            cause);
    }

    static String keyOf(String uuid, String typeId) {
        return uuid + "#" + typeId;
    }

    public DataStorage getStorage(String uuid, StorageChannel channel) {
        return getStorage(uuid, InfinityStackTypes.of(channel));
    }

    public DataStorage getStorage(String uuid, IAEStackType<?> type) {
        UUID uid;
        if (uuid == null || uuid.isEmpty()) {
            do {
                uid = UUID.randomUUID();
            } while (disks.containsKey(uid));
        } else {
            uid = UUID.fromString(uuid);
        }
        final UUID diskId = uid;
        if (fence != null && fence.blocked(uid)) return null;
        final String typeId = type.getId();
        if (Platform.isServer()) {
            final Disk disk = disks.computeIfAbsent(diskId, ignored -> new Disk(true));
            final DataStorage storage = disk.getOrCreate(diskId, type);
            if (disk.resolvedChannel) {
                postChanges(storage);
                disk.resolvedChannel = false;
            }
            return storage;
        }
        final Disk disk = disks.get(diskId);
        final DataStorage existing = disk == null ? null : disk.channels.get(typeId);
        return existing != null ? existing : new DataStorage(diskId, type);
    }

    public DataStorage getStorage(ItemStack item) {
        if (item.getItem() instanceof IInfinityCellItem cellItem) {
            return this.getStorage(item, InfinityStackTypes.of(cellItem.getChannel()));
        }
        return null;
    }

    public DataStorage getStorage(ItemStack item, IAEStackType<?> type) {
        if (item.getItem() instanceof RetiredInfinityCell retired) {
            if (type != retired.getStackType() || !item.hasTagCompound()) return null;
            String uuid = item.getTagCompound()
                .getString(InfinityCellConstants.DISKUUID);
            return uuid.isEmpty() ? null : getStorage(uuid, type);
        }
        if (item.getItem() instanceof IInfinityCellItem) {
            return this.getStorage(allocateOrReadUuid(Platform.openNbtData(item), Platform.isServer()), type);
        }
        return null;
    }

    /**
     * 元件身份只在首次服务端取用时分配一次并留在 NBT 里。不这么做就会：NBT 无 diskuuid →
     * 每次构造 handler 换一个随机空桶 → 写入的内容落在孤儿桶，表现即「流体/源质存不进去」。
     * 客户端一律不写：既会与保存期 writeToNBT 遍历竞争，其临时桶也只用于只读展示。
     */
    static String allocateOrReadUuid(NBTTagCompound data, boolean mayPersist) {
        String uuid = data.getString(InfinityCellConstants.DISKUUID);
        if (!uuid.isEmpty() || !mayPersist) {
            return uuid;
        }
        uuid = UUID.randomUUID()
            .toString();
        data.setString(InfinityCellConstants.DISKUUID, uuid);
        return uuid;
    }

    public DataStorage getStorage(ItemStack item, EntityPlayer player) {
        DataStorage storage = this.getStorage(item);
        if (storage == null) return null;
        NBTTagCompound data = Platform.openNbtData(item);
        String uuid = data.getString(InfinityCellConstants.DISKUUID);
        if (uuid.isEmpty()) {
            data.setString(InfinityCellConstants.DISKUUID, storage.getUUID());
            player.inventory.setInventorySlotContents(player.inventory.currentItem, item.copy());
        }
        return storage;
    }

    private static NBTTagList list(NBTTagCompound data, String key) throws IOException {
        if (!data.hasKey(key)) return new NBTTagList();
        if (data.getTag(key) instanceof NBTTagList list && (list.tagCount() == 0 || list.func_150303_d() == 10)) {
            return list;
        }
        throw new IOException("Invalid infinity cell NBT list: " + key);
    }

    private void loadDisks(Map<UUID, NBTTagCompound> data, boolean allowExact) throws IOException {
        final Map<UUID, Disk> loaded = new LinkedHashMap<>();
        for (final Map.Entry<UUID, NBTTagCompound> record : data.entrySet()) {
            final UUID uuid = record.getKey();
            final NBTTagCompound contents = record.getValue();
            final Disk disk = new Disk(allowExact);
            boolean rewrite = false;
            final Map<String, Map<Object, NBTTagCompound>> baseline = new LinkedHashMap<>();
            for (final String typeId : contents.func_150296_c()) {
                if (typeId.isEmpty()) throw new IOException("Empty infinity cell channel in " + uuid);
                final NBTTagList list = list(contents, typeId);
                final IAEStackType<?> type = resolveType(typeId);
                if (type == null) {
                    disk.unresolved.put(typeId, list);
                    baseline.put(typeId, Disk.copyOpaque(list));
                } else {
                    final Map<Object, NBTTagCompound> entries = new LinkedHashMap<>();
                    final DataStorage storage = new DataStorage(uuid, type);
                    rewrite |= storage.load(list, allowExact, entries);
                    disk.channels.put(typeId, storage);
                    if (!entries.isEmpty()) baseline.put(typeId, entries);
                }
            }
            loaded.put(uuid, disk);
            snapshots.seed(uuid, baseline);
            if (rewrite && !fence.blocked(uuid)) dirtyDisks.computeIfAbsent(uuid, this::track)
                .replace();
        }
        disks.clear();
        disks.putAll(loaded);
        setDirty(!dirtyDisks.isEmpty());
    }

    /** Keep temporarily unavailable channel payloads intact. */
    private static IAEStackType<?> resolveType(String typeId) {
        try {
            if ("item".equals(typeId)) return InfinityStackTypes.ITEM_STACK_TYPE;
            if ("fluid".equals(typeId)) return InfinityStackTypes.FLUID_STACK_TYPE;
            return InfinityStackTypes.byId(typeId);
        } catch (LinkageError | RuntimeException ignored) {
            return null;
        }
    }

    private DiskChanges track(UUID id) {
        unprotected = true;
        return new DiskChanges();
    }

    public synchronized void postChanges(DataStorage storage) {
        lastStorage = null;
        lastStack = null;
        if (storage != null && diskFiles != null) {
            dirtyDisks.computeIfAbsent(storage.getRawUUID(), this::track)
                .replace();
        }
        setDirty(true);
    }

    synchronized void postChanges(DataStorage storage, IAEStack<?> stack) {
        // The pending delta holds the live stack until freeze, including repeated changes to its count.
        if (stack != null && stack == lastStack && storage == lastStorage) return;
        if (storage != null && diskFiles != null) {
            final UUID uuid = storage.getRawUUID();
            final Disk disk = disks.get(uuid);
            if (stack == null || disk == null || disk.channels.get(storage.getTypeId()) != storage) {
                // A caller with a stale or untracked handler can only request a refresh of the current disk.
                postChanges(storage);
                return;
            }
            dirtyDisks.computeIfAbsent(uuid, this::track)
                .mark(storage, stack);
            lastStorage = storage;
            lastStack = stack;
        }
        setDirty(true);
    }

    public int bucketCount() {
        return disks.values()
            .stream()
            .mapToInt(disk -> disk.channels.size())
            .sum();
    }

    int unresolvedCount() {
        return disks.values()
            .stream()
            .mapToInt(disk -> disk.unresolved.size())
            .sum();
    }

    static boolean isBlocked(ItemStack item) {
        final StorageManager manager = instance;
        if (manager == null || manager.fence == null
            || !manager.fence.interrupted()
            || item == null
            || !item.hasTagCompound()) return false;
        final String id = item.getTagCompound()
            .getString(InfinityCellConstants.DISKUUID);
        return !id.isEmpty() && manager.fence.blocked(UUID.fromString(id));
    }

    public static boolean hasUnresolvedContents(ItemStack item) {
        final StorageManager manager = instance;
        if (manager == null || item == null || !(item.getItem() instanceof IInfinityCellItem) || !item.hasTagCompound())
            return false;
        final String id = item.getTagCompound()
            .getString(InfinityCellConstants.DISKUUID);
        if (id.isEmpty()) return false;
        try {
            UUID uuid = UUID.fromString(id);
            if (manager.fence != null && manager.fence.blocked(uuid)) return true;
            final Disk disk = manager.disks.get(uuid);
            return disk != null && (disk.unresolved.values()
                .stream()
                .anyMatch(list -> list.tagCount() > 0)
                || disk.channels.values()
                    .stream()
                    .anyMatch(DataStorage::hasUnresolvedEntries));
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static final class Disk {

        final Map<String, DataStorage> channels = new ConcurrentHashMap<>();
        final Map<String, NBTTagList> unresolved = new LinkedHashMap<>();
        final boolean allowExact;
        boolean resolvedChannel;

        Disk(boolean allowExact) {
            this.allowExact = allowExact;
        }

        DataStorage getOrCreate(UUID uuid, IAEStackType<?> type) {
            return channels.computeIfAbsent(type.getId(), id -> {
                final NBTTagList raw = unresolved.get(id);
                final DataStorage storage = new DataStorage(uuid, type);
                storage.load(raw, allowExact, new LinkedHashMap<>());
                if (raw != null) {
                    unresolved.remove(id);
                    resolvedChannel = true;
                }
                return storage;
            });
        }

        InfinityDiskSnapshots.Update captureAll() {
            final Map<String, Map<Object, NBTTagCompound>> data = new LinkedHashMap<>();
            channels.forEach((type, storage) -> {
                final Map<Object, NBTTagCompound> entries = storage.snapshotAll();
                if (!entries.isEmpty()) data.put(type, entries);
            });
            unresolved.forEach((type, raw) -> data.put(type, copyOpaque(raw)));
            return new InfinityDiskSnapshots.Update(true, data);
        }

        private static Map<Object, NBTTagCompound> copyOpaque(NBTTagList raw) {
            final Map<Object, NBTTagCompound> entries = new LinkedHashMap<>();
            for (int i = 0; i < raw.tagCount(); i++) {
                entries.put(
                    new Object(),
                    (NBTTagCompound) raw.getCompoundTagAt(i)
                        .copy());
            }
            return entries;
        }

    }
}
