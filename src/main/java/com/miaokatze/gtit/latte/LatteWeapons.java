// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LattePack.*;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.EnumMap;
import java.util.function.BooleanSupplier;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.IEntityOwnable;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.monster.EntityIronGolem;
import net.minecraft.entity.passive.EntityHorse;
import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntityFireball;
import net.minecraft.entity.projectile.EntityThrowable;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

import com.miaokatze.gtit.latte.LatteActor.Beat;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.api.firearm.MobFirearms;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.registry.IThrowableEntity;

/** Owns the wind-up of one companion. Ammunition and weapon wear always live on the original pack stacks. */
public final class LatteWeapons {

    enum Kind {

        NONE,
        HAND,
        GT,
        TOOL,
        BOW,
        SHORT,
        LONG,
        CROSS,
        KNIFE,
        STAR,
        SPEAR,
        LM12,
        T20,
        QLZ,
        NODE,
        CONTAINMENT,
        CELL,
        ARROW,
        SHAFT,
        BOLT,
        LIGHT,
        MEDIUM,
        HEAVY,
        SEED,
        CORE,
        CORE_AMMO,
        GTMD,
        GTMD_AMMO;

        int slot() {
            return switch (this) {
                case NONE -> -1;
                case HAND, GT, TOOL -> MELEE;
                case ARROW, SHAFT, BOLT, LIGHT, MEDIUM, HEAVY, SEED, CELL, CORE_AMMO, GTMD_AMMO -> AMMO;
                default -> RANGED;
            };
        }

        boolean pairs(Kind ammo) {
            return switch (this) {
                case BOW -> ammo == ARROW;
                case SHORT, LONG -> ammo == ARROW || ammo == SHAFT;
                case CROSS -> ammo == BOLT;
                case KNIFE, STAR, SPEAR -> this == ammo;
                case LM12 -> ammo == LIGHT;
                case T20 -> ammo == MEDIUM;
                case QLZ -> ammo == HEAVY;
                case NODE -> ammo == SEED;
                case CONTAINMENT -> ammo == CELL;
                default -> false;
            };
        }

        boolean gun() {
            return this == LM12 || this == T20 || this == QLZ || this == NODE || this == CONTAINMENT;
        }

        boolean permitted(Form training) {
            return (slot() == RANGED || slot() == MELEE)
                && (training != Form.KITTEN || this == BOW || this == HAND || this == GT);
        }
    }

    static Kind identify(String id) {
        if (id == null) return Kind.NONE;
        return switch (id) {
            case "minecraft:wooden_sword", "minecraft:stone_sword", "minecraft:iron_sword", "minecraft:golden_sword", "minecraft:diamond_sword", "minecraft:wooden_axe", "minecraft:stone_axe", "minecraft:iron_axe", "minecraft:golden_axe", "minecraft:diamond_axe" -> Kind.HAND;
            case "minecraft:wooden_pickaxe", "minecraft:stone_pickaxe", "minecraft:iron_pickaxe", "minecraft:golden_pickaxe", "minecraft:diamond_pickaxe", "minecraft:wooden_shovel", "minecraft:stone_shovel", "minecraft:iron_shovel", "minecraft:golden_shovel", "minecraft:diamond_shovel" -> Kind.HAND;
            case "minecraft:bow" -> Kind.BOW;
            case "minecraft:arrow" -> Kind.ARROW;
            case "TConstruct:broadsword", "TConstruct:longsword", "TConstruct:rapier", "TConstruct:cutlass", "TConstruct:dagger", "TConstruct:cleaver", "TConstruct:battleaxe" -> Kind.TOOL;
            case "TConstruct:ShortBow" -> Kind.SHORT;
            case "TConstruct:LongBow" -> Kind.LONG;
            case "TConstruct:Crossbow" -> Kind.CROSS;
            case "TConstruct:ThrowingKnife" -> Kind.KNIFE;
            case "TConstruct:Shuriken" -> Kind.STAR;
            case "TConstruct:Javelin" -> Kind.SPEAR;
            case "TConstruct:ArrowAmmo", "TConstruct:GlassArrows" -> Kind.SHAFT;
            case "TConstruct:BoltAmmo" -> Kind.BOLT;
            case "gtsr:PortableLM12" -> Kind.LM12;
            case "gtsr:PortableT20" -> Kind.T20;
            case "gtsr:PortableQLZ04" -> Kind.QLZ;
            case "gtsr:PortableSingularity" -> Kind.NODE;
            case "gtsr:PortableContainment" -> Kind.CONTAINMENT;
            case "gtsr:ContainmentAmmo" -> Kind.CELL;
            case "gtsr:Ammo762Pack", "gtsr:MimicAmmo762Pack" -> Kind.LIGHT;
            case "gtsr:Ammo20Pack", "gtsr:MimicAmmo20Pack" -> Kind.MEDIUM;
            case "gtsr:Ammo35Pack", "gtsr:MimicAmmo35Pack" -> Kind.HEAVY;
            case "gtsr:SteamEntangledSingularity", "gtsr:CriticalSteamEntangledSingularity" -> Kind.SEED;
            case "gtmd:modern_kinetic_gun" -> Kind.GTMD;
            case "gtmd:ammo" -> Kind.GTMD_AMMO;
            default -> Kind.NONE;
        };
    }

    static Kind kind(ItemStack stack) {
        if (stack == null || stack.stackSize < 1 || stack.getItem() == null) return Kind.NONE;
        Kind registered = identify(Item.itemRegistry.getNameForObject(stack.getItem()));
        if (registered == Kind.GTMD || registered == Kind.GTMD_AMMO)
            return LatteDominion.recognized(registered, stack) ? registered : Kind.NONE;
        if (registered != Kind.NONE) return registered;
        if (MobFirearms.isGun(stack)) return Kind.CORE;
        if (MobFirearms.isAmmo(stack)) return Kind.CORE_AMMO;
        if (stack.hasTagCompound() && stack.getTagCompound()
            .hasKey("GT.ToolStats", 10) && LatteTools.cost(stack) > 0) return Kind.GT;
        return TINKER_AMMO.get(
            stack.getItem()
                .getClass());
    }

    // BowBaseAmmo and Crossbow check these two concrete bases, not arbitrary IAmmo items or ore names.
    private static final ClassValue<Kind> TINKER_AMMO = new ClassValue<Kind>() {

        @Override
        protected Kind computeValue(Class<?> type) {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                if ("tconstruct.weaponry.ammo.ArrowAmmo".equals(c.getName())) return Kind.SHAFT;
                if ("tconstruct.weaponry.ammo.BoltAmmo".equals(c.getName())) return Kind.BOLT;
            }
            return Kind.NONE;
        }
    };

    public static boolean hasAmmo(LattePack pack) {
        return LatteLoadout.ranged(pack) != null;
    }

    public static boolean permitted(Form training, ItemStack weapon) {
        return kind(weapon).permitted(training);
    }

    public static boolean hasAmmo(LattePack pack, Form training) {
        return LatteLoadout.ranged(pack, training, -1, candidate -> true) != null;
    }

    public static boolean hasRanged(LattePack pack) {
        return hasRanged(pack, Form.SOLDIER);
    }

    public static boolean hasRanged(LattePack pack, Form training) {
        return LatteLoadout.find(pack, RANGED, stack -> accepts(RANGED, stack) && permitted(training, stack)) >= 0;
    }

    /** Only the single, prepaid bolt serialized by TConstruct is eligible for the cargo exception. */
    public static boolean loadedBolt(ItemStack weapon) {
        if (kind(weapon) != Kind.CROSS || weapon.stackSize != 1 || !LatteLoadout.intact(weapon)) return false;
        NBTTagCompound tool = weapon.getTagCompound()
            .getCompoundTag("InfiTool");
        if (!tool.hasKey("Loaded", 1) || !tool.getBoolean("Loaded")) return false;
        NBTTagCompound item = tool.getCompoundTag("LoadedItem");
        if (!item.hasKey("id", 2) || !item.hasKey("Count", 1)
            || item.getByte("Count") != 1
            || !item.hasKey("Damage", 2)
            || item.getShort("Damage") < 0) return false;
        Item bolt = Item.getItemById(item.getShort("id"));
        if (bolt == null || identify(Item.itemRegistry.getNameForObject(bolt)) != Kind.BOLT) return false;
        NBTTagCompound data = item.getCompoundTag("tag")
            .getCompoundTag("InfiTool");
        return data.hasKey("Ammo", 3) && data.getInteger("Ammo") == 1
            && data.getInteger("TotalDurability") > 0
            && !data.getBoolean("Broken");
    }

    public static boolean accepts(int slot, ItemStack stack) {
        Kind k = kind(stack);
        return k != Kind.NONE && k.slot() == slot && (k != Kind.SEED && k != Kind.CELL || stack.getItemDamage() == 0);
    }

    static float multiplier(Form training, boolean ranged) {
        return ranged && training == Form.SOLDIER ? 1.25F : 1;
    }

    static boolean hostile(LatteSession s, EntityLivingBase mob) {
        // Unprovoked pigmen and endermen are IMob too. Never expand the fight with stray arrows or area effects.
        return opponent(s, mob) && (mob == s.threat || s.engaged(mob));
    }

    static boolean opponent(LatteSession s, EntityLivingBase mob) {
        if (mob == null || mob instanceof EntityPlayer
            || mob instanceof LatteActor
            || mob instanceof EntityVillager
            || !mob.isEntityAlive()
            || s.body == null
            || mob.worldObj != s.body.worldObj
            || s.owner.isOnSameTeam(mob)
            || s.body.isOnSameTeam(mob)
            || mob instanceof EntityTameable animal && animal.isTamed()
            || mob instanceof EntityHorse horse && horse.isTame()
            || mob instanceof EntityIronGolem golem && golem.isPlayerCreated()) return false;
        if (mob instanceof IEntityOwnable pet) {
            String owner = pet.func_152113_b();
            if (owner != null && !owner.isEmpty() || pet.getOwner() != null) return false;
        }
        return true;
    }

    static void install() {
        MinecraftForge.EVENT_BUS.register(new LatteWeapons());
    }

    // Arrows can cross a friendly's path after launch. Do not affect unrelated vanilla or mod shots.
    private static final String SHOT = "gtit.latte.shot";

    @SubscribeEvent
    public void trackFragments(EntityJoinWorldEvent event) {
        if (!event.world.isRemote && LatteGuns.intercept(event.entity, SHOT)) event.setCanceled(true);
    }

    /** Direct attribution wins. Only consult a projectile when the damage source omitted the shooter. */
    static boolean foreignPlayerHit(EntityPlayer owner, DamageSource source) {
        Entity attacker = source.getEntity();
        if (attacker instanceof EntityPlayer) return attacker != owner;
        if (!source.isProjectile()) return false;
        Entity shot = source.getSourceOfDamage();
        if (attacker != null && attacker != shot) return false;
        attacker = shooter(shot);
        return attacker instanceof EntityPlayer && attacker != owner;
    }

    static Entity shooter(Entity shot) {
        if (shot instanceof EntityArrow arrow) return arrow.shootingEntity;
        if (shot instanceof EntityFireball fireball) return fireball.shootingEntity;
        if (shot instanceof EntityThrowable thrown) return thrown.getThrower();
        if (shot instanceof IThrowableEntity thrown) return thrown.getThrower();
        return null;
    }

    /** LatteActor handles incoming hits itself, outside Forge's ordinary LivingAttackEvent path. */
    static boolean friendlyShot(DamageSource source) {
        if (!source.isProjectile() && !(source.getEntity() instanceof LatteActor && LatteGuns.nativeDamage(source)))
            return false;
        Entity shooter = source.getEntity();
        if (shooter instanceof LatteActor actor) return actor.style() != LatteActor.TABBY;
        Entity shot = source.getSourceOfDamage();
        return shot != null && (shooter == null || shooter == shot)
            && shot.getEntityData()
                .hasKey(SHOT);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void protect(LivingAttackEvent event) {
        if (event.entityLiving.worldObj.isRemote || event.source == null || !friendlyShot(event.source)) return;
        if (!(event.source.getEntity() instanceof LatteActor body) || body.session == null
            || body.session.body != body
            || !hostile(body.session, event.entityLiving)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void bonus(LivingHurtEvent event) {
        if (event.entityLiving.worldObj.isRemote || event.source == null
            || !(event.source.getEntity() instanceof LatteActor actor)
            || actor.session == null
            || actor.session.body != actor) return;
        Entity direct = event.source.getSourceOfDamage();
        if (direct instanceof EntityArrow arrow) {
            NBTTagCompound tags = arrow.getEntityData();
            if (tags.hasKey(SHOT)) {
                if (tags.getBoolean(SHOT)) event.ammount *= 1.25F;
                if (tags.getBoolean(SHOT + ".flame")) event.entityLiving.setFire(5);
            }
        } else if (event.source.isExplosion() && LatteGuns.nativeDamage(event.source))
            event.ammount *= LatteGuns.instantBonus(direct);
        else if (direct == actor && !event.source.isProjectile() && actor.session.weapons.swinging)
            event.ammount *= multiplier(actor.session.growth.training, false);
    }

    /** A bad stack or a foreign callback only affects this owner, for five seconds. */
    static final class Failures {

        private final EnumMap<Kind, Long> failed = new EnumMap<>(Kind.class);
        private long logged;
        private boolean warned;

        boolean blocked(Kind kind, long now) {
            Long last = failed.get(kind);
            return last != null && now >= last && now - last < 100;
        }

        boolean record(Kind kind, long now) {
            failed.put(kind, now);
            if (warned && now >= logged && now - logged < 1200) return false;
            warned = true;
            logged = now;
            return true;
        }
    }

    private Failures failures;
    private boolean swinging, firing;

    private boolean blocked(Kind kind, long now) {
        return failures != null && failures.blocked(kind, now);
    }

    private void failed(LatteSession s, Kind kind, long now, Throwable error) {
        if (error instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
        if (failures == null) failures = new Failures();
        if (failures.record(kind, now)) GTInterestingThing.LOG
            .warn("Latte owner {}: {} failed. Retrying after 100 ticks.", s.bond.owner, kind, error);
    }

    void melee(LatteSession s, EntityLivingBase target, int base) {
        if (!hostile(s, target) || s.body.worldObj.isRemote
            || s.body.getDistanceSqToEntity(target) > 9
            || !s.body.canEntityBeSeen(target)) return;
        LattePack pack = s.bond.pack;
        int index = LatteLoadout.melee(pack, s.growth.training);
        ItemStack stack = index < 0 ? null : pack.getStackInSlot(index);
        Kind type = kind(stack);
        long now = s.now();
        if (swinging || firing || blocked(type, now)) return;
        try {
            if (!s.handingTotem(now)) s.body.combat(Beat.SWING, stack);
            if (type == Kind.TOOL && LatteTinkers.usable(stack)) {
                swinging = true;
                boolean preserve = s.bond.charm(LatteCharm.Kind.PRESERVE);
                if (LatteTinkers.attack(s.body, target, preserve ? stack.copy() : stack, base) && !preserve)
                    markUsed(pack, index, stack);
                return;
            }
            strike(s, target, base, type, stack, index);
        } catch (Throwable error) {
            // A native melee hit may have already worn the tool or dealt damage. Never retry this swing.
            failed(s, type, now, error);
            if (stack != null) markUsed(pack, index, stack);
        } finally {
            swinging = false;
        }
    }

    private static void markUsed(LattePack pack, int index, ItemStack stack) {
        if (LatteLoadout.accessible(pack, index) && pack.getStackInSlot(index) == stack) pack.used(index);
    }

    private void strike(LatteSession s, EntityLivingBase target, int base, Kind type, ItemStack stack, int index)
        throws Throwable {
        float damage = base;
        boolean equipped = type == Kind.HAND || type == Kind.GT;
        if (equipped) {
            if (type == Kind.GT) damage += LatteTools.damage(stack);
            else for (AttributeModifier mod : stack.getAttributeModifiers()
                .get(SharedMonsterAttributes.attackDamage.getAttributeUnlocalizedName()))
                if (mod.getOperation() == 0) damage += mod.getAmount();
            damage += EnchantmentHelper.func_152377_a(stack, target.getCreatureAttribute());
        }
        if (!target.attackEntityFrom(DamageSource.causeMobDamage(s.body), damage * multiplier(s.growth.training, false))
            || !equipped) return;
        int fire = level(Enchantment.fireAspect, stack);
        if (fire > 0) target.setFire(4 * fire);
        int push = level(Enchantment.knockback, stack);
        if (push > 0) {
            double dx = target.posX - s.body.posX, dz = target.posZ - s.body.posZ;
            double distance = Math.hypot(dx, dz);
            if (distance > .001) target.addVelocity(dx * push * .5 / distance, .1, dz * push * .5 / distance);
        }
        if (s.bond.charm(LatteCharm.Kind.PRESERVE) || !LatteLoadout.accessible(s.bond.pack, index)
            || s.bond.pack.getStackInSlot(index) != stack) return;
        if (type == Kind.GT) LatteTools.wear(stack);
        else stack.getItem()
            .hitEntity(stack, target, s.body);
        markUsed(s.bond.pack, index, stack);
    }

    enum Fire {
        CLOSE,
        DRAW,
        RELEASE
    }

    /** Check the lane before stopping navigation and again when releasing. A blocked draw never spends a round. */
    static final class Windup {

        private long last, due, cooldown;
        private int duration;
        private boolean active;

        Fire aim(long time, boolean changed, int delay, int gap, BooleanSupplier clear) {
            boolean start = changed || !active || time < last || time - last > gap;
            if ((start || time >= due) && !clear.getAsBoolean()) {
                active = false;
                return Fire.CLOSE;
            }
            if (start) {
                due = Math.max(time + delay, cooldown);
                duration = (int) Math.min(Integer.MAX_VALUE, due - time);
            }
            last = time;
            active = true;
            return time < due ? Fire.DRAW : Fire.RELEASE;
        }

        void released(long time, int wait) {
            released(time, wait, 4);
        }

        void released(long time, int wait, int minimum) {
            duration = Math.max(minimum, wait);
            cooldown = due = time + duration;
        }

        void reset() {
            active = false;
            cooldown = 0;
        }
    }

    private final Windup windup = new Windup();
    private final LatteCadence cadence = new LatteCadence();
    private final ReserveFeed feed = new ReserveFeed();
    private Shot drawing;
    private long nextMimicScan;
    private int mimicRevision;
    private boolean checkPacks = true;
    private boolean laneBlocked;
    private ItemStack obstructedWeapon;
    private EntityLivingBase aim;
    LatteGuns.Field field;

    /** Only an undetonated spark holds the trigger. A deployed area lives independently of the next shot. */
    boolean inFlight(Kind kind) {
        if (kind == Kind.NODE) {
            for (LatteGuns.Field current = field; current != null; current = current.older)
                if (current.flying()) return true;
        }
        return false;
    }

    void deploy(LatteGuns.Field area) {
        area.older = field;
        field = area;
    }

    /** Break a draw on a range change without clearing the last shot's cooldown or a live field. */
    void cancelAim() {
        drawing = null;
        aim = null;
        laneBlocked = false;
        obstructedWeapon = null;
    }

    ItemStack obstructedWeapon() {
        return obstructedWeapon;
    }

    boolean blockedLane() {
        return laneBlocked;
    }

    boolean due(long time) {
        return drawing != null && windup.active && time == windup.due;
    }

    boolean winding(long time) {
        return drawing != null && !drawing.finished && windup.active && time >= windup.last && time <= windup.due;
    }

    void retire() {
        cancelAim();
        feed.clear();
        observer.clear();
        trigger.reset();
        checkPacks = true;
        nextMimicScan = 0;
        for (LatteGuns.Field current = field; current != null; current = current.older) current.cancel();
        field = null;
    }

    void reset() {
        retire();
        cadence.reset();
        windup.reset();
    }

    void tick(LatteSession s, long time) {
        observer.settle(s.body);
        LatteGuns.Field newer = null;
        for (LatteGuns.Field current = field; current != null; current = current.older) {
            try {
                if (current.tick(s, time)) {
                    newer = current;
                    continue;
                }
            } catch (RuntimeException | LinkageError error) {
                // Some targets may already have been hit. Retire the field instead of replaying its pulse.
                current.cancel();
                failed(s, current.kind(), time, error);
            }
            if (newer == null) field = current.older;
            else newer.older = current.older;
        }
        if (firing || (time & 3) != 0) return;
        LattePack pack = s.bond.pack;
        if (!checkPacks && mimicRevision == pack.revision()) return;
        long now = s.owner.worldObj.getTotalWorldTime();
        if (waitingForMimic(s.bond, now) || (now < nextMimicScan && nextMimicScan - now <= LatteGuns.REFILL_STEP))
            return;
        nextMimicScan = now + LatteGuns.REFILL_STEP;
        int end = LatteLoadout.end(pack);
        checkPacks = refill(s, pack, AMMO, now);
        for (int i = CARGO; i < end; i++) checkPacks |= refill(s, pack, i, now);
        mimicRevision = pack.revision();
    }

    /** Native quiet time followed by one refill interval. A new body must not reset this owner's wait. */
    static void delayMimic(Bond bond, long now) {
        bond.mimicReadyAt = now + 100 + LatteGuns.REFILL_STEP;
        bond.changed();
    }

    static boolean waitingForMimic(Bond bond, long now) {
        if (bond.mimicReadyAt <= now) return false;
        // Clamp once, in the persisted state, rather than shifting an invalid future deadline every tick.
        if (bond.mimicReadyAt - now > 100 + LatteGuns.REFILL_STEP) delayMimic(bond, now);
        return true;
    }

    private boolean refill(LatteSession s, LattePack pack, int index, long time) {
        ItemStack stack = pack.canTake(index) ? pack.getStackInSlot(index) : null;
        if (LatteGuns.refill(stack) <= 0) return false;
        if (drawing != null && !drawing.finished && drawing.liveAmmo == stack) return true;
        try {
            if (LatteGuns.recharge(stack, s.bond.owner, time)) markUsed(pack, index, stack);
        } catch (Throwable error) {
            failed(s, Kind.NONE, time, error);
        }
        return true;
    }

    /** True while aiming or firing. False means the caller should close to melee range. */
    boolean ranged(LatteSession s, EntityLivingBase target, long time) {
        return fire(s, target, time, false) != Fire.CLOSE;
    }

    Fire duet(LatteSession s, LatteActor target, long time) {
        return fire(s, target, time, true);
    }

    private final LatteFireLane lane = new LatteFireLane();
    final LatteGuns.Observer observer = new LatteGuns.Observer();
    private final LatteGunCycle trigger = new LatteGunCycle();
    private int delay;

    private boolean ready(LatteSession s, EntityLivingBase target, long time, boolean duet, LatteLoadout choice) {
        Kind k = choice.type;
        if (blocked(k, time)) return false;
        ItemStack weapon = choice.weapon, ammo = choice.ammo;
        long now = s.body.worldObj.getTotalWorldTime();
        try {
            if (k == Kind.BOW) delay = 20;
            else if (k == Kind.CORE) {
                double range = MobFirearms.range(weapon);
                if (!(range > 0) || s.body.getDistanceSqToEntity(target) > range * range) return false;
                delay = MobFirearms.windup(weapon, ammo, now);
            } else if (k == Kind.GTMD) {
                lane.dominion = LatteDominion.resolve(weapon, ammo, lane.dominion);
                if (lane.dominion == null || !lane.dominion.reaches(s.body.getDistanceSqToEntity(target))) return false;
                delay = lane.dominion.windup(false);
            } else if (k.gun()) {
                if (inFlight(k)) return false;
                delay = observer.windup(s.bond.pack, k, weapon, ammo, now);
            } else delay = LatteTinkers.windup(k, weapon, ammo);
            if (!duet) delay = LatteCadence.draw(s.growth.training, k, delay);
            return delay >= 0 && lane.aim(s.body, target, choice, duet);
        } catch (Throwable error) {
            failed(s, k, time, error);
            return false;
        }
    }

    private LatteLoadout select(LatteSession s, EntityLivingBase target, long time, boolean duet) {
        int preferred = drawing == null ? -1 : drawing.weaponSlot;
        return LatteLoadout.ranged(
            s.bond.pack,
            s.growth.training,
            preferred,
            s.body.worldObj.getTotalWorldTime(),
            choice -> ready(s, target, time, duet, choice));
    }

    /** Raising a weapon never starts a draw, commits a payment or resets an attack clock. */
    ItemStack carry(LatteSession s, EntityLivingBase target, long time, boolean close) {
        if (!close && !firing) {
            LatteLoadout ranged = select(s, target, time, false);
            if (ranged != null) return observer.held(ranged.weapon);
        }
        int slot = LatteLoadout.melee(s.bond.pack, s.growth.training);
        return slot < 0 ? null : s.bond.pack.getStackInSlot(slot);
    }

    private Fire fire(LatteSession s, EntityLivingBase target, long time, boolean duet) {
        if (firing || swinging) return Fire.CLOSE;
        laneBlocked = false;
        obstructedWeapon = null;
        if (s.body == null || s.body.worldObj.isRemote
            || (duet ? !s.battle.canShoot(target) : !hostile(s, target))
            || s.body.getDistanceSqToEntity(target) > 24 * 24) {
            cancelAim();
            return Fire.CLOSE;
        }
        firing = true;
        Kind k = Kind.NONE;
        Fire committed = Fire.CLOSE;
        try {
            LatteLoadout selected = select(s, target, time, duet);
            if (selected == null) return Fire.CLOSE;
            if (!s.body.canEntityBeSeen(target)) {
                obstructedWeapon = observer.held(selected.weapon);
                return Fire.CLOSE;
            }
            k = selected.type;
            ItemStack weapon = selected.weapon, ammo = selected.ammo;
            long worldTime = s.body.worldObj.getTotalWorldTime();
            boolean changed = aim != target || drawing == null
                || !drawing.authorized(s)
                || !(drawing.matches(selected) || drawing.justLoaded(selected));
            Fire state = windup
                .aim(time, changed, delay, duet ? LatteEncounter.interval(s.growth) : 8, () -> lane.clear(s, target));
            if (state == Fire.CLOSE) {
                laneBlocked = true;
                obstructedWeapon = observer.held(weapon);
                return state;
            }
            aim = target;
            if (changed || drawing.finished) {
                Shot next = new Shot(selected, s);
                if (!changed) next.borrowed = drawing.borrowed;
                drawing = next;
            }
            Shot shot = drawing;
            if (!s.body.getNavigator()
                .noPath())
                s.body.getNavigator()
                    .clearPathEntity();
            if (k == Kind.GTMD
                && !trigger.step(lane.dominion, shot, weapon, ammo, time, state == Fire.RELEASE, s.body)) {
                if (state == Fire.RELEASE) windup.due = time + 1;
                if (!duet && !s.handingTotem(time)) {
                    s.body.combat(
                        trigger.loading ? Beat.LOAD : Beat.AIM,
                        shot.weapon,
                        trigger.loading ? trigger.duration : windup.duration);
                    s.body.syncGun(shot.weapon);
                }
                committed = Fire.DRAW;
                return committed;
            }
            if (state == Fire.DRAW) {
                if (!duet && !s.handingTotem(time)) {
                    if (k == Kind.LM12) observer.raiseMotor(s.body, weapon, windup.duration, windup.due - time);
                    else s.body
                        .combat(shot.loading(feed) ? Beat.LOAD : Beat.AIM, observer.held(weapon), windup.duration);
                }
                committed = state;
                return state;
            }
            int wait;
            if (k == Kind.BOW) {
                EntityArrow arrow = new EntityArrow(s.body.worldObj);
                arrow.setDamage(2);
                int power = level(Enchantment.power, weapon);
                if (power > 0) arrow.setDamage(2.5 + .5 * power);
                arrow.setKnockbackStrength(level(Enchantment.punch, weapon));
                arrow.getEntityData()
                    .setBoolean(SHOT + ".flame", level(Enchantment.flame, weapon) > 0);
                boolean infinity = shot.reserve || level(Enchantment.infinity, weapon) > 0;
                arrow.canBePickedUp = shot.reserve ? 0 : infinity ? 2 : 1;
                arrow.setIsCritical(true);
                if (!shot.aim(s, target, arrow, 3, 1, lane.rise)) return Fire.CLOSE;
                if (!infinity) shot.ammo.stackSize--;
                if (!shot.preserve) shot.weapon.damageItem(1, s.body);
                wait = delay;
            } else if (k == Kind.CORE) {
                shot.prepareCore(worldTime);
                if (shot.use == null) return Fire.CLOSE;
                wait = shot.use.waitTicks();
            } else if (k == Kind.GTMD) {
                shot.dominion = lane.dominion;
                wait = trigger.wait;
            } else if (k.gun()) wait = LatteGuns.prepare(s, target, k, shot, time);
            else wait = LatteTinkers.prepare(s, target, k, shot, delay, lane.rise);
            if (wait < 0 || duet && !s.battle.canShoot(target) || !shot.commit(s, weapon, ammo, duet))
                return Fire.CLOSE;
            committed = shot.use != null && !shot.use.fired() ? Fire.DRAW : Fire.RELEASE;
            if (shot.dominion != null) trigger.committed(weapon);
            if (!duet && committed == Fire.RELEASE) {
                s.fired(time);
                wait = cadence
                    .afterShot(s.growth.training, k, lane.automatic || LatteCadence.rapid(k, wait), time, wait);
            }
            if (shot.feedCapacity > 0) wait = feed.afterShot(weapon, ammo, shot.feedCapacity, shot.feedReload, wait);
            else feed.clear();
            windup.released(time, wait, k == Kind.GTMD || k == Kind.LM12 ? 1 : 4);
            if (!duet && !s.handingTotem(time)) {
                if (committed == Fire.DRAW) s.body.combat(Beat.LOAD, weapon, wait);
                else if (k.gun()) s.body.combat(Beat.RELEASE, observer.view(s.bond.pack, weapon, ammo, worldTime));
                else s.body.combat(Beat.RELEASE, weapon.stackSize > 0 ? weapon : shot.original);
            }
            if (k.gun()) delayMimic(s.bond, s.owner.worldObj.getTotalWorldTime());
            if (shot.use != null) {
                shot.use.apply(s.body, duet ? null : target, multiplier(s.growth.training, true));
                if (committed == Fire.DRAW) return committed;
            } else if (shot.dominion != null) {
                if (!duet) shot.dominion.impact(s, target, trigger, shot.original);
            } else if (k.gun()) {
                if (!duet && shot.field != null) shot.field.release(s);
                LatteGuns.sound(s.body, k);
            } else s.body.worldObj.playSoundAtEntity(s.body, "random.bow", 1, 1);
            if (!duet && !s.handingTotem(time)) s.act(LattePose.ATTACK, 9, Cue.SYNC);
            return Fire.RELEASE;
        } catch (Throwable error) {
            failed(s, k, time, error);
            return committed;
        } finally {
            if (committed == Fire.CLOSE) {
                drawing = null;
                aim = null;
            }
            firing = false;
        }
    }

    /** Inverse air trajectory. Find the first intercept before stopping to draw or spending any ammunition. */
    static double elevation(Kind ammo, double speed, double mass, double horizontalSq, double dy) {
        if (!(speed > 0) || speed > 100 || !(horizontalSq >= 0) || !Double.isFinite(dy)) return Double.NaN;
        // ProjectileBase moves once before applying drag and gravity. ArrowEntity uses the actual shaft mass.
        double drag = LatteFireLane.drag(ammo);
        double gravity = LatteFireLane.gravity(ammo, mass, 0);
        if (!(gravity >= 0) || !Double.isFinite(gravity)) return Double.NaN;
        double travel = 0, dropSpeed = 0, error = horizontalSq + dy * dy;
        if (!(error > 0) || !Double.isFinite(error)) return Double.NaN;
        // A longer arc is impractical against a moving mob. Interpolate within the first reachable tick.
        for (int tick = 1; tick <= 32; tick++) {
            travel += speed;
            double next = dy + dropSpeed;
            double miss = horizontalSq + next * next - travel * travel;
            if (miss <= 0) return dy + dropSpeed * (error / (error - miss));
            error = miss;
            dy = next;
            speed *= drag;
            dropSpeed = dropSpeed * drag + LatteFireLane.gravity(ammo, mass, tick);
        }
        return Double.NaN;
    }

    static double elevation(LatteActor from, EntityLivingBase target, Kind ammo, double speed, double mass) {
        double dx = target.posX - from.posX, dz = target.posZ - from.posZ;
        double dy = target.posY + target.height * .55 - from.posY - from.getEyeHeight();
        return elevation(ammo, speed, mass, dx * dx + dz * dz, dy);
    }

    /** The reserve charm waives ammunition, not the feed cycle. No virtual rounds or receipts enter the gun. */
    static final class ReserveFeed {

        private ItemStack launcher, supply;
        private ItemStack dominionGun, dominionAmmo;
        private int mode, left;

        private static int mode(ItemStack gun) {
            return gun.hasTagCompound() ? gun.getTagCompound()
                .getCompoundTag("gtsr.weapon")
                .getInteger("mode") : 0;
        }

        boolean same(ItemStack gun, ItemStack ammo) {
            return launcher == gun && supply == ammo
                && mode == mode(gun)
                && (dominionGun == null || ItemStack.areItemStacksEqual(dominionGun, gun)
                    && ItemStack.areItemStacksEqual(dominionAmmo, ammo));
        }

        int afterShot(ItemStack gun, ItemStack ammo, int capacity, int reload, int wait) {
            if (left == 0 || !same(gun, ammo)) {
                launcher = gun;
                supply = ammo;
                mode = mode(gun);
                dominionGun = gun.hasTagCompound() && gun.getTagCompound()
                    .hasKey("GunId", 8) ? gun.copy() : null;
                dominionAmmo = dominionGun == null || ammo == null ? null : ammo.copy();
                left = capacity;
            }
            // Windup keeps this cooldown even when a target dies or navigation interrupts the next aim.
            return --left == 0 ? Math.max(wait, reload) : wait;
        }

        void clear() {
            launcher = supply = dominionGun = dominionAmmo = null;
            left = 0;
        }
    }

    /** Work on copies. A cancelled spawn, stale slot or failing callback must never leave a free projectile. */
    static final class Shot {

        final ItemStack weapon, ammo;
        private final ItemStack original, rounds, liveWeapon, liveAmmo;
        private final int weaponSlot, ammoSlot;
        private final boolean tracked;
        private Form training;
        boolean preserve, reserve;
        private boolean pendant;
        private ItemStack borrowed;
        boolean finished;
        int feedCapacity, feedReload;
        Entity projectile;
        LatteGuns.Field field;
        MobFirearms.Use use;
        LatteDominion dominion;

        Shot(ItemStack live, ItemStack supply) {
            this(live, RANGED, supply, supply == live ? RANGED : supply == null ? LatteLoadout.INTERNAL : AMMO, false);
        }

        Shot(LatteLoadout selected) {
            this(selected.weapon, selected.weaponSlot, selected.ammo, selected.ammoSlot, true);
        }

        Shot(LatteLoadout selected, LatteSession s) {
            this(selected);
            training = s.growth.training;
            preserve = s.bond.charm(LatteCharm.Kind.PRESERVE);
            pendant = s.bond.charm(LatteCharm.Kind.RESERVE);
            reserve = pendant && LatteGuns.acceptsReserve(selected.type, weapon);
        }

        private boolean authorized(LatteSession s) {
            return training == s.growth.training && preserve == s.bond.charm(LatteCharm.Kind.PRESERVE)
                && pendant == s.bond.charm(LatteCharm.Kind.RESERVE);
        }

        private boolean loading(ReserveFeed feed) {
            Kind k = kind(weapon);
            if (k == Kind.CORE) return ammo != null && borrowed == null && MobFirearms.loaded(weapon) == 0;
            if ((k == Kind.QLZ || k == Kind.GTMD) && reserve && feed.same(liveWeapon, liveAmmo)) return feed.left == 0;
            if (k == Kind.NODE || k == Kind.CONTAINMENT) return false;
            if (k.gun()) return ammo != null && !LatteGuns.linked(weapon, ammo);
            return (k == Kind.GTMD || k == Kind.CROSS) && ammo != null;
        }

        /** Core can load external rounds. A waived reload lives only for this uninterrupted draw, never in the pack. */
        void prepareCore(long time) {
            if (!reserve) {
                use = MobFirearms.prepare(weapon, ammo, time);
                return;
            }
            if (borrowed == null) borrowed = weapon.copy();
            use = MobFirearms.prepare(borrowed, ammo == null ? null : ammo.copy(), time);
            if (ammo == null && MobFirearms.loaded(borrowed) == 0) borrowed = null;
        }

        private Shot(ItemStack live, int slot, ItemStack supply, int source, boolean tracked) {
            liveWeapon = live;
            liveAmmo = supply;
            weaponSlot = slot;
            ammoSlot = source;
            this.tracked = tracked;
            original = live.copy();
            weapon = original.copy();
            rounds = supply == live || supply == null ? null : supply.copy();
            ammo = supply == live ? weapon : rounds == null ? null : rounds.copy();
        }

        private boolean sameSource(LatteLoadout current) {
            return current != null && current.weaponSlot == weaponSlot
                && current.ammoSlot == ammoSlot
                && current.weapon == liveWeapon
                && current.ammo == liveAmmo;
        }

        boolean matches(LatteLoadout current) {
            return sameSource(current) && ItemStack.areItemStacksEqual(finished ? weapon : original, liveWeapon)
                && (rounds == null || ItemStack.areItemStacksEqual(finished ? ammo : rounds, liveAmmo));
        }

        // The first shot changes the ammo source from a pack to the same weapon's paid magazine.
        // Its native firing interval already includes the next aim. Do not add four ticks to the second shot.
        boolean justLoaded(LatteLoadout current) {
            return finished
                && (current.type == Kind.QLZ || current.type == Kind.CONTAINMENT || current.type == Kind.GTMD)
                && current.ammoSlot == LatteLoadout.INTERNAL
                && liveAmmo != null
                && current.weaponSlot == weaponSlot
                && current.weapon == liveWeapon
                && ItemStack.areItemStacksEqual(weapon, liveWeapon);
        }

        boolean unchanged(LattePack pack) {
            return LatteLoadout.accessible(pack, weaponSlot) && pack.getStackInSlot(weaponSlot) == liveWeapon
                && ItemStack.areItemStacksEqual(original, liveWeapon)
                && (rounds == null
                    || LatteLoadout.accessible(pack, ammoSlot) && pack.getStackInSlot(ammoSlot) == liveAmmo
                        && ItemStack.areItemStacksEqual(rounds, liveAmmo));
        }

        private boolean current(LatteSession session) {
            LattePack pack = session.bond.pack;
            return (!tracked || (session.weapons.drawing == this && session.body != null
                && !session.body.isDead
                && authorized(session)
                && sameSource(
                    LatteLoadout.current(pack, training, weaponSlot, session.body.worldObj.getTotalWorldTime()))))
                && unchanged(pack);
        }

        boolean aim(LatteSession s, EntityLivingBase target, EntityArrow arrow, float speed, float spread) {
            return aim(s, target, arrow, speed, spread, elevation(s.body, target, Kind.ARROW, speed, 0));
        }

        boolean aim(LatteSession s, EntityLivingBase target, EntityArrow arrow, float speed, float spread, double dy) {
            if (!(speed > 0) || speed > 100 || !Double.isFinite(dy) || !Float.isFinite(spread)) return false;
            LatteActor from = s.body;
            arrow.shootingEntity = from;
            arrow.getEntityData()
                .setBoolean(SHOT, multiplier(s.growth.training, true) > 1);
            arrow.setPosition(from.posX, from.posY + from.getEyeHeight(), from.posZ);
            arrow.setThrowableHeading(target.posX - arrow.posX, dy, target.posZ - arrow.posZ, speed, spread);
            projectile = arrow;
            return true;
        }

        boolean commit(LatteSession s, ItemStack live, ItemStack supply, boolean duet) {
            if (finished) return false;
            finished = true;
            boolean paid = false;
            try {
                if (live != liveWeapon || supply != liveAmmo || !current(s)) return false;
                if ((projectile != null ? 1 : 0) + (field != null ? 1 : 0)
                    + (use != null ? 1 : 0)
                    + (dominion != null ? 1 : 0) != 1) return false;
                // A personal duel has one scripted hit. Never also launch a world projectile or an area field.
                if (!duet && projectile != null
                    && (!projectile.worldObj.spawnEntityInWorld(projectile) || projectile.isDead || !current(s)))
                    return false;
                if (!duet && field != null && (!field.admit() || !current(s))) return false;
                LattePack pack = s.bond.pack;
                if (rounds != null && !ItemStack.areItemStacksEqual(rounds, ammo)) {
                    apply(supply, ammo);
                    pack.used(ammoSlot);
                }
                if (!ItemStack.areItemStacksEqual(original, weapon)) {
                    apply(live, weapon);
                    pack.used(weaponSlot);
                }
                if (!duet && field != null && field.active()) s.weapons.deploy(field);
                paid = true;
                return true;
            } finally {
                if (!paid && projectile != null) projectile.setDead();
                if (field != null && (!paid || duet)) field.cancel();
            }
        }

        private static void apply(ItemStack live, ItemStack staged) {
            if (live.getItemDamage() != staged.getItemDamage()) live.setItemDamage(staged.getItemDamage());
            live.stackSize = staged.stackSize;
            live.setTagCompound(staged.getTagCompound());
        }
    }

    static int level(Enchantment enchant, ItemStack stack) {
        return EnchantmentHelper.getEnchantmentLevel(enchant.effectId, stack);
    }

    static void mark(Entity projectile) {
        projectile.getEntityData()
            .setBoolean(SHOT, true);
    }

    // Class.getMethod resolves unrelated descriptors, including TConstruct's client-only crosshair on dedicated
    // servers.
    static MethodHandle virtualMethod(Class<?> type, String name, Class<?> result, Class<?>... args)
        throws ReflectiveOperationException {
        return MethodHandles.publicLookup()
            .findVirtual(type, name, MethodType.methodType(result, args));
    }

    static MethodHandle staticMethod(Class<?> type, String name, Class<?> result, Class<?>... args)
        throws ReflectiveOperationException {
        return MethodHandles.publicLookup()
            .findStatic(type, name, MethodType.methodType(result, args));
    }

    static MethodHandle constructor(Class<?> type, Class<?>... args) throws ReflectiveOperationException {
        return MethodHandles.publicLookup()
            .findConstructor(type, MethodType.methodType(void.class, args));
    }

    static void unavailable(String mod, Throwable error) {
        if (error instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
        GTInterestingThing.LOG
            .warn("Latte cannot use the installed {} weapon API. Falling back to direct defense.", mod, error);
    }
}
