// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteHandOffer.Result.*;

import java.util.Arrays;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.util.DamageSource;
import net.minecraftforge.common.FishingHooks.FishableCategory;

import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Topic;
import com.miaokatze.gtit.latte.LatteHandOffer.Result;
import com.miaokatze.gtit.testlab.ProbeContext;
import com.miaokatze.gtit.testlab.TestLabConfig;

import gregtech.api.util.GTUtility;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Extra real server ticks for the native, isolated owner after completing the growth arc. */
final class LattePresenceProbe {

    private final ProbeContext c;
    private final LatteSession s;
    private final EntityPlayerMP p;
    private final ItemStack[] saved;
    private final double x, y, z;
    private int step;
    private long at, previous = -1, returnAt, followStart;
    private int before, xp, memories;
    private float health;
    private LatteHandOffer old;
    private int castPhase = -1;
    private int careBeforeChat, fish, junk, treasure;
    private long waiting, retrieved;
    private LatteWeaponProbe.Switching switching;
    private LatteRescueProbe landing;
    private LatteRescueProbe.Guard guard;
    private ItemStack[] mimic, previousAmmo;
    private final LatteRodProbe rod = new LatteRodProbe();
    private long castAt;

    LattePresenceProbe(ProbeContext context, LatteSession session) {
        c = context;
        s = session;
        p = s.owner;
        if (p.inventory.getItemStack() != null || p.openContainer != p.inventoryContainer)
            throw new IllegalStateException("Unclosed fixture before the cursor probe");
        saved = p.inventory.mainInventory.clone();
        c.onCleanup(() -> {
            p.inventory.setItemStack(null);
            p.openContainer = p.inventoryContainer;
            System.arraycopy(saved, 0, p.inventory.mainInventory, 0, saved.length);
        });
        Arrays.fill(p.inventory.mainInventory, null);
        x = c.x(4) + .5;
        y = c.y(2);
        z = c.z(5) + .5;
        s.threat = null;
        s.cancelReturn();
        s.bond.mounted = true;
        s.bond.stay = false;
        LatteHungerProbe.nextMeal(s);
        s.bond.affection = 0;
        p.setPosition(x + 2, y, z);
        s.appear(c.world(), x, y, z);
        s.body.onGround = true;
        s.actions.run(Action.STAY);
        at = s.now() + 55;
    }

    static void hit(EntityPlayerMP player, float fraction) {
        player.removePotionEffect(Potion.resistance.id);
        player.removePotionEffect(Potion.regeneration.id);
        player.removePotionEffect(Potion.field_76444_x.id);
        player.setAbsorptionAmount(0);
        player.setHealth(player.getMaxHealth());
        player.hurtResistantTime = 0;
        player.fallDistance = 0;
        float damage = fraction * player.getMaxHealth();
        player.attackEntityFrom(DamageSource.fall, damage);
        if (!player.isEntityAlive() || player.getHealth() > player.getMaxHealth() * .75F)
            throw new IllegalStateException("Expected real, nonfatal net damage, got " + player.getHealth());
    }

    /** This synthetic owner is not in the player manager. Pump the same END handler at most once per tick. */
    boolean tick() {
        long time = s.now();
        if (time == previous) return false;
        previous = time;
        if (p.hurtTime > 0) p.hurtTime--;
        if (p.hurtResistantTime > 0) p.hurtResistantTime--;
        if (castAt != 0) rod.sample(s, time);
        if (landing != null) landing.before(time);
        s.tick();
        if (landing != null && landing.after(time)) landing = null;
        if (castAt != 0) rod.trace.append("->")
            .append(s.body.pose());
        if (returnAt > 0 && time < returnAt && (s.bond.stay || !s.returning()))
            throw new AssertionError("Unexpected early return: " + time + " < " + returnAt);
        if ((step == 31 || step == 32) && (s.body.posY > y + 1.5 || (step == 32) != s.bond.stay))
            throw new AssertionError("Unexpected floor change or order loss at step " + step + " y=" + s.body.posY);
        if (time < at) return false;
        at = time + 5;
        switch (step++) {
            case 0 -> {
                before = s.growth.bond;
                careBeforeChat = s.growth.care;
                xp = s.growth.experience;
                memories = s.growth.memories;
                s.request(Action.TALK);
                int left = s.poseRemaining();
                s.request(Action.TALK);
                c.check(
                    "seated-talk",
                    s.bond.stay && s.body.pose() == LattePose.TALK_SEATED && left > 0,
                    "One nearby conversation at the current seat");
            }
            case 1 -> {
                int left = s.poseRemaining();
                s.request(Action.TALK);
                c.check(
                    "talk-no-restart",
                    left > 0 && s.poseRemaining() == left
                        && s.growth.bond == before
                        && s.growth.care == careBeforeChat
                        && s.growth.memories == memories
                        && s.growth.experience == xp,
                    "Repeating a conversation neither restarts the line nor earns progress");
                s.bond.voice = 2;
                LatteLedger tmp = new LatteLedger("probe");
                LatteLedger.Bond copy = tmp.adopt(s.bond.owner);
                copy.read(s.bond.write());
                c.check("muted-persisted", copy.voice == 2 && copy.mounted, "Voice and portrait are independent");
                at = time + 40;
            }
            case 2 -> {
                // Isolate the new activity pair without borrowing a meal or a walk from the earlier scenario.
                s.growth.progress = 0;
                s.growth.journey = 0;
                s.growth.care = LatteGrowth.PET;
                p.inventory.setItemStack(c.mark(new ItemStack(Items.feather, 2)));
                reject("toy-shares-talk-cooldown", offer(), BUSY);
                p.inventory.setItemStack(null);
                s.request(Action.PET);
                c.check(
                    "seated-pet",
                    s.bond.stay && s.body.pose() == LattePose.PET_SEATED,
                    "A pet does not dislodge the seated actor");
                at = time + 37;
            }
            case 3 -> {
                rejectChanges();
                s.bond.meal = time + 4;
                reject("cursor-full", offer(), FULL);
                s.bond.meal = 0;
            }
            case 4 -> {
                // Some packs stack mushroom stew. Only a legal stack is eligible for a network offer.
                Arrays.fill(p.inventory.mainInventory, null);
                for (int i = 0; i < saved.length; i++)
                    p.inventory.mainInventory[i] = c.mark(new ItemStack(Items.coal, 64));
                ItemStack stew = c.mark(new ItemStack(Items.mushroom_stew, 2));
                p.inventory.setItemStack(stew);
                if (stew.getMaxStackSize() >= 2) reject("cursor-no-bowl-space", offer(), SPACE);
                else c.check(
                    "cursor-oversized",
                    LatteHandOffer.capture(p) == null && LatteHunger.takeCursor(p.inventory, false) == null
                        && p.inventory.getItemStack() == stew
                        && stew.stackSize == 2,
                    "An oversized cursor never spends or voids a second bowl");
            }
            case 5 -> {
                p.inventory.setItemStack(c.mark(new ItemStack(Items.mushroom_stew)));
                LatteHungerProbe.level(s.bond.hunger, 15);
                old = offer();
                Result result = old.serve(s);
                ItemStack bowl = p.inventory.getItemStack();
                c.check(
                    "cursor-bowl",
                    result == OK && bowl != null
                        && bowl.getItem() == Items.bowl
                        && bowl.stackSize == 1
                        && s.body.pose() == LattePose.EAT_SEATED
                        && s.bond.hunger.level() > 15
                        && s.bond.meal == time + 1200,
                    "Seated companion consumed one soup and left one bowl on the cursor: " + result);
                checkViews();
                reject("cursor-replay", old, CHANGED);
            }
            case 6 -> {
                p.inventory.setItemStack(c.mark(new ItemStack(Items.apple, 3)));
                reject("cursor-eating", offer(), BUSY);
                Arrays.fill(p.inventory.mainInventory, null);
                at = time + 42;
            }
            case 7 -> {
                LatteHungerProbe.fill(s);
                reject("cursor-sated", offer(), FULL);
                step = -7;
            }
            case -7 -> {
                step = 8;
                LatteHungerProbe.nextMeal(s);
                var chest = new ContainerChest(p.inventory, new InventoryBasic("test", true, 9));
                chest.windowId = 73;
                p.openContainer = chest;
                try {
                    old = offer();
                    c.check(
                        "cursor-chest",
                        old.serve(s) == OK && p.inventory.getItemStack() != null
                            && p.inventory.getItemStack().stackSize == 2,
                        "An open vanilla chest can share one apple");
                    reject("cursor-count-replay", old, CHANGED);
                } finally {
                    p.inventory.setItemStack(null);
                    p.openContainer = p.inventoryContainer;
                    chest.onContainerClosed(p);
                }
                at = time + 44;
            }
            case 8 -> {
                // Absorption can generate a hurt event without any actual health loss.
                p.removePotionEffect(Potion.resistance.id);
                p.removePotionEffect(Potion.regeneration.id);
                p.removePotionEffect(Potion.field_76444_x.id);
                p.setAbsorptionAmount(12);
                p.setHealth(p.getMaxHealth());
                health = p.getHealth();
                p.hurtResistantTime = 0;
                p.attackEntityFrom(DamageSource.fall, 6);
                at = time + 1;
            }
            case 9 -> {
                c.check(
                    "absorption-no-warning",
                    p.getHealth() == health && p.getAbsorptionAmount() < 12
                        && s.body.pose() != LattePose.WORRY_SEATED
                        && s.body.pose() != LattePose.WORRY,
                    "Absorption took the hit, the owner did not");
                // From (4,5) the squared distance is 149, leaving two owned cells for a rear attacker.
                p.setPosition(c.x(14) + .5, y, c.z(12) + .5);
                p.rotationYaw = 180;
                s.bond.rescue = 0;
                if (!s.canRescue(time)) throw new AssertionError("No available remote seat");
                p.hurtResistantTime = 0;
                p.setAbsorptionAmount(0);
                p.setHealth(2);
                p.attackEntityFrom(DamageSource.fall, 400);
                returnAt = s.bond.returnAt;
                c.check(
                    "muted-emergency",
                    s.bond.voice == 2 && p.isEntityAlive()
                        && !s.bond.stay
                        && s.body.pose() == LattePose.RESCUE
                        && s.returning()
                        && returnAt >= time + 240
                        && s.together(),
                    "Voice off did not prevent a rescue; the return timer started");
                LatteLedger.Bond copy = new LatteLedger("return").adopt(s.bond.owner);
                copy.read(s.bond.write());
                c.check(
                    "return-saved",
                    copy.returnAt == returnAt && copy.x == s.bond.x && copy.z == s.bond.z,
                    "The emergency return survives a ledger round trip");
                landing = new LatteRescueProbe(c, s);
                at = returnAt - 8;
            }
            case 10 -> {
                c.check(
                    "no-early-return",
                    time < returnAt && s.returning() && !s.bond.stay,
                    "The companion stayed until danger had passed");
                at = returnAt + 8;
            }
            case 11 -> {
                c.check(
                    "safe-home",
                    s.bond.stay && !s.returning() && s.body.getDistanceSq(x, y, z) < 1 && s.ticketed(),
                    "Restored the original safe seat and lease after the quiet interval");
                // Isolate the new activity pair without borrowing a meal or a walk from the earlier scenario.
                s.growth.progress = 0;
                s.growth.journey = 0;
                s.growth.care = LatteGrowth.PET;
                p.inventory.setItemStack(c.mark(new ItemStack(Items.feather, 2)));
                reject("toy-far", offer(), FAR);
                c.check("toy-far-care", s.growth.care == LatteGrowth.PET, "Too far to play or earn a memory");
                p.setPosition(x + 2, y, z);
                at = time + 55;
            }
            case 12 -> {
                ItemStack toy = p.inventory.getItemStack()
                    .copy();
                Result reply = offer().serve(s);
                c.check(
                    "seated-feather",
                    reply == OK && ItemStack.areItemStacksEqual(toy, p.inventory.getItemStack())
                        && s.body.pose() == LattePose.TEASE_SEATED
                        && s.bond.stay,
                    "One feather reaction at home with an untouched stack: " + reply);
                reject("toy-repeated", offer(), BUSY);
                c.check(
                    "toy-attention",
                    s.growth.care == (LatteGrowth.PET | LatteGrowth.PLAY)
                        && LatteGrowth.activityCount(s.growth.care) == 1,
                    "A real feather and a pet share one activity family, care=" + s.growth.care);
                p.inventory.setItemStack(null);
                at = time + 39;
            }
            case 13 -> {
                s.request(Action.TALK);
                c.check(
                    "talk-after-toy",
                    s.body.pose() != LattePose.TALK_SEATED,
                    "A conversation cannot immediately repeat the end of a toy response");
                s.actions.run(Action.FOLLOW);
                at = time + 55;
            }
            case 14 -> {
                // A small pool recessed in the platform. No flowing water or terrain beyond the owned cells.
                for (int i = 8; i <= 12; i++) for (int j = 4; j <= 8; j++) {
                    c.setBlock(i, 0, j, Blocks.stone, 0);
                    c.setBlock(i, 1, j, i == 8 || i == 12 || j == 4 || j == 8 ? Blocks.stone : Blocks.water, 0);
                }
                p.setPosition(x + 2, y, z);
                p.inventory.setInventorySlotContents(p.inventory.currentItem, c.mark(new ItemStack(Items.fishing_rod)));
                // Consume the previous rescue's priority topic before asking what the owner just reeled in.
                s.conversation.take(time, s.body.pose(), true, false);
                fish = stat(FishableCategory.FISH);
                junk = stat(FishableCategory.JUNK);
                treasure = stat(FishableCategory.TREASURE);
                at = time + 1;
            }
            case 15 -> {
                // First reproduce the old probe's teleport immediately before a polling tick.
                // The next four real casts use a settled actor, once at each phase of that same cadence.
                if ((time & 3) != (castPhase & 3)) {
                    step--;
                    at = time + 1;
                    break;
                }
                if (castPhase < 0) {
                    s.appear(c.world(), x, y, z);
                    s.body.onGround = true;
                }
                rod.cast(c, s, c.x(10), y, c.z(6));
                castAt = time;
                at = time + 4;
            }
            case 16 -> {
                boolean watched = s.body.pose() == LattePose.FISH;
                boolean stable = castPhase >= 0;
                boolean landed = !stable && time == castAt + 8;
                String id = landed ? "watch-hook-after-landing"
                    : castPhase == 0 ? "watch-hook" : "watch-hook-" + (stable ? castPhase : "teleport");
                c.check(
                    id,
                    time == castAt + (landed ? 8 : 4) && p.fishEntity != null
                        && !s.bond.stay
                        && rod.sampledPool
                        && (stable || landed ? rod.sampledGround && watched : rod.sampledGround == watched),
                    "Cast " + castPhase + " (asterisk = poll)" + rod.trace);
                if (!stable && !landed && !watched && !rod.sampledGround && rod.sampledPool) {
                    // Only the deliberately unsettled cast can miss its first poll. Keep the same hook in place.
                    step--;
                    at = time + 4;
                    break;
                }
                castAt = 0;
                if (p.fishEntity == null) throw new AssertionError("Hook disappeared before reel-in");
                Items.fishing_rod.onItemRightClick(p.getHeldItem(), c.world(), p);
                at = time + 4;
            }
            case 17 -> {
                c.check(
                    castPhase == 0 ? "reel-in" : "reel-in-" + (castPhase < 0 ? "teleport" : castPhase),
                    p.fishEntity == null && s.body.pose() != LattePose.FISH,
                    "Reeling in stopped the fishing pose within four ticks");
                if (++castPhase < 4) step = 15;
                at = time + 1;
            }
            case 18 -> {
                Topic topic = s.conversation.take(time, s.body.pose(), s.together(), s.fishing.watching());
                c.check(
                    "empty-reel",
                    topic == Topic.NONE && stat(FishableCategory.FISH) == fish
                        && stat(FishableCategory.JUNK) == junk
                        && stat(FishableCategory.TREASURE) == treasure
                        && (s.growth.care & LatteGrowth.CATCH) == 0,
                    "Five empty casts did not count as a catch, topic=" + topic + " care=" + s.growth.care);
                // Vanilla 100–900 ticks plus approach and sky visibility. Wait for an actual bite.
                int original = TestLabConfig.timeoutTicks;
                TestLabConfig.timeoutTicks = Math.max(original, 5100);
                c.onCleanup(() -> TestLabConfig.timeoutTicks = original);
                rod.cast(c, s, c.x(10), y, c.z(6));
                waiting = time;
                at = time + 1;
            }
            case 19 -> {
                var hook = p.fishEntity;
                if (hook == null || hook.isDead || hook.field_146043_c != null)
                    throw new AssertionError("Waiting for a bite lost the fishing hook");
                if (time - waiting > 2500) throw new AssertionError("No natural bite within 2500 ticks");
                if (!LatteRodProbe.biting(hook)) {
                    step--;
                    at = time + 1;
                    break;
                }
                c.check(
                    "catch-witness",
                    s.fishing.watching() && s.together() && s.body.pose() == LattePose.WATCH_FLOAT,
                    "The live bobber drew a bite after " + (time - waiting) + " ticks, pose=" + s.body.pose());
                // The owner is not in the player list to pick these up. Clean the native result at its source.
                java.util.List<?> existing = new java.util.ArrayList<>((java.util.List<?>) c.world().loadedEntityList);
                Items.fishing_rod.onItemRightClick(p.getHeldItem(), c.world(), p);
                for (Object entry : c.world().loadedEntityList) {
                    if (existing.contains(entry) || !(entry instanceof net.minecraft.entity.Entity entity)) continue;
                    if ((entry instanceof net.minecraft.entity.item.EntityItem
                        || entry instanceof net.minecraft.entity.item.EntityXPOrb)
                        && (entity.getDistanceSqToEntity(hook) < 1 || entity.getDistanceSqToEntity(p) < 1))
                        entity.setDead();
                }
                retrieved = time;
                at = time + 4;
            }
            case 20 -> {
                int f = stat(FishableCategory.FISH) - fish;
                int j = stat(FishableCategory.JUNK) - junk;
                int t = stat(FishableCategory.TREASURE) - treasure;
                Topic topic = s.conversation.take(time, s.body.pose(), s.together(), s.fishing.watching());
                c.check(
                    "caught-reel",
                    p.fishEntity == null && !s.fishing.watching()
                        && f + j + t == 1
                        && f >= 0
                        && j >= 0
                        && t >= 0
                        && topic == (f == 1 ? Topic.CATCH : Topic.FIND)
                        && s.body.pose() == (f == 1 ? LattePose.WIN : LattePose.LISTEN),
                    "Native Forge counter deltas fish/junk/treasure=" + f
                        + "/"
                        + j
                        + "/"
                        + t
                        + " pose="
                        + s.body.pose()
                        + " recent="
                        + topic
                        + " delay="
                        + (time - retrieved));
                c.check(
                    "catch-outing",
                    (s.growth.care & LatteGrowth.CATCH) != 0 && LatteGrowth.activityCount(s.growth.care) == 2
                        && LatteGrowth.activityCount(s.growth.care | LatteGrowth.HELP | LatteGrowth.JOURNEY) == 2
                        && s.conversation.take(time, LattePose.IDLE, true, false) == Topic.NONE,
                    "Catch shares the outing family and its detail is available only once, care=" + s.growth.care);
                at = time + 48;
            }
            case 21 -> {
                switching = new LatteWeaponProbe.Switching(c, s);
                at = time + 1;
            }
            case 22 -> {
                if (!switching.done(time)) {
                    step--;
                    at = time + 1;
                } else at = time + 24;
            }
            case 23 -> {
                // Losing the floor after the emergency teleport must not strand her on return.
                p.setPosition(c.x(8) + .5, y, c.z(13) + .5);
                s.appear(c.world(), c.x(5) + .5, y, c.z(13) + .5);
                s.actions.run(Action.STAY);
                if (!s.bond.stay) throw new AssertionError("No new seat");
                p.setPosition(c.x(14) + .5, y, c.z(3) + .5);
                p.rotationYaw = 0;
                s.bond.rescue = 0;
                if (!s.canRescue(time)) throw new AssertionError("No available remote seat after switching");
                p.setHealth(0);
                p.onDeath(DamageSource.fall);
                returnAt = s.bond.returnAt;
                if (!p.isEntityAlive() || !s.returning() || returnAt != time + 240)
                    throw new AssertionError("No rescue with a pending return");
                if (!c.setBlock(5, 1, 13, Blocks.air, 0)) throw new AssertionError("Missing owned floor");
                if (cpw.mods.fml.common.registry.GameRegistry.findItem("gtsr", "PortableLM12") != null) setupAmmo();
                at = returnAt + 8;
            }
            case 24 -> {
                c.check(
                    "rescue-floor-lost",
                    !s.returning() && !s.bond.stay
                        && s.ticketed()
                        && s.body.getDistanceSqToEntity(p) < 12
                        && s.body.getDistanceSq(c.x(5) + .5, y, c.z(13) + .5) > 1,
                    "After " + (time - returnAt + 240) + " ticks the missing floor kept her near the owner");
                if (mimic != null) {
                    for (int i = 0; i < mimic.length; i++) {
                        c.check(
                            "gtsr-refill-" + i,
                            s.bond.pack.getStackInSlot(LattePack.CARGO + i) == mimic[i] && mimic[i].getItemDamage() == 0
                                && mimic[i].stackSize == 1,
                            "Recovered in place during the quiet interval, missing=" + mimic[i].getItemDamage());
                    }
                }
                restoreAmmo();
                if (!c.setBlock(5, 1, 13, Blocks.stone, 0)) throw new AssertionError("Cannot restore owned floor");
                at = time + 20;
            }
            case 25 -> {
                ItemStack selector = GTUtility.getIntegratedCircuit(24)
                    .copy();
                selector.stackSize = 1;
                if (selector.getItemDamage() != 24) throw new AssertionError("Not circuit #24");
                showcase("circuit-24", selector, LattePose.TALK);
                at = time + 105;
            }
            case 26 -> {
                showcase("snowball", new ItemStack(Items.snowball, 3), LattePose.TEASE);
                at = time + 105;
            }
            case 27 -> {
                showcase("slime-ball", new ItemStack(Items.slime_ball, 2), LattePose.TEASE);
                at = time + 105;
            }
            case 28 -> {
                // A numbered stack only. Do not open a map or allocate a map ID in any world.
                showcase("filled-map", new ItemStack(Items.filled_map, 1, 17), LattePose.TALK);
                at = time + 44;
            }
            case 29 -> {
                if (s.threat != null || s.bond.stay || s.returning() || s.poseRemaining() > 0)
                    throw new AssertionError("Follow fixture requires a quiet companion");
                p.setPosition(c.x(13) + .5, y, c.z(12) + .5);
                s.appear(c.world(), c.x(12) + .5, y, c.z(12) + .5);
                floors(true);
                at = time + 8;
            }
            case 30 -> {
                // The floor above is only five blocks away and cannot be reached by walking.
                p.setPosition(c.x(12) + .5, y + 5, c.z(12) + .5);
                at = time + 100;
            }
            case 31 -> {
                c.check(
                    "follow-near-floor",
                    !s.bond.stay && s.body.getDistanceSqToEntity(p) <= 36 && s.body.posY < y + 1.5,
                    "No teleport to a different floor within six blocks in 100 ticks");
                p.setPosition(c.x(13) + .5, y, c.z(12) + .5);
                s.actions.run(Action.STAY);
                if (!s.bond.stay) throw new AssertionError("Could not issue the stay order");
                p.setPosition(c.x(12) + .5, y + 10, c.z(12) + .5);
                at = time + 116;
            }
            case 32 -> {
                c.check(
                    "follow-wait-floor",
                    s.bond.stay && s.body.posY < y + 1.5 && s.ticketed(),
                    "Stay kept its seat for 116 ticks when the owner was ten blocks above");
                p.setPosition(c.x(13) + .5, y, c.z(12) + .5);
                s.actions.run(Action.FOLLOW);
                at = time + 40;
            }
            case 33 -> {
                if (s.bond.stay || s.threat != null || s.poseRemaining() > 0)
                    throw new AssertionError("Still waiting or reacting after follow");
                s.appear(c.world(), c.x(12) + .5, y, c.z(12) + .5);
                s.act(LattePose.IDLE, 0, LatteChannel.Cue.SYNC);
                p.setPosition(c.x(12) + .5, y + 10, c.z(12) + .5);
                followStart = time;
                at = time + 1;
            }
            case 34 -> {
                long elapsed = time - followStart;
                if (s.body.posY < y + 9 && elapsed < 80) {
                    step--;
                    at = time + 1;
                    break;
                }
                c.check(
                    "follow-blocked-floor",
                    elapsed >= 60 && elapsed <= 80
                        && !s.bond.stay
                        && s.ticketed()
                        && Math.abs(s.body.posY - p.posY) < .01
                        && s.body.getDistanceSqToEntity(p) <= 12
                        && !s.body.boundingBox.intersectsWith(p.boundingBox),
                    "Stationary owner ten blocks above, elapsed=" + elapsed
                        + " companion y="
                        + s.body.posY
                        + " owner y="
                        + p.posY
                        + " gap^2="
                        + s.body.getDistanceSqToEntity(p));
                floors(false);
                p.setPosition(c.x(13) + .5, y, c.z(12) + .5);
                s.appear(c.world(), c.x(11) + .5, y, c.z(12) + .5);
                at = time + 8;
            }
            case 35 -> {
                guard = new LatteRescueProbe.Guard(c, s);
                at = time + 1;
            }
            case 36 -> {
                guard.again();
                at = time + 1;
            }
            case 37 -> {
                guard.finish();
                return true;
            }
            default -> throw new IllegalStateException("Unexpected probe stage");
        }
        return false;
    }

    private void floors(boolean create) {
        for (int u = 9; u <= 15; u++) {
            for (int v = 9; v <= 15; v++) {
                for (int h : new int[] { 6, 11 }) c.setBlock(u, h, v, create ? Blocks.stone : Blocks.air, 0);
                if (Math.max(Math.abs(u - 12), Math.abs(v - 12)) == 2)
                    for (int h = 2; h < 5; h++) c.setBlock(u, h, v, create ? Blocks.stone : Blocks.air, 0);
            }
        }
    }

    private void showcase(String id, ItemStack stack, LattePose expected) {
        if (p.inventory.getItemStack() != null) throw new AssertionError("Unexpected held item before " + id);
        ItemStack original = stack.copy();
        int slot = p.inventory.currentItem;
        int drops = p.worldObj.getEntitiesWithinAABB(EntityItem.class, p.boundingBox.expand(4, 4, 4))
            .size();
        p.inventory.setItemStack(stack);
        try {
            Result reply = offer().serve(s);
            ItemStack cursor = p.inventory.getItemStack();
            boolean unchanged = cursor == stack && ItemStack.areItemStacksEqual(cursor, original)
                && ItemStack.areItemStackTagsEqual(cursor, original)
                && cursor.stackSize == original.stackSize
                && cursor.getItemDamage() == original.getItemDamage();
            c.check(
                "show-" + id,
                reply == OK && s.body.pose() == expected
                    && unchanged
                    && p.inventory.currentItem == slot
                    && p.openContainer == p.inventoryContainer
                    && p.worldObj.getEntitiesWithinAABB(EntityItem.class, p.boundingBox.expand(4, 4, 4))
                        .size() == drops,
                "Reply=" + reply
                    + ", pose="
                    + s.body.pose()
                    + ", count="
                    + stack.stackSize
                    + ", metadata="
                    + stack.getItemDamage()
                    + ", same stack and NBT="
                    + unchanged);
        } finally {
            p.inventory.setItemStack(null);
        }
    }

    private void setupAmmo() {
        String[] names = { "MimicAmmo762Pack", "MimicAmmo20Pack", "MimicAmmo35Pack" };
        int[] missing = { 13, 5, 3 };
        LattePack pack = s.bond.pack;
        mimic = new ItemStack[names.length];
        previousAmmo = new ItemStack[names.length];
        c.onCleanup(this::restoreAmmo);
        for (int i = 0; i < names.length; i++) {
            int slot = LattePack.CARGO + i;
            previousAmmo[i] = pack.getStackInSlot(slot);
            var item = cpw.mods.fml.common.registry.GameRegistry.findItem("gtsr", names[i]);
            if (item == null) throw new AssertionError("Missing " + names[i]);
            mimic[i] = c.mark(new ItemStack(item, 1, missing[i]));
            pack.set(slot, mimic[i]);
        }
    }

    private void restoreAmmo() {
        if (mimic == null) return;
        for (int i = 0; i < mimic.length; i++)
            if (mimic[i] != null) s.bond.pack.set(LattePack.CARGO + i, previousAmmo[i]);
        mimic = null;
    }

    private int stat(FishableCategory type) {
        return p.func_147099_x()
            .writeStat(type.stat);
    }

    /** The optional four-byte serving is a visual ID, never a tagged copy of the offered item. */
    private void checkViews() {
        ByteBuf payload = Unpooled.buffer();
        try {
            for (LatteChannel.Cue cue : new LatteChannel.Cue[] { LatteChannel.Cue.SYNC, LatteChannel.Cue.SHOW,
                LatteChannel.Cue.MEMORY, LatteChannel.Cue.TALK }) {
                boolean book = cue == LatteChannel.Cue.SHOW || cue == LatteChannel.Cue.MEMORY;
                boolean talk = cue == LatteChannel.Cue.TALK;
                for (LattePose pose : new LattePose[] { LattePose.SEATED, LattePose.EAT_SEATED, LattePose.ATTACK }) {
                    boolean duet = pose == LattePose.ATTACK;
                    var data = new LatteChannel.View();
                    data.cue = cue;
                    data.topic = LatteChannel.Topic.CATCH;
                    data.pose = pose;
                    if (duet) {
                        data.trial = LatteGrowth.Trial.DUET;
                        data.health = 487;
                        data.foeTicks = 19;
                        data.foePose = LattePose.HISS;
                        data.rescue = 4800;
                    }
                    data.stay = data.together = data.canManage = true;
                    data.lockedSlots = 1L << LattePack.OFFHAND;
                    data.serving = c.mark(new ItemStack(Items.mushroom_stew));
                    payload.clear();
                    data.toBytes(payload);
                    int bytes = payload.readableBytes();
                    var received = new LatteChannel.View();
                    received.fromBytes(payload);
                    boolean serving = pose.eating()
                        ? received.serving != null && received.serving.getItem() == Items.mushroom_stew
                            && !received.serving.hasTagCompound()
                        : received.serving == null;
                    c.check(
                        "view-" + cue + "-" + bytes,
                        received.cue == cue
                            && received.topic == (talk ? LatteChannel.Topic.CATCH : LatteChannel.Topic.NONE)
                            && bytes == (book ? 65 : talk ? 57 : 56) + (duet ? 2 : pose.eating() ? 4 : 0)
                            && !payload.isReadable()
                            && data.trial == received.trial
                            && data.foePose == received.foePose
                            && data.health == received.health
                            && data.foeTicks == received.foeTicks
                            && data.rescue == received.rescue
                            && received.stay
                            && received.together
                            && received.canManage
                            && received.pose == pose
                            && received.locked(LattePack.OFFHAND) == book
                            && serving,
                        cue + " " + pose + " round-trip, " + bytes + " bytes, no private food tags");
                }
            }
        } finally {
            payload.release();
        }
    }

    private LatteHandOffer offer() {
        LatteHandOffer offer = LatteHandOffer.capture(p);
        if (offer == null) throw new IllegalStateException("Expected eligible cursor: " + p.inventory.getItemStack());
        ByteBuf packet = Unpooled.buffer();
        try {
            offer.write(packet);
            LatteHandOffer copy = LatteHandOffer.read(packet);
            if (copy == null || packet.isReadable()) throw new IllegalStateException("Offer did not round-trip");
            return copy;
        } finally {
            packet.release();
        }
    }

    private void reject(String name, LatteHandOffer offer, Result expected) {
        ItemStack before = p.inventory.getItemStack()
            .copy();
        long meal = s.bond.meal;
        int hunger = s.bond.hunger.level();
        Result got = offer.serve(s);
        c.check(
            name,
            got == expected && ItemStack.areItemStacksEqual(before, p.inventory.getItemStack())
                && s.bond.meal == meal
                && s.bond.hunger.level() == hunger,
            expected + " without consuming, got " + got);
    }

    private void rejectChanges() {
        ItemStack food = c.mark(new ItemStack(Items.apple, 3));
        p.inventory.setItemStack(food);
        LatteHandOffer offer = offer();
        food.getTagCompound()
            .setInteger("flavor", 17);
        reject("cursor-tag", offer, CHANGED);
        food.getTagCompound()
            .removeTag("flavor");
        food.setStackDisplayName("keepsake");
        reject("cursor-renamed-after-snapshot", offer, CHANGED);
        c.check("cursor-named-client", LatteHandOffer.capture(p) == null, "A named apple is never an eligible offer");
        reject("cursor-named", LatteHandOffer.snapshot(p.openContainer.windowId, food), UNSAFE);
        p.inventory.setItemStack(c.mark(new ItemStack(Items.apple, 3)));
        offer = offer();
        p.inventory.setItemStack(c.mark(new ItemStack(Items.stick, 3)));
        reject("cursor-wrong-item", offer, CHANGED);
        c.check("cursor-no-stick", LatteHandOffer.capture(p) == null, "A non-food item never makes an offer");
        p.inventory.setItemStack(c.mark(new ItemStack(Items.apple, 3)));
        s.bond.mounted = false;
        reject("cursor-unmounted", offer, CHANGED);
        s.bond.mounted = true;
        s.threat = new EntityZombie(c.world());
        try {
            reject("cursor-in-combat", offer, BUSY);
        } finally {
            s.threat.setDead();
            s.threat = null;
        }
        p.setPosition(x + 9, y, z);
        reject("cursor-far", offer, FAR);
        p.setPosition(x + 2, y, z);
        var chest = new ContainerChest(p.inventory, new InventoryBasic("test", true, 9));
        chest.windowId = 72;
        p.openContainer = chest;
        LatteHandOffer fromChest;
        try {
            reject("cursor-new-window", offer, CHANGED);
            fromChest = offer();
        } finally {
            ItemStack hand = p.inventory.getItemStack();
            p.inventory.setItemStack(null);
            p.openContainer = p.inventoryContainer;
            chest.onContainerClosed(p);
            p.inventory.setItemStack(hand);
        }
        reject("cursor-closed-window", fromChest, CHANGED);
    }
}
