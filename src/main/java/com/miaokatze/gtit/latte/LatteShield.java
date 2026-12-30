// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.lang.invoke.MethodHandle;
import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;

import com.miaokatze.gtit.common.util.AuthoredTooltips;
import com.miaokatze.gtit.register.CreativeTabManager;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.util.GTModHandler;

/** Companion buckler. Other mods' shields retain their native durability and blocking checks. */
public final class LatteShield extends Item {

    // One durability point in GT's doDamageToItem convention.
    private static final int GUARD_EU = 100;

    public LatteShield() {
        setUnlocalizedName("latte_shield");
        setTextureName("gtit:latte/latte_shield");
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        setMaxStackSize(1);
        setMaxDamage(384);
    }

    @Override
    @SideOnly(Side.CLIENT)
    @SuppressWarnings("unchecked")
    public void addInformation(ItemStack stack, EntityPlayer player, List tooltip, boolean advanced) {
        AuthoredTooltips.append(stack, tooltip, "gtit:latte_shield");
    }

    private static final class OptionalShields {

        static final Class<?> TINKERS = lookup("gmail.Lance5057.items.Shield");
        static final Class<?> BATTLE = lookup("mods.battlegear2.api.shield.IShield");
        static final MethodHandle CAN_BLOCK = method("canBlock", boolean.class, ItemStack.class, DamageSource.class);
        static final MethodHandle ANGLE = method("getBlockAngle", float.class, ItemStack.class);
        static boolean warned;

        private static Class<?> lookup(String name) {
            try {
                return Class.forName(name, false, LatteShield.class.getClassLoader());
            } catch (ClassNotFoundException | LinkageError missing) {
                return null;
            }
        }

        private static MethodHandle method(String name, Class<?> result, Class<?>... args) {
            if (BATTLE == null) return null;
            try {
                return LatteWeapons.virtualMethod(BATTLE, name, result, args);
            } catch (ReflectiveOperationException | LinkageError error) {
                LatteWeapons.unavailable("Battlegear2", error);
                return null;
            }
        }
    }

    static boolean accepts(ItemStack stack) {
        if (stack == null || stack.stackSize != 1) return false;
        Item item = stack.getItem();
        return item instanceof LatteShield
            || OptionalShields.TINKERS != null && OptionalShields.TINKERS.isInstance(item)
            || OptionalShields.CAN_BLOCK != null && OptionalShields.ANGLE != null
                && OptionalShields.BATTLE.isInstance(item);
    }

    static boolean facing(double dx, double dz, float yaw, float angle) {
        if (!Float.isFinite(angle) || angle <= 0 || !Float.isFinite(yaw)) return false;
        double range = Math.hypot(dx, dz);
        if (!Double.isFinite(range) || range < 1e-5) return false;
        double radians = Math.toRadians(yaw);
        double dot = (-Math.sin(radians) * dx + Math.cos(radians) * dz) / range;
        return dot + 1e-7 >= Math.cos(Math.toRadians(Math.min(angle, 90)));
    }

    /** A real projectile can arrive after the archer has moved. Hitscan weapons only supply a shooter. */
    static boolean facing(Entity body, DamageSource source, float angle) {
        Entity attacker = source.getEntity();
        if (attacker == body) return false;
        Entity direct = source.getSourceOfDamage();
        if (source.isProjectile() && direct != null && !(direct instanceof EntityLivingBase))
            return direct.worldObj == body.worldObj
                && facing(-direct.motionX, -direct.motionZ, body.rotationYaw, angle);
        return attacker != null && attacker.worldObj == body.worldObj
            && facing(attacker.posX - body.posX, attacker.posZ - body.posZ, body.rotationYaw, angle);
    }

    static boolean block(LatteActor body, DamageSource source) {
        LattePack pack = body.session.bond.pack;
        ItemStack stack = pack.getStackInSlot(LattePack.OFFHAND);
        if (!accepts(stack) || source.isUnblockable()
            || source.isMagicDamage()
            || source.isFireDamage()
            || source.isExplosion()) return false;
        Item shield = stack.getItem();
        boolean preserve = body.session.bond.charm(LatteCharm.Kind.PRESERVE);
        try {
            boolean battle = OptionalShields.BATTLE != null && OptionalShields.BATTLE.isInstance(shield);
            float angle = battle ? (float) OptionalShields.ANGLE.invoke(shield, stack) : 60;
            if (!facing(body, source, angle)) return false;
            if (battle && !(boolean) OptionalShields.CAN_BLOCK.invoke(shield, stack, source)) return false;
            boolean tinkers = OptionalShields.TINKERS != null && OptionalShields.TINKERS.isInstance(shield);
            if (tinkers && !LatteTinkers.usable(stack)) return false;
            if (tinkers) {
                if (!preserve && !LatteTinkers.block(body, stack)) return false;
            } else if (battle && GTModHandler.isElectricItem(stack)) {
                if (!GTModHandler.canUseElectricItem(stack, GUARD_EU)) return false;
                if (!preserve
                    && GTModHandler.dischargeElectricItem(stack, GUARD_EU, Integer.MAX_VALUE, true, false, true)
                        < GUARD_EU)
                    return false;
            } else if (!preserve) stack.damageItem(1, body);
            body.combat(LatteActor.Beat.GUARD, stack);
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError vm) throw vm;
            if (error instanceof ThreadDeath fatal) throw fatal;
            if (!OptionalShields.warned) {
                OptionalShields.warned = true;
                LatteWeapons.unavailable("Latte shield", error);
            }
            return false;
        }
        if (!preserve) pack.used(LattePack.OFFHAND);
        body.worldObj.playSoundAtEntity(body, "random.anvil_land", .16F, 1.7F);
        return true;
    }
}
