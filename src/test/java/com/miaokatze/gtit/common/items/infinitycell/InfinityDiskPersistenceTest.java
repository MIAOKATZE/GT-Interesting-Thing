// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.infinitycell;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtit.testutil.NativeAeTestBootstrap;
import com.miaokatze.gtit.testutil.SimpleAssert;

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IItemList;
import appeng.me.storage.MEInventoryHandler;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import appeng.util.item.AEItemStackType;

/** Native AE and Minecraft NBT, with a fresh disk directory for every run. */
public final class InfinityDiskPersistenceTest {

    private static final UUID A = UUID.fromString("12344100-0000-0000-0000-000000000001");
    private static final UUID B = UUID.fromString("12344100-0000-0000-0000-000000000002");
    private static final String MISSING_CHANNEL = "gtit-test:preserve_opaque_payload";
    private static final String EMPTY_CHANNEL = "gtit-test:preserve_empty_opaque_payload";

    public static void main(String[] args) throws Exception {
        if (!NativeAeTestBootstrap.enter(InfinityDiskPersistenceTest.class, args)) return;
        cpw.mods.fml.server.FMLServerHandler.instance();
        Thread.currentThread()
            .setName("Server thread");
        NetworkStockMergeTest.run();
        final Path directory = Files.createTempDirectory(Paths.get("."), "snapshot-");
        verifyIncrementalCommit(directory);
        verifyOverlappingShutdown(Files.createDirectory(directory.resolve("overlap")));
        verifyInterruptedWorld(Files.createDirectory(directory.resolve("interrupted-world")));
        verifyCommitCuts(Files.createDirectory(directory.resolve("commit-cuts")));
        verifyExactCommit(Files.createDirectory(directory.resolve("exact-count")));
        verifyLargeTransfers(Files.createDirectory(directory.resolve("large-transfers")));
        verifyBackgroundCommit(Files.createDirectory(directory.resolve("background")));
        verifyNamedIdentity(Files.createDirectory(directory.resolve("identity")));
        verifySealedRetry(Files.createDirectory(directory.resolve("sealed")));
        verifyLargeDiskDelta(Files.createDirectory(directory.resolve("small-delta")), 32);
        final String benchmarkSize = System.getenv("GTIT_INFINITY_BENCHMARK_ENTRIES");
        verifyLargeDiskDelta(
            Files.createDirectory(directory.resolve("large-delta")),
            benchmarkSize == null ? 4096 : Integer.parseInt(benchmarkSize));
        System.out.println(
            "InfinityDiskPersistenceTest: partitioned storage, dirty UUIDs, interrupted commit and retry passed");
    }

    private static void verifyOverlappingShutdown(Path root) throws Exception {
        final Path dir = seed(root);
        final ExecutorService callers = Executors.newFixedThreadPool(3);
        try {
            for (int i = 1; i <= 12; i++) {
                final StorageManager manager = StorageManager.open(dir);
                itemInventory(A).injectItems(iron(1), Actionable.MODULATE, null);
                final CountDownLatch start = new CountDownLatch(1);
                final var save = callers.submit(() -> {
                    start.await();
                    manager.requestSave();
                    return null;
                });
                final var flush = callers.submit(() -> {
                    start.await();
                    manager.saveDisks();
                    return null;
                });
                final var close = callers.submit(() -> {
                    start.await();
                    StorageManager.closeWorld();
                    return null;
                });
                start.countDown();
                save.get(10, TimeUnit.SECONDS);
                flush.get(10, TimeUnit.SECONDS);
                close.get(10, TimeUnit.SECONDS);
                verifyContents(StorageManager.open(dir), 64 + i, 7);
            }
        } finally {
            callers.shutdownNow();
        }
    }

    private static void verifyInterruptedWorld(Path root) throws Exception {
        final Path dir = seed(root);
        final InfinitySaveFence first = new InfinitySaveFence(dir);
        final long early = first.begin(Collections.singleton(A));
        final long late = first.begin(Collections.singleton(B));
        first.complete(early);
        final InfinitySaveFence during = new InfinitySaveFence(dir);
        SimpleAssert.that(during.blocked(A) && during.blocked(B), "old completion cannot unlock pending drives");
        first.complete(late);
        SimpleAssert.that(!new InfinitySaveFence(dir).interrupted(), "latest successful batch releases the marker");

        final NBTTagCompound initial = revisions(dir.resolve("manifest.dat"));
        first.begin(Collections.singleton(A));
        final StorageManager reopened = StorageManager.open(dir);
        SimpleAssert.eq(null, reopened.getStorage(A.toString(), StorageChannel.ITEMS), "uncertain items inaccessible");
        SimpleAssert
            .eq(null, reopened.getStorage(A.toString(), StorageChannel.FLUIDS), "uncertain fluids inaccessible");
        SimpleAssert.that(StorageManager.hasUnresolvedContents(itemCarrier(A)), "IO port cannot eject as empty");
        itemInventory(B).injectItems(iron(1), Actionable.MODULATE, null);
        reopened.saveDisks();
        final InfinitySaveFence next = new InfinitySaveFence(dir);
        next.complete(next.begin(Collections.singleton(B)));
        final StorageManager again = StorageManager.open(dir);
        SimpleAssert.eq(null, again.getStorage(A.toString(), StorageChannel.ITEMS), "next save preserves quarantine");
        SimpleAssert.eq(
            revision(initial, A),
            revision(revisions(dir.resolve("manifest.dat")), A),
            "blocked disk remains byte-for-byte on its original revision");
        SimpleAssert.eq(
            8L,
            again.getStorage(B.toString(), StorageChannel.ITEMS)
                .getItems()
                .findPrecise(iron(1))
                .getStackSize(),
            "unrelated drive remains writable");
    }

    private static void verifyCommitCuts(Path root) throws Exception {
        final Path dir = seed(root);
        final Path manifest = dir.resolve("manifest.dat");
        final InfinityDiskFiles writer = new InfinityDiskFiles(dir);
        writer.load();
        final NBTTagCompound initial = revisions(manifest);
        final Path previous = dir.resolve(A + "." + revision(initial, A) + ".dat");
        final InfinitySaveFence fence = new InfinitySaveFence(dir);
        final long batch = fence.begin(Collections.singleton(A));
        final Map<UUID, NBTTagCompound> changes = Collections.singletonMap(A, disk(A, 67));
        final UUID staged = writer.stage(changes)
            .get(A);
        final Path stagedFile = dir.resolve(A + "." + staged + ".dat");
        SimpleAssert.eq(
            null,
            StorageManager.open(dir)
                .getStorage(A.toString(), StorageChannel.ITEMS),
            "before publish");
        SimpleAssert.that(Files.exists(stagedFile) && Files.exists(previous), "interrupted load retains both records");

        // A second stage and commit must never recycle the first writer's unpublished file.
        writer.save(changes, false);
        SimpleAssert.that(Files.exists(stagedFile), "only superseded published revisions are owned by this commit");
        SimpleAssert.eq(
            null,
            StorageManager.open(dir)
                .getStorage(A.toString(), StorageChannel.ITEMS),
            "after publish");
        SimpleAssert.that(Files.exists(stagedFile), "quarantine preserves unreferenced records");
        fence.complete(batch);
        final StorageManager clean = StorageManager.open(dir);
        SimpleAssert.that(!Files.exists(stagedFile), "a verified clean load may reclaim abandoned revisions");
        SimpleAssert.eq(
            67L,
            clean.getStorage(A.toString(), StorageChannel.ITEMS)
                .getItems()
                .findPrecise(iron(1))
                .getStackSize(),
            "published record is still readable");

        Files.write(dir.resolve("save.pending"), new byte[] { 1, 2, 3 });
        try {
            StorageManager.open(dir);
            throw new AssertionError("invalid marker must fail closed");
        } catch (IOException expected) {
            SimpleAssert.that(Files.exists(manifest), "unreadable marker does not reset storage");
        }
    }

    private static void verifyLargeTransfers(Path root) throws Exception {
        final Path directory = seed(root);
        StorageManager manager = StorageManager.open(directory);
        final IAEItemStack key = ironWithIdentity(113, 1);
        final var source = itemInventory(A);
        for (long amount : new long[] { 64, Long.MAX_VALUE - 64, Long.MAX_VALUE, 7 }) {
            SimpleAssert.eq(
                null,
                source.injectItems(
                    key.copy()
                        .setStackSize(amount),
                    Actionable.MODULATE,
                    null),
                "seed");
        }
        manager.saveDisks();
        final BigInteger total = BigInteger.valueOf(Long.MAX_VALUE)
            .shiftLeft(1)
            .add(BigInteger.valueOf(7));
        BigInteger moved = BigInteger.ZERO;
        for (int step = 0; step <= 3; step++) {
            manager = StorageManager.open(directory);
            final var from = itemInventory(A);
            final var to = itemInventory(B);
            SimpleAssert.eq(total.subtract(moved), exactCount(from, key), "source after restart " + step);
            SimpleAssert.eq(moved, exactCount(to, key), "destination after restart " + step);
            if (step == 3) break;
            final IAEItemStack request = key.copy()
                .setStackSize(Long.MAX_VALUE);
            final IAEItemStack remainder = to.injectItems(request, Actionable.SIMULATE, null);
            final long capacity = Long.MAX_VALUE - (remainder == null ? 0L : remainder.getStackSize());
            final IAEItemStack taken = from.extractItems(request.setStackSize(capacity), Actionable.MODULATE, null);
            SimpleAssert.eq(null, to.injectItems(taken, Actionable.MODULATE, null), "accept simulated capacity");
            moved = moved.add(BigInteger.valueOf(taken.getStackSize()));
            manager.saveDisks();
        }
        SimpleAssert.eq(total, moved, "drained without losing the tail beyond two longs");
    }

    private static BigInteger exactCount(InfinityItemStorageCellInventory inventory, IAEItemStack key) {
        final IAEItemStack visible = inventory.getAvailableItem(key, 0);
        if (visible == null) return BigInteger.ZERO;
        final InfinityExactAmount exact = inventory.storage.overflowAmount(visible);
        return exact == null ? BigInteger.valueOf(visible.getStackSize()) : new BigInteger(exact.toDecimalString());
    }

    private static void verifyExactCommit(Path root) throws Exception {
        final Path directory = seed(root);
        StorageManager manager = StorageManager.open(directory);
        final Path manifest = directory.resolve("manifest.dat");
        final ItemStack cell = itemCarrier(A);
        var inventory = new InfinityItemStorageCellInventory(cell, null, null);
        final IAEItemStack request = iron(1);
        SimpleAssert.eq(
            null,
            inventory.injectItems(iron(1).setStackSize(Long.MAX_VALUE - 64), Actionable.MODULATE, null),
            "the committed count and native request reach the largest long exactly");
        manager.saveDisks();
        SimpleAssert.eq(
            2,
            InfinityDiskFiles.read(manifest)
                .getInteger("format"),
            "a full long keeps manifest format 2");
        final NBTTagCompound earlier = revisions(manifest);
        final IAEItemStack extra = iron(7);
        final IItemList<IAEItemStack> prefilled = AEItemStackType.ITEM_STACK_TYPE.createList();
        prefilled.add(extra);
        inventory.getAvailableItems(prefilled);
        SimpleAssert.eq(
            Long.MAX_VALUE,
            prefilled.findPrecise(extra)
                .getStackSize(),
            "prefilled enumeration saturates");
        SimpleAssert.eq(null, inventory.injectItems(extra, Actionable.SIMULATE, null), "simulation accepts excess");
        SimpleAssert.that(!manager.isDirty(), "simulation does not dirty the persisted projection");
        SimpleAssert.eq(null, inventory.injectItems(extra, Actionable.MODULATE, null), "retain stock beyond long");
        SimpleAssert.eq(
            Long.MAX_VALUE,
            inventory.getAvailableItem(request, 1)
                .getStackSize(),
            "single-key cap");
        SimpleAssert.eq(7L, extra.getStackSize(), "the input remains owned by the caller");

        final Path held = root.resolve("previous-manifest.dat");
        Files.move(manifest, held);
        Files.createDirectory(manifest);
        try {
            manager.saveDisks();
            throw new AssertionError("exact counts must not publish with an unavailable manifest");
        } catch (IOException expected) {
            SimpleAssert.that(manager.isDirty(), "the exact count batch remains pending for retry");
        } finally {
            Files.delete(manifest);
            Files.move(held, manifest);
        }
        SimpleAssert.eq(
            2,
            InfinityDiskFiles.read(manifest)
                .getInteger("format"),
            "failed commit keeps old format");
        SimpleAssert.eq(earlier, revisions(manifest), "failed commit keeps the old revisions");
        manager.saveDisks();
        SimpleAssert.eq(
            3,
            InfinityDiskFiles.read(manifest)
                .getInteger("format"),
            "exact payload upgrades the manifest");
        NBTTagCompound item = committedItem(directory);
        SimpleAssert.eq("9223372036854775814", item.getString(InfinityCellConstants.EXACT_STORED_AMOUNT), "exact NBT");
        SimpleAssert.eq(
            Long.MAX_VALUE,
            InfinityItemIdentity.read(item)
                .getStackSize(),
            "native NBT projection");
        SimpleAssert.eq(revision(earlier, B), revision(revisions(manifest), B), "the other disk keeps its revision");
        final NBTTagCompound invalid = (NBTTagCompound) item.copy();
        invalid.setString(InfinityCellConstants.EXACT_STORED_AMOUNT, "-9");
        final NBTTagList entries = new NBTTagList();
        entries.appendTag(invalid);
        final DataStorage isolated = new DataStorage(A, StorageChannel.ITEMS);
        isolated.load(entries, true, new LinkedHashMap<>());
        SimpleAssert
            .eq(null, isolated.findAvailable(request), "invalid exact amounts never expose the projected count");
        SimpleAssert.that(
            isolated.snapshotAll()
                .containsValue(invalid),
            "invalid exact payload remains recoverable");
        verifyExactRewriteWithDuplicate(item, request);

        manager = StorageManager.open(directory);
        inventory = new InfinityItemStorageCellInventory(cell, null, null);
        SimpleAssert.eq(
            6L,
            inventory.extractItems(iron(6), Actionable.MODULATE, null)
                .getStackSize(),
            "first debit");
        SimpleAssert.eq(
            Long.MAX_VALUE,
            inventory.getAvailableItem(request, 2)
                .getStackSize(),
            "still above long");
        SimpleAssert.eq(
            2L,
            inventory.extractItems(iron(2), Actionable.MODULATE, null)
                .getStackSize(),
            "second debit");
        SimpleAssert.eq(
            Long.MAX_VALUE - 1,
            inventory.getAvailableItem(request, 3)
                .getStackSize(),
            "downgrade to long");
        manager.saveDisks();
        item = committedItem(directory);
        SimpleAssert.that(!item.hasKey(InfinityCellConstants.EXACT_STORED_AMOUNT), "smaller count removes exact field");
        SimpleAssert.eq(
            3,
            InfinityDiskFiles.read(manifest)
                .getInteger("format"),
            "upgraded worlds retain the format");
        System.out
            .println("InfinityDiskPersistenceTest: exact amount, atomic format upgrade, restart and downgrade passed");
    }

    private static void verifyExactRewriteWithDuplicate(NBTTagCompound exactEntry, IAEItemStack sample) {
        final NBTTagCompound oldActive = (NBTTagCompound) exactEntry.copy();
        oldActive.removeTag(InfinityCellConstants.EXACT_STORED_AMOUNT);
        final NBTTagCompound nativeDuplicate = new NBTTagCompound();
        sample.writeToNBT(nativeDuplicate);
        final NBTTagCompound duplicate = InfinityItemIdentity.write(sample, nativeDuplicate);
        final NBTTagList longEntries = new NBTTagList();
        longEntries.appendTag(oldActive);
        longEntries.appendTag(duplicate);
        final DataStorage storage = new DataStorage(A, StorageChannel.ITEMS);
        storage.load(longEntries, false, new LinkedHashMap<>());
        SimpleAssert.that(storage.hasUnresolvedEntries(), "overflowing old duplicate was retained");
        InfinityCellTransfer
            .inject(storage.getItems(), sample, Actionable.MODULATE, Long.MAX_VALUE, storage, changed -> {});
        final NBTTagList rewritten = new NBTTagList();
        storage.snapshotAll()
            .values()
            .forEach(rewritten::appendTag);
        final DataStorage reopened = new DataStorage(A, StorageChannel.ITEMS);
        reopened.load(rewritten, true, new LinkedHashMap<>());
        final IAEItemStack active = reopened.getItems()
            .findPrecise(sample);
        SimpleAssert.eq(
            "9223372036854775808",
            reopened.overflowAmount(active)
                .toDecimalString(),
            "active exact record");
        SimpleAssert.that(
            reopened.snapshotAll()
                .containsValue(duplicate),
            "retained duplicate remains recoverable");
    }

    private static NBTTagCompound committedItem(Path directory) throws IOException {
        return new InfinityDiskFiles(directory).load()
            .get(A)
            .getTagList("item", 10)
            .getCompoundTagAt(0);
    }

    private static void verifyBackgroundCommit(Path root) throws Exception {
        final Path directory = seed(root);
        final StorageManager manager = StorageManager.open(directory);
        final Path manifest = directory.resolve("manifest.dat");
        final ExecutorService worker = Executors.newSingleThreadExecutor();
        final CountDownLatch release = new CountDownLatch(1);
        worker.submit(() -> {
            SimpleAssert
                .that(release.await(10, TimeUnit.SECONDS), "the routine save returned without joining the worker");
            return null;
        });
        manager.startBackgroundWrites(worker);
        try {
            final NBTTagCompound initial = revisions(manifest);
            itemInventory(A).injectItems(iron(3), Actionable.MODULATE, null);
            manager.requestSave();
            SimpleAssert.eq(initial, revisions(manifest), "routine save returns while the writer is blocked");

            itemInventory(A).injectItems(iron(9), Actionable.MODULATE, null);
            manager.requestSave();
            release.countDown();
            worker.submit(() -> {})
                .get(10, TimeUnit.SECONDS);

            final NBTTagCompound first = new InfinityDiskFiles(directory).load()
                .get(A);
            SimpleAssert.eq(
                67L,
                InfinityItemIdentity.read(
                    first.getTagList("item", 10)
                        .getCompoundTagAt(0))
                    .getStackSize(),
                "the submitted generation has the earlier item count");
            SimpleAssert.eq(opaque(), first.getTagList(MISSING_CHANNEL, 10), "the older snapshot owns its NBT");

            manager.saveDisks();
            final NBTTagCompound secondDisk = new InfinityDiskFiles(directory).load()
                .get(A);
            SimpleAssert.eq(
                76L,
                InfinityItemIdentity.read(
                    secondDisk.getTagList("item", 10)
                        .getCompoundTagAt(0))
                    .getStackSize(),
                "explicit flush also commits newer changes to an in-flight UUID");
            SimpleAssert.eq(opaque(), secondDisk.getTagList(MISSING_CHANNEL, 10), "the unchanged opaque data survives");
            SimpleAssert.that(secondDisk.hasKey(EMPTY_CHANNEL, 9), "an opaque empty channel keeps its tag");
            manager.postChanges(manager.getStorage(A.toString(), StorageChannel.ITEMS));
            manager.saveDisks();
            final NBTTagCompound second = revisions(manifest);
            SimpleAssert.eq(
                opaque(),
                new InfinityDiskFiles(directory).load()
                    .get(A)
                    .getTagList(MISSING_CHANNEL, 10),
                "full refresh preserves the unregistered channel");
            SimpleAssert
                .eq(revision(initial, B), revision(second, B), "unchanged disk keeps its revision in both batches");

            final Path held = directory.resolve("test-held-manifest.dat");
            Files.move(manifest, held);
            Files.createDirectory(manifest);
            try {
                itemInventory(A).injectItems(iron(4), Actionable.MODULATE, null);
                manager.requestSave();
                itemInventory(A).injectItems(iron(1), Actionable.MODULATE, null);
                manager.saveDisks();
                throw new AssertionError("explicit flush must report the background commit failure");
            } catch (IOException expected) {
                SimpleAssert.that(manager.isDirty(), "failed background generation becomes dirty again");
            } finally {
                Files.delete(manifest);
                Files.move(held, manifest);
            }
            SimpleAssert.eq(second, revisions(manifest), "failed background write leaves the previous commit visible");
            manager.requestSave();
            worker.submit(() -> {})
                .get(10, TimeUnit.SECONDS);
            SimpleAssert.eq(80L, firstItemAmount(directory), "retry publishes the frozen amount before newer edits");
            transferToB();
            manager.requestSave();
        } finally {
            release.countDown();
            manager.seal();
            StorageManager.closeWorld();
        }
        SimpleAssert.that(worker.isShutdown(), "closing the world shuts down its worker");
        verifyContents(StorageManager.open(directory), 61, 27);
        System.out
            .println("InfinityDiskPersistenceTest: detached background batches, failed flush, retry and close passed");
    }

    private static long firstItemAmount(Path directory) throws IOException {
        final NBTTagCompound disk = new InfinityDiskFiles(directory).load()
            .get(A);
        return InfinityItemIdentity.read(
            disk.getTagList("item", 10)
                .getCompoundTagAt(0))
            .getStackSize();
    }

    private static void verifyNamedIdentity(Path root) throws Exception {
        final Path dir = root.resolve(StorageManager.storageName());
        final NBTTagCompound named = new DataStorage(A, StorageChannel.ITEMS).snapshot(iron(12));
        final NBTTagCompound payload = named.getCompoundTag("ae_payload");
        final int goldId = Item.getIdFromItem(Items.gold_ingot);
        payload.setShort("id", (short) goldId);
        payload.setInteger("idExt", 65536 + goldId);
        final NBTTagCompound absent = (NBTTagCompound) named.copy();
        absent.setString("registry_name", "gtit-test:missing");
        final NBTTagCompound malformed = (NBTTagCompound) named.copy();
        malformed.removeTag("registry_name");
        final NBTTagList items = new NBTTagList();
        items.appendTag(named);
        items.appendTag(absent);
        items.appendTag(malformed);
        final NBTTagCompound disk = new NBTTagCompound();
        disk.setTag("item", items);
        new InfinityDiskFiles(dir).save(Collections.singletonMap(A, disk), false);

        final StorageManager manager = StorageManager.open(dir);
        final DataStorage live = manager.getStorage(A.toString(), StorageChannel.ITEMS);
        SimpleAssert.eq(
            12L,
            live.findAvailable(iron(1))
                .getStackSize(),
            "stable name anchors the actual item");
        SimpleAssert.that(live.hasUnresolvedEntries(), "invalid new records cannot fall back to numeric IDs");
        SimpleAssert.that(manager.isDirty(), "normalizing the identity records its own save obligation");
        manager.saveDisks();
        itemInventory(A).extractItems(iron(12), Actionable.MODULATE, null);
        SimpleAssert
            .that(StorageManager.hasUnresolvedContents(itemCarrier(A)), "a raw-only disk must stay in the IO port");
        manager.postChanges(live);
        manager.saveDisks();
        final NBTTagList retained = new InfinityDiskFiles(dir).load()
            .get(A)
            .getTagList("item", 10);
        SimpleAssert.eq(2, retained.tagCount(), "raw-only disk is not removed");
        SimpleAssert.eq(absent, retained.getCompoundTagAt(0), "unknown name survives unchanged");
        SimpleAssert.eq(malformed, retained.getCompoundTagAt(1), "missing name survives unchanged");
    }

    private static void verifySealedRetry(Path root) throws Exception {
        final Path dir = seed(root);
        final StorageManager manager = StorageManager.open(dir);
        final Path manifest = dir.resolve("manifest.dat");
        final Path held = dir.resolve("test-held-manifest.dat");
        itemInventory(A).injectItems(iron(4), Actionable.MODULATE, null);
        final IAEItemStack live = manager.getStorage(A.toString(), StorageChannel.ITEMS)
            .getItems()
            .findPrecise(iron(1));
        Files.move(manifest, held);
        Files.createDirectory(manifest);
        try {
            manager.saveDisks();
            throw new AssertionError("the synchronous publication must fail");
        } catch (IOException expected) {
            itemInventory(A).injectItems(iron(2), Actionable.MODULATE, null);
            manager.seal();
            // A late mutation is deliberately made without an inventory operation. Late close must use only frozen NBT.
            live.setStackSize(1000);
        } finally {
            Files.delete(manifest);
            Files.move(held, manifest);
            StorageManager.closeWorld();
        }
        SimpleAssert.eq(70L, firstItemAmount(dir), "late close commits the final sealed count, not the live stack");
    }

    private static void verifyLargeDiskDelta(Path root, int size) throws Exception {
        final Path directory = root.resolve(StorageManager.storageName());
        final NBTTagList entries = new NBTTagList();
        final DataStorage source = new DataStorage(A, StorageChannel.ITEMS);
        for (int i = 0; i < size; i++) {
            entries.appendTag(source.snapshot(ironWithIdentity(i, 1)));
        }
        final NBTTagCompound seed = new NBTTagCompound();
        seed.setTag("item", entries);
        new InfinityDiskFiles(directory).save(Collections.singletonMap(A, seed), false);
        final Path manifest = directory.resolve("manifest.dat");
        final StorageManager manager = StorageManager.open(directory);
        SimpleAssert.eq(
            2,
            InfinityDiskFiles.read(manifest)
                .getInteger("format"),
            "named entries use format 2");
        final InfinityItemStorageCellInventory cell = itemInventory(A);
        final IAEItemStack first = ironWithIdentity(0, 1);
        cell.injectItems(first, Actionable.SIMULATE, null);
        SimpleAssert.that(
            manager.captureDirtyDisks()
                .isEmpty(),
            "simulation creates no tracked entry");
        cell.extractItems(first, Actionable.MODULATE, null);
        // A normal AE enumeration can remove the depleted record before the same type is reinserted.
        manager.getStorage(A.toString(), StorageChannel.ITEMS)
            .writeContents();
        cell.injectItems(ironWithIdentity(0, 5), Actionable.MODULATE, null);
        cell.injectItems(first, Actionable.MODULATE, null);

        final long[] times = new long[101];
        for (int i = 0; i < times.length; i++) {
            final long start = System.nanoTime();
            final InfinityDiskSnapshots.Update update = manager.captureDirtyDisks()
                .get(A);
            times[i] = System.nanoTime() - start;
            SimpleAssert.that(!update.replace && update.channels.size() == 1, "only the touched channel is captured");
            SimpleAssert.eq(
                1,
                update.channels.get("item")
                    .size(),
                "the pulse serializes one precise entry");
        }
        Arrays.sort(times);
        final long start = System.nanoTime();
        manager.saveDisks();
        final long elapsed = System.nanoTime() - start;
        final String revision = revision(revisions(directory.resolve("manifest.dat")), A);
        final long bytes = Files.size(directory.resolve(A + "." + revision + ".dat"));
        final NBTTagList written = new InfinityDiskFiles(directory).load()
            .get(A)
            .getTagList("item", 10);
        SimpleAssert.eq(size, written.tagCount(), "the rebuilt disk retains every unchanged entry with no duplicate");
        cell.extractItems(ironWithIdentity(0, 6), Actionable.MODULATE, null);
        final Map<Object, NBTTagCompound> deletion = manager.captureDirtyDisks()
            .get(A).channels.get("item");
        SimpleAssert.that(deletion.size() == 1 && deletion.containsValue(null), "zero becomes one deletion");
        manager.saveDisks();
        final StorageManager reopened = StorageManager.open(directory);
        SimpleAssert.eq(
            null,
            reopened.getStorage(A.toString(), StorageChannel.ITEMS)
                .getItems()
                .findPrecise(first),
            "removed entry stays absent after restart");
        SimpleAssert.eq(
            1L,
            reopened.getStorage(A.toString(), StorageChannel.ITEMS)
                .getItems()
                .findPrecise(ironWithIdentity(1, 1))
                .getStackSize(),
            "NBT-distinct entry is untouched");
        verifySingleStackQuery(ironWithIdentity(1, 1), size);
        System.out.printf(
            "Infinity disk delta: entries=%d encoded=1 captureMedianUs=%.3f captureP95Us=%.3f commitWallMs=%.3f compressedBytes=%d%n",
            size,
            times[50] / 1000.0,
            times[95] / 1000.0,
            elapsed / 1000000.0,
            bytes);
    }

    private static void verifySingleStackQuery(IAEItemStack first, int size) throws Exception {
        final MEInventoryHandler<IAEItemStack> handler = new InfinityCellInventoryHandler(
            new InfinityItemStorageCellInventory(itemCarrier(A), null, null) {

                @Override
                public IItemList<IAEItemStack> getAvailableItems(IItemList<IAEItemStack> out) {
                    throw new AssertionError("A single-stack query must not enumerate the disk");
                }
            });
        final IAEItemStack result = handler.getAvailableItem(first, 1);
        SimpleAssert.eq(1L, result.getStackSize(), "cold handler reads the exact stock");
        result.setStackSize(7);
        SimpleAssert.eq(
            1L,
            handler.getAvailableItem(first, 2)
                .getStackSize(),
            "query returns an isolated copy");
        SimpleAssert.eq(null, handler.getAvailableItem(ironWithIdentity(size, 1), 3), "absent NBT variant");
        handler.extractItems(first, Actionable.MODULATE, null);
        SimpleAssert.eq(null, handler.getAvailableItem(first, 4), "depleted stock is invisible");
        handler.injectItems(first, Actionable.MODULATE, null);
        handler.setBaseAccess(AccessRestriction.WRITE);
        SimpleAssert.eq(null, handler.getAvailableItem(first, 5), "AE2 wrapper still enforces read access");
        handler.setBaseAccess(AccessRestriction.READ_WRITE);
        SimpleAssert.eq(
            1L,
            handler.getAvailableItem(first, 6)
                .getStackSize(),
            "restored read access sees reinsertion");
        System.out.printf("Infinity precise query: entries=%d enumerated=0%n", size);
    }

    private static void verifyIncrementalCommit(Path root) throws Exception {
        final Path directory = seed(root);
        final Path manifest = directory.resolve("manifest.dat");
        StorageManager manager = StorageManager.open(directory);
        verifyContents(manager, 64, 7);
        final NBTTagCompound initial = revisions(manifest);
        itemInventory(A).injectItems(iron(1), Actionable.MODULATE, null);
        itemInventory(A).extractItems(iron(1), Actionable.MODULATE, null);
        manager.saveDisks();
        SimpleAssert.eq(initial, revisions(manifest), "balanced traffic keeps the same disk revisions");

        itemInventory(A).injectItems(iron(3), Actionable.MODULATE, null);
        final Path unchanged = directory.resolve(B + "." + revision(initial, B) + ".dat");
        final Path held = root.resolve("held-disk");
        Files.move(unchanged, held);
        try {
            manager.saveDisks();
            throw new AssertionError("must not publish a manifest with a missing revision");
        } catch (IOException expected) {
            SimpleAssert.eq(initial, revisions(manifest), "missing revision leaves the previous index intact");
            SimpleAssert.that(manager.isDirty(), "missing revision retains changes for retry");
        } finally {
            Files.move(held, unchanged);
        }
        manager.saveDisks();
        final NBTTagCompound committed = revisions(manifest);
        SimpleAssert.that(!revision(initial, A).equals(revision(committed, A)), "changed disk receives a new revision");
        SimpleAssert.eq(revision(initial, B), revision(committed, B), "unchanged disk keeps its revision");

        transferToB();
        final InfinityDiskFiles interrupted = new InfinityDiskFiles(directory);
        final NBTTagCompound pendingA = interrupted.load()
            .get(A);
        pendingA.setTag(
            "item",
            manager.getStorage(A.toString(), StorageChannel.ITEMS)
                .writeContents());
        final Map<UUID, UUID> staged = interrupted.stage(Collections.singletonMap(A, pendingA));
        final Path uncommitted = directory.resolve(A + "." + staged.get(A) + ".dat");
        SimpleAssert.that(Files.isRegularFile(uncommitted), "one new side of transfer reached disk");
        SimpleAssert.eq(committed, revisions(manifest), "unpublished revisions are invisible");
        manager = StorageManager.open(directory);
        verifyContents(manager, 67, 7);
        SimpleAssert.that(!Files.exists(uncommitted), "restart can discard an unreferenced revision");

        transferToB();
        final Path hiddenManifest = directory.resolve("test-held-manifest.dat");
        Files.move(manifest, hiddenManifest);
        Files.createDirectory(manifest);
        try {
            manager.saveDisks();
            throw new AssertionError("manifest publication should fail");
        } catch (IOException expected) {
            SimpleAssert.that(manager.isDirty(), "failed publication retains changes for retry");
        } finally {
            Files.delete(manifest);
            Files.move(hiddenManifest, manifest);
        }
        SimpleAssert.eq(committed, revisions(manifest), "failed publication leaves the old manifest");
        manager.saveDisks();
        SimpleAssert.that(!manager.isDirty(), "successful retry clears dirty state");
        manager = StorageManager.open(directory);
        verifyContents(manager, 47, 27);

        final NBTTagCompound channels = new InfinityDiskFiles(directory).load()
            .get(A);
        SimpleAssert.eq(
            opaque(),
            channels.getTagList(MISSING_CHANNEL, 10),
            "opaque payload survives a rewrite of its own disk");
        SimpleAssert.that(channels.hasKey(EMPTY_CHANNEL, 9), "an opaque empty channel survives its disk rewrite");
    }

    private static void verifyContents(StorageManager manager, long aItems, long bItems) {
        SimpleAssert.eq(
            aItems,
            manager.getStorage(A.toString(), StorageChannel.ITEMS)
                .getItems()
                .findPrecise(iron(1))
                .getStackSize(),
            "A item count");
        SimpleAssert.eq(
            bItems,
            manager.getStorage(B.toString(), StorageChannel.ITEMS)
                .getItems()
                .findPrecise(iron(1))
                .getStackSize(),
            "B item count");
        SimpleAssert.eq(
            1600L,
            manager.getStorage(A.toString(), StorageChannel.FLUIDS)
                .getFluids()
                .findPrecise(water())
                .getStackSize(),
            "A fluid count");
        SimpleAssert.eq(2, manager.unresolvedCount(), "opaque channels preserved");
    }

    private static void transferToB() throws Exception {
        final IAEItemStack moved = itemInventory(A).extractItems(iron(20), Actionable.MODULATE, null);
        SimpleAssert.eq(20L, moved.getStackSize(), "exact amount leaves A");
        SimpleAssert.eq(null, itemInventory(B).injectItems(moved, Actionable.MODULATE, null), "amount reaches B");
    }

    private static InfinityItemStorageCellInventory itemInventory(UUID uuid) throws Exception {
        return new InfinityItemStorageCellInventory(itemCarrier(uuid), null, null);
    }

    private static ItemStack itemCarrier(UUID uuid) {
        final ItemStack cell = new ItemStack(new ItemNekoInfinityStorageUnit());
        final NBTTagCompound tag = new NBTTagCompound();
        tag.setString("diskuuid", uuid.toString());
        cell.setTagCompound(tag);
        return cell;
    }

    private static IAEItemStack iron(int amount) {
        return AEItemStack.create(new ItemStack(Items.iron_ingot, amount));
    }

    private static IAEItemStack ironWithIdentity(int id, int amount) {
        final ItemStack stack = new ItemStack(Items.iron_ingot, amount);
        final NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("gtitTestIdentity", id);
        stack.setTagCompound(tag);
        return AEItemStack.create(stack);
    }

    private static IAEFluidStack water() {
        return AEFluidStack.create(new FluidStack(FluidRegistry.WATER, 1600));
    }

    private static NBTTagCompound revisions(Path manifest) throws IOException {
        return InfinityDiskFiles.read(manifest)
            .getCompoundTag("disks");
    }

    private static String revision(NBTTagCompound manifest, UUID disk) {
        return manifest.getString(disk.toString());
    }

    private static Path seed(Path root) throws IOException {
        final Path directory = root.resolve(StorageManager.storageName());
        final NBTTagCompound first = disk(A, 64);
        final DataStorage fluids = new DataStorage(A, StorageChannel.FLUIDS);
        fluids.getFluids()
            .add(water());
        first.setTag("fluid", fluids.writeContents());
        first.setTag(MISSING_CHANNEL, opaque());
        first.setTag(EMPTY_CHANNEL, new NBTTagList());
        final Map<UUID, NBTTagCompound> disks = new LinkedHashMap<>();
        disks.put(A, first);
        disks.put(B, disk(B, 7));
        new InfinityDiskFiles(directory).save(disks, false);
        return directory;
    }

    private static NBTTagCompound disk(UUID uuid, int count) {
        final NBTTagCompound disk = new NBTTagCompound();
        final DataStorage storage = new DataStorage(uuid, StorageChannel.ITEMS);
        storage.getItems()
            .add(iron(count));
        disk.setTag("item", storage.writeContents());
        return disk;
    }

    private static NBTTagList opaque() {
        final NBTTagList payload = new NBTTagList();
        final NBTTagCompound entry = new NBTTagCompound();
        entry.setLong("amount", 42L);
        payload.appendTag(entry);
        return payload;
    }
}
