// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.infinitycell;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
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
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.Fluid;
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
        final String copiedSave = System.getenv("GTIT_LEGACY_WORLD_FIXTURE");
        if (copiedSave != null) verifyExistingSaveCopy(directory, Paths.get(copiedSave));
        verifyLegacyFluidMigration(Files.createDirectory(directory.resolve("legacy-fluid")));
        verifyIncrementalCommit(directory);
        verifyExactCommit(Files.createDirectory(directory.resolve("exact-count")));
        verifyBackgroundCommit(Files.createDirectory(directory.resolve("background")));
        verifyNamedIdentity(Files.createDirectory(directory.resolve("identity")));
        verifySealedRetry(Files.createDirectory(directory.resolve("sealed")));
        verifyLargeDiskDelta(Files.createDirectory(directory.resolve("small-delta")), 32);
        final String benchmarkSize = System.getenv("GTIT_INFINITY_BENCHMARK_ENTRIES");
        verifyLargeDiskDelta(
            Files.createDirectory(directory.resolve("large-delta")),
            benchmarkSize == null ? 4096 : Integer.parseInt(benchmarkSize));
        System.out.println(
            "InfinityDiskPersistenceTest: automatic migration, dirty UUIDs, interrupted commit and retry passed");
    }

    /**
     * Native AE rv3-beta-1095-GTNH writeToNBT, in the GTIT d016bbb WorldSavedData envelope.
     * Fixture SHA-256: cff6bee47d3b4997bdf3de174d84e805675c6631bc6081ec7043f96eb5e258bf.
     * AE 1095 discards Forge variant tags at create: amber (4) and indigo (7) already share one key
     * on disk 3. Req is independent AE metadata, not a fluid variant. Cnt is a signed long.
     */
    private static void verifyLegacyFluidMigration(Path root) throws IOException {
        final Path legacy = root.resolve("GTIT_InfinityCellStorage.dat");
        try (InputStream input = InfinityDiskPersistenceTest.class.getResourceAsStream("ae1095-fluid.dat")) {
            if (input == null) throw new AssertionError("missing native AE 1095 fluid fixture");
            Files.copy(input, legacy);
        }
        final StorageManager migrated = StorageManager.open(legacy);
        verifyLegacyFluidStock(migrated);
        final Path directory = root.resolve(StorageManager.storageName());
        SimpleAssert.that(Files.notExists(legacy), "only the new format may serve the reopen");
        SimpleAssert.eq(
            2,
            InfinityDiskFiles.read(directory.resolve("manifest.dat"))
                .getInteger("format"),
            "native long counts use the current long format");
        final Map<UUID, NBTTagCompound> disks = new InfinityDiskFiles(directory).load();
        SimpleAssert.eq(3, disks.size(), "migrated fluid disk count");
        for (int id = 1; id <= 3; id++) {
            final NBTTagCompound disk = disks.get(new UUID(66, id));
            SimpleAssert.that(
                disk != null && disk.hasKey("fluid", 9) && !disk.hasKey("item"),
                "legacy fluid channel must not become an item channel");
        }
        verifyLegacyFluidStock(StorageManager.open(legacy));
        System.out.println("AE 1095 fluid migration: 3 disks, 5 native keys, signed long boundaries and reopen passed");
    }

    private static void verifyLegacyFluidStock(StorageManager manager) {
        SimpleAssert.eq(3, manager.bucketCount(), "one fluid bucket per legacy disk");
        for (int id = 1; id <= 3; id++) {
            final UUID uuid = new UUID(66, id);
            final DataStorage storage = manager.getStorage(uuid.toString(), StorageChannel.FLUIDS);
            SimpleAssert.eq(uuid, storage.getRawUUID(), "legacy fluid disk identity");
            SimpleAssert.eq(StorageChannel.FLUIDS, storage.getChannel(), "legacy fluid channel");
            SimpleAssert.that(!storage.hasUnresolvedEntries(), "legacy AE fluid must decode, not remain opaque");
            SimpleAssert.eq(
                id == 3 ? 1 : 2,
                storage.getFluids()
                    .size(),
                "native fluid key count");
            if (id == 1) {
                verifyLegacyFluid(storage, FluidRegistry.WATER, 1L, 41L);
                verifyLegacyFluid(storage, FluidRegistry.LAVA, Integer.MAX_VALUE, 0L);
            } else if (id == 2) {
                verifyLegacyFluid(storage, FluidRegistry.WATER, 1L + Integer.MAX_VALUE, 42L);
                verifyLegacyFluid(storage, FluidRegistry.LAVA, Long.MAX_VALUE, 0L);
            } else {
                verifyLegacyFluid(storage, FluidRegistry.WATER, 11L, 0L);
            }
        }
    }

    private static void verifyLegacyFluid(DataStorage storage, Fluid fluid, long amount, long requestable) {
        final IAEFluidStack stack = storage.findAvailable(AEFluidStack.create(new FluidStack(fluid, 1)));
        SimpleAssert.that(stack != null && stack.getFluid() == fluid, "native fluid identity " + fluid.getName());
        SimpleAssert.eq(amount, stack.getStackSize(), "legacy AE fluid count " + fluid.getName());
        SimpleAssert.eq(requestable, stack.getCountRequestable(), "AE requestable count is not stored stock");
        SimpleAssert.eq(null, stack.getTagCompound(), "no synthetic variant may appear after migration");
        SimpleAssert.eq(null, storage.overflowAmount(stack), "legacy Cnt is bounded by Long.MAX_VALUE");
    }

    private static void verifyExactCommit(Path root) throws Exception {
        final Path legacy = root.resolve("GTIT_InfinityCellStorage.dat");
        writeLegacyFixture(legacy);
        StorageManager manager = StorageManager.open(legacy);
        final Path directory = root.resolve(StorageManager.storageName());
        final Path manifest = directory.resolve("manifest.dat");
        final ItemStack cell = itemCarrier(A, new ItemNekoInfinityStorageUnit());
        var inventory = new InfinityItemStorageCellInventory(cell, null, null);
        final IAEItemStack request = iron(1);
        SimpleAssert.eq(
            null,
            inventory.injectItems(iron(1).setStackSize(Long.MAX_VALUE - 64), Actionable.MODULATE, null),
            "the legacy count and native request reach the largest long exactly");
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
            InfinityItemIdentity.read(item, false)
                .getStackSize(),
            "native NBT projection");
        SimpleAssert.eq(revision(earlier, B), revision(revisions(manifest), B), "the other disk keeps its revision");
        final NBTTagCompound invalid = (NBTTagCompound) item.copy();
        invalid.setString(InfinityCellConstants.EXACT_STORED_AMOUNT, "-9");
        final NBTTagList entries = new NBTTagList();
        entries.appendTag(invalid);
        final DataStorage isolated = new DataStorage(A, StorageChannel.ITEMS);
        isolated.load(entries, false, true, new LinkedHashMap<>());
        SimpleAssert
            .eq(null, isolated.findAvailable(request), "invalid exact amounts never expose the projected count");
        SimpleAssert.that(
            isolated.snapshotAll()
                .containsValue(invalid),
            "invalid exact payload remains recoverable");
        verifyExactRewriteWithDuplicate(item, request);

        manager = StorageManager.open(legacy);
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
        final NBTTagList legacy = new NBTTagList();
        legacy.appendTag(oldActive);
        legacy.appendTag(duplicate);
        final DataStorage storage = new DataStorage(A, StorageChannel.ITEMS);
        storage.load(legacy, false, false, new LinkedHashMap<>());
        SimpleAssert.that(storage.hasUnresolvedEntries(), "overflowing old duplicate was retained");
        InfinityCellTransfer
            .inject(storage.getItems(), sample, Actionable.MODULATE, Long.MAX_VALUE, storage, true, changed -> {});
        final NBTTagList rewritten = new NBTTagList();
        storage.snapshotAll()
            .values()
            .forEach(rewritten::appendTag);
        final DataStorage reopened = new DataStorage(A, StorageChannel.ITEMS);
        reopened.load(rewritten, false, true, new LinkedHashMap<>());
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
        final Path old = root.resolve("GTIT_InfinityCellStorage.dat");
        writeLegacyFixture(old);
        final StorageManager manager = StorageManager.open(old);
        final Path directory = root.resolve(StorageManager.storageName());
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

            // An unregistered channel shares a tag with the live manager's legacy view.
            final NBTTagCompound view = new NBTTagCompound();
            manager.writeToNBT(view);
            InfinityLegacyData.read(view)
                .get(A)
                .getTagList(MISSING_CHANNEL, 10)
                .getCompoundTagAt(0)
                .setLong("amount", 99);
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
                        .getCompoundTagAt(0),
                    false)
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
                        .getCompoundTagAt(0),
                    false)
                    .getStackSize(),
                "explicit flush also commits newer changes to an in-flight UUID");
            SimpleAssert.eq(opaque(), secondDisk.getTagList(MISSING_CHANNEL, 10), "the unchanged opaque data survives");
            SimpleAssert.that(secondDisk.hasKey(EMPTY_CHANNEL, 9), "an opaque empty channel keeps its tag");
            manager.postChanges(manager.getStorage(A.toString(), StorageChannel.ITEMS));
            manager.saveDisks();
            final NBTTagCompound second = revisions(manifest);
            SimpleAssert.eq(
                99L,
                new InfinityDiskFiles(directory).load()
                    .get(A)
                    .getTagList(MISSING_CHANNEL, 10)
                    .getCompoundTagAt(0)
                    .getLong("amount"),
                "a compatibility full-refresh honors edits to the legacy view");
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
        verifyContents(StorageManager.open(old), 61, 27);
        System.out
            .println("InfinityDiskPersistenceTest: detached background batches, failed flush, retry and close passed");
    }

    private static long firstItemAmount(Path directory) throws IOException {
        final NBTTagCompound disk = new InfinityDiskFiles(directory).load()
            .get(A);
        return InfinityItemIdentity.read(
            disk.getTagList("item", 10)
                .getCompoundTagAt(0),
            false)
            .getStackSize();
    }

    private static void verifyNamedIdentity(Path root) throws Exception {
        final Path old = root.resolve(StorageManager.storageName() + ".dat");
        final Path dir = root.resolve(StorageManager.storageName());
        final NBTTagCompound named = new DataStorage(A, StorageChannel.ITEMS).snapshot(iron(12));
        final NBTTagCompound payload = named.getCompoundTag("ae_payload");
        final int goldId = Item.getIdFromItem(Items.gold_ingot);
        payload.setShort("id", (short) goldId);
        payload.setInteger("idExt", 65536 + goldId);
        final NBTTagCompound outOfRangeLegacy = (NBTTagCompound) payload.copy();
        outOfRangeLegacy.removeTag("idExt");
        outOfRangeLegacy.setInteger("id", 65536 + goldId);
        SimpleAssert.eq(null, InfinityItemIdentity.read(outOfRangeLegacy, true), "legacy ID cannot truncate to gold");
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

        final StorageManager manager = StorageManager.open(old);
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
        final Path old = root.resolve(StorageManager.storageName() + ".dat");
        writeLegacyFixture(old);
        final StorageManager manager = StorageManager.open(old);
        final Path dir = root.resolve(StorageManager.storageName());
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
        final Path old = root.resolve("GTIT_InfinityCellStorage.dat");
        final Path directory = root.resolve(StorageManager.storageName());
        final NBTTagList entries = new NBTTagList();
        for (int i = 0; i < size; i++) {
            final NBTTagCompound tag = new NBTTagCompound();
            ironWithIdentity(i, 1).writeToNBT(tag);
            entries.appendTag(tag);
        }
        final NBTTagCompound seed = new NBTTagCompound();
        seed.setTag("item", entries);
        new InfinityDiskFiles(directory).save(Collections.singletonMap(A, seed), false);
        final Path manifest = directory.resolve("manifest.dat");
        final NBTTagCompound legacyManifest = InfinityDiskFiles.read(manifest);
        legacyManifest.setInteger("format", 1);
        try (OutputStream output = Files.newOutputStream(manifest)) {
            CompressedStreamTools.writeCompressed(legacyManifest, output);
        }
        final StorageManager manager = StorageManager.open(old);
        SimpleAssert.eq(
            2,
            InfinityDiskFiles.read(manifest)
                .getInteger("format"),
            "upgrades v1 to named entries");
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
        final StorageManager reopened = StorageManager.open(old);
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

    private static void verifyExistingSaveCopy(Path root, Path source) throws Exception {
        final Path old = Files.createDirectory(root.resolve("existing"))
            .resolve("GTIT_InfinityCellStorage.dat");
        Files.copy(source, old);
        final byte[] before = Files.readAllBytes(old);
        StorageManager.open(old);
        final Path manifest = old.resolveSibling(StorageManager.storageName())
            .resolve("manifest.dat");
        SimpleAssert.that(Files.isRegularFile(manifest), "copied legacy WorldSavedData commits a manifest");
        StorageManager.open(old);
        SimpleAssert.that(Files.notExists(old), "the migrated copy is retired after commit");
        SimpleAssert.that(Arrays.equals(before, Files.readAllBytes(source)), "source fixture remains untouched");
        System.out.println("InfinityDiskPersistenceTest: existing world file copy migrated and reopened");
    }

    private static void verifyIncrementalCommit(Path root) throws Exception {
        final Path old = root.resolve("GTIT_InfinityCellStorage.dat");
        final byte[] original = writeLegacyFixture(old);
        final Path directory = root.resolve(StorageManager.storageName());
        final Path manifest = directory.resolve("manifest.dat");
        final InfinityDiskFiles incompleteImport = new InfinityDiskFiles(directory);
        incompleteImport.stage(
            InfinityLegacyData.read(
                InfinityDiskFiles.read(old)
                    .getCompoundTag("data")));
        SimpleAssert.that(Files.notExists(manifest), "staging alone does not publish the migration");
        SimpleAssert.that(Arrays.equals(original, Files.readAllBytes(old)), "interrupted migration retains old data");

        StorageManager manager = StorageManager.open(old);
        verifyContents(manager, 64, 7);
        SimpleAssert.that(Files.notExists(old), "the original file is retired after a complete migration");
        final NBTTagCompound initial = revisions(manifest);
        itemInventory(A).injectItems(iron(3), Actionable.MODULATE, null);
        manager.saveDisks();
        final NBTTagCompound committed = revisions(manifest);
        SimpleAssert.that(!revision(initial, A).equals(revision(committed, A)), "changed disk receives a new revision");
        SimpleAssert.eq(revision(initial, B), revision(committed, B), "unchanged disk keeps its revision");

        transferToB();
        final NBTTagCompound pendingExport = new NBTTagCompound();
        manager.writeToNBT(pendingExport);
        final NBTTagCompound pendingA = InfinityLegacyData.read(pendingExport)
            .get(A);
        final InfinityDiskFiles interrupted = new InfinityDiskFiles(directory);
        interrupted.load();
        final Map<UUID, UUID> staged = interrupted.stage(Collections.singletonMap(A, pendingA));
        final Path uncommitted = directory.resolve(A + "." + staged.get(A) + ".dat");
        SimpleAssert.that(Files.isRegularFile(uncommitted), "one new side of transfer reached disk");
        SimpleAssert.eq(committed, revisions(manifest), "unpublished revisions are invisible");
        manager = StorageManager.open(old);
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
        manager = StorageManager.open(old);
        verifyContents(manager, 47, 27);

        final NBTTagCompound channels = new InfinityDiskFiles(directory).load()
            .get(A);
        SimpleAssert.eq(
            opaque(),
            channels.getTagList(MISSING_CHANNEL, 10),
            "opaque payload survives a rewrite of its own disk");
        SimpleAssert.that(channels.hasKey(EMPTY_CHANNEL, 9), "an opaque empty channel survives its disk rewrite");
        SimpleAssert.that(Files.notExists(old), "incremental saves keep the new format authoritative");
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
        return itemCarrier(uuid, new ItemInfinityStorageCell());
    }

    private static ItemStack itemCarrier(UUID uuid, ItemInfinityStorageCell item) {
        final ItemStack cell = new ItemStack(item);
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

    private static byte[] writeLegacyFixture(Path path) throws IOException {
        final StorageManager old = new StorageManager("legacy-fixture");
        old.getStorage(A.toString(), StorageChannel.ITEMS)
            .getItems()
            .add(iron(64));
        old.getStorage(B.toString(), StorageChannel.ITEMS)
            .getItems()
            .add(iron(7));
        old.getStorage(A.toString(), StorageChannel.FLUIDS)
            .getFluids()
            .add(water());
        final NBTTagCompound data = new NBTTagCompound();
        old.writeToNBT(data);
        final NBTTagCompound opaqueDisk = new NBTTagCompound();
        opaqueDisk.setString("diskuuid", A.toString());
        opaqueDisk.setString("typeid", MISSING_CHANNEL);
        opaqueDisk.setTag("diskdata", opaque());
        data.getTagList("disklist_v2", 10)
            .appendTag(opaqueDisk);
        final NBTTagCompound emptyDisk = (NBTTagCompound) opaqueDisk.copy();
        emptyDisk.setString("typeid", EMPTY_CHANNEL);
        emptyDisk.setTag("diskdata", new NBTTagList());
        data.getTagList("disklist_v2", 10)
            .appendTag(emptyDisk);
        final NBTTagCompound root = new NBTTagCompound();
        root.setTag("data", data);
        try (OutputStream output = Files.newOutputStream(path)) {
            CompressedStreamTools.writeCompressed(root, output);
        }
        return Files.readAllBytes(path);
    }

    private static NBTTagList opaque() {
        final NBTTagList payload = new NBTTagList();
        final NBTTagCompound entry = new NBTTagCompound();
        entry.setLong("amount", 42L);
        payload.appendTag(entry);
        return payload;
    }
}
