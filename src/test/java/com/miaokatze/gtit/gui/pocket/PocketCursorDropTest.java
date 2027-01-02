// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.core.mixins.early.minecraft.ContainerAccessor;
import com.cleanroommc.modularui.factory.PlayerInventoryGuiData;
import com.cleanroommc.modularui.factory.inventory.InventoryType;
import com.cleanroommc.modularui.utils.item.PlayerMainInvWrapper;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.cleanroommc.modularui.widgets.slot.SlotGroup;
import com.miaokatze.gtit.common.items.pocket.ItemNekoDimensionPocket;
import com.miaokatze.gtit.common.items.pocket.PocketCarrierIdentity;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.gtit.common.items.pocket.PocketLifecycleHandler;
import com.miaokatze.gtit.common.items.pocket.PocketRuntimeSession;
import com.miaokatze.gtit.common.items.pocket.PocketSessions;
import com.miaokatze.gtit.common.items.pocket.PocketUpgrades;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.gameevent.PlayerEvent;

/** Native MUI cursor clicks and pocket persistence using a headless session fixture. */
public final class PocketCursorDropTest {

    private static final InventoryType MAIN = new InventoryType("gtit_cursor_drop_test") {

        public ItemStack getStackInSlot(EntityPlayer player, int slot) {
            return player.inventory.mainInventory[slot];
        }

        public void setStackInSlot(EntityPlayer player, int slot, ItemStack stack) {
            player.inventory.mainInventory[slot] = stack;
        }

        public int getSlotCount(EntityPlayer player) {
            return player.inventory.mainInventory.length;
        }
    };

    private static final class Player extends EntityPlayerMP {

        ItemStack dropped;
        GameProfile profile;

        @Override
        public GameProfile getGameProfile() {
            return profile;
        }

        private Player() {
            super(null, null, null, null);
        }

        @Override
        public EntityItem dropPlayerItemWithRandomChoice(ItemStack stack, boolean random) {
            dropped = stack;
            return null;
        }
    }

    private static final class Sync extends PanelSyncManager {

        Player player;
        boolean client;
        int corrections;

        private Sync() {
            super(null, false);
        }

        @Override
        public boolean isClient() {
            return client;
        }

        @Override
        public ItemStack getCursorItem() {
            return player.inventory.getItemStack();
        }

        @Override
        public void setCursorItem(ItemStack stack) {
            player.inventory.setItemStack(stack);
            corrections++;
        }
    }

    private static final class Container extends NekoPocketContainer {

        private List<ModularSlot> shiftTargets = Collections.emptyList();

        Container(NekoPocketPanel panel) {
            super(panel);
        }

        @Override
        public ContainerAccessor acc() {
            return () -> 0;
        }

        @Override
        public List<ModularSlot> getShiftClickSlots() {
            return shiftTargets;
        }

        void wireStorageAndPlayerSlots(PocketInventory inventory, InventoryPlayer player) {
            wirePocketAndPlayerSlots(
                new PocketSlots().storage(inventory, 0)
                    .slotGroup(new SlotGroup(PocketSlots.GROUP_STORAGE, 1)),
                player);
        }

        void wirePocketAndPlayerSlots(ModularSlot pocket, InventoryPlayer player) {
            addSlotToContainer(pocket);
            ModularSlot destination = new ModularSlot(new PlayerMainInvWrapper(player), 1)
                .slotGroup(new SlotGroup("test_player", 1));
            addSlotToContainer(destination);
            shiftTargets = Collections.singletonList(destination);
        }

        void depositIntoFirstSlot(InventoryPlayer player) {
            shiftTargets = Collections.singletonList(getModularSlot(0));
            addSlotToContainer(
                new ModularSlot(new PlayerMainInvWrapper(player), 2).slotGroup(getModularSlot(1).getSlotGroup()));
        }

        @Override
        public void detectAndSendChanges() { /* Transport is outside this drop test. */ }
    }

    private static final class Fixture {

        final Player player = allocate(Player.class);
        final Sync sync = allocate(Sync.class);
        final NekoPocketPanel panel = allocate(NekoPocketPanel.class);
        final PocketInventory inventory = PocketInventory.readFrom(new NBTTagCompound());
        final ItemStack carrier = new ItemStack(Items.stick);
        final Container container;

        Fixture() throws Exception {
            player.inventory = new InventoryPlayer(player);
            sync.player = player;
            NBTTagCompound root = new NBTTagCompound();
            inventory.fillOwnTank(0, new FluidStack(FluidRegistry.WATER, 1000));
            inventory.writeTo(root);
            inventory.markClean();
            inventory.drainOwnTank(0, 400); // Already accepted: the exported 400 must not reappear on drop.
            carrier.setTagCompound(root);
            player.inventory.setItemStack(carrier);
            set("data", new PlayerInventoryGuiData(player, MAIN, 0));
            set("syncManager", sync);
            set("inventory", inventory);
            set(
                "runtime",
                new PocketRuntimeSession(
                    () -> player,
                    () -> player.inventory.mainInventory[0],
                    0,
                    carrier,
                    false,
                    true,
                    inventory));
            container = new Container(panel);
            player.openContainer = container;
        }

        void set(String field, Object value) throws Exception {
            Field f = ReflectTestHelper.field(NekoPocketPanel.class, field);
            f.set(panel, value);
        }

        void drop(int button) {
            container.slotClick(-999, button, 0, player);
        }

        void seedStorage(int count) {
            seedStorage(count, true);
        }

        void seedStorage(int count, boolean upgraded) {
            player.inventory.setItemStack(null);
            player.inventory.mainInventory[0] = carrier;
            if (upgraded) PocketUpgrades.installStackCount(carrier, 1);
            inventory.storage()
                .setStackInSlot(0, new ItemStack(Items.iron_ingot, count));
            panel.persistFinal();
            check(!inventory.isDirty() && inventory.storageStack(0).stackSize == count, "test baseline persisted");
            container.wireStorageAndPlayerSlots(inventory, player.inventory);
        }
    }

    private static void oversizedShiftClick() throws Exception {
        // The headless Forge bootstrap skips mod discovery. MUI's optional NEA check expects a registry.
        Field namedMods = ReflectTestHelper.field(Loader.class, "namedMods");
        namedMods.set(Loader.instance(), Collections.emptyMap());

        for (boolean client : new boolean[] { false, true }) {
            Fixture f = new Fixture();
            f.seedStorage(1024);
            f.sync.client = client;
            ItemStack held = new ItemStack(Items.gold_ingot, 3);
            f.player.inventory.setItemStack(held);

            check(f.container.slotClick(0, 0, 1, f.player) == null, "occupied-cursor quick move is rejected");
            check(f.player.inventory.getItemStack() == held && held.stackSize == 3, "cursor retains the held item");
            check(f.player.inventory.mainInventory[1] == null, "quick-move destination was untouched");
            check(f.inventory.storageStack(0).stackSize == 1024 && !f.inventory.isDirty(), "storage remains unchanged");
            check(f.sync.corrections == (client ? 0 : 1), "only the server corrects the cursor");

            if (!client) {
                f.container.slotClick(1, 0, 0, f.player);
                check(
                    f.player.inventory.getItemStack() == null && f.player.inventory.mainInventory[1].stackSize == 3,
                    "the original held item can be placed in the player's inventory");
                f.container.onModularContainerClosed();
                ItemStack reopened = PocketInventory.readFrom(f.carrier.getTagCompound())
                    .storageStack(0);
                check(
                    reopened.getItem() == Items.iron_ingot && reopened.stackSize == 1024,
                    "reopened storage still contains only the original pile");
            }
        }

        Fixture empty = new Fixture();
        empty.seedStorage(1024);
        empty.container.slotClick(0, 0, 1, empty.player);
        check(
            empty.player.inventory.getItemStack() == null && empty.player.inventory.mainInventory[1].stackSize == 64,
            "empty-cursor Shift fills the available player slot within its natural limit");
        empty.container.onModularContainerClosed();
        ItemStack remainder = PocketInventory.readFrom(empty.carrier.getTagCompound())
            .storageStack(0);
        check(
            remainder.getItem() == Items.iron_ingot && remainder.stackSize == 960,
            "empty-cursor Shift saves the exact remainder on close");
    }

    private static void nativeQuantityChangesPersist() throws Exception {
        for (boolean upgraded : new boolean[] { false, true }) {
            for (int count : upgraded ? new int[] { 3, 4, 64, 128, 1024 } : new int[] { 3, 4, 64 }) {
                for (int button : new int[] { 0, 1 }) {
                    Fixture f = new Fixture();
                    f.seedStorage(count, upgraded);
                    f.container.detectAndSendChanges();
                    check(!f.inventory.isDirty(), "idle baseline stays clean");
                    int natural = Math.min(count, Items.iron_ingot.getItemStackLimit());
                    int taken = button == 0 ? natural : (natural + 1) / 2;
                    f.container.slotClick(0, button, 0, f.player);
                    check(f.inventory.isDirty(), "native quantity change marks the persisted model dirty");
                    check(f.player.inventory.getItemStack().stackSize == taken, "native pickup amount");
                    f.container.slotClick(1, 0, 0, f.player);
                    f.container.onModularContainerClosed();
                    f.panel.persistFinal();
                    PocketInventory reopened = PocketInventory.readFrom(f.carrier.getTagCompound());
                    ItemStack stored = reopened.storageStack(0);
                    int remaining = stored == null ? 0 : stored.stackSize;
                    check(remaining == count - taken, "close and reload keep the exact remainder");
                    check(
                        remaining + f.player.inventory.mainInventory[1].stackSize == count,
                        "pickup and close conserve the original total");
                    check(!f.inventory.isDirty(), "successful close clears dirty state");
                }
            }
        }

        Fixture output = new Fixture();
        output.player.inventory.setItemStack(null);
        output.player.inventory.mainInventory[0] = output.carrier;
        output.inventory.fluidInteraction()
            .setStackInSlot(1, new ItemStack(Items.bucket, 4));
        output.panel.persistFinal();
        output.container.wirePocketAndPlayerSlots(
            new PocketSlots().fluidInteraction(output.inventory, 1)
                .slotGroup(new SlotGroup(PocketSlots.GROUP_FLUID, 1)),
            output.player.inventory);
        check(!output.inventory.isDirty(), "container output baseline persisted");
        output.container.slotClick(0, 1, 0, output.player);
        output.container.slotClick(1, 0, 0, output.player);
        output.container.onModularContainerClosed();
        ItemStack saved = PocketInventory.readFrom(output.carrier.getTagCompound())
            .fluidInteraction()
            .getStackInSlot(1);
        check(
            saved.stackSize == 2 && output.player.inventory.mainInventory[1].stackSize == 2,
            "partial output-container pickup also persists without duplication");
    }

    private static void shiftDeposit() throws Exception {
        for (boolean upgraded : new boolean[] { false, true }) {
            int limit = upgraded ? 1024 : 64;
            for (int space : new int[] { 0, 1, 24, 63 }) {
                Fixture f = new Fixture();
                f.inventory.setUpgradeProbes(null, () -> upgraded);
                f.seedStorage(limit - space, upgraded);
                f.container.depositIntoFirstSlot(f.player.inventory);
                f.player.inventory.mainInventory[1] = new ItemStack(Items.iron_ingot, 20);
                f.player.inventory.mainInventory[2] = new ItemStack(Items.iron_ingot, 30);
                check(
                    f.container.canDragIntoSlot(f.container.getSlot(0)) == (limit - space <= 64),
                    "only oversized stacks must reject drag distribution");
                for (int slot : new int[] { 1, 2, 1 }) {
                    f.container.slotClick(slot, 0, 1, f.player);
                    check(f.player.inventory.getItemStack() == null, "a deposit never creates a carried stack");
                }
                f.container.onModularContainerClosed();
                int saved = PocketInventory.readFrom(f.carrier.getTagCompound())
                    .storageStack(0).stackSize;
                check(saved == limit - space + Math.min(50, space), "Shift sweeps respect available storage");
                int left = 0;
                for (int i = 1; i <= 2; i++) {
                    ItemStack stack = f.player.inventory.mainInventory[i];
                    if (stack != null) left += stack.stackSize;
                }
                check(saved + left == limit - space + 50, "closing after a sweep preserves every item");
            }
        }
    }

    /** Native clicks followed immediately by logout, before either UI close or END-tick publication. */
    private static void disconnectDuringPickup() throws Exception {
        for (int count : new int[] { 3, 64, 65, 1024 }) {
            for (boolean quickMove : new boolean[] { false, true }) {
                Fixture f = new Fixture();
                f.player.profile = new GameProfile(UUID.randomUUID(), "pickup");
                f.seedStorage(count, count > 64);
                ItemNekoDimensionPocket.setOpenFlag(f.carrier, true);
                PocketRuntimeSession session = (PocketRuntimeSession) ReflectTestHelper
                    .field(NekoPocketPanel.class, "runtime")
                    .get(f.panel);
                PocketSessions.register(session);
                if (quickMove) {
                    f.container.slotClick(0, 0, 1, f.player);
                } else {
                    f.container.slotClick(0, 1, 0, f.player);
                    f.container.slotClick(1, 0, 0, f.player);
                }
                PocketLifecycleHandler.INSTANCE.onPlayerLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(f.player));
                NBTTagList save = f.player.inventory.writeToNBT(new NBTTagList());
                f.container.onModularContainerClosed();
                Player rejoined = allocate(Player.class);
                rejoined.profile = f.player.profile;
                rejoined.inventory = new InventoryPlayer(rejoined);
                rejoined.inventory.readFromNBT(save);
                PocketLifecycleHandler.INSTANCE.onPlayerLoggedIn(new PlayerEvent.PlayerLoggedInEvent(rejoined));
                ItemStack carrier = rejoined.inventory.mainInventory[0];
                ItemStack stored = PocketInventory.readFrom(carrier.getTagCompound())
                    .storageStack(0);
                int taken = quickMove ? Math.min(count, 64) : (Math.min(count, 64) + 1) / 2;
                check(
                    !ItemNekoDimensionPocket.isOpenFlag(carrier)
                        && PocketSessions.peek(rejoined.profile.getId()) == null,
                    "the departed window leaves no active carrier or session");
                check(
                    rejoined.inventory.mainInventory[1].stackSize == taken
                        && (stored == null ? 0 : stored.stackSize) == count - taken,
                    "right-click and Shift withdrawals survive logout and a late UI close exactly once");
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(PocketCursorDropTest.class, args)) return;
        for (int button : new int[] { 0, 1 }) {
            Fixture f = new Fixture();
            f.drop(button);
            f.panel.persistFinal(); // The ordinary close/save fallback must also see the same accepted state.
            check(f.player.dropped != null && f.player.inventory.getItemStack() == null, "native drop completed");
            check(
                PocketInventory.readFrom(f.player.dropped.getTagCompound())
                    .tankTruthAt(0) == 600,
                "left/full-reference and right/split-copy drops must include the accepted withdrawal");
            check(!f.inventory.isDirty(), "successful flush is clean");
            if (button == 1)
                check(f.player.dropped != f.carrier && f.carrier.stackSize == 0, "real vanilla split occurred");
        }
        Fixture ambiguous = new Fixture();
        ambiguous.player.inventory.mainInventory[0] = ambiguous.carrier.copy();
        ambiguous.drop(1);
        check(
            ambiguous.player.dropped == null && ambiguous.player.inventory.getItemStack() == ambiguous.carrier,
            "unresolved carrier ownership cancels before native mutation");
        check(
            ambiguous.inventory.isDirty() && ambiguous.inventory.tankTruthAt(0) == 600
                && ambiguous.sync.corrections == 1,
            "failed flush retains accepted state and corrects client cursor prediction");

        Fixture foreign = new Fixture();
        ItemStack other = new ItemStack(foreign.carrier.getItem(), 1);
        foreign.player.inventory.setItemStack(other);
        foreign.drop(1);
        check(
            foreign.player.dropped != null && foreign.player.dropped.getTagCompound() == null
                && foreign.inventory.isDirty(),
            "same item but foreign carrier never receives this session's data");

        Fixture stale = new Fixture();
        PocketCarrierIdentity.capture(stale.carrier, true);
        stale.drop(1);
        check(
            stale.inventory.isDirty() && PocketInventory.readFrom(stale.player.dropped.getTagCompound())
                .tankTruthAt(0) == 1000,
            "revoked old session does not save over a reopened carrier");

        Fixture client = new Fixture();
        client.sync.client = true;
        client.set(
            "runtime",
            new PocketRuntimeSession(() -> client.player, () -> null, 0, client.carrier, true, true, client.inventory));
        client.drop(1);
        check(
            client.inventory.isDirty() && PocketInventory.readFrom(client.player.dropped.getTagCompound())
                .tankTruthAt(0) == 1000,
            "client prediction never persists authoritative inventory");
        oversizedShiftClick();
        shiftDeposit();
        nativeQuantityChangesPersist();
        disconnectDuringPickup();
        System.out.println(
            "PocketCursorDropTest: PASS (cursor drops, oversized Shift-click, 16 native storage pickups and container-output persistence)");
    }
}
