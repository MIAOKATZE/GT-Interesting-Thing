// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityMinecartEmpty;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.server.management.ServerConfigurationManager;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.util.Vec3;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.Teleporter;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;

import com.cleanroommc.modularui.api.RecipeViewerSettings;
import com.cleanroommc.modularui.factory.GuiData;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.ItemSlotSH;
import com.cleanroommc.modularui.value.sync.ModularSyncManager;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteGrowth.Trial;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.latte.LatteSupply.Kind;
import com.miaokatze.gtit.register.BlockRegistrar;
import com.miaokatze.gtit.testlab.ProbeContext;
import com.miaokatze.gtit.testlab.ProbeScenario;
import com.miaokatze.gtit.testlab.ProbeTask;
import com.miaokatze.gtit.testlab.SilentProbeConnection;
import com.miaokatze.gtit.testlab.TestLabDimension;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.registry.GameRegistry;
import io.netty.channel.embedded.EmbeddedChannel;

/** Native, disconnected synthetic owner. No player-list insertion or global login simulation. */
public final class LatteNativeScenario implements ProbeScenario {

    @Override
    public String id() {
        return "native-latte";
    }

    @Override
    public boolean defaultEnabled() {
        return false;
    }

    @Override
    public ProbeTask start(ProbeContext c) {
        WorldServer w = c.world();
        UUID id = UUID.nameUUIDFromBytes(("gtit-latte/" + c.runId()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        EntityPlayerMP p = new EntityPlayerMP(
            MinecraftServer.getServer(),
            w,
            new GameProfile(id, "LatteTest"),
            new ItemInWorldManager(w));
        // Other hurt listeners ask FML for a dispatch attribute even on a synthetic owner.
        // An embedded Netty channel supplies that attribute without a socket or a registered player.
        EmbeddedChannel channel = new EmbeddedChannel(new SilentProbeConnection(p).netManager);
        c.onCleanup(channel::finish);
        p.dimension = w.provider.dimensionId;
        p.setPosition(c.x(8) + .5, c.y(2), c.z(8) + .5);
        p.capabilities.allowEdit = true;
        LatteLedger data = LatteLedger.get(w);
        if (data.find(id) != null) throw new IllegalStateException("Unexpected existing owner");
        c.onCleanup(() -> {
            LatteService.detach(p);
            Bond b = data.find(id);
            if (b != null) data.rollback(b);
            p.inventory.clearInventory(null, -1);
            p.setDead();
            c.check(
                "release-owner",
                data.find(id) == null && LatteService.active(p) == null,
                "Only this run's owner removed");
        });
        return new ProbeTask() {

            private int tick;
            private int newPlayerTicks = 60;
            private LatteSession s;
            private LatteActor newborn;
            private long unboxedAt, lastGreetingTick;
            private LatteWeaponProbe.Carbine carbine;
            private long nextOrder;
            private boolean served;
            private long hurtAt;
            private LattePresenceProbe presence;
            private LatteActor arriving;
            private LatteActor[] rejected;
            private int arrivalAge;
            private long placedAt, lastSeatTick;
            private long heldAt = -1;

            @Override
            public boolean tick() {
                // A disconnected MP has no automatic network update. Let vanilla's spawn protection expire,
                // including on integrated servers and dedicated servers with PvP disabled.
                if (newPlayerTicks > 0) {
                    p.onUpdate();
                    newPlayerTicks--;
                    return false;
                }
                if (presence != null) {
                    if (arriving == null) {
                        if (!presence.tick()) return false;
                        prepareSeat(c, s);
                        arriving = s.body;
                        arrivalAge = arriving.ticksExisted;
                        lastSeatTick = placedAt = s.now();
                        return false;
                    }
                    long time = s.now();
                    if (time == lastSeatTick) return false;
                    lastSeatTick = time;
                    if (heldAt >= 0) {
                        s.tick();
                        return heldUse(c, s, time - heldAt);
                    }
                    if (rejected != null) {
                        // Vanilla removes actors retired after a successful join on the next world tick.
                        boolean gone = true;
                        for (LatteActor actor : rejected) {
                            gone &= actor != null && actor.isDead
                                && actor.session == null
                                && w.getEntityByID(actor.getEntityId()) == null
                                && !w.loadedEntityList.contains(actor);
                        }
                        c.check("greeting-join-cleanup", gone, "Neither rolled-back kitten remained in the world");
                        // Finish the rescue session, then exercise real world interactions without an open menu.
                        p.setPosition(c.x(8) + .5, c.y(2), c.z(10) + .5);
                        LatteService.connect(p);
                        s = LatteService.active(p);
                        s.actions.run(Action.RECALL);
                        heldAt = time;
                        return heldUse(c, s, 0);
                    }
                    s.tick();
                    // Teleport clears velocity. The first living update applies gravity, the next tests the floor.
                    int elapsed = arriving.ticksExisted - arrivalAge;
                    if (time - placedAt < 8 && s.body == arriving && (elapsed < 2 || !arriving.onGround)) return false;
                    rejected = checkSessionEnds(c, s, arriving, elapsed);
                    return false;
                }
                if (tick == 1) {
                    // The disconnected owner is outside the server player list. Advance her real session once
                    // per overworld tick while the actor receives its normal world updates.
                    long time = s.now();
                    if (time == lastGreetingTick) return false;
                    if (time != lastGreetingTick + 1) throw new AssertionError("Missed a first-meeting tick");
                    lastGreetingTick = time;
                    s.tick();
                    long elapsed = time - unboxedAt;
                    if (elapsed == 3) {
                        p.setPosition(c.x(14) + .5, c.y(2), c.z(8) + .5);
                    } else if (elapsed == 21) {
                        c.check(
                            "emerge-still",
                            newborn.getNavigator()
                                .noPath(),
                            "No path behind a retreating owner");
                        p.setPosition(c.x(8) + .5, c.y(2), c.z(10) + .5);
                    }
                    if (elapsed == LattePose.EMERGE_TICKS - 4 || elapsed == LattePose.EMERGE_TICKS) {
                        p.setSneaking(true);
                        try {
                            newborn.interact(p);
                        } finally {
                            p.setSneaking(false);
                        }
                    }
                    boolean same = LatteService.active(p) == s && s.body == newborn
                        && s.ticketed()
                        && w.getEntityByID(newborn.getEntityId()) == newborn
                        && newborn.getDistanceSq(c.x(7) + .5, c.y(2), c.z(8) + .5) < .01;
                    if (elapsed < LattePose.EMERGE_TICKS) {
                        if (!same || newborn.pose() != LattePose.EMERGE
                            || s.poseRemaining() != LattePose.EMERGE_TICKS - elapsed)
                            throw new AssertionError(
                                "Interrupted emergence at tick " + elapsed + ": " + newborn.pose());
                        return false;
                    }
                    c.check(
                        "greeting-on-box",
                        same && elapsed == LattePose.EMERGE_TICKS
                            && newborn.pose() == LattePose.HELLO
                            && s.poseRemaining() == 48,
                        "The original kitten greeted her owner on the consumed box at tick " + elapsed);
                    c.check(
                        "emerge-held-use",
                        p.openContainer == p.inventoryContainer && newborn.pose() == LattePose.HELLO,
                        "Repeating the opening press did not interrupt the emergence or greet twice");
                    newborn = null;
                }
                if (tick == 11 && s.now() == hurtAt) return false;
                if (carbine != null) {
                    if (!carbine.ready()) return false;
                    carbine = null;
                    LatteCoffeeProbe.busy(c, s, true);
                    nextOrder = s.now() + 4;
                    return false;
                }
                if (nextOrder != 0) {
                    if (s.now() < nextOrder) return false;
                    if (!served) {
                        LatteCoffeeProbe.busy(c, s, false);
                        served = true;
                        nextOrder = s.now() + 4;
                        return false;
                    }
                    nextOrder = 0;
                }
                switch (++tick) {
                    case 1 -> {
                        for (int i = 2; i <= 15; i++)
                            for (int j = 2; j <= 15; j++) c.setBlock(i, 1, j, Blocks.stone, 0);
                        p.setPosition(c.x(8) + .5, c.y(2), c.z(10) + .5);
                        c.setBlock(7, 2, 8, BlockRegistrar.latteBox, 0);
                        c.setBlock(9, 2, 8, BlockRegistrar.latteBox, 0);
                        LatteService.adopt(c.player("not-owner"), c.x(7), c.y(2), c.z(8));
                        c.check(
                            "automation-refused",
                            w.getBlock(c.x(7), c.y(2), c.z(8)) == BlockRegistrar.latteBox,
                            "Fake players cannot bind cats");
                        BlockRegistrar.latteBox.onBlockActivated(w, c.x(7), c.y(2), c.z(8), p, 1, .5F, .5F, .5F);
                        s = LatteService.active(p);
                        if (s == null || s.body == null)
                            throw new IllegalStateException("Missing bound body after activation");
                        newborn = s.body;
                        unboxedAt = lastGreetingTick = s.now();
                        c.check(
                            "emerge-on-box",
                            newborn.pose() == LattePose.EMERGE && s.poseRemaining() == LattePose.EMERGE_TICKS
                                && newborn.getDistanceSq(c.x(7) + .5, c.y(2), c.z(8) + .5) < .01
                                && w.getEntityByID(newborn.getEntityId()) == newborn
                                && data.find(id) == s.bond,
                            "The first tracked pose is the parcel rising in place");
                        BlockRegistrar.latteBox.onBlockActivated(w, c.x(9), c.y(2), c.z(8), p, 1, .5F, .5F, .5F);
                        c.check(
                            "one-box-only",
                            w.isAirBlock(c.x(7), c.y(2), c.z(8))
                                && w.getBlock(c.x(9), c.y(2), c.z(8)) == BlockRegistrar.latteBox
                                && LatteService.active(p) == s
                                && s.body == newborn
                                && data.find(id) == s.bond
                                && data.adopt(id) == null,
                            "Second box remains in the world");
                        c.check(
                            "chunk-ticket",
                            s.ticketed() && w.getPersistentChunks()
                                .containsKey(new ChunkCoordIntPair(s.body.chunkCoordX, s.body.chunkCoordZ)),
                            "Owner lease covers the current chunk");
                    }
                    case 7 -> {
                        // Core registers recipes at first tick END, after this scenario may already have started.
                        LatteSupplyProbe.run(c);
                        LatteStorageProbe.run(c);
                        checkLanding(c, s);
                        checkDamage(c, p, s);
                        ItemStack bell = c.mark(GTITItemList.LatteBell.get(1));
                        p.inventory.setInventorySlotContents(0, bell);
                        s.actions.run(Action.EQUIP);
                        checkMemories(c, s, bell);
                        ItemStack armor = c.mark(new ItemStack(Items.diamond_chestplate, 1, 15));
                        p.inventory.setInventorySlotContents(0, armor);
                        s.actions.run(Action.EQUIP);
                        c.check(
                            "wear-armor",
                            s.bond.pack.getStackInSlot(LattePack.CHEST) == armor && s.bond.armor() == 8
                                && s.body.style() == Form.KITTEN.ordinal(),
                            "Armor protects without changing appearance");
                        float health = s.body.getMaxHealth();
                        s.body.setHealth(health);
                        s.body.hurtResistantTime = 0;
                        s.body.attackEntityFrom(DamageSource.cactus, 5);
                        float physical = health - s.body.getHealth();
                        s.body.hurtResistantTime = 0;
                        s.body.setHealth(health);
                        s.body.attackEntityFrom(DamageSource.generic, 5);
                        float bypass = health - s.body.getHealth();
                        c.check(
                            "armor-bypass",
                            Math.abs(physical - 5 * 17F / 25) < .001 && Math.abs(bypass - 5) < .001,
                            "Damage with eight armor points: physical=" + physical + ", generic=" + bypass);
                        s.body.setHealth(health);
                        s.body.hurtResistantTime = 0;
                        LatteCharmProbe.wear(c, s, bell);
                        s.actions.run(Action.STAY);
                        s.actions.run(Action.MOUNT);
                        c.check(
                            "stay-independent-of-portrait",
                            s.bond.stay && !s.bond.mounted && !s.body.isDead,
                            "Stationary actor remains live");
                    }
                    case 11 -> {
                        LatteActor prior = s.body;
                        LatteService.detach(p);
                        c.check(
                            "unpin",
                            prior.isDead && !s.ticketed() && LatteService.active(p) == null,
                            "Body retired and lease released");
                        LatteService.connect(p);
                        s = LatteService.active(p);
                        c.check(
                            "reconnect",
                            s.body != prior && s.ticketed()
                                && LatteCharmProbe.trio(s.bond)
                                && s.bond.stay
                                && s.growth.bond() == 54
                                && s.growth.experience == 20
                                && s.growth.memories == 4
                                && s.growth.progress == 2,
                            "Restore saved assignment and state");
                        p.setPosition(c.x(19) + .5, c.y(2), c.z(8) + .5);
                        // This owner isn't on the player list. Resolve Forge's actual net loss on the next tick.
                        hurtAt = s.now();
                        LattePresenceProbe.hit(p, .35F);
                    }
                    case 12 -> {
                        s.tick();
                        c.check(
                            "worry-at-home",
                            s.body.pose() == LattePose.WORRY_SEATED && s.bond.stay,
                            "Concern without leaving home");
                        LatteRescueProbe.seat(c, s);
                        p.setPosition(s.body.posX + 12, s.body.posY, s.body.posZ);
                        c.check(
                            "rescue-visit",
                            s.together() && !s.rescue(DamageSource.fall) && s.bond.stay && !s.returning(),
                            "A seat exactly twelve blocks away is still a visit");
                        LatteRescueProbe.away(c, s);
                        c.check(
                            "excluded-rescue",
                            !s.rescue(DamageSource.outOfWorld) && !s.rescue(DamageSource.generic)
                                && !s.rescue(DamageSource.causePlayerDamage(c.player("other"))),
                            "Void, generic and PvP excluded");
                        excludedDeaths(c, s);
                        p.setHealth(0);
                        p.onDeath(DamageSource.fall);
                        c.check(
                            "natural-death-hook",
                            p.isEntityAlive() && !s.bond.stay
                                && s.bond.rescue == s.now() + 2400
                                && s.body.pose() == LattePose.RESCUE
                                && !s.rescue(DamageSource.fall),
                            "Forge death cancellation, one rescue and a fixed two-minute cooldown with the Star");
                        LatteRescueProbe.effects(c, s);
                        c.check(
                            "rescue-remembers-home",
                            s.returning() && s.bond.returnAt > s.now(),
                            "Emergency recall retains a pending return to the original seat");
                        s.actions.run(Action.FOLLOW);
                        c.check("follow-overrides-return", !s.returning() && !s.bond.stay, "Explicit follow wins");
                        LatteRescueProbe.priority(c, s);
                        ItemStack cargo = c.mark(new ItemStack(Items.dye, 7, 11).setStackDisplayName("home"));
                        s.bond.pack.set(LattePack.CARGO, cargo);
                        NBTTagCompound saved = s.bond.write();
                        LatteLedger loaded = new LatteLedger("probe");
                        Bond reloaded = loaded.adopt(id);
                        loaded.setDirty(false);
                        reloaded.read(saved);
                        c.check(
                            "pack-roundtrip",
                            saved.hasKey("Gear0") && !saved.hasKey("Pack0")
                                && !loaded.isDirty()
                                && reloaded.gear[0] == reloaded.pack.getStackInSlot(LattePack.CHARM)
                                && ItemStack.areItemStacksEqual(cargo, reloaded.pack.getStackInSlot(LattePack.CARGO))
                                && saved.equals(reloaded.write()),
                            "Native registry IDs, quantity, dye metadata, name and run tag; dirty=" + loaded.isDirty()
                                + differences(saved, reloaded.write()));
                        s.bond.pack.set(LattePack.CARGO, null);
                        c.check(
                            "gear-roundtrip",
                            ItemStack.areItemStacksEqual(s.bond.gear[0], reloaded.gear[0])
                                && ItemStack.areItemStacksEqual(s.bond.gear[3], reloaded.gear[3])
                                && LatteCharmProbe.trio(reloaded)
                                && reloaded.rescue == s.bond.rescue,
                            "Damage, run tags and recharge time survive NBT");
                        s.actions.run(Action.CHEST);
                        c.check(
                            "take-off",
                            s.bond.gear[3] == null && p.inventory.getStackInSlot(1) != null,
                            "Armor returned to an empty inventory slot");
                        LatteCharmProbe.clearTrio(c, s);
                    }
                    case 13 -> {
                        s.threat = null;
                        s.bond.stay = false;
                        p.setPosition(c.x(10) + .5, c.y(2), c.z(8) + .5);
                        s.appear(w, c.x(7) + .5, c.y(2), c.z(9) + .5);
                        s.body.onGround = true;
                        s.body.pose(LattePose.IDLE);
                        LatteWeaponProbe.run(c, s);
                        carbine = new LatteWeaponProbe.Carbine(c, s);
                        c.check(
                            "post-weapon-restore",
                            s.bond.pack.getStackInSlot(LattePack.MELEE) == null
                                && s.bond.pack.getStackInSlot(LattePack.RANGED) == null
                                && s.bond.pack.getStackInSlot(LattePack.AMMO) == null,
                            "No equipment is retained from the projectile fixtures");
                    }
                    case 14 -> checkContainer(c, s);
                    case 15 -> {
                        checkPickup(c, s);
                        checkTrust(c, s);
                    }
                    case 16 -> {
                        // The actual optional fight runs in the private integrated overworld.
                        c.setBlock(8, 1, 12, BlockRegistrar.battlefield, BattlefieldMarker.PAW);
                        s.growth.targetX = c.x(8);
                        s.growth.targetZ = c.z(12);
                        s.appear(w, p.posX - 2, c.y(2), p.posZ + 1);
                        s.actions.run(Action.DUET);
                        c.check(
                            "duet-outside-overworld",
                            p.dimension == w.provider.dimensionId && p.dimension != 0
                                && BattlefieldMap.isMarker(w, c.x(8), c.y(1), c.z(12))
                                && !s.atShelf()
                                && !s.bond.stay
                                && s.canManage()
                                && s.growth.trial == Trial.NONE,
                            "A marker in the wrong dimension cannot start a fight");
                        progression(c, s);
                    }
                    case 17 -> {
                        s.actions.run(Action.DUET);
                        c.check(
                            "duet-still-requires-overworld",
                            p.dimension != 0 && !s.atShelf()
                                && s.canManage()
                                && s.growth.form() == Form.SOLDIER
                                && s.growth.trial == Trial.NONE,
                            "Training does not bypass the dimension check");
                        s.actions.run(Action.UNPIN);
                        c.check(
                            "follow-current-appearance",
                            s.body.style() == Form.SOLDIER.ordinal(),
                            "Releasing the pin shows the earned form");
                        LatteHungerProbe.run(c, s);
                        presence = new LattePresenceProbe(c, s);
                    }
                }
                return false;
            }
        };
    }

    /** Vanilla repeats a held right click every four ticks. Six quiet ticks represent a fresh press. */
    private static boolean heldUse(ProbeContext c, LatteSession s, long elapsed) {
        EntityPlayerMP p = s.owner;
        if (elapsed == 0) {
            p.setSneaking(false);
            p.inventory.currentItem = 0;
            LatteHungerProbe.nextMeal(s);
            p.inventory.setInventorySlotContents(0, c.mark(new ItemStack(Items.apple)));
            s.body.interact(p);
            if (p.getHeldItem() != null || !s.body.pose()
                .eating() || s.bond.meal <= s.now()) throw new AssertionError("The last apple was not eaten");
        } else if (elapsed == 4 || elapsed == 8) {
            s.body.interact(p);
            if (p.openContainer != p.inventoryContainer || !s.body.pose()
                .eating()) throw new AssertionError("The empty hand reopened the book at +" + elapsed);
            if (elapsed == 8) c.check(
                "held-use-last-bite",
                p.getHeldItem() == null && s.bond.meal == s.now() + 1200 - elapsed,
                "Two empty-hand repeats left the eating animation and the original meal deadline intact");
        } else if (elapsed == 14 || elapsed == 18 || elapsed == 22 || elapsed == 28) {
            if (elapsed == 14) {
                s.bond.pack.set(LattePack.CHEST, c.mark(new ItemStack(Items.iron_chestplate)));
                p.inventory.setInventorySlotContents(0, c.mark(new ItemStack(Items.diamond_chestplate)));
            }
            s.body.interact(p);
            boolean fresh = elapsed == 28;
            ItemStack worn = s.bond.pack.getStackInSlot(LattePack.CHEST);
            if (worn == null || p.getHeldItem() == null
                || worn.getItem() != (fresh ? Items.iron_chestplate : Items.diamond_chestplate)
                || p.getHeldItem()
                    .getItem() != (fresh ? Items.diamond_chestplate : Items.iron_chestplate))
                throw new AssertionError("Unexpected armor swap at +" + elapsed);
            if (fresh) {
                c.check(
                    "held-use-armor",
                    p.openContainer == p.inventoryContainer && worn.stackSize == 1 && p.getHeldItem().stackSize == 1,
                    "Held repeats did not swap armor back, and a later press exchanged both pieces once");
                return true;
            }
        }
        if (elapsed > 28) throw new AssertionError("Skipped a held-use tick");
        return false;
    }

    private static void checkMemories(ProbeContext c, LatteSession s, ItemStack bell) {
        EntityPlayerMP p = s.owner;
        LatteGrowth g = s.growth;
        int hour = LatteGrowth.HEART_UNITS;
        int home = LatteGrowth.PET | LatteGrowth.MEAL;
        s.actions.run(Action.TRAIN_POWER);
        // Exercise the production per-second transition, without advancing world or wall-clock time.
        for (int i = 0; i < 7500; i++) g.accompany(false);
        c.check(
            "idle-limit",
            hour == 14400 && g.progress == 2 * hour
                && g.care == 0
                && g.memories == 0
                && g.bond == 50
                && g.total() == 0
                && g.experience == 0,
            "Two banked hours are the limit. Time alone raises neither affection, growth nor stats");
        s.actions.run(Action.PET);
        long nextPet = s.bond.affection;
        s.actions.run(Action.PET);
        c.check(
            "pet-cooldown",
            nextPet > s.now() && s.bond.affection == nextPet && s.bond.gear[0] == bell && p.getHeldItem() == null,
            "Petting leaves the bell equipped");
        s.bond.affection = 0;
        s.actions.run(Action.PET);
        c.check(
            "pet-only",
            g.care == LatteGrowth.PET && g.progress == 2 * hour
                && g.memories == 0
                && g.bond == 50
                && g.total() == 0
                && g.experience == 0,
            "Even a second accepted pet is only one kind of experience");
        p.inventory.setInventorySlotContents(0, c.mark(new ItemStack(Items.cooked_chicken, 4)));
        LatteHungerProbe.nextMeal(s);
        s.actions.run(Action.FEED);
        s.actions.run(Action.FEED);
        c.check(
            "meal-cost",
            p.getHeldItem() != null && p.getHeldItem().stackSize == 3,
            "A second meal during cooldown costs nothing");
        c.check(
            "two-banked-memories",
            g.care == 0 && g.lastMemory == home
                && g.memories == 2
                && g.progress == 0
                && g.bond == 52
                && g.experience == 10
                && g.power == 8
                && g.guard == 2
                && g.agility == 2,
            "The meal settles two banked hours together, with the selected power focus");
        for (int i = 0; i < 3600; i++) g.accompany(false);
        for (int i = 0; i < 2; i++) {
            LatteCoffeeProbe.clearTable(s);
            LatteHungerProbe.nextMeal(s);
            s.actions.run(Action.FEED);
        }
        c.check(
            "meals-only",
            g.care == LatteGrowth.MEAL && g.memories == 2
                && g.progress == hour
                && g.bond == 52
                && g.experience == 10
                && g.total() == 12
                && p.getHeldItem() != null
                && p.getHeldItem().stackSize == 1,
            "Two accepted meals cannot spend the next hour on their own");
        s.remember(LatteGrowth.JOURNEY);
        c.check(
            "journey-meal",
            g.care == 0 && g.memories == 3
                && g.bond == 53
                && g.progress == 0
                && g.lastMemory == (LatteGrowth.JOURNEY | LatteGrowth.MEAL),
            "An outing complements the meal exactly once");
        s.bond.affection = 0;
        LatteHungerProbe.nextMeal(s);
        s.actions.run(Action.PET);
        s.actions.run(Action.FEED);
        c.check(
            "memories-need-time",
            g.care == home && g.memories == 3 && g.experience == 15 && p.getHeldItem() == null,
            "Two kinds of interaction still need time together");
        g.progress = hour - 3;
        s.bond.counterTicks = 19;
        s.tick();
        c.check(
            "cross-hour",
            g.bond == 54 && g.experience == 20
                && g.memories == 4
                && g.progress == 2
                && g.power == 16
                && g.guard == 4
                && g.agility == 4
                && g.care == 0
                && g.lastMemory == home,
            "A bell second supplies five quarter-seconds. The two unused units survive settlement");
        g.journey = 37;
        Bond copy = new LatteLedger("memories").adopt(s.bond.owner);
        copy.read(s.bond.write());
        c.check(
            "memory-save",
            copy.growth.journey == 37 && copy.growth.memories == 4
                && copy.growth.lastMemory == home
                && copy.growth.progress == 2
                && copy.growth.care == 0
                && copy.growth.experience == 20,
            "Distance, latest memory, unused time and growth round-trip through the real bond");
    }

    private static void checkTrust(ProbeContext c, LatteSession s) {
        LatteGrowth g = s.growth;
        EntityPlayerMP owner = s.owner;
        double x = owner.posX, y = owner.posY, z = owner.posZ;
        float yaw = owner.rotationYaw, pitch = owner.rotationPitch;
        Container previous = owner.openContainer;
        EntityZombie foe = new EntityZombie(c.world());
        foe.setPosition(s.body.posX + 1, s.body.posY, s.body.posZ);
        long start = s.now() + 720;
        try {
            owner.openContainer = owner.inventoryContainer;
            owner.setPosition(s.body.posX, s.body.posY, s.body.posZ - 3);
            owner.rotationPitch = (float) -Math
                .toDegrees(Math.atan2(s.body.posY + s.body.getEyeHeight() - owner.posY - owner.getEyeHeight(), 3));
            owner.rotationYaw = 180;
            int before = g.bond;
            s.bond.stay = true;
            s.bond.mounted = true;
            for (int i = 0; i < 3; i++) s.trust(foe, false, start - 720 + i * 60);
            c.check(
                "stay-no-penalty",
                !s.travelling() && g.bond == before,
                "A mounted portrait cannot create walking credit or neglect while Latte waits at home");
            s.bond.stay = false;
            c.check(
                "journey-close",
                s.travelling() && owner.canEntityBeSeen(s.body),
                "Latte is following in clear sight at three blocks");
            for (int i = 0; i < 3; i++) s.trust(foe, false, start - 540 + i * 60);
            c.check("unseen-injury", g.bond == before, "An incident behind the owner carries no penalty");
            owner.hurtTime = 0;
            owner.clearItemInUse();
            owner.rotationYaw = 0;
            for (int i = 0; i < 3; i++) s.trust(foe, false, start - 360 + i * 60);
            c.check("idle-injury", g.bond == before, "A stationary view alone cannot prove the owner is active");
            s.trust(foe, false, start);
            owner.rotationYaw = 4;
            s.trust(foe, false, start + 60);
            c.check("brief-injury", g.bond == before, "Two hits within the response window carry no penalty");
            owner.rotationYaw = 8;
            s.trust(foe, false, start + 120);
            c.check(
                "sustained-injury",
                g.bond == before - 1 && g.care == 0,
                "Three unanswered hits over six seconds cost one affection");
            c.check(
                "one-incident-hour",
                s.bond.nextNeglect >= start + 120 + 60 * 60 * 20,
                "A second penalty cannot occur in the same hour");
            s.trust(foe, false, start + 130);
            s.trust(foe, true, start + 140);
            c.check(
                "assistance-recorded",
                g.care == LatteGrowth.HELP && g.bond == before - 1 && g.memories == 4,
                "Prompt assistance records a shared fight without granting immediate affection");
            g.progress = LatteGrowth.HEART_UNITS;
            s.remember(LatteGrowth.JOURNEY);
            c.check(
                "behavior-only",
                g.memories == 4 && g.bond == before - 1 && g.experience == 20 && g.progress == LatteGrowth.HEART_UNITS,
                "Walking and helping form one category, not two rewards");
            s.bond.affection = 0;
            s.actions.run(Action.PET);
            c.check(
                "assistance-reward",
                g.bond == before + 1 && g.care == 0
                    && g.memories == 5
                    && g.experience == 25
                    && (g.lastMemory & LatteGrowth.HELP) != 0,
                "Petting after a shared fight earns the support bonus once");
        } finally {
            owner.setPosition(x, y, z);
            owner.rotationYaw = yaw;
            owner.rotationPitch = pitch;
            owner.openContainer = previous;
            foe.setDead();
            s.threat = null;
        }
    }

    private static int slot(PanelSyncManager sync, String key, int index) {
        if (!(sync.findSyncHandlerNullable(key, index) instanceof ItemSlotSH handler))
            throw new IllegalStateException("Missing real slot " + key + "/" + index);
        return handler.getSlot().slotNumber;
    }

    private static void checkContainer(ProbeContext c, LatteSession s) {
        EntityPlayerMP p = s.owner;
        ModularSyncManager sync = new ModularSyncManager(false);
        PanelSyncManager panel = new PanelSyncManager(sync, true);
        UISettings settings = new UISettings(RecipeViewerSettings.DUMMY);
        LattePack pack = LatteContainer.bind(p, panel, settings);
        LatteMeal.bind(p, panel);
        LatteContainer book = (LatteContainer) settings.createContainer();
        Container previous = p.openContainer;
        double x = p.posX, y = p.posY, z = p.posZ;
        try {
            book.construct(p, sync, settings, LatteHandbook.ID, new GuiData(p));
            p.openContainer = book;
            sync.onOpen();
            book.detectAndSendChanges();
            c.check(
                "real-slots",
                pack == s.bond.pack && book.inventorySlots.size() == 36 + LattePack.SIZE
                    && LattePack.CARGO_END - LattePack.CARGO == 27
                    && book.canInteractWith(p)
                    && !book.canInteractWith(c.player("other")),
                "One owner, 36 player slots, all companion slots and exactly 27 cargo positions");
            LatteMealProbe.run(c, s, panel);
            LatteCoffeeProbe.run(c, s);
            LatteCharmProbe.fill(c, s, book);
            int bag = slot(panel, LattePack.SLOTS, LattePack.BAG);
            int first = slot(panel, LattePack.SLOTS, LattePack.CARGO);
            int last = slot(panel, LattePack.SLOTS, LattePack.CARGO + 17);
            int locked = slot(panel, LattePack.SLOTS, LattePack.CARGO + 18);
            int source = slot(panel, "player", 20);
            ItemStack upgrade = c.mark(GTITItemList.LattePack.get(1));
            p.inventory.setInventorySlotContents(20, upgrade);
            p.setPosition(x + 15, y, z);
            book.slotClick(source, 0, 1, p);
            c.check(
                "remote-view-only",
                book.canInteractWith(p) && p.inventory.getStackInSlot(20) == upgrade
                    && pack.capacity() == 9
                    && book.insertItem(LattePack.BAG, upgrade, false) == upgrade,
                "Distance denies both Shift and direct handler insertion while the book remains open");
            p.setPosition(x, y, z);
            book.slotClick(source, 0, 1, p);
            c.check(
                "shift-upgrade",
                pack.capacity() == 18 && p.inventory.getStackInSlot(20) == null,
                "Shift equipped the bag before trying cargo");
            p.inventory.setInventorySlotContents(20, c.mark(new ItemStack(Items.redstone, 9)));
            book.slotClick(source, 0, 1, p);
            ItemStack expected = c.mark(new ItemStack(Items.redstone, 9));
            ItemStack hotbar = ItemStack.copyItemStack(p.inventory.getStackInSlot(8));
            book.slotClick(first, 8, 2, p);
            book.slotClick(first, 1, 4, p);
            c.check(
                "reject-swap-drop",
                ItemStack.areItemStacksEqual(
                    expected,
                    book.getSlot(first)
                        .getStack())
                    && ItemStack.areItemStacksEqual(hotbar, p.inventory.getStackInSlot(8))
                    && p.inventory.getItemStack() == null,
                "Neither a number key nor Ctrl-drop can move the nine items");
            book.slotClick(first, 1, 0, p);
            book.slotClick(-999, 0, 5, p);
            book.slotClick(last, 1, 5, p);
            book.slotClick(-999, 2, 5, p);
            book.slotClick(-999, 4, 5, p);
            book.slotClick(-999, 5, 5, p);
            book.slotClick(-999, 6, 5, p);
            ItemStack five = expected.splitStack(5);
            c.check(
                "reject-invalid-drag",
                ItemStack.areItemStacksEqual(
                    expected,
                    book.getSlot(first)
                        .getStack())
                    && ItemStack.areItemStacksEqual(five, p.inventory.getItemStack())
                    && book.getSlot(last)
                        .getStack() == null
                    && p.inventory.getStackInSlot(20) == null,
                "Dragging into cargo or sending an outside drag target leaves four in cargo and five on the cursor");
            book.slotClick(locked, 0, 0, p);
            c.check(
                "locked-row",
                book.getSlot(first)
                    .getStack() != null
                    && book.getSlot(first)
                        .getStack().stackSize == 4
                    && p.inventory.getItemStack() != null
                    && p.inventory.getItemStack().stackSize == 5
                    && book.getSlot(locked)
                        .getStack() == null,
                "Right-click split preserves the cursor at an unavailable row");
            book.slotClick(last, 0, 0, p);
            book.slotClick(bag, 0, 1, p);
            book.slotClick(bag, 0, 0, p);
            c.check(
                "no-stranded-cargo",
                pack.capacity() == 18 && p.inventory.getItemStack() == null
                    && book.getSlot(last)
                        .getStack() != null
                    && book.getSlot(last)
                        .getStack().stackSize == 5,
                "Neither Shift nor click can remove the bag while the outer row contains items");
            book.slotClick(last, 0, 1, p);
            book.slotClick(first, 0, 1, p);
            book.slotClick(bag, 0, 1, p);
            int returned = 0;
            for (ItemStack stack : p.inventory.mainInventory) {
                if (stack != null && stack.getItem() == Items.redstone) returned += stack.stackSize;
            }
            c.check(
                "return-all",
                pack.capacity() == 9 && count(p, Kind.PACK) == 1
                    && returned == 9
                    && book.getSlot(first)
                        .getStack() == null
                    && book.getSlot(last)
                        .getStack() == null,
                "All nine items and one bag returned to the player");
            LatteCharmProbe.empty(c, s, book);
            int empty = p.inventory.getFirstEmptyStack();
            p.inventory.setItemStack(c.mark(new ItemStack(Items.stick, 3)));
            book.slotClick(-999, 4, 5, p);
            book.slotClick(slot(panel, "player", empty), 5, 5, p);
            book.slotClick(-999, 6, 5, p);
            ItemStack placed = p.inventory.getStackInSlot(empty);
            c.check(
                "player-drag",
                placed != null && placed.getItem() == Items.stick
                    && placed.stackSize == 1
                    && p.inventory.getItemStack() != null
                    && p.inventory.getItemStack().stackSize == 2,
                "A valid right drag still places exactly one stick in the player's inventory");
            int hidden = p.inventory.getFirstEmptyStack();
            if (!(panel.findSyncHandlerNullable("player", hidden) instanceof ItemSlotSH hiddenSlot)) {
                throw new IllegalStateException("Missing empty player slot");
            }
            hiddenSlot.setEnabled(false, false);
            book.slotClick(hiddenSlot.getSlot().slotNumber, 0, 0, p);
            boolean untouched = p.inventory.getStackInSlot(hidden) == null && p.inventory.getItemStack() != null
                && p.inventory.getItemStack().stackSize == 2;
            boolean creative = p.capabilities.isCreativeMode;
            try {
                p.capabilities.isCreativeMode = true;
                book.onContainerClosed(p);
            } finally {
                p.capabilities.isCreativeMode = creative;
            }
            boolean merged = p.inventory.getItemStack() == null && ItemStack
                .areItemStacksEqual(p.inventory.getStackInSlot(empty), c.mark(new ItemStack(Items.stick, 3)));
            p.openContainer = previous;
            ItemStack later = c.mark(new ItemStack(Items.apple, 2));
            p.inventory.setItemStack(later);
            book.onContainerClosed(p);
            c.check(
                "hidden-and-close",
                untouched && merged && p.inventory.getItemStack() == later && later.stackSize == 2,
                "Hidden player slots reject placement. Closing restores the two sticks once and ignores the next cursor");
            p.inventory.setInventorySlotContents(empty, null);
        } finally {
            p.setPosition(x, y, z);
            p.openContainer = previous;
            p.inventory.setItemStack(null);
            if (sync.isOpen()) sync.onClose();
            if (sync.isClosed()) sync.dispose();
        }
    }

    private static void checkPickup(ProbeContext c, LatteSession s) {
        LattePack pack = s.bond.pack;
        EntityItem drop = new EntityItem(
            c.world(),
            s.body.posX,
            s.body.posY,
            s.body.posZ,
            c.mark(new ItemStack(Items.coal, 8)));
        c.onCleanup(drop::setDead);
        int ticks = s.owner.ticksExisted;
        try {
            if (!c.world()
                .spawnEntityInWorld(drop)) throw new IllegalStateException("Could not spawn the pickup fixture");
            for (int i = 0; i < 9; i++)
                pack.set(LattePack.CARGO + i, c.mark(new ItemStack(Items.coal, i == 0 ? 61 : 64)));
            s.owner.ticksExisted = 20;
            LattePickup.tick(s);
            c.check(
                "pickup-opt-in",
                !s.bond.pickup && drop.getEntityItem().stackSize == 8,
                "A new companion leaves drops alone");
            s.actions.run(Action.PICKUP);
            drop.delayBeforeCanPickup = 0;
            drop.func_145797_a("OtherOwner");
            LattePickup.tick(s);
            c.check(
                "other-owner",
                !drop.isDead && drop.getEntityItem().stackSize == 8,
                "The companion never takes another player's drop");
            drop.func_145797_a(s.owner.getCommandSenderName());
            pack.nextPickup = 0;
            LattePickup.tick(s);
            c.check(
                "partial-pickup",
                !drop.isDead && drop.getEntityItem().stackSize == 5
                    && pack.getStackInSlot(LattePack.CARGO).stackSize == 64,
                "Only the three available spaces were filled");
            pack.set(LattePack.CARGO, null);
            pack.nextPickup = 0;
            LattePickup.tick(s);
            c.check(
                "finish-pickup",
                drop.isDead && pack.getStackInSlot(LattePack.CARGO) != null
                    && pack.getStackInSlot(LattePack.CARGO).stackSize == 5,
                "The remaining five enter cargo exactly once");
        } finally {
            drop.setDead();
            s.owner.ticksExisted = ticks;
            if (s.bond.pickup) s.actions.run(Action.PICKUP);
            for (int i = 0; i < 9; i++) pack.set(LattePack.CARGO + i, null);
        }
    }

    private static int count(EntityPlayerMP owner, Kind kind) {
        int total = 0;
        for (ItemStack stack : owner.inventory.mainInventory) {
            if (LatteSupply.kind(stack) == kind) total += stack.stackSize;
        }
        return total;
    }

    private static void progression(ProbeContext c, LatteSession s) {
        LatteGrowth g = s.growth;
        EntityPlayerMP p = s.owner;
        p.inventory.setInventorySlotContents(20, c.mark(GTITItemList.LatteCookie.get(3)));
        p.inventory.setInventorySlotContents(21, c.mark(GTITItemList.LatteTreat.get(2)));
        g.bond = 53;
        g.experience = 99;
        s.actions.run(Action.GROW);
        c.check(
            "kitten-threshold",
            g.form() == Form.KITTEN && count(p, Kind.COOKIE) == 3,
            "No payment before the experience threshold");
        g.experience = 100;
        s.actions.run(Action.GROW);
        c.check(
            "grow-companion",
            g.form() == Form.COMPANION && g.experience == 0 && g.bond == 53 && count(p, Kind.COOKIE) == 2,
            "One cookie unlocks the companion stage at low affection");
        s.actions.run(Action.PIN_SOLDIER);
        c.check(
            "locked-skin",
            g.pinned == -1 && count(p, Kind.TREAT) == 2,
            "A locked appearance cannot consume treats");
        s.actions.run(Action.PIN_KITTEN);
        s.actions.run(Action.PIN_KITTEN);
        g.experience = 100;
        s.actions.run(Action.SOLDIER);
        c.check(
            "atomic-price",
            g.form() == Form.COMPANION && g.experience == 100
                && count(p, Kind.COOKIE) == 2
                && count(p, Kind.TREAT) == 1,
            "The same pin is free and a missing emblem never spends a cookie");
        p.inventory.setInventorySlotContents(22, c.mark(GTITItemList.LatteSentinel.get(1)));
        s.actions.run(Action.SOLDIER);
        c.check(
            "soldier-equipment",
            g.form() == Form.SOLDIER && g.bond == 53
                && g.experience == 0
                && g.unlocked(Form.SOLDIER)
                && count(p, Kind.COOKIE) == 1
                && count(p, Kind.SENTINEL) == 0
                && g.appearance() == Form.KITTEN
                && s.body.style() == Form.KITTEN.ordinal(),
            "Progression spends both ingredients but neither affection nor the pinned kitten look");
        g.experience = 7;
        s.actions.run(Action.COMPANION);
        c.check(
            "return-to-companion",
            g.form() == Form.COMPANION && g.experience == 7
                && g.appearance() == Form.KITTEN
                && count(p, Kind.COOKIE) == 1,
            "Revisiting an unlocked stage preserves both experience and appearance");
        s.actions.run(Action.SOLDIER);
        c.check(
            "return-to-soldier",
            g.form() == Form.SOLDIER && g.experience == 7
                && g.bond == 53
                && g.appearance() == Form.KITTEN
                && count(p, Kind.COOKIE) == 1
                && count(p, Kind.SENTINEL) == 0,
            "Switching back requires no additional emblem or cookie");
    }

    static String differences(NBTTagCompound saved, NBTTagCompound after) {
        if (saved.equals(after)) return ", identical NBT";
        java.util.Set<String> names = new java.util.TreeSet<>();
        for (Object k : saved.func_150296_c()) names.add((String) k);
        for (Object k : after.func_150296_c()) names.add((String) k);
        StringBuilder diff = new StringBuilder();
        for (String k : names) {
            if (java.util.Objects.equals(saved.getTag(k), after.getTag(k))) continue;
            diff.append(", ")
                .append(k)
                .append(": ")
                .append(saved.getTag(k))
                .append(" -> ")
                .append(after.getTag(k));
        }
        return diff.toString();
    }

    /** Invoke only GTIT's listener. Broadcasting a synthetic death/logout to every mod would touch graves and teams. */
    private static LatteService listener() {
        try {
            var receiver = LatteService.class.getDeclaredConstructor();
            receiver.setAccessible(true);
            return receiver.newInstance();
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("No isolated event receiver", error);
        }
    }

    private static void logout(EntityPlayerMP p) {
        listener().logout(new cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent(p));
    }

    private static void excludedDeaths(ProbeContext c, LatteSession s) {
        EntityPlayerMP p = s.owner;
        float hp = p.getHealth();
        long cooldown = s.bond.rescue;
        var actor = s.body;
        if (!s.canRescue(s.now())) throw new AssertionError("Rescue exclusion needs a distant, ready seat");
        var service = listener();
        EntityPlayerMP visitor = c.player("other");
        var arrow = new net.minecraft.entity.projectile.EntityArrow(c.world());
        try {
            arrow.shootingEntity = visitor;
            for (DamageSource source : new DamageSource[] { DamageSource.outOfWorld, DamageSource.generic,
                DamageSource.causePlayerDamage(visitor), DamageSource.causeArrowDamage(arrow, visitor),
                new DamageSource("infinity").setDamageAllowedInCreativeMode()
                    .setDamageIsAbsolute() }) {
                var event = new LivingDeathEvent(p, source);
                service.death(event);
                c.check(
                    "pass-death-" + source.getDamageType(),
                    !event.isCanceled() && s.bond.rescue == cooldown
                        && s.body == actor
                        && !s.returning()
                        && s.bond.stay
                        && p.getHealth() == hp,
                    "GTIT left this isolated event alone, ready=" + cooldown + " HP=" + p.getHealth());
            }
        } finally {
            arrow.setDead();
        }
    }

    private static void prepareSeat(ProbeContext c, LatteSession s) {
        // After the interception probe, stand beside (not in front of) the owner on our restored floor.
        s.owner.setLocationAndAngles(c.x(8) + .5, c.y(2), c.z(13) + .5, 0, 0);
        if (c.world()
            .getBlock(c.x(5), c.y(1), c.z(13)) != Blocks.stone
            || !s.appear(c.world(), c.x(5) + .5, c.y(2), c.z(13) + .5)
            || s.body == null
            || s.bond.stay
            || !s.canManage()) throw new AssertionError("Cannot prepare the post-guard seat: " + seatState(s));
    }

    private static String seatState(LatteSession s) {
        LatteActor a = s.body;
        return "ownerHP=" + s.owner.getHealth()
            + ", stay="
            + s.bond.stay
            + ", manage="
            + s.canManage()
            + ", ticket="
            + s.ticketed()
            + ", trial="
            + s.growth.trial
            + ", threat="
            + s.threat
            + (a == null ? ", missing body"
                : ", id=" + a.getEntityId()
                    + ", xyz="
                    + a.posX
                    + "/"
                    + a.posY
                    + "/"
                    + a.posZ
                    + ", ground="
                    + a.onGround
                    + ", water="
                    + a.isInWater()
                    + ", vy="
                    + a.motionY
                    + ", distanceSq="
                    + a.getDistanceSqToEntity(s.owner)
                    + ", pose="
                    + a.pose());
    }

    private static LatteActor[] checkSessionEnds(ProbeContext c, LatteSession s, LatteActor arriving, int elapsed) {
        EntityPlayerMP p = s.owner;
        WorldServer world = c.world();
        boolean grounded = elapsed >= 2 && s.body == arriving
            && arriving.worldObj == world
            && world.getEntityByID(arriving.getEntityId()) == arriving
            && arriving.onGround
            && !arriving.isInWater()
            && arriving.getDistanceSq(c.x(5) + .5, c.y(2), c.z(13) + .5) < .01
            && s.ticketed()
            && s.canManage()
            && !s.bond.stay;
        c.check("post-guard-grounded", grounded, "Native body ticks=" + elapsed + ", " + seatState(s));
        if (!grounded) throw new AssertionError("Unsettled post-guard seat: " + seatState(s));
        s.actions.run(Action.STAY);
        if (!s.bond.stay || !s.canManage()
            || !s.ticketed()
            || arriving.getDistanceSq(s.bond.x, s.bond.y, s.bond.z) >= .01)
            throw new AssertionError("Stay order failed after landing: " + seatState(s));
        fullDisconnect(c, s, Exit.ORIGINAL);
        LatteService.connect(p);
        s = LatteService.active(p);
        c.check(
            "reconnect-real-seat",
            s.bond.stay && s.ticketed() && s.body.getDistanceSq(c.x(5) + .5, c.y(2), c.z(13) + .5) < .01,
            "Fresh session reclaimed the exact safe seat");
        fullDisconnect(c, s, Exit.SPLIT_CLOSE);
        if (Loader.isModLoaded("backhand")) fullDisconnect(c, s, Exit.SPLIT_EMPTY_OFFHAND);
        fullDisconnect(c, s, Exit.SPLIT_UNSAVED_DEATH);
        fullDisconnect(c, s, Exit.SPLIT_TRANSFER);
        fullDisconnect(c, s, Exit.SPLIT_DETACH);
        LatteService.connect(p);
        s = LatteService.active(p);
        fullDisconnect(c, s, Exit.SPLIT_LOGOUT);
        LatteService.connect(p);
        s = LatteService.active(p);
        fullDisconnect(c, s, Exit.FEED_LOGOUT);
        LatteService.connect(p);
        s = LatteService.active(p);
        fullDisconnect(c, s, Exit.FEED_CLOSE);
        fullDisconnect(c, s, Exit.OCCUPIED);
        if (!c.setBlock(5, 1, 13, Blocks.air, 0)) throw new AssertionError("Lost ownership of the seat floor");
        LatteService.connect(p);
        s = LatteService.active(p);
        c.check(
            "reconnect-removed-floor",
            !s.bond.stay && s.ticketed()
                && s.body.getDistanceSqToEntity(p) < 12
                && s.body.getDistanceSq(c.x(5) + .5, c.y(2), c.z(13) + .5) > 1,
            "A missing floor switched the companion to following on safe terrain");
        int px = c.x(239), pz = c.z(239);
        if (!world.blockExists(px, 64, pz)
            && world.theChunkProviderServer.currentChunkLoader instanceof net.minecraft.world.chunk.storage.AnvilChunkLoader disk
            && !disk.chunkExists(world, px >> 4, pz >> 4)) {
            Bond b = s.bond;
            LatteService.detach(p);
            b.stay = true;
            b.place(p.dimension, px + .5, c.y(2), pz + .5);
            LatteService.connect(p);
            s = LatteService.active(p);
            c.check(
                "reconnect-missing-chunk",
                !world.blockExists(px, 64, pz) && !s.bond.stay && s.ticketed() && s.body.getDistanceSqToEntity(p) < 12,
                "Unknown saved coordinates did not cause new terrain generation");
        } else c.metric("seatRegionAlreadyExists", 1);
        LatteActor[] rejected = unsafeOpening(c, s);
        LatteRescueProbe.seat(c, s);
        fullDisconnect(c, s, Exit.SPLIT_RESCUE);
        return rejected;
    }

    private enum Exit {
        ORIGINAL,
        OCCUPIED,
        SPLIT_CLOSE,
        SPLIT_EMPTY_OFFHAND,
        SPLIT_LOGOUT,
        SPLIT_TRANSFER,
        SPLIT_RETIRE,
        SPLIT_DETACH,
        SPLIT_UNSAVED_DEATH,
        SPLIT_RESCUE,
        FEED_CLOSE,
        FEED_LOGOUT
    }

    private static void fullDisconnect(ProbeContext c, LatteSession s, Exit action) {
        boolean occupied = action == Exit.OCCUPIED;
        boolean transfer = action == Exit.SPLIT_TRANSFER;
        boolean retire = action == Exit.SPLIT_RETIRE;
        boolean death = action == Exit.SPLIT_UNSAVED_DEATH || action == Exit.SPLIT_RESCUE;
        boolean emptyHand = action == Exit.SPLIT_EMPTY_OFFHAND;
        boolean split = transfer || death
            || retire
            || emptyHand
            || action == Exit.SPLIT_CLOSE
            || action == Exit.SPLIT_LOGOUT
            || action == Exit.SPLIT_DETACH;
        boolean feed = action == Exit.FEED_CLOSE || action == Exit.FEED_LOGOUT;
        boolean disconnect = !transfer && !death
            && !retire
            && !emptyHand
            && action != Exit.FEED_CLOSE
            && action != Exit.SPLIT_CLOSE;
        EntityPlayerMP p = s.owner;
        if (p.openContainer != p.inventoryContainer || p.inventory.getItemStack() != null)
            throw new AssertionError("A previous probe left an open window or cursor");
        ModularSyncManager sync = new ModularSyncManager(false);
        PanelSyncManager panel = new PanelSyncManager(sync, true);
        UISettings settings = new UISettings(RecipeViewerSettings.DUMMY);
        LattePack pack = LatteContainer.bind(p, panel, settings);
        LatteContainer book = (LatteContainer) settings.createContainer();
        int origin = LattePack.CARGO + 2;
        ItemStack[] previous = p.inventory.mainInventory.clone();
        ItemStack[] cargo = new ItemStack[pack.capacity()];
        for (int i = 0; i < cargo.length; i++) {
            cargo[i] = pack.getStackInSlot(LattePack.CARGO + i);
            pack.set(LattePack.CARGO + i, null);
        }
        try {
            // Backhand adds one offhand cell to InventoryPlayer.mainInventory in GTNH 2.9.3.
            int slots = Loader.isModLoaded("backhand") ? 37 : 36;
            if (previous.length != slots) throw new AssertionError("Unexpected inventory length " + previous.length);
            ItemStack[] filled = new ItemStack[slots];
            for (int i = 0; i < slots; i++) {
                if (i == 36 && emptyHand) {
                    p.inventory.setInventorySlotContents(i, null);
                    continue;
                }
                filled[i] = c.mark(new ItemStack(Blocks.cobblestone, 64));
                filled[i].getTagCompound()
                    .setInteger("probeSlot", i);
                p.inventory.setInventorySlotContents(i, filled[i].copy());
            }
            ItemStack lift = c.mark(
                split ? new ItemStack(Blocks.stone, 10)
                    : feed ? new ItemStack(Items.apple, 10) : new ItemStack(Items.flint, 11));
            pack.set(origin, lift.copy());
            book.construct(p, sync, settings, LatteHandbook.ID, new GuiData(p));
            p.getNextWindowId();
            book.windowId = p.currentWindowId;
            p.openContainer = book;
            int drops = dropsNear(p);
            sync.onOpen();
            book.detectAndSendChanges();
            book.slotClick(slot(panel, LattePack.SLOTS, origin), 0, 0, p);
            if (!ItemStack.areItemStacksEqual(lift, p.inventory.getItemStack()) || pack.getStackInSlot(origin) != null)
                throw new AssertionError("The real cargo click did not lift the stack");
            if (occupied) pack.set(origin, c.mark(new ItemStack(Items.stick)));
            if (split) book.slotClick(slot(panel, LattePack.SLOTS, origin + 1), 1, 0, p);
            if (feed) {
                LatteHungerProbe.nextMeal(s);
                var offer = LatteHandOffer.capture(p);
                if (offer == null) throw new AssertionError("No cursor snapshot in the opened handbook");
                LatteHandOffer.Result result = offer.serve(s);
                if (result != LatteHandOffer.Result.OK || s.bond.meal <= s.now()
                    || !s.body.pose()
                        .eating())
                    throw new AssertionError("The handbook rejected the actual apple: " + result);
            }
            ItemStack expected = lift.copy();
            if (split || feed) expected.stackSize--;
            if (!ItemStack.areItemStacksEqual(expected, p.inventory.getItemStack()))
                throw new AssertionError("Unexpected cursor before " + action + ": " + p.inventory.getItemStack());
            if (action == Exit.SPLIT_CLOSE) checkCursorSave(c, s, origin, expected, book);
            if (death) checkDeathCursor(c, s, action == Exit.SPLIT_RESCUE, book);
            else if (transfer) depart(c, s);
            else if (retire) {
                if (!(p instanceof CollisionOwner) || !p.isEntityAlive()
                    || p.dimension != c.world().provider.dimensionId
                    || p.worldObj != c.world()
                    || p.addedToChunk
                    || !TestLabDimension.ownsWorld(c.world()))
                    throw new AssertionError("Live retirement requires the unregistered second owner");
                int selected = p.inventory.currentItem;
                p.setDead();
                c.check(
                    "transfer-same-dimension",
                    p.isDead && p.dimension == c.world().provider.dimensionId
                        && p.worldObj == c.world()
                        && p.inventory.currentItem == selected
                        && p.openContainer == p.inventoryContainer
                        && p.inventory.getItemStack() == null
                        && LatteLedger.get(c.world())
                            .find(p.getUniqueID()) == s.bond,
                    "Live setDead settled the handbook before the original dimension changed");
            } else if (action == Exit.SPLIT_DETACH) LatteService.detach(p);
            else if (disconnect) {
                logout(p);
                // Repeat vanilla's later close of window zero. The cursor must already have been saved elsewhere.
                p.inventoryContainer.onContainerClosed(p);
            } else p.closeContainer();
            int units = 0;
            for (int i = 0; i < cargo.length; i++) {
                ItemStack stored = pack.getStackInSlot(LattePack.CARGO + i);
                if (stored != null && stored.isItemEqual(lift) && ItemStack.areItemStackTagsEqual(stored, lift))
                    units += stored.stackSize;
            }
            ItemStack returned = pack.getStackInSlot(origin);
            boolean source = occupied ? returned != null && returned.getItem() == Items.stick && returned.stackSize == 1
                : ItemStack.areItemStacksEqual(expected, returned);
            ItemStack one = lift.copy();
            one.stackSize = 1;
            ItemStack other = pack.getStackInSlot(origin + 1);
            boolean second = split ? ItemStack.areItemStacksEqual(one, other) : occupied || other == null;
            boolean closed = disconnect ? LatteService.active(p) == null && !s.ticketed()
                : LatteService.active(p) == s && s.ticketed();
            int matched = 0;
            for (int i = 0; i < slots; i++)
                if (ItemStack.areItemStacksEqual(filled[i], p.inventory.mainInventory[i])) matched++;
            int empty = p.inventory.getFirstEmptyStack();
            boolean full = matched == slots && p.inventory.mainInventory.length == slots
                && (empty < 0 || emptyHand && empty == 36);
            String offhand = slots == 36 ? "absent" : p.inventory.mainInventory[36] == null ? "empty" : "filled";
            String id = switch (action) {
                case ORIGINAL -> "disconnect-original-slot";
                case OCCUPIED -> "disconnect-spare-cargo";
                case SPLIT_CLOSE -> "close-after-split";
                case SPLIT_EMPTY_OFFHAND -> "close-after-split-offhand-free";
                case SPLIT_LOGOUT -> "disconnect-after-split";
                case SPLIT_TRANSFER -> "transfer-after-split";
                case SPLIT_RETIRE -> "transfer-same-dimension-after-split";
                case SPLIT_UNSAVED_DEATH -> "unsaved-after-split";
                case SPLIT_RESCUE -> "rescued-after-split";
                case SPLIT_DETACH -> "detach-after-split";
                case FEED_CLOSE -> "close-after-feeding";
                case FEED_LOGOUT -> "disconnect-after-feeding";
            };
            c.check(
                id,
                source && second
                    && units == lift.stackSize - (feed ? 1 : 0)
                    && closed
                    && full
                    && p.openContainer == p.inventoryContainer
                    && p.inventory.getItemStack() == null
                    && drops == dropsNear(p),
                "Full inventory=" + full
                    + ", matching slots="
                    + matched
                    + "/"
                    + slots
                    + ", offhand="
                    + offhand
                    + ", A="
                    + (returned == null ? 0 : returned.stackSize)
                    + ", B="
                    + (other == null ? 0 : other.stackSize)
                    + ", recovered="
                    + units
                    + ", fed="
                    + (feed ? 1 : 0)
                    + ", drops="
                    + (dropsNear(p) - drops));
        } finally {
            if (sync.isOpen()) sync.onClose();
            if (sync.isClosed()) sync.dispose();
            for (int i = 0; i < cargo.length; i++) pack.set(LattePack.CARGO + i, cargo[i]);
            System.arraycopy(previous, 0, p.inventory.mainInventory, 0, previous.length);
        }
    }

    /** Actual save codec on a separate tag. Never request a server save or replace the live ledger. */
    private static void checkCursorSave(ProbeContext c, LatteSession s, int origin, ItemStack nine,
        LatteContainer book) {
        EntityPlayerMP p = s.owner;
        ItemStack live = p.inventory.getItemStack();
        LatteLedger ledger = s.bond.ledger;
        if (LatteService.active(p) != s || ledger.find(p.getUniqueID()) != s.bond
            || p.openContainer != book
            || live == null
            || live.stackSize != 9
            || nine.stackSize != 9) throw new AssertionError("No online owner with nine items on the handbook cursor");
        ItemStack one = nine.copy();
        one.stackSize = 1;
        LattePack pack = s.bond.pack;
        ItemStack second = pack.getStackInSlot(origin + 1);
        NBTTagCompound nbt = new NBTTagCompound();
        ledger.writeToNBT(nbt);
        LatteLedger decoded = new LatteLedger("cursor-round-trip");
        decoded.readFromNBT(LatteStorageProbe.roundTrip(nbt));
        Bond saved = decoded.find(p.getUniqueID());
        ItemStack first = saved == null ? null : saved.pack.getStackInSlot(origin);
        ItemStack other = saved == null ? null : saved.pack.getStackInSlot(origin + 1);
        c.check(
            "cursor-save-copy",
            saved != null && saved != s.bond
                && saved.pack != pack
                && first != live
                && other != second
                && ItemStack.areItemStacksEqual(nine, first)
                && ItemStack.areItemStacksEqual(one, other),
            "Separate compressed NBT has A=" + (first == null ? 0 : first.stackSize)
                + ", B="
                + (other == null ? 0 : other.stackSize));
        c.check(
            "cursor-save-live",
            p.openContainer == book && p.inventory.getItemStack() == live
                && ItemStack.areItemStacksEqual(nine, live)
                && pack.getStackInSlot(origin) == null
                && pack.getStackInSlot(origin + 1) == second
                && ItemStack.areItemStacksEqual(one, second)
                && ledger.isDirty()
                && LatteService.active(p) == s,
            "The same open window retained cursor=" + live.stackSize + ", live A empty and B unchanged");
    }

    /** Exercise GTIT's listener directly. Do not publish a death to other mods or create a grave. */
    private static void checkDeathCursor(ProbeContext c, LatteSession s, boolean saving, LatteContainer book) {
        EntityPlayerMP owner = s.owner;
        ItemStack held = owner.inventory.getItemStack();
        ItemStack before = held.copy();
        s.bond.rescue = 0;
        float hp = owner.getHealth();
        double x = owner.posX, y = owner.posY, z = owner.posZ;
        if (saving) LatteRescueProbe.away(c, s);
        owner.setHealth(saving ? 0 : 2);
        var event = new LivingDeathEvent(owner, saving ? DamageSource.fall : DamageSource.generic);
        listener().death(event);
        if (saving) {
            c.check(
                "rescued-with-cursor",
                event.isCanceled() && owner.openContainer == book
                    && owner.inventory.getItemStack() == held
                    && ItemStack.areItemStacksEqual(held, before)
                    && owner.getHealth() == Math.max(1, owner.getMaxHealth() * .30F)
                    && s.bond.rescue > s.now()
                    && s.body.pose() == LattePose.RESCUE,
                "Owner HP 0 -> " + owner.getHealth()
                    + ", canceled="
                    + event.isCanceled()
                    + ", handbook remains open with "
                    + held.stackSize
                    + " stones");
            owner.closeContainer();
            owner.setPosition(x, y, z);
        } else c.check(
            "unsaved-releases-cursor",
            !event.isCanceled() && owner.openContainer == owner.inventoryContainer
                && owner.inventory.getItemStack() == null
                && s.bond.rescue == 0
                && owner.getHealth() == 2,
            "An unrescued death released the cursor before vanilla inventory processing, canceled="
                + event.isCanceled());
        if (!saving) owner.setHealth(hp);
    }

    /** Stop at the native handoff, before insertion into any other dimension or firing a global change event. */
    private static void depart(ProbeContext c, LatteSession s) {
        EntityPlayerMP owner = s.owner;
        WorldServer source = c.world();
        WorldServer target = DimensionManager.getWorld(0);
        int from = source.provider.dimensionId;
        if (!TestLabDimension.ownsWorld(source) || target == null
            || target == source
            || from == 0
            || owner.worldObj != source
            || owner.dimension != from
            || !owner.isEntityAlive()
            || owner.addedToChunk
            || source.playerEntities.contains(owner)
            || source.loadedEntityList.contains(owner)
            || MinecraftServer.getServer()
                .getConfigurationManager().playerEntityList.contains(owner)
            || !(owner.playerNetServerHandler instanceof SilentProbeConnection))
            throw new AssertionError("Transfer requires an unregistered test owner and an already loaded destination");
        RuntimeException reached = new IllegalStateException("Before destination placement");
        var departure = new ServerConfigurationManager(MinecraftServer.getServer()) {

            @Override
            public void transferEntityToWorld(Entity entity, int previous, WorldServer oldWorld, WorldServer newWorld,
                Teleporter teleporter) {
                if (entity != owner || previous != from
                    || oldWorld != source
                    || newWorld != target
                    || owner.dimension != 0
                    || owner.worldObj != source
                    || !owner.isEntityAlive()) throw new AssertionError("Unexpected transfer handoff");
                throw reached;
            }
        };
        try {
            departure.transferPlayerToDimension(owner, 0, target.getDefaultTeleporter());
            throw new AssertionError("Transfer boundary missing");
        } catch (RuntimeException stop) {
            if (stop != reached) throw stop;
            c.check(
                "transfer-departure",
                owner.openContainer == owner.inventoryContainer && owner.inventory.getItemStack() == null
                    && LatteLedger.get(source)
                        .find(owner.getUniqueID()) == s.bond
                    && LatteService.active(owner) == s
                    && s.ticketed()
                    && s.body.worldObj == source
                    && !target.playerEntities.contains(owner)
                    && !target.loadedEntityList.contains(owner),
                "Vanilla transfer completed origin removal, retained the owner and ticket and closed the handbook");
        } finally {
            owner.dimension = from;
        }
    }

    private static int dropsNear(EntityPlayerMP p) {
        return p.worldObj.getEntitiesWithinAABB(EntityItem.class, p.boundingBox.expand(4, 4, 4))
            .size();
    }

    private static final class CollisionOwner extends EntityPlayerMP {

        CollisionOwner(WorldServer world, UUID id) {
            super(
                MinecraftServer.getServer(),
                world,
                new GameProfile(id, "LatteLanding"),
                new ItemInWorldManager(world));
        }

        void bump(LatteActor actor) {
            // Vanilla invokes the receiver's applyEntityCollision, not the caller's.
            super.collideWithEntity(actor);
        }
    }

    private static void checkCollision(ProbeContext c, CollisionOwner owner, LatteActor actor) {
        double x = owner.posX, y = owner.posY, z = owner.posZ;
        double px = owner.motionX, pz = owner.motionZ, ax = actor.motionX, az = actor.motionZ;
        boolean air = actor.isAirBorne;
        EntityZombie hostile = new EntityZombie(c.world());
        try {
            // Nonzero displacements and opposing velocities catch both impulses and accidentally zeroed motion.
            owner.setPosition(actor.posX + .25, actor.posY, actor.posZ - .125);
            hostile.setPosition(owner.posX, owner.posY, owner.posZ);
            if (!actor.boundingBox.intersectsWith(owner.boundingBox)
                || !actor.boundingBox.intersectsWith(hostile.boundingBox)
                || !actor.canBePushed()
                || !hostile.canBePushed()) throw new AssertionError("No overlapping live pair");
            for (int direction = 0; direction < 2; direction++) {
                owner.motionX = .125;
                owner.motionZ = -.25;
                actor.motionX = -.0625;
                actor.motionZ = .03125;
                if (direction == 0) owner.bump(actor);
                else actor.collideWithEntity(owner);
                c.check(
                    direction == 0 ? "player-bumps-companion" : "companion-bumps-player",
                    owner.motionX == .125 && owner.motionZ == -.25
                        && actor.motionX == -.0625
                        && actor.motionZ == .03125,
                    "Player velocity=" + owner.motionX
                        + "/"
                        + owner.motionZ
                        + " companion="
                        + actor.motionX
                        + "/"
                        + actor.motionZ);
                hostile.motionX = hostile.motionZ = actor.motionX = actor.motionZ = 0;
                if (direction == 0) actor.applyEntityCollision(hostile);
                else actor.collideWithEntity(hostile);
                c.check(
                    direction == 0 ? "hostile-bumps-companion" : "companion-bumps-hostile",
                    hostile.motionX > 0 && hostile.motionZ < 0 && actor.motionX < 0 && actor.motionZ > 0,
                    "Hostile velocity=" + hostile.motionX
                        + "/"
                        + hostile.motionZ
                        + " companion="
                        + actor.motionX
                        + "/"
                        + actor.motionZ);
            }
        } finally {
            owner.setPosition(x, y, z);
            owner.motionX = px;
            owner.motionZ = pz;
            actor.motionX = ax;
            actor.motionZ = az;
            actor.isAirBorne = air;
            hostile.setDead();
        }
    }

    /** Forge dispatches through a generated listener, so both the class and handler must be public. */
    public static final class OpeningHook {

        private final EntityPlayerMP owner;
        private final boolean cancel;
        private final Consumer<LatteActor> onJoin;
        private EntityJoinWorldEvent joined;
        private LatteActor actor;
        private LatteSession attempt;
        private int joins;
        private boolean prepared;

        OpeningHook(EntityPlayerMP owner, boolean cancel, Consumer<LatteActor> onJoin) {
            this.owner = owner;
            this.cancel = cancel;
            this.onJoin = onJoin;
        }

        void run(Runnable open) {
            MinecraftForge.EVENT_BUS.register(this);
            try {
                open.run();
            } finally {
                MinecraftForge.EVENT_BUS.unregister(this);
            }
        }

        boolean released() {
            return joins == 1 && prepared
                && joined.isCanceled() == cancel
                && attempt.body == null
                && !attempt.ticketed()
                && actor.isDead
                && actor.session == null;
        }

        @SubscribeEvent
        public void join(EntityJoinWorldEvent event) {
            if (event.world != owner.worldObj || !(event.entity instanceof LatteActor kitten)
                || kitten.session == null
                || kitten.session.owner != owner) return;
            joins++;
            joined = event;
            actor = kitten;
            attempt = kitten.session;
            Bond b = attempt.bond;
            prepared = attempt.body == actor && actor.pose() == LattePose.EMERGE
                && attempt.ticketed()
                && actor.getDistanceSq(b.x, b.y, b.z) < .01
                && LatteService.active(owner) == null;
            if (cancel) event.setCanceled(true);
            if (onJoin != null) onJoin.accept(kitten);
        }
    }

    private static LatteActor[] unsafeOpening(ProbeContext c, LatteSession first) {
        WorldServer w = c.world();
        UUID id = UUID.nameUUIDFromBytes(("unsafe-box/" + c.runId()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        LatteLedger data = LatteLedger.get(w);
        if (data.find(id) != null) throw new AssertionError("Owner already exists");
        CollisionOwner owner = new CollisionOwner(w, id);
        EmbeddedChannel link = new EmbeddedChannel(new SilentProbeConnection(owner).netManager);
        try {
            owner.dimension = w.provider.dimensionId;
            owner.capabilities.allowEdit = true;
            owner.setPosition(c.x(14) + .5, c.y(2), c.z(13) + .5);
            int x = c.x(14), y = c.y(3), z = c.z(11);
            if (!w.isAirBlock(x, y - 1, z) || !w.isAirBlock(x, y + 1, z)
                || !c.setBlock(14, 3, 11, BlockRegistrar.latteBox, 3))
                throw new AssertionError("Missing an unsupported test box");
            int drops = dropsNear(owner);
            var leases = w.getPersistentChunks();
            LatteActor original = first.body;
            BooleanSupplier intact = () -> w.getBlock(x, y, z) == BlockRegistrar.latteBox
                && w.getBlockMetadata(x, y, z) == 3
                && data.find(id) == null
                && LatteService.active(owner) == null
                && !owner.inventory.hasItem(Item.getItemFromBlock(BlockRegistrar.latteBox))
                && dropsNear(owner) == drops
                && leases.equals(w.getPersistentChunks())
                && LatteService.active(first.owner) == first
                && first.body == original
                && first.ticketed();
            Runnable open = () -> BlockRegistrar.latteBox.onBlockActivated(w, x, y, z, owner, 1, .5F, .5F, .5F);
            open.run();
            c.check(
                "greeting-unsafe-box",
                intact.getAsBoolean(),
                "A suspended parcel stayed in place without binding an owner or spawning beside them");
            if (!c.setBlock(14, 2, 11, Blocks.stone, 0) || !c.setBlock(14, 4, 11, Blocks.stone, 0))
                throw new AssertionError("Missing floor or ceiling for the parcel");
            open.run();
            c.check(
                "greeting-obstructed-box",
                intact.getAsBoolean(),
                "A solid ceiling above the supported parcel prevented opening without consuming it");
            if (!c.setBlock(14, 4, 11, Blocks.air, 0)) throw new AssertionError("Lost parcel ceiling");
            OpeningHook veto = new OpeningHook(owner, true, null);
            veto.run(open);
            c.check(
                "greeting-cancelled-box",
                veto.released() && w.getEntityByID(veto.actor.getEntityId()) == null
                    && !w.loadedEntityList.contains(veto.actor)
                    && intact.getAsBoolean(),
                "A cancelled join restored one parcel with its metadata, released the ticket and retired the actor");
            OpeningHook displaced = new OpeningHook(
                owner,
                true,
                actor -> w.setBlock(x, y, z, Blocks.cobblestone, 0, 3));
            if (!c.placeNativeBlock(14, 3, 11, Blocks.cobblestone, 0, () -> {
                displaced.run(open);
                return w.getBlock(x, y, z) == Blocks.cobblestone;
            })) throw new AssertionError("Missing replacement for the cancelled parcel");
            ItemStack returned = owner.getHeldItem();
            c.check(
                "greeting-replaced-box",
                displaced.released() && w.getBlock(x, y, z) == Blocks.cobblestone
                    && returned != null
                    && returned.getItem() == Item.getItemFromBlock(BlockRegistrar.latteBox)
                    && returned.stackSize == 1
                    && returned.getItemDamage() == 0
                    && data.find(id) == null
                    && LatteService.active(owner) == null
                    && leases.equals(w.getPersistentChunks())
                    && dropsNear(owner) == drops,
                "A replacement survived the failed join. The owner recovered a plain, stackable cat box");
            owner.inventory.setInventorySlotContents(owner.inventory.currentItem, null);
            if (!c.setBlock(14, 3, 11, BlockRegistrar.latteBox, 3)) throw new AssertionError("Missing retry box");
            OpeningHook unsupported = new OpeningHook(
                owner,
                false,
                actor -> { if (!c.setBlock(14, 2, 11, Blocks.air, 0)) throw new AssertionError("Lost parcel floor"); });
            unsupported.run(open);
            c.check(
                "greeting-join-floor",
                unsupported.released() && w.isAirBlock(x, y - 1, z) && intact.getAsBoolean(),
                "An uncancelled join that removed the floor returned the original parcel and retired the kitten");
            if (!c.setBlock(14, 2, 11, Blocks.stone, 0)) throw new AssertionError("Missing restored floor");
            // Remain over the same supported block so only the changed position disqualifies this join.
            OpeningHook moved = new OpeningHook(owner, false, actor -> actor.setPosition(x + .625, y, z + .5));
            moved.run(open);
            c.check(
                "greeting-join-moved",
                moved.released() && moved.actor.posX == x + .625 && intact.getAsBoolean(),
                "An uncancelled join that moved the kitten within the same block rolled back without duplicating it");
            open.run();
            LatteSession opened = LatteService.active(owner);
            if (opened == null || opened.body == null) throw new AssertionError("Unable to reopen the restored parcel");
            c.check(
                "greeting-retry",
                veto.joins == 1 && opened != veto.attempt
                    && opened.body != veto.actor
                    && opened.body != unsupported.actor
                    && opened.body != moved.actor
                    && data.find(id) == opened.bond
                    && w.isAirBlock(x, y, z)
                    && w.getEntityByID(opened.body.getEntityId()) == opened.body
                    && Math.round(opened.body.boxYaw() / 90F) % 2 == 1
                    && opened.body.pose() == LattePose.EMERGE
                    && opened.poseRemaining() == LattePose.EMERGE_TICKS
                    && !opened.bond.stay
                    && opened.body.getDistanceSq(x + .5, y, z + .5) < .01
                    && opened.body.getDistanceSqToEntity(owner) <= 12
                    && opened.ticketed(),
                "The same owner reopened the restored parcel and the kitten emerged at that exact location");
            checkCollision(c, owner, opened.body);
            ItemStack food = c.mark(new ItemStack(Items.apple, 2));
            owner.inventory.setInventorySlotContents(owner.inventory.currentItem, food);
            int before = first.growth.care;
            long next = first.bond.meal;
            LattePose pose = first.body.pose();
            first.body.interact(owner);
            c.check(
                "two-owner-isolation",
                first.body != opened.body && first.bond != opened.bond
                    && first.bond.pack != opened.bond.pack
                    && first.ticketed()
                    && opened.ticketed()
                    && LatteService.active(first.owner) == first
                    && LatteService.active(owner) == opened
                    && owner.getHeldItem() == food
                    && food.stackSize == 2
                    && first.bond.meal == next
                    && first.growth.care == before
                    && first.body.pose() == pose,
                "Two online sessions retained independent bodies, packs, seats and leases on a foreign interaction");
            fullDisconnect(c, opened, Exit.SPLIT_RETIRE);
            logout(owner);
            c.check(
                "other-owner-logout",
                !opened.ticketed() && LatteService.active(owner) == null
                    && LatteService.active(first.owner) == first
                    && first.ticketed()
                    && first.body.isEntityAlive(),
                "Disconnecting one owner did not disturb the other");
            return new LatteActor[] { unsupported.actor, moved.actor };
        } finally {
            LatteService.detach(owner);
            Bond created = data.find(id);
            if (created != null) data.rollback(created);
            owner.setDead();
            link.finish();
        }
    }

    /** Test placement with a disconnected owner who is not present in world.playerEntities. */
    private static void checkLanding(ProbeContext c, LatteSession s) {
        EntityPlayerMP p = s.owner;
        double x = p.posX, y = p.posY, z = p.posZ;
        float yaw = p.rotationYaw, pitch = p.rotationPitch;
        Form form = s.growth.form();
        try {
            p.setLocationAndAngles(c.x(5) + .5, c.y(2), c.z(5) + .5, 0, 0);
            Vec3 ahead = LatteLanding.beside(p, s.body, form, true);
            c.check(
                "beside-open",
                legalSpot(p, ahead, form) && ahead.zCoord > c.z(6) + 1,
                "An unobstructed emergency can appear in front: " + ahead);
            for (int u = 2; u <= 8; u++) for (int v = 2; v <= 4; v++)
                if (!c.setBlock(u, v, 6, Blocks.stone, 0)) throw new AssertionError("No test wall");
            Vec3 sheltered = LatteLanding.beside(p, s.body, form, true);
            c.check(
                "beside-wall",
                legalSpot(p, sheltered, form) && sheltered.zCoord < c.z(6)
                    && c.world()
                        .rayTraceBlocks(
                            Vec3.createVectorHelper(p.posX, p.posY + .5, p.posZ),
                            Vec3.createVectorHelper(sheltered.xCoord, sheltered.yCoord + .5, sheltered.zCoord))
                        == null,
                "Solid three-block wall blocked the first landing without overlapping the player: " + sheltered);
            for (int u = 2; u <= 8; u++) for (int v = 2; v <= 4; v++)
                if (!c.setBlock(u, v, 6, Blocks.air, 0)) throw new AssertionError("Lost wall ownership");
            // Only change our already-owned flat platform, not the two nearby adoption cells.
            for (int u = 2; u <= 8; u++) for (int v = 2; v <= 7; v++)
                if (!c.setBlock(u, 1, v, Blocks.stone_slab, 0)) throw new AssertionError("No lower slab");
            // The three-block arrival is one cell beyond the original apron, directly south of the owner.
            if (!c.setBlock(5, 1, 8, Blocks.stone_slab, 0)) throw new AssertionError("No front landing slab");
            p.setPosition(p.posX, c.y(1) + .5, p.posZ);
            for (boolean emergency : new boolean[] { false, true }) {
                Vec3 chosen = LatteLanding.beside(p, s.body, form, emergency);
                c.check(
                    emergency ? "beside-slab-rescue" : "beside-slab-recall",
                    legalSpot(p, chosen, form) && Math.abs(chosen.yCoord - p.posY) < .001
                        && (!emergency
                            || Math.abs(chosen.xCoord - p.posX) < .001 && Math.abs(chosen.zCoord - p.posZ - 3) < .001),
                    "Free feet on a lower slab, owner y=" + p.posY + ", chosen=" + chosen);
            }
            // Restore the original stone first so even a small body cannot fit under the obstacle.
            if (!c.setBlock(5, 1, 8, Blocks.stone, 0) || !c.world()
                .isAirBlock(c.x(5), c.y(2), c.z(8)) || !c.setBlock(5, 2, 8, Blocks.stone, 0))
                throw new AssertionError("No rescue obstacle");
            try {
                // Offset the owner so the 2.2-block sample lands at a cell center.
                p.setPosition(p.posX, p.posY, c.z(5) + .3);
                Vec3 near = LatteLanding.beside(p, s.body, form, true);
                c.check(
                    "beside-slab-rescue-near",
                    legalSpot(p, near, form) && Math.abs(near.yCoord - p.posY) < .001
                        && Math.abs(near.xCoord - p.posX) < .001
                        && Math.abs(near.zCoord - p.posZ - 2.2) < .001,
                    "Blocked distant slab, expected forward fallback at 2.2 blocks, chosen=" + near);
            } finally {
                if (!c.setBlock(5, 2, 8, Blocks.air, 0)) throw new AssertionError("Lost rescue obstacle ownership");
            }
            for (int u = 2; u <= 8; u++) for (int v = 2; v <= 7; v++)
                if (!c.setBlock(u, 1, v, Blocks.stone, 0)) throw new AssertionError("Lost slab ownership");
        } finally {
            p.setLocationAndAngles(x, y, z, yaw, pitch);
        }
    }

    private static boolean legalSpot(EntityPlayerMP owner, Vec3 spot, Form form) {
        if (spot == null) return false;
        double r = LatteActor.WIDTH / 2;
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(
            spot.xCoord - r,
            spot.yCoord,
            spot.zCoord - r,
            spot.xCoord + r,
            spot.yCoord + LatteActor.height(form),
            spot.zCoord + r);
        return !box.intersectsWith(owner.boundingBox) && owner.worldObj.func_147461_a(box)
            .isEmpty()
            && !owner.worldObj.func_147461_a(box.getOffsetBoundingBox(0, -.05, 0))
                .isEmpty();
    }

    private static void checkDamage(ProbeContext c, EntityPlayerMP p, LatteSession s) {
        LatteActor a = s.body;
        var cart = new EntityMinecartEmpty(c.world());
        try {
            cart.setPosition(a.posX, a.posY, a.posZ);
            a.mountEntity(cart);
            c.check(
                "refuse-cart",
                a.ridingEntity == null && cart.riddenByEntity == null,
                "A passing empty minecart cannot carry this companion");
        } finally {
            cart.setDead();
        }
        long tick = s.now();
        float hp = a.getHealth();
        a.attackEntityFrom(DamageSource.generic, 4);
        float injured = a.getHealth();
        c.check("takes-damage", a.isEntityAlive() && injured < hp, "Damage still has a visible effect");
        s.recall();
        c.check(
            "recall-keeps-injury",
            s.now() == tick && s.body == a
                && s.ticketed()
                && !s.bond.stay
                && a.isEntityAlive()
                && a.getHealth() == injured
                && injured < hp
                && a.getDistanceSqToEntity(p) <= 12,
            "Same-tick recall HP=" + hp + " -> " + injured + " -> " + a.getHealth());
        a.hurtResistantTime = 0;
        Item sword = GameRegistry.findItem("Avaritia", "Infinity_Sword");
        if (sword == null) sword = GameRegistry.findItem("avaritia", "Infinity_Sword");
        if (sword == null) throw new IllegalStateException("Missing Infinity Sword");
        int hand = p.inventory.currentItem;
        ItemStack former = p.getHeldItem();
        // An unspawned control records the native lethal callback without adding drops or another actor to the world.
        String[] received = { null };
        var control = new net.minecraft.entity.passive.EntityCow(c.world()) {

            @Override
            public void onDeath(DamageSource source) {
                received[0] = source.getDamageType();
            }
        };
        try {
            control.setPosition(a.posX, a.posY, a.posZ);
            control.setHealth(control.getMaxHealth());
            p.inventory.setInventorySlotContents(hand, c.mark(new ItemStack(sword)));
            p.attackTargetEntityWithCurrentItem(control);
            c.check(
                "infinity-control",
                !control.isEntityAlive() && "infinity".equals(received[0]),
                "Vanilla attack with the equipped sword: control HP=" + control.getHealth()
                    + ", source="
                    + received[0]);
            p.attackTargetEntityWithCurrentItem(a);
            c.check(
                "infinity-equipped",
                a == s.body && a.isEntityAlive()
                    && !a.isDead
                    && a.deathTime == 0
                    && a.getHealth() == a.getMaxHealth()
                    && c.world()
                        .getEntityByID(a.getEntityId()) == a,
                "Same weapon and owner: companion HP=" + a.getHealth() + ", identity and lease preserved");
            a.hurtResistantTime = 0;
            sword.hitEntity(p.getHeldItem(), a, p);
        } finally {
            p.inventory.setInventorySlotContents(hand, former);
            control.setDead();
        }
        c.check(
            "infinity-sword",
            a.isEntityAlive() && !a.isDead,
            sword.getClass()
                .getName());
        a.hurtResistantTime = 0;
        a.attackEntityFrom(DamageSource.generic, Float.POSITIVE_INFINITY);
        a.setHealth(0);
        a.onDeath(DamageSource.generic);
        a.setDead();
        a.kill();
        c.check(
            "execution",
            a.isEntityAlive() && !a.isDead && !a.writeToNBTOptional(new NBTTagCompound()),
            "No death or save clone");
        a.setPosition(a.posX, -80, a.posZ);
        a.attackEntityFrom(DamageSource.outOfWorld, Float.MAX_VALUE);
        c.check(
            "return-from-void",
            s.body.isEntityAlive() && s.body.posY > 0 && s.body.getDistanceSqToEntity(p) < 9,
            "Recovered near owner");
    }
}
