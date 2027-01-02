// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.factory.PlayerInventoryGuiData;
import com.cleanroommc.modularui.network.NetworkUtils;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.DoubleSyncValue;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.LongSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.miaokatze.gtit.client.PocketScreen;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.common.items.pocket.ItemNekoDimensionPocket;
import com.miaokatze.gtit.common.items.pocket.PocketAeChannelOps;
import com.miaokatze.gtit.common.items.pocket.PocketCellBindings;
import com.miaokatze.gtit.common.items.pocket.PocketCellProbe;
import com.miaokatze.gtit.common.items.pocket.PocketChannelManager;
import com.miaokatze.gtit.common.items.pocket.PocketChannelRunner;
import com.miaokatze.gtit.common.items.pocket.PocketChannelState;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketElementStore;
import com.miaokatze.gtit.common.items.pocket.PocketEssenceIntake;
import com.miaokatze.gtit.common.items.pocket.PocketEssenceStore;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.gtit.common.items.pocket.PocketItemExit;
import com.miaokatze.gtit.common.items.pocket.PocketMagnetFilter;
import com.miaokatze.gtit.common.items.pocket.PocketRuntimeSession;
import com.miaokatze.gtit.common.items.pocket.PocketSessions;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeSwitches;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeType;
import com.miaokatze.gtit.common.items.pocket.PocketUpgrades;
import com.miaokatze.gtit.common.items.pocket.distill.EssenceGate;
import com.miaokatze.gtit.common.items.pocket.distill.PocketDistillDriver;
import com.miaokatze.gtit.crossmod.taum.TaumCompat;
import com.miaokatze.gtit.crossmod.taum.TaumDistillRules;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.gtit.util.ServerTaskScheduler;
import com.miaokatze.miaoui.core.UiBehaviors;

public final class NekoPocketPanel {

    public static final String PANEL_NAME = "gtit.pocket.main";

    public static final int MARGIN = 8;
    public static final int GRID = 18;
    public static final int COLUMN_GAP = 6;
    public static final int WIDTH = 424;
    public static final int HEIGHT = 143 + 11 * GRID;

    final PocketEditor editor = new PocketEditor(this);
    private static final String SYNC_ESSENCE = "pocket.essence.points";
    private static final String SYNC_BIND_ROWS = "pocket.bind.rows";
    private static final String SYNC_MODE = "pocket.mode";
    private static final String SYNC_REMAIN = "pocket.remain";
    static final String SYNC_PROGRESS = "pocket.distill.progress";
    private static final String SYNC_STATE_LINE = "pocket.distill.state";
    private static final String SYNC_GHOST = "pocket.ghost.slots";

    public static final int GHOST_SLOTS_PER_PART = 16;
    public static final int GHOST_PART_COUNT = (PocketConstants.GHOST_ITEM_SLOT_LIMIT
        + PocketConstants.GHOST_FLUID_SLOT_LIMIT
        + PocketConstants.GHOST_ESSENCE_SLOT_LIMIT
        + GHOST_SLOTS_PER_PART
        - 1) / GHOST_SLOTS_PER_PART;
    private final String[] clientGhostParts = new String[GHOST_PART_COUNT];
    private static final String SYNC_GHOST_FLAGS = "pocket.ghost.flags";
    private static final String SYNC_RECEIPT = "pocket.receipt";
    private static final String SYNC_GHOST_REQUEST = "pocket.ghost.request";
    private static final String SYNC_MAGNET_REQUEST = "pocket.magnet.request";
    private static final String SYNC_FREQ_REQUEST = "pocket.freq.request";
    private static final String SYNC_MAGNET = "pocket.magnet.filter";
    private static final String SYNC_UPGRADE_ACTIVE = "pocket.upgrade.active";
    private static final String SYNC_MAGE_MODES = "pocket.mage.modes";
    private static final String SYNC_ACTION = "pocket.action";
    private static final int ACTION_ARG_BASE = 1024;

    private static final char BLOB_SECTION_SEPARATOR = ';';
    private static final String BLOB_CELL_SEPARATOR = ",";
    private static final String BLOB_CELL_SEPARATOR_REGEX = ",";
    private static final int ACTION_CHANNEL_BURST = 3;
    private static final int ACTION_CHANNEL_SHORT = 4;
    private static final int ACTION_BIND = 5;
    private static final int ACTION_UNBIND_LAST = 6;
    private static final int ACTION_ESSENCE_OUT = 7;
    private static final int ACTION_UNBIND_ALL = 9;
    private static final int ACTION_ESSENCE_INTAKE = 10;
    private static final int ACTION_ESSENCE_OUT_TO_PHIAL = 11;
    private static final int ACTION_UPGRADE_SWITCH = 12;
    private static final int ACTION_MAGNET_MODE_CYCLE = 14;
    private static final int ACTION_MAGNET_TARGET_CYCLE = 15;
    private static final int ACTION_MAGNET_CLEAR = 16;
    private static final int ACTION_MAGNET_REMOVE_AT = 17;
    private static final int ACTION_UPGRADE_MODE = 13;

    private final IPanelHandler[] configPanels = new IPanelHandler[PocketUpgradeType.values().length];

    private final ModularPanel[] configPanelHosts = new ModularPanel[PocketUpgradeType.values().length];

    private final PlayerInventoryGuiData data;
    private final PanelSyncManager syncManager;
    private final UISettings settings;
    private final PocketSlots slots;
    private final PocketInventory inventory;
    private final PocketRuntimeSession runtime;

    private final NekoPocketServerHandler server;

    private final NekoFilterSlot[] itemSlots = new NekoFilterSlot[PocketInventory.STORAGE_SLOTS];

    private int readoutTank;
    private final NekoPocketFluidSlot[] fluidSlots = new NekoPocketFluidSlot[PocketConstants.GHOST_FLUID_SLOT_LIMIT];
    private final NekoEssenceGhostCell[] essenceCells = new NekoEssenceGhostCell[PocketConstants.GHOST_ESSENCE_SLOT_LIMIT];

    private final NekoMagnetGhostCell[] magnetCells = new NekoMagnetGhostCell[PocketConstants.MAGNET_FILTER_SLOTS];

    private final int[] essenceCache = new int[PocketConstants.ESSENCE_DISPLAY_GRID];
    private final String[] essenceCellTags = new String[PocketConstants.ESSENCE_DISPLAY_GRID];

    private int essenceUnplaced;

    private final long[] clientTankAmounts = new long[PocketConstants.FLUID_TANK_TOTAL];
    private static final String SYNC_TANK_TRUTH_PREFIX = "pocket.tank.truth.";

    private int clientUpgradeActiveBits;
    private int clientUpgradeInstalledBits;
    private int clientCapacityUpgradeCount;
    private int clientStackUpgradeCount;

    private int clientMageModeBits;
    private String bindRowsBlob = "";
    private java.util.List<NekoPocketBottomBand.Row> displayedCells = java.util.Collections.emptyList();
    private boolean pullMode;
    private int filterCount;
    private int instantRemainSeconds;
    private int timedRemainSeconds;
    private double clientDistillProgress;

    private String clientDistillStateLine = "";

    private String ghostBlob = "";

    private final PocketFilterConfig clientGhostFlags = new PocketFilterConfig();

    private String ghostFlagsBlob = "";

    private PocketMagnetFilter.Mode clientMagnetMode = PocketMagnetFilter.Mode.NONE;

    private PocketMagnetFilter.Target clientMagnetTarget = PocketMagnetFilter.Target.POCKET;

    private final String[] clientMagnetKeys = new String[PocketConstants.MAGNET_FILTER_SLOTS];

    private int clientMagnetCount;

    private String clientMagnetBlob = "";

    private String serverMagnetBlob = "";
    private ItemStack magnetSnapshotCarrier;

    private int ghostSyncedCount;

    private String receiptKey;
    private int receiptMoved;
    private int receiptRefused;

    private NekoPocketPanel(PlayerInventoryGuiData data, PanelSyncManager syncManager, UISettings settings) {
        this.data = data;
        this.syncManager = syncManager;
        this.settings = settings;
        this.slots = new PocketSlots();
        if (!syncManager.isClient()) {
            if (data.getPlayer() instanceof EntityPlayerMP serverPlayer) {
                PocketSessions.flushBeforeOpening(serverPlayer);
            } else {
                PocketSessions.flushBeforeReplacement(playerId());
            }
        }
        this.runtime = new PocketRuntimeSession(
            data::getPlayer,
            data::getUsedItemStack,
            data.getSlotIndex(),
            data.getUsedItemStack(),
            syncManager.isClient());
        this.inventory = runtime.inventory();

        if (syncManager.isClient()) {
            clientUpgradeActiveBits = liveUpgradeActiveBits();
            clientUpgradeInstalledBits = liveUpgradeInstalledBits();
            clientCapacityUpgradeCount = PocketUpgrades.capacityUpgradeCount(carrierStackLive());
            clientStackUpgradeCount = PocketUpgrades.stackUpgradeCount(carrierStackLive());

            clientMageModeBits = liveMageModeBits();
            inventory.setStackCountProbe(() -> clientStackUpgradeCount);
            inventory.setCapacityCountProbe(() -> clientCapacityUpgradeCount);
            inventory.setUpgradeProbes(
                () -> clientUpgradeActive(PocketUpgradeType.CAPACITY),
                () -> clientUpgradeActive(PocketUpgradeType.STACK));
        }

        for (int cell = 0; cell < essenceCellTags.length; cell++) {
            final String tag = inventory.essence()
                .tagAtCell(cell);
            essenceCellTags[cell] = tag;
            essenceCache[cell] = tag == null ? 0
                : inventory.essence()
                    .get(tag);
        }
        essenceUnplaced = inventory.essence()
            .unplacedTagCount();

        seedMagnetTracks();

        this.server = new NekoPocketServerHandler(runtime, new NekoPocketActionView() {

            public boolean isCurrent() {
                return player() != null && player().openContainer instanceof NekoPocketContainer container
                    && container.belongsToPanel(NekoPocketPanel.this);
            }

            public void report(String key, int moved, int refused) {
                NekoPocketPanel.this.putReceipt(key, moved, refused);
            }

            public void refreshGhosts() {
                NekoPocketPanel.this.applyGhosts();
            }

            public void magnetChanged() {
                NekoPocketPanel.this.invalidateMagnetSnapshot();
            }

            public void giveAway(ItemStack stack) {
                NekoPocketPanel.this.giveToPlayer(stack);
            }

            public ItemStack cursor() {
                return syncManager.getCursorItem();
            }

            public void setCursor(ItemStack stack) {
                syncManager.setCursorItem(stack);
            }
        });
    }

    public static ModularPanel build(PlayerInventoryGuiData data, PanelSyncManager syncManager, UISettings settings) {
        settings.useTheme(
            GtitUiSkin.SKIN.skin()
                .themeId());
        return new NekoPocketPanel(data, syncManager, settings).assemble();
    }

    private ModularPanel assemble() {
        // Only viewport geometry varies. Every slot and sync id exists on both sides.
        final int rows = syncManager.isClient() && Viewport.compact() ? 6 : 11;
        final ModularPanel panel = UiBehaviors
            .fitInsideViewport(ModularPanel.defaultPanel(PANEL_NAME, WIDTH, 143 + rows * GRID), 8);
        PocketSlots.registerGroups(syncManager);
        registerSyncValues();
        NekoPocketDecoration.apply(panel);
        panel.child(
            IKey.lang("gtit.pocket.bar.title")
                .asWidget()
                .pos(29, 9)
                .size(116, 12)
                .alignment(Alignment.CenterLeft)
                .color(0xff512e22)
                .shadow(false));
        header(panel, "fluids", 8, this::fluidCountText);
        header(panel, "essentia", 302, this::essenceCountText);
        editor.build(panel);
        panel.child(NekoPocketStorageColumn.build(this, rows));
        panel.child(NekoPocketLeftColumn.build(this, rows));
        panel.child(NekoPocketEssenceColumn.build(this, rows));
        panel.child(NekoPocketBottomBand.build(this, rows));

        slots.assertTotalRealSlots();

        if (syncManager.isClient()) {
            applyGhostView(composeGhostBlob());
        }

        settings.customContainer(() -> new NekoPocketContainer(this));
        settings.customGui(() -> PocketScreen::new);
        settings.canInteractWith(this::carrierStillPresent);

        if (!syncManager.isClient()) {
            ItemNekoDimensionPocket.setOpenFlag(runtime.knownCarrier(), true);

            PocketSessions.register(runtime);
        }
        return panel;
    }

    private static final class Viewport {

        static boolean compact() {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
            return new net.minecraft.client.gui.ScaledResolution(mc, mc.displayWidth, mc.displayHeight)
                .getScaledHeight() < 300;
        }
    }

    private static void header(ModularPanel panel, String key, int x, java.util.function.Supplier<String> count) {
        panel.child(
            IKey.lang("gtit.pocket.bar." + key)
                .asWidget()
                .pos(x, 28)
                .size(52, 12)
                .alignment(Alignment.CenterLeft)
                .color(0xff512e22)
                .shadow(false));
        panel.child(
            IKey.dynamic(count)
                .asWidget()
                .pos(x + 52, 28)
                .size(60, 12)
                .alignment(Alignment.CenterRight)
                .color(0xff805332)
                .shadow(false));
    }

    boolean hasBoundCell() {
        return !bindRowsBlob.isEmpty();
    }

    private long countedRevision = Long.MIN_VALUE;
    private String itemCount;

    String itemCountText() {
        if (itemCount != null && countedRevision == inventory.revision()) return itemCount;
        countedRevision = inventory.revision();
        int used = 0;
        for (int i = 0; i < itemSlots.length; i++) {
            if (inventory.storageStack(i) != null) used++;
        }
        return itemCount = used + " / " + itemSlots.length;
    }

    private String fluidCountText() {
        int used = 0;
        for (long amount : clientTankAmounts) if (amount > 0) used++;
        return used + " / " + clientTankAmounts.length;
    }

    private String essenceCountText() {
        int used = 0;
        for (int points : essenceCache) if (points > 0) used++;
        return used + " / " + essenceCache.length;
    }

    private static final Map<PanelSyncManager, NekoPocketPanel> RECEIPT_HOSTS = new IdentityHashMap<>();

    static void recordSlotReceipt(PanelSyncManager host, String key, int moved, int refused) {
        final NekoPocketPanel panel = host == null ? null : RECEIPT_HOSTS.get(host);
        if (panel != null && panel.syncManager == host) {
            panel.putReceipt(key, moved, refused);
        }
    }

    private void registerSyncValues() {
        syncManager.syncValue(
            "pocket.upgrade.stack.count",
            new IntSyncValue(() -> PocketUpgrades.stackUpgradeCount(carrierStackLive()), value -> {
                if (syncManager.isClient()) {
                    clientStackUpgradeCount = Math.max(0, Math.min(PocketConstants.STACK_UPGRADE_MAX_COUNT, value));
                }
            }));
        if (!syncManager.isClient()) {
            RECEIPT_HOSTS.put(syncManager, this);
        }
        syncManager.syncValue(SYNC_ESSENCE, new StringSyncValue(this::composeEssenceBlob, this::applyEssenceBlob));
        syncManager.syncValue(SYNC_BIND_ROWS, new StringSyncValue(this::composeBindRows, this::applyBindRows));
        syncManager.syncValue(SYNC_MODE, new StringSyncValue(this::composeModeState, this::applyModeState));
        syncManager.syncValue(SYNC_REMAIN, new StringSyncValue(this::composeRemain, this::applyRemainState));
        for (int part = 0; part < GHOST_PART_COUNT; part++) {
            final int partIndex = part;
            syncManager.syncValue(
                SYNC_GHOST + "." + partIndex,
                new StringSyncValue(
                    () -> filterSnapshot.part(inventory.filters(), partIndex),
                    blob -> applyGhostPart(partIndex, blob)));
        }

        syncManager
            .syncValue(SYNC_GHOST_FLAGS, new StringSyncValue(this::composeGhostFlags, this::applyGhostFlagsView));
        syncManager.syncValue(SYNC_RECEIPT, new StringSyncValue(this::composeReceipt, this::applyReceipt));
        syncManager.syncValue(SYNC_PROGRESS, new DoubleSyncValue(this::serverDistillProgress, value -> {
            if (syncManager.isClient()) {
                clientDistillProgress = value;
            }
        }));
        syncManager
            .syncValue(SYNC_STATE_LINE, new StringSyncValue(this::distillStateLineText, this::applyDistillStateLine));

        // Requests are events, including repeated clicks with the same payload.
        syncManager.registerSyncedAction(
            SYNC_ACTION,
            false,
            true,
            packet -> { if (packet.readableBytes() == 4) receiveServerAction(packet.readInt()); });

        for (int tank = 0; tank < clientTankAmounts.length; tank++) {
            final int tankIndex = tank;
            syncManager.syncValue(
                SYNC_TANK_TRUTH_PREFIX + tank,
                new LongSyncValue(() -> inventory.tankTruthAt(tankIndex), value -> {
                    if (syncManager.isClient()) {
                        clientTankAmounts[tankIndex] = value;
                    }
                }));
        }

        syncManager.registerSyncedAction(
            SYNC_GHOST_REQUEST,
            false,
            true,
            packet -> receiveGhostRequest(NetworkUtils.readStringSafe(packet)));

        syncManager.syncValue(SYNC_MAGNET, new StringSyncValue(this::composeMagnetBlob, this::applyMagnetBlob));
        syncManager.registerSyncedAction(
            SYNC_MAGNET_REQUEST,
            false,
            true,
            packet -> receiveMagnetRequest(NetworkUtils.readStringSafe(packet)));

        syncManager.registerSyncedAction(
            SYNC_FREQ_REQUEST,
            false,
            true,
            packet -> receiveFreqRequest(NetworkUtils.readStringSafe(packet)));

        syncManager.syncValue("pocket.upgrade.installed", new IntSyncValue(this::liveUpgradeInstalledBits, value -> {
            if (syncManager.isClient()) {
                clientUpgradeInstalledBits = value;
            }
        }));
        syncManager.syncValue(
            "pocket.upgrade.capacity.count",
            new IntSyncValue(() -> PocketUpgrades.capacityUpgradeCount(carrierStackLive()), value -> {
                if (syncManager.isClient()) {
                    clientCapacityUpgradeCount = value;
                }
            }));
        syncManager.syncValue(SYNC_UPGRADE_ACTIVE, new IntSyncValue(this::liveUpgradeActiveBits, value -> {
            if (syncManager.isClient()) {
                clientUpgradeActiveBits = value;
            }
        }));

        syncManager.syncValue(SYNC_MAGE_MODES, new IntSyncValue(this::liveMageModeBits, value -> {
            if (syncManager.isClient()) {
                clientMageModeBits = value;
            }
        }));
    }

    private void receiveServerAction(int packed) {
        if (syncManager.isClient()) {
            return;
        }
        if (player() instanceof EntityPlayerMP sender) {
            ServerTaskScheduler.trySchedulePlayerRequest(sender, () -> onServerAction(packed));
        }
    }

    private void receiveGhostRequest(String request) {
        if (syncManager.isClient()) {
            return;
        }
        if (player() instanceof EntityPlayerMP sender) {
            ServerTaskScheduler.trySchedulePlayerRequest(sender, () -> server.onServerGhostRequest(request));
        }
    }

    private static final int MAGNET_BLOB_HEADER_LENGTH = 3;
    private static final int MAGNET_BLOB_SEPARATOR_INDEX = MAGNET_BLOB_HEADER_LENGTH - 1;

    private static final char MAGNET_BLOB_SEPARATOR = '|';

    private static boolean magnetBlobHeaderOk(String blob) {
        return blob != null && blob.length() >= MAGNET_BLOB_HEADER_LENGTH
            && blob.charAt(MAGNET_BLOB_SEPARATOR_INDEX) == MAGNET_BLOB_SEPARATOR;
    }

    public static String encodeMagnetBlob(PocketMagnetFilter filter) {
        final StringBuilder builder = new StringBuilder(64 + PocketConstants.MAGNET_FILTER_SLOTS * 16);
        builder.append(magnetModeLetter(filter == null ? PocketMagnetFilter.Mode.NONE : filter.mode()));
        builder.append(magnetTargetLetter(filter == null ? PocketMagnetFilter.Target.POCKET : filter.target()));
        builder.append(MAGNET_BLOB_SEPARATOR);
        if (filter != null) {
            boolean first = true;
            for (String key : filter.entryKeys()) {
                if (!first) {
                    builder.append(',');
                }
                builder.append(key);
                first = false;
            }
        }
        return builder.toString();
    }

    public static char magnetModeLetter(PocketMagnetFilter.Mode mode) {
        return mode == PocketMagnetFilter.Mode.WHITELIST ? 'W' : mode == PocketMagnetFilter.Mode.BLACKLIST ? 'B' : 'N';
    }

    public static char magnetTargetLetter(PocketMagnetFilter.Target target) {
        return target == PocketMagnetFilter.Target.PLAYER ? 'P' : 'K';
    }

    public static final class MagnetView {

        public final PocketMagnetFilter.Mode mode;
        public final PocketMagnetFilter.Target target;

        public final String[] keys;
        public final int count;

        public final boolean malformed;

        MagnetView(PocketMagnetFilter.Mode mode, PocketMagnetFilter.Target target, String[] keys, int count,
            boolean malformed) {
            this.mode = mode;
            this.target = target;
            this.keys = keys;
            this.count = count;
            this.malformed = malformed;
        }

        static MagnetView malformed(int cells) {
            return new MagnetView(
                PocketMagnetFilter.Mode.NONE,
                PocketMagnetFilter.Target.POCKET,
                new String[cells],
                0,
                true);
        }
    }

    public static MagnetView decodeMagnetBlob(String blob, int cells) {
        if (!magnetBlobHeaderOk(blob)) {
            return MagnetView.malformed(cells);
        }
        final PocketMagnetFilter.Mode mode = magnetModeOfBlobLetter(blob.charAt(0));
        final PocketMagnetFilter.Target target = magnetTargetOfBlobLetter(blob.charAt(1));
        if (mode == null || target == null) {
            return MagnetView.malformed(cells);
        }
        final String[] keys = new String[cells];
        final String tail = blob.substring(MAGNET_BLOB_HEADER_LENGTH);
        int count = 0;
        if (!tail.isEmpty()) {
            final String[] parts = tail.split(",");
            for (String part : parts) {
                if (PocketMagnetFilter.parseEntry(part) == null) {
                    return MagnetView.malformed(cells);
                }
                if (count < cells) {
                    keys[count] = part;
                }
                count++;
            }
        }
        return new MagnetView(mode, target, keys, count, false);
    }

    public static PocketMagnetFilter.Mode magnetModeOfBlobLetter(char letter) {
        for (final PocketMagnetFilter.Mode mode : PocketMagnetFilter.Mode.values()) {
            if (magnetModeLetter(mode) == letter) {
                return mode;
            }
        }
        return null;
    }

    public static PocketMagnetFilter.Target magnetTargetOfBlobLetter(char letter) {
        for (final PocketMagnetFilter.Target target : PocketMagnetFilter.Target.values()) {
            if (magnetTargetLetter(target) == letter) {
                return target;
            }
        }
        return null;
    }

    private String composeMagnetBlob() {
        if (syncManager.isClient()) {
            return clientMagnetBlob;
        }
        final ItemStack carrier = carrierStackLive();
        if (carrier != magnetSnapshotCarrier || serverMagnetBlob == null) {
            magnetSnapshotCarrier = carrier;
            serverMagnetBlob = encodeMagnetBlob(
                PocketMagnetFilter.readFrom(carrier == null ? null : carrier.getTagCompound()));
        }
        return serverMagnetBlob;
    }

    void invalidateMagnetSnapshot() {
        magnetSnapshotCarrier = null;
        serverMagnetBlob = null;
    }

    private void applyMagnetBlob(String blob) {
        if (!syncManager.isClient()) {
            return;
        }
        final MagnetView view = decodeMagnetBlob(blob, clientMagnetKeys.length);
        if (view.malformed) {
            GTInterestingThing.LOG.debug("[pocket] 磁力名单同步串不认识，保留上一份镜像：{}", blob);
            return;
        }
        clientMagnetBlob = blob == null ? "" : blob;
        clientMagnetMode = view.mode;
        clientMagnetTarget = view.target;
        clientMagnetCount = view.count;
        System.arraycopy(view.keys, 0, clientMagnetKeys, 0, clientMagnetKeys.length);
        applyMagnetCells();
    }

    private void seedMagnetTracks() {
        final ItemStack pocket = runtime.knownCarrier();
        final PocketMagnetFilter seeded = PocketMagnetFilter.readFrom(pocket == null ? null : pocket.getTagCompound());
        final String blob = encodeMagnetBlob(seeded);
        serverMagnetBlob = blob;
        magnetSnapshotCarrier = pocket;
        final MagnetView view = decodeMagnetBlob(blob, clientMagnetKeys.length);
        clientMagnetBlob = blob;
        clientMagnetMode = view.mode;
        clientMagnetTarget = view.target;
        clientMagnetCount = Math.min(view.count, clientMagnetKeys.length);
        System.arraycopy(view.keys, 0, clientMagnetKeys, 0, clientMagnetKeys.length);
    }

    void applyMagnetCells() {
        for (int index = 0; index < magnetCells.length; index++) {
            final NekoMagnetGhostCell widget = magnetCells[index];
            if (widget != null) {
                widget.setEntryKey(clientMagnetKeys[index]);
            }
        }
    }

    void trackMagnetCell(int index, NekoMagnetGhostCell widget) {
        if (index >= 0 && index < magnetCells.length) {
            magnetCells[index] = widget;
        }
    }

    String magnetEntryKeyAt(int index) {
        if (index < 0 || index >= clientMagnetKeys.length) {
            return null;
        }
        if (syncManager.isClient()) {
            return clientMagnetKeys[index];
        }
        final java.util.List<String> keys = magnetFilterNow().entryKeys();
        return index < keys.size() ? keys.get(index) : null;
    }

    PocketMagnetFilter.Mode magnetMode() {
        return syncManager.isClient() ? clientMagnetMode : magnetFilterNow().mode();
    }

    PocketMagnetFilter.Target magnetTarget() {
        return syncManager.isClient() ? clientMagnetTarget : magnetFilterNow().target();
    }

    int magnetEntryCount() {
        return syncManager.isClient() ? clientMagnetCount : magnetFilterNow().size();
    }

    private PocketMagnetFilter magnetFilterNow() {
        final ItemStack carrier = carrierStackLive();
        return PocketMagnetFilter.readFrom(carrier == null ? null : carrier.getTagCompound());
    }

    ItemStack magnetCursorStack() {
        return syncManager.getCursorItem();
    }

    boolean magnetEditable() {
        return upgradeSwitchState(PocketUpgradeType.MAGNET) != PocketConfigPanel.SwitchState.ABSENT;
    }

    boolean requestMagnetModeCycle() {
        return sendAction(ACTION_MAGNET_MODE_CYCLE, 0);
    }

    boolean requestMagnetTargetCycle() {
        return sendAction(ACTION_MAGNET_TARGET_CYCLE, 0);
    }

    boolean requestMagnetClear() {
        return sendAction(ACTION_MAGNET_CLEAR, 0);
    }

    boolean requestMagnetEntryRemoveAt(int index) {
        return index >= 0 && index < PocketConstants.MAGNET_FILTER_SLOTS && sendAction(ACTION_MAGNET_REMOVE_AT, index);
    }

    boolean requestMagnetEntryAdd(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        final String request = magnetAddRequest(key);
        if (syncManager.isClient()) {
            syncManager.callSyncedAction(SYNC_MAGNET_REQUEST, packet -> NetworkUtils.writeStringSafe(packet, request));
        } else {
            server.onServerMagnetRequest(request);
        }
        return true;
    }

    public static String magnetAddRequest(String key) {
        return MAGNET_REQUEST_ADD + '|' + key;
    }

    private static final String MAGNET_REQUEST_ADD = "ADD";

    public static String magnetAddKeyOf(String request) {
        if (request == null) {
            return "";
        }
        final int bar = request.indexOf('|');
        if (bar <= 0 || !request.substring(0, bar)
            .equals(MAGNET_REQUEST_ADD)) {
            return "";
        }
        final String key = request.substring(bar + 1);
        return PocketMagnetFilter.parseEntry(key) == null ? "" : key;
    }

    private void receiveMagnetRequest(String request) {
        if (syncManager.isClient()) {
            return;
        }
        if (player() instanceof EntityPlayerMP sender) {
            ServerTaskScheduler.trySchedulePlayerRequest(sender, () -> server.onServerMagnetRequest(request));
        }
    }

    private void receiveFreqRequest(String request) {
        if (syncManager.isClient()) {
            return;
        }
        if (player() instanceof EntityPlayerMP sender) {
            ServerTaskScheduler.trySchedulePlayerRequest(sender, () -> server.onServerFreqRequest(request));
        }
    }

    private static final String FREQ_REQUEST_SET = "FREQ";

    public static String freqSecondsRequest(int seconds) {
        if (PocketConstants.channelFreqSecondsClamp(seconds) != seconds) {
            return "";
        }
        return FREQ_REQUEST_SET + '|' + seconds;
    }

    public static int freqSecondsOf(String request) {
        if (request == null) {
            return -1;
        }
        final int bar = request.indexOf('|');
        if (bar <= 0 || !request.substring(0, bar)
            .equals(FREQ_REQUEST_SET)) {
            return -1;
        }
        final int seconds = PocketConfigPanel.parseFreqSecondsInput(request.substring(bar + 1));
        return seconds > 0 ? seconds : -1;
    }

    PocketInventory inventory() {
        return inventory;
    }

    PocketSlots slots() {
        return slots;
    }

    PanelSyncManager syncManager() {
        return syncManager;
    }

    public EntityPlayer player() {
        return data.getPlayer();
    }

    ItemStack pocketStack() {
        return runtime.knownCarrier();
    }

    ItemStack carrierStackLive() {
        return runtime.carrierStack();
    }

    boolean channelPersistActive() {
        return PocketUpgradeSwitches.isActive(carrierStackLive(), PocketUpgradeType.CHANNEL_PERSIST)
            && ItemNekoDimensionPocket.isChannelWorkLive(carrierStackLive());
    }

    private int liveUpgradeInstalledBits() {
        ItemStack carrier = carrierStackLive();
        return PocketUpgrades.installedMask(carrier == null ? null : carrier.getTagCompound());
    }

    public boolean upgradeInstalledNow(PocketUpgradeType type) {
        return syncManager.isClient() ? (clientUpgradeInstalledBits & (1 << type.ordinal())) != 0
            : PocketUpgrades.hasUpgrade(carrierStackLive(), type);
    }

    public PocketConfigPanel.SwitchState upgradeSwitchStateNow(PocketUpgradeType type) {
        if (!upgradeInstalledNow(type)) {
            return PocketConfigPanel.SwitchState.ABSENT;
        }
        final boolean active = syncManager.isClient() ? clientUpgradeActive(type)
            : PocketUpgradeSwitches.isActive(carrierStackLive(), type);
        return active ? PocketConfigPanel.SwitchState.ON : PocketConfigPanel.SwitchState.OFF;
    }

    public int installedCapacityUpgradeCount() {
        return syncManager.isClient() ? clientCapacityUpgradeCount
            : PocketUpgrades.capacityUpgradeCount(carrierStackLive());
    }

    public int capacityUpgradeCountNow() {
        return capacityUpgradeActiveNow() ? installedCapacityUpgradeCount() : 0;
    }

    boolean capacityUpgradeActiveNow() {
        return syncManager.isClient() ? clientUpgradeActive(PocketUpgradeType.CAPACITY)
            : PocketUpgradeSwitches.isActive(carrierStackLive(), PocketUpgradeType.CAPACITY);
    }

    int liveUpgradeActiveBits() {
        ItemStack carrier = carrierStackLive();
        return PocketUpgradeSwitches.activeMask(carrier == null ? null : carrier.getTagCompound());
    }

    boolean clientUpgradeActive(PocketUpgradeType type) {
        return (clientUpgradeActiveBits & (1 << type.ordinal())) != 0;
    }

    int liveMageModeBits() {
        final ItemStack carrier = carrierStackLive();
        if (carrier == null) {
            return 0;
        }
        return PocketElementStore.attach(carrier.getTagCompound())
            .modeMask();
    }

    boolean mageModeOnNow(int row) {
        final int bit = PocketConfigPanel.modeBit(row);
        if (bit == 0) {
            return false;
        }
        final int mask = syncManager.isClient() ? clientMageModeBits : liveMageModeBits();
        return (mask & bit) != 0;
    }

    boolean mageMasterActiveNow() {
        if (syncManager.isClient()) {
            return clientUpgradeActive(PocketUpgradeType.MAGE);
        }
        return PocketUpgradeSwitches.isActive(carrierStackLive(), PocketUpgradeType.MAGE);
    }

    long fluidTankCapacityNow() {
        return PocketConstants.fluidTankCapacityMl(capacityUpgradeCountNow());
    }

    PocketConfigPanel.SwitchState upgradeSwitchState(PocketUpgradeType type) {
        return upgradeSwitchStateNow(type);
    }

    long tankAmountTruth(int tank) {
        if (tank < 0 || tank >= clientTankAmounts.length) {
            return 0L;
        }
        return syncManager.isClient() ? clientTankAmounts[tank] : inventory.tankTruthAt(tank);
    }

    void inspectTank(int tank) {
        readoutTank = tank;
    }

    long inspectedTankAmount() {
        return tankAmountTruth(readoutTank);
    }

    String inspectedTankLabel() {
        return tankOwnLabelText(readoutTank);
    }

    boolean essenceAvailable() {
        return TaumCompat.isAvailable();
    }

    PocketEssenceStore essenceStore() {
        return inventory.essence();
    }

    String[] essenceOrder() {
        return TaumCompat.aspectOrder();
    }

    boolean requestChannel(ChannelRequest request) {
        return sendAction(request == ChannelRequest.BURST ? ACTION_CHANNEL_BURST : ACTION_CHANNEL_SHORT, 0);
    }

    public enum ChannelRequest {
        BURST,

        SHORT
    }

    boolean requestBind() {
        return sendAction(ACTION_BIND, 0);
    }

    boolean requestUnbindLast() {
        return sendAction(ACTION_UNBIND_LAST, 0);
    }

    boolean requestUnbindAll() {
        return sendAction(ACTION_UNBIND_ALL, 0);
    }

    boolean requestEssenceOut(int cell, String tag, boolean shift) {
        return sendAction(ACTION_ESSENCE_OUT, shift ? cell + PocketConstants.ESSENCE_OUT_SHIFT_FLAG : cell);
    }

    boolean dispatchEssenceCellPress(int cell) {
        return dispatchEssenceCellPress(cell, false);
    }

    boolean dispatchEssenceCellPress(int cell, boolean declared) {
        final ItemStack carried = syncManager.getCursorItem();
        if (carried == null || carried.stackSize <= 0) {
            return false;
        }

        final boolean shift = Interactable.hasShiftDown();
        final String branch;
        final boolean handled;
        if (PocketEssenceIntake.isEmptyPhialCarrier(carried, EssenceGate.TAUM)) {
            if (declared) {
                return false;
            }
            branch = "out-to-phial";
            handled = requestEssenceOutToPhial(cell, shift);
        } else {
            branch = PocketEssenceIntake.carriesEssence(carried, EssenceGate.TAUM) ? "intake" : "intake-empty-content";
            handled = requestEssenceIntake(cell);
        }
        logOnce(
            "L1-cell-press:" + branch,
            "[PocketR89] L1 源质格左键分流：格 {}（tag={}）游标 {}x{} meta={} shift={} ⇒ {} 支（本分支首例升 INFO，后续 debug）",
            cell,
            essenceTagAtCell(cell),
            carried.stackSize,
            carried.getUnlocalizedName(),
            carried.getItemDamage(),
            Boolean.valueOf(shift),
            branch);
        GTInterestingThing.LOG.debug(
            "[PocketR89] L1 源质格左键分流：格 {}（tag={}）游标 {}x{} meta={} shift={} ⇒ {}",
            cell,
            essenceTagAtCell(cell),
            carried.stackSize,
            carried.getUnlocalizedName(),
            carried.getItemDamage(),
            Boolean.valueOf(shift),
            branch);
        return handled;
    }

    boolean requestEssenceOutToPhial(int cell, boolean shift) {
        return sendAction(ACTION_ESSENCE_OUT_TO_PHIAL, shift ? cell + PocketConstants.ESSENCE_OUT_SHIFT_FLAG : cell);
    }

    boolean requestEssenceIntake(int cell) {
        final ItemStack carried = syncManager.getCursorItem();

        GTInterestingThing.LOG.debug(
            "[PocketR89] L2 入槽预筛：格 {} 游标 {} meta={} 档位={} 内容非空={} ⇒ 发码={}",
            cell,
            carried == null ? "空" : carried.getUnlocalizedName() + "x" + carried.stackSize,
            carried == null ? -1 : carried.getItemDamage(),
            carried == null ? TaumDistillRules.CAPACITY_NOT_A_CONTAINER : EssenceGate.TAUM.capacityOf(carried),
            PocketEssenceIntake.carriesEssence(carried, EssenceGate.TAUM),
            carried != null && carried.stackSize > 0
                && PocketEssenceIntake.isAcceptedCarrierCapacity(EssenceGate.TAUM.capacityOf(carried)));
        return carried != null && carried.stackSize > 0
            && PocketEssenceIntake.isAcceptedCarrierCapacity(EssenceGate.TAUM.capacityOf(carried))
            && sendAction(ACTION_ESSENCE_INTAKE, cell);
    }

    boolean requestUpgradeSwitch(PocketUpgradeType type, boolean wantOff) {
        final int arg = PocketConfigPanel.encode(type, wantOff);
        return arg >= 0 && sendAction(ACTION_UPGRADE_SWITCH, arg);
    }

    boolean requestUpgradeMode(int row, boolean wantOn) {
        final int arg = PocketConfigPanel.encodeMode(row, wantOn);
        return arg >= 0 && sendAction(ACTION_UPGRADE_MODE, arg);
    }

    boolean requestChannelFreqSeconds(int seconds) {
        return sendFreqRequest(freqSecondsRequest(seconds));
    }

    private boolean sendFreqRequest(String request) {
        if (syncManager.isClient()) {
            syncManager.callSyncedAction(SYNC_FREQ_REQUEST, packet -> NetworkUtils.writeStringSafe(packet, request));
        } else {
            server.onServerFreqRequest(request);
        }
        return true;
    }

    private boolean sendAction(int code, int arg) {
        if (syncManager.isClient()) {
            syncManager.callSyncedAction(SYNC_ACTION, packet -> packet.writeInt(code * ACTION_ARG_BASE + arg));
        } else {
            onServerAction(code * ACTION_ARG_BASE + arg);
        }
        return true;
    }

    boolean openUpgradeConfig(int index, IWidget anchor) {
        if (!upgradeCellFilled(index)) {
            return false;
        }
        final ModularPanel host = anchor == null ? null : anchor.getPanel();
        if (host == null || index < 0 || index >= configPanels.length) {
            return false;
        }
        final PocketUpgradeType type = PocketUpgradeType.values()[index];
        if (configPanels[index] == null || configPanelHosts[index] != host) {
            configPanels[index] = IPanelHandler
                .simple(host, (parent, player) -> PocketConfigPanel.build(this, type), true);
            configPanelHosts[index] = host;
        }

        for (int i = 0; i < configPanels.length; i++) {
            if (i != index && configPanels[i] != null && configPanels[i].isPanelOpen()) {
                configPanels[i].closePanel();
            }
        }
        configPanels[index].openPanel();
        return true;
    }

    boolean closeUpgradeConfig() {
        for (final IPanelHandler handler : configPanels) {
            if (handler != null) {
                handler.closePanel();
            }
        }
        return true;
    }

    boolean upgradeCellFilled(int index) {
        return inventory.upgradeGroup()
            .getStackInSlot(index) != null;
    }

    private void onServerAction(int packed) {
        if (syncManager.isClient()) {
            return;
        }
        final int code = packed / ACTION_ARG_BASE;
        final int arg = packed % ACTION_ARG_BASE;
        switch (code) {
            case ACTION_CHANNEL_BURST:
                server.performChannelRequest(PocketChannelState.Mode.BURST);
                break;
            case ACTION_CHANNEL_SHORT:
                server.performChannelRequest(PocketChannelState.Mode.SHORT);
                break;
            case ACTION_BIND:
                server.performBind();
                break;
            case ACTION_UNBIND_LAST:
                server.performUnbindLast();
                break;
            case ACTION_UNBIND_ALL:
                server.performUnbindAll();
                break;
            case ACTION_ESSENCE_OUT:
                server.performEssenceOut(arg);
                break;
            case ACTION_ESSENCE_INTAKE:

                server.performEssenceIntake(arg);
                break;
            case ACTION_ESSENCE_OUT_TO_PHIAL:
                performEssenceOutToPhial(arg);
                break;
            case ACTION_UPGRADE_SWITCH:

                server.performUpgradeSwitchToggle(arg);
                break;
            case ACTION_UPGRADE_MODE:

                server.performUpgradeModeToggle(arg);
                break;
            case ACTION_MAGNET_MODE_CYCLE:

                server.performMagnetModeCycle();
                break;
            case ACTION_MAGNET_TARGET_CYCLE:
                server.performMagnetTargetCycle();
                break;
            case ACTION_MAGNET_CLEAR:
                server.performMagnetClearEntries();
                break;
            case ACTION_MAGNET_REMOVE_AT:

                server.performMagnetEntryRemoveAt(arg);
                break;
            default:
                break;
        }
    }

    void giveToPlayer(ItemStack stack) {
        final EntityPlayer target = player();
        if (target == null || stack == null || stack.stackSize <= 0) {
            return;
        }
        final int natural = Math.max(1, stack.getMaxStackSize());

        while (stack.stackSize > natural) {
            PocketItemExit.giveOrDrop(target, stack.splitStack(natural));
        }
        if (stack.stackSize > 0) {
            PocketItemExit.giveOrDrop(target, stack);
        }
    }

    public static String receiptOfReport(PocketChannelRunner.Report report) {
        if (report.transferred <= 0) {
            if (report.lost > 0) {
                return "gtit.pocket.receipt.unrecognised";
            }
            if (report.targetFull > 0) {
                return "gtit.pocket.receipt.target_full";
            }
            if (report.noChannel > 0) {
                return "gtit.pocket.receipt.no_channel";
            }
            if (report.filterRejected > 0) {
                return "gtit.pocket.receipt.partition_denied";
            }
            if (report.full > 0) {
                return "gtit.pocket.receipt.cell_full";
            }
            return "gtit.pocket.receipt.nothing_to_do";
        }
        return report.failures() > 0 ? "gtit.pocket.receipt.partial" : "gtit.pocket.receipt.ok";
    }

    void performEssenceOutToPhial(int packedArg) {
        server.performEssenceOutToPhial(packedArg);
    }

    void trackItemSlot(int index, NekoFilterSlot widget) {
        if (index >= 0 && index < itemSlots.length) {
            itemSlots[index] = widget;
        }
    }

    void trackFluidSlot(int index, NekoPocketFluidSlot widget) {
        if (index >= 0 && index < fluidSlots.length) {
            fluidSlots[index] = widget;
        }
    }

    void trackEssenceCell(int index, NekoEssenceGhostCell widget) {
        if (index >= 0 && index < essenceCells.length) {
            essenceCells[index] = widget;
        }
    }

    boolean sendGhostRequest(String request) {
        if (syncManager.isClient()) {
            syncManager.callSyncedAction(SYNC_GHOST_REQUEST, packet -> NetworkUtils.writeStringSafe(packet, request));
        } else {
            server.onServerGhostRequest(request);
        }
        return true;
    }

    private void applyGhostView(String blob) {
        if (!syncManager.isClient()) {
            return;
        }
        final PocketFilterConfig parsed = parseGhostBlob(blob);

        ghostSyncedCount = parsed.size();

        PocketGhostRequest.applyFlagsBlob(PocketGhostRequest.flagsBlobOf(clientGhostFlags), parsed);
        inventory.replaceFilters(parsed);
        applyGhosts();
    }

    int ghostNotSyncedCount() {
        return Math.max(0, filterCount - ghostSyncedCount);
    }

    public static PocketFilterConfig parseGhostBlob(String blob) {
        final PocketFilterConfig parsed = new PocketFilterConfig();
        if (blob == null || blob.isEmpty()) {
            return parsed;
        }
        for (String record : blob.split(";")) {
            final String[] parts = record.split("\\|", 4);
            if (parts.length < 3) {
                continue;
            }
            final PocketFilterConfig.Kind kind;
            final int slotIndex;
            try {
                kind = PocketFilterConfig.Kind.valueOf(parts[0]);
                slotIndex = Integer.parseInt(parts[1]);
            } catch (RuntimeException ignored) {
                continue;
            }
            final PocketFilterConfig.Filter payload = PocketFilterConfig.parseKey(parts[2]);
            if (payload == null || payload.kind() != kind) {
                continue;
            }

            int cap = PocketConstants.FILTER_CAP_UNSET;
            if (parts.length > 3 && !parts[3].isEmpty()) {
                try {
                    cap = Integer.parseInt(parts[3]);
                } catch (RuntimeException ignored) {
                    cap = PocketConstants.FILTER_CAP_UNSET;
                }
            }

            parsed.add(slotIndex, PocketGhostRequest.rebuildAt(kind, slotIndex, payload, cap));
        }
        return parsed;
    }

    void applyGhosts() {
        applyItemGhosts();
        applyFluidGhosts();
        applyEssenceGhosts();
    }

    private void applyItemGhosts() {
        for (int index = 0; index < itemSlots.length; index++) {
            final NekoFilterSlot widget = itemSlots[index];
            if (widget == null) {
                continue;
            }
            final PocketFilterConfig.Filter declared = inventory.filters()
                .at(PocketFilterConfig.Kind.ITEM, index);
            final ItemStack sample = declared == null ? null
                : PocketAeChannelOps.stackFromContentKey(declared.key(), 1);

            widget.setDeclaredCap(declared == null ? PocketConstants.FILTER_CAP_UNSET : declared.cap());

            widget.setGhostAttr(ghostAttrAt(PocketFilterConfig.Kind.ITEM, index));
            widget.setUploadBlocked(ghostUploadBlockedAt(PocketFilterConfig.Kind.ITEM, index));

            if (widget.isGhost() == (declared != null) && sameSample(widget.ghostSample(), sample)) {
                continue;
            }
            widget.setGhost(declared != null, sample);
        }
    }

    private void applyFluidGhosts() {
        for (int index = 0; index < fluidSlots.length; index++) {
            final NekoPocketFluidSlot widget = fluidSlots[index];
            if (widget == null) {
                continue;
            }
            final PocketFilterConfig.Filter declared = inventory.filters()
                .at(PocketFilterConfig.Kind.FLUID, index);
            widget.setDeclaredCap(declared == null ? PocketConstants.FILTER_CAP_UNSET : declared.cap());

            widget.setGhostAttr(ghostAttrAt(PocketFilterConfig.Kind.FLUID, index));
            widget.setUploadBlocked(ghostUploadBlockedAt(PocketFilterConfig.Kind.FLUID, index));
            widget.setGhost(
                declared instanceof PocketFilterConfig.FluidFilter,
                declared instanceof PocketFilterConfig.FluidFilter fluid ? fluid.fluidName : "");
        }
    }

    private void applyEssenceGhosts() {
        for (int index = 0; index < essenceCells.length; index++) {
            final PocketFilterConfig.Filter declared = inventory.filters()
                .at(PocketFilterConfig.Kind.ESSENCE, index);
            final NekoEssenceGhostCell cell = essenceCells[index];
            if (cell == null) {
                continue;
            }

            cell.setDeclaredCap(declared == null ? PocketConstants.FILTER_CAP_UNSET : declared.cap());

            cell.setGhostAttr(ghostAttrAt(PocketFilterConfig.Kind.ESSENCE, index));
            cell.setUploadBlocked(ghostUploadBlockedAt(PocketFilterConfig.Kind.ESSENCE, index));
            cell.setGhost(declared != null, declared instanceof PocketFilterConfig.EssenceFilter e ? e.tag : null);
        }
    }

    private static boolean sameSample(ItemStack left, ItemStack right) {
        if (left == null || right == null) {
            return left == right;
        }
        return left.isItemEqual(right) && ItemStack.areItemStackTagsEqual(left, right);
    }

    private static final java.util.Set<String> LOG_ONCE = java.util.Collections
        .newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    static void logOnce(String key, String pattern, Object... args) {
        if (LOG_ONCE.add(key)) {
            GTInterestingThing.LOG.info(pattern, args);
        }
    }

    void putReceipt(String key, int moved) {
        putReceipt(key, moved, 0);
    }

    void putReceipt(String key, int moved, int refused) {
        if (syncManager.isClient()) {
            return;
        }
        receiptKey = key;
        receiptMoved = moved;
        receiptRefused = refused;
    }

    private String composeReceipt() {
        return receiptKey == null ? ""
            : receiptKey + PocketConstants.GHOST_REQUEST_SEPARATOR
                + receiptMoved
                + PocketConstants.GHOST_REQUEST_SEPARATOR
                + receiptRefused;
    }

    private void applyReceipt(String text) {
        if (!syncManager.isClient() || text == null) {
            return;
        }
        if (text.isEmpty()) {
            receiptKey = null;
            receiptMoved = 0;
            receiptRefused = 0;
            return;
        }
        final String[] parts = text.split("\\|", 3);
        receiptKey = parts[0];
        receiptMoved = parts.length > 1 ? parseIntOrZero(parts[1]) : 0;
        receiptRefused = parts.length > 2 ? parseIntOrZero(parts[2]) : 0;
    }

    private static int parseIntOrZero(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    String receiptText() {
        if (receiptKey == null) {
            return "";
        }
        final String translated = StatCollector.translateToLocal(receiptKey);
        return translated.contains("%d") ? String.format(translated, receiptMoved, receiptRefused) : translated;
    }

    private final PocketFilterSnapshot filterSnapshot = new PocketFilterSnapshot();

    private String composeGhostBlob() {
        final String[] parts = new String[GHOST_PART_COUNT];
        for (int part = 0; part < parts.length; part++) {
            parts[part] = ghostBlobPartOf(inventory.filters(), part);
        }
        return joinGhostParts(parts);
    }

    public static String ghostBlobPartOf(PocketFilterConfig filters, int part) {
        if (filters == null || part < 0 || part >= GHOST_PART_COUNT) {
            return "";
        }
        final PocketFilterConfig selected = new PocketFilterConfig();
        for (PocketFilterConfig.Filter filter : filters.filters()) {
            int globalIndex = filter.slotIndex();
            if (filter.kind() == PocketFilterConfig.Kind.FLUID) {
                globalIndex += PocketConstants.GHOST_ITEM_SLOT_LIMIT;
            } else if (filter.kind() == PocketFilterConfig.Kind.ESSENCE) {
                globalIndex += PocketConstants.GHOST_ITEM_SLOT_LIMIT + PocketConstants.GHOST_FLUID_SLOT_LIMIT;
            }
            if (globalIndex / GHOST_SLOTS_PER_PART == part) {
                selected.add(filter.slotIndex(), filter);
            }
        }
        return ghostBlobOf(selected);
    }

    public static String joinGhostParts(String[] parts) {
        final StringBuilder joined = new StringBuilder();
        for (String part : parts) {
            if (part != null && !part.isEmpty()) {
                if (joined.length() > 0) {
                    joined.append(';');
                }
                joined.append(part);
            }
        }
        return joined.toString();
    }

    private void applyGhostPart(int part, String blob) {
        if (syncManager.isClient()) {
            clientGhostParts[part] = blob == null ? "" : blob;
            applyGhostBlob(joinGhostParts(clientGhostParts));
        }
    }

    public static String ghostBlobOf(PocketFilterConfig filters) {
        return ghostBlobOf(filters, PocketConstants.GHOST_BLOB_MAX_CHARS);
    }

    public static String ghostBlobOf(PocketFilterConfig filters, int maxChars) {
        final StringBuilder builder = new StringBuilder();
        if (filters == null || maxChars <= 0) {
            return builder.toString();
        }
        for (PocketFilterConfig.Filter filter : filters.filters()) {
            final int recordStart = builder.length();
            if (recordStart > 0) {
                builder.append(';');
            }
            builder.append(filter.kind())
                .append(PocketConstants.GHOST_REQUEST_SEPARATOR)
                .append(filter.slotIndex())
                .append(PocketConstants.GHOST_REQUEST_SEPARATOR)
                .append(filter.key())
                .append(PocketConstants.GHOST_REQUEST_SEPARATOR)
                .append(filter.cap());
            if (builder.length() > maxChars) {
                builder.setLength(recordStart);
                break;
            }
        }
        return builder.toString();
    }

    private void applyGhostBlob(String blob) {
        if (!syncManager.isClient() || blob == null || blob.equals(ghostBlob)) {
            return;
        }
        ghostBlob = blob;
        applyGhostView(blob);
    }

    private String composeGhostFlags() {
        return filterSnapshot.flags(inventory.filters());
    }

    private void applyGhostFlagsView(String blob) {
        if (!syncManager.isClient() || blob == null || blob.equals(ghostFlagsBlob)) {
            return;
        }
        ghostFlagsBlob = blob;
        PocketGhostRequest.applyFlagsBlob(blob, clientGhostFlags);

        PocketGhostRequest.applyFlagsBlob(PocketGhostRequest.flagsBlobOf(clientGhostFlags), inventory.filters());
        applyGhosts();
    }

    int ghostAttrAt(PocketFilterConfig.Kind kind, int slotIndex) {
        return (syncManager.isClient() ? clientGhostFlags : inventory.filters()).attrAt(kind, slotIndex);
    }

    boolean ghostUploadBlockedAt(PocketFilterConfig.Kind kind, int slotIndex) {
        return (syncManager.isClient() ? clientGhostFlags : inventory.filters()).uploadBlockedAt(kind, slotIndex);
    }

    public static String encodeEssenceBlob(int[] pointsByCell, String[] tagsByCell, int unplaced) {
        final StringBuilder builder = new StringBuilder();
        final int cells = pointsByCell == null ? 0 : pointsByCell.length;
        for (int cell = 0; cell < cells; cell++) {
            if (cell > 0) {
                builder.append(BLOB_CELL_SEPARATOR);
            }
            builder.append(pointsByCell[cell]);
        }
        builder.append(BLOB_SECTION_SEPARATOR);
        final int tagCount = tagsByCell == null ? 0 : tagsByCell.length;
        for (int cell = 0; cell < tagCount; cell++) {
            if (cell > 0) {
                builder.append(BLOB_CELL_SEPARATOR);
            }
            builder.append(tagsByCell[cell] == null ? "" : tagsByCell[cell]);
        }
        builder.append(BLOB_SECTION_SEPARATOR)
            .append(unplaced);
        return builder.toString();
    }

    public static EssenceView decodeEssenceBlob(String blob, int cells) {
        final EssenceView view = new EssenceView(cells);
        if (blob == null || blob.isEmpty()) {
            return view;
        }
        final String[] sections = blob.split(String.valueOf(BLOB_SECTION_SEPARATOR), -1);
        final String[] points = sections.length > 0 ? sections[0].split(BLOB_CELL_SEPARATOR_REGEX, -1) : new String[0];
        final String[] tags = sections.length > 1 ? sections[1].split(BLOB_CELL_SEPARATOR_REGEX, -1) : new String[0];
        for (int cell = 0; cell < cells; cell++) {
            if (cell < points.length) {
                try {
                    view.points[cell] = Integer.parseInt(points[cell]);
                } catch (NumberFormatException ignored) {
                    view.points[cell] = 0;
                }
            }
            if (cell < tags.length && !tags[cell].isEmpty()) {
                view.tags[cell] = tags[cell];
            }
        }
        if (sections.length > 2) {
            try {
                view.unplaced = Integer.parseInt(sections[2]);
            } catch (NumberFormatException ignored) {
                view.unplaced = 0;
            }
        }
        return view;
    }

    public static final class EssenceView {

        public final int[] points;

        public final String[] tags;

        public int unplaced;

        EssenceView(int cells) {
            this.points = new int[cells];
            this.tags = new String[cells];
        }
    }

    private String composeEssenceBlob() {
        if (syncManager.isClient()) {
            return cachedEssenceBlob;
        }
        final PocketEssenceStore store = inventory.essence();
        final long version = store.contentVersion();
        if (store == cachedEssenceStore && version == cachedEssenceVersion) {
            return cachedEssenceBlob;
        }
        final int[] points = new int[essenceCache.length];
        final String[] tags = new String[essenceCache.length];
        for (int cell = 0; cell < essenceCache.length; cell++) {
            final String tag = store.tagAtCell(cell);
            tags[cell] = tag;
            points[cell] = tag == null ? 0 : store.get(tag);
        }
        cachedEssenceBlob = encodeEssenceBlob(points, tags, store.unplacedTagCount());
        cachedEssenceStore = store;
        cachedEssenceVersion = version;
        return cachedEssenceBlob;
    }

    private String cachedEssenceBlob = "";

    private PocketEssenceStore cachedEssenceStore;

    private long cachedEssenceVersion = Long.MIN_VALUE;

    private void applyEssenceBlob(String blob) {
        if (!syncManager.isClient() || blob == null) {
            return;
        }
        final EssenceView view = decodeEssenceBlob(blob, essenceCache.length);
        System.arraycopy(view.points, 0, essenceCache, 0, essenceCache.length);
        System.arraycopy(view.tags, 0, essenceCellTags, 0, essenceCellTags.length);
        essenceUnplaced = view.unplaced;

        for (int cell = 0; cell < essenceCells.length; cell++) {
            final NekoEssenceGhostCell widget = essenceCells[cell];
            if (widget != null) {
                widget.setCellContent(essenceCellTags[cell], essenceCache[cell]);
            }
        }
    }

    private String composeBindRows() {
        if (syncManager.isClient()) {
            return bindRowsBlob;
        }
        final PocketCellBindings bindings = inventory.bindings();
        final StringBuilder builder = new StringBuilder();
        for (PocketCellBindings.Entry entry : bindings.entries()) {
            if (builder.length() > 0) {
                builder.append(';');
            }
            builder.append(entry.id)
                .append('|');
            final PocketCellProbe.Located located = PocketCellProbe.INSTANCE.locationOf(entry.id);
            if (located == null) {
                builder.append(entry.located() ? 'S' : 'N')
                    .append('|')
                    .append(PocketConstants.UNLOCATED)
                    .append('|')
                    .append(PocketConstants.UNLOCATED)
                    .append('|')
                    .append(PocketConstants.UNLOCATED)
                    .append('|')
                    .append(PocketConstants.UNLOCATED)
                    .append('|')
                    .append(PocketConstants.UNLOCATED);
                continue;
            }
            builder.append('L')
                .append('|')
                .append(located.dim)
                .append('|')
                .append(located.x)
                .append('|')
                .append(located.y)
                .append('|')
                .append(located.z)
                .append('|')
                .append(located.slot);
        }
        return builder.toString();
    }

    private void applyBindRows(String blob) {
        if (syncManager.isClient()) {
            bindRowsBlob = blob == null ? "" : blob;
            displayedCells = NekoPocketBottomBand.Row.parse(bindRowsBlob);
        }
    }

    private String composeModeState() {
        if (syncManager.isClient()) {
            return (pullMode ? 'P' : 'p') + "|" + filterCount;
        }
        final UUID uuid = playerId();
        final PocketChannelState state = uuid == null ? null : PocketChannelManager.INSTANCE.peek(uuid);
        final boolean running = state != null && !state.idle();
        final int filters = inventory.filters()
            .size();
        if (running) {
            return (state.pullMode() ? 'P' : 'p') + "|" + filters;
        }
        return (filters > 0 ? 'P' : 'p') + "|" + filters;
    }

    private void applyModeState(String text) {
        if (!syncManager.isClient() || text == null || text.length() < 2) {
            return;
        }
        pullMode = text.charAt(0) == 'P';
        try {
            filterCount = Integer.parseInt(text.substring(2));
        } catch (NumberFormatException ignored) {
            filterCount = 0;
        }
    }

    private String composeRemain() {
        if (syncManager.isClient()) {
            return instantRemainSeconds + "|" + timedRemainSeconds;
        }
        final ItemStack pocket = runtime.knownCarrier();
        final NBTTagCompound root = pocket == null ? null : pocket.getTagCompound();
        final long nowMs = System.currentTimeMillis();
        final UUID uuid = playerId();
        final PocketChannelState state = uuid == null ? null : PocketChannelManager.INSTANCE.peek(uuid);
        final long instant = PocketChannelState.burstCooldownRemaining(
            PocketChannelState.readDeviceLastBurstAtMs(root),
            state == null ? 0L : state.lastBurstAtMs(),
            nowMs,
            PocketConstants.BURST_COOLDOWN_SECONDS);
        final int workTicks = root == null ? 0 : root.getInteger(PocketConstants.UI_WORK_TICKS);
        return instant + "|" + PocketConstants.ticksToSecondsCeil(workTicks);
    }

    private void applyRemainState(String text) {
        if (!syncManager.isClient() || text == null) {
            return;
        }
        final int split = text.indexOf('|');
        if (split < 0) {
            instantRemainSeconds = 0;
            timedRemainSeconds = 0;
            return;
        }
        try {
            instantRemainSeconds = Integer.parseInt(text.substring(0, split));
            timedRemainSeconds = Integer.parseInt(text.substring(split + 1));
        } catch (NumberFormatException ignored) {
            instantRemainSeconds = 0;
            timedRemainSeconds = 0;
        }
    }

    private double serverDistillProgress() {
        if (syncManager.isClient()) {
            return clientDistillProgress;
        }
        return PocketDistillDriver.progressOf(playerId());
    }

    String distillStateLineText() {
        if (syncManager.isClient()) {
            return clientDistillStateLine;
        }
        return NekoPocketEssenceColumn.composeDistillStateLine(
            PocketDistillDriver.statusOf(playerId()),
            PocketDistillDriver.secondsToNextBatch(playerId()),
            PocketDistillDriver.discardedGroupsOf(playerId()),
            PocketDistillDriver.discardedPointsOf(playerId()));
    }

    private void applyDistillStateLine(String text) {
        if (syncManager.isClient()) {
            clientDistillStateLine = text == null ? "" : text;
        }
    }

    public UUID playerId() {
        final EntityPlayer target = player();
        return target == null ? null
            : target.getGameProfile()
                .getId();
    }

    public void persistFinal() {
        runtime.persistFinal();
    }

    boolean persistBeforeCursorDrop(EntityPlayer actor) {
        return runtime.persistBeforeCursorDrop(actor);
    }

    public static int movedByVanillaContract(boolean accepted, int want, int restAfterCall) {
        return PocketRuntimeSession.movedByVanillaContract(accepted, want, restAfterCall);
    }

    public boolean storageStackUpgraded() {
        if (syncManager.isClient()) {
            return clientUpgradeActive(PocketUpgradeType.STACK);
        }
        return PocketUpgradeSwitches.isActive(carrierStackLive(), PocketUpgradeType.STACK);
    }

    public int storageStackUpgradeCount() {
        return storageStackUpgraded() ? installedStackUpgradeCount() : 0;
    }

    public int installedStackUpgradeCount() {
        return syncManager.isClient() ? clientStackUpgradeCount : PocketUpgrades.stackUpgradeCount(carrierStackLive());
    }

    boolean carrierStillPresent(EntityPlayer testPlayer) {
        return runtime.canInteract(testPlayer);
    }

    void onContainerClosed() {
        RECEIPT_HOSTS.remove(syncManager);
        runtime.close();
    }

    String essenceTagAtCell(int cell) {
        if (cell < 0 || cell >= essenceCellTags.length) {
            return null;
        }
        return syncManager.isClient() ? essenceCellTags[cell]
            : inventory.essence()
                .tagAtCell(cell);
    }

    String essenceAmountDetail(String tag) {
        return String.format(
            StatCollector.translateToLocal("gtit.pocket.aspect.cell"),
            TaumCompat.nameOf(tag),
            syncManager.isClient() ? essenceAmountByTag(tag)
                : inventory.essence()
                    .get(tag),

            PocketConstants.essenceCapPerTag(storageStackUpgraded()));
    }

    private int essenceAmountByTag(String tag) {
        if (tag == null) {
            return 0;
        }
        for (int index = 0; index < essenceCellTags.length; index++) {
            if (tag.equals(essenceCellTags[index])) {
                return essenceCache[index];
            }
        }
        return 0;
    }

    int essenceCellOfTag(String tag) {
        if (tag == null || tag.isEmpty()) {
            return -1;
        }
        if (!syncManager.isClient()) {
            return inventory.essence()
                .cellOf(tag);
        }
        for (int index = 0; index < essenceCellTags.length; index++) {
            if (tag.equals(essenceCellTags[index])) {
                return index;
            }
        }
        return -1;
    }

    boolean essenceOverflow() {
        return syncManager.isClient() ? essenceUnplaced > 0
            : inventory.essence()
                .unplacedTagCount() > 0;
    }

    String bindTooltipText() {
        final java.util.List<NekoPocketBottomBand.Row> rows = bindRows();
        final StringBuilder builder = new StringBuilder();
        builder.append(StatCollector.translateToLocal("gtit.pocket.bind.title"))
            .append("\n");
        if (rows.isEmpty()) {
            builder.append(StatCollector.translateToLocal("gtit.pocket.bind.none"));
            return builder.toString();
        }
        final int shown = Math.min(rows.size(), NekoPocketBottomBand.TOOLTIP_ROWS);
        for (int index = 0; index < shown; index++) {
            builder.append(bindRowLine(index))
                .append("\n");
        }
        if (rows.size() > shown) {
            builder.append(
                String.format(StatCollector.translateToLocal("gtit.pocket.bind.truncated"), rows.size() - shown));
        }

        final int inert = rows.size() - PocketConstants.ALLOWED_BOUND_CELLS;
        if (inert > 0) {
            if (rows.size() > shown) {
                builder.append('\n');
            }
            builder.append(String.format(StatCollector.translateToLocal("gtit.pocket.bind.inert"), inert));
        }
        return builder.toString();
    }

    String bindSummaryText() {
        return String.format(
            StatCollector.translateToLocal("gtit.pocket.bind.summary"),
            bindRows().size(),
            PocketConstants.ALLOWED_BOUND_CELLS);
    }

    private String bindRowLine(int index) {
        final NekoPocketBottomBand.Row row = rowAt(index);
        if (row == null) {
            return "";
        }
        final String title = bindRowTitle(index);
        final String location;
        if (row.located()) {
            location = String.format(
                StatCollector.translateToLocal("gtit.pocket.bind.located"),
                row.dim,
                row.x,
                row.y,
                row.z,
                row.slot);
        } else {
            location = StatCollector
                .translateToLocal(row.stale() ? "gtit.pocket.bind.stale" : "gtit.pocket.bind.unlocated");
        }
        return title + " " + location;
    }

    private String bindRowTitle(int index) {
        final NekoPocketBottomBand.Row row = rowAt(index);
        return row == null ? ""
            : String.format(StatCollector.translateToLocal("gtit.pocket.bind.entry"), row.shortId());
    }

    String bindPersistentText(int slot) {
        final java.util.List<NekoPocketBottomBand.Row> rows = bindRows();
        final int size = rows.size();
        if (size == 0) {
            return slot == 0 ? StatCollector.translateToLocal("gtit.pocket.bind.none") : "";
        }

        if (slot < PocketConstants.ALLOWED_BOUND_CELLS) {
            return bindRowLine(slot);
        }
        final int shown = size > NekoPocketBottomBand.PERSISTENT_ROWS ? NekoPocketBottomBand.PERSISTENT_ROWS - 1 : size;
        if (slot < shown) {
            return bindRowTitle(slot);
        }
        return size > shown ? String.format(StatCollector.translateToLocal("gtit.pocket.bind.rows_more"), size - shown)
            : "";
    }

    private java.util.List<NekoPocketBottomBand.Row> bindRows() {
        return displayedCells;
    }

    private NekoPocketBottomBand.Row rowAt(int index) {
        final java.util.List<NekoPocketBottomBand.Row> rows = bindRows();
        return index < 0 || index >= rows.size() ? null : rows.get(index);
    }

    String tankHintText(int interactionIndex) {
        return String.format(
            StatCollector.translateToLocal("gtit.pocket.legend.tank_of"),
            PocketInventory.groupOfInteractionSlot(interactionIndex) + 1,
            interactionIndex % PocketConstants.FLUID_COLUMN_COUNT + 1,
            PocketInventory.tankOfInteractionSlot(interactionIndex) + 1);
    }

    String tankOwnLabelText(int tank) {
        return String.format(
            StatCollector.translateToLocal("gtit.pocket.legend.tank_of"),
            tank / PocketConstants.FLUID_COLUMN_COUNT + 1,
            tank % PocketConstants.FLUID_COLUMN_COUNT + 1,
            tank + 1);
    }

    String capacityReadoutText() {
        return String.format(
            StatCollector.translateToLocal("gtit.pocket.fluid.capacity"),
            Long.valueOf(fluidTankCapacityNow()),
            PocketConstants.FLUID_TANK_TOTAL,
            Long.valueOf(PocketConstants.fluidTotalCapacityMl(capacityUpgradeCountNow())));
    }

    String modeText() {
        return pullMode ? String.format(StatCollector.translateToLocal("gtit.pocket.mode.pull"), filterCount)
            : StatCollector.translateToLocal("gtit.pocket.mode.push");
    }

    String channelStatusText() {
        final String receipt = receiptText();
        final String status;
        if (channelPersistActive()) {
            status = StatCollector.translateToLocal("gtit.pocket.channel.always_on");
        } else if (timedRemainSeconds > 0) {
            status = String
                .format(StatCollector.translateToLocal("gtit.pocket.channel.timed.remain"), timedRemainSeconds);
        } else if (instantRemainSeconds > 0) {
            status = String
                .format(StatCollector.translateToLocal("gtit.pocket.channel.instant.remain"), instantRemainSeconds);
        } else {
            status = "";
        }
        if (receipt.isEmpty()) {
            return status;
        }
        return status.isEmpty() ? receipt : receipt + " " + status;
    }

    String statusHintText() {
        final String mode = modeText();
        final String status = channelStatusText();
        return status.isEmpty() ? mode : mode + "\n" + status;
    }

    DoubleSyncValue distillProgressValue() {
        return new DoubleSyncValue(this::serverDistillProgress, value -> {
            if (syncManager.isClient()) {
                clientDistillProgress = value;
            }
        });
    }
}
