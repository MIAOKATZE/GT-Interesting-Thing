// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LattePack.CARGO;
import static com.miaokatze.gtit.latte.LattePack.OFFHAND;

import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.gtit.latte.LatteGrowth.Trial;
import com.miaokatze.gtit.testlab.ProbeContext;

/** Only disposable owners are admitted. The hunger clock is seeded through its regular save format. */
final class LatteHungerProbe {

    private LatteHungerProbe() {}

    static void level(LatteHunger hunger, int value) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("Hunger", value);
        hunger.read(tag);
    }

    /** The disposable tour skips the minutes between meals. Leave room without triggering auto-eating. */
    static void nextMeal(LatteSession session) {
        session.bond.meal = 0;
        level(session.bond.hunger, 18);
    }

    static void fill(LatteSession session) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("Hunger", 20);
        tag.setInteger("HungerReserve", 4);
        session.bond.hunger.read(tag);
        session.bond.meal = 0;
    }

    static void run(ProbeContext c, LatteSession s) {
        LattePack pack = s.bond.pack;
        LatteHunger hunger = s.bond.hunger;
        LatteGrowth g = s.growth;
        if (pack.getStackInSlot(OFFHAND) != null || pack.getStackInSlot(CARGO) != null)
            throw new IllegalStateException("Unexpected meal fixture inventory");
        NBTTagCompound saved = new NBTTagCompound();
        hunger.write(saved);
        Trial previous = g.trial;
        int care = g.care, progress = g.progress, bond = g.bond;
        int memories = g.memories, xp = g.experience;
        long time = s.now();
        EntityZombie hostile = new EntityZombie(c.world());
        var priorThreat = s.threat;
        try {
            hunger.read(new NBTTagCompound());
            c.check(
                "hunger-default",
                hunger.level() == 20 && !LatteHunger.edible(new ItemStack(Items.rotten_flesh))
                    && !LatteHunger.edible(new ItemStack(Items.fish, 1, 3)),
                "Older saves start full and unsafe food is not an automatic snack");
            for (LatteCafe.Kind k : LatteCafe.Kind.values()) {
                ItemStack snack = c.mark(new ItemStack(LatteCafe.item(k)));
                c.check(
                    "cafe-" + k.id(),
                    LatteCafe.kind(snack) == k && LatteHunger.edible(snack) == (k.nutrition() > 0),
                    "Only finished snacks are food");
            }
            // A manual meal would immediately settle a memory. Self-feeding must not do so.
            g.bond = 58;
            g.care = LatteGrowth.PET;
            g.progress = LatteGrowth.HEART_UNITS;
            g.trial = Trial.NONE;
            s.threat = null;
            ItemStack apple = c.mark(new ItemStack(Items.apple));
            ItemStack snack = c.mark(GTITItemList.LatteWafer.get(2));
            pack.set(OFFHAND, apple);
            pack.set(CARGO, snack);
            level(hunger, 15);
            hunger.tick(s, time, true);
            c.check(
                "hunger-fifteen",
                pack.getStackInSlot(OFFHAND) == apple && hunger.level() == 15,
                "A level above the threshold does not spend a serving");
            level(hunger, 14);
            s.threat = hostile;
            hunger.tick(s, time, true);
            s.threat = null;
            g.trial = Trial.DUET;
            hunger.tick(s, time, true);
            g.trial = Trial.NONE;
            hunger.tick(s, time, false);
            c.check(
                "hunger-in-combat",
                pack.getStackInSlot(OFFHAND) == apple && snack.stackSize == 2 && hunger.level() == 14,
                "Enemies, a duel and a busy animation each prevent eating");
            hunger.tick(s, time, true);
            c.check(
                "hunger-offhand",
                hunger.level() == 18 && pack.getStackInSlot(OFFHAND) == null
                    && pack.getStackInSlot(CARGO).stackSize == 2,
                "At 14 an offhand apple is eaten before cargo");
            ItemStack shield = c.mark(GTITItemList.LatteShield.get(1));
            pack.set(OFFHAND, shield);
            level(hunger, 10);
            hunger.tick(s, time, true);
            hunger.tick(s, time + 1, true);
            c.check(
                "hunger-behind-shield",
                pack.getStackInSlot(OFFHAND) == shield && shield.getItemDamage() == 0
                    && pack.getStackInSlot(CARGO).stackSize == 1
                    && hunger.level() == 13,
                "One wafer from cargo leaves the real shield untouched and does not repeat next tick");
            c.check(
                "hunger-no-memory",
                g.bond == 58 && g.care == LatteGrowth.PET
                    && g.progress == LatteGrowth.HEART_UNITS
                    && g.memories == memories
                    && g.experience == xp,
                "Self-feeding grants no owner affection, care event, memory or experience");
            NBTTagCompound hungerTag = new NBTTagCompound();
            hunger.write(hungerTag);
            LatteHunger copy = new LatteHunger();
            copy.read(hungerTag);
            NBTTagCompound written = new NBTTagCompound();
            copy.write(written);
            c.check(
                "hunger-persistent",
                copy.level() == 13 && hungerTag.equals(written),
                "Hunger level and partial drain survive a save and reload");
            reserve(c, s);
        } finally {
            hostile.setDead();
            s.threat = priorThreat;
            hunger.read(saved);
            g.care = care;
            g.progress = progress;
            g.bond = bond;
            g.trial = previous;
            pack.set(OFFHAND, null);
            pack.set(CARGO, null);
        }
        bowls(c, s);
    }

    private static void reserve(ProbeContext c, LatteSession s) {
        LattePack pack = s.bond.pack;
        LatteHunger hunger = s.bond.hunger;
        boolean stay = s.bond.stay, mounted = s.bond.mounted;
        double x = s.owner.posX, y = s.owner.posY, z = s.owner.posZ;
        try {
            s.bond.stay = true;
            s.bond.mounted = false;
            s.owner.setPosition(s.body.posX + 10, s.body.posY, s.body.posZ);
            level(hunger, 14);
            ItemStack meal = c.mark(GTITItemList.LatteOnigiri.get(1));
            pack.set(CARGO, meal);
            NBTTagCompound before = new NBTTagCompound();
            hunger.write(before);
            hunger.tick(s, s.now(), true);
            NBTTagCompound paused = new NBTTagCompound();
            hunger.write(paused);
            c.check(
                "hunger-away",
                !s.canManage() && before.equals(paused) && pack.getStackInSlot(CARGO) == meal,
                "A distant unmounted companion waiting at home neither burns food nor spends a serving");
            s.bond.mounted = true;
            hunger.tick(s, s.now(), true);
            NBTTagCompound full = new NBTTagCompound();
            hunger.write(full);
            c.check(
                "hunger-reserve",
                hunger.level() == 20 && pack.getStackInSlot(CARGO) == null && full.getInteger("HungerReserve") == 2,
                "Mounting resumes the clock and eating. An eight-point rice ball at fourteen saves two extra points");
            LatteHunger reloaded = new LatteHunger();
            boolean valid = true;
            for (int i = 0; i < 3; i++) {
                full.setInteger("HungerProgress", LatteHunger.POINT - 16);
                reloaded.read(full);
                valid &= reloaded.advance(false, false, false) == (i == 2);
                reloaded.write(full);
                valid &= reloaded.level() == (i == 2 ? 19 : 20)
                    && full.getInteger("HungerReserve") == Math.max(0, 1 - i);
            }
            c.check(
                "hunger-spend-reserve",
                valid,
                "After reload the first two drains use reserves and only the third changes the visible meter");
        } finally {
            s.owner.setPosition(x, y, z);
            s.bond.stay = stay;
            s.bond.mounted = mounted;
        }
    }

    private static void bowls(ProbeContext c, LatteSession s) {
        LattePack pack = new LatteLedger("snack-bowls").adopt(s.bond.owner).pack;
        ItemStack stew = c.mark(new ItemStack(Items.mushroom_stew));
        pack.set(OFFHAND, stew);
        for (int i = 0; i < pack.capacity(); i++) pack.set(CARGO + i, c.mark(new ItemStack(Items.coal, 64)));
        c.check(
            "bowl-full",
            pack.takeFood() == null && pack.getStackInSlot(OFFHAND) == stew,
            "A full satchel cannot silently discard the bowl from an offhand stew");
        pack.set(CARGO, null);
        ItemStack meal = pack.takeFood();
        ItemStack bowl = pack.getStackInSlot(CARGO);
        c.check(
            "bowl-return",
            meal != null && meal.getItem() == Items.mushroom_stew
                && pack.getStackInSlot(OFFHAND) == null
                && bowl != null
                && bowl.getItem() == Items.bowl
                && bowl.stackSize == 1
                && pack.takeFood() == null,
            "One stew returns exactly one bowl to active cargo");
        ItemStack gift = c.mark(new ItemStack(Items.apple).setStackDisplayName("Keep"));
        pack.set(OFFHAND, gift);
        c.check(
            "hunger-named",
            pack.takeFood() == null && pack.getStackInSlot(OFFHAND) == gift,
            "Named food is not consumed automatically");
    }
}
