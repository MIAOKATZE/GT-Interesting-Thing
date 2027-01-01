// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteGrowth.Trial;
import com.miaokatze.gtit.main.GTInterestingThing;

/** One save-wide registry in the shared World.mapStorage. A body never owns items or progression. */
public final class LatteLedger extends WorldSavedData {

    private static final String NAME = "gtit_latte";
    // Schema 2 writers would discard Pack36..43. Their existing version check must reject this layout.
    private static final int SCHEMA = 3;
    // MapStorage caches the reflected instance even when opening or decoding the file failed.
    // Null is a closed ledger, distinct from a successfully loaded, empty one.
    private Map<UUID, Bond> bonds;
    private Throwable readFailure;
    private boolean warned;
    private boolean cursorSnapshot;

    public LatteLedger(String key) {
        super(key);
        // The registered map name is reserved for MapStorage. Detached ledgers have no file to protect.
        if (!NAME.equals(key)) bonds = new LinkedHashMap<>();
    }

    static LatteLedger fresh(File file) {
        LatteLedger ledger = new LatteLedger(NAME);
        if (file != null && Files.notExists(file.toPath(), LinkOption.NOFOLLOW_LINKS))
            ledger.bonds = new LinkedHashMap<>();
        return ledger;
    }

    static LatteLedger get(World world) {
        if (world.isRemote) throw new IllegalStateException("Server only");
        try {
            LatteLedger data = (LatteLedger) world.loadItemData(LatteLedger.class, NAME);
            if (data == null) {
                data = fresh(
                    world.getSaveHandler()
                        .getMapFileFromName(NAME));
                if (data.available()) world.setItemData(NAME, data);
            }
            if (!data.available() && !data.warned) {
                data.warned = true;
                GTInterestingThing.LOG.error(
                    "Could not verify gtit_latte.dat. Companion access is disabled to preserve the original file.",
                    data.readFailure);
                data.readFailure = null;
            }
            return data;
        } catch (RuntimeException | LinkageError error) {
            GTInterestingThing.LOG.error("Could not open gtit_latte.dat. Leaving the original file untouched.", error);
            return new LatteLedger(NAME);
        }
    }

    boolean available() {
        return bonds != null;
    }

    @Override
    public void setDirty(boolean dirty) {
        // A projected cursor can move entirely within the player's slots without another pack mutation.
        // Make the next save authoritative even if this save happened halfway through a drag.
        super.setDirty((dirty || cursorSnapshot) && available());
    }

    Bond find(UUID owner) {
        return available() ? bonds.get(owner) : null;
    }

    void restorePosts() {
        if (available()) bonds.values()
            .forEach(LatteGuard::watch);
    }

    Bond adopt(UUID owner) {
        if (!available()) return null;
        Bond bond = new Bond(owner, this);
        if (bonds.putIfAbsent(owner, bond) != null) return null;
        markDirty();
        return bond;
    }

    void rollback(Bond pending) {
        if (available() && bonds.remove(pending.owner, pending)) {
            LatteGuard.dismiss(pending);
            markDirty();
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound root) {
        if (!available()) throw new IllegalStateException("Cannot save an unverified gtit_latte ledger");
        NBTTagList list = new NBTTagList();
        boolean projected = false;
        for (Bond b : bonds.values()) {
            LattePack saved = LatteService.forSave(b);
            projected |= saved != b.pack;
            list.appendTag(b.write(saved));
        }
        cursorSnapshot = projected;
        root.setTag("Companions", list);
        root.setInteger("Schema", SCHEMA);
    }

    @Override
    public void readFromNBT(NBTTagCompound root) {
        try {
            bonds = decode(root);
            cursorSnapshot = false;
            readFailure = null;
        } catch (RuntimeException | LinkageError error) {
            // Explicit reloads report failure to their caller and retain the previously complete map.
            if (available()) throw error;
            readFailure = error;
        }
    }

    private Map<UUID, Bond> decode(NBTTagCompound root) {
        if (root.hasKey("Schema")
            && (!root.hasKey("Schema", 3) || root.getInteger("Schema") < 0 || root.getInteger("Schema") > SCHEMA))
            throw new IllegalStateException("Unsupported gtit_latte save version");
        if (!(root.getTag("Companions") instanceof NBTTagList list)
            || list.tagCount() > 0 && list.func_150303_d() != 10)
            throw new IllegalStateException("Invalid gtit_latte companion list");
        Map<UUID, Bond> decoded = new LinkedHashMap<>();
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound tag = list.getCompoundTagAt(i);
            if (!tag.hasKey("Most", 4) || !tag.hasKey("Least", 4))
                throw new IllegalStateException("Missing gtit_latte owner at entry " + i);
            UUID owner = new UUID(tag.getLong("Most"), tag.getLong("Least"));
            Bond b = new Bond(owner, this);
            if (decoded.putIfAbsent(owner, b) != null)
                throw new IllegalStateException("Repeated gtit_latte owner at entry " + i);
            b.read(tag);
        }
        return decoded;
    }

    static final class Bond {

        final UUID owner;
        final LatteLedger ledger;
        final LatteGrowth growth = new LatteGrowth();
        final LatteLife life;
        final LatteHunger hunger = new LatteHunger();
        // Keep Gear0 for the first charm and Gear1..4 for vanilla armor. Appended slots live in the pack.
        final ItemStack[] gear = new ItemStack[5];
        final LattePack pack;
        boolean pickup;
        int counterTicks;
        boolean stay;
        // AutoStay reuses the position fields, but can never turn into a manual order on login.
        boolean autoStay;
        String ownerName = "";
        // Legacy transient instructions only. A manual order remains durable even without a Forge lease.
        boolean temporarySeat;
        float seatYaw;
        boolean mounted = true;
        boolean camera;
        boolean wardDisabled;
        int voice;
        int dimension;
        double x;
        double y;
        double z;
        long rescue;
        // A rescue temporarily changes Stay to follow. Dim/X/Y/Z and SeatYaw still describe the original seat.
        long returnAt;
        long meal;
        long affection;
        long exercise;
        long travel;
        long nextNeglect;
        long mimicReadyAt;

        Bond(UUID owner, LatteLedger ledger) {
            this.owner = owner;
            this.ledger = ledger;
            life = new LatteLife(owner, growth);
            pack = new LattePack(this);
        }

        void changed() {
            ledger.markDirty();
        }

        void online(String name) {
            if (!autoStay && ownerName.equals(name)) return;
            ownerName = name;
            autoStay = false;
            changed();
        }

        boolean manualPost() {
            return !temporarySeat && (stay || returnAt > 0);
        }

        void park(int dim, double px, double py, double pz, float yaw) {
            if (manualPost()) return;
            autoStay = true;
            seatYaw = heading(yaw);
            place(dim, px, py, pz);
        }

        /** A real wound restarts the quiet interval even if the owner disconnects before the next AI tick. */
        void extendReturn(long time) {
            if (returnAt <= 0 || returnAt >= time + LattePresence.CALM) return;
            returnAt = time + LattePresence.CALM;
            changed();
        }

        static float heading(float yaw) {
            if (!Float.isFinite(yaw)) return 0;
            float degrees = yaw % 360F;
            return degrees == 0 ? 0 : degrees;
        }

        void place(int dim, double px, double py, double pz) {
            dimension = dim;
            x = px;
            y = py;
            z = pz;
            changed();
        }

        boolean charm(LatteCharm.Kind kind) {
            return pack.hasCharm(kind, -1);
        }

        int armor() {
            int points = 0;
            for (int i = 1; i < gear.length; i++) {
                if (gear[i] != null && gear[i].getItem() instanceof ItemArmor piece) points += piece.damageReduceAmount;
            }
            return Math.min(20, points);
        }

        NBTTagCompound write() {
            return write(pack);
        }

        private NBTTagCompound write(LattePack saved) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setLong("Most", owner.getMostSignificantBits());
            tag.setLong("Least", owner.getLeastSignificantBits());
            tag.setInteger("Bond", growth.bond);
            tag.setInteger("Mood", growth.mood);
            tag.setTag("Life", life.write());
            hunger.write(tag);
            tag.setInteger("Experience", growth.experience);
            tag.setInteger("Journey", growth.journey);
            tag.setInteger("Care", growth.care);
            tag.setInteger("LastMemory", growth.lastMemory);
            tag.setBoolean("PendingMemory", growth.pending);
            tag.setInteger("Memories", growth.memories);
            if (growth.album.size() > 0) tag.setIntArray("Album", growth.album.encoded());
            tag.setLong("Neglect", nextNeglect);
            tag.setLong("MimicReadyAt", mimicReadyAt);
            tag.setInteger("Power", growth.power);
            tag.setInteger("Guard", growth.guard);
            tag.setInteger("Agility", growth.agility);
            tag.setInteger("Training", growth.training.ordinal());
            tag.setInteger("Trial", growth.trial.ordinal());
            tag.setInteger("Health", growth.health);
            tag.setInteger("TargetX", growth.targetX);
            tag.setInteger("TargetZ", growth.targetZ);
            tag.setBoolean("Stay", stay && !temporarySeat);
            if (autoStay && !manualPost()) tag.setBoolean("AutoStay", true);
            if (!ownerName.isEmpty()) tag.setString("OwnerName", ownerName);
            tag.setFloat("SeatYaw", heading(seatYaw));
            tag.setBoolean("Mounted", mounted);
            tag.setBoolean("Camera", camera);
            if (wardDisabled) tag.setBoolean("WardDisabled", true);
            tag.setInteger("Voice", voice);
            tag.setInteger("Dim", dimension);
            tag.setDouble("X", x);
            tag.setDouble("Y", y);
            tag.setDouble("Z", z);
            tag.setLong("Rescue", rescue);
            if (!stay && !temporarySeat && returnAt > 0) tag.setLong("ReturnAt", returnAt);
            tag.setLong("Meal", meal);
            tag.setLong("Pet", affection);
            tag.setLong("Exercise", exercise);
            tag.setLong("Travel", travel);
            for (int i = 0; i < gear.length; i++) saved.writeSlot(tag, "Gear" + i, i);
            tag.setInteger("Learned", growth.unlocked);
            tag.setInteger("Pinned", growth.pinned);
            tag.setInteger("Focus", growth.focus);
            tag.setInteger("Company", growth.progress);
            tag.setBoolean("Pickup", pickup);
            tag.setInteger("CounterTicks", counterTicks);
            saved.write(tag);
            return tag;
        }

        void read(NBTTagCompound tag) {
            hunger.read(tag);
            growth.bond = tag.hasKey("Bond") ? bounded(tag, "Bond", LatteGrowth.MAX_BOND) : 50;
            growth.mood = tag.hasKey("Mood", 3) ? bounded(tag, "Mood", LatteGrowth.MAX) : 50;
            growth.experience = bounded(tag, "Experience", LatteGrowth.MAX);
            growth.journey = bounded(tag, "Journey", 255);
            growth.care = LatteGrowth.readEvents(tag.getInteger("Care"));
            growth.lastMemory = LatteGrowth.readEvents(tag.getInteger("LastMemory"));
            growth.memories = Math.max(0, tag.getInteger("Memories"));
            growth.album = readAlbum(tag, growth.memories);
            nextNeglect = tag.getLong("Neglect");
            mimicReadyAt = Math.max(0, tag.getLong("MimicReadyAt"));
            growth.power = LatteGrowth.clip(tag.getInteger("Power"));
            growth.guard = LatteGrowth.clip(tag.getInteger("Guard"));
            growth.agility = LatteGrowth.clip(tag.getInteger("Agility"));
            int trial = tag.getInteger("Trial");
            int training = tag.getInteger("Training");
            // Former temporary forms could override a different underlying Training value.
            boolean retiredForm = trial == 4 || trial == 5 || trial == 1 && tag.getBoolean("DefendingCrown");
            growth.training = retiredForm || retired(training) ? Form.SOLDIER
                : LatteGrowth.read(Form.values(), training);
            growth.trial = trial == 1 ? Trial.DUET : Trial.NONE;
            int learned = tag.getInteger("Learned");
            int available = (learned & LatteGrowth.ALL) | 1 | LatteGrowth.bit(growth.training);
            if ((learned & (1 << 3 | 1 << 4)) != 0) available |= LatteGrowth.bit(Form.SOLDIER);
            if ((available & LatteGrowth.bit(Form.SOLDIER)) != 0) available |= LatteGrowth.bit(Form.COMPANION);
            growth.unlocked = available;
            int style = tag.hasKey("Pinned") ? tag.getInteger("Pinned") : -1;
            if (retired(style)) style = Form.SOLDIER.ordinal();
            growth.pinned = style >= 0 && style < Form.values().length && (available & 1 << style) != 0 ? style : -1;
            growth.focus = bounded(tag, "Focus", 3);
            growth.progress = bounded(tag, "Company", 2 * LatteGrowth.HEART_UNITS);
            // Legacy saves never reserved a second hour. A surviving single page alone is not a claim.
            growth.pending = tag.getBoolean("PendingMemory") && growth.recording()
                && growth.progress < LatteGrowth.HEART_UNITS
                && growth.album.canComplete(growth.memories, growth.lastMemory);
            counterTicks = bounded(tag, "CounterTicks", 19);
            pickup = tag.getBoolean("Pickup");
            growth.health = growth.trial.duelling() ? Math.max(1, bounded(tag, "Health", LatteGrowth.TABBY_HP)) : 0;
            growth.targetX = tag.hasKey("TargetX") ? tag.getInteger("TargetX") : LatteGrowth.NO_CLUE;
            growth.targetZ = tag.hasKey("TargetZ") ? tag.getInteger("TargetZ") : LatteGrowth.NO_CLUE;
            stay = tag.getBoolean("Stay");
            temporarySeat = false;
            seatYaw = heading(tag.getFloat("SeatYaw"));
            mounted = tag.getBoolean("Mounted");
            camera = tag.getBoolean("Camera");
            wardDisabled = tag.getBoolean("WardDisabled");
            voice = tag.getInteger("Voice") == 2 ? 2 : 0;
            dimension = tag.getInteger("Dim");
            x = tag.getDouble("X");
            y = tag.getDouble("Y");
            z = tag.getDouble("Z");
            rescue = tag.getLong("Rescue");
            returnAt = stay || growth.trial.busy() || !tag.hasKey("ReturnAt", 4) ? 0
                : Math.max(0, tag.getLong("ReturnAt"));
            autoStay = !manualPost() && tag.getBoolean("AutoStay");
            ownerName = tag.getString("OwnerName");
            meal = tag.getLong("Meal");
            affection = tag.getLong("Pet");
            exercise = tag.getLong("Exercise");
            travel = tag.getLong("Travel");
            for (int i = 0; i < gear.length; i++) gear[i] = pack.readSlot(tag, "Gear" + i, i);
            pack.read(tag);
            life.read(tag.getCompoundTag("Life"));
            if (!tag.hasKey("Life", 10)) life.restore(this);
        }

        private static boolean retired(int form) {
            return form == 3 || form == 4;
        }

        /** Migrate the three role bits only. Leave the source NBT and all other album validation intact. */
        private static LatteAlbum readAlbum(NBTTagCompound tag, int memories) {
            int[] pages = tag.getIntArray("Album");
            if (pages.length > LatteAlbum.PAGES * 2) return LatteAlbum.EMPTY;
            pages = pages.clone();
            for (int i = 1; i < pages.length; i += 2) {
                if (retired((pages[i] >>> 4) & 7)) pages[i] = (pages[i] & ~(7 << 4)) | (Form.SOLDIER.ordinal() << 4);
            }
            return LatteAlbum.read(pages, memories);
        }

        private static int bounded(NBTTagCompound tag, String name, int ceiling) {
            return Math.min(ceiling, Math.max(0, tag.getInteger(name)));
        }
    }
}
