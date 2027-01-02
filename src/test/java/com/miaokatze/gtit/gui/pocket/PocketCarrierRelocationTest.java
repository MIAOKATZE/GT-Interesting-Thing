// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtit.common.items.pocket.PocketCarrierIdentity;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.gtit.common.items.pocket.PocketRuntimeSession;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;

/** Retained closed sessions must follow native inventory copies without granting another carrier write authority. */
public final class PocketCarrierRelocationTest {

    private static final class Player extends EntityPlayerMP {

        private Player() {
            super(null, null, null, null);
        }
    }

    /** Real vanilla pickup/placement, not a fabricated replacement in the test. */
    private static final class Vanilla extends net.minecraft.inventory.Container {

        Vanilla(EntityPlayer player) {
            for (int index = 0; index < 2; index++) addSlotToContainer(new Slot(player.inventory, index, 0, 0));
        }

        @Override
        public boolean canInteractWith(EntityPlayer player) {
            return true;
        }
    }

    private static final class Fixture {

        final Player player = allocate(Player.class);
        final PocketRuntimeSession session;
        final PocketInventory inventory = PocketInventory.readFrom(new NBTTagCompound());
        final ItemStack original = new ItemStack(new Item(), 1);

        Fixture() throws Exception {
            player.inventory = new InventoryPlayer(player);
            NBTTagCompound root = new NBTTagCompound();
            inventory.fillOwnTank(0, new FluidStack(FluidRegistry.WATER, 1000));
            inventory.writeTo(root);
            inventory.markClean();
            original.setTagCompound(root);
            player.inventory.mainInventory[0] = original;
            // Deliberately hold the opening reference. Only the player's actual inventory may grant ownership.
            session = new PocketRuntimeSession(() -> player, () -> original, 0, original, false, false, inventory);
        }

        ItemStack move() {
            Vanilla container = new Vanilla(player);
            player.openContainer = container;
            container.slotClick(0, 0, 0, player);
            container.slotClick(1, 0, 0, player);
            ItemStack moved = player.inventory.mainInventory[1];
            check(
                moved != original && original.stackSize == 0 && moved.stackSize == 1,
                "native placement must split a new carrier reference");
            return moved;
        }
    }

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(PocketCarrierRelocationTest.class, args)) return;
        Fixture moved = new Fixture();
        moved.inventory.drainOwnTank(0, 400); // Already accepted; never restore these 400 mB on movement.
        ItemStack live = moved.move();
        check(moved.session.carrierStack() == live, "closed session must resolve before driver's identity guard");
        check(
            moved.session.carrierTag() == live.getTagCompound() && moved.session.isHeldByOwner(),
            "carrier tag and orphan predicate must use the same live carrier");
        moved.session.persistFinal();
        check(
            PocketInventory.readFrom(live.getTagCompound())
                .tankTruthAt(0) == 600,
            "accepted state persists into the moved carrier");

        Fixture foreign = new Fixture();
        foreign.move();
        foreign.player.inventory.mainInventory[1] = new ItemStack(foreign.original.getItem(), 1);
        check(
            foreign.session.carrierStack() == null && foreign.session.carrierTag() == null
                && !foreign.session.isHeldByOwner(),
            "same-type foreign carrier cannot keep a closed session alive");

        Fixture detached = new Fixture();
        detached.player.inventory.mainInventory[0] = null;
        detached.inventory.drainOwnTank(0, 400);
        detached.session.persistFinal();
        check(
            detached.session.carrierStack() == null && detached.inventory.isDirty()
                && PocketInventory.readFrom(detached.original.getTagCompound())
                    .tankTruthAt(0) == 1000,
            "a stale slot supplier must never grant permission to write a removed stack");

        Fixture ambiguous = new Fixture();
        ItemStack one = ambiguous.move();
        ambiguous.player.inventory.mainInventory[2] = one.copy();
        check(
            ambiguous.session.carrierStack() == null && ambiguous.session.carrierTag() == null
                && !ambiguous.session.isHeldByOwner(),
            "duplicate token remains ambiguous instead of choosing a carrier");

        Fixture reopened = new Fixture();
        ItemStack current = reopened.move();
        PocketCarrierIdentity.capture(current, true);
        reopened.inventory.drainOwnTank(0, 400);
        check(reopened.session.carrierStack() == null, "reopening revokes the old session's live carrier access");
        reopened.session.persistFinal();
        check(
            PocketInventory.readFrom(current.getTagCompound())
                .tankTruthAt(0) == 1000,
            "stale retained session cannot overwrite the reopened carrier");
        System.out.println(
            "PocketCarrierRelocationTest: PASS (native copies, accepted state, foreign, ambiguity, stale reopen)");
    }
}
