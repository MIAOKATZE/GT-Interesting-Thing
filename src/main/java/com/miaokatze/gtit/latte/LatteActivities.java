// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteService.say;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.latte.LatteSupply.Kind;

/** Interaction rules are identical for the hotkey, the book and direct right-clicks. */
final class LatteActivities {

    private final LatteSession s;
    private final EntityPlayerMP player;
    private final Bond bond;
    private final LatteGrowth g;
    LatteChannel.Topic topic = LatteChannel.Topic.NONE;
    private long nextPet;
    private long nextFullReply;

    LatteActivities(LatteSession session) {
        s = session;
        player = s.owner;
        bond = s.bond;
        g = s.growth;
    }

    Action heldAction() {
        if (g.trial.busy()) return Action.OPEN;
        ItemStack hand = player.getHeldItem();
        if (LatteSupply.kind(hand) != null) return Action.OPEN;
        if (hand != null && slot(hand) >= 0) return Action.EQUIP;
        if (edible(hand)) return Action.FEED;
        return player.isSneaking() ? Action.PET : Action.OPEN;
    }

    static boolean edible(ItemStack hand) {
        return LatteHunger.edible(hand);
    }

    private static int slot(ItemStack stack) {
        if (stack == null) return -1;
        if (stack.getItem() instanceof LatteCharm) return LattePack.CHARM;
        if (stack.getItem() instanceof ItemArmor armor && armor.armorType >= 0 && armor.armorType < 4)
            return 4 - armor.armorType;
        return -1;
    }

    private boolean close() {
        return s.canManage();
    }

    void run(Action action) {
        run(action, null);
    }

    void run(Action action, LatteMeal meal) {
        if (action == Action.OPEN) {
            open();
            return;
        }
        if (action == Action.TALK) {
            talk();
            return;
        }
        if (action == Action.MOUNT || action == Action.VOICE || action == Action.CAMERA || action == Action.PICKUP) {
            if (action == Action.PICKUP) bond.pickup = !bond.pickup;
            if (action == Action.MOUNT) bond.mounted = !bond.mounted;
            if (action == Action.CAMERA) bond.camera = !bond.camera;
            if (action == Action.VOICE) bond.voice = bond.voice == 2 ? 0 : 2;
            bond.changed();
            s.send(Cue.SYNC);
            return;
        }
        if (action == Action.DUET || action == Action.WITHDRAW) {
            s.battle.choose(action);
            return;
        }
        if (g.trial.busy()) {
            say(player, "busy");
            return;
        }
        if (action == Action.CLUE) {
            locate();
            return;
        }
        if (action == Action.FOLLOW || action == Action.RECALL) {
            boolean rise = bond.stay && action == Action.FOLLOW && close();
            s.cancelReturn();
            // She is already by the owner during a handoff. Never teleport the palm behind the camera.
            if (!s.handingTotem(s.now()) && (action == Action.RECALL || !close())) s.recall();
            bond.stay = false;
            bond.changed();
            if (rise) s.act(LattePose.RISE, 48, Cue.FOLLOW);
            else if (s.busy() || s.poseRemaining() > 0) s.send(Cue.SYNC);
            else s.act(LattePose.LISTEN, 18, Cue.FOLLOW);
            return;
        }
        if (!close()) {
            say(player, "far");
            return;
        }
        long time = s.now();
        switch (action) {
            case PET -> {
                LattePose pose = s.body.pose();
                if (pose == LattePose.RESCUE) return;
                boolean atTable = pose.eating() || pose.serving();
                if (time >= bond.affection) {
                    bond.affection = time + 600;
                    nextPet = time + 80;
                    if (bond.charm(LatteCharm.Kind.CLOVER)) s.body.heal(6);
                    heart();
                    bond.changed();
                    if (atTable) s.send(Cue.SYNC);
                    else s.act(LattePose.PET, 32, Cue.PET);
                    s.remember(LatteGrowth.PET);
                } else if (time >= nextPet && s.poseRemaining() == 0 && !atTable) {
                    // Another rub is welcome. Let the first finish without repeating its line or granting care.
                    nextPet = time + 80;
                    s.act(LattePose.PET, 32, Cue.SYNC);
                }
            }
            case FEED -> feed(time, meal);
            case STAY -> {
                if (!s.body.onGround || s.body.isInWater()) {
                    say(player, "ground");
                    return;
                }
                s.cancelReturn();
                s.pinSeat();
                s.body.faceEntity(player, 180, 30);
                bond.seatYaw = Bond.heading(s.body.rotationYaw);
                bond.stay = true;
                bond.place(s.body.dimension, s.body.posX, s.body.posY, s.body.posZ);
                s.threat = null;
                s.body.getNavigator()
                    .clearPathEntity();
                s.act(LattePose.SIT, 50, Cue.STAY);
            }
            case TRAIN_POWER, TRAIN_GUARD, TRAIN_AGILITY -> {
                int preferred = 1 + action.ordinal() - Action.TRAIN_POWER.ordinal();
                g.focus = g.focus == preferred ? 0 : preferred;
                bond.changed();
                s.send(Cue.SYNC);
            }
            case GROW, COMPANION -> change(Form.COMPANION);
            case SOLDIER -> change(Form.SOLDIER);
            case UNPIN -> pin(-1);
            case PIN_KITTEN, PIN_COMPANION, PIN_SOLDIER -> pin(action.ordinal() - Action.PIN_KITTEN.ordinal());
            case EQUIP -> equip();
            case CHARM, BOOTS, LEGS, CHEST, HELMET -> unequip(action.ordinal() - Action.CHARM.ordinal());
            case WAVE -> s.act(LattePose.HELLO, 42, Cue.WAVE);
            case BOW -> s.act(LattePose.BOW, 36, Cue.SYNC);
            case STRETCH -> s.act(LattePose.STRETCH, 50, Cue.SYNC);
            case POSE -> s.act(LattePose.SPECIAL, 64, Cue.SPECIAL);
            default -> {}
        }
    }

    /** Replies and toys share a short cooldown. Talking is always optional and never earns care. */
    private boolean beginReply() {
        if (s.body == null || s.body.isDead || g.trial.busy() || s.threat != null && s.threat.isEntityAlive())
            return false;
        return s.conversation.begin(s.body.pose(), s.now());
    }

    private void talk() {
        if (!(bond.mounted || player.openContainer instanceof LatteContainer) || !beginReply()) return;
        topic = s.conversation.take(s.now(), s.body.pose(), s.together(), s.fishing.watching());
        s.act(LattePose.TALK, 36, Cue.TALK);
    }

    boolean playHeld() {
        if (player.isSneaking() || g.trial.busy()) return false;
        ItemStack hand = player.getHeldItem();
        // Direct right-click keeps the existing equip gesture. A charm can still be shown on the UI cursor.
        if (hand == null || slot(hand) >= 0 || !LatteHandOffer.toy(hand)) return false;
        play(hand);
        return true;
    }

    boolean play(ItemStack stack) {
        if (!close() || !beginReply()) return false;
        LattePlay.react(s, stack.copy());
        return true;
    }

    private void feed(long time, LatteMeal meal) {
        int slot = meal == null ? player.inventory.currentItem : meal.find(player);
        if (slot < 0 || slot >= player.inventory.mainInventory.length
            || !edible(player.inventory.getStackInSlot(slot))) {
            say(player, meal == null ? "food" : "meal_missing");
            return;
        }
        if (bond.hunger.sated()) {
            if (time >= nextFullReply) {
                nextFullReply = time + 100;
                s.send(Cue.SATED);
            }
            return;
        }
        if (time < bond.meal) {
            say(player, "full", (bond.meal - time + 19) / 20);
            s.send(Cue.SYNC);
            return;
        }
        ItemStack serving = player.inventory.getStackInSlot(slot)
            .copy();
        serving.stackSize = 1;
        if (!LatteHunger.takeServing(player, slot)) {
            say(player, "meal_return");
            return;
        }
        finishMeal(time, serving);
    }

    void finishMeal(long time, ItemStack serving) {
        bond.meal = time + 1200;
        bond.changed();
        if (!player.capabilities.isCreativeMode) syncInventory();
        s.body.heal(10);
        if (bond.charm(LatteCharm.Kind.HONEY)) player.getFoodStats()
            .addStats(2, 0);
        heart();
        s.eat(serving, false);
        s.remember(LatteGrowth.MEAL);
    }

    /** One heart by the ear. A cloud at chest height hides both the snack and her face up close. */
    private void heart() {
        LatteActor actor = s.body;
        if (!(actor.worldObj instanceof WorldServer world)) return;
        double dx = player.posX - actor.posX;
        double dz = player.posZ - actor.posZ;
        double side = .48 / Math.max(.01, Math.hypot(dx, dz));
        world.func_147487_a(
            "heart",
            actor.posX + dz * side,
            actor.posY + actor.height,
            actor.posZ - dx * side,
            1,
            0,
            0,
            0,
            0);
    }

    void open() {
        if (!LatteHandbook.ready(player)) return;
        s.send(Cue.SHOW);
        LatteHandbook.open(player);
    }

    private void change(Form path) {
        if (!g.canChange(path)) {
            say(player, "path");
            return;
        }
        boolean first = !g.unlocked(path);
        if (first) {
            Kind emblem = path == Form.SOLDIER ? Kind.SENTINEL : null;
            if (!consume(Kind.COOKIE, emblem)) return;
        }
        if (!g.change(path)) return;
        bond.changed();
        LatteSession.burst(s.body, "happyVillager", 15);
        s.act(LattePose.WIN, 44, first ? Cue.GROW : Cue.APPEARANCE);
    }

    private void pin(int choice) {
        if (choice == g.pinned) return;
        if (choice != -1) {
            if (choice < 0 || choice >= Form.values().length || !g.unlocked(Form.values()[choice])) {
                say(player, "skin_locked");
                return;
            }
            if (!consume(Kind.TREAT, null)) return;
        }
        if (g.pin(choice)) {
            bond.changed();
            s.act(LattePose.BOW, 32, Cue.APPEARANCE);
        }
    }

    /** All recipes here consume distinct stacks. Validate the complete price before modifying any inventory. */
    private boolean consume(Kind first, Kind second) {
        if (player.inventory.getItemStack() != null) {
            say(player, "cursor");
            return false;
        }
        int a = LatteSupply.find(player, first), b = second == null ? -1 : LatteSupply.find(player, second);
        if (a < 0 || second != null && b < 0) {
            Kind missing = a < 0 ? first : second;
            say(
                player,
                "ingredient",
                new net.minecraft.util.ChatComponentTranslation("item." + missing.id() + ".name"));
            return false;
        }
        player.inventory.decrStackSize(a, 1);
        if (b >= 0) player.inventory.decrStackSize(b, 1);
        syncInventory();
        return true;
    }

    private void syncInventory() {
        player.inventory.markDirty();
        player.openContainer.detectAndSendChanges();
    }

    void checkLead() {
        if (g.targetX == LatteGrowth.NO_CLUE || player.dimension != 0
            || !g.ready()
            || Math.abs(g.targetX - player.posX) > 80
            || Math.abs(g.targetZ - player.posZ) > 80) return;
        if (BattlefieldMap.get(player.worldObj)
            .excluded(player.worldObj, g.targetX, g.targetZ)) {
            // Update the handbook silently if she is away or the owner is working in a container.
            locate(s.together() && player.openContainer == player.inventoryContainer);
        }
    }

    void locate() {
        locate(true);
    }

    private void locate(boolean announce) {
        if (!g.ready()) {
            say(player, "busy");
            return;
        }
        if (player.dimension != 0) {
            say(player, "overworld");
            return;
        }
        ChunkCoordinates c = BattlefieldMap.get(player.worldObj)
            .nearest(player.worldObj, player.posX, player.posZ);
        if (c == null) {
            g.targetX = g.targetZ = LatteGrowth.NO_CLUE;
            bond.changed();
            s.send(Cue.SYNC);
            if (announce) say(player, "lost");
            return;
        }
        g.targetX = c.posX;
        g.targetZ = c.posZ;
        bond.changed();
        if (!announce) {
            s.send(Cue.SYNC);
            return;
        }
        say(player, c.posY == 0 ? "lead" : "found", g.targetX, g.targetZ);
        s.act(LattePose.LISTEN, 38, Cue.TRAIL);
    }

    private void equip() {
        ItemStack hand = player.getHeldItem();
        int slot = slot(hand);
        if (slot < 0 || hand.stackSize != 1 || player.inventory.getItemStack() != null) {
            say(player, "gear");
            return;
        }
        if (hand.getItem() instanceof LatteCharm charm) {
            if (bond.charm(charm.kind)) {
                say(player, "charm_repeat");
                return;
            }
            slot = bond.pack.emptyCharmSlot();
            if (slot < 0) {
                say(player, "charm_full");
                return;
            }
        }
        if (!bond.pack.accepts(slot, hand)) {
            say(player, "gear");
            return;
        }
        // Armor swaps into the hand. Charms only fill an empty, unreserved slot.
        player.inventory.setInventorySlotContents(player.inventory.currentItem, bond.pack.getStackInSlot(slot));
        bond.pack.set(slot, hand);
        wardrobe();
    }

    private void unequip(int slot) {
        if (player.inventory.getItemStack() != null) return;
        int free = player.inventory.getFirstEmptyStack();
        if (free < 0 || free >= LattePack.playerSlots(player.inventory)) {
            say(player, "space");
            return;
        }
        ItemStack worn = bond.pack.getStackInSlot(slot);
        if (worn == null || !bond.pack.canTake(slot)) return;
        player.inventory.setInventorySlotContents(free, worn);
        bond.pack.set(slot, null);
        wardrobe();
    }

    private void wardrobe() {
        syncInventory();
        bond.changed();
        s.act(LattePose.BOW, 32, Cue.SYNC);
    }
}
