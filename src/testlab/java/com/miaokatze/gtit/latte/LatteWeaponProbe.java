// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LattePack.*;

import net.minecraft.entity.Entity;
import net.minecraft.entity.monster.EntitySkeleton;
import net.minecraft.entity.passive.EntityCow;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;

import com.miaokatze.gtit.latte.LatteWeapons.Fire;
import com.miaokatze.gtit.latte.LatteWeapons.Kind;
import com.miaokatze.gtit.latte.LatteWeapons.Shot;
import com.miaokatze.gtit.testlab.ProbeContext;
import com.miaokatze.miaokatzecore.api.firearm.Firearms;
import com.miaokatze.miaokatzecore.api.firearm.MiaoGun;
import com.miaokatze.miaokatzecore.api.firearm.MobFirearms;
import com.miaokatze.miaokatzecore.testlab.LabWorldPolicy;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.registry.GameRegistry;

/** Testlab-only. All projectiles are removed synchronously before their first world tick. */
public final class LatteWeaponProbe {

    private static final String CARBINE = "testlab_latte_carbine";
    private static final String ROUND = "testlab_latte_round";
    private static Firearms firearms;

    /** Only the enabled Testlab replacement package registers the probe, on both physical sides during preInit. */
    public static void registerCarbine() {
        firearms = MiaoGun.builder("gtit")
            .ammo(ROUND, new ItemStack(Items.dye, 1, 4).setStackDisplayName("Testlab round"))
            .gun(CARBINE, ROUND, 6, 300, 5, 40)
            .register();
    }

    private final LatteSession session;
    private Entity projectile;
    private boolean veto, replace;

    private LatteWeaponProbe(LatteSession s) {
        session = s;
    }

    /** Real world time gates the second pull; neither the world clock nor gun NBT is edited by this probe. */
    static final class Carbine {

        private final LatteSession s;
        private final ProbeContext c;
        private final ItemStack gun, rounds;
        private final long loadedAt;

        Carbine(ProbeContext c, LatteSession s) {
            this.c = c;
            this.s = s;
            gun = c.mark(firearms.stack(CARBINE));
            // This external sample has exact NBT. A test marker would make it incompatible.
            rounds = firearms.stack(ROUND);
            rounds.stackSize = 9;
            loadedAt = c.world()
                .getTotalWorldTime();
            check(false);
        }

        boolean ready() {
            if (c.world()
                .getTotalWorldTime() - loadedAt < 20) return false;
            check(true);
            return true;
        }

        private void check(boolean shooting) {
            LattePack pack = s.bond.pack;
            LatteActor body = s.body;
            double x = body.posX, y = body.posY, z = body.posZ;
            float yaw = body.rotationYaw, head = body.rotationYawHead, pitch = body.rotationPitch;
            LattePose pose = body.pose();
            EntitySkeleton enemy = new EntitySkeleton(c.world());
            EntityCow ally = new EntityCow(c.world());
            ItemStack wrong = new ItemStack(Items.dye, 3, 4);
            ItemStack arrows = c.mark(new ItemStack(Items.arrow, 3));
            long now = c.world()
                .getTotalWorldTime();
            int[] slots = { AMMO, CARGO, CARGO + 1, CARGO + 2 };
            for (int slot : slots) {
                if (pack.getStackInSlot(slot) != null) throw new IllegalStateException("Occupied fixture slot " + slot);
            }
            try {
                body.setPosition(c.x(5) + .5, c.y(2), c.z(5) + .5);
                enemy.setPosition(c.x(11) + .5, c.y(2), c.z(5) + .5);
                // Only this explicitly owned hostile may spawn in the isolated dimension.
                LabWorldPolicy.withFixtureSpawns(
                    () -> {
                        if (!c.world()
                            .spawnEntityInWorld(enemy)) throw new IllegalStateException("Missing gun target");
                    });
                float hp = enemy.getHealth();
                pack.set(AMMO, arrows);
                pack.set(CARGO, gun);
                pack.set(CARGO + 1, wrong);
                pack.set(CARGO + 2, rounds);
                s.weapons.reset();
                if (!shooting) {
                    LatteLoadout selected = LatteLoadout.ranged(pack);
                    c.check(
                        "core-gun-pair",
                        pack.accepts(RANGED, gun) && pack.accepts(AMMO, rounds)
                            && !MobFirearms.accepts(gun, wrong)
                            && selected != null
                            && selected.weapon == gun
                            && selected.ammo == rounds,
                        "The registered gun finds its exact external cartridge beyond wrong tags and unrelated arrows");
                } else {
                    ally.setPosition(c.x(8) + .5, c.y(2), c.z(5) + .5);
                    if (!c.world()
                        .spawnEntityInWorld(ally)) throw new IllegalStateException("Missing friendly fixture");
                    float healthy = ally.getHealth();
                    c.check(
                        "core-gun-obstructed",
                        !s.weapons.ranged(s, enemy, now) && !s.weapons.ranged(s, enemy, now + 4)
                            && ally.getHealth() == healthy
                            && enemy.getHealth() == hp
                            && firearms.loaded(gun) == 6,
                        "A friendly in front of the muzzle blocks the trigger without spending ammunition");
                    ally.setPosition(c.x(8) + .5, c.y(2), c.z(9) + .5);
                    s.weapons.reset();
                }
                boolean used = s.weapons.ranged(s, enemy, now) && s.weapons.ranged(s, enemy, now + 4);
                boolean stock = arrows.stackSize == 3 && wrong.stackSize == 3
                    && rounds.stackSize == 3
                    && pack.getStackInSlot(CARGO) == gun
                    && pack.getStackInSlot(CARGO + 2) == rounds;
                if (!shooting) {
                    c.check(
                        "core-gun-reload",
                        used && stock
                            && firearms.loaded(gun) == 6
                            && enemy.getHealth() == hp
                            && MobFirearms.prepare(gun.copy(), null, now + 19) == null,
                        "A six-round reload takes six of nine from cargo and cannot also hit or fire early");
                } else {
                    c.check(
                        "core-gun-ray",
                        used && stock
                            && firearms.loaded(gun) == 5
                            && enemy.getHealth() < hp
                            && enemy.getAITarget() == body
                            && MobFirearms.prepare(gun.copy(), null, now) == null,
                        "A paid shot traces to the hostile with Latte as attacker, consuming only one loaded round");
                }
            } finally {
                enemy.setDead();
                ally.setDead();
                for (int slot : slots) pack.set(slot, null);
                s.weapons.reset();
                body.setPosition(x, y, z);
                body.rotationYaw = yaw;
                body.rotationYawHead = head;
                body.rotationPitch = pitch;
                body.pose(pose);
            }
        }
    }

    @SubscribeEvent
    public void capture(EntityJoinWorldEvent e) {
        if (e.world != session.body.worldObj) return;
        if (e.entity instanceof EntityArrow arrow && arrow.shootingEntity == session.body || e.entity.getClass()
            .getName()
            .equals("com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile")
            && e.entity.getEntityData()
                .getBoolean("gtit.latte.shot")) {
            projectile = e.entity;
            if (veto) e.setCanceled(true);
            if (replace) {
                LattePack pack = session.bond.pack;
                pack.set(
                    AMMO,
                    pack.getStackInSlot(AMMO)
                        .copy());
            }
        }
    }

    private void discard() {
        if (projectile != null) projectile.setDead();
        projectile = null;
    }

    static void run(ProbeContext c, LatteSession s) {
        LatteActor cat = s.body;
        LattePack pack = s.bond.pack;
        ItemStack hand = pack.getStackInSlot(MELEE), bow = pack.getStackInSlot(RANGED),
            ammo = pack.getStackInSlot(AMMO);
        LatteWeaponProbe probe = new LatteWeaponProbe(s);
        double x = cat.posX, y = cat.posY, z = cat.posZ;
        float yaw = cat.rotationYaw, head = cat.rotationYawHead, pitch = cat.rotationPitch;
        LattePose pose = cat.pose();
        EntitySkeleton enemy = new EntitySkeleton(cat.worldObj);
        MinecraftForge.EVENT_BUS.register(probe);
        try {
            cat.setPosition(c.x(5) + .5, c.y(2), c.z(5) + .5);
            enemy.setPosition(c.x(7) + .5, c.y(2), c.z(5) + .5);
            pack.set(MELEE, c.mark(new ItemStack(Items.iron_sword)));
            float before = enemy.getHealth();
            s.weapons.melee(s, enemy, 1);
            c.check(
                "native-sword-hit",
                enemy.getHealth() < before && pack.getStackInSlot(MELEE)
                    .getItemDamage() == 1,
                "Companion used the real iron sword against a hostile creature");
            if (GameRegistry.findItem("TConstruct", "broadsword") != null) {
                ItemStack sword = sample(c, "broadsword");
                sword.getTagCompound()
                    .getCompoundTag("InfiTool")
                    .setInteger("Attack", 3);
                pack.set(MELEE, sword);
                enemy.setHealth(enemy.getMaxHealth());
                enemy.hurtResistantTime = 0;
                s.weapons.melee(s, enemy, 1);
                c.check(
                    "tconstruct-melee",
                    enemy.getHealth() < enemy.getMaxHealth() && sword.getTagCompound()
                        .getCompoundTag("InfiTool")
                        .getInteger("Damage") == 1,
                    "TConstruct AbilityHelper hit a hostile and applied tool wear");
            }
            enemy.setPosition(c.x(11) + .5, c.y(2), c.z(5) + .5);
            pack.set(RANGED, c.mark(new ItemStack(Items.bow)));
            pack.set(AMMO, c.mark(new ItemStack(Items.arrow, 2)));
            probe.checkLane(c, enemy);
            probe.veto = true;
            probe.fire(enemy, 20);
            c.check(
                "arrow-rollback",
                probe.projectile instanceof EntityArrow && probe.projectile.isDead
                    && pack.getStackInSlot(AMMO).stackSize == 2
                    && pack.getStackInSlot(RANGED)
                        .getItemDamage() == 0,
                "Cancelled spawn spent neither arrow nor wear");
            probe.veto = false;
            probe.replace = true;
            probe.fire(enemy, 20);
            probe.replace = false;
            c.check(
                "arrow-changed-slot",
                probe.projectile instanceof EntityArrow && probe.projectile.isDead
                    && pack.getStackInSlot(AMMO).stackSize == 2
                    && pack.getStackInSlot(RANGED)
                        .getItemDamage() == 0,
                "A changed ammunition slot invalidated the shot before it could hit anything");
            probe.fire(enemy, 20);
            c.check(
                "arrow-fired",
                probe.projectile instanceof EntityArrow arrow && arrow.shootingEntity == cat
                    && !arrow.isDead
                    && pack.getStackInSlot(AMMO).stackSize == 1
                    && pack.getStackInSlot(RANGED)
                        .getItemDamage() == 1,
                "The companion owns the arrow and spent exactly one round");
            if (probe.projectile instanceof EntityArrow arrow) {
                LivingAttackEvent friend = new LivingAttackEvent(s.owner, DamageSource.causeArrowDamage(arrow, cat), 1);
                s.weapons.protect(friend);
                c.check(
                    "arrow-owner-safe",
                    friend.isCanceled(),
                    "An arrow crossing the owner's path cannot damage them");
                LivingAttackEvent hostile = new LivingAttackEvent(enemy, DamageSource.causeArrowDamage(arrow, cat), 1);
                s.weapons.protect(hostile);
                c.check("arrow-hostile", !hostile.isCanceled(), "Hostile hits remain enabled");
            }
            probe.discard();
            probe.checkDuelCommit(c, enemy);
            probe.borrow(c, enemy);
            if (GameRegistry.findItem("TConstruct", "ShortBow") != null) {
                probe.tinker(c, enemy, "ShortBow", "ArrowAmmo", "ArrowEntity");
                probe.tinker(c, enemy, "LongBow", "ArrowAmmo", "ArrowEntity");
                probe.tinker(c, enemy, "Crossbow", "BoltAmmo", "BoltEntity");
                probe.loadedBolt(c, enemy);
                for (String weapon : new String[] { "Shuriken", "ThrowingKnife", "Javelin" })
                    probe.thrown(c, enemy, weapon);
            }
            if (GameRegistry.findItem("gtsr", "PortableLM12") != null) {
                probe.gun(c, enemy, "LM12", "Ammo762Pack", 72, 1);
                probe.gun(c, enemy, "T20", "Ammo20Pack", 52, 1);
                probe.gun(c, enemy, "QLZ04", "Ammo35Pack", 40, 12);
                probe.gun(c, enemy, "Singularity", "SteamEntangledSingularity", 100, 0);
            }
        } finally {
            MinecraftForge.EVENT_BUS.unregister(probe);
            probe.discard();
            enemy.setDead();
            s.weapons.reset();
            cat.setPosition(x, y, z);
            cat.rotationYaw = yaw;
            cat.rotationYawHead = head;
            cat.rotationPitch = pitch;
            cat.pose(pose);
            pack.set(MELEE, hand);
            pack.set(RANGED, bow);
            pack.set(AMMO, ammo);
        }
    }

    /** Observe the normal session's 4-tick decisions. Only target position is scripted. */
    static final class Switching {

        private final ProbeContext c;
        private final LatteSession s;
        private final LatteWeaponProbe observer;
        private final EntitySkeleton enemy;
        private final ItemStack sword, bow, arrows;
        private final ItemStack[] originals;
        private final int[] slots = { MELEE, RANGED, AMMO };
        private final long start;
        private boolean closed;

        Switching(ProbeContext c, LatteSession s) {
            this.c = c;
            this.s = s;
            s.owner.setPosition(c.x(3) + .5, c.y(2), c.z(13) + .5);
            s.appear(c.world(), c.x(5) + .5, c.y(2), c.z(13) + .5);
            enemy = new EntitySkeleton(c.world());
            enemy.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.maxHealth)
                .setBaseValue(200);
            enemy.setHealth(200);
            position(11);
            observer = new LatteWeaponProbe(s);
            LattePack pack = s.bond.pack;
            sword = c.mark(new ItemStack(Items.iron_sword));
            bow = c.mark(new ItemStack(Items.bow));
            arrows = c.mark(new ItemStack(Items.arrow, 3));
            originals = new ItemStack[slots.length];
            for (int i = 0; i < slots.length; i++) originals[i] = pack.getStackInSlot(slots[i]);
            MinecraftForge.EVENT_BUS.register(observer);
            c.onCleanup(this::close);
            pack.set(MELEE, sword);
            pack.set(RANGED, bow);
            pack.set(AMMO, arrows);
            s.weapons.reset();
            s.defend(enemy);
            start = (s.now() & ~3L) + 4;
        }

        private void position(int x) {
            enemy.setPosition(c.x(x) + .5, c.y(2), c.z(13) + .5);
        }

        boolean done(long time) {
            long age = time - start;
            if (age < 0 || age % 4 != 0) return false;
            if (age == 8) position(7);
            if (age == 12) {
                c.check(
                    "auto-melee",
                    s.threat == enemy && enemy.getHealth() < 200
                        && sword.getItemDamage() == 1
                        && arrows.stackSize == 3
                        && bow.getItemDamage() == 0
                        && observer.projectile == null,
                    "Six blocks to two interrupted a draw, target HP=" + enemy
                        .getHealth() + " sword wear=" + sword.getItemDamage() + " arrows=" + arrows.stackSize);
                position(11);
            }
            if (age == 32) c.check(
                "auto-new-draw",
                bow.getItemDamage() == 0 && arrows.stackSize == 3 && observer.projectile == null,
                "Backing away required a full new draw");
            if (age < 36) return false;
            c.check(
                "auto-ranged",
                s.threat == enemy && sword.getItemDamage() == 1
                    && bow.getItemDamage() == 1
                    && arrows.stackSize == 2
                    && observer.projectile instanceof EntityArrow arrow
                    && arrow.shootingEntity == s.body
                    && !arrow.isDead,
                "Back at six blocks, one owned arrow and one point of wear, remaining=" + arrows.stackSize);
            close();
            return true;
        }

        private void close() {
            if (closed) return;
            closed = true;
            MinecraftForge.EVENT_BUS.unregister(observer);
            observer.discard();
            s.weapons.reset();
            s.threat = null;
            enemy.setDead();
            for (int i = 0; i < slots.length; i++) s.bond.pack.set(slots[i], originals[i]);
        }
    }

    private void borrow(ProbeContext c, EntitySkeleton enemy) {
        LattePack pack = session.bond.pack;
        ItemStack assigned = c.mark(new ItemStack(Items.bow));
        ItemStack spare = c.mark(new ItemStack(Items.bow));
        ItemStack rounds = c.mark(new ItemStack(Items.arrow, 2));
        ItemStack sword = c.mark(new ItemStack(Items.iron_sword));
        ItemStack oldMelee = pack.getStackInSlot(MELEE);
        double x = enemy.posX, y = enemy.posY, z = enemy.posZ;
        for (int i = CARGO; i < CARGO + 3; i++) {
            if (pack.getStackInSlot(i) != null) throw new IllegalStateException("Occupied cargo fixture");
        }
        try {
            pack.set(RANGED, assigned);
            pack.set(AMMO, null);
            pack.set(CARGO, spare);
            pack.set(CARGO + 1, rounds);
            pack.set(CARGO + 2, sword);
            fire(enemy, 20);
            c.check(
                "cargo-ammo",
                projectile instanceof EntityArrow && assigned.getItemDamage() == 1
                    && spare.getItemDamage() == 0
                    && pack.getStackInSlot(CARGO + 1) == rounds
                    && rounds.stackSize == 1,
                "The player's assigned bow takes precedence and pays exactly one arrow from cargo");
            pack.set(RANGED, null);
            fire(enemy, 20);
            c.check(
                "cargo-bow",
                projectile instanceof EntityArrow && pack.getStackInSlot(RANGED) == null
                    && pack.getStackInSlot(CARGO) == spare
                    && spare.getItemDamage() == 1
                    && pack.getStackInSlot(CARGO + 1) == null
                    && !LatteWeapons.hasAmmo(pack),
                "Borrowing the spare wears it in place and clears the last arrow without moving either stack");
            discard();
            pack.set(MELEE, null);
            enemy.setPosition(c.x(7) + .5, c.y(2), c.z(5) + .5);
            enemy.hurtResistantTime = 0;
            enemy.setHealth(enemy.getMaxHealth());
            session.weapons.melee(session, enemy, 1);
            c.check(
                "cargo-sword",
                pack.getStackInSlot(MELEE) == null && pack.getStackInSlot(CARGO + 2) == sword
                    && sword.getItemDamage() == 1
                    && enemy.getHealth() < enemy.getMaxHealth(),
                "A melee attack borrows the sword and wears the real cargo stack");
        } finally {
            discard();
            pack.set(MELEE, oldMelee);
            for (int i = CARGO; i < CARGO + 3; i++) pack.set(i, null);
            enemy.setPosition(x, y, z);
            enemy.hurtResistantTime = 0;
            enemy.setHealth(enemy.getMaxHealth());
        }
    }

    private void checkLane(ProbeContext c, EntitySkeleton enemy) {
        LattePack pack = session.bond.pack;
        ItemStack bow = pack.getStackInSlot(RANGED), arrows = pack.getStackInSlot(AMMO);
        EntityCow ally = new EntityCow(session.body.worldObj);
        ally.setPosition(c.x(8) + .5, c.y(2), c.z(5) + .5);
        long start = Math.floorDiv(session.now(), 12L) * 12;
        try {
            if (!ally.worldObj.spawnEntityInWorld(ally)) throw new IllegalStateException("Lane fixture spawn failed");
            boolean closing = true;
            for (int phase = 0; phase < 12; phase += 4) {
                session.weapons.reset();
                for (int t = phase; t < phase + 48; t += 4) {
                    closing &= !session.weapons.ranged(session, enemy, start + t);
                }
            }
            c.check(
                "bow-lane-blocked",
                closing && projectile == null && arrows.stackSize == 2 && bow.getItemDamage() == 0,
                "A real friendly bounding box leaves all three chase phases free to approach");
            session.weapons.reset();
            ally.setPosition(c.x(8) + .5, c.y(2), c.z(9) + .5);
            boolean drawing = true;
            for (int t = 0; t < 20; t += 4) drawing &= session.weapons.ranged(session, enemy, start + t);
            ally.setPosition(c.x(8) + .5, c.y(2), c.z(5) + .5);
            boolean stopped = !session.weapons.ranged(session, enemy, start + 20);
            c.check(
                "bow-lane-crossed",
                drawing && stopped && projectile == null && arrows.stackSize == 2 && bow.getItemDamage() == 0,
                "A friendly crossing at release cancels the shot before paying or spawning an arrow");
            c.check(
                "duet-target-rejected",
                session.weapons.duet(session, session.body, start + 24) == Fire.CLOSE && projectile == null
                    && arrows.stackSize == 2
                    && bow.getItemDamage() == 0,
                "The duel entry point rejects a companion outside its personal encounter");
        } finally {
            ally.setPosition(c.x(8) + .5, c.y(2), c.z(9) + .5);
            ally.setDead();
            discard();
            session.weapons.reset();
        }
    }

    // This dimension cannot host a duel. Exercise the inventory transaction without creating a battle or a reward.
    private void checkDuelCommit(ProbeContext c, EntitySkeleton enemy) {
        LattePack pack = session.bond.pack;
        ItemStack bow = c.mark(new ItemStack(Items.bow));
        ItemStack arrows = c.mark(new ItemStack(Items.arrow, 2));
        pack.set(RANGED, bow);
        pack.set(AMMO, arrows);
        Shot shot = new Shot(bow, arrows);
        EntityArrow arrow = new EntityArrow(session.body.worldObj);
        try {
            if (!shot.aim(session, enemy, arrow, 3, 1)) throw new IllegalStateException("Could not aim test arrow");
            shot.ammo.stackSize--;
            shot.weapon.damageItem(1, session.body);
            boolean committed = shot.commit(session, bow, arrows, true);
            boolean replayed = shot.commit(session, bow, arrows, true);
            c.check(
                "duet-payment-once",
                committed && !replayed
                    && arrows.stackSize == 1
                    && bow.getItemDamage() == 1
                    && pack.getStackInSlot(AMMO) == arrows
                    && pack.getStackInSlot(RANGED) == bow
                    && projectile == null
                    && arrow.worldObj.getEntityByID(arrow.getEntityId()) == null,
                "One staged arrow and one point of wear committed once, with no world projectile");
        } finally {
            arrow.setDead();
            discard();
            session.weapons.reset();
        }
    }

    private void fire(EntitySkeleton mob, int draw) {
        discard();
        session.weapons.reset();
        long start = session.now();
        for (int i = 0; i <= draw && projectile == null; i += 4) session.weapons.ranged(session, mob, start + i);
    }

    private static ItemStack sample(ProbeContext c, String name) {
        Item item = GameRegistry.findItem("TConstruct", name);
        if (item == null) throw new IllegalStateException("Missing TConstruct:" + name);
        ItemStack stack = c.mark(new ItemStack(item));
        NBTTagCompound tool = new NBTTagCompound();
        tool.setInteger("TotalDurability", 120);
        tool.setInteger("DrawSpeed", 16);
        tool.setFloat("FlightSpeed", 3);
        tool.setInteger("Ammo", 3);
        stack.getTagCompound()
            .setTag("InfiTool", tool);
        return stack;
    }

    private void tinker(ProbeContext c, EntitySkeleton enemy, String bow, String ammo, String type) {
        LattePack pack = session.bond.pack;
        pack.set(RANGED, sample(c, bow));
        pack.set(AMMO, sample(c, ammo));
        fire(enemy, 16);
        c.check(
            "tconstruct-" + bow,
            projectile instanceof EntityArrow arrow && arrow.shootingEntity == session.body
                && projectile.getClass()
                    .getSimpleName()
                    .equals(type)
                && pack.getStackInSlot(AMMO)
                    .getTagCompound()
                    .getCompoundTag("InfiTool")
                    .getInteger("Ammo") == 2
                && pack.getStackInSlot(RANGED)
                    .getTagCompound()
                    .getCompoundTag("InfiTool")
                    .getInteger("Damage") == 1,
            "Registered " + bow + " and " + ammo + " with a deterministic test NBT profile");
    }

    private void loadedBolt(ProbeContext c, EntitySkeleton enemy) {
        LattePack pack = session.bond.pack;
        ItemStack bow = sample(c, "Crossbow"), bolt = sample(c, "BoltAmmo");
        NBTTagCompound state = bow.getTagCompound()
            .getCompoundTag("InfiTool");
        bolt.getTagCompound()
            .getCompoundTag("InfiTool")
            .setInteger("Ammo", 1);
        state.setBoolean("Loaded", true);
        state.setTag("LoadedItem", bolt.writeToNBT(new NBTTagCompound()));
        ItemStack other = bow.copy();
        other.getTagCompound()
            .getCompoundTag("InfiTool")
            .setTag("LoadedItem", new ItemStack(Items.diamond).writeToNBT(new NBTTagCompound()));
        ItemStack extra = bow.copy();
        extra.getTagCompound()
            .setTag("Other", new ItemStack(Items.apple).writeToNBT(new NBTTagCompound()));
        ItemStack nested = bow.copy();
        nested.getTagCompound()
            .getCompoundTag("InfiTool")
            .getCompoundTag("LoadedItem")
            .getCompoundTag("tag")
            .setTag("Other", new ItemStack(Items.apple).writeToNBT(new NBTTagCompound()));
        c.check(
            "tconstruct-bolt-isolation",
            pack.accepts(RANGED, bow) && pack.accepts(CARGO, bow)
                && !pack.accepts(CARGO, other)
                && !pack.accepts(CARGO, extra)
                && !pack.accepts(CARGO, nested)
                && !pack.accepts(RANGED, other)
                && !pack.accepts(RANGED, extra)
                && !pack.accepts(RANGED, nested),
            "Only one native preloaded BoltAmmo is exempt from the nested inventory guard");
        pack.set(RANGED, null);
        if (pack.insert(RANGED, bow, false) != null) throw new IllegalStateException("Loaded crossbow rejected");
        pack.set(AMMO, null);
        fire(enemy, 0);
        state = pack.getStackInSlot(RANGED)
            .getTagCompound()
            .getCompoundTag("InfiTool");
        c.check(
            "tconstruct-loaded-bolt",
            projectile instanceof EntityArrow && !state.getBoolean("Loaded")
                && !state.hasKey("LoadedItem")
                && pack.getStackInSlot(AMMO) == null,
            "The preloaded bolt came from the actual chamber without charging a second bolt");
        ItemStack empty = sample(c, "BoltAmmo");
        empty.getTagCompound()
            .getCompoundTag("InfiTool")
            .setInteger("Ammo", 0);
        ItemStack spare = sample(c, "BoltAmmo");
        ItemStack previous = pack.getStackInSlot(CARGO);
        try {
            pack.set(AMMO, empty);
            pack.set(CARGO, spare);
            fire(enemy, 16);
            c.check(
                "tconstruct-backup-bolt",
                projectile instanceof EntityArrow arrow && arrow.shootingEntity == session.body
                    && projectile.getClass()
                        .getSimpleName()
                        .equals("BoltEntity")
                    && pack.getStackInSlot(CARGO) == spare
                    && pack.getStackInSlot(AMMO) == empty
                    && empty.getTagCompound()
                        .getCompoundTag("InfiTool")
                        .getInteger("Ammo") == 0
                    && spare.getTagCompound()
                        .getCompoundTag("InfiTool")
                        .getInteger("Ammo") == 2,
                "After the chamber emptied, an empty equipped quiver yielded to a single bolt from cargo");
        } finally {
            pack.set(CARGO, previous);
        }
    }

    private void thrown(ProbeContext c, EntitySkeleton enemy, String name) {
        LattePack pack = session.bond.pack;
        ItemStack weapon = sample(c, name);
        pack.set(RANGED, weapon);
        pack.set(AMMO, null);
        if ("Shuriken".equals(name)) {
            discard();
            session.weapons.reset();
            LatteActor actor = session.body;
            enemy.setPosition(actor.posX + 15, actor.posY, actor.posZ);
            boolean declined = !session.weapons.ranged(session, enemy, session.now());
            c.check(
                "shuriken-range",
                declined && actor.canEntityBeSeen(enemy)
                    && projectile == null
                    && weapon.getTagCompound()
                        .getCompoundTag("InfiTool")
                        .getInteger("Ammo") == 3,
                "Visible but out of throwing range: no windup, shot or ammunition cost at 15 blocks");
            enemy.setPosition(actor.posX + 6, actor.posY, actor.posZ);
        }
        fire(enemy, 24);
        c.check(
            "tconstruct-" + name,
            projectile instanceof EntityArrow arrow && arrow.shootingEntity == session.body
                && projectile.getClass()
                    .getSimpleName()
                    .equals(name + "Entity")
                && weapon.getTagCompound()
                    .getCompoundTag("InfiTool")
                    .getInteger("Ammo") == 2,
            "The thrown weapon spent one unit of its own ammunition");
    }

    private void gun(ProbeContext c, EntitySkeleton mob, String weapon, String ammo, int windup, int spent) {
        LattePack pack = session.bond.pack;
        pack.set(RANGED, c.mark(new ItemStack(GameRegistry.findItem("gtsr", "Portable" + weapon))));
        pack.set(AMMO, c.mark(new ItemStack(GameRegistry.findItem("gtsr", ammo))));
        ItemStack duelGun = pack.getStackInSlot(RANGED)
            .copy();
        ItemStack duelAmmo = pack.getStackInSlot(AMMO)
            .copy();
        if (spent > 0) {
            ItemStack gun = pack.getStackInSlot(RANGED)
                .copy(),
                rounds = pack.getStackInSlot(AMMO)
                    .copy();
            veto = true;
            fire(mob, windup);
            veto = false;
            c.check(
                "gtsr-rollback-" + weapon,
                projectile != null && projectile.isDead
                    && ItemStack.areItemStacksEqual(gun, pack.getStackInSlot(RANGED))
                    && ItemStack.areItemStacksEqual(rounds, pack.getStackInSlot(AMMO)),
                "No ammunition or magazine state changed on a cancelled projectile");
        }
        fire(mob, windup);
        ItemStack left = pack.getStackInSlot(AMMO);
        c.check(
            "gtsr-" + weapon,
            spent == 0 ? session.weapons.field != null && left == null
                : projectile != null && left != null && left.getItemDamage() == spent,
            "Companion fired " + weapon + " using its own " + ammo);
        checkDuelGun(c, mob, duelGun, duelAmmo, spent);
    }

    private void checkDuelGun(ProbeContext c, EntitySkeleton enemy, ItemStack gun, ItemStack rounds, int spent) {
        discard();
        session.weapons.reset();
        LattePack pack = session.bond.pack;
        pack.set(RANGED, gun);
        pack.set(AMMO, rounds);
        Kind kind = LatteWeapons.kind(gun);
        String key = "duet-gtsr-" + kind;
        Shot shot = null;
        try {
            long time = session.body.worldObj.getTotalWorldTime();
            int delay = LatteGuns.windup(kind, gun, rounds, time);
            shot = new Shot(gun, rounds);
            int wait = delay < 0 ? -1 : LatteGuns.prepare(session, enemy, kind, shot, session.now() + delay);
            boolean paid = wait >= 4 && shot.commit(session, gun, rounds, true);
            ItemStack left = pack.getStackInSlot(AMMO);
            NBTTagCompound data = gun.getTagCompound()
                .getCompoundTag("gtsr.weapon");
            boolean cost = kind == Kind.NODE ? left == null && shot.field != null
                : left == rounds && left.getItemDamage() == spent && shot.projectile != null;
            boolean receipt = kind != Kind.QLZ
                || data.getInteger("magazine") == spent - 1 && data.getInteger("paidMagazine") == spent - 1;
            c.check(
                key,
                paid && cost
                    && receipt
                    && data.getLong("nextShot") == time + wait
                    && projectile == null
                    && session.weapons.field == null,
                "Native ammunition, magazine receipt and next-shot time committed without a live projectile or field");
        } catch (Throwable failure) {
            if (failure instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
            c.check(key, false, failure.toString());
        } finally {
            if (shot != null && shot.projectile != null) shot.projectile.setDead();
            discard();
            session.weapons.reset();
        }
    }
}
