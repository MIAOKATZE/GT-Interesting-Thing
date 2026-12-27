// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.monster.EntityIronGolem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.server.S03PacketTimeUpdate;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.DamageSource;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;

import com.cleanroommc.modularui.screen.ModularContainer;
import com.gtnewhorizons.modularui.common.internal.wrapper.ModularUIContainer;
import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.gtit.gift.GiftService;
import com.miaokatze.gtit.gift.GiftShellCatalog;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteGrowth.Trial;
import com.miaokatze.gtit.latte.LatteSupply.Kind;
import com.miaokatze.gtit.register.BlockRegistrar;
import com.miaokatze.gtit.testlab.ProbeContext;
import com.miaokatze.gtit.testlab.ProbeScenario;
import com.miaokatze.gtit.testlab.ProbeTask;
import com.miaokatze.gtit.testlab.TestLabConfig;
import com.miaokatze.miaokatzecore.testlab.LabWorldPolicy;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.enums.ItemList;

/** An explicit, disposable integrated-save trial. The client sends the real companion requests. */
public final class LattePlaythrough implements ProbeScenario {

    // Default to companionship alone. A new visit never requires finding a structure or starting an encounter.
    public static final boolean HOME = !"full".equals(System.getenv("GTIT_TESTLAB_LATTE_VISIT"));
    public static final boolean LAKE = HOME && "lake".equalsIgnoreCase(System.getenv("GTIT_TESTLAB_LATTE_TERRAIN"));
    public static volatile String frame = "";
    public static volatile String captured = "";
    public static volatile String inputs = "";
    public static volatile int requestedFrames;
    public static volatile String mealTelemetry = "";
    private static volatile long expectedClock = -1;
    private static volatile long mealWindowUntil;
    private static int boxX, boxY, boxZ;
    private static int firstInventoryTick;
    private static final String WELCOME_ID = "gtit.latte_welcome";

    public static boolean eating(String name, LatteActor actor, LatteChannel.View view) {
        if (name.startsWith("book-brew")) return actor.pose()
            .serving() && view.pose == actor.pose()
            && view.actor == actor.getEntityId()
            && actor.serving() == null
            && view.serving == null;
        ItemStack expected = "snack".equals(name) ? GTITItemList.LatteDried.get(1) : new ItemStack(Items.cooked_beef);
        return actor.pose()
            .eating() && view.pose == actor.pose()
            && view.actor == actor.getEntityId()
            && ItemStack.areItemStacksEqual(expected, actor.serving())
            && ItemStack.areItemStacksEqual(expected, view.serving);
    }

    /** Verify the frame being captured, including variants that receive no click before the next resize. */
    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    public static boolean verifyFrame(String name) {
        boolean firstBite = frame.equals("book-feed") && name.equals("book-bite");
        if ((!frame.equals(name) && !firstBite) || !name.startsWith("book")
            || !"client-ui-latte".equals(System.getProperty("miaotest.host.profile")))
            throw new IllegalStateException("No matching handbook capture for " + name);
        if (!com.cleanroommc.modularui.screen.ModularScreen.isActive("gtit", LatteHandbook.ID)) return false;
        var screen = com.cleanroommc.modularui.screen.ModularScreen.getCurrent();
        if (screen == null) return false;
        var panel = screen.getMainPanel();
        if (panel.isOpening() || panel.isClosing()) return false;
        var gui = net.minecraft.client.Minecraft.getMinecraft().currentScreen;
        var area = screen.getScreenArea();
        if (gui == null || gui.width != area.width || gui.height != area.height) return false;
        if (expectedClock >= 0
            && net.minecraft.client.Minecraft.getMinecraft().theWorld.getWorldTime() != expectedClock) return false;
        LattePanelHitTest.verifyFrame(panel, name);
        com.miaokatze.gtit.client.latte.LatteCompanionProbe.checkBook(name);
        return true;
    }

    private static int giftSlot(EntityPlayer player, String key) {
        int found = -1;
        for (int slot = 0; slot < player.inventory.mainInventory.length; slot++) {
            ItemStack stack = player.inventory.mainInventory[slot];
            if (stack == null) continue;
            if ("box".equals(key)) {
                if (stack.getItem() != GTITItemList.LatteBox.getItem()) continue;
                if (stack.hasTagCompound() || stack.getItemDamage() != 0) throw new AssertionError("Tagged cat box");
            } else {
                if (!key.equals(GiftShellCatalog.key(stack))) continue;
                String id = "starter".equals(key) ? "starter" : WELCOME_ID;
                NBTTagCompound tag = stack.getTagCompound();
                if (tag == null || !id.equals(tag.getString(GiftService.TAG_ID))
                    || !player.getUniqueID()
                        .toString()
                        .equals(tag.getString(GiftService.TAG_OWNER)))
                    throw new AssertionError("Unexpected first-login carrier " + key);
                UUID.fromString(tag.getString(GiftService.TAG_TOKEN));
            }
            if (found >= 0 || stack.stackSize != 1) throw new AssertionError("Duplicate first-login item " + key);
            found = slot;
        }
        return found;
    }

    /** Runs on the render thread before the first companion state exists. Wait for the real inventory to repaint. */
    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    public static boolean firstGifts() {
        if (!"first-gifts".equals(frame) || !"client-ui-latte".equals(System.getProperty("miaotest.host.profile")))
            throw new IllegalStateException("No pending first-login capture");
        var mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc.currentScreen == null) {
            firstInventoryTick = mc.thePlayer.ticksExisted;
            com.miaokatze.gtit.client.latte.LatteCompanionProbe.act("kitten");
            return false;
        }
        if (!(mc.currentScreen instanceof net.minecraft.client.gui.inventory.GuiInventory)
            || mc.thePlayer.ticksExisted - firstInventoryTick < 3) return false;
        int starter = giftSlot(mc.thePlayer, "starter");
        int box = giftSlot(mc.thePlayer, "box");
        int bag = giftSlot(mc.thePlayer, "cat_snack");
        if (starter < 0 || box < 0 || bag < 0) return false;
        System.out.println("[GTIT-LATTE-GIFTS] starter=" + starter + " box=" + box + " snack=" + bag);
        return true;
    }

    /** The disposable integrated client uses the visible controls and controller, never the server session. */
    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    public static boolean press(String id) {
        if (frame.isEmpty() || !"client-ui-latte".equals(System.getProperty("miaotest.host.profile")))
            throw new IllegalStateException("No active client capture");
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if ("select-box".equals(id)) {
            if (!"first-gifts".equals(frame)
                || !(mc.currentScreen instanceof net.minecraft.client.gui.inventory.GuiInventory)
                || mc.thePlayer.inventory.getItemStack() != null) throw new AssertionError("Missing gift inventory");
            int slot = giftSlot(mc.thePlayer, "box");
            if (slot < 0) throw new AssertionError("Missing login box");
            if (slot < 9) mc.thePlayer.inventory.currentItem = slot;
            else {
                // Use a real number-key swap if another login mod has already filled the hotbar.
                var window = mc.thePlayer.inventoryContainer;
                int source = window.getSlotFromInventory(mc.thePlayer.inventory, slot).slotNumber;
                mc.playerController
                    .windowClick(window.windowId, source, mc.thePlayer.inventory.currentItem, 2, mc.thePlayer);
            }
            mc.playerController.updateController();
            return true;
        }
        if ("place-box".equals(id)) {
            if (!"first-gifts".equals(frame) || mc.currentScreen != null
                || mc.thePlayer.openContainer != mc.thePlayer.inventoryContainer) return false;
            ItemStack held = mc.thePlayer.getHeldItem();
            if (held == null || giftSlot(mc.thePlayer, "box") != mc.thePlayer.inventory.currentItem
                || mc.thePlayer.capabilities.isCreativeMode
                || !mc.theWorld.isAirBlock(boxX, boxY, boxZ))
                throw new AssertionError("Expected the selected survival gift over an empty cell");
            boolean placed = mc.playerController.onPlayerRightClick(
                mc.thePlayer,
                mc.theWorld,
                held,
                boxX,
                boxY - 1,
                boxZ,
                1,
                net.minecraft.util.Vec3.createVectorHelper(boxX + .5, boxY, boxZ + .5));
            if (!placed || held.stackSize != 0) throw new AssertionError("Survival box placement failed");
            // The controller already posted Forge's destruction event. Clear only the consumed client stack.
            if (mc.thePlayer.getHeldItem() == held)
                mc.thePlayer.inventory.setInventorySlotContents(mc.thePlayer.inventory.currentItem, null);
            mc.thePlayer.swingItem();
            return true;
        }
        if (id.startsWith("inv:")) return com.miaokatze.gtit.client.latte.LatteCompanionProbe.act(id.substring(4));
        if ("box".equals(id)) {
            if (mc.theWorld.getBlock(boxX, boxY, boxZ) != BlockRegistrar.latteBox) return false;
            // Use the actual pick against the smaller carton, including its top face and local hit height.
            var hit = mc.objectMouseOver;
            if (hit == null || hit.typeOfHit != net.minecraft.util.MovingObjectPosition.MovingObjectType.BLOCK
                || hit.blockX != boxX
                || hit.blockY != boxY
                || hit.blockZ != boxZ) throw new AssertionError("The placed carton is not under the crosshair: " + hit);
            com.miaokatze.gtit.client.latte.LatteCompanionProbe.start();
            return mc.playerController.onPlayerRightClick(
                mc.thePlayer,
                mc.theWorld,
                mc.thePlayer.getHeldItem(),
                boxX,
                boxY,
                boxZ,
                hit.sideHit,
                hit.hitVec);
        }
        if (!com.cleanroommc.modularui.screen.ModularScreen.isActive("gtit", LatteHandbook.ID)) return false;
        var panel = com.cleanroommc.modularui.screen.ModularScreen.getCurrent()
            .getMainPanel();
        if (panel.isOpening() || panel.isClosing()) return false;
        if ("book-brew".equals(frame)) {
            if ("feed".equals(id) && LatteChannel.current().pose.serving()) return false;
            if ("dish-1".equals(id) && System.nanoTime() - mealWindowUntil >= 0) return false;
        }
        if ("close".equals(id)) {
            panel.closeIfOpen();
            return true;
        }
        // Wait for the real cursor before exercising the normal tab callback. Never synthesize a held stack.
        boolean carrying = "carry-tab-1".equals(id);
        if (carrying) {
            ItemStack cursor = mc.thePlayer.inventory.getItemStack();
            if (cursor == null) return false;
            if (cursor.getItem() != Items.apple || cursor.stackSize != 8) throw new AssertionError("Unexpected cursor");
            id = "tab-1";
        }
        int split = id.indexOf(':');
        String name = split < 0 ? "latte-" + id : id.substring(split + 1);
        var widget = com.cleanroommc.modularui.widget.WidgetTree.findFirstWithName(panel, name);
        if (!widget.areAncestorsEnabled() || widget.getArea().width < 1 || widget.getArea().height < 1)
            throw new AssertionError("Control not visible: " + name);
        LattePanelHitTest.verify(panel, id, widget);
        if (id.startsWith("drop:") || id.startsWith("offer:")) {
            var model = com.cleanroommc.modularui.widget.WidgetTree.findFirstWithName(panel, "latte-gear-talk");
            LattePanelHitTest.verify(panel, id, model);
            com.miaokatze.gtit.client.latte.LatteCompanionProbe
                .share(model, id.startsWith("drop:") ? (com.cleanroommc.modularui.widgets.slot.ItemSlot) widget : null);
            return true;
        }
        if (widget instanceof com.cleanroommc.modularui.widgets.slot.ItemSlot item) {
            int slot = item.getSlot().slotNumber;
            if (mc.thePlayer.openContainer.getSlot(slot) != item.getSlot())
                throw new AssertionError("Slot not attached: " + name);
            mc.playerController.windowClick(
                mc.thePlayer.openContainer.windowId,
                slot,
                id.startsWith("right:") ? 1 : 0,
                id.startsWith("shift:") ? 1 : 0,
                mc.thePlayer);
            return true;
        }
        var control = (com.cleanroommc.modularui.api.widget.Interactable) widget;
        if ("latte-talk".equals(name) || "latte-gear-talk".equals(name)) {
            LattePanelHitTest.portraitGesture(widget, control, id.startsWith("drag:"), id.startsWith("pet:") ? 1 : 0);
            return true;
        }
        boolean cursorControl = id.startsWith("cursor-");
        int strokes = cursorControl ? com.miaokatze.gtit.client.latte.LatteCursorProbe.strokes() : 0;
        var result = id.startsWith("tab-") ? control.onMousePressed(0) : control.onMouseTapped(0);
        if (cursorControl) com.miaokatze.gtit.client.latte.LatteCursorProbe.tapped(id, strokes);
        if (carrying && !com.cleanroommc.modularui.widget.WidgetTree.findFirstWithName(panel, "latte-cargo-0")
            .areAncestorsEnabled()) throw new AssertionError("Changed page with a held stack");
        if (!id.startsWith("tab-") && result != com.cleanroommc.modularui.api.widget.Interactable.Result.SUCCESS)
            throw new AssertionError("Unavailable " + name + " in " + frame);
        return true;
    }

    public static volatile boolean landscape;
    public static volatile int surveyed;
    private static int previousDistance = -1;
    private static boolean previousClouds, hudHidden;

    /** The host starts with three chunks of visibility. Frame the whole court without saving any options. */
    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    public static void panorama(boolean enter) {
        net.minecraft.client.settings.GameSettings options = net.minecraft.client.Minecraft.getMinecraft().gameSettings;
        if (enter && previousDistance < 0) {
            previousDistance = options.renderDistanceChunks;
            previousClouds = options.clouds;
            options.renderDistanceChunks = 12;
            options.clouds = false;
        } else if (!enter && previousDistance >= 0) {
            options.renderDistanceChunks = previousDistance;
            options.clouds = previousClouds;
            previousDistance = -1;
        }
    }

    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    public static void cleanFrame(boolean enter) {
        net.minecraft.client.settings.GameSettings options = net.minecraft.client.Minecraft.getMinecraft().gameSettings;
        if (enter) hudHidden = options.hideGUI;
        options.hideGUI = enter || hudHidden;
    }

    @Override
    public String id() {
        return "client-ui-latte";
    }

    @Override
    public boolean defaultEnabled() {
        return false;
    }

    @Override
    public ProbeTask start(ProbeContext c) throws Exception {
        MinecraftServer server = MinecraftServer.getServer();
        List<?> players = server.getConfigurationManager().playerEntityList;
        if (!TestLabConfig.clientUiEnabled || !server.isSinglePlayer()
            || players.size() != 1
            || !"client-ui-latte".equals(System.getProperty("miaotest.host.profile"))) {
            throw new IllegalStateException("Requires the isolated GTIT client profile");
        }
        EntityPlayerMP p = (EntityPlayerMP) players.get(0);
        WorldServer w = (WorldServer) p.worldObj;
        File root = w.getSaveHandler()
            .getWorldDirectory()
            .getCanonicalFile();
        String run = UUID.fromString(System.getProperty("miaotest.host.runId"))
            .toString();
        if (!LabWorldPolicy.owns(w) || p.dimension != 0
            || !root.getName()
                .equals("MiaoHost-" + run)
            || !root.equals(new File(System.getProperty("miaotest.host.worldPath")).getCanonicalFile())
            || !new File(root, ".miaotest-host-owner.json").isFile()
            || !p.getUniqueID()
                .toString()
                .equals(System.getProperty("miaotest.host.actorUuid"))
            || LatteLedger.get(w)
                .find(p.getUniqueID()) != null) {
            throw new IllegalStateException("Refusing to alter an unowned player or world");
        }
        c.recordOwnedServerWorld(root.getCanonicalPath());
        final int timeout = TestLabConfig.timeoutTicks;
        // Includes the tray, a full serving animation, all framebuffer sizes, the optional encounter and a full quiet
        // interval.
        TestLabConfig.timeoutTicks = Math.max(LAKE ? 8000 : 6200, timeout);
        surveyed = 0;
        requestedFrames = 0;
        expectedClock = -1;
        frame = captured = inputs = "";
        c.onCleanup(() -> {
            TestLabConfig.timeoutTicks = timeout;
            landscape = false;
            frame = captured = inputs = "";
            LatteService.detach(p);
            LatteLedger data = LatteLedger.get(w);
            LatteLedger.Bond b = data.find(p.getUniqueID());
            if (b != null) data.rollback(b);
        });
        return new Tour(c, p, w);
    }

    /** Catch even a stray arrow that would have despawned before the next server-side observation. */
    public static final class DuelArrows {

        private final LatteSession session;
        private int spawned;
        private boolean closed;

        private DuelArrows(LatteSession session) {
            this.session = session;
        }

        @SubscribeEvent
        public void observe(EntityJoinWorldEvent event) {
            if (event.world == session.owner.worldObj && event.entity instanceof EntityArrow arrow
                && arrow.shootingEntity == session.body) spawned++;
        }

        private void close() {
            if (closed) return;
            MinecraftForge.EVENT_BUS.unregister(this);
            closed = true;
        }
    }

    private static final class Tour implements ProbeTask {

        final ProbeContext c;
        final EntityPlayerMP p;
        final WorldServer w;
        int x, z, rejected;
        int step, age;
        int welcome, sampleSlot;
        ItemStack handBeforeFeather;
        long promisedReturn;
        double seatX, seatY, seatZ;
        LatteActor previousBody;
        final Form advanced = HOME ? Form.COMPANION : Form.SOLDIER;
        int ground;
        LatteSession s;
        LatteGrowth g;
        LatteActor boss;
        DuelArrows arrows;
        boolean firstVolley, hiss, pounce;
        long lastStrike, rescueTimer;
        int strikes, duelBond, duelXp, duelMemories;
        int priorBond;
        int steakSlot, handSlot;
        ItemStack[] supperInventory, beforeSupper;
        int snack, tray, can, water, beans, cream, sugar;
        int talkPhase, talkBond, talkXp, talkCare, talkMemories;
        Form speaker;
        long nextTalk, quietSince;
        int quietMemories;
        boolean napped;
        LatteLakeProbe lake;
        EntityIronGolem assailant;
        float beforeBlow;
        int sticks, feathers, fruit, carrots, blank, initialApples, mixedPhase, dragPhase;
        long appleCooldown;
        ModularUIContainer legacy;
        ModularContainer modern;
        boolean biting, fed, chatLine, quiet, distributed;
        long servedAt, snackAt, brewedAt;
        long previousPulse;
        int stablePulses;
        DayNight cycle;
        String bag, large, apples, star, helmet;
        String[] equip;

        Tour(ProbeContext context, EntityPlayerMP player, WorldServer world) {
            c = context;
            p = player;
            w = world;
            c.onCleanup(() -> { if (cycle != null) cycle.restore(); });
            if (HOME) {
                int baseX = net.minecraft.util.MathHelper.floor_double(p.posX);
                int baseZ = net.minecraft.util.MathHelper.floor_double(p.posZ) - 8;
                for (x = baseX; x < baseX + 32; x++) {
                    z = baseZ;
                    ground = w.getHeightValue(x, z + 6);
                    boolean clear = ground > 0 && ground < 251;
                    for (int dx = -3; clear && dx <= 3; dx++) {
                        for (int dz = 2; clear && dz <= 17; dz++) clear = walkable(dx, dz, 3);
                    }
                    if (clear) {
                        step = -1;
                        return;
                    }
                }
                throw new IllegalStateException("No safe, flat adoption area in the owned starter chunks");
            }
            // Revisit the red-sand court discovered in the RWG2 exploration run. It still needs fresh population.
            int regionZ = w.getSeed() == 1558724981L ? -4 : -1;
            long site = BattlefieldMap.candidate(w.getSeed(), -1, regionZ);
            x = (int) (site >> 32);
            z = (int) site;
            step = -8;
        }

        void next() {
            step++;
            age = 0;
        }

        void shoot(String name, String... input) {
            // Night uses one native 1280x720 frame per page. Keep the original bilingual matrix in daylight.
            switch (name) {
                case "book", "book-frame", "book-growth", "book-looks", "book-album", "book-route", "book-settings", "book-carry", "book-cursor-display", "book-cursor-looks", "book-cursor-keys", "book-cursor-actions" -> {
                    cycle = new DayNight(name, input);
                    if (name.equals("book-carry")) cycle.freeze(11999, "-before");
                    else cycle.freeze(12000, "-night");
                }
                default -> capture(name, input);
            }
            step++;
        }

        // Never issue the one meal click while a stalled integrated server is running catch-up ticks.
        // Once issued, sample the unmodified clocks on both sides, regardless of later stalls.
        private void paceMeal() {
            long now = System.nanoTime();
            long interval = now - previousPulse;
            previousPulse = now;
            stablePulses = interval >= 20_000_000L && interval <= 100_000_000L ? stablePulses + 1 : 0;
            mealWindowUntil = stablePulses >= 10 ? now + 100_000_000L : now;
        }

        private void sampleMeal(String name) {
            if (!name.equals("book-feed")) return;
            mealTelemetry = "elapsed=" + (s.now() - servedAt)
                + " pose="
                + s.body.pose()
                + " phase="
                + s.posePhase()
                + " remaining="
                + s.poseRemaining()
                + " item="
                + s.body.serving();
        }

        private void checkMeal() {
            long elapsed = s.now() - servedAt;
            if (elapsed < 6 || (biting && elapsed < 14)) return;
            c.check(
                biting ? "meal-animation" : "meal-bite",
                s.body.pose() == LattePose.EAT && s.body.serving() != null
                    && s.body.serving()
                        .getItem() == Items.cooked_beef
                    && s.bond.hunger.level() == 20,
                "The chosen steak stays in her hands at server tick " + elapsed + " and hunger caps at twenty");
            if (biting) fed = true;
            biting = true;
        }

        private void capture(String name, String... input) {
            if ("book-brew".equals(name)) mealWindowUntil = System.nanoTime();
            sampleMeal(name);
            inputs = String.join(",", input);
            requestedFrames++;
            captured = "";
            frame = name;
            age = 0;
        }

        /** Use the visible portrait in each acquired form. Two taps must yield only one reply and no care. */
        private boolean conversation(Form expected, String... after) {
            if (speaker != expected) {
                speaker = expected;
                talkPhase = 0;
            }
            if (talkPhase == 3) {
                if (expected != Form.KITTEN) {
                    clearCoffee();
                    talkPhase++;
                }
                return true;
            }
            if (talkPhase == 4) return true;
            if (!(p.openContainer instanceof LatteContainer) || age < 8) return false;
            String id = expected.name()
                .toLowerCase(java.util.Locale.ROOT);
            if (talkPhase == 0) {
                if (s.now() < nextTalk || s.poseRemaining() > 0) return false;
                if (g.form() != expected || g.appearance() != expected)
                    throw new AssertionError("Expected the unpinned " + id + " on the home page");
                talkBond = g.bond;
                talkCare = g.care;
                talkXp = g.experience;
                talkMemories = g.memories;
                if (expected != Form.KITTEN) setupCoffee();
                if (expected == Form.KITTEN) {
                    capture("book-greet-" + id, "drag:latte-talk");
                    talkPhase = -1;
                } else {
                    capture("book-greet-" + id, "talk", "talk");
                    talkPhase = 1;
                }
            } else if (talkPhase == -1) {
                c.check(
                    "rotate-without-talking",
                    s.body.pose() != LattePose.TALK,
                    "Dragging out and back should rotate the model without sending a tap");
                capture("book-rotate", "talk", "talk");
                talkPhase = 1;
            } else if (talkPhase == 1) {
                LattePose expectedPose = s.bond.stay ? LattePose.TALK_SEATED : LattePose.TALK;
                c.check(
                    "talk-" + id,
                    s.body.pose() == expectedPose && s.body.style() == expected.ordinal()
                        && g.bond == talkBond
                        && g.care == talkCare
                        && g.experience == talkXp
                        && g.memories == talkMemories,
                    "Real portrait reply without gaining care or experience: " + s.body.pose());
                nextTalk = s.now() + 100;
                if (expected == Form.KITTEN) {
                    capture("book-talk-" + id, after);
                    talkPhase = 3;
                } else {
                    capture("book-talk-" + id, "feed", "tray-2", "coffee-0");
                    talkPhase = 2;
                }
            } else {
                if (age < 13) return false;
                c.check(
                    "brew-" + id,
                    s.body.pose() == (s.bond.stay ? LattePose.SERVE_SEATED : LattePose.SERVE)
                        && ItemStack.areItemStacksEqual(p.inventory.getStackInSlot(can), LatteCoffee.BLACK.icon())
                        && ItemStack
                            .areItemStacksEqual(p.inventory.getStackInSlot(water), new ItemStack(Items.glass_bottle))
                        && p.inventory.getStackInSlot(beans) == null,
                    "The current form served real black coffee: " + s.body.pose());
                capture("book-brew-" + id, after);
                talkPhase = 3;
            }
            return false;
        }

        private void setupCoffee() {
            int slot = LattePack.charmSlot(1);
            if (s.bond.pack.getStackInSlot(slot) != null)
                throw new IllegalStateException("Reserved charm slot is occupied");
            s.bond.pack.set(slot, c.mark(GTITItemList.LatteBrewer.get(1)));
            can = storeExact(ItemList.ThermosCan_Empty.get(1));
            water = storeExact(new ItemStack(Items.potionitem));
            beans = storeExact(
                gregtech.api.util.GTOreDictUnificator
                    .get(gregtech.api.enums.OrePrefixes.dust, gregtech.api.enums.Materials.Coffee, 1));
            if (LatteCoffee.BLACK.preview(p, s.bond.pack) != LatteCoffee.Result.READY)
                throw new AssertionError("Black coffee not ready in " + g.form());
            p.inventory.markDirty();
            p.openContainer.detectAndSendChanges();
            s.send(Cue.SYNC);
        }

        private void clearCoffee() {
            s.bond.pack.set(LattePack.charmSlot(1), null);
            p.inventory.setInventorySlotContents(can, null);
            p.inventory.setInventorySlotContents(water, null);
            p.inventory.markDirty();
            p.openContainer.detectAndSendChanges();
            s.send(Cue.SYNC);
        }

        /** Only the disposable integrated save's daylight clock changes. Deadlines use total world time. */
        private final class DayNight {

            final String name;
            final String[] actions;
            final Container book = p.openContainer;
            final ItemStack cursor = ItemStack.copyItemStack(p.inventory.getItemStack());
            final ItemStack[] contents = new ItemStack[book.inventorySlots.size()];
            final long initial = w.getWorldTime();
            final boolean ticking = w.getGameRules()
                .getGameRuleBooleanValue("doDaylightCycle");

            DayNight(String name, String[] actions) {
                this.name = name;
                this.actions = actions;
                if (!(book instanceof LatteContainer)) throw new AssertionError("No open book on " + name);
                for (int i = 0; i < contents.length; i++) contents[i] = ItemStack.copyItemStack(
                    book.getSlot(i)
                        .getStack());
            }

            private void clock(long time, boolean advance) {
                w.getGameRules()
                    .setOrCreateGameRule("doDaylightCycle", Boolean.toString(advance));
                w.setWorldTime(time);
                if (p.worldObj == w && p.playerNetServerHandler != null)
                    p.playerNetServerHandler.sendPacket(new S03PacketTimeUpdate(w.getTotalWorldTime(), time, advance));
            }

            void freeze(long time, String suffix, String... input) {
                expectedClock = time;
                clock(time, false);
                capture(name + suffix, input);
            }

            void restore() {
                expectedClock = -1;
                clock(initial, ticking);
                cycle = null;
            }

            boolean advance() {
                if (w.getWorldTime() != expectedClock) throw new AssertionError("World clock drift on " + frame);
                // The driver sends the requested actions only after capturing the restored day page.
                if (frame.equals(name)) {
                    restore();
                    return false;
                }
                if (p.openContainer != book || book.inventorySlots.size() != contents.length
                    || !ItemStack.areItemStacksEqual(cursor, p.inventory.getItemStack()))
                    throw new AssertionError("Changed window or cursor on " + frame);
                for (int i = 0; i < contents.length; i++) {
                    if (!ItemStack.areItemStacksEqual(
                        contents[i],
                        book.getSlot(i)
                            .getStack()))
                        throw new AssertionError("Stack changed in slot " + i + " on " + frame);
                }
                if (expectedClock == 11999) freeze(12000, "-night");
                else freeze(24000, "", actions);
                return true;
            }
        }

        /** Follow the same map as Latte when a ruin is vetoed by a node, settlement or steep slope. */
        private boolean redirect() {
            BattlefieldMap map = BattlefieldMap.get(w);
            if (rejected >= 8 || !map.excluded(w, x, z)) return false;
            net.minecraft.util.ChunkCoordinates lead = map.nearest(w, x, z);
            c.check(
                "redirect-" + ++rejected,
                lead != null && (lead.posX != x || lead.posZ != z),
                "Rejected candidate " + x + "," + z + " was retired by the world generator. Survey " + surface());
            if (lead == null) return false;
            surveyed = rejected;
            x = lead.posX;
            z = lead.posZ;
            p.playerNetServerHandler.setPlayerLocation(x + .5, 168, z + 53.5, 180, 25);
            age = 0;
            return true;
        }

        private String surface() {
            java.util.Map<String, Integer> surface = new java.util.TreeMap<>();
            for (int dx = -47; dx <= 47; dx++) for (int dz = -47; dz <= 47; dz++) {
                int px = x + dx, pz = z + dz;
                int h = w.getChunkFromBlockCoords(px, pz)
                    .getTopFilledSegment() + 15;
                for (; h > 0; h--) {
                    net.minecraft.block.Block b = w.getBlock(px, h, pz);
                    if (b == net.minecraft.init.Blocks.air) continue;
                    String name = net.minecraft.block.Block.blockRegistry.getNameForObject(b);
                    surface.merge(name, 1, Integer::sum);
                    if (b.isOpaqueCube()) break;
                }
            }
            return surface.toString();
        }

        private boolean walkable(int dx, int dz, int height) {
            int px = x + dx, pz = z + dz;
            if (!net.minecraft.world.World.doesBlockHaveSolidTopSurface(w, px, ground - 1, pz)) return false;
            for (int dy = 0; dy < height; dy++) if (!w.isAirBlock(px, ground + dy, pz)) return false;
            return true;
        }

        /** Find an open spot beyond her seat. Do not flatten the terrain or cross the actor tracking boundary. */
        private void leaveHome() {
            if (!HOME) {
                // Keep the optional arena route inside the verified open courtyard.
                p.playerNetServerHandler.setPlayerLocation(x + .5, ground, z - 15.5, 0, 8);
                return;
            }
            int first = net.minecraft.util.MathHelper.floor_double(seatZ) - z + 37;
            for (int dz = first; dz < first + 10; dz++) {
                for (int dx = -6; dx <= 6; dx++) {
                    boolean clear = true;
                    for (int i = -3; clear && i <= 3; i++) {
                        for (int j = -3; clear && j <= 3; j++) clear = walkable(dx + i, dz + j, 4);
                    }
                    if (!clear) continue;
                    p.playerNetServerHandler.setPlayerLocation(x + dx + .5, ground, z + dz + .5, 180, 8);
                    return;
                }
            }
            throw new IllegalStateException("Missing open rescue site beyond the home visit");
        }

        private void clearRescueEffects() {
            for (Potion effect : new Potion[] { Potion.field_76434_w, Potion.regeneration, Potion.damageBoost,
                Potion.resistance, Potion.field_76444_x, Potion.fireResistance }) p.removePotionEffect(effect.id);
            p.setAbsorptionAmount(0);
            p.hurtResistantTime = 0;
        }

        private boolean active(Potion effect, int ticks) {
            PotionEffect applied = p.getActivePotionEffect(effect);
            return applied != null && applied.getAmplifier() == 4 && applied.getDuration() == ticks;
        }

        /** Resolve through the registered death handler before waiting for any client acknowledgement. */
        private void lethalFall(String name) {
            clearRescueEffects();
            if (!s.canRescue(s.now())) throw new AssertionError("Not eligible for " + name);
            p.setHealth(2);
            p.attackEntityFrom(DamageSource.fall, 400);
            int ward = 200 + g.guard / 5 + (s.bond.charm(LatteCharm.Kind.KNOT) ? 40 : 0);
            c.check(
                name + "-effects",
                p.isEntityAlive()
                    && Math.abs(p.getHealth() - p.getMaxHealth() * (s.bond.charm(LatteCharm.Kind.STAR) ? .5F : .3F))
                        < .001F
                    && s.bond.rescue - s.now() == 2400
                    && active(Potion.field_76434_w, 1200)
                    && active(Potion.regeneration, 1200)
                    && active(Potion.damageBoost, 1200)
                    && active(Potion.resistance, ward)
                    && !p.isPotionActive(Potion.fireResistance)
                    && !p.isPotionActive(Potion.field_76444_x),
                "Cooldown=" + (s.bond.rescue - s.now())
                    + ", HP="
                    + p.getHealth()
                    + ", effects="
                    + p.getActivePotionEffects());
            if (!p.isEntityAlive() || s.bond.rescue <= s.now()) throw new AssertionError("No rescue after fall");
        }

        private void verifyCourtClearance() {
            // Check the populated world, including spaces deliberately absent from the blueprint.
            int court = 0, spawns = 0, cross = 0, south = 0;
            for (int dx = -22; dx <= 22; dx++) for (int dz = -22; dz <= 22; dz++) {
                if (dx * dx + dz * dz <= 22 * 22 && walkable(dx, dz, 3)) court++;
            }
            for (int center : new int[] { -9, -4, 4, 9 }) {
                for (int dx = center - 1; dx <= center + 1; dx++) for (int dz = -9; dz <= -7; dz++) {
                    if (walkable(dx, dz, 3)) spawns++;
                }
            }
            for (int dx = -38; dx <= 38; dx++) for (int dz = -2; dz <= 2; dz++) {
                if (walkable(dx, dz, 2)) cross++;
            }
            for (int dx = -6; dx <= 6; dx++) for (int dz = 0; dz <= 39; dz++) {
                if (walkable(dx, dz, 2)) south++;
            }
            c.check("court-clearance", court == 1517, court + "/1517 clear columns in the radius-22 court");
            c.check(
                "court-spawns",
                spawns == 36,
                spawns + "/36 solid floors with three clear blocks at four spawn points");
            c.check(
                "court-crossing",
                cross == 77 * 5 && south == 13 * 40,
                cross + "/385 east-west cells and " + south + "/520 south cells with standing room");
        }

        private void verifyApproach(int marker) {
            int lanes = 0, steps = 0, contiguous = 0, longest = 0;
            for (int dx = -6; dx <= 6; dx++) {
                int before = lanes;
                int previous = marker + BattlefieldPlan.MIN;
                for (int dz = BattlefieldPlan.RADIUS + 1; dz <= BattlefieldPlan.SOUTH + 1; dz++) {
                    int px = x + dx, pz = z + dz;
                    int floor = w.getHeightValue(px, pz) - 1;
                    if (Math.abs(previous - floor) > 1 || !w.isAirBlock(px, floor + 1, pz)
                        || !w.isAirBlock(px, floor + 2, pz)) break;
                    net.minecraft.block.Block block = w.getBlock(px, floor, pz);
                    if (block != net.minecraft.init.Blocks.stone_brick_stairs) {
                        if (block.getMaterial()
                            .blocksMovement()) lanes++;
                        break;
                    }
                    if (w.getBlockMetadata(px, floor, pz) != 3) throw new IllegalStateException("Reversed approach");
                    steps++;
                    previous = floor;
                }
                contiguous = lanes > before ? contiguous + 1 : 0;
                longest = Math.max(longest, contiguous);
            }
            c.check(
                "south-approach",
                longest >= 2,
                lanes + " connected lanes, " + longest + " adjacent, " + steps + " terrain stairs");
        }

        private void stage() {
            // This seed locates an actual population candidate in the owned test world.
            // Never paste the structure from the test. That would mask failures of the generation hook.
            if (!BattlefieldBuilder.available()) throw new IllegalStateException("No native structure resource");
            if (!BattlefieldMap.loadedArea(w, x, z))
                throw new IllegalStateException("Unloaded court at " + x + "," + z);
            int marker = -1;
            for (int y = 1; y <= 255; y++) if (BattlefieldMap.isMarker(w, x, y, z)) marker = y;
            if (marker < 0) {
                net.minecraft.nbt.NBTTagCompound debug = new net.minecraft.nbt.NBTTagCompound();
                BattlefieldMap.get(w)
                    .writeToNBT(debug);
                debug.setString("Surface", surface());
                throw new IllegalStateException(
                    "No natural court at " + x + "," + z + " seed=" + w.getSeed() + " " + debug);
            }
            ground = marker - 1;
            int floor = marker + BattlefieldPlan.FLOOR;
            c.check(
                "flush-paw",
                floor == ground - 1 && w.getBlock(x, floor, z) == BlockRegistrar.battlefield
                    && w.getBlockMetadata(x, floor, z) == BattlefieldMarker.PAW_FLUSH
                    && w.isAirBlock(x, ground, z)
                    && w.isAirBlock(x, marker, z)
                    && w.isAirBlock(x, marker + 1, z),
                "The marker lies in the floor with three clear blocks above, without a center post");
            int count = 0;
            try (java.io.InputStream in = BattlefieldPlan.class.getResourceAsStream(BattlefieldPlan.RESOURCE)) {
                BattlefieldPlan plan = new BattlefieldPlan(in);
                byte[] a = plan.cells;
                for (int i = 0; i < a.length; i += 4) {
                    int px = x + a[i], py = marker + a[i + 1], pz = z + a[i + 2], id = a[i + 3];
                    net.minecraft.block.Block b = w.getBlock(px, py, pz);
                    if (!plan.names[id].equals(net.minecraft.block.Block.blockRegistry.getNameForObject(b))
                        || plan.meta[id] != w.getBlockMetadata(px, py, pz))
                        throw new IllegalStateException(
                            "Court mismatch at " + px
                                + ","
                                + py
                                + ","
                                + pz
                                + " expected "
                                + plan.names[id]
                                + "#"
                                + plan.meta[id]
                                + " found "
                                + b
                                + "#"
                                + w.getBlockMetadata(px, py, pz));
                    count++;
                }
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            c.check(
                "natural-court",
                count > 25000 && BattlefieldMap.isMarker(w, x, marker, z),
                "7 by 7 chunks, matched " + count + " native block states at " + x + "," + marker + "," + z);
            verifyCourtClearance();
            verifyApproach(marker);
            // An overlapping second stamp must fail before touching any cells.
            int repeat = new BattlefieldBuilder(w, x, z).build();
            c.check(
                "no-overwrite",
                repeat < 0 && BattlefieldMap.isMarker(w, x, marker, z),
                "A populated site was not replaced");
            landscape = true;
            p.playerNetServerHandler.setPlayerLocation(x + 40.5, ground + 52, z + 72.5, 154, 22);
            p.addPotionEffect(new PotionEffect(Potion.resistance.id, 1600, 3));
        }

        private void arrive() {
            boxX = x;
            boxY = ground;
            boxZ = z + 6;
            p.playerNetServerHandler.setPlayerLocation(x + .5, ground, z + 8.5, 180, 24);
            p.capabilities.allowFlying = false;
            p.capabilities.isFlying = false;
            p.sendPlayerAbilities();
            p.fallDistance = 0;
            if (!walkable(0, 6, 2) || p.capabilities.isCreativeMode) throw new AssertionError("Unsafe placement");
            int starter = giftSlot(p, "starter");
            int box = giftSlot(p, "box");
            int bag = giftSlot(p, "cat_snack");
            if (starter < 0 || box < 0 || bag < 0) throw new AssertionError("Missing host login gifts");
            // Check the canonical integrated player, not a second player's UUID.dat or a synthetic kit.
            File file = new File(
                w.getSaveHandler()
                    .getWorldDirectory(),
                "level.dat");
            NBTTagCompound saved;
            try (var input = new java.io.FileInputStream(file)) {
                saved = CompressedStreamTools.readCompressed(input)
                    .getCompoundTag("Data")
                    .getCompoundTag("Player");
            } catch (java.io.IOException e) {
                throw new AssertionError("Cannot read the integrated host's first-login receipt", e);
            }
            NBTTagCompound receipts = saved.getCompoundTag("ForgeData")
                .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
                .getCompoundTag("gtit_gift_receipts");
            var inventory = saved.getTagList("Inventory", 10);
            for (int slot : new int[] { starter, box, bag }) {
                ItemStack stack = p.inventory.mainInventory[slot];
                boolean present = false;
                for (int i = 0; i < inventory.tagCount(); i++) {
                    var entry = inventory.getCompoundTagAt(i);
                    if (entry.getByte("Slot") == slot)
                        present = ItemStack.areItemStacksEqual(stack, ItemStack.loadItemStackFromNBT(entry));
                }
                if (!present) throw new AssertionError("Missing saved gift in slot " + slot);
                if (slot == box) continue;
                String token = stack.getTagCompound()
                    .getString(GiftService.TAG_TOKEN);
                String id = stack.getTagCompound()
                    .getString(GiftService.TAG_ID);
                if (!receipts.getBoolean(token + ":issued") || receipts.getBoolean(token + ":opened")
                    || GiftService.INSTANCE.status(p, id) != GiftService.Status.ISSUED)
                    throw new AssertionError("Missing issuance for " + id);
            }
            c.check(
                "first-gifts-issued",
                true,
                "Integrated host inventory and level.dat agree on one starter, plain box and sealed snack bag");
        }

        private void adopt() {
            s = LatteService.active(p);
            if (s == null) throw new IllegalStateException("No session");
            g = s.growth;
            c.check(
                "adoption-location",
                s.body != null && s.body.pose() == LattePose.EMERGE
                    && s.body.getDistanceSq(boxX + .5, boxY, boxZ + .5) < .01,
                "Kitten emerged on the actual opened box cell");
            c.check(
                "adoption",
                g.form() == Form.KITTEN && g.bond == 50
                    && s.body != null
                    && s.ticketed()
                    && w.getBlock(boxX, boxY, boxZ) != BlockRegistrar.latteBox,
                "Bound to the integrated player");
        }

        private String give(ItemStack stack) {
            return "slot_" + store(stack);
        }

        private int store(ItemStack stack) {
            return storeExact(c.mark(stack));
        }

        private boolean cursor(int source, net.minecraft.item.Item item, int count) {
            ItemStack held = p.inventory.getItemStack();
            return held != null && held.getItem() == item
                && held.stackSize == count
                && p.inventory.getStackInSlot(source) == null
                && p.openContainer == p.inventoryContainer;
        }

        private boolean returned(int source, net.minecraft.item.Item item, int count) {
            ItemStack slot = p.inventory.getStackInSlot(source);
            return slot != null && slot.getItem() == item && slot.stackSize == count;
        }

        private int spareSlot() {
            for (int i = 9; i < 36; i++) if (p.inventory.getStackInSlot(i) == null) return i;
            for (int i = 0; i < 9; i++) if (p.inventory.getStackInSlot(i) == null) return i;
            throw new AssertionError("An empty slot is needed for input-race testing");
        }

        private void balance(String id, int held, int eaten) {
            balance(id, held, eaten, 0);
        }

        private void balance(String id, int held, int eaten, int placed) {
            ItemStack hand = p.inventory.getItemStack();
            int applesHeld = hand == null ? 0 : hand.getItem() == Items.apple ? hand.stackSize : -1;
            int total = count(Items.apple) + applesHeld;
            c.check(
                "apple-" + id,
                applesHeld == held && total == initialApples - eaten
                    && (placed == 0 ? p.inventory.getStackInSlot(blank) == null : returned(blank, Items.apple, placed)),
                "Server cursor=" + applesHeld
                    + ", inventory + cursor="
                    + total
                    + ", start="
                    + initialApples
                    + ", spent="
                    + eaten);
        }

        private int storeExact(ItemStack stack) {
            for (int slot = 9; slot < 36; slot++) {
                if (p.inventory.getStackInSlot(slot) != null) continue;
                p.inventory.setInventorySlotContents(slot, stack);
                return slot;
            }
            throw new IllegalStateException("No space in the owned starter inventory");
        }

        private int count(net.minecraft.item.Item item) {
            int n = 0;
            for (ItemStack stack : p.inventory.mainInventory) {
                if (stack != null && stack.getItem() == item) n += stack.stackSize;
            }
            return n;
        }

        private String shiftExisting(net.minecraft.item.Item item) {
            for (int i = 0; i < p.inventory.mainInventory.length; i++) {
                ItemStack stack = p.inventory.getStackInSlot(i);
                if (stack != null && stack.getItem() == item && stack.stackSize > 0) return "shift:slot_" + i;
            }
            throw new IllegalStateException("Missing returned equipment: " + item);
        }

        private boolean bowReady(int wear, int remaining) {
            ItemStack bow = s.bond.pack.getStackInSlot(LattePack.RANGED);
            ItemStack ammo = s.bond.pack.getStackInSlot(LattePack.AMMO);
            return bow != null && bow.getItem() == Items.bow
                && bow.getItemDamage() == wear
                && ammo != null
                && ammo.getItem() == Items.arrow
                && ammo.stackSize == remaining
                && count(Items.arrow) == 0;
        }

        private void supper() {
            if (p.getHeldItem() != null) {
                int free = p.inventory.getFirstEmptyStack();
                if (free < 0) throw new IllegalStateException("No space to put away the starter item");
                p.inventory.setInventorySlotContents(free, p.getHeldItem());
                p.inventory.setInventorySlotContents(p.inventory.currentItem, null);
            }
            for (int i = 0; i < 3; i++) {
                if (s.bond.pack.getStackInSlot(LattePack.charmSlot(i)) != null)
                    throw new IllegalStateException("Expected three empty coffee charm slots");
            }
            beforeSupper = p.inventory.mainInventory.clone();
            c.onCleanup(this::clearSupper);
            // Offer a different food first. Neither the first edible stack nor the held slot should win.
            handSlot = p.inventory.currentItem;
            p.inventory.setInventorySlotContents(handSlot, c.mark(new ItemStack(Items.cooked_chicken, 3)));
            steakSlot = store(new ItemStack(Items.cooked_beef, 2));
            store(GTITItemList.LatteDried.get(3));
            store(GTITItemList.LatteFillet.get(2));
            // Brewing deliberately ignores marked ingredients. Only the disposable run's empty slots are used.
            can = storeExact(ItemList.ThermosCan_Empty.get(1));
            water = storeExact(new ItemStack(Items.potionitem));
            beans = storeExact(GTITItemList.LatteRoast.get(1));
            cream = storeExact(GTITItemList.LatteCream.get(1));
            sugar = storeExact(new ItemStack(Items.sugar));
            s.bond.pack.set(LattePack.charmSlot(0), c.mark(GTITItemList.LatteBrewer.get(1)));
            s.bond.pack.set(LattePack.charmSlot(1), c.mark(GTITItemList.LatteGrinder.get(1)));
            s.bond.pack.set(LattePack.charmSlot(2), c.mark(GTITItemList.LatteFrother.get(1)));
            supperInventory = new ItemStack[p.inventory.mainInventory.length];
            for (int i = 0; i < supperInventory.length; i++)
                supperInventory[i] = ItemStack.copyItemStack(p.inventory.getStackInSlot(i));
            p.inventory.markDirty();
            p.openContainer.detectAndSendChanges();
            g.progress = 70 * 60 * 4;
            s.bond.changed();
            s.send(Cue.SYNC);
        }

        private void clearSupper() {
            if (beforeSupper == null) return;
            System.arraycopy(beforeSupper, 0, p.inventory.mainInventory, 0, beforeSupper.length);
            for (int i = 0; i < 3; i++) s.bond.pack.set(LattePack.charmSlot(i), null);
            beforeSupper = null;
            p.inventory.markDirty();
            p.openContainer.detectAndSendChanges();
        }

        private boolean mealInventory(int spent) {
            if (p.inventory.currentItem != handSlot || p.inventory.getItemStack() != null
                || steakSlot < 9
                || steakSlot >= 36) return false;
            for (int i = 0; i < supperInventory.length; i++) {
                ItemStack expected = supperInventory[i];
                if (i == steakSlot) {
                    expected = expected.copy();
                    expected.stackSize -= spent;
                }
                if (!ItemStack.areItemStacksEqual(expected, p.inventory.getStackInSlot(i))) return false;
            }
            return true;
        }

        private void supplies() {
            star = give(GTITItemList.LatteStar.get(1));
            helmet = give(new ItemStack(Items.iron_helmet));
            bag = give(new ItemStack(LatteSupply.item(Kind.PACK)));
            large = give(new ItemStack(LatteSupply.item(Kind.FRAME)));
            apples = give(new ItemStack(Items.apple, 8));
            give(new ItemStack(LatteSupply.item(Kind.COOKIE), 3));
            give(new ItemStack(LatteSupply.item(Kind.SENTINEL)));
            give(new ItemStack(LatteSupply.item(Kind.TREAT)));
            List<String> input = new ArrayList<>(
                Arrays.asList(
                    "shift:" + give(new ItemStack(Items.iron_boots)),
                    "shift:" + give(new ItemStack(Items.iron_leggings)),
                    "shift:" + give(new ItemStack(Items.iron_chestplate)),
                    "shift:" + give(new ItemStack(Items.iron_sword)),
                    "shift:" + give(new ItemStack(Items.bow)),
                    "shift:" + give(new ItemStack(Items.arrow, 24))));
            for (GTITItemList item : LatteCharmProbe.EXTRAS) input.add("shift:" + give(item.get(1)));
            equip = input.toArray(new String[0]);
            p.inventory.markDirty();
            p.openContainer.detectAndSendChanges();
        }

        private boolean extrasReturned() {
            for (GTITItemList item : LatteCharmProbe.EXTRAS) {
                if (count(item.getItem()) != 1) return false;
            }
            return occupied(LattePack.CARGO_END, LattePack.SIZE, false) && s.bond.charm(LatteCharm.Kind.STAR);
        }

        private boolean occupied(int start, int end, boolean expected) {
            for (int slot = start; slot < end; slot++) {
                if ((s.bond.pack.getStackInSlot(slot) != null) != expected) return false;
            }
            return true;
        }

        private LatteActor opponent() {
            for (Object o : w.getEntitiesWithinAABB(LatteActor.class, p.boundingBox.expand(25, 10, 25))) {
                if (o instanceof LatteActor a && a.style() == LatteActor.TABBY && a.session == s && !a.isDead) return a;
            }
            return null;
        }

        private boolean sameProgress() {
            return g.bond == duelBond && g.experience == duelXp && g.memories == duelMemories;
        }

        /** Damage enters through the live actor. The ledger records only hits accepted in this encounter. */
        private void strike() {
            int before = g.health;
            int raw = strikes < 2 ? 40 : 120;
            if (!boss.attackEntityFrom(DamageSource.causePlayerDamage(p), raw))
                throw new AssertionError("Owner strike rejected at " + s.now() + ", hp=" + before);
            int delta = before - g.health;
            lastStrike = s.now();
            if (strikes == 0) {
                c.check(
                    "interrupt",
                    boss.pose() == LattePose.STAGGER && delta == raw && s.battle.remaining() == 26,
                    "First hit while chewing dealt " + delta
                        + " and interrupted for "
                        + s.battle.remaining()
                        + " ticks");
                capture("stagger");
            } else if (strikes == 1) {
                c.check(
                    "stagger-bonus",
                    boss.pose() == LattePose.STAGGER && delta == 60,
                    "Follow-up 40 became " + delta + " on an already staggered opponent");
            } else if (strikes == 2) {
                c.check("duet-cap", delta == 120, "Maximum damage per hit " + delta);
            }
            strikes++;
        }

        /** No generated pond or terrain edits. A dry seed still gets the four live dedicated-server casts. */
        private boolean finishOnShore() {
            lake = new LatteLakeProbe(c, s, this::capture);
            boolean bank = lake.shore(x, z);
            c.metric("naturalBank", bank ? 1 : 0);
            if (LAKE && !bank) throw new AssertionError("No natural shoreline on the test lake preset");
            return !bank;
        }

        /** Accelerate only elapsed training time. Selection and all item payments still go through the book. */
        private void progress(int xp, int stats) {
            g.experience = xp;
            g.power = g.guard = g.agility = stats;
            s.bond.changed();
            s.send(Cue.SYNC);
        }

        @Override
        public boolean tick() {
            if (p.worldObj != w || !p.isEntityAlive()) throw new IllegalStateException("Owner lost");
            // The server's two observations do not wait for client screenshot or file I/O acknowledgements.
            if (servedAt != 0 && !fed) checkMeal();
            if (!frame.isEmpty()) {
                if ("book-brew".equals(frame)) paceMeal();
                sampleMeal(frame);
                if (!frame.equals(captured)) return false;
                c.check("frame-" + frame, true, "Observed client frame in the matching playthrough");
                if (cycle != null && cycle.advance()) return false;
                frame = "";
            }
            if (lake != null) return lake.tick();
            age++;
            switch (step) {
                case -8 -> {
                    // The biome provider chooses the player's spawn separately from the structure's region.
                    p.capabilities.allowFlying = true;
                    p.capabilities.isFlying = true;
                    p.sendPlayerAbilities();
                    p.playerNetServerHandler.setPlayerLocation(x + .5, 168, z + 53.5, 180, 25);
                    next();
                }
                case -7 -> {
                    // RWG can finish population in the same tick as this probe, before the queued survey.
                    if (age >= 125 || age >= 10 && BattlefieldMap.loadedArea(w, x, z)
                        && BattlefieldMap.get(w)
                            .recordedHeight(x, z) != 0) {
                        if (BattlefieldMap.loadedArea(w, x, z) && redirect()) return false;
                        stage();
                        next();
                    }
                }
                case -6 -> {
                    if (age >= 65) shoot("court");
                }
                case -5 -> {
                    p.playerNetServerHandler.setPlayerLocation(x + .5, ground + 1, z + 24.5, 180, -24);
                    next();
                }
                case -4 -> {
                    if (age >= 21) shoot("terrace");
                }
                case -3 -> {
                    p.playerNetServerHandler.setPlayerLocation(x - 37.5, ground + 34, z - 62.5, -36, 6);
                    next();
                }
                case -2 -> {
                    if (age >= 25) shoot("stairs");
                }
                case -1 -> {
                    p.playerNetServerHandler.setPlayerLocation(x + .5, ground, z + 5.5, 180, 10);
                    next();
                }
                case 0 -> {
                    if (age >= 12) {
                        arrive();
                        shoot("first-gifts", "select-box", "inv:leave", "place-box");
                    }
                }
                case 1 -> {
                    // Opening the real inventory can post an achievement. Allow normal chat fade before adoption.
                    if (age >= (HOME ? 235 : 12)) {
                        boolean placed = w.getBlock(boxX, boxY, boxZ) == BlockRegistrar.latteBox
                            && giftSlot(p, "box") == -1
                            && p.getHeldItem() == null
                            && giftSlot(p, "starter") >= 0
                            && giftSlot(p, "cat_snack") >= 0;
                        c.check(
                            "first-gifts-placed",
                            placed,
                            "Server consumed only the received box at the requested cell");
                        if (!placed) throw new AssertionError("Server rejected placement or altered another gift");
                        shoot("box", "box");
                    }
                }
                case 2 -> {
                    if (LatteService.active(p) != null) {
                        adopt();
                        shoot("emerge");
                    }
                }
                case 3 -> {
                    if (welcome == 0) {
                        if (s.body.pose() == LattePose.EMERGE) break;
                        if (s.body.pose() != LattePose.HELLO)
                            throw new AssertionError("Greeting ended before reaching the client");
                        welcome++;
                        capture("welcome");
                        break;
                    }
                    if (welcome == 1 && HOME) {
                        if (age < 14) break;
                        sampleSlot = store(new ItemStack(Items.stick, 2));
                        p.inventory.markDirty();
                        p.openContainer.detectAndSendChanges();
                        welcome++;
                        capture("kitten-hud", "inv:kitten");
                        break;
                    }
                    if (welcome == 2) {
                        if (age < 5) break;
                        welcome++;
                        capture("inv-kitten", "inv:craft:" + sampleSlot, "inv:leave");
                        break;
                    }
                    if (welcome == 3) {
                        if (age < 7) break;
                        if (!returned(sampleSlot, Items.stick, 2) || !LatteHandbook.ready(p))
                            throw new AssertionError("Grid probe failed to return both sticks to the server inventory");
                        c.check(
                            "kitten-grid",
                            true,
                            "Shortcut respected the occupied 2x2 grid; the original stack returned");
                        p.inventory.setInventorySlotContents(sampleSlot, null);
                        p.openContainer.detectAndSendChanges();
                        welcome++;
                    }
                    if (snack == 0) {
                        if (age < 28 || s.poseRemaining() > 0) break;
                        snack = 1;
                        capture("kitten");
                        break;
                    }
                    if (snack == 1) {
                        c.check("kitten-full", s.bond.hunger.level() == 20, "A newly adopted kitten starts full");
                        LatteHungerProbe.level(s.bond.hunger, 14);
                        ItemStack food = c.mark(GTITItemList.LatteDried.get(1));
                        if (s.bond.pack.insert(LattePack.OFFHAND, food, false) != null)
                            throw new IllegalStateException("Could not place the kitten's snack");
                        snack = 2;
                    }
                    if (snack == 2) {
                        if (s.body.pose() != LattePose.EAT) break;
                        snackAt = s.now();
                        p.playerNetServerHandler.setPlayerLocation(s.body.posX, ground, s.body.posZ + 1.16, 180, 36);
                        LatteSession.face(s.body, p);
                        snack = 3;
                    }
                    if (s.now() - snackAt < 11) break;
                    c.check(
                        "kitten-snack",
                        s.body.pose() == LattePose.EAT && LatteCafe.kind(s.body.serving()) == LatteCafe.Kind.DRIED
                            && s.bond.hunger.level() == 18
                            && s.bond.pack.getStackInSlot(LattePack.OFFHAND) == null
                            && s.bond.meal == 0
                            && g.care == 0
                            && g.bond == 50
                            && g.memories == 0
                            && g.experience == 0,
                        "A real offhand snack feeds the kitten without a player meal or memory");
                    shoot("snack", "open", "tab-0");
                }
                case 4 -> {
                    if (s.body.pose() == LattePose.EAT) break;
                    if (snack == 3) {
                        p.playerNetServerHandler.setPlayerLocation(x + .5, ground, z + 8.5, 180, 8);
                        snack = 4;
                    }
                    if (conversation(Form.KITTEN) && age >= 30) shoot("book", HOME ? "pet:latte-talk" : "PET");
                }
                case 5 -> {
                    if (s.bond.affection <= 0) break;
                    c.check(
                        "pet-packet",
                        g.experience == 0 && g.care == LatteGrowth.PET,
                        "Petting records a moment without farming XP");
                    supper();
                    next();
                }
                case 6 -> {
                    // The driver waits four more client ticks for the screen to repaint before taking a frame.
                    if (age < 14) break;
                    c.check(
                        "one-moment",
                        g.minutes() == 70 && g.memories == 0 && g.experience == 0,
                        "Time alone with a single moment grants no progress");
                    shoot("book-pat", "feed");
                }
                case 7 -> {
                    if (tray < 3 && age < 8) break;
                    if (tray == 0) {
                        c.check(
                            "meal-preview",
                            mealInventory(0) && s.bond.meal == 0
                                && g.minutes() == 70
                                && g.care == LatteGrowth.PET
                                && g.memories == 0
                                && g.album.size() == 0
                                && g.experience == 0
                                && g.bond == 50,
                            "Opening the snack tray left the inventory, cooldown and first memory untouched");
                        tray++;
                        capture("book-meal", "feed", "feed", "tray-1");
                        break;
                    }
                    if (tray == 1) {
                        tray++;
                        capture("book-snacks", "tray-2");
                        break;
                    }
                    if (tray == 2) {
                        c.check(
                            "meal-tabs",
                            mealInventory(0) && s.bond.meal == 0
                                && g.memories == 0
                                && LatteCoffee.SWEET_LATTE.preview(p, s.bond.pack) == LatteCoffee.Result.READY,
                            "Browsing food, snacks and coffee did not use ingredients or award care");
                        tray++;
                        capture("book-coffee", "coffee-3");
                        break;
                    }
                    if (tray == 3) {
                        if (!ItemStack.areItemStacksEqual(
                            p.inventory.getStackInSlot(can),
                            ItemList.ThermosCan_Sweet_Latte.get(1))) break;
                        if (brewedAt == 0) brewedAt = s.now();
                        if (s.now() - brewedAt < 14) break;
                        supperInventory[can] = ItemList.ThermosCan_Sweet_Latte.get(1);
                        supperInventory[water] = new ItemStack(Items.glass_bottle);
                        supperInventory[beans] = supperInventory[cream] = supperInventory[sugar] = null;
                        c.check(
                            "coffee-choice",
                            mealInventory(0) && s.bond.meal == 0
                                && g.memories == 0
                                && g.bond == 50
                                && g.care == LatteGrowth.PET
                                && s.body.pose() == LattePose.SERVE,
                            "A real sweet latte uses beans, cream, sugar and water exactly once, returning the bottle");
                        tray++;
                        capture("book-brew", "feed", "dish-1");
                        break;
                    }
                    if (s.bond.meal <= 0) break;
                    if (servedAt == 0) {
                        servedAt = s.now();
                        capture("book-feed");
                        break;
                    }
                    if (s.now() - servedAt < 34) break;
                    boolean paid = mealInventory(1) && s.bond.meal > s.now();
                    c.check(
                        "meal-choice",
                        paid,
                        "Only one steak spent from slot " + steakSlot + ", with the hand and chicken unchanged");
                    c.check(
                        "first-memory",
                        g.minutes() == 10 && g.care == 0
                            && g.memories == 1
                            && g.lastMemory == (LatteGrowth.PET | LatteGrowth.MEAL)
                            && g.bond == 51
                            && g.experience == 5
                            && g.power == 2
                            && g.guard == 2
                            && g.agility == 2,
                        "A meal and a pat used one hour, carrying ten minutes forward");
                    clearSupper();
                    shoot("book-memory", "album");
                }
                case 8 -> {
                    if (age < 7) break;
                    c.check(
                        "album-origin",
                        g.album.size() == 1 && g.album.number(0) == 1 && g.album.form(0) == Form.KITTEN,
                        "First real interaction pair wrote one page");
                    shoot("book-album", "album-back", "tab-2");
                }
                case 9 -> {
                    if (age < 7) break;
                    c.check(
                        "looks-locked",
                        g.unlocked == LatteGrowth.bit(Form.KITTEN) && g.pinned < 0,
                        "The kitten has no other unlocked appearance");
                    shoot("book-locked", "tab-5");
                }
                case 10 -> {
                    if (age < 7) break;
                    c.check(
                        "pack-empty",
                        occupied(0, LattePack.SIZE, false) && !s.bond.pickup,
                        "All equipment and cargo slots are empty before the first transfer");
                    shoot("book-empty", "pickup");
                }
                case 11 -> {
                    if (age == 1) supplies();
                    if (age < 8) break;
                    c.check("pack-pickup", s.bond.pickup, "Pickup was enabled from the equipment page");
                    shoot("book-supplies", "pickup", "shift:" + star, "shift:" + helmet, "shift:" + bag);
                }
                case 12 -> {
                    if (age < 8) break;
                    c.check(
                        "pack-shift",
                        s.bond.pack.capacity() == 18 && s.bond.pack.getStackInSlot(LattePack.CHARM) != null
                            && s.bond.pack.getStackInSlot(LattePack.HEAD) != null
                            && count(Items.iron_helmet) == 0
                            && !s.bond.pickup,
                        "Real Shift clicks equipped charm, helmet and satchel");
                    shoot("book-pack", equip);
                }
                case 13 -> {
                    if (age < 8) break;
                    c.check(
                        "pack-equipped",
                        occupied(0, LattePack.CARGO, true) && occupied(LattePack.CARGO, LattePack.CARGO_END, false)
                            && LatteCharmProbe.full(s.bond)
                            && s.bond.pack.getStackInSlot(LattePack.AMMO).stackSize == 24
                            && count(Items.arrow) == 0,
                        "All seventeen equipment slots filled by real transfers, including eight charms and a shield");
                    shoot("book-gear", "left:" + apples, "carry-tab-1");
                }
                case 14 -> {
                    if (age < 7) break;
                    ItemStack cursor = p.inventory.getItemStack();
                    c.check(
                        "pack-tab-guard",
                        p.openContainer instanceof LatteContainer && cursor != null
                            && cursor.getItem() == Items.apple
                            && cursor.stackSize == 8
                            && count(Items.apple) == 0,
                        "Growth tab kept the equipment page open and left all eight apples on the cursor");
                    shoot(
                        "book-carry",
                        "right:latte-cargo-9",
                        "left:" + apples,
                        "left:" + large,
                        "left:latte-gear-8",
                        "left:" + large);
                }
                case 15 -> {
                    if (age < 8) break;
                    ItemStack food = s.bond.pack.getStackInSlot(LattePack.CARGO + 9);
                    c.check(
                        "pack-expand",
                        s.bond.pack.capacity() == 27 && food != null
                            && food.getItem() == Items.apple
                            && food.stackSize == 1
                            && count(Items.apple) == 7
                            && count(LatteSupply.item(Kind.PACK)) == 1
                            && p.inventory.getItemStack() == null,
                        "Direct upgrade while the second row is occupied");
                    // Restore the original combat loadout so the exhibition gear cannot alter the scripted duel.
                    List<String> restore = new ArrayList<>(
                        Arrays.asList(
                            "left:latte-gear-8",
                            "shift:latte-cargo-9",
                            "shift:latte-gear-1",
                            "shift:latte-gear-2",
                            "shift:latte-gear-3",
                            "shift:latte-gear-5",
                            "shift:latte-gear-6",
                            "shift:latte-gear-7"));
                    for (int i = 1; i < LattePack.CHARM_COUNT; i++)
                        restore.add("shift:latte-gear-" + LattePack.charmSlot(i));
                    restore.add("shift:latte-gear-" + LattePack.OFFHAND);
                    shoot("book-frame", restore.toArray(new String[0]));
                }
                case 16 -> {
                    if (age < 8) break;
                    c.check(
                        "pack-return",
                        s.bond.pack.capacity() == 27 && s.bond.pack.getStackInSlot(LattePack.CARGO + 9) == null
                            && p.inventory.getItemStack() == null
                            && occupied(LattePack.BOOTS, LattePack.HEAD, false)
                            && occupied(LattePack.MELEE, LattePack.BAG, false)
                            && extrasReturned()
                            && count(Items.arrow) == 24
                            && count(Items.apple) == 8,
                        "Rejected unsafe bag removal. Returned the stack to the player without loss");
                    progress(100, 30);
                    shoot("book-ready", "tab-1", "TRAIN_GUARD");
                }
                case 17 -> {
                    if (age >= 8 && g.focus == 2) {
                        c.check(
                            "focus",
                            g.guard == 30 && p.inventory.getItemStack() == null,
                            "With an empty cursor the growth page opened and selecting a focus added no instant points");
                        priorBond = g.bond;
                        shoot("book-growth", "change", "close");
                    }
                }
                case 18 -> {
                    if (age < 15 || g.form() != Form.COMPANION) break;
                    c.check(
                        "grow",
                        g.bond == priorBond && g.experience == 0 && count(LatteSupply.item(Kind.COOKIE)) == 2,
                        "Grew once at partial bond, spent one biscuit");
                    if (!HOME) progress(100, 55);
                    shoot("companion", "open", "tab-0");
                }
                case 19 -> {
                    if (HOME) {
                        if (conversation(Form.COMPANION, "tab-2", "style-0", "pin") && age >= 6) {
                            step = 24;
                            age = 0;
                        }
                        break;
                    }
                    if (conversation(Form.COMPANION, "tab-1", "SOLDIER") && age >= 6)
                        shoot("book-soldier", "change", "close");
                }
                case 20 -> {
                    if (age < 15 || g.form() != Form.SOLDIER) break;
                    c.check(
                        "soldier",
                        g.bond == priorBond && g.experience == 0
                            && count(LatteSupply.item(Kind.COOKIE)) == 1
                            && count(LatteSupply.item(Kind.SENTINEL)) == 0,
                        "Tier three spent one biscuit and the Sentinel Badge without changing bond");
                    shoot("soldier", "open", "tab-0");
                }
                case 21 -> {
                    if (conversation(Form.SOLDIER, "tab-1", "companion") && age >= 6) shoot("book-companion", "change");
                }
                case 22 -> {
                    if (age < 8 || g.form() != Form.COMPANION) break;
                    c.check(
                        "revisit-companion",
                        g.unlocked(Form.SOLDIER) && g.unlocked(Form.COMPANION)
                            && g.unlocked(Form.KITTEN)
                            && count(LatteSupply.item(Kind.COOKIE)) == 1,
                        "All three earned appearances stay available on returning to the middle stage");
                    shoot("book-paths", "SOLDIER", "change");
                }
                case 23 -> {
                    if (age < 8 || g.form() != Form.SOLDIER) break;
                    c.check(
                        "path-return",
                        g.experience == 0 && g.bond == priorBond
                            && count(LatteSupply.item(Kind.COOKIE)) == 1
                            && count(LatteSupply.item(Kind.SENTINEL)) == 0,
                        "Returning to the final stage does not charge a second time");
                    shoot("book-tree", "tab-2", "style-0", "pin");
                }
                case 24 -> {
                    if (age < 8) break;
                    c.check(
                        "skin-confirm",
                        g.form() == advanced && g.appearance() == advanced
                            && g.pinned < 0
                            && count(LatteSupply.item(Kind.TREAT)) == 1,
                        "Opening the appearance confirmation spent no treat and did not apply the preview");
                    shoot("book-confirm", "cancel-pin");
                }
                case 25 -> {
                    if (age < 7) break;
                    c.check(
                        "skin-cancel",
                        g.pinned < 0 && g.appearance() == advanced && count(LatteSupply.item(Kind.TREAT)) == 1,
                        "Cancelling returned to the preview without spending a treat");
                    shoot("book-preview", "pin", "confirm-pin");
                }
                case 26 -> {
                    if (age < 7 || g.pinned != Form.KITTEN.ordinal()) break;
                    c.check(
                        "skin-lock",
                        g.form() == advanced && g.appearance() == Form.KITTEN
                            && count(LatteSupply.item(Kind.TREAT)) == 0,
                        "Treat changed the appearance only");
                    // Time and the walk are fixtures. The pet, the preview pin and the page buttons are real inputs.
                    s.bond.affection = 0;
                    g.progress = LatteGrowth.HEART_UNITS;
                    s.remember(LatteGrowth.JOURNEY);
                    shoot("book-looks", "tab-0", "PET");
                }
                case 27 -> {
                    if (age < 10) break;
                    c.check(
                        "album-trained",
                        g.album.size() == 2 && g.album.form(1) == advanced
                            && g.album.focus(1) == 2
                            && g.album.form(0) == Form.KITTEN
                            && g.appearance() == Form.KITTEN
                            && g.bond == priorBond + 1
                            && g.experience == (HOME ? 5 : 0),
                        "Second memory while pinned to kitten, active=" + g.form()
                            + " trained="
                            + g.trained()
                            + " experience="
                            + g.experience
                            + " bond="
                            + g.bond
                            + " previous="
                            + priorBond
                            + " album="
                            + g.album.size());
                    shoot("book-recent", "album");
                }
                case 28 -> {
                    if (age >= 7) shoot("book-walk", "album-prev");
                }
                case 29 -> {
                    if (age >= 7) shoot("book-first", "album-next", "album-back", "tab-2", "unpin", "tab-4");
                }
                case 30 -> {
                    if (age < 7 || g.pinned >= 0) break;
                    c.check("skin-release", g.appearance() == g.form(), "Cleared the pin for free");
                    shoot("book-settings", "cursor");
                    step = 110;
                }
                case 110 -> shoot("book-cursor-display", "cursor-toy-3");
                // Select out of order, replay the yarn with shaders off, then verify the normal path again.
                case 111 -> shoot("book-cursor-toy-3", "cursor-toy-1");
                case 112 -> shoot("book-cursor-toy-1", "cursor-toy-5");
                case 113 -> shoot("book-cursor-toy-5", "cursor-toy-5");
                case 114 -> shoot("book-cursor-toy-5-repeat", "cursor-toy-2");
                case 115 -> shoot("book-cursor-toy-2", "cursor-toy-4");
                case 116 -> shoot("book-cursor-toy-4", "cursor-toy-0");
                case 117 -> shoot("book-cursor-toy-0");
                // The driver taps the actual preview button on the rendered page, so server latency and
                // framebuffer writes do not consume the short contact window.
                case 118 -> shoot("book-cursor-keytap");
                case 119 -> shoot("book-cursor-mouse", "cursor-enabled");
                case 120 -> shoot("book-cursor-off", "cursor-enabled", "cursor-looks", "cursor-shape-1");
                case 121 -> shoot("book-cursor-kitten");
                case 122 -> shoot("book-cursor-kitten-hit", "cursor-shape-2");
                case 123 -> shoot("book-cursor-regular");
                case 124 -> shoot("book-cursor-regular-hit", "cursor-shape-3");
                case 125 -> shoot("book-cursor-looks");
                case 126 -> shoot("book-cursor-soldier-hit", "cursor-shape-4");
                case 127 -> shoot("book-cursor-block-plain", "cursor-ribbon");
                case 128 -> shoot("book-cursor-block");
                case 129 -> shoot("book-cursor-block-hit", "cursor-ribbon", "cursor-shape-0", "cursor-actions");
                case 130 -> shoot("book-cursor-actions");
                case 131 -> shoot("book-cursor-try-scroll");
                case 132 -> shoot("book-cursor-try-nuzzle");
                case 133 -> shoot("book-cursor-try-chest", "cursor-keys");
                case 134 -> shoot("book-cursor-keys", "cursor-clear-keys");
                // Sample every modeled cap through its own control, outside the ordinary mounted HUD.
                case 135 -> shoot("book-cursor-key-14-hit");
                case 136 -> shoot("book-cursor-key-28-hit");
                case 137 -> shoot("book-cursor-key-57-hit");
                case 138 -> shoot("book-cursor-key-42-hit");
                case 139 -> shoot("book-cursor-key-54-hit", "cursor-keys-fn");
                case 140 -> shoot("book-cursor-key-64-hit", "cursor-keys-pad");
                case 141 -> shoot("book-cursor-key-79-hit", "cursor-keys-extra");
                case 142 -> shoot("book-cursor-key-112-hit", "cursor-keys-main", "cursor-legends", "cursor-clear-keys");
                case 143 -> shoot(
                    "book-cursor-key-33-hit",
                    "cursor-legends",
                    "cursor-all-keys",
                    "cursor-reset-keys",
                    "cursor-key-17");
                case 144 -> {
                    shoot(
                        "book-cursor-bound",
                        "cursor-reset-keys",
                        "cursor-display",
                        "cursor-hud",
                        "cursor-back",
                        "voice",
                        "tab-0",
                        "chat");
                    step = 31;
                }
                case 31 -> {
                    if (!quiet) {
                        if (age < 11) break;
                        c.check(
                            "quiet-talk",
                            s.bond.voice == 2 && s.body.pose() == LattePose.TALK,
                            "The handbook retained a visible reaction with sounds switched off");
                        quiet = true;
                        nextTalk = s.now() + 100;
                        if (HOME) capture("book-muted", "tab-4", "voice", "close");
                        else capture("book-muted", "tab-4", "voice", "tab-3", "clue");
                        break;
                    }
                    if (age < 7 || !HOME && g.targetX == LatteGrowth.NO_CLUE) break;
                    c.check("quiet-restore", s.bond.voice == 0, "The voice switch was restored from the settings page");
                    if (HOME) {
                        next();
                        break;
                    }
                    c.check(
                        "real-nearest",
                        g.targetX == x && g.targetZ == z && s.atShelf(),
                        "The clue selected the existing anchor");
                    shoot("book-route", "close");
                }
                case 32 -> {
                    if (age >= 16) shoot("home-again", "open", "tab-0", "follow", "close");
                }
                case 33 -> {
                    if (s.bond.stay && age >= 55) shoot("stay");
                }
                case 34 -> {
                    LattePresenceProbe.hit(p, .35F);
                    next();
                }
                case 35 -> {
                    if (age < 6) break;
                    c.check(
                        "hurt-while-staying",
                        s.body.pose() == LattePose.WORRY_SEATED && s.bond.stay,
                        "A real non-lethal drop in health did not move the companion from her seat");
                    shoot("worry");
                }
                case 36 -> {
                    if (age == 1) {
                        seatX = s.bond.x;
                        seatY = s.bond.y;
                        seatZ = s.bond.z;
                        leaveHome();
                    }
                    if (age < 26) break;
                    double separation = Math.sqrt(p.getDistanceSqToEntity(s.body));
                    c.metric("rescueDistance", separation);
                    c.check(
                        "remote-seat",
                        s.bond.stay && !s.together() && s.ticketed() && separation > (HOME ? 36 : 12) && p.onGround,
                        "Physical distance from the seated companion before the fall: " + separation);
                    lethalFall("remote");
                    if (HOME) {
                        promisedReturn = s.bond.returnAt;
                        c.check(
                            "rescue-visit",
                            s.returning() && !s.bond.stay
                                && p.getHealth() > 0
                                && s.body.getDistanceSqToEntity(p) < 25
                                && promisedReturn > s.now(),
                            "The waiting companion came in person to prevent a lethal fall; owner HP=" + p.getHealth());
                    }
                    capture("rescue");
                    step = HOME ? 76 : 37;
                }
                case 37 -> {
                    if (age == 1) {
                        p.playerNetServerHandler.setPlayerLocation(x + .5, ground, z + 8.5, 180, 8);
                        s.request(Action.RECALL);
                    }
                    if (age < 16 || !s.canManage()) break;
                    // The driver executes inputs after the rescue. Reuse the gear
                    // returned by the earlier equipment test and let the client make both ordinary Shift clicks.
                    shoot(
                        "return-to-court",
                        "open",
                        "tab-5",
                        shiftExisting(Items.bow),
                        shiftExisting(Items.arrow),
                        "tab-3",
                        "DUET");
                }
                case 38 -> {
                    if (g.trial != Trial.DUET) break;
                    if (arrows == null) {
                        arrows = new DuelArrows(s);
                        MinecraftForge.EVENT_BUS.register(arrows);
                        c.onCleanup(arrows::close);
                    }
                    if (age < 12) break;
                    boss = opponent();
                    if (boss == null) break;
                    duelBond = g.bond;
                    duelXp = g.experience;
                    duelMemories = g.memories;
                    c.check(
                        "duet-opening",
                        boss.pose() == LattePose.YOWL && g.health == 600 && s.battle.remaining() > 0,
                        "The owner started a new round at " + g.health + " HP");
                    double distance = s.body.getDistanceSqToEntity(boss);
                    c.check(
                        "duet-bow-ready",
                        g.form() == Form.SOLDIER && bowReady(0, 24)
                            && g.health == LatteGrowth.TABBY_HP
                            && distance > 9
                            && distance <= 24 * 24
                            && s.body.canEntityBeSeen(boss),
                        "Soldier has the returned bow and 24 arrows with a clear opener, distanceSq=" + distance);
                    shoot("duet");
                }
                case 39 -> {
                    if (!hiss && boss.pose() == LattePose.HISS) {
                        hiss = true;
                        capture("hiss");
                        break;
                    }
                    if (!pounce && boss.pose() == LattePose.POUNCE) {
                        pounce = true;
                        capture("pounce");
                        break;
                    }
                    // Only the companion attacks before the chewing frame.
                    if (!firstVolley
                        && (g.health != LatteGrowth.TABBY_HP || !bowReady(0, 24) || boss.pose() == LattePose.CHEW)) {
                        firstVolley = true;
                        int loss = LatteGrowth.TABBY_HP - g.health;
                        c.check(
                            "duet-first-hit",
                            g.trial == Trial.DUET && g.form() == Form.SOLDIER
                                && loss == Math.round((9 + g.power / 6) * 1.25F),
                            "Observed first ranged hit of " + loss + " before the owner joined");
                        c.check(
                            "duet-first-cost",
                            bowReady(1, 23) && arrows.spawned == 0,
                            "Exactly one arrow and one durability spent without launching a world projectile");
                    }
                    if (boss.pose() == LattePose.CHEW) shoot("gum");
                }
                case 40 -> {
                    if (g.trial == Trial.NONE) {
                        arrows.close();
                        c.check(
                            "duet-isolated",
                            hiss && pounce && firstVolley && arrows.spawned == 0 && sameProgress(),
                            "No companion arrows entered the world during the fight");
                        c.check(
                            "duet-over",
                            g.form() == Form.SOLDIER && g.health == 0
                                && g.appearance() == Form.SOLDIER
                                && s.body.isEntityAlive()
                                && !s.bond.stay
                                && s.body.pose() == LattePose.WIN,
                            "After the voluntary fight she remains in her earned stage with the owner");
                        p.setHealth(p.getMaxHealth());
                        p.playerNetServerHandler.setPlayerLocation(x + .5, ground, z + 8.5, 180, 8);
                        s.appear(w, x + .5, ground, z + 5.5);
                        LatteSession.face(s.body, p);
                        shoot("together");
                        break;
                    }
                    if (g.trial == Trial.DUET && (strikes == 0 || s.now() - lastStrike >= 8)) strike();
                }
                case 41 -> {
                    if (age < 45 || s.poseRemaining() > 0 || !s.body.onGround) break;
                    shoot("after-fight", "open", "tab-0", "follow", "close");
                }
                case 42 -> {
                    if (age < 50 || !s.bond.stay || s.poseRemaining() > 0) break;
                    c.check(
                        "rest-after-fight",
                        s.body.pose() == LattePose.SEATED && p.openContainer == p.inventoryContainer,
                        "The owner could sit her down again after the encounter");
                    quietSince = s.now();
                    quietMemories = g.memories;
                    shoot("home-seat");
                }
                case 43 -> {
                    if (!napped) {
                        long paused = s.now() - quietSince;
                        if (paused > 1200) throw new AssertionError("Seated rest timed out: " + s.body.pose());
                        if (s.body.pose() != LattePose.NAP) break;
                        c.check(
                            "quiet-rest",
                            paused >= 830 && s.bond.stay
                                && s.together()
                                && p.openContainer == p.inventoryContainer
                                && g.memories == quietMemories,
                            "Quiet at the same seat for " + paused + " more ticks without earning an extra memory");
                        napped = true;
                        capture("nap");
                        break;
                    }
                    if (s.bond.stay && s.now() >= nextTalk && s.poseRemaining() == 0 && age >= 6) {
                        if (!s.bond.mounted || !s.bond.stay || p.openContainer != p.inventoryContainer)
                            throw new AssertionError("Expected an active portrait and closed book");
                        s.bond.affection = 0;
                        LatteHungerProbe.nextMeal(s);
                        sticks = store(new ItemStack(Items.stick, 2));
                        feathers = store(new ItemStack(Items.feather, 2));
                        fruit = store(new ItemStack(Items.apple, 5));
                        carrots = store(new ItemStack(Items.carrot, 2));
                        blank = spareSlot();
                        initialApples = count(Items.apple);
                        p.inventory.markDirty();
                        p.openContainer.detectAndSendChanges();
                        s.send(Cue.SYNC);
                        shoot("portrait-hud", "inv:line");
                    }
                }
                case 44 -> {
                    if (!chatLine) {
                        chatLine = true;
                        capture("portrait-chat", "inv:chat");
                    } else shoot("inv-chat", "inv:open");
                }
                case 45 -> shoot("inv-nei", "inv:hide");
                case 46 -> shoot("inv-idle", "inv:craft:" + sticks, "inv:left");
                case 47 -> {
                    if (age < 10) break;
                    c.check(
                        "inv-talk",
                        s.body.pose() == LattePose.TALK_SEATED && p.inventory.getItemStack() == null,
                        "Left click on the empty cursor reached the seated companion");
                    nextTalk = s.now() + 100;
                    shoot("inv-talk");
                }
                case 48 -> {
                    if (age >= 33) shoot("inv-rest", "inv:pet");
                }
                case 49 -> {
                    if (age < 9) break;
                    c.check(
                        "inv-pet",
                        s.body.pose() == LattePose.PET_SEATED && s.bond.affection > s.now(),
                        "Sneak and right click at close range petted the seated companion");
                    shoot("inv-pet", "inv:slot:" + sticks, "inv:left");
                }
                case 50 -> {
                    if (age < 6) break;
                    c.check(
                        "inv-keep-stick",
                        cursor(sticks, Items.stick, 2) && s.bond.meal == 0,
                        "An unrelated cursor stack was not dropped outside the container");
                    shoot("inv-stick", "inv:slot:" + sticks, "inv:slot:" + feathers);
                }
                case 51 -> {
                    if (age < 7 || s.now() < nextTalk) break;
                    c.check(
                        "inv-hold-feather",
                        returned(sticks, Items.stick, 2) && cursor(feathers, Items.feather, 2),
                        "Vanilla returned both sticks and moved two feathers to the cursor");
                    shoot("inv-feather", "inv:left");
                }
                case 52 -> {
                    if (age < 10) break;
                    c.check(
                        "inv-keep-feather",
                        s.body.pose() == LattePose.TEASE_SEATED && cursor(feathers, Items.feather, 2)
                            && s.bond.meal == 0,
                        "The held feathers caused a reaction without spending an item");
                    nextTalk = s.now() + 100;
                    shoot("inv-tease", "inv:slot:" + feathers, "inv:slot:" + fruit);
                }
                case 53 -> {
                    if (mixedPhase == 0) {
                        if (age < 30 || s.poseRemaining() > 0) break;
                        balance("mixed-start", 5, 0);
                        mixedPhase++;
                        capture("inv-mixed", "inv:mixed:" + blank);
                        break;
                    }
                    if (age < 10) break;
                    if (mixedPhase == 1) {
                        balance("mixed-release", 4, 0, 1);
                        c.check(
                            "inv-right-slot",
                            returned(blank, Items.apple, 1) && cursor(fruit, Items.apple, 4) && s.bond.meal == 0,
                            "A portrait left-click during a right split still left 1 in the slot and 4 on the cursor");
                        mixedPhase++;
                        capture("inv-right-slot", "inv:slot:" + blank, "inv:slot:" + blank);
                        break;
                    }
                    c.check(
                        "inv-apple-before",
                        returned(feathers, Items.feather, 2) && cursor(fruit, Items.apple, 5)
                            && p.inventory.getStackInSlot(blank) == null
                            && s.bond.meal == 0,
                        "Real player inventory supplied five apples");
                    balance("start", 5, 0);
                    shoot("inv-apple", "inv:race:" + blank + ":" + carrots, "inv:left");
                }
                case 54 -> {
                    if (age < 7) break;
                    appleCooldown = s.bond.meal;
                    c.check(
                        "inv-apple-once",
                        s.body.pose() == LattePose.EAT_SEATED && cursor(fruit, Items.apple, 4)
                            && appleCooldown > s.now(),
                        "Repeated clicks spent only one apple on the server");
                    c.check(
                        "inv-controller-shield",
                        returned(carrots, Items.carrot, 2),
                        "A raw controller call before the reply left both carrots in the occupied slot");
                    balance("no-prediction", 4, 1);
                    shoot("inv-fed", "inv:ack:" + carrots, "inv:caption", "inv:distribute:" + fruit + ":" + blank);
                }
                case 55 -> {
                    if (!distributed) {
                        if (age < 12) break;
                        c.check(
                            "inv-vanilla-split",
                            p.inventory.getItemStack() == null && returned(fruit, Items.apple, 2)
                                && returned(blank, Items.apple, 2)
                                && returned(carrots, Items.carrot, 2)
                                && count(Items.apple) == initialApples - 1
                                && s.bond.meal == appleCooldown,
                            "2 + 2 stayed in the native slots with no extra meal or outside drop");
                        distributed = true;
                        capture("inv-distributed", "inv:slot:" + blank, "inv:slot:" + fruit);
                        break;
                    }
                    if (age < 16) break;
                    c.check(
                        "inv-apple-return",
                        p.inventory.getItemStack() == null && returned(fruit, Items.apple, 4)
                            && s.bond.meal == appleCooldown,
                        "The remaining apples were put back in the original slot");
                    balance("returned", 0, 1);
                    // Start another meal in this disposable save, this time by releasing a native slot drag.
                    LatteHungerProbe.nextMeal(s);
                    s.send(Cue.SYNC);
                    shoot("inv-drag", "inv:drag:" + fruit);
                }
                case 56 -> {
                    if (age < 13) break;
                    c.check(
                        "inv-drag-once",
                        s.body.pose() == LattePose.EAT_SEATED && cursor(fruit, Items.apple, 3) && s.bond.meal > s.now(),
                        "Dropping the slot's held apples on the portrait fed one");
                    balance("slot-drag", 3, 2);
                    shoot("inv-drag-fed");
                }
                case 57 -> {
                    if (dragPhase == 0) {
                        if (age < 40) break;
                        LatteHungerProbe.nextMeal(s);
                        s.send(Cue.SYNC);
                        dragPhase++;
                        capture("inv-edge", "inv:edge-right");
                        break;
                    }
                    if (dragPhase == 1) {
                        if (age < 8) break;
                        balance("edge-right", 3, 2);
                        c.check(
                            "inv-no-right-feeding",
                            s.bond.meal == 0 && !s.body.pose()
                                .eating(),
                            "Right release on the portrait did not feed or discard food");
                        dragPhase++;
                        capture("inv-edge-safe", "inv:edge-left");
                        break;
                    }
                    if (dragPhase == 2) {
                        if (age < 13) break;
                        balance("edge-left", 2, 3);
                        c.check(
                            "inv-border-fed",
                            s.bond.meal > s.now() && s.body.pose() == LattePose.EAT_SEATED,
                            "Left release from the empty border fed exactly once");
                        dragPhase++;
                        capture("inv-edge-fed", "inv:slot:" + fruit);
                        break;
                    }
                    if (dragPhase == 3) {
                        if (age < 38) break;
                        balance("before-split", 0, 3);
                        LatteHungerProbe.nextMeal(s);
                        s.send(Cue.SYNC);
                        dragPhase++;
                        capture("inv-split", "inv:slot:" + fruit, "inv:split:" + blank);
                        break;
                    }
                    if (dragPhase == 4) {
                        if (age < 13) break;
                        balance("after-split", 1, 4);
                        c.check(
                            "inv-split-fed",
                            s.bond.meal > s.now() && s.body.pose() == LattePose.EAT_SEATED,
                            "Left drag from an empty slot without split targets was not an outside drop");
                        dragPhase++;
                        capture("inv-split-fed", "inv:slot:" + fruit);
                        break;
                    }
                    if (age < 34 || s.now() < nextTalk) break;
                    balance("inventory-final", 0, 4);
                    c.check(
                        "inv-preserved",
                        p.inventory.getItemStack() == null && returned(fruit, Items.apple, 1)
                            && returned(feathers, Items.feather, 2)
                            && returned(sticks, Items.stick, 2),
                        "Each stack returned to its original player slot and nothing was dropped");
                    // She may have stepped behind the player before sitting. Both ends of the home
                    // clearing were checked on arrival. Pick the one at least 7.5 blocks from her seat.
                    boolean south = !HOME || s.body.posZ <= z + 10;
                    double remoteZ = HOME ? (south ? 17.5 : 2.5) : 14.5;
                    p.playerNetServerHandler.setPlayerLocation(x + .5, ground, z + remoteZ, south ? 180 : 0, 8);
                    s.bond.affection = 0;
                    next();
                }
                case 58 -> {
                    if (age < 10) break;
                    double distance = p.getDistanceSqToEntity(s.body);
                    c.metric("remoteDistance", Math.sqrt(distance));
                    c.check(
                        "inv-reach",
                        s.bond.stay && distance > 36 && !s.canManage(),
                        "Owner " + p.posX
                            + ","
                            + p.posY
                            + ","
                            + p.posZ
                            + " seat "
                            + s.body.posX
                            + ","
                            + s.body.posY
                            + ","
                            + s.body.posZ
                            + " distanceSq="
                            + distance
                            + " stay="
                            + s.bond.stay
                            + " affection="
                            + s.bond.affection);
                    shoot("inv-far", "inv:pet");
                }
                case 59 -> {
                    if (age < 9) break;
                    if (nextTalk != -1) {
                        c.check(
                            "inv-remote-no-pet",
                            s.body.pose() != LattePose.PET_SEATED && s.body.pose() != LattePose.TALK_SEATED
                                && s.bond.affection == 0
                                && s.bond.stay,
                            "Sneak and right click beyond reach did not fake a physical pet or start a conversation");
                        nextTalk = -1;
                        capture("inv-distance", "inv:left");
                        break;
                    }
                    c.check(
                        "inv-remote",
                        s.body.pose() == LattePose.TALK_SEATED && s.bond.affection == 0 && s.bond.stay,
                        "Left click at a distance elicited a reply without a remote pet");
                    shoot("inv-remote", "inv:portrait-book", "tab-0", "close");
                }
                case 60 -> {
                    if (age < 7) break;
                    c.check(
                        "inv-close",
                        p.openContainer == p.inventoryContainer && p.inventory.getItemStack() == null
                            && returned(fruit, Items.apple, 1)
                            && returned(feathers, Items.feather, 2)
                            && returned(sticks, Items.stick, 2),
                        "Closing the inventory left the same stacks on the server");
                    shoot("portrait-remote");
                }
                case 61 -> {
                    p.playerNetServerHandler.setPlayerLocation(x + .5, ground, z + 8.5, 180, 8);
                    LatteHungerProbe.nextMeal(s);
                    s.send(Cue.SYNC);
                    if (HOME && legacy == null) {
                        if (p.inventory.getStackInSlot(blank) != null || p.inventory.getItemStack() != null)
                            throw new AssertionError("Expected an empty slot and cursor for the old machine GUI");
                        p.inventory.setInventorySlotContents(blank, c.mark(new ItemStack(Items.apple, 4)));
                        p.inventoryContainer.detectAndSendChanges();
                        legacy = LatteLegacyWindow.open(p);
                        step = 96;
                        age = 0;
                        break;
                    }
                    p.displayGUIChest(new net.minecraft.inventory.InventoryBasic("container.chest", false, 27));
                    next();
                }
                case 96 -> {
                    if (age < 110 || s.poseRemaining() > 0) break;
                    c.check(
                        "legacy-open",
                        p.openContainer == legacy && LatteHandOffer.supports(p)
                            && s.canManage()
                            && returned(blank, Items.apple, 4),
                        "MUI 1 server window " + legacy.windowId + ", player slots=" + legacy.inventorySlots.size());
                    shoot("inv-machine", "inv:left");
                }
                case 97 -> {
                    if (age < 10) break;
                    c.check(
                        "legacy-talk",
                        s.body.pose() == LattePose.TALK_SEATED && p.openContainer == legacy,
                        "An empty-hand portrait click in the old machine window reached the real owner's session");
                    shoot("inv-machine-talk", "inv:slot:" + sticks);
                }
                case 98 -> {
                    if (age < 9) break;
                    ItemStack held = p.inventory.getItemStack();
                    c.check(
                        "legacy-slot",
                        p.openContainer == legacy && p.inventory.getStackInSlot(sticks) == null
                            && held != null
                            && held.getItem() == Items.stick
                            && held.stackSize == 2,
                        "Original machine window=" + (p.openContainer == legacy)
                            + ", cursor="
                            + held
                            + ", slot="
                            + p.inventory.getStackInSlot(sticks));
                    shoot("inv-machine-stick", "inv:slot:" + sticks);
                }
                case 99 -> {
                    if (age < 9) break;
                    c.check(
                        "legacy-restored",
                        p.openContainer == legacy && p.inventory.getItemStack() == null
                            && returned(sticks, Items.stick, 2),
                        "Two sticks returned to the same player slot");
                    legacy.getContext()
                        .openSyncedWindow(LatteLegacyWindow.CHILD);
                    next();
                }
                case 100 -> {
                    if (age < 20) break;
                    c.check(
                        "legacy-nested",
                        p.openContainer == legacy && !LatteHandOffer.supports(p)
                            && legacy.getContext()
                                .isWindowOpen(LatteLegacyWindow.CHILD),
                        "A synchronized child suppressed the portrait and server-side offers");
                    shoot("inv-machine-nested");
                }
                case 101 -> {
                    legacy.getContext()
                        .closeWindow(LatteLegacyWindow.CHILD);
                    next();
                }
                case 102 -> {
                    if (age < 22 || s.poseRemaining() > 0) break;
                    c.check(
                        "legacy-reopened",
                        p.openContainer == legacy && LatteHandOffer.supports(p)
                            && !legacy.getContext()
                                .isWindowOpen(LatteLegacyWindow.CHILD)
                            && returned(blank, Items.apple, 4),
                        "The same parent window became eligible again");
                    shoot("inv-machine-root", "inv:drag:" + blank);
                }
                case 103 -> {
                    if (age < 12) break;
                    ItemStack held = p.inventory.getItemStack();
                    c.check(
                        "legacy-drag",
                        p.openContainer == legacy && held != null
                            && held.getItem() == Items.apple
                            && held.stackSize == 3
                            && p.inventory.getStackInSlot(blank) == null
                            && s.bond.meal > s.now()
                            && s.body.pose() == LattePose.EAT_SEATED,
                        "Releasing over the portrait spent one apple, server cursor=" + held);
                    shoot("inv-machine-fed", "inv:slot:" + blank);
                }
                case 104 -> {
                    if (age < 10) break;
                    if (p.openContainer != legacy || p.inventory.getItemStack() != null
                        || !returned(blank, Items.apple, 3)
                        || !returned(sticks, Items.stick, 2)) throw new AssertionError("Legacy cursor did not settle");
                    shoot("inv-machine-returned", "inv:portrait-book", "tab-0");
                }
                case 105 -> {
                    if (age < 12) break;
                    c.check(
                        "legacy-portrait-book",
                        p.openContainer instanceof LatteContainer && p.inventory.getItemStack() == null,
                        "The MUI 1 root closed before the handbook opened and stayed open");
                    capture("book-from-legacy", "close");
                    step = 145;
                }
                case 145 -> {
                    if (age < 10 || s.poseRemaining() > 0) break;
                    if (p.openContainer != p.inventoryContainer || !returned(blank, Items.apple, 3)
                        || count(Items.apple) != initialApples - 1
                        || !returned(fruit, Items.apple, 1)
                        || p.inventory.getItemStack() != null)
                        throw new AssertionError("Legacy inventory changed on close");
                    c.check(
                        "legacy-closed",
                        true,
                        "Real window closed with only one of the four added apples consumed");
                    modern = LatteModernWindow.open(p);
                    next();
                }
                case 146 -> {
                    if (age < 15) break;
                    LatteModernWindow.check(p, modern, true);
                    shoot("inv-mui2-occupied", "inv:refuse-book");
                }
                case 147 -> {
                    if (age < 10) break;
                    LatteModernWindow.clear(p, modern);
                    next();
                }
                case 148 -> {
                    if (age < 10) break;
                    LatteModernWindow.check(p, modern, false);
                    shoot("inv-mui2-root", "inv:portrait-book", "tab-0");
                }
                case 149 -> {
                    if (age < 12) break;
                    c.check(
                        "modern-portrait-book",
                        p.openContainer instanceof LatteContainer && p.inventory.getItemStack() == null
                            && !modern.getSyncManager()
                                .isOpen(),
                        "The MUI 2 sync manager closed and no late close packet dismissed the handbook");
                    shoot("book-from-modern", "close");
                }
                case 150 -> {
                    if (age < 10) break;
                    c.check(
                        "modern-closed",
                        LatteHandbook.ready(p) && returned(blank, Items.apple, 3)
                            && returned(fruit, Items.apple, 1)
                            && returned(sticks, Items.stick, 2)
                            && count(Items.apple) == initialApples - 1,
                        "Both machine windows left the player's items intact");
                    // Remove precisely the three remaining fixture apples before the original chest assertions.
                    p.inventory.setInventorySlotContents(blank, null);
                    p.inventoryContainer.detectAndSendChanges();
                    step = 61;
                    age = 0;
                }
                case 62 -> {
                    if (age < 15 || s.poseRemaining() > 0) break;
                    c.check(
                        "chest-open",
                        p.openContainer instanceof net.minecraft.inventory.ContainerChest
                            && p.openContainer.windowId > 0
                            && s.canManage(),
                        "A server-opened chest owns its own window and the companion is nearby");
                    shoot("inv-chest", "inv:slot:" + fruit, "inv:stale", "inv:last");
                }
                case 63 -> {
                    if (age < 12) break;
                    c.check(
                        "chest-last-apple",
                        p.openContainer instanceof net.minecraft.inventory.ContainerChest
                            && p.inventory.getStackInSlot(fruit) == null
                            && p.inventory.getItemStack() == null
                            && s.bond.meal > s.now()
                            && s.body.pose() == LattePose.EAT_SEATED,
                        "The last apple was consumed from the chest screen, with no stale cursor");
                    shoot("inv-chest-fed", "inv:book", "tab-0");
                }
                case 64 -> {
                    if (age < 7) break;
                    c.check(
                        "chest-shortcut",
                        p.openContainer instanceof LatteContainer && p.inventory.getItemStack() == null,
                        "With an empty cursor, the configured shortcut opened the handbook from a chest");
                    if (HOME) {
                        if (s.bond.mounted && p.inventory.getStackInSlot(fruit) == null)
                            p.inventory.setInventorySlotContents(fruit, c.mark(new ItemStack(Items.bread, 2)));
                        else throw new AssertionError("Missing empty slot for a separate gear-page snack");
                        p.openContainer.detectAndSendChanges();
                        LatteHungerProbe.nextMeal(s);
                        s.bond.affection = 0;
                        s.send(Cue.SYNC);
                        capture("book-shortcut", "tab-4", "mount", "tab-5");
                        step = 84;
                    } else shoot("book-shortcut", "close", "inv:finish");
                }
                case 65 -> {
                    if (age < 6 || s.poseRemaining() > 0) break;
                    balance("chest-final", 0, 5);
                    c.check(
                        "chest-close",
                        p.openContainer == p.inventoryContainer && p.inventory.getItemStack() == null
                            && p.inventory.getStackInSlot(fruit) == null
                            && returned(feathers, Items.feather, 2)
                            && returned(sticks, Items.stick, 2)
                            && returned(carrots, Items.carrot, 2),
                        "Closing a server-owned container restored the player window");
                    if (HOME) {
                        if (s.bond.mounted || !s.bond.stay || !s.canManage())
                            throw new AssertionError("The unmounted companion must still be seated nearby");
                        handBeforeFeather = p.getHeldItem();
                        p.inventory
                            .setInventorySlotContents(p.inventory.currentItem, c.mark(new ItemStack(Items.feather)));
                        p.inventoryContainer.detectAndSendChanges();
                        p.playerNetServerHandler.setPlayerLocation(s.body.posX, ground, s.body.posZ + 3.25, 180, 11);
                        step = 93;
                        age = 0;
                        break;
                    }
                    shoot("invite", "open", "tab-0", "follow", "tab-3", "DUET");
                }
                case 66 -> {
                    if (age < 7 || g.trial != Trial.DUET) break;
                    if (g.health != 600) throw new AssertionError("New invitation reused previous HP");
                    shoot("duet-retry", "open");
                }
                case 67 -> {
                    if (age < 6 || !(p.openContainer instanceof LatteContainer)) break;
                    shoot("book-duet", "WITHDRAW");
                }
                case 68 -> {
                    if (age < 6) break;
                    c.check(
                        "withdraw",
                        g.trial == Trial.NONE && g.health == 0
                            && opponent() == null
                            && sameProgress()
                            && p.openContainer instanceof LatteContainer,
                        "The active match could be ended from the handbook with no change to growth");
                    shoot("book-withdrawn", "DUET");
                }
                case 69 -> {
                    if (age < 6 || g.trial != Trial.DUET) break;
                    boss = opponent();
                    if (boss == null) throw new AssertionError("No opponent after re-inviting");
                    rescueTimer = s.bond.rescue;
                    s.bond.rescue = 0;
                    // Stand in reach before the aim warning. The actual mob must cause the damage.
                    p.playerNetServerHandler.setPlayerLocation(boss.posX, ground, boss.posZ + 1.6, 180, 4);
                    next();
                }
                case 70 -> {
                    if (boss.pose() != LattePose.HISS) break;
                    p.removePotionEffect(Potion.resistance.id);
                    p.removePotionEffect(Potion.regeneration.id);
                    p.removePotionEffect(Potion.field_76444_x.id);
                    p.setAbsorptionAmount(0);
                    p.hurtResistantTime = 0;
                    p.setHealth(2);
                    next();
                }
                case 71 -> {
                    if (g.trial.duelling()) {
                        if (age > 50) throw new AssertionError("The aimed first pounce did not land at close range");
                        break;
                    }
                    c.check(
                        "nonlethal",
                        p.isEntityAlive() && p.getHealth() == 1
                            && s.bond.rescue == 0
                            && g.health == 0
                            && opponent() == null
                            && sameProgress(),
                        "The opponent landed a real hit at 2 HP, leaving " + p.getHealth()
                            + " HP and the rescue unused");
                    s.bond.rescue = rescueTimer;
                    p.setHealth(p.getMaxHealth());
                    return finishOnShore();
                }
                case 76 -> {
                    if (s.now() < promisedReturn && (s.bond.stay || !s.returning()))
                        throw new AssertionError("Returned before the rescue grace period elapsed");
                    if (s.now() < promisedReturn + 5) break;
                    c.check(
                        "rescue-home-seat",
                        s.bond.stay && !s.returning()
                            && s.ticketed()
                            && s.body.getDistanceSq(seatX, seatY, seatZ) < 1
                            && s.body.worldObj == w,
                        "Recovered the original seat and loaded its chunk after the rescue");
                    p.playerNetServerHandler.setPlayerLocation(x + .5, ground, z + 8.5, 180, 8);
                    p.setHealth(p.getMaxHealth());
                    next();
                }
                case 77 -> {
                    if (age < 15) break;
                    capture("together");
                    step = 42;
                }
                case 78 -> {
                    if (age < 8) break;
                    c.check(
                        "home-visit",
                        g.form() == Form.COMPANION && g.appearance() == Form.COMPANION,
                        "Completed an ordinary home visit without additional training");
                    if (!com.miaokatze.gtit.testlab.TestLabDimension.ownsWorld(c.world())
                        || c.world().provider.dimensionId == w.provider.dimensionId
                        || !LabWorldPolicy.owns(w)) throw new IllegalStateException("No separate owned test dimension");
                    // Only the companion visits the second dimension. Do not move a human into lab-only terrain.
                    for (int dx = 5; dx <= 9; dx++)
                        for (int dz = 5; dz <= 9; dz++) c.setBlock(dx, 1, dz, net.minecraft.init.Blocks.stone, 0);
                    previousBody = s.body;
                    s.bond.place(c.world().provider.dimensionId, c.x(7) + .5, c.y(2), c.z(7) + .5);
                    s.restore();
                    next();
                }
                case 79 -> {
                    if (age < 22) break;
                    c.check(
                        "crossdim-seat",
                        s.bond.stay && previousBody.isDead
                            && s.body.worldObj == c.world()
                            && s.ticketed()
                            && !s.together()
                            && !s.canManage(),
                        "Restored a remote seat in the owned dimension while the owner stayed in the overworld");
                    previousBody = s.body;
                    s.bond.rescue = 0;
                    lethalFall("crossdim");
                    promisedReturn = s.bond.returnAt;
                    c.check(
                        "crossdim-rescue",
                        previousBody.isDead && s.body.worldObj == w
                            && !s.bond.stay
                            && s.body.getDistanceSqToEntity(p) < 25
                            && s.ticketed()
                            && s.returning()
                            && promisedReturn > s.now()
                            && p.isEntityAlive()
                            && p.getHealth() > 0,
                        "A real fall from 2 HP moved the companion to the overworld, owner HP=" + p.getHealth());
                    previousBody = s.body;
                    next();
                }
                case 80 -> {
                    if (age < 8) break;
                    shoot("crossdim-rescue");
                }
                case 81 -> {
                    if (s.now() < promisedReturn && (!s.returning() || s.body != previousBody))
                        throw new AssertionError("Cross-dimensional rescue returned early");
                    if (s.now() < promisedReturn + 5) break;
                    c.check(
                        "crossdim-return",
                        previousBody.isDead && s.body.worldObj == c.world()
                            && s.body.getDistanceSq(c.x(7) + .5, c.y(2), c.z(7) + .5) < 1
                            && s.bond.stay
                            && !s.returning()
                            && s.ticketed(),
                        "After the full quiet interval the actual seat and ticket moved back to the other dimension");
                    previousBody = s.body;
                    s.request(Action.RECALL);
                    next();
                }
                case 82 -> {
                    if (age < 20) break;
                    c.check(
                        "crossdim-recall",
                        previousBody.isDead && s.body.worldObj == w
                            && s.together()
                            && s.ticketed()
                            && !s.bond.stay
                            && !s.returning(),
                        "Explicit recall brought one live companion back");
                    shoot(
                        "crossdim-home",
                        "open",
                        "tab-4",
                        "cursor",
                        "cursor-hud",
                        "cursor-reducedMotion",
                        "cursor-back",
                        "close");
                }
                case 83 -> {
                    // A living, untamed neutral actor also works on the peaceful integrated preset.
                    // The hit goes through the owner's normal Forge hurt event and armor calculation.
                    if (age == 1) {
                        if (!HOME || !LabWorldPolicy.owns(w)) throw new AssertionError("Not in the owned home world");
                        clearRescueEffects();
                        s.bond.rescue = 0;
                        p.setHealth(p.getMaxHealth());
                        p.playerNetServerHandler.setPlayerLocation(x + .5, ground, z + 8.5, 180, 8);
                        assailant = new EntityIronGolem(w);
                        assailant.setLocationAndAngles(x + .5, ground, z + 4.5, 0, 0);
                        c.onCleanup(assailant::setDead);
                        LabWorldPolicy.withFixtureSpawns(
                            () -> {
                                if (!w.spawnEntityInWorld(assailant)) throw new AssertionError("No live guard target");
                            });
                    }
                    if (age == 9) {
                        beforeBlow = p.getHealth();
                        // Peaceful zeroes direct mob damage in EntityPlayer before LivingHurt is posted.
                        // An indirect arrow source keeps the real shooter without changing world difficulty.
                        if (w.difficultySetting == net.minecraft.world.EnumDifficulty.PEACEFUL) {
                            EntityArrow arrow = new EntityArrow(w);
                            arrow.shootingEntity = assailant;
                            try {
                                p.attackEntityFrom(DamageSource.causeArrowDamage(arrow, assailant), 4);
                            } finally {
                                arrow.setDead();
                            }
                        } else p.attackEntityFrom(DamageSource.causeMobDamage(assailant), 4);
                    }
                    if (age < 10 || age < 13 && !s.retaliating(assailant)) break;
                    double yaw = Math.toRadians(s.body.rotationYaw);
                    double away = (s.body.posZ - p.posZ) * Math.cos(yaw) - (s.body.posX - p.posX) * Math.sin(yaw);
                    double toward = (assailant.posZ - s.body.posZ) * Math.cos(yaw)
                        - (assailant.posX - s.body.posX) * Math.sin(yaw);
                    c.check(
                        "guard-intercept",
                        s.retaliating(assailant) && !s.bond.stay
                            && !s.returning()
                            && p.getHealth() < beforeBlow
                            && away > 0
                            && toward > 0
                            && s.bond.rescue == 0
                            && s.body.pose() != LattePose.RESCUE
                            && !p.isPotionActive(Potion.resistance)
                            && !p.isPotionActive(Potion.field_76434_w),
                        "Guard after " + (age - 9)
                            + " ticks, owner HP "
                            + beforeBlow
                            + " -> "
                            + p.getHealth()
                            + ", away="
                            + away
                            + ", toward="
                            + toward
                            + ", pose="
                            + s.body.pose()
                            + ", source="
                            + (w.difficultySetting == net.minecraft.world.EnumDifficulty.PEACEFUL ? "owned arrow"
                                : "direct mob"));
                    capture("guard");
                    step = 106;
                }
                case 106 -> {
                    if (age == 1) assailant.setDead();
                    if (age < 12 || s.busy() || s.poseRemaining() > 0) break;
                    return !LAKE || finishOnShore();
                }
                case 84 -> {
                    if (age < 105 || s.poseRemaining() > 0) break;
                    if (s.bond.mounted || !s.canManage()) throw new AssertionError("Expected unmounted gear page");
                    shoot("book-share-ready", "drag:latte-gear-talk", "gear-talk");
                }
                case 85 -> {
                    if (age < 9) break;
                    c.check(
                        "gear-converse",
                        s.body.pose() == LattePose.TALK_SEATED && !s.bond.mounted,
                        "The gear model accepted an unmounted tap");
                    shoot("book-share-talk", "pet:latte-gear-talk");
                }
                case 86 -> {
                    if (age < 9) break;
                    c.check(
                        "gear-pet",
                        s.body.pose() == LattePose.PET_SEATED && !s.bond.mounted && s.bond.affection > s.now(),
                        "The gear model accepted an unmounted right click");
                    shoot("book-share-pet");
                }
                case 87 -> {
                    if (age < 105 || s.poseRemaining() > 0) break;
                    shoot("book-share-ready-toy", "left:slot_" + feathers, "offer:latte-gear-talk");
                }
                case 88 -> {
                    if (age < 9) break;
                    ItemStack held = p.inventory.getItemStack();
                    c.check(
                        "gear-show-toy",
                        !s.bond.mounted && s.body.pose() == LattePose.TEASE_SEATED
                            && held != null
                            && held.getItem() == Items.feather
                            && held.stackSize == 2
                            && p.inventory.getStackInSlot(feathers) == null,
                        "A two-feather stack survived the offer unchanged");
                    shoot("book-share-toy", "left:slot_" + feathers);
                }
                case 89 -> {
                    if (age < 52 || s.poseRemaining() > 0) break;
                    shoot("book-share-ready-bread", "drop:slot_" + fruit);
                }
                case 90 -> {
                    if (age < 10) break;
                    ItemStack held = p.inventory.getItemStack();
                    c.check(
                        "gear-drag",
                        !s.bond.mounted && s.body.pose() == LattePose.EAT_SEATED
                            && held != null
                            && held.getItem() == Items.bread
                            && held.stackSize == 1
                            && p.inventory.getStackInSlot(fruit) == null
                            && s.bond.meal > s.now(),
                        "Releasing from the inventory slot over the model fed one of the two loaves");
                    shoot("book-share-drag");
                }
                case 91 -> {
                    if (age < 45 || s.poseRemaining() > 0) break;
                    LatteHungerProbe.nextMeal(s);
                    s.send(Cue.SYNC);
                    shoot("book-share-ready-click", "offer:latte-gear-talk");
                }
                case 92 -> {
                    if (age < 10) break;
                    c.check(
                        "gear-click",
                        !s.bond.mounted && s.body.pose() == LattePose.EAT_SEATED
                            && p.inventory.getItemStack() == null
                            && p.inventory.getStackInSlot(fruit) == null
                            && returned(feathers, Items.feather, 2)
                            && s.bond.meal > s.now(),
                        "Direct click spent exactly the last loaf on the cursor");
                    capture("book-share-click", "close", "inv:finish");
                    step = 65;
                }
                case 93 -> {
                    if (age < 28 || s.poseRemaining() > 0) break;
                    shoot("home-feather-ready", "inv:feather");
                }
                case 94 -> {
                    if (age < 11) break;
                    c.check(
                        "home-feather",
                        !s.bond.mounted && s.body.pose() == LattePose.TEASE_SEATED
                            && s.bond.stay
                            && p.getHeldItem() != null
                            && p.getHeldItem()
                                .getItem() == Items.feather
                            && p.getHeldItem().stackSize == 1
                            && p.openContainer == p.inventoryContainer,
                        "The seated world actor answered a right click without consuming the held feather");
                    shoot(
                        "home-feather",
                        "open",
                        "tab-4",
                        "mount",
                        "cursor",
                        "cursor-reducedMotion",
                        "cursor-back",
                        "close");
                }
                case 95 -> {
                    if (age < 34) break;
                    p.inventory.setInventorySlotContents(p.inventory.currentItem, handBeforeFeather);
                    p.inventoryContainer.detectAndSendChanges();
                    if (!s.bond.mounted) throw new AssertionError("The handbook did not restore the portrait");
                    step = 78;
                    age = 0;
                }
            }
            return false;
        }
    }
}
