// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LattePack.CHARM_COUNT;
import static com.miaokatze.gtit.latte.LattePack.OFFHAND;
import static com.miaokatze.gtit.latte.LattePack.charmSlot;

import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;

import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteCharm.Kind;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.testlab.ProbeContext;

/** Server-side hand interactions, additional equipment slots and the integrated client's matching loadout. */
final class LatteCharmProbe {

    private LatteCharmProbe() {}

    // The integrated tour equips the Star first. Dedicated server coverage starts with the Bell.
    static final GTITItemList[] EXTRAS = { GTITItemList.LatteBell, GTITItemList.LatteRibbon, GTITItemList.LatteMagnet,
        GTITItemList.LattePlume, GTITItemList.LatteKnot, GTITItemList.LattePearl, GTITItemList.LatteBasket,
        GTITItemList.LatteShield };

    static boolean trio(Bond bond) {
        return bond.charm(Kind.BELL) && bond.charm(Kind.STAR) && bond.charm(Kind.RIBBON);
    }

    static void wear(ProbeContext c, LatteSession s, ItemStack bell) {
        EntityPlayerMP owner = s.owner;
        LattePack pack = s.bond.pack;
        ItemStack star = c.mark(GTITItemList.LatteStar.get(1));
        ItemStack ribbon = c.mark(GTITItemList.LatteRibbon.get(1));
        owner.inventory.setInventorySlotContents(0, star);
        s.actions.run(Action.EQUIP);
        c.check(
            "second-charm",
            owner.getHeldItem() == null && pack.getStackInSlot(0) == bell && pack.getStackInSlot(36) == star,
            "A second charm uses the first free extension without displacing the original bell");
        owner.inventory.setInventorySlotContents(0, ribbon);
        s.actions.run(Action.EQUIP);
        c.check(
            "three-charms",
            owner.getHeldItem() == null && pack.getStackInSlot(37) == ribbon && trio(s.bond),
            "Bell, Star and Ribbon all apply in the same session");
        ItemStack duplicate = bell.copy()
            .setStackDisplayName("Another bell");
        owner.inventory.setInventorySlotContents(0, duplicate);
        s.actions.run(Action.EQUIP);
        c.check(
            "duplicate-charm",
            owner.getHeldItem() == duplicate && pack.getStackInSlot(0) == bell
                && pack.emptyCharmSlot() == 38
                && pack.insert(38, duplicate, true) == duplicate
                && pack.insert(38, duplicate, false) == duplicate
                && pack.getStackInSlot(38) == null
                && trio(s.bond),
            "A renamed duplicate stays in hand even with five free slots, including direct and simulated insertion");
    }

    static void clearTrio(ProbeContext c, LatteSession s) {
        s.actions.run(Action.CHARM);
        for (int i = 1; i < 3; i++) {
            ItemStack stack = s.bond.pack.extract(charmSlot(i), 1, false);
            int free = s.owner.inventory.getFirstEmptyStack();
            if (free < 0 || stack == null) throw new IllegalStateException("Missing returned charm " + i);
            s.owner.inventory.setInventorySlotContents(free, stack);
        }
        c.check(
            "remove-charms",
            !s.bond.charm(Kind.BELL) && !s.bond.charm(Kind.STAR) && !s.bond.charm(Kind.RIBBON),
            "Unequipped charms do not affect the subsequent combat probe");
    }

    static boolean full(Bond bond) {
        LattePack pack = bond.pack;
        ItemStack shield = pack.getStackInSlot(OFFHAND);
        if (CHARM_COUNT != 8 || OFFHAND != 43
            || LattePack.SIZE != 44
            || pack.emptyCharmSlot() != -1
            || shield == null
            || shield.getItem() != GTITItemList.LatteShield.getItem()
            || !trio(bond)) return false;
        for (int i = 0; i < CHARM_COUNT; i++) {
            int slot = charmSlot(i);
            ItemStack stack = pack.getStackInSlot(slot);
            if (slot != (i == 0 ? 0 : 35 + i) || stack == null
                || stack.stackSize != 1
                || !(stack.getItem() instanceof LatteCharm charm)
                || !bond.charm(charm.kind)
                || pack.hasCharm(charm.kind, slot)) return false;
        }
        return true;
    }

    static void fill(ProbeContext c, LatteSession s, LatteContainer book) {
        EntityPlayerMP player = s.owner;
        ItemStack shield = c.mark(GTITItemList.LatteShield.get(1));
        c.check(
            "offhand-filter",
            book.insertItem(LattePack.MELEE, shield, false) == shield
                && !s.bond.pack.accepts(OFFHAND, new ItemStack(Items.iron_sword))
                && book.insertItem(OFFHAND, shield, false) == null,
            "The real shield can only enter the offhand equipment slot");
        checkShield(c, s);
        for (int i = 0; i < CHARM_COUNT; i++) {
            ItemStack sample = i == 0 ? GTITItemList.LatteStar.get(1) : EXTRAS[i - 1].get(1);
            if (book.insertItem(charmSlot(i), c.mark(sample), false) != null)
                throw new IllegalStateException("Charm rejected at " + i);
        }
        NBTTagCompound before = s.bond.write();
        ItemStack hand = player.getHeldItem();
        ItemStack ninth = c.mark(GTITItemList.LatteDew.get(1));
        try {
            player.inventory.setInventorySlotContents(0, ninth);
            s.actions.run(Action.EQUIP);
            c.check(
                "full-charm-hand",
                player.getHeldItem() == ninth && full(s.bond) && before.equals(s.bond.write()),
                "A ninth distinct charm cannot silently replace a worn one");
        } finally {
            player.inventory.setInventorySlotContents(0, hand);
        }
        Bond copy = new LatteLedger("charm-loadout").adopt(s.bond.owner);
        copy.read(before);
        c.check(
            "all-charms-reload",
            full(copy) && before.equals(copy.write()),
            "Eight charms and shield; correct identities=" + full(copy)
                + LatteNativeScenario.differences(before, copy.write()));
    }

    private static void checkShield(ProbeContext c, LatteSession s) {
        LatteActor actor = s.body;
        ItemStack shield = s.bond.pack.getStackInSlot(OFFHAND);
        EntityZombie foe = new EntityZombie(c.world());
        float oldYaw = actor.rotationYaw;
        try {
            actor.rotationYaw = 0;
            checkOtherPlayer(c, actor, shield);
            foe.setPosition(actor.posX, actor.posY, actor.posZ - 2);
            boolean rear = LatteShield.block(actor, DamageSource.causeMobDamage(foe));
            foe.setPosition(actor.posX, actor.posY, actor.posZ + 2);
            EntityArrow behind = new EntityArrow(c.world());
            behind.shootingEntity = foe;
            behind.setPosition(actor.posX, actor.posY + 1, actor.posZ - 1);
            behind.motionZ = 1;
            c.check(
                "offhand-rear-arrow",
                !LatteShield.block(actor, DamageSource.causeArrowDamage(behind, foe)) && shield.getItemDamage() == 0,
                "An incoming arrow from behind bypassed the shield even after its shooter moved in front");
            behind.setDead();
            boolean magic = LatteShield.block(
                actor,
                DamageSource.causeMobDamage(foe)
                    .setMagicDamage());
            c.check(
                "offhand-direction",
                !rear && !magic
                    && shield.getItemDamage() == 0
                    && LatteShield.block(actor, DamageSource.causeMobDamage(foe))
                    && shield.getItemDamage() == 1,
                "Rear and magic damage bypass the shield, one frontal block costs exactly one durability");
        } finally {
            actor.rotationYaw = oldYaw;
            foe.setDead();
        }
    }

    private static void checkOtherPlayer(ProbeContext c, LatteActor actor, ItemStack shield) {
        EntityPlayerMP visitor = c.player("other");
        visitor.setPosition(actor.posX, actor.posY, actor.posZ + 2);
        EntityArrow arrow = new EntityArrow(c.world());
        arrow.shootingEntity = visitor;
        arrow.setPosition(visitor.posX, visitor.posY + 1, visitor.posZ);
        ItemStack before = shield.copy();
        float health = actor.getHealth();
        int immune = actor.hurtResistantTime;
        int hurt = actor.hurtTime;
        try {
            actor.hurtResistantTime = 0;
            boolean blocked = !actor.attackEntityFrom(DamageSource.causePlayerDamage(visitor), 5)
                && actor.hurtResistantTime == 0
                && actor.hurtTime == hurt;
            actor.hurtResistantTime = 0;
            boolean ignored = !actor.attackEntityFrom(DamageSource.causeArrowDamage(arrow, visitor), 5)
                && actor.hurtResistantTime == 0
                && actor.hurtTime == hurt;
            c.check(
                "offhand-other-player",
                blocked && ignored && actor.getHealth() == health && ItemStack.areItemStacksEqual(before, shield),
                "Another player's frontal attacks and arrows cost neither health nor shield durability");
        } finally {
            actor.hurtResistantTime = immune;
            arrow.setDead();
        }
    }

    static void empty(ProbeContext c, LatteSession s, LatteContainer book) {
        c.check(
            "charms-independent-of-bag",
            s.bond.pack.capacity() == 9 && full(s.bond),
            "Removing the bag with empty outer rows keeps every charm and shield accessible");
        for (int i = 0; i <= CHARM_COUNT; i++) {
            int slot = i == CHARM_COUNT ? OFFHAND : charmSlot(i);
            ItemStack removed = book.extractItem(slot, 1, false);
            int free = s.owner.inventory.getFirstEmptyStack();
            if (removed == null || removed.stackSize != 1 || free < 0 || s.bond.pack.getStackInSlot(slot) != null)
                throw new IllegalStateException("Failed to return equipment " + slot);
            s.owner.inventory.setInventorySlotContents(free, removed);
        }
    }
}
