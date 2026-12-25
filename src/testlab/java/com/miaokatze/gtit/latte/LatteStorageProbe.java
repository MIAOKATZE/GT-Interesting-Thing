// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LattePack.BAG;
import static com.miaokatze.gtit.latte.LattePack.CARGO;
import static com.miaokatze.gtit.latte.LattePack.CARGO_END;
import static com.miaokatze.gtit.latte.LattePack.CHEST;
import static com.miaokatze.gtit.latte.LattePack.MELEE;
import static com.miaokatze.gtit.latte.LattePack.OFFHAND;
import static com.miaokatze.gtit.latte.LattePack.charmSlot;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteGrowth.Trial;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.testlab.ProbeContext;

/** Native server registry and compressed NBT, with no registration in the live world's MapStorage. */
final class LatteStorageProbe {

    private static final String MAP = "gtit_latte";

    private LatteStorageProbe() {}

    static void run(ProbeContext c) {
        UUID id = UUID.nameUUIDFromBytes(("latte/storage/" + c.runId()).getBytes(StandardCharsets.UTF_8));
        LatteLedger source = new LatteLedger("storage-probe");
        Bond owner = source.adopt(id);
        owner.pack.set(LattePack.CHARM, c.mark(GTITItemList.LatteBell.get(1)));
        owner.pack.set(CHEST, c.mark(new ItemStack(Items.diamond_chestplate, 1, 23)));
        owner.pack.set(MELEE, c.mark(new ItemStack(Items.iron_sword, 1, 17)));
        owner.pack.set(BAG, c.mark(GTITItemList.LatteFrame.get(1)));
        owner.pack.set(CARGO, c.mark(new ItemStack(Items.dye, 7, 11).setStackDisplayName("拿铁")));
        owner.pack.set(CARGO_END - 1, c.mark(new ItemStack(Items.arrow, 31)));
        owner.pack.set(charmSlot(7), c.mark(GTITItemList.LatteBasket.get(1)));
        owner.pack.set(OFFHAND, c.mark(GTITItemList.LatteShield.get(1)));
        NBTTagCompound root = new NBTTagCompound();
        source.writeToNBT(root);
        checkLedger(c, id, root);
        checkOldSlots(c, id, root);
        checkRetiredIds(c, id, root);
        checkOptionalFight(c, id, root);
        checkSlots(c, owner);
    }

    /** Compare the entire compressed ledger including identity, tags and all 44 slots. */
    private static void checkRetiredIds(ProbeContext c, UUID id, NBTTagCompound root) {
        for (int trial = 0; trial <= 5; trial++) {
            NBTTagCompound expected = roundTrip(root);
            NBTTagCompound row = expected.getTagList("Companions", 10)
                .getCompoundTagAt(0);
            row.setInteger("Bond", 87);
            row.setInteger("Experience", 63);
            row.setInteger("Power", 35);
            row.setInteger("Training", Form.SOLDIER.ordinal());
            row.setInteger("Pinned", Form.SOLDIER.ordinal());
            row.setInteger("Learned", 7);
            row.setInteger("Trial", trial == 1 ? Trial.DUET.ordinal() : Trial.NONE.ordinal());
            row.setInteger("Health", trial == 1 ? 206 : 0);
            row.setInteger("TargetX", 134);
            row.setInteger("TargetZ", -238);
            NBTTagCompound old = roundTrip(expected);
            NBTTagCompound prior = old.getTagList("Companions", 10)
                .getCompoundTagAt(0);
            prior.setInteger("Training", trial == 1 || trial >= 4 ? 1 : 3 + trial % 2);
            prior.setInteger("Pinned", 4 - trial % 2);
            prior.setInteger("Learned", 31);
            prior.setInteger("Trial", trial);
            prior.setInteger("Health", 206);
            prior.setBoolean("DefendingCrown", trial == 1);
            prior.setBoolean("OwnerParticipated", true);
            prior.setLong("Skill", 1200);
            LatteLedger upgraded = new LatteLedger(MAP);
            upgraded.readFromNBT(roundTrip(old));
            Bond bond = upgraded.find(id);
            NBTTagCompound saved = new NBTTagCompound();
            upgraded.writeToNBT(saved);
            c.check(
                "latte-old-state-" + trial,
                bond != null && bond.owner.equals(id)
                    && bond.growth.form() == Form.SOLDIER
                    && bond.growth.appearance() == Form.SOLDIER
                    && expected.equals(roundTrip(saved)),
                "Retained the owner, equipment, XP and attributes; only the shared encounter can resume");
        }
    }

    private static void checkOptionalFight(ProbeContext c, UUID id, NBTTagCompound root) {
        for (Form stage : Form.values()) {
            NBTTagCompound before = roundTrip(root);
            NBTTagCompound row = before.getTagList("Companions", 10)
                .getCompoundTagAt(0);
            row.setInteger("Training", stage.ordinal());
            row.setInteger("Learned", (1 << (stage.ordinal() + 1)) - 1);
            row.setInteger("Bond", 1);
            row.setInteger("TargetX", 48);
            row.setInteger("TargetZ", 89);
            LatteLedger ledger = new LatteLedger(MAP);
            ledger.readFromNBT(roundTrip(before));
            LatteGrowth g = ledger.find(id).growth;
            boolean willing = g.ready() && g
                .start(48, 89) && !g.start(64, 30) && g.withdraw() && g.start(48, 89) && g.trial() == Trial.DUET;
            while (willing && g.health > 1) {
                int hp = g.health;
                willing = g.hit(Math.min(120, hp - 1)) && g.health < hp;
            }
            boolean finish = willing && g.health == 1
                && g.hit(1)
                && g.trial() == Trial.NONE
                && g.health == 0
                && !g.hit(1);
            NBTTagCompound after = new NBTTagCompound();
            ledger.writeToNBT(after);
            c.check(
                "optional-fight-" + stage.ordinal(),
                finish && before.equals(roundTrip(after)),
                "An opt-in, withdrawal, second start and final hit leave the entire ledger unchanged");
        }
    }

    private static void checkOldSlots(ProbeContext c, UUID id, NBTTagCompound root) {
        NBTTagCompound old = roundTrip(root);
        NBTTagCompound row = old.getTagList("Companions", 10)
            .getCompoundTagAt(0);
        c.check(
            "latte-slot-format",
            root.getInteger("Schema") == 3 && row.hasKey("Gear0")
                && row.hasKey("Pack35")
                && row.hasKey("Pack42")
                && row.hasKey("Pack43"),
            "Schema 3 extends the original equipment and cargo names with new charm and shield slots");
        for (int i = CARGO_END; i < LattePack.SIZE; i++) row.removeTag(key(i));
        for (int schema = 0; schema <= 2; schema++) {
            old.setInteger("Schema", schema);
            LatteLedger legacy = new LatteLedger(MAP);
            legacy.readFromNBT(roundTrip(old));
            Bond bond = legacy.find(id);
            NBTTagCompound upgraded = new NBTTagCompound();
            legacy.writeToNBT(upgraded);
            old.setInteger("Schema", 3);
            c.check(
                "latte-legacy-" + schema,
                bond != null && bond.pack.capacity() == 27
                    && bond.pack.emptyCharmSlot() == 36
                    && bond.pack.getStackInSlot(OFFHAND) == null
                    && upgraded.equals(old),
                "Original bell, armor, weapon, bag and last cargo stack kept their exact NBT");
        }
    }

    static NBTTagCompound roundTrip(NBTTagCompound tag) {
        try {
            return CompressedStreamTools.readCompressed(new ByteArrayInputStream(CompressedStreamTools.compress(tag)));
        } catch (IOException e) {
            throw new IllegalStateException("Testlab Latte NBT round trip failed", e);
        }
    }

    private static void checkLedger(ProbeContext c, UUID id, NBTTagCompound root) {
        LatteLedger live = new LatteLedger(MAP);
        c.check(
            "latte-ledger-unread",
            closed(live, id) && closed(LatteLedger.fresh(null), id),
            "A cached instance without a successful read or verified new file cannot become a new save");
        live.readFromNBT(roundTrip(root));
        Bond current = live.find(id);
        NBTTagCompound copy = new NBTTagCompound();
        live.writeToNBT(copy);
        c.check(
            "latte-ledger-open",
            live.available() && current != null && !live.isDirty() && live.adopt(id) == null && root.equals(copy),
            "A valid read restores exactly one owner and all registered stacks without a second adoption");

        NBTTagCompound future = roundTrip(root);
        future.setInteger("Schema", Integer.MAX_VALUE);
        rejected(c, id, "future", future);
        NBTTagCompound invalid = roundTrip(root);
        invalid.setString("Companions", "broken");
        rejected(c, id, "wrong-list-type", invalid);
        NBTTagCompound duplicate = roundTrip(root);
        NBTTagList entries = duplicate.getTagList("Companions", 10);
        entries.appendTag(
            entries.getCompoundTagAt(0)
                .copy());
        rejected(c, id, "duplicate", duplicate);

        boolean failed = false;
        try {
            live.readFromNBT(duplicate);
        } catch (IllegalStateException expected) {
            failed = true;
        }
        NBTTagCompound after = new NBTTagCompound();
        live.writeToNBT(after);
        c.check(
            "latte-ledger-atomic",
            failed && live.find(id) == current && !live.isDirty() && root.equals(after),
            "An invalid second owner cannot replace the last complete map or partially reload the first owner");
    }

    private static void rejected(ProbeContext c, UUID id, String reason, NBTTagCompound bad) {
        LatteLedger cold = new LatteLedger(MAP);
        cold.readFromNBT(bad);
        c.check(
            "latte-ledger-reject-" + reason,
            closed(cold, id),
            "Invalid cold read rejects lookup, adoption, dirty flags and serialization");
    }

    private static boolean closed(LatteLedger ledger, UUID id) {
        if (ledger.available() || ledger.isDirty()) return false;
        ledger.markDirty();
        if (ledger.isDirty() || ledger.find(id) != null || ledger.adopt(id) != null) return false;
        NBTTagCompound destination = new NBTTagCompound();
        try {
            ledger.writeToNBT(destination);
            return false;
        } catch (IllegalStateException expected) {
            return destination.hasNoTags() && !ledger.isDirty();
        }
    }

    private static void checkSlots(ProbeContext c, Bond owner) {
        NBTTagCompound valid = owner.write();
        NBTTagCompound missing = roundTrip(valid);
        int[] slots = { CHEST, MELEE, CARGO, CARGO_END - 1, charmSlot(7), OFFHAND };
        for (int slot : slots) {
            // The numeric ID still names a valid item. It must never bypass a missing registry name.
            missing.getCompoundTag(key(slot))
                .setString("gtitItem", "nonexistent:absent");
        }
        Bond reloaded = new LatteLedger("storage-copy").adopt(owner.owner);
        reloaded.read(roundTrip(missing));
        LattePack pack = reloaded.pack;
        for (int slot : slots) {
            ItemStack stack = owner.pack.getStackInSlot(slot)
                .copy();
            boolean rejected = owner.pack.accepts(slot, stack) && pack.locked(slot)
                && pack.limit(slot) == 0
                && !pack.canTake(slot)
                && !pack.accepts(slot, stack)
                && pack.insert(slot, stack, false) == stack
                && pack.extract(slot, 1, false) == null;
            pack.set(slot, stack);
            c.check(
                "latte-missing-" + key(slot),
                rejected && pack.getStackInSlot(slot) == null
                    && missing.getTag(key(slot))
                        .equals(
                            reloaded.write()
                                .getTag(key(slot))),
                "The unresolved slot rejects normal and direct replacement and retains its exact NBT");
        }
        c.check(
            "latte-missing-bag-lock",
            reloaded.armor() == 0 && pack.capacity() == 27
                && !pack.canTake(BAG)
                && !pack.accepts(BAG, GTITItemList.LattePack.get(1))
                && pack.extract(BAG, 1, false) == null
                && missing.equals(roundTrip(reloaded.write())),
            "Unresolved armor grants no defense and a reserved slot in the last row prevents bag removal or downgrade");
        ItemStack pickup = c.mark(new ItemStack(Items.apple, 3));
        c.check(
            "latte-missing-pickup",
            pack.deposit(pickup, true) == 3 && pack.getStackInSlot(CARGO + 1) == null
                && pack.deposit(pickup, false) == 3
                && ItemStack.areItemStacksEqual(pickup, pack.getStackInSlot(CARGO + 1))
                && pack.getStackInSlot(CARGO) == null
                && missing.getTag(key(CARGO))
                    .equals(
                        reloaded.write()
                            .getTag(key(CARGO))),
            "Ground pickups skip a reserved first cargo slot without blocking free slots");

        NBTTagCompound remapped = roundTrip(valid);
        for (int slot : slots) {
            remapped.getCompoundTag(key(slot))
                .setShort("id", (short) Item.getIdFromItem(Items.stick));
        }
        reloaded.read(remapped);
        boolean restored = true;
        for (int slot : slots) {
            restored &= !pack.locked(slot)
                && ItemStack.areItemStacksEqual(owner.pack.getStackInSlot(slot), pack.getStackInSlot(slot));
        }
        c.check(
            "latte-missing-recovered",
            restored && valid.equals(roundTrip(reloaded.write())),
            "After the registry name resolves again, it wins over reassigned numeric IDs and releases each lock");
    }

    private static String key(int slot) {
        return (slot < MELEE ? "Gear" : "Pack") + slot;
    }
}
