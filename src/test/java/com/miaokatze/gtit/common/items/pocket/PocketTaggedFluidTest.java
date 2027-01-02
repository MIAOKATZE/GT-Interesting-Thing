// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidContainerItem;

import com.cleanroommc.modularui.utils.fluid.FluidStackTank;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;

/** Tagged fluids must remain distinct through tank probes, commits, containers and persistence. */
public final class PocketTaggedFluidTest {

    private static FluidStack tagged(String value, int amount) {
        FluidStack fluid = new FluidStack(FluidRegistry.WATER, amount);
        fluid.tag = new NBTTagCompound();
        fluid.tag.setString("variant", value);
        return fluid;
    }

    private static void migrateLegacyFluid(boolean singleTank) {
        NBTTagCompound legacy = new NBTTagCompound();
        long exact = 5_000_000_017L;
        int tank = singleTank ? 0 : 17;
        FluidStack sample = tagged("legacy", Integer.MAX_VALUE);
        NBTTagCompound entry = sample.writeToNBT(new NBTTagCompound());
        entry.setLong(PocketConstants.FLUID_BAR_AMOUNT_L, exact);
        entry.setString("source", "old tank");
        if (singleTank) {
            legacy.setTag(PocketConstants.FLUID_BAR, entry);
        } else {
            entry.setInteger(PocketConstants.FLUID_BAR_TANK, tank);
            NBTTagList entries = new NBTTagList();
            entries.appendTag(entry);
            legacy.setTag(PocketConstants.FLUID_BAR, entries);
        }
        NBTTagCompound snapshot = (NBTTagCompound) legacy.copy();
        PocketInventory inventory = PocketInventory.readFrom(legacy);
        check(inventory.tankTruthAt(tank) == exact, "legacy over-cap tank retains exact balance");
        check(inventory.fillOwnTankL(tank, sample, 1) == 0, "grandfathered balance cannot grow");
        FluidStack projected = inventory.tankAt(tank)
            .getFluid();
        projected.amount = 1;
        projected.tag.setString("variant", "changed");
        check(
            inventory.ownTankFluid(tank)
                .isFluidEqual(sample),
            "projected fluid NBT is detached");
        check(inventory.drainOwnTankL(tank, 17) == 17, "grandfathered stock remains accessible");
        NBTTagCompound published = new NBTTagCompound();
        inventory.writeTo(published);
        check(snapshot.equals(legacy), "migration is detached");
        NBTTagCompound saved = published.getTagList(PocketConstants.FLUID_BAR, 10)
            .getCompoundTagAt(0);
        check("old tank".equals(saved.getString("source")), "legacy fluid extensions survive");
        check(saved.getInteger(PocketConstants.FLUID_BAR_AMOUNT) == Integer.MAX_VALUE, "Forge projection bounded");
        PocketInventory reopened = PocketInventory.readFrom(published);
        check(reopened.tankTruthAt(tank) == exact - 17, "exact balance survives migration and extraction");
        check(
            reopened.ownTankFluid(tank)
                .isFluidEqual(sample),
            "tag survives migration");
        NBTTagCompound again = new NBTTagCompound();
        reopened.writeTo(again);
        check(again.equals(published), "second save idempotent");
    }

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(PocketTaggedFluidTest.class, args)) return;
        migrateLegacyFluid(true);
        migrateLegacyFluid(false);
        PocketInventory inventory = PocketInventory.readFrom(new NBTTagCompound());
        FluidStack original = tagged("a", 2000);
        check(inventory.fillOwnTank(0, original) == 2000, "seed tagged fluid");
        inventory.markClean();
        check(
            inventory.tankAt(0)
                .fill(tagged("b", 1000), false) == 0,
            "simulation rejects different tags");
        check(
            inventory.tankAt(0)
                .fill(tagged("b", 1000), true) == 0,
            "commit rejects different tags");
        check(inventory.fluidBarRoom(0, tagged("b", 1)) == 0, "int room probe includes tags");
        check(inventory.fluidBarRoomL(0, tagged("b", 1)) == 0, "long room probe includes tags");
        check(
            inventory.fillOwnTankL(0, FluidRegistry.WATER, 1000) == 0,
            "untagged long fill cannot mix into tagged stock");
        check(!inventory.isDirty() && inventory.tankTruthAt(0) == 2000, "rejected operations do not mutate");
        FluidStack simulated = inventory.tankAt(0)
            .drain(1000, false);
        check(simulated.isFluidEqual(original) && simulated.amount == 1000, "simulated drain preserves tag");
        simulated.tag.setString("variant", "changed");
        check(
            inventory.ownTankFluid(0)
                .isFluidEqual(original),
            "simulation result owns its NBT copy");
        check(!inventory.isDirty() && inventory.tankTruthAt(0) == 2000, "drain simulation is read-only");
        FluidStack drained = inventory.tankAt(0)
            .drain(1000, true);
        check(drained.isFluidEqual(original) && drained.amount == 1000, "committed drain preserves tag");
        NBTTagCompound saved = new NBTTagCompound();
        inventory.writeTo(saved);
        PocketInventory reopened = PocketInventory.readFrom(saved);
        check(
            reopened.tankTruthAt(0) == 1000 && reopened.ownTankFluid(0)
                .isFluidEqual(original),
            "NBT close/reopen preserves amount and tagged identity");
        check(
            reopened.tankAt(0)
                .drain(1000, true)
                .isFluidEqual(original),
            "last drain preserves tag after head cleared");

        // Isolate the container planner from PocketInventory's custom tank implementation.
        final FluidStack[] stock = { original.copy() };
        final FluidStackTank tank = new FluidStackTank(() -> stock[0], fluid -> stock[0] = fluid, 16000);
        final ItemStack[] cells = { new ItemStack(new Bottle(), 2), null };
        final String[] rejection = { null };
        final int[] declarations = { 0 };
        PocketFluidTransfer.Cells port = new PocketFluidTransfer.Cells() {

            public FluidStackTank tank(int index) {
                return tank;
            }

            public ItemStack cellStack(int index) {
                return cells[index];
            }

            public int outputCellOf(int index) {
                return 1;
            }

            public int restCellOf(int index) {
                return 0;
            }

            public boolean hasSlot(int index) {
                return index >= 0 && index < 2;
            }

            public void abandoned(int index, String key, Object... values) {
                rejection[0] = key;
            }

            public boolean memoryAllowsFluid(int index, FluidStack fluid) {
                return true;
            }

            public void memoryDeclareFromIntake(int index, FluidStack fluid) {
                declarations[0]++;
            }

            public void placeProcessed(int index, ItemStack product, int moved, ItemStack unit, int rest) {
                cells[1] = PocketFluidTransfer.sized(product, moved);
                cells[0] = rest == 0 ? null : PocketFluidTransfer.sized(unit, rest);
            }
        };
        ItemStack unit = cells[0].copy();
        unit.stackSize = 1;
        PocketFluidTransfer.fillFromTank(port, 0, 0, unit, 2);
        check(cells[0] == null && cells[1].stackSize == 2, "both containers delivered");
        FluidStack product = ((Bottle) cells[1].getItem()).getFluid(cells[1]);
        check(product.isFluidEqual(original) && product.amount == 1000, "planned output preserves fluid tag");
        check(tank.getFluidAmount() == 0, "fluid plus filled containers conserved");
        check(rejection[0] == null && declarations[0] == 0, "Exports do not establish fluid memory");
        cells[0] = cells[1];
        ItemStack filledUnit = PocketFluidTransfer.sized(cells[0], 1);
        cells[1] = filledUnit.copy();
        PocketFluidTransfer.drainIntoTank(port, 0, 0, filledUnit, 2, product);
        check(PocketFluidTransfer.KEY_OUTPUT_BLOCKED.equals(rejection[0]), "Reject incompatible destination");
        check(
            tank.getFluidAmount() == 0 && cells[0].stackSize == 2 && declarations[0] == 0,
            "Rejected placement must not drain, fill or declare");
        rejection[0] = null;
        cells[1] = null;
        PocketFluidTransfer.drainIntoTank(port, 0, 0, filledUnit, 2, product);
        check(rejection[0] == null && declarations[0] == 1, "One declaration per committed stack");
        check(
            tank.getFluidAmount() == 2000 && tank.getFluid()
                .isFluidEqual(original),
            "Round trip preserves NBT");
        check(cells[1].stackSize == 2 && cells[0] == null && !cells[1].hasTagCompound(), "Return all shells");

        stock[0] = tagged("a", 15750);
        cells[0] = PocketFluidTransfer.sized(filledUnit, 2);
        cells[1] = null;
        PocketFluidTransfer.drainIntoTank(port, 0, 0, filledUnit, 2, product);
        check(
            tank.getFluidAmount() == 16000 && cells[0].stackSize == 1 && cells[1].stackSize == 1,
            "Fractional room drains just one unit");
        check(((Bottle) cells[1].getItem()).getFluid(cells[1]).amount == 750, "Return exact partial container");
        check(((Bottle) cells[0].getItem()).getFluid(cells[0]).amount == 1000, "Untouched sibling preserved");
        com.miaokatze.gtit.gui.pocket.PocketCarrierIdentityTest.run();
        System.out
            .println("PocketTaggedFluidTest: PASS (identity, simulation, copies, NBT, stacked container transfer)");
    }

    private static final class Bottle extends Item implements IFluidContainerItem {

        public FluidStack getFluid(ItemStack container) {
            return FluidStack.loadFluidStackFromNBT(container.getTagCompound());
        }

        public int getCapacity(ItemStack container) {
            return 1000;
        }

        public int fill(ItemStack container, FluidStack resource, boolean commit) {
            FluidStack current = getFluid(container);
            if (resource == null || current != null && !current.isFluidEqual(resource)) return 0;
            int accepted = Math.min(resource.amount, 1000 - (current == null ? 0 : current.amount));
            if (commit && accepted > 0) {
                FluidStack filled = resource.copy();
                filled.amount = (current == null ? 0 : current.amount) + accepted;
                container.setTagCompound(filled.writeToNBT(new NBTTagCompound()));
            }
            return accepted;
        }

        public FluidStack drain(ItemStack container, int amount, boolean commit) {
            FluidStack fluid = getFluid(container);
            if (fluid == null || amount <= 0) return null;
            FluidStack result = fluid.copy();
            result.amount = Math.min(amount, fluid.amount);
            if (commit) {
                fluid.amount -= result.amount;
                container.setTagCompound(fluid.amount == 0 ? null : fluid.writeToNBT(new NBTTagCompound()));
            }
            return result;
        }
    }
}
