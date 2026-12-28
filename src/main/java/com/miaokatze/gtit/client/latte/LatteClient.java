// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.StatCollector;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.WorldEvent;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.cleanroommc.modularui.screen.ModularScreen;
import com.miaokatze.gtit.latte.LatteActor;
import com.miaokatze.gtit.latte.LatteChannel;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.View;
import com.miaokatze.gtit.latte.LatteGrowth;
import com.miaokatze.gtit.latte.LatteHandbook;
import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.client.camera.WorldCameras;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;

/** Client-thread projection of server decisions. Opening the book never creates a second world actor. */
public final class LatteClient {

    private static final Minecraft MC = Minecraft.getMinecraft();
    private static final KeyBinding BOOK = new KeyBinding("gtit.latte.key", Keyboard.KEY_L, "key.categories.gtit");
    private static final KeyBinding RESPOND = LatteBinding.response(BOOK);
    private static final LatteCamera CAMERA = new LatteCamera();
    private static View view;
    private static int clock;
    private static int received;
    private static int freshEntry;
    private static final LatteBubble BUBBLE = new LatteBubble();
    private static final LatteFeeling FEELING = new LatteFeeling();
    private static float previousYaw;
    private static float glance;
    private static volatile boolean disconnected;

    private LatteClient() {}

    public static void install() {
        LatteClient events = new LatteClient();
        ClientRegistry.registerKeyBinding(BOOK);
        ClientRegistry.registerKeyBinding(RESPOND);
        LatteModels.install();
        LatteCompanion.install();
        LatteCursorInput.install();
        FMLCommonHandler.instance()
            .bus()
            .register(events);
        MinecraftForge.EVENT_BUS.register(events);
        if (MC.getResourceManager() instanceof IReloadableResourceManager manager)
            manager.registerReloadListener(resources -> {
                LatteModels.clear();
                LatteModels.reloadCarton();
                LatteCursor.clear();
                LatteTotem.reload();
                LatteChatClearance.clear();
            });
    }

    static View view() {
        return view;
    }

    static int seconds(int ticks) {
        return Math.max(0, ticks - (clock - received) + 19) / 20;
    }

    static String tr(String suffix, Object... args) {
        return StatCollector.translateToLocalFormatted("gtit.latte." + suffix, args);
    }

    static boolean matchesShortcut(int keyCode) {
        return LatteBinding.matches(BOOK, keyCode);
    }

    public static String binding() {
        return LatteBinding.label(BOOK);
    }

    public static String responseBinding() {
        return LatteBinding.label(RESPOND);
    }

    public static String sneakBinding() {
        KeyBinding sneak = MC.gameSettings.keyBindSneak;
        return sneak.getKeyCode() == Keyboard.KEY_NONE ? null : LatteBinding.label(sneak);
    }

    static boolean matchesResponse(int code) {
        return LatteBinding.available(RESPOND, code, MC.gameSettings.keyBindings);
    }

    static boolean respond() {
        if (view == null || view.busy
            || view.pose == LattePose.EMERGE
            || !view.mounted && !view.canManage
            || MC.thePlayer == null
            || !MC.thePlayer.isEntityAlive()
            || MC.thePlayer.inventory.getItemStack() != null
            || LatteTotem.active()
            || WorldCameras.currentOwnerId() != null) return false;
        LatteChannel.ask(Action.RESPOND);
        return true;
    }

    @SubscribeEvent
    public void input(InputEvent.KeyInputEvent e) {
        shortcut(Keyboard.getEventKey(), Keyboard.getEventKeyState() && !Keyboard.isRepeatEvent());
    }

    @SubscribeEvent
    public void mouseBinding(InputEvent.MouseInputEvent e) {
        int button = Mouse.getEventButton();
        if (button >= 0) shortcut(button - 100, Mouse.getEventButtonState());
    }

    private static void shortcut(int code, boolean down) {
        boolean book = LatteBinding.pressed(BOOK, code);
        boolean answer = LatteBinding.pressed(RESPOND, code);
        if (!down || MC.currentScreen != null) return;
        if (book && matchesShortcut(code)
            && view != null
            && view.pose != LattePose.EMERGE
            && MC.thePlayer != null
            && MC.thePlayer.isEntityAlive()
            && MC.thePlayer.inventory.getItemStack() == null) LatteChannel.ask(Action.OPEN);
        else if (answer && matchesResponse(code)) respond();
    }

    @SubscribeEvent
    public void disconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        disconnected = true;
        LatteChannel.discardPending();
    }

    @SubscribeEvent
    public void unload(WorldEvent.Unload e) {
        if (!e.world.isRemote) return;
        CAMERA.stop();
        LatteTotem.reset();
        LatteCursor.clear();
        BUBBLE.clear();
        FEELING.clear();
        LatteCompanion.clear();
        LatteChatClearance.clear();
        LatteModels.clear();
    }

    @SubscribeEvent
    public void frame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) LatteCursor.beginFrame();
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (disconnected) {
            disconnected = false;
            CAMERA.stop();
            view = null;
            freshEntry = 0;
            LatteChannel.clearView();
            LatteTotem.reset();
            LatteCursor.clear();
            BUBBLE.clear();
            FEELING.clear();
            LatteCompanion.clear();
        }
        if (BUBBLE.bookReply() && !LatteHandbook.showingCompanion()) clearBookReply();
        if (MC.thePlayer == null || MC.theWorld == null || MC.isGamePaused()) return;
        clock++;
        LatteTotem.tick();
        LatteCompanion.tick();
        View incoming;
        while ((incoming = LatteChannel.nextView()) != null) apply(incoming);
        if (view == null) return;
        if (clock % 100 == 0) LatteModels.prune();
        float delta = MC.thePlayer.rotationYaw - previousYaw;
        previousYaw = MC.thePlayer.rotationYaw;
        glance = glance * .77F + clamp(delta * 1.4F, 6);
        CAMERA.tick();
        View reply = LatteTotem.takeReply();
        if (reply != null && !BUBBLE.active()
            && view.actor == reply.actor
            && view.together
            && freeView()
            && MC.theWorld.getEntityByID(view.actor) instanceof LatteActor body
            && body.isEntityAlive()
            && !body.aidAlert()
            && body.combatBeat() == LatteActor.Beat.NONE
            && !LatteCompanion.hidden()) {
            BUBBLE.accept(reply, clock, false, !view.mounted || !hudRoom());
        }
        if (BUBBLE.active()) BUBBLE.tick(clock, visibleReply());
        FEELING.tick(clock, view.busy || FEELING.asking() && !canInvite());
    }

    private static boolean canInvite() {
        if (!LatteCursorSettings.current().invitations || LatteCompanion.hidden()
            || BUBBLE.active()
            || LatteTotem.active()
            || view.busy
            || view.pose.eating()
            || view.pose.serving()
            || MC.thePlayer == null
            || MC.thePlayer.inventory.getItemStack() != null
            || MC.thePlayer.isUsingItem()) return false;
        if (MC.currentScreen == null) return freeView() && (view.mounted || view.canManage);
        return MC.currentScreen instanceof net.minecraft.client.gui.inventory.GuiInventory && view.mounted
            && !LatteCursorInput.typing(MC)
            && LatteCompanion.bounds(MC.currentScreen) != null;
    }

    static void emote(LatteFeeling.Face face, int style, LattePose pose, float partial) {
        LatteCursorSettings settings = LatteCursorSettings.current();
        if (view == null || view.appearance.ordinal() != style || !settings.portraitMotion || settings.reducedMotion)
            face.rest();
        else FEELING.sample(face, style, pose, view.mood, partial, clock);
    }

    static void apply(View state) {
        if (!state.mounted) LatteCompanion.restore();
        if (view == null || view.actor != state.actor || view.dimension != state.dimension) FEELING.clear();
        else if (state.mood > view.mood) FEELING.brighten(clock);
        view = state;
        received = clock;
        if (state.cue == Cue.INVITE) {
            if (canInvite()) FEELING.invite(state.topic, clock);
            return;
        }
        if (state.cue != Cue.SYNC && state.cue != Cue.MEMORY && FEELING.asking()) FEELING.clear();
        if (state.cue == Cue.PET || state.cue == Cue.FEED
            || state.cue == Cue.COFFEE
            || state.cue == Cue.TALK && state.pose != LattePose.TALK && state.pose != LattePose.TALK_SEATED)
            FEELING.brighten(clock);
        if (state.cue == Cue.MEMORY) freshEntry = state.memories;
        if (state.cue == Cue.RESCUE || state.cue == Cue.ARRIVAL) {
            BUBBLE.dismiss();
            CAMERA.stop();
            LatteTotem.start(state);
            if (state.camera && state.arrived && !LatteTotem.compact()) CAMERA.start(state);
            return;
        }
        if (!state.camera) CAMERA.stop();
        // Consume action replies here. The next packet can already be the resulting memory or a plain sync.
        boolean book = LatteBubbleTiming.bookCue(state.cue) && ModularScreen.isActive("gtit", LatteHandbook.ID);
        if (book && !LatteHandbook.showingCompanion()) return;
        // A direct gesture still deserves a reply when the hotbar portrait is turned off or yields to chat.
        boolean world = !book && state.together
            && (state.cue == Cue.WELCOME || LatteBubbleTiming.bookCue(state.cue) && state.cue != Cue.MEMORY)
            && freeView()
            && (!state.mounted || !hudRoom());
        BUBBLE.accept(state, clock, book, world);
    }

    private static boolean visibleReply() {
        if (BUBBLE.bookReply()) return LatteHandbook.showingCompanion();
        if (BUBBLE.worldReply()) return freeView() && view.together
            && view.dimension == MC.thePlayer.dimension
            && MC.theWorld.getEntityByID(view.actor) instanceof LatteActor;
        if (MC.currentScreen != null) return LatteCompanion.bounds(MC.currentScreen) != null;
        return showPortrait() && hudRoom();
    }

    private static boolean hudRoom() {
        ScaledResolution res = new ScaledResolution(MC, MC.displayWidth, MC.displayHeight);
        return LatteCompanion.hud(res.getScaledWidth(), res.getScaledHeight()) != null;
    }

    /** A small pawprint on the album. No toasts, persistent inbox or reminder sounds. */
    public static boolean freshEntry(int number) {
        return freshEntry != 0 && freshEntry == number;
    }

    public static void readEntry(int number) {
        if (freshEntry == number) freshEntry = 0;
    }

    public static void clearBookReply() {
        BUBBLE.clearBookReply();
    }

    public static boolean bookReplyVisible() {
        return BUBBLE.bookReply() && LatteHandbook.showingCompanion();
    }

    public static void drawBookReply(int center, int top) {
        if (bookReplyVisible()) BUBBLE.drawBook(center, top);
    }

    public static boolean gearReplyVisible() {
        return bookReplyVisible() || LatteCompanion.gearPrompt() != null;
    }

    public static void drawGearReply(int center, int top) {
        if (bookReplyVisible()) BUBBLE.drawBook(center, top);
        else {
            String hint = LatteCompanion.gearPrompt();
            if (hint != null) BUBBLE.drawBookLine(center, top, tr("cursor." + hint));
        }
    }

    static LattePose pose() {
        // This same owner snapshot is sent for every world pose change, including while she stays in another world.
        // World descent belongs at the landing site. A portrait must stay inside its slot.
        return view.pose == LattePose.RESCUE ? LattePose.LISTEN : view.pose;
    }

    static int elapsed(LattePose pose) {
        if (view == null || view.pose != pose || view.posePhase < 1) return 0;
        return Math.max(0, Math.min(254, view.posePhase - 1 + clock - received));
    }

    static void worldReply(LatteActor actor, double x, double y, double z, float height, float yaw, float pitch) {
        boolean dots = FEELING.dots(clock) && view != null && view.canManage && (!view.mounted || !hudRoom());
        if ((!BUBBLE.worldReply() && !dots) || !freeView()
            || !view.together
            || actor.isInvisibleToPlayer(MC.thePlayer)
            || !MC.thePlayer.getUniqueID()
                .toString()
                .equals(actor.owner()))
            return;
        float anchor = actor.pose()
            .seated() ? .75F : 1F;
        float size = Math.max(.008F, Math.min(.022F, MC.thePlayer.getDistanceToEntity(actor) * .0058F));
        BUBBLE.drawWorld(x, y + height * anchor + .10, z, yaw, pitch, size, dots);
    }

    private static boolean showPortrait() {
        return view != null && view.mounted && view.pose != LattePose.EMERGE && !LatteTotem.cinematic() && freeView();
    }

    private static boolean freeView() {
        return MC.currentScreen == null && !MC.gameSettings.hideGUI
            && !MC.gameSettings.showDebugInfo
            && WorldCameras.currentOwnerId() == null;
    }

    @SubscribeEvent
    public void beforeHud(RenderGameOverlayEvent.Pre e) {
        if (e.type != RenderGameOverlayEvent.ElementType.ALL || !LatteTotem.needsScene()
            || MC.currentScreen != null
            || MC.gameSettings.hideGUI
            || MC.thePlayer == null
            || MC.theWorld == null
            || view == null) return;
        LatteTotem.scene(e.partialTicks);
    }

    @SubscribeEvent
    public void overlay(RenderGameOverlayEvent.Post e) {
        if (e.type == RenderGameOverlayEvent.ElementType.HOTBAR) {
            // Let Forge paint chat afterwards, at the user's original scale and coordinates.
            if (MC.thePlayer != null && MC.theWorld != null && showPortrait()) {
                int width = e.resolution.getScaledWidth();
                int height = e.resolution.getScaledHeight();
                var frame = LatteCompanion.hud(width, height);
                if (frame != null) drawPortrait(
                    frame,
                    width,
                    height,
                    e.partialTicks,
                    clamp(glance, 21),
                    clamp(MC.thePlayer.rotationPitch * .17F, 12),
                    null,
                    false);
            }
            return;
        }
        if (e.type != RenderGameOverlayEvent.ElementType.ALL || MC.currentScreen != null
            || MC.gameSettings.hideGUI
            || view == null
            || MC.thePlayer == null
            || MC.theWorld == null) return;
        int w = e.resolution.getScaledWidth(), h = e.resolution.getScaledHeight();
        LatteCursor.hud(w, h);
        if (view.trial.duelling()) bar(w);
        LatteTotem.overlay(w, h, e.partialTicks);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void afterGui(GuiScreenEvent.DrawScreenEvent.Post e) {
        LatteCursor.screen(e.gui, e.mouseX, e.mouseY);
    }

    private static float clamp(float value, float cap) {
        return Math.min(cap, Math.max(-cap, value));
    }

    static boolean onCaption(int x, int y) {
        return BUBBLE.contains(x, y);
    }

    static boolean drawPortrait(LatteCompanion.Frame frame, int width, int height, float partial, float yaw,
        float pitch, String hint, boolean curious) {
        // Use both framebuffer dimensions. Odd player resolutions round up independently at GUI scale 3.
        double sx = (double) MC.displayWidth / width, sy = (double) MC.displayHeight / height;
        int left = (int) Math.round(frame.x() * sx);
        int bottom = (int) Math.round((height - frame.y() - frame.height()) * sy);
        if (!LatteModels.portrait(
            view.appearance.ordinal(),
            pose(),
            curious,
            yaw,
            pitch,
            partial,
            left,
            bottom,
            (int) Math.round(frame.width() * sx),
            (int) Math.round(frame.height() * sy))) return false;
        int min = MC.currentScreen == null
            ? LatteChatClearance.leftLimit(height, frame.y() - 38, frame.y() + frame.height())
            : frame.captionLeft();
        if (FEELING.dots(clock) && (hint == null || "touch".equals(hint) || "pat".equals(hint))) hint = "...";
        BUBBLE.draw(min, frame.captionLeft() + frame.captionWidth() + 3, frame.centerX(), frame.y(), hint);
        return true;
    }

    private static void bar(int width) {
        int max = LatteGrowth.TABBY_HP;
        float fraction = Math.min(1, Math.max(0, (float) view.health / max));
        int half = Math.min(120, width / 2 - 15);
        if (half < 36) return;
        int x = width / 2 - half;
        int y = 18;
        Gui.drawRect(x - 3, y - 3, x + 2 * half + 3, y + 9, 0xdc24151f);
        Gui.drawRect(x - 1, y - 1, x + 2 * half + 1, y + 7, 0xffe9b068);
        Gui.drawRect(x, y, x + 2 * half, y + 6, 0xff482537);
        int right = x + Math.round(2 * half * fraction);
        Gui.drawRect(x, y, right, y + 6, 0xffcf7024);
        Gui.drawRect(x, y, right, y + 2, 0xffffd17b);
        for (int i = 1; i < 10; i++) Gui.drawRect(x + i * half / 5, y + 4, x + i * half / 5 + 1, y + 6, 0x99251919);
        String label = tr("maodie") + "    " + view.health + " / " + max;
        MC.fontRenderer.drawStringWithShadow(label, (width - MC.fontRenderer.getStringWidth(label)) / 2, 5, 0xffefd2);
    }
}
