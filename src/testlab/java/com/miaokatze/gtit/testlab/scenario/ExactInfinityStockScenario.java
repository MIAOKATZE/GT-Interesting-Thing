// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.testlab.scenario;

import static appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE;
import static appeng.util.item.AEItemStackType.ITEM_STACK_TYPE;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.gtit.common.items.infinitycell.ExactInventoryProbeFixture;
import com.miaokatze.gtit.common.items.infinitycell.InfinityCellConstants;
import com.miaokatze.gtit.common.items.infinitycell.InfinityStackTypes;
import com.miaokatze.gtit.common.items.infinitycell.StorageManager;
import com.miaokatze.gtit.testlab.ProbeContext;
import com.miaokatze.gtit.testlab.ProbeScenario;
import com.miaokatze.gtit.testlab.ProbeTask;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.config.FullnessMode;
import appeng.api.config.OperationMode;
import appeng.api.config.Settings;
import appeng.api.definitions.ITileDefinition;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.tile.storage.TileDrive;
import appeng.tile.storage.TileIOPort;
import appeng.util.IterationCounter;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;

/** Exercises live AE inventories and the GTIT disk commit across two owned, isolated server JVMs. */
final class ExactInfinityStockScenario implements ProbeScenario {

    static final String PREPARE = "native-infinity-exact-prepare";
    static final String VERIFY = "native-infinity-exact-verify";
    private static final long MAX = Long.MAX_VALUE;
    private static final BigInteger LONG_LIMIT = BigInteger.valueOf(MAX);
    private static final BigInteger SEGMENTED_BOUNDARY = BigInteger.ONE.shiftLeft(126);
    private static final BaseActionSource ACTION_SOURCE = new BaseActionSource();
    private static final int ITEM_EXTRA = 47;
    private static final int FLUID_EXTRA = 7;
    private static final int ESSENTIA_EXTRA = 5;
    private static final int SECOND_DISK_COUNT = 19;

    private static final String JVM = ManagementFactory.getRuntimeMXBean()
        .getName() + ":"
        + ManagementFactory.getRuntimeMXBean()
            .getStartTime();

    private final boolean prepare;

    ExactInfinityStockScenario(boolean prepare) {
        this.prepare = prepare;
    }

    @Override
    public String id() {
        return prepare ? PREPARE : VERIFY;
    }

    @Override
    public boolean defaultEnabled() {
        return false;
    }

    @Override
    public ProbeTask start(ProbeContext context) throws IOException {
        final File root = ownedWorld();
        context.recordOwnedServerWorld(root.getPath());
        final File receipt = new File(root, "data/GTIT-Testlab-exact-infinity.dat");
        if (!prepare) return beginVerification(context, root, receipt);
        return () -> {
            prepare(context, root, receipt);
            return true;
        };
    }

    private static void prepare(ProbeContext context, File root, File receipt) throws IOException {
        require(!receipt.exists() && !new File(receipt + "_tmp").exists(), "Existing exact-stock prepare receipt");
        final String sourceId = diskId(context.runId(), "source");
        final String wideId = diskId(context.runId(), "wide");
        final ItemStack source = cell(context, sourceId);
        final IAEItemStack item = sourceItem();
        final IAEFluidStack fluid = sourceFluid();
        final IAEStackType<?> essentia = essentiaType();

        crossLong(handler(source, ITEM_STACK_TYPE), ITEM_STACK_TYPE, item, ITEM_EXTRA);
        crossLong(handler(source, FLUID_STACK_TYPE), FLUID_STACK_TYPE, fluid, FLUID_EXTRA);
        prepareEssentia(source, essentia);
        context.check(
            "native-three-channel-long-boundary",
            true,
            "AE handlers accepted repeated item, water and aer inserts");

        final ItemStack wide = cell(context, wideId);
        final IAEItemStack stick = wideItem();
        ExactInventoryProbeFixture.seed(wideId, stick, SEGMENTED_BOUNDARY.subtract(BigInteger.ONE));
        final IMEInventoryHandler<IAEItemStack> wideHandler = handler(wide, ITEM_STACK_TYPE);
        require(
            wideHandler.injectItems(
                stick.copy()
                    .setStackSize(2),
                Actionable.MODULATE,
                ACTION_SOURCE) == null,
            "Wide fixture did not cross 126 bits");
        save();
        verifyCommittedSource(root, sourceId, LONG_LIMIT.add(BigInteger.valueOf(ITEM_EXTRA)));
        require(
            savedAmount(root, wideId, ITEM_STACK_TYPE, stick).equals(SEGMENTED_BOUNDARY.add(BigInteger.ONE)),
            "126-bit carry not persisted");
        context
            .check("committed-decimal-and-wide-carry", true, "Format 3 with exact decimals and capped AE quantities");

        final NBTTagCompound handoff = new NBTTagCompound();
        handoff.setInteger("schema", 1);
        handoff.setString("jvm", JVM);
        handoff.setString("prepareRun", context.runId());
        handoff.setString("world", root.getName());
        CompressedStreamTools.safeWrite(handoff, receipt);
        context
            .check("cross-jvm-prepare-receipt", receipt.isFile(), "Committed inventory available for a distinct JVM");
    }

    private static ProbeTask beginVerification(ProbeContext context, File root, File receipt) throws IOException {
        final NBTTagCompound handoff = CompressedStreamTools.read(receipt);
        require(handoff != null, "Missing exact-stock prepare receipt");
        final String prepareRun = handoff.getString("prepareRun");
        require(
            handoff.getInteger("schema") == 1 && root.getName()
                .equals(handoff.getString("world"))
                && !handoff.getString("jvm")
                    .isEmpty()
                && !JVM.equals(handoff.getString("jvm"))
                && !context.runId()
                    .equals(prepareRun),
            "Verify requires a different JVM and a matching prepare receipt");
        require(
            UUID.fromString(prepareRun)
                .toString()
                .equals(prepareRun),
            "Invalid exact-stock prepare identity");
        final String sourceId = diskId(prepareRun, "source");
        final String wideId = diskId(prepareRun, "wide");
        final ItemStack source = cell(context, sourceId);
        final ItemStack wide = cell(context, wideId);
        final IAEItemStack item = sourceItem();
        final IMEInventoryHandler<IAEItemStack> sourceHandler = handler(source, ITEM_STACK_TYPE);
        require(visible(sourceHandler, item) == MAX, "Reopened item projection");
        verifyCommittedSource(root, sourceId, LONG_LIMIT.add(BigInteger.valueOf(ITEM_EXTRA)));

        verifyOpenedFluid(source);
        verifyOpenedEssentia(source, essentiaType());
        final IAEItemStack stick = wideItem();
        final IMEInventoryHandler<IAEItemStack> wideHandler = handler(wide, ITEM_STACK_TYPE);
        require(
            visible(wideHandler, stick) == MAX && extracted(wideHandler, stick, 2) == 2,
            "Segmented fixture reopened and consumed two items");
        save();
        require(
            savedAmount(root, wideId, ITEM_STACK_TYPE, stick).equals(SEGMENTED_BOUNDARY.subtract(BigInteger.ONE)),
            "Exact 126-bit borrow not committed after reopen");
        context.check(
            "reopened-three-channels-and-126-bit-borrow",
            true,
            "Saved decimals survived and real AE extraction conserved stock");

        final var blocks = AEApi.instance()
            .definitions()
            .blocks();
        place(context, 4, blocks.energyCellCreative());
        place(context, 5, blocks.iOPort());
        place(context, 6, blocks.drive());
        final TileIOPort port = (TileIOPort) context.world()
            .getTileEntity(context.x(5), context.y(3), context.z(5));
        final TileDrive drive = (TileDrive) context.world()
            .getTileEntity(context.x(6), context.y(3), context.z(5));
        context.onCleanup(() -> {
            for (int i = 0; i < port.getSizeInventory(); i++) port.setInventorySlotContents(i, null);
            for (int i = 0; i < drive.getSizeInventory(); i++) drive.setInventorySlotContents(i, null);
        });

        final ItemStack second = cell(context, diskId(context.runId(), "second"));
        final IMEInventoryHandler<IAEItemStack> secondHandler = handler(second, ITEM_STACK_TYPE);
        require(
            secondHandler.injectItems(
                item.copy()
                    .setStackSize(SECOND_DISK_COUNT),
                Actionable.MODULATE,
                ACTION_SOURCE) == null,
            "Second disk rejected test stock");
        drive.setInventorySlotContents(0, source);
        drive.setInventorySlotContents(1, second);
        return new VerifyGrid(context, root, receipt, source, sourceId, sourceHandler, secondHandler, drive, port);
    }

    private static <T extends IAEStack<T>> void crossLong(IMEInventoryHandler<T> handler, IAEStackType<T> type,
        T sample, int extra) {
        final T initial = sample.copy()
            .setStackSize(MAX - 32);
        final T second = sample.copy()
            .setStackSize(32 + extra);
        require(handler.injectItems(initial, Actionable.MODULATE, ACTION_SOURCE) == null, "Initial " + type.getId());
        require(
            handler.injectItems(second, Actionable.SIMULATE, ACTION_SOURCE) == null
                && visible(handler, sample) == MAX - 32,
            "Simulated " + type.getId() + " has no side effect");
        require(
            handler.injectItems(second, Actionable.MODULATE, ACTION_SOURCE) == null && visible(handler, sample) == MAX
                && count(
                    handler.getAvailableItems(type.createList(), IterationCounter.fetchNewId())
                        .findPrecise(sample))
                    == MAX,
            "Saturated " + type.getId() + " projection");
    }

    private static <T extends IAEStack<T>> void verifyReopened(IMEInventoryHandler<T> handler, T sample, int extra) {
        require(visible(handler, sample) == MAX, "Reopened channel cap");
        require(
            extracted(handler, sample, MAX) == MAX && visible(handler, sample) == extra,
            "Subtracting the visible maximum leaves the exact overflow");
        require(extracted(handler, sample, extra) == extra && visible(handler, sample) == 0, "Channel drained");
    }

    @SuppressWarnings("unchecked")
    private static <T extends IAEStack<T>> void prepareEssentia(ItemStack cell, IAEStackType<?> registered) {
        final IAEStackType<T> type = (IAEStackType<T>) registered;
        crossLong(handler(cell, type), type, sourceEssentia(type), ESSENTIA_EXTRA);
    }

    @SuppressWarnings("unchecked")
    private static <T extends IAEStack<T>> void verifyOpenedEssentia(ItemStack cell, IAEStackType<?> registered) {
        final IAEStackType<T> type = (IAEStackType<T>) registered;
        verifyReopened(handler(cell, type), sourceEssentia(type), ESSENTIA_EXTRA);
    }

    private static void verifyOpenedFluid(ItemStack cell) {
        verifyReopened(handler(cell, FLUID_STACK_TYPE), sourceFluid(), FLUID_EXTRA);
    }

    @SuppressWarnings("unchecked")
    static <T extends IAEStack<T>> void seedIOPort(ItemStack cell, IAEStackType<?> registered, long[] quantities)
        throws IOException {
        final IAEStackType<T> type = (IAEStackType<T>) registered;
        inject(cell, ITEM_STACK_TYPE, sourceItem(), quantities[0]);
        inject(cell, FLUID_STACK_TYPE, sourceFluid(), quantities[1]);
        inject(cell, type, sourceEssentia(type), quantities[2]);
        StorageManager.flushPendingWorldSave();
    }

    private static <T extends IAEStack<T>> void inject(ItemStack cell, IAEStackType<T> type, T sample, long count) {
        sample.setStackSize(count);
        require(
            handler(cell, type).injectItems(sample, Actionable.MODULATE, ACTION_SOURCE) == null,
            "Seed " + type.getId());
    }

    static IAEStackType<?> essentiaType() {
        final IAEStackType<?> type = InfinityStackTypes.byId("essentia");
        if (type == null) throw new IllegalStateException("The registered native essentia channel is required");
        return type;
    }

    private static <T extends IAEStack<T>> T sourceEssentia(IAEStackType<T> type) {
        final NBTTagCompound tag = new NBTTagCompound();
        tag.setString("AspectTag", "aer");
        tag.setLong("Cnt", 1);
        final T stack = type.loadStackFromNBT(tag);
        if (stack == null) throw new IllegalStateException("The native aer sample could not be decoded");
        return stack;
    }

    private static void verifyCommittedSource(File root, String disk, BigInteger itemAmount) throws IOException {
        require(
            savedAmount(root, disk, ITEM_STACK_TYPE, sourceItem()).equals(itemAmount),
            "Exact committed item amount");
        require(
            savedAmount(root, disk, FLUID_STACK_TYPE, sourceFluid())
                .equals(LONG_LIMIT.add(BigInteger.valueOf(FLUID_EXTRA))),
            "Exact committed fluid amount");
        verifyCommittedEssentia(root, disk, essentiaType());
    }

    @SuppressWarnings("unchecked")
    private static <T extends IAEStack<T>> void verifyCommittedEssentia(File root, String disk,
        IAEStackType<?> registered) throws IOException {
        final IAEStackType<T> type = (IAEStackType<T>) registered;
        require(
            savedAmount(root, disk, type, sourceEssentia(type))
                .equals(LONG_LIMIT.add(BigInteger.valueOf(ESSENTIA_EXTRA))),
            "Exact committed essentia amount");
    }

    private static <T extends IAEStack<T>> BigInteger savedAmount(File root, String disk, IAEStackType<T> type,
        T sample) throws IOException {
        final File folder = new File(root, "data/" + StorageManager.storageName());
        final NBTTagCompound manifest = readCompressed(new File(folder, "manifest.dat"));
        require(manifest.getInteger("format") == 3, "Format 3 must be committed with exact amounts");
        final String revision = manifest.getCompoundTag("disks")
            .getString(disk);
        if (revision.isEmpty()) return BigInteger.ZERO;
        require(
            UUID.fromString(revision)
                .toString()
                .equals(revision),
            "Invalid disk revision identity");
        final NBTTagCompound diskTag = readCompressed(new File(folder, disk + "." + revision + ".dat"));
        require(disk.equals(diskTag.getString(InfinityCellConstants.DISKUUID)), "Committed disk identity");
        final NBTTagList records = diskTag.getCompoundTag("channels")
            .getTagList(type.getId(), 10);
        for (int i = 0; i < records.tagCount(); i++) {
            final NBTTagCompound record = records.getCompoundTagAt(i);
            final NBTTagCompound nativeTag = ITEM_STACK_TYPE.equals(type) ? record.getCompoundTag("ae_payload")
                : record;
            final T stored = type.loadStackFromNBT(nativeTag);
            if (stored != null && stored.isSameType(sample)) {
                if (!record.hasKey(ExactInventoryProbeFixture.EXACT, 8))
                    return BigInteger.valueOf(stored.getStackSize());
                require(stored.getStackSize() == MAX, "Native payload must show the saturated projection");
                return new BigInteger(record.getString(ExactInventoryProbeFixture.EXACT));
            }
        }
        return BigInteger.ZERO;
    }

    static File ownedWorld() throws IOException {
        final File root = MinecraftServer.getServer()
            .getEntityWorld()
            .getSaveHandler()
            .getWorldDirectory()
            .getCanonicalFile();
        final JsonObject owner;
        try (var input = Files
            .newBufferedReader(new File(root, ".miaotest-host-owner.json").toPath(), StandardCharsets.UTF_8)) {
            owner = new JsonParser().parse(input)
                .getAsJsonObject();
        }
        final String ownerId = owner.get("runId")
            .getAsString();
        require(
            UUID.fromString(ownerId)
                .toString()
                .equals(ownerId)
                && root.getName()
                    .equals("MiaoHost-" + ownerId)
                && root.getParentFile()
                    .equals(
                        new File(
                            owner.get("parent")
                                .getAsString()).getCanonicalFile()),
            "Exact inventory probes require a run-owned isolated server world");
        return root;
    }

    private static String diskId(String runId, String role) {
        return UUID.nameUUIDFromBytes((runId + ":exact-infinity:" + role).getBytes(StandardCharsets.UTF_8))
            .toString();
    }

    private static IAEItemStack sourceItem() {
        return AEItemStack.create(new ItemStack(Blocks.cobblestone));
    }

    private static IAEItemStack wideItem() {
        return AEItemStack.create(new ItemStack(Items.stick));
    }

    private static IAEFluidStack sourceFluid() {
        return AEFluidStack.create(new FluidStack(FluidRegistry.WATER, 1));
    }

    static ItemStack cell(ProbeContext context, String disk) {
        final ItemStack cell = context.mark(GTITItemList.NekoInfinityStorageUnit.get(1));
        cell.getTagCompound()
            .setString(InfinityCellConstants.DISKUUID, disk);
        return cell;
    }

    private static <T extends IAEStack<T>> IMEInventoryHandler<T> handler(ItemStack cell, IAEStackType<T> type) {
        final IMEInventoryHandler<T> handler = AEApi.instance()
            .registries()
            .cell()
            .getCellInventory(cell, null, type);
        if (handler == null) throw new IllegalStateException("No native cell handler for " + type.getId());
        return handler;
    }

    private static void place(ProbeContext context, int x, ITileDefinition definition) {
        NativeFixtures.placeAe(context, x, definition);
    }

    private static NBTTagCompound readCompressed(File file) throws IOException {
        try (InputStream in = Files.newInputStream(file.toPath())) {
            return CompressedStreamTools.readCompressed(in);
        }
    }

    private static void save() {
        final MinecraftServer server = MinecraftServer.getServer();
        require(
            server.getCommandManager()
                .executeCommand(server, "save-all flush") > 0,
            "Native save-all failed");
    }

    private static <T extends IAEStack<T>> long visible(IMEInventoryHandler<T> handler, T sample) {
        return count(handler.getAvailableItem(sample, IterationCounter.fetchNewId()));
    }

    private static <T extends IAEStack<T>> long extracted(IMEInventoryHandler<T> handler, T sample, long request) {
        return count(
            handler.extractItems(
                sample.copy()
                    .setStackSize(request),
                Actionable.MODULATE,
                ACTION_SOURCE));
    }

    private static long count(IAEStack<?> stack) {
        return stack == null ? 0 : stack.getStackSize();
    }

    private static void require(boolean result, String detail) {
        if (!result) throw new IllegalStateException(detail);
    }

    private static final class VerifyGrid implements ProbeTask {

        final ProbeContext context;
        final File root;
        final File receipt;
        final ItemStack source;
        final String sourceId;
        final IMEInventoryHandler<IAEItemStack> sourceHandler;
        final IMEInventoryHandler<IAEItemStack> secondHandler;
        final TileDrive drive;
        final TileIOPort port;
        final IAEItemStack item = sourceItem();
        int ticks;
        long moved;
        long removed;
        int phase;

        VerifyGrid(ProbeContext context, File root, File receipt, ItemStack source, String sourceId,
            IMEInventoryHandler<IAEItemStack> sourceHandler, IMEInventoryHandler<IAEItemStack> secondHandler,
            TileDrive drive, TileIOPort port) {
            this.context = context;
            this.root = root;
            this.receipt = receipt;
            this.source = source;
            this.sourceId = sourceId;
            this.sourceHandler = sourceHandler;
            this.secondHandler = secondHandler;
            this.drive = drive;
            this.port = port;
        }

        @Override
        public boolean tick() throws Exception {
            require(++ticks <= 640, "Native AE grid or IOPort did not reach phase " + phase);
            if (!port.getProxy()
                .isActive()
                || !drive.getProxy()
                    .isActive())
                return false;
            final IMEMonitor<IAEItemStack> monitor = port.getProxy()
                .getStorage()
                .getItemInventory();
            if (phase == 0) {
                final long single = visible(monitor, item);
                final long listed = count(
                    monitor.getStorageList()
                        .findPrecise(item));
                require(single == MAX && listed == MAX, "Native grid item single=" + single + ", list=" + listed);
                context.check(
                    "native-grid-two-cells-saturation",
                    true,
                    "ME monitor point and full-list quantities equal Long.MAX_VALUE");
                drive.setInventorySlotContents(0, null);
                drive.setInventorySlotContents(1, null);
                require(
                    extracted(secondHandler, item, SECOND_DISK_COUNT) == SECOND_DISK_COUNT,
                    "Second disk recovered");
                drive.setInventorySlotContents(
                    0,
                    AEApi.instance()
                        .definitions()
                        .items()
                        .cell1k()
                        .maybeStack(1)
                        .get());
                port.getConfigManager()
                    .putSetting(Settings.OPERATION_MODE, OperationMode.EMPTY);
                port.getConfigManager()
                    .putSetting(Settings.FULLNESS_MODE, FullnessMode.EMPTY);
                port.setInventorySlotContents(0, source);
                phase = 1;
                return false;
            }
            if (phase == 1) {
                moved = count(
                    monitor.getStorageList()
                        .findPrecise(item));
                if (moved <= ITEM_EXTRA) return false;
                final long remaining = visible(sourceHandler, item);
                require(remaining == MAX - (moved - ITEM_EXTRA), "IOPort moved " + moved + ", remaining=" + remaining);
                save();
                require(
                    savedAmount(root, sourceId, ITEM_STACK_TYPE, item).equals(BigInteger.valueOf(remaining)),
                    "IOPort crossed down to a normal committed quantity");
                removed = extracted(sourceHandler, item, MAX);
                require(removed == remaining, "Exact remaining amount recovered");
                phase = 2;
                return false;
            }
            final ItemStack output = port.getStackInSlot(6);
            if (output == null) return false;
            require(
                port.getStackInSlot(0) == null && output.hasTagCompound()
                    && sourceId.equals(
                        output.getTagCompound()
                            .getString(InfinityCellConstants.DISKUUID)),
                "IOPort must eject the original emptied disk");
            require(
                BigInteger.valueOf(moved)
                    .add(BigInteger.valueOf(removed))
                    .equals(LONG_LIMIT.add(BigInteger.valueOf(ITEM_EXTRA))),
                "Source transaction is not conserved");
            final long recoveredFromDrive = extracted(monitor, item, moved);
            require(recoveredFromDrive == moved && visible(monitor, item) == 0, "Receive disk inventory recovered");
            save();
            require(savedAmount(root, sourceId, ITEM_STACK_TYPE, item).signum() == 0, "Emptied source still on disk");
            context.check(
                "native-ioport-crossed-cap-conserved-and-ejected",
                true,
                "Moved=" + moved + ", recovered=" + removed);
            Files.delete(receipt.toPath());
            return true;
        }
    }
}
