// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package miaotest.host;

import static miaotest.host.ClientAccess.call;
import static miaotest.host.ClientAccess.field;
import static miaotest.host.HostClientQa.type;

import java.io.DataInputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;

/** Host-only driver for real client frames and integrated server acknowledgements. */
public final class LatteClientDriver {

    private static final String CORE = "com.miaokatze.gtit.latte.";
    private static final String CLIENT = "com.miaokatze.gtit.client.latte.";
    // The host always takes its regular 1280x720 zh_CN frame first. Extra frames never advance the tour.
    private static final boolean MATRIX = "1".equals(System.getenv("GTIT_TESTLAB_LATTE_MATRIX"));
    private static final boolean HOME = !"full".equals(System.getenv("GTIT_TESTLAB_LATTE_VISIT"));
    private static final boolean LAKE = HOME && "lake".equalsIgnoreCase(System.getenv("GTIT_TESTLAB_LATTE_TERRAIN"));
    private static final List<String> PAGES = HOME
        ? Arrays.asList("book","book-frame","book-growth","book-looks","book-album","book-settings",
            "book-cursor-display","book-cursor-looks","book-cursor-keys","book-cursor-actions")
        : Arrays.asList("book","book-frame","book-growth","book-looks","book-album","book-route","book-settings",
            "book-cursor-display","book-cursor-looks","book-cursor-keys","book-cursor-actions");
    private static final Viewport[] VIEWS = {
        new Viewport("zh_CN", 720, 540, 2), new Viewport("zh_CN", 1920, 1080, 4),
        new Viewport("en_US", 1280, 720, 2), new Viewport("en_US", 720, 540, 2)
    };
    // Keep the logical inventory at 640 x 360. Unicode mode rounds an odd GUI scale down to an even one.
    private static final Viewport[] SLOT_VIEWS = {
        new Viewport("en_US", 640, 360, 1), new Viewport("en_US", 1920, 1080, 3),
        new Viewport("en_US", 2560, 1440, 4)
    };
    private final HostClientQa host;
    private final Set<String> seen = new LinkedHashSet<>();
    private final Set<String> cursorScenes = new LinkedHashSet<>();
    private final Set<String> margins = new LinkedHashSet<>();
    private final Set<String> motionShots = new LinkedHashSet<>();
    private String[] motions;
    private boolean paintedHud;
    private int hudBlockedAt = -1;
    private final Set<String> extra = new LinkedHashSet<>();
    private final Set<String> mealIssues = new LinkedHashSet<>();
    private PageCapture page;
    private final Set<String> opening = new LinkedHashSet<>();

    /** Keep one acknowledgement for the whole action. Sample the actor's actual rendered clock. */
    private void opening(Object state, Object live) throws Exception {
        Object id = field(state, "actor");
        Object slot = ((java.util.Map<?,?>) field(type(CLIENT+"LatteModels"), "ACTORS")).get(id);
        if (slot == null) return;
        String pose = String.valueOf(call(live, "pose"));
        if (!"EMERGE".equals(pose)) {
            if ("HELLO".equals(pose)) endOpening();
            return;
        }
        Object motion = call(field(slot, "instance"), "pose");
        if (!pose.equals(String.valueOf(field(motion, "active")))) return;
        float age = ((Number) call(motion, "elapsedTicks")).floatValue();
        String beat;
        if (age < 5.4F) return;
        if (age < 8.2F) beat = "knock";
        else if (age < 9.6F) return;
        else if (age < 12.5F) beat = "ears";
        else if (age < 14.5F) return;
        else if (age < 16.7F) beat = "paws";
        else if (age < 19.6F) return;
        else if (age < 23.7F) beat = "peek";
        else if (age < 25.1F) return;
        else if (age < 27.5F) beat = "crouch";
        else if (age < 31.6F) return;
        else if (age < 35.5F) beat = "spring";
        else if (age < 36.7F) return;
        else beat = "land";
        if (!opening.add(beat)) return;
        String file = "latte-emerge-"+beat+".png";
        host.captureFramebuffer(file);
        String detail = "pose="+pose+" age="+age+" actor="+id;
        host.check("latte-emerge-"+beat, Files.isRegularFile(host.out.resolve("screenshots/"+file)), detail);
        System.out.println("[GTIT-LATTE-EMERGE] "+beat+" "+detail);
        if ("land".equals(beat)) endOpening();
    }

    private void endOpening() {
        host.check("latte-emerge", opening.contains("peek") && opening.contains("spring"), opening.toString());
        seen.add("emerge");
        pending = "emerge";
    }
    private Object paintedGui;
    private boolean inventory;
    private String request, poll, waiting = "", pending;
    private int lastPoll, since, lastFrame, surveyed;
    private Object mealTiming;
    private int mealStarted, mealLength, firstBite;

    // The client may run ahead of a busy integrated server. Observe the full reply on its own clock.
    private void checkMealLine() throws Exception {
        Class<?> client = type(CLIENT+"LatteClient");
        Object bubble = field(client,"BUBBLE");
        int elapsed = (Integer) field(client,"clock") - mealStarted;
        boolean visible = Boolean.TRUE.equals(call(client,"bookReplyVisible"));
        if (elapsed < mealLength) {
            if (!visible || field(bubble,"timing") != mealTiming || (Integer)field(bubble,"age") != elapsed)
                throw new AssertionError("Interrupted feed line at " + elapsed + "/" + mealLength);
        } else {
            if (visible || Boolean.TRUE.equals(call(bubble,"active")))
                throw new AssertionError("A memory prolonged or replaced the feed line");
            host.check("latte-meal-line",true,"One uninterrupted feed reply expired after " + mealLength + " client ticks");
            mealTiming = null;
        }
    }

    private int command, nextInput;
    private boolean panorama;

    public LatteClientDriver(HostClientQa host) {
        this.host = host;
        FMLCommonHandler.instance().bus().register(this);
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void launch() throws Exception {
        Path requested = Paths.get(System.getProperty("miaotest.host.worldPath"));
        OwnedClientScope.save(requested, requested, host.run);
        host.check("owned-blank-client",host.ownedIntegrated() && field(host.mc, "theWorld|field_71441_e") == null
            && call(host.mc,"getIntegratedServer|func_71401_C") == null,"New temporary integrated save");
        Class<?> terrain = type("net.minecraft.world.WorldType");
        Class<?> game = type("net.minecraft.world.WorldSettings$GameType");
        // Both routes require a new owned save. The RWG2 sample was located by following the in-game clues.
        boolean terrainRun=!HOME && "RWG2".equalsIgnoreCase(System.getenv("GTIT_TESTLAB_LATTE_TERRAIN"));
        long seed=terrainRun ? 1558724981L : 61316354L;
        Object generator=terrainRun ? field(type("rwg2.RWG"),"worldtype") : field(terrain,"FLAT|field_77138_c");
        if (terrainRun) System.out.println("[GTIT-RWG2-SAMPLE] seed="+seed+" generator=RWG2");
        Object settings = type("net.minecraft.world.WorldSettings")
            .getConstructor(long.class,game,boolean.class,boolean.class,terrain)
            .newInstance(seed,Enum.valueOf((Class)game,"SURVIVAL"),terrainRun,false,generator);
        // Give vanilla WorldGenLakes enough depth in the temporary home world. No edits to an existing shore.
        if (LAKE) call(settings,"func_82750_a","2;7,56x1,6x3,2;1;lake");
        HostClientQa.enableOwnedCommands(settings);
        host.launchedIntegrated = true;
        call(host.mc,"launchIntegratedServer|func_71371_a",host.world,"Latte Testlab",settings);
    }

    public void tick() throws Exception {
        if (mealTiming != null) checkMealLine();
        if (page != null) {
            try {
                if (host.ticks - lastFrame > 420) throw new AssertionError("Matrix stalled on " + page.name);
                if (page.advance()) {
                    String name = page.name;
                    page = null;
                    pending = name;
                    nextInput = Math.max(nextInput, host.ticks + 3);
                }
            } catch (Throwable failure) {
                abortCapture(failure);
                host.finish(failure);
            }
            return;
        }
        if (!host.launchedIntegrated) {
            launch();
            return;
        }
        Object p=field(host.mc,"thePlayer|field_71439_g");
        if (p==null || ((Number) field(p,"ticksExisted|field_70173_aa")).intValue()<110) return;
        if (request==null) {
            host.check("registered-actor",UUID.fromString(System.getProperty("miaotest.host.actorUuid"))
                .equals(call(p,"getUniqueID|func_110124_au")),"Local sole owner");
            request = UUID.randomUUID().toString();
            host.send("/miaotest gtit run client-ui-latte --request "+request);
            lastFrame = host.ticks;
            return;
        }
        if (host.businessRun==null) {
            JsonObject r = response(request);
            if (r==null) return;
            host.check("accepted",r.get("accepted").getAsBoolean(),r.toString());
            host.businessRun = r.getAsJsonObject("snapshot").get("runId").getAsString();
        }
        boolean landscape = Boolean.TRUE.equals(field(type(CORE+"LattePlaythrough"),"landscape"));
        if (panorama!=landscape) {
            call(type(CORE+"LattePlaythrough"),"panorama",landscape);
            panorama=landscape;
        }
        if (pending!=null && host.ticks >= nextInput && respond()) {
            String name = pending;
            pending = null;
            command = 0;
            type(CORE+"LattePlaythrough").getField("captured").set(null,name);
            lastFrame = host.ticks;
        }
        int visits=((Number)field(type(CORE+"LattePlaythrough"),"surveyed")).intValue();
        if (visits>surveyed && seen.isEmpty()) {
            surveyed=visits;
            lastFrame=host.ticks;
        }
        int allowance = seen.contains("home-seat") && !seen.contains("nap") ? 1450 : 445;
        if (LAKE && seen.contains("fishing") && !seen.contains("fishing-catch")) allowance = 1650;
        if (host.ticks-lastFrame>allowance) throw new AssertionError("Stalled after "+seen+" waiting for "+waiting
            + " frame="+field(type(CORE+"LattePlaythrough"),"frame")+" input="+command
            + " of "+field(type(CORE+"LattePlaythrough"),"inputs")
            + " screen="+field(host.mc,"currentScreen|field_71462_r"));
        if (poll!=null) {
            JsonObject r = response(poll);
            if (r!=null) {
                poll = null;
                JsonObject state=r.getAsJsonObject("snapshot");
                if (state.has("reportWritten") && state.get("reportWritten").getAsBoolean()
                    && !state.get("cleanupPending").getAsBoolean() && host.businessRun.equals(state.get("runId").getAsString())) {
                    host.result.add("completion",r);
                    host.check("native-tour", "PASS".equals(state.get("outcome").getAsString()),state.toString());
                    int frames = ((Number) field(type(CORE+"LattePlaythrough"), "requestedFrames")).intValue();
                    host.check("frames",seen.size()==frames+3 && seen.contains("book-confirm") && seen.contains("together")
                        && seen.contains("book-pat") && seen.contains("book-meal") && seen.contains("book-feed")
                        && seen.contains("book-memory") && seen.contains("book-carry-before")
                        && seen.contains("book-carry-night") && seen.contains("book-carry")
                        && seen.contains("book-pack") && seen.contains("book-looks")
                        && seen.contains("rescue") && seen.contains("activation") && seen.contains("knight")
                        && !seen.contains("flight") && seen.contains("home-seat")
                        && seen.contains("nap"),seen.toString());
                    if (HOME) host.check("latte-home", seen.containsAll(Arrays.asList("first-gifts","box","emerge","welcome","kitten-hud","inv-kitten",
                        "book-share-talk","book-share-pet","book-share-toy","book-share-drag","book-share-click",
                        "inv-distance","home-feather","crossdim-rescue","crossdim-home","guard"))
                        && !seen.contains("duet") && !seen.contains("soldier"), "Adoption and independent home visit");
                    else host.check("latte-arena", seen.containsAll(Arrays.asList("duet","hiss","pounce","gum","stagger",
                        "duet-retry","book-duet","book-withdrawn")), "Synchronized opponent and voluntary match controls");
                    if (LAKE) host.check("latte-shore", seen.contains("fishing-ready") && seen.contains("fishing") && seen.contains("fishing-wait") && seen.contains("fishing-catch") && seen.contains("fishing-home"),
                        "An ordinary fishing rod and a live bobber on a naturally generated lake");
                    host.check("latte-meals", seen.contains("snack") && seen.contains("book-bite") && seen.contains("book-feed")
                        && seen.contains("book-snacks") && seen.contains("book-coffee") && seen.contains("book-brew"),
                        "World snack, steak feeding, both extra tray tabs and a served sweet latte");
                    host.check("latte-day-night", PAGES.stream().allMatch(n -> seen.contains(n)
                        && seen.contains(n + "-night")), "Same " + PAGES.size() + " pages at night and after dawn");
                    host.check("latte-cursor-settings",seen.containsAll(Arrays.asList("book-cursor-off",
                        "book-cursor-keytap","book-cursor-mouse","book-cursor-bound","book-cursor-kitten",
                        "book-cursor-regular","book-cursor-looks","book-cursor-block-plain","book-cursor-block")),
                        "Actual settings controls and preview frames, no synthesized desktop input");
                    host.check("latte-cursor-actions",seen.containsAll(Arrays.asList("book-cursor-actions",
                        "book-cursor-try-scroll","book-cursor-try-nuzzle","book-cursor-try-chest")),
                        "Coffee roll, nuzzle and opened toy chest through their own action buttons");
                    host.check("latte-cursor-contact",seen.containsAll(Arrays.asList("book-cursor-kitten-hit",
                        "book-cursor-regular-hit","book-cursor-soldier-hit","book-cursor-block-hit","book-cursor-key-14-hit",
                        "book-cursor-key-28-hit","book-cursor-key-57-hit","book-cursor-key-42-hit",
                        "book-cursor-key-54-hit","book-cursor-key-64-hit","book-cursor-key-79-hit",
                        "book-cursor-key-112-hit","book-cursor-key-33-hit")),
                        "Four characters, four key groups, Return, Space, both Shifts, Backspace and hidden legends");
                    host.check("latte-cursor-isolation", cursorScenes.contains("book-settings")
                        && cursorScenes.contains("portrait-hud"),cursorScenes.toString());
                    host.check("latte-cursor-margins", margins.size() == 8
                        && Boolean.TRUE.equals(call(type(CLIENT+"LatteCursorMargins"),"splits")),margins.toString());
                    host.check("latte-cursor-motions", motions != null && motions.length > 0
                        && motionShots.size() == motions.length, motionShots.toString());
                    host.check("latte-cursor-pounce", motionShots.containsAll(Arrays.asList(
                        "jump-run","jump-charge","jump-rock","jump-sway","jump-charge-2","jump-rock-2","jump-sway-2",
                        "jump-charge-3","jump-rock-3","jump-sway-3","jump-flight","jump-land")),
                        "Same sweep at two speeds, three alternating hip cycles, takeoff and landing");
                    List<String> forms = HOME ? Arrays.asList("kitten","companion") : Arrays.asList("kitten","companion","soldier");
                    host.check("latte-conversations", forms.stream().allMatch(form -> seen.contains("book-greet-"+form) && seen.contains("book-talk-"+form)
                            && seen.contains("kitten".equals(form) ? "book-brew" : "book-brew-"+form))
                        && seen.contains("book-rotate"), "Real home portrait taps and coffee in " + forms);
                    host.check("latte-cursor", !inventory && seen.containsAll(Arrays.asList("inv-chat","inv-nei",
                        "inv-idle","inv-talk","inv-pet","inv-stick","inv-tease","inv-fed","inv-drag-fed",
                        "inv-remote","portrait-chat","portrait-remote","inv-chest","inv-chest-fed","inv-distributed",
                        "inv-edge","inv-edge-safe","inv-edge-fed","inv-split","inv-split-fed",
                        "inv-mixed","inv-right-slot","book-shortcut")) && (!HOME || seen.containsAll(Arrays.asList(
                        "inv-machine","inv-machine-talk","inv-machine-stick","inv-machine-nested","inv-machine-root",
                        "inv-machine-fed","inv-machine-returned","book-from-legacy","inv-mui2-occupied",
                        "inv-mui2-root","book-from-modern"))),
                        "Vanilla inventory, chest, NEI, chat, real held stacks and remote reply");
                    if (MATRIX) host.check("latte-viewports", seen.containsAll(PAGES)
                        && extra.size() == PAGES.size() * VIEWS.length + 2 * SLOT_VIEWS.length, extra.toString());
                    host.check("latte-meal-sync", mealIssues.isEmpty(),
                        mealIssues.isEmpty() ? "Steak confirmed on both client actors and handbook frames" : mealIssues.toString());
                    host.finish(null);
                }
            }
        }
        if (poll==null && host.ticks-lastPoll>=35
            && Files.isRegularFile(host.root.resolve("logs/gtit-testlab/"+host.businessRun+".json"))) {
            lastPoll=host.ticks;
            poll=UUID.randomUUID().toString();
            host.send("/miaotest gtit report --request "+poll);
        }
    }

    private static final class Viewport {
        final String locale;
        final int width, height, scale;

        Viewport(String locale, int width, int height, int scale) {
            this.locale = locale;
            this.width = width;
            this.height = height;
            this.scale = scale;
        }
    }

    private static Field setting(Object settings, String name, String srg) throws NoSuchFieldException {
        try { return settings.getClass().getField(name); }
        catch (NoSuchFieldException ignored) { return settings.getClass().getField(srg); }
    }

    /** Client tick resizes only Minecraft's framebuffer. The actual desktop, window and pointer are untouched. */
    private final class PageCapture {
        final String name;
        final Viewport[] views;
        final Object gui, settings, languages, font, originalLanguage, english;
        final Field language, scale;
        final int width, height, originalScale;
        final Object unicode, bidi;
        boolean switched, returned;
        int index, readyAt;
        long renderAfter;

        PageCapture(String name, Object gui) throws Exception {
            this.name = name;
            if ("book-frame-night".equals(name)) views = SLOT_VIEWS;
            else if ("book-frame".equals(name)) {
                views = Arrays.copyOf(VIEWS, VIEWS.length + SLOT_VIEWS.length);
                System.arraycopy(SLOT_VIEWS, 0, views, VIEWS.length, SLOT_VIEWS.length);
            } else views = VIEWS;
            this.gui = gui;
            settings = field(host.mc, "gameSettings|field_71474_y");
            language = setting(settings, "language", "field_74363_ab");
            scale = setting(settings, "guiScale", "field_74335_Z");
            width = (Integer) field(host.mc, "displayWidth|field_71443_c");
            height = (Integer) field(host.mc, "displayHeight|field_71440_d");
            originalScale = scale.getInt(settings);
            font = field(host.mc, "fontRenderer|field_71466_p");
            unicode = call(font, "getUnicodeFlag|func_82883_a");
            bidi = call(font, "getBidiFlag|func_78260_a");
            languages = call(host.mc, "getLanguageManager|func_135016_M");
            originalLanguage = call(languages, "getCurrentLanguage|func_135041_c");
            if (width != 1280 || height != 720 || originalScale != 2 || !localized("zh_CN"))
                throw new AssertionError("Unexpected base viewport on " + name);
            Object found = null;
            for (Object lang : (Iterable<?>) call(languages, "getLanguages|func_135040_d")) {
                if ("en_US".equals(code(lang))) found = lang;
            }
            if (found == null) throw new AssertionError("No en_US in active language manager");
            english = found;
        }

        String code(Object lang) throws Exception {
            return (String) call(lang, "getLanguageCode|func_135034_a");
        }

        boolean localized(String locale) throws Exception {
            String key = "gtit.latte.unavailable";
            String text = (String) call(type("net.minecraft.util.StatCollector"), "translateToLocal|func_74838_a", key);
            return locale.equals(language.get(settings))
                && locale.equals(code(call(languages, "getCurrentLanguage|func_135041_c")))
                && !text.isEmpty() && !key.equals(text)
                && text.codePoints().anyMatch(c -> c >= 0x3400 && c <= 0x9fff) == "zh_CN".equals(locale);
        }

        void selectLanguage(Object lang) throws Exception {
            language.set(settings, code(lang));
            call(languages, "setCurrentLanguage|func_135045_a", lang);
            // Reload translations only. A full resource refresh can restitch atlases and save options to disk.
            call(languages, "onResourceManagerReload|func_110549_a", call(host.mc, "getResourceManager|func_110442_L"));
        }

        boolean advance() throws Exception {
            if (returned) return true;
            if (readyAt != 0) return false;
            if (index == views.length) {
                restore();
                readyAt = host.ticks + 1;
                renderAfter = host.renderSerial + 1;
                return false;
            }
            Viewport view = views[index];
            if ("en_US".equals(view.locale) && !switched) {
                switched = true;
                selectLanguage(english);
                call(font, "setUnicodeFlag|func_78264_a", call(host.mc, "func_152349_b"));
                call(font, "setBidiFlag|func_78275_b", call(languages, "isCurrentLanguageBidirectional|func_135044_b"));
            }
            scale.setInt(settings, view.scale);
            call(host.mc, "resize|func_71370_a", view.width, view.height);
            readyAt = host.ticks + 4;
            renderAfter = host.renderSerial + 2;
            return false;
        }

        void capture() throws Exception {
            if (readyAt == 0 || host.ticks < readyAt || host.renderSerial < renderAfter) return;
            if (!verifiedFrame(name, gui)) return;
            if (index == views.length) {
                host.check("latte-" + name + "-restored",
                    gui == field(host.mc, "currentScreen|field_71462_r")
                        && (Integer) field(gui, "width|field_146294_l") == width / originalScale
                        && (Integer) field(gui, "height|field_146295_m") == height / originalScale,
                    "Restored handbook repainted and hit-tested before continuing the tour");
                returned = true;
                readyAt = 0;
                return;
            }
            Viewport view = views[index];
            String id = "latte-" + name + "-" + view.locale + "-" + view.width + "x" + view.height + "-s" + view.scale;
            if (gui != field(host.mc, "currentScreen|field_71462_r")
                || !name.equals(field(type(CORE + "LattePlaythrough"), "frame"))
                || !Boolean.TRUE.equals(call(type("com.cleanroommc.modularui.screen.ModularScreen"),
                    "isActive", "gtit", "latte_book")) || !localized(view.locale))
                throw new AssertionError("Stale handbook or language on " + id);
            for (boolean failed : (boolean[]) field(type(CLIENT + "LatteModels"), "FAILED"))
                if (failed) throw new AssertionError("Missing rig in " + id);
            int w = (Integer) field(gui, "width|field_146294_l");
            int h = (Integer) field(gui, "height|field_146295_m");
            host.captureFramebuffer(id + ".png");
            try (DataInputStream png = new DataInputStream(Files.newInputStream(host.out.resolve("screenshots/" + id + ".png")))) {
                boolean size = png.readLong() == 0x89504e470d0a1a0aL && png.readInt() == 13
                    && png.readInt() == 0x49484452 && png.readInt() == view.width && png.readInt() == view.height;
                host.check(id, size && scale.getInt(settings) == view.scale
                    && w == view.width / view.scale && h == view.height / view.scale && extra.add(id),
                    "Actual framebuffer and live " + view.locale + " handbook GUI " + w + "x" + h);
            }
            index++;
            readyAt = 0;
        }

        void restore() throws Exception {
            try {
                if (switched) {
                    selectLanguage(originalLanguage);
                    switched = false;
                }
            } finally {
                try {
                    call(font, "setUnicodeFlag|func_78264_a", unicode);
                    call(font, "setBidiFlag|func_78275_b", bidi);
                } finally {
                    scale.setInt(settings, originalScale);
                    call(host.mc, "resize|func_71370_a", width, height);
                }
            }
            if (!localized("zh_CN") || scale.getInt(settings) != originalScale
                || (Integer) field(host.mc, "displayWidth|field_71443_c") != width
                || (Integer) field(host.mc, "displayHeight|field_71440_d") != height
                || !unicode.equals(call(font, "getUnicodeFlag|func_82883_a"))
                || !bidi.equals(call(font, "getBidiFlag|func_78260_a")))
                throw new AssertionError("Could not restore original client settings on " + name);
        }
    }

    private boolean snackHud;

    private void restoreSnackHud() throws Exception {
        if (!snackHud) return;
        call(type(CORE+"LattePlaythrough"),"cleanFrame",false);
        snackHud = false;
    }

    private void abortCapture(Throwable failure) {
        if (inventory) {
            try {
                call(type(CLIENT+"LatteCompanionProbe"),"restore");
                inventory = false;
            } catch (Throwable restore) { failure.addSuppressed(restore); }
        }
        try { restoreSnackHud(); }
        catch (Throwable restore) { failure.addSuppressed(restore); }
        PageCapture active = page;
        page = null;
        if (active == null) return;
        try { active.restore(); }
        catch (Throwable restore) { failure.addSuppressed(restore); }
    }

    // A stop request may bypass the scenario's tick, e.g. when the host itself reaches its deadline.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void stopping(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (page == null && !snackHud && !inventory)
            || !(host.done || host.finishing)) return;
        Throwable interrupted = new IllegalStateException("Host interrupted handbook matrix");
        abortCapture(interrupted);
        if (interrupted.getSuppressed().length > 0) interrupted.printStackTrace();
    }

    private JsonObject response(String key) throws Exception {
        Path path=host.root.resolve("logs/miao-testlab/"+key+".json");
        if (!Files.isRegularFile(path)) return null;
        return new JsonParser().parse(new String(Files.readAllBytes(path),StandardCharsets.UTF_8)).getAsJsonObject();
    }

    /** Real key binding and MUI callbacks, spaced beyond the server's three-tick action limiter. */
    private boolean respond() throws Exception {
        Class<?> tour = type(CORE+"LattePlaythrough");
        String sequence = (String) field(tour,"inputs");
        if (sequence.isEmpty()) return true;
        String[] keys = sequence.split(",");
        String key = keys[command];
        if ("box".equals(key)) inventory = true;
        if ("open".equals(key)) {
            if (field(host.mc,"currentScreen|field_71462_r")!=null) return false;
            Object binding = field(type(CLIENT+"LatteClient"),"BOOK");
            // A host may also bind L to another mod. Only request a press on Latte's own binding.
            java.lang.reflect.Field presses;
            try { presses = binding.getClass().getDeclaredField("pressTime"); }
            catch (NoSuchFieldException e) { presses = binding.getClass().getDeclaredField("field_151474_i"); }
            presses.setAccessible(true);
            presses.setInt(binding,1);
            FMLCommonHandler.instance().bus().post(new InputEvent.KeyInputEvent());
        } else if ("inv:stale".equals(key)) {
            call(type(CLIENT+"LatteCompanionProbe"),"stale",field(type(CLIENT+"LatteCompanion"),"sequence"));
        } else if (key.startsWith("inv:mixed:")) {
            Class<?> companion = type(CLIENT+"LatteCompanion");
            Object serial = field(companion,"sequence");
            if (!Boolean.TRUE.equals(call(tour,"press",key))) return false;
            if (!serial.equals(field(companion,"sequence")) || field(companion,"pending") != null)
                throw new AssertionError("A second mouse button sent a portrait offer during a native drag");
        } else if (!Boolean.TRUE.equals(call(tour,"press",key))) return false;
        if ("inv:finish".equals(key)) inventory = false;
        System.out.println("[GTIT-LATTE-INPUT] "+pending+" -> "+key);
        nextInput=host.ticks+6;
        return ++command==keys.length;
    }

    // Render ticks may run without drawing the GUI. Forge posts this after MUI2's custom draw in Pre.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void painted(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (!host.enabled || host.done || host.finishing
            || (!waiting.startsWith("book") && !waiting.startsWith("inv-"))) return;
        try {
            paintedGui = field(event, "gui");
        } catch (Throwable failure) {
            abortCapture(failure);
            host.finish(failure);
        }
    }

    /** Check the live client mirror separately from the server-side equipment assertions. */
    private void verifyPack(String frame) throws Exception {
        boolean full = "book-gear".equals(frame);
        if (!full && !"book-empty".equals(frame)) return;
        Object player = field(host.mc,"thePlayer|field_71439_g");
        Object pack = field(player,"openContainer|field_71070_bA");
        Class<?> layout = type(CORE+"LattePack");
        int slots = (Integer) call(pack,"getSlots");
        int start = (Integer) field(layout,"CARGO"), end = (Integer) field(layout,"CARGO_END");
        int offhand = (Integer) field(layout,"OFFHAND"), ammo = (Integer) field(layout,"AMMO");
        if (slots != 44 || end - start != 27 || offhand + 1 != slots) throw new AssertionError("Bad client pack layout");
        Set<Object> charms = new LinkedHashSet<>();
        for (int i = 0; i < slots; i++) {
            Object stack = call(pack,"getStackInSlot",i);
            if ((stack != null) != (full && (i < start || i >= end)))
                throw new AssertionError("Unexpected client slot "+i+" on "+frame);
            if (stack == null) continue;
            int size = (Integer) field(stack,"stackSize|field_77994_a");
            if (size != (i == ammo ? 24 : 1)) throw new AssertionError("Unexpected client count in "+i);
            Object item = call(stack,"getItem|func_77973_b");
            if (i == offhand && !type(CORE+"LatteShield").isInstance(item))
                throw new AssertionError("Expected an equipped shield");
            if (Boolean.TRUE.equals(call(layout,"isCharmSlot",i))
                && (!type(CORE+"LatteCharm").isInstance(item) || !charms.add(item)))
                throw new AssertionError("Expected distinct charms");
        }
        host.check("latte-client-"+frame, charms.size() == (full ? 8 : 0),
            "Real client mirror, 44 slots, 27 empty cargo positions, distinct charms="+charms.size());
    }

    /** Record why a modded native screen has (or lacks) room without touching buttons, the pointer or HUD flags. */
    private void portraitLayout(String name, Object gui, Object state) throws Exception {
        Object player = field(host.mc, "thePlayer|field_71439_g");
        Object window = field(player, "openContainer|field_71070_bA");
        Object settings = field(host.mc, "gameSettings|field_71474_y");
        Class<?> portrait = type(CLIENT + "LatteCompanion");
        int width = (Integer) field(gui, "width|field_146294_l");
        int height = (Integer) field(gui, "height|field_146295_m");
        int left = (Integer) call(gui, "getGuiLeft");
        int w = (Integer) call(gui, "getXSize");
        int h = (Integer) call(gui, "getYSize");
        boolean effects = !((java.util.Collection<?>) call(player, "getActivePotionEffects|func_70651_bq")).isEmpty();
        int edge = left > (width - w) / 2 && effects && "inv-idle".equals(name) ? left - 124 : left;
        Object fit = call(portrait, "fit", height, 5, edge - 7, height - 28);
        System.out.println("[GTIT-LATTE-LAYOUT] " + name + " screen=" + gui.getClass().getName() + " " + width + "x" + height
            + " left=" + left + " size=" + w + "x" + h + " effects=" + effects + " fit=" + fit
            + " bounds=" + call(portrait, "bounds", gui) + " mounted=" + field(state, "mounted")
            + " supported=" + call(type(CORE + "LatteHandOffer"), "supports", player)
            + " window=" + field(window, "windowId|field_75152_c") + " self="
            + (window == field(player,"inventoryContainer|field_71069_bz")) + " same="
            + (window == field(gui, "inventorySlots|field_147002_h")));
        for (Object button : (List<?>) call(gui, "getButtonList")) {
            if (!Boolean.TRUE.equals(field(button,"visible|field_146125_m"))) continue;
            int bx = (Integer) field(button, "xPosition|field_146128_h");
            int by = (Integer) field(button, "yPosition|field_146129_i");
            int bw = (Integer) field(button, "width|field_146120_f");
            int bh = (Integer) field(button, "height|field_146121_g");
            if (fit!=null && Boolean.TRUE.equals(call(fit,"covers",bx,by,bw,bh)))
                System.out.println("[GTIT-LATTE-LAYOUT] collision=" + button.getClass().getName()
                    + " at " + bx + "," + by + " " + bw + "x" + bh);
        }
        System.out.println("[GTIT-LATTE-LAYOUT] hudOff=" + field(settings,"hideGUI|field_74319_N")
            + " debug=" + field(settings,"showDebugInfo|field_74330_P")
            + " touch=" + field(settings,"touchscreen|field_85185_A")
            + " core=" + call(type("com.miaokatze.miaokatzecore.client.camera.WorldCameras"), "currentOwnerId")
            + " mui=" + call(type("com.cleanroommc.modularui.screen.ModularScreen"),"getCurrent"));
    }

    private String lastCameraSample = "";

    private static Object displayActive() {
        try {
            Class<?> display;
            try {
                display = type("org.lwjglx.opengl.Display");
            } catch (ClassNotFoundException absent) {
                display = type("org.lwjgl.opengl.Display");
            }
            return call(display, "isActive");
        } catch (Exception | LinkageError unavailable) {
            return "unknown";
        }
    }

    /** Read the displayed frame, not just a lease or the independent HUD totem timer. */
    private void sampleCamera(String scene) {
        try {
            String base = "com.miaokatze.miaokatzecore.client.camera.";
            Object world = field(host.mc, "theWorld|field_71441_e");
            Object owner = call(type(base + "WorldCameras"), "currentOwnerId");
            Object shown = call(type(base + "WorldCameraHooks"), "frame", "gtit:latte", world);
            Object state = call(type(CLIENT + "LatteClient"), "view");
            String sample = scene + " totem=" + field(type(CLIENT + "LatteTotem"), "age")
                + " setting=" + (state == null ? null : field(state, "camera"))
                + " focus=" + field(host.mc, "inGameHasFocus|field_71415_G")
                + " display=" + displayActive()
                + " owner=" + owner + " displayed=" + (shown != null);
            if (!sample.equals(lastCameraSample)) {
                System.out.println("[GTIT-LATTE-CAMERA] " + sample);
                lastCameraSample = sample;
            }
        } catch (Exception | LinkageError error) {
            if (!"failed".equals(lastCameraSample)) System.out.println("[GTIT-LATTE-CAMERA] unavailable " + error);
            lastCameraSample = "failed";
        }
    }

    private boolean verifiedFrame(String name, Object gui) throws Exception {
        return gui != null && gui == paintedGui
            && Boolean.TRUE.equals(call(type(CORE + "LattePlaythrough"), "verifyFrame", name));
    }

    private int rescueAge = -1, rescueStart, peakImpact;
    private boolean rescueShader;

    /** Sample the effect's own clock. No server round trip, simulated game tick, or change of input focus. */
    private String rescueBeat() throws Exception {
        Class<?> effect = type(CLIENT + "LatteTotem");
        int age = (Integer)field(effect, "age");
        rescueShader |= Boolean.TRUE.equals(call(effect, "shaderUsed"));
        if (age >= 6 && age < 26)
            peakImpact = Math.max(peakImpact, (Integer)call(effect, "worldImpact"));
        if (age < 0 && rescueAge < 0) {
            if (host.ticks - since > 45) throw new AssertionError("No client activation after the rescue");
            return null;
        }
        if (rescueAge < 0) rescueStart = (Integer)field(type(CLIENT+"LatteClient"), "clock") - age;
        if (age >= 0 && age < rescueAge) throw new AssertionError("Rescue effect restarted at " + age);
        if (age >= 0) rescueAge = age;
        if (!seen.contains("activation")) return beat("activation", age, 2, 4);
        if (!seen.contains("rescue")) return beat("rescue", age, 7, 9);
        if (!seen.contains("knight")) return beat("knight", age, 14, 16);
        if (age >= 44 || age < 0) {
            int lifetime = (Integer)field(type(CLIENT+"LatteClient"), "clock") - rescueStart;
            if (lifetime < 44) throw new AssertionError("Rescue ended early after " + lifetime + " client ticks");
            String audio = (String)call(type(CLIENT+"LatteCursorProbe"), "checkSounds");
            host.check("latte-totem-audio", true, audio);
            boolean expected = (Boolean)call(type(CLIENT+"LatteCursorProbe"), "shaderExpected");
            host.check("latte-totem-shader", expected == rescueShader,
                "Expected shader=" + expected + " observed=" + rescueShader);
            host.check("latte-totem-impact", peakImpact > 0,
                "Observed impact count=" + peakImpact + " shader=" + rescueShader + " lastAge=" + rescueAge
                + " lifetime=" + lifetime);
            pending = "rescue";
        }
        return null;
    }

    private String beat(String name, int age, int low, int high) {
        if (age < 0 || age > high)
            throw new AssertionError("Missed " + name + " at ticks " + low + ".." + high + ", age=" + age);
        return age >= low ? name : null;
    }

    /** Inspect the existing renderer, including its game clock. A cached portrait from an old tick cannot pass. */
    private static String mountedPose(Object state, Object live) throws Exception {
        Class<?> models = type(CLIENT+"LatteModels");
        Object slot = field(models,"PORTRAIT");
        Object instance = field(slot,"instance");
        if (instance == null || !Boolean.TRUE.equals(field(slot,"submitted")))
            throw new AssertionError("No mounted portrait submitted");
        Object motion = call(instance,"pose");
        Object portrait = field(motion,"active");
        Object world = call(live,"pose");
        long last = (Long)field(motion,"last");
        int style = (Integer)field(slot,"style");
        String observed = " mounted="+field(state,"mounted")+" worldPose="+world+" portraitPose="+portrait
            +" portraitStyle="+style+" portraitClock="+last;
        if (!Boolean.TRUE.equals(field(state,"mounted")) || world != field(state,"pose") || portrait != world
            || style != ((Enum<?>)field(state,"appearance")).ordinal()
            || last < (Long)call(models,"clock",0F) || last > (Long)call(models,"clock",1F))
            throw new AssertionError("Mounted portrait did not render the current world pose:"+observed);
        return observed;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void paintedHud(RenderGameOverlayEvent.Post event) {
        if (event.type == RenderGameOverlayEvent.ElementType.HOTBAR) paintedHud = true;
    }

    /** Unlocking the inventory can put an achievement across the portrait until the chat line fades. */
    private boolean portraitReady(Object state) throws Exception {
        if (!paintedHud) return false;
        if (!Boolean.TRUE.equals(field(state,"mounted"))) throw new AssertionError("Unmounted during "+waiting);
        if (!Boolean.TRUE.equals(call(type(CLIENT+"LatteClient"),"hudRoom"))) {
            if (hudBlockedAt < 0) hudBlockedAt = host.ticks;
            if (host.ticks - hudBlockedAt > 200)
                throw new AssertionError("No room for the mounted portrait after a full chat lifetime on "+waiting);
            return false;
        }
        if (hudBlockedAt >= 0) {
            System.out.println("[GTIT-LATTE-HUD] "+waiting+" chatWaitTicks="+(host.ticks - hudBlockedAt));
            hudBlockedAt = -1;
        }
        return true;
    }

    /** A real hotbar repaint separates any two samples, including the final ordinary kitten frame. */
    private boolean motion(Object state, Object live) throws Exception {
        if (!portraitReady(state) || call(live,"pose") != field(state,"pose")) return false;
        Class<?> probe = type(CLIENT+"LatteCursorProbe");
        if (motions == null) motions = (String[])call(probe,"motionFrames");
        if (motionShots.size() == motions.length) return true;
        String shot = motions[motionShots.size()];
        String id = "latte-cursor-motion-"+shot;
        String mounted = mountedPose(state,live);
        String data = (String)call(probe,"motion",shot);
        if (!mounted.equals(mountedPose(state,live))) throw new AssertionError("Changed portrait on "+id);
        if (data == null) return false;
        String observed = data + mounted;
        System.out.println("[GTIT-LATTE-CURSOR-MOTION] "+id+" "+observed);
        host.captureFramebuffer(id+".png");
        host.check(id,Files.isRegularFile(host.out.resolve("screenshots/"+id+".png")) && motionShots.add(shot),observed);
        return false;
    }

    /** Capture one prop pass per GUI repaint. Leave each normal inventory image for its own untouched frame. */
    private boolean margin(String scene) throws Exception {
        boolean inventory = "inv-nei".equals(scene) || "inv-idle".equals(scene);
        if (!inventory && !"book-settings".equals(scene) && !"inv-stick".equals(scene)) return true;
        String[] phases = inventory ? new String[]{"idle","open","drag"}
            : new String[]{"book-settings".equals(scene) ? "mui" : "carried"};
        for (String stage : phases) {
            String id = "latte-cursor-margin-"+(inventory ? ("inv-nei".equals(scene) ? "nei-" : "plain-") : "")+stage;
            if (margins.contains(id)) continue;
            String detail = (String)call(type(CLIENT+"LatteCursorMargins"),"capture",stage);
            System.out.println("[GTIT-LATTE-CURSOR-MARGIN] "+id+" "+detail);
            if (inventory) host.captureFramebuffer(id+".png");
            host.check(id,!inventory || Files.isRegularFile(host.out.resolve("screenshots/"+id+".png")),detail);
            margins.add(id);
            return !inventory;
        }
        return true;
    }

    private long tapTime;
    private int attempts;

    /** Only retry if the renderer produced no frame in the contact interval. A rejected action must fail. */
    private boolean contact(String name) throws Exception {
        if (paintedGui == null || field(host.mc,"currentScreen|field_71462_r") != paintedGui) return false;
        boolean action = name.startsWith("book-cursor-try-");
        if (tapTime == 0) {
            if (host.ticks < nextInput) return false;
            String button = "book-cursor-mouse".equals(name) ? "cursor-preview" : "cursor-try";
            if (action) button = name.substring("book-".length());
            if (name.startsWith("book-cursor-key-")) {
                button = name.substring("book-".length(), name.length() - "-hit".length());
                // A missed contact window may have left this toggle selected.
                if (attempts > 0 && !Boolean.TRUE.equals(call(type(CORE+"LattePlaythrough"),"press","cursor-clear-keys")))
                    throw new AssertionError("Could not retry " + button);
            }
            if (!Boolean.TRUE.equals(call(type(CORE+"LattePlaythrough"),"press",button)))
                throw new AssertionError("No preview press for " + name);
            tapTime = System.nanoTime();
            attempts++;
            nextInput = host.ticks + 6;
            return false;
        }
        long elapsed = System.nanoTime() - tapTime;
        long start = !action ? 68 : name.endsWith("-scroll") ? 150 : name.endsWith("-nuzzle") ? 230 : 285;
        long end = !action ? 140 : name.endsWith("-scroll") ? 345 : name.endsWith("-nuzzle") ? 510 : 465;
        if (elapsed < start * 1_000_000L) return false;
        if (action && elapsed <= end * 1_000_000L && !Boolean.TRUE.equals(call(type(CLIENT+"LatteCursorProbe"),
            "actionReady",name.substring("book-cursor-".length())))) return false;
        System.out.println("[GTIT-LATTE-CONTACT] " + name + " attempt=" + attempts + " ns=" + elapsed);
        if (elapsed <= end * 1_000_000L) return true;
        if (attempts == 3) throw new AssertionError("Lost contact window on " + name);
        tapTime = 0;
        return false;
    }

    @SubscribeEvent
    public void render(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            paintedGui = null;
            paintedHud = false;
            return;
        }
        if (host.done || host.finishing || !host.enabled || host.businessRun==null || pending!=null
            || event.phase!=TickEvent.Phase.END) return;
        try {
            if (page != null) {
                page.capture();
                return;
            }
            String name=(String)field(type(CORE+"LattePlaythrough"),"frame");
            if (name.isEmpty() || (seen.contains(name) && !"rescue".equals(name))) return;
            if ("rescue".equals(name) || "crossdim-rescue".equals(name)) sampleCamera(name);
            boolean landmark="court".equals(name)||"terrace".equals(name)||"stairs".equals(name);
            if (!name.equals(waiting)) {
                if (landmark || "snack".equals(name)) call(type(CORE+"LattePlaythrough"),"cleanFrame",true);
                snackHud = "snack".equals(name);
                waiting=name;
                since=host.ticks;
                tapTime=0;
                attempts=0;
                if (!"rescue".equals(name) && !"emerge".equals(name)) return;
            }
            boolean rescuing = "rescue".equals(name);
            if (rescuing) {
                name = rescueBeat();
                if (name == null) return;
            } else if ("book-feed".equals(name)) {
                // A meal is one action. Render both beats against its local clock, just like the rescue.
                // A terrain tick on the integrated server can outlast the whole caption between two requests.
                Object reply=field(type(CLIENT+"LatteClient"),"BUBBLE");
                if (!"FEED".equals(String.valueOf(field(reply,"current")))
                    || !Boolean.TRUE.equals(call(type(CLIENT+"LatteClient"),"bookReplyVisible"))) {
                    if (host.ticks-since>30) throw new AssertionError("No visible reply to the steak");
                    return;
                }
                int age=(Integer)field(reply,"age");
                if (!seen.contains("book-bite")) {
                    if (age<6) return;
                    name="book-bite";
                } else if (age<Math.max(14,firstBite+4)) return;
            } else if ("book-cursor-keytap".equals(name) || "book-cursor-mouse".equals(name)
                || name.startsWith("book-cursor-try-")
                || name.startsWith("book-cursor-") && name.endsWith("-hit")) {
                if (!contact(name)) return;
            } else if (!"emerge".equals(name) && host.ticks-since < ("guard".equals(name) ? 2 : 4)) return;
            if ("book-memory".equals(name) && mealTiming != null) return;
            if(landmark){
                String file="latte-"+name+".png";
                try { host.captureFramebuffer(file); } finally { call(type(CORE+"LattePlaythrough"),"cleanFrame",false); }
                host.check("latte-"+name, Files.isRegularFile(host.out.resolve("screenshots/"+file)) && panorama,
                    "Owned natural battlefield, actual world camera");
                seen.add(name);
                pending=name;
                return;
            }
            if ("box".equals(name) || "first-gifts".equals(name)) {
                if ("first-gifts".equals(name)) {
                    inventory = true;
                    if (!Boolean.TRUE.equals(call(type(CORE+"LattePlaythrough"), "firstGifts"))) return;
                }
                String file = "latte-"+name+".png";
                host.captureFramebuffer(file);
                host.check("latte-"+name, Files.isRegularFile(host.out.resolve("screenshots/"+file)),
                    "First login and placement using the real hotbar");
                seen.add(name);
                pending=name;
                return;
            }
            if (name.startsWith("fishing")) {
                String problem=(String)call(type(CLIENT+"LatteCompanionProbe"),"shore",name);
                if(problem!=null){
                    if(host.ticks-since>28) {
                        host.captureFramebuffer("latte-shore-diagnostic.png");
                        throw new AssertionError("Shore mismatch "+name+": "+problem);
                    }
                    return;
                }
            }
            Object state=field(type(CLIENT+"LatteClient"),"view");
            if (state==null) return;
            Object published = call(type(CORE+"LatteChannel"), "current");
            if (state != published)
                throw new AssertionError("Handbook and rendered owner state disagree in " + name);
            Object gui=field(host.mc,"currentScreen|field_71462_r");
            if ("portrait-chat".equals(name)) call(type(CLIENT+"LatteCompanionProbe"),"checkLine");
            if (name.startsWith("book")) {
                if (!verifiedFrame(name, gui)) return;
                if ("book-pat".equals(name) && (!field(state,"minutes").equals(70)
                    || !field(state,"care").equals(1) || !field(state,"memories").equals(0))) return;
                if ("book-memory".equals(name) && (!field(state,"minutes").equals(10)
                    || !field(state,"care").equals(0) || !field(state,"lastMemory").equals(3)
                    || !field(state,"memories").equals(1) || !field(state,"experience").equals(5)
                    || !field(state,"bond").equals(51))) return;
            } else if (name.startsWith("inv-")) {
                Object book = field(type(CLIENT+"LatteClient"),"BOOK");
                if (gui != null && gui == paintedGui && ("inv-idle".equals(name) || "inv-nei".equals(name)
                    || "inv-chest".equals(name) || "inv-machine".equals(name) || "inv-machine-root".equals(name)
                    || "inv-mui2-occupied".equals(name) || "inv-mui2-root".equals(name))) {
                    try { portraitLayout(name, gui, state); }
                    catch (ReflectiveOperationException missing) {
                        System.out.println("[GTIT-LATTE-LAYOUT] " + missing);
                    }
                }
                if (gui == null || gui != paintedGui ||
                    !Boolean.TRUE.equals(call(type(CLIENT+"LatteCompanionProbe"),"verify",name,
                        call(book,"getKeyCode|func_151463_i")))) return;
            } else if (gui!=null) return;
            Object bubble = field(type(CLIENT+"LatteClient"),"BUBBLE");
            boolean queued = Boolean.TRUE.equals(call(bubble,"bookReply"));
            boolean visible = Boolean.TRUE.equals(call(type(CLIENT+"LatteClient"),"bookReplyVisible"));
            if ("home-feather".equals(name) &&
                (!Boolean.TRUE.equals(call(bubble,"worldReply")) || !Boolean.TRUE.equals(call(bubble,"active"))
                 || !Boolean.FALSE.equals(field(state,"mounted")) || !Boolean.TRUE.equals(field(state,"together"))))
                throw new AssertionError("Missing unmounted world reply");
            if ("book-muted".equals(name) && (!visible || Boolean.TRUE.equals(field(bubble,"audible"))))
                throw new AssertionError("Expected a visible silent reply on " + name);
            if (queued && (!visible || gui==null))
                throw new AssertionError("Stale handbook reply on " + name);
            // Capture the complete typewritten caption on social frames, without delaying bite or totem timing.
            if (name.startsWith("book-talk-") || "inv-tease".equals(name) || "book-share-talk".equals(name)
                || "inv-machine-talk".equals(name) || "home-feather".equals(name)) {
                if (Boolean.TRUE.equals(call(bubble, "active"))) {
                    Object timing = field(bubble,"timing");
                    int age = (Integer) field(bubble,"age");
                    int end = (Integer) call(timing,"length") - 1;
                    if (queued) {
                        int count = ((String[]) field(bubble,"lines")).length;
                        if (!call(timing,"bookLine",age,count).equals(count-1)) return;
                    }
                    if (age < 0 || !call(timing,"letters",age).equals(call(timing,"letters",end))) return;
                }
            }
            if (visible) System.out.println("[GTIT-LATTE-REPLY] " + name + " age=" + field(bubble,"age"));
            for (boolean failed:(boolean[])field(type(CLIENT+"LatteModels"),"FAILED"))
                if (failed) throw new AssertionError("Missing rig in "+name);
            Class<?> actor = type(CORE+"LatteActor");
            Object world=field(host.mc,"theWorld|field_71441_e");
            Object live = call(world,"getEntityByID|func_73045_a",field(state,"actor"));
            if (!actor.isInstance(live)) return;
            if ("emerge".equals(name)) {
                opening(state, live);
                return;
            }
            if ("kitten".equals(name) && !motion(state, live)) return;
            String foe = "duet".equals(name) || "duet-retry".equals(name) ? "YOWL"
                : "hiss".equals(name) ? "HISS" : "pounce".equals(name) ? "POUNCE"
                : "gum".equals(name) ? "CHEW" : "stagger".equals(name) ? "STAGGER" : null;
            if (foe != null) {
                String pose = field(state,"foePose").toString();
                int remaining = (Integer) field(state,"foeTicks");
                if (!foe.equals(pose) || remaining < 1 || !"DUET".equals(field(state, "trial").toString())) {
                    if (host.ticks-since>13) throw new AssertionError("Expected "+foe+", got "+pose+" / "+remaining);
                    return;
                }
                System.out.println("[GTIT-LATTE-DUEL] "+name+" "+pose+" left="+remaining+" hp="+field(state,"health"));
            }
            if ("crossdim-rescue".equals(name)) {
                if (!"RESCUE".equals(call(live,"pose").toString())) return;
                Class<?> effect = type(CLIENT+"LatteTotem");
                int age = (Integer)field(effect,"age");
                if (age < 0) {
                    if (host.ticks-since>18) throw new AssertionError("No cross-dimensional rescue");
                    return;
                }
                boolean reduced = (Boolean)call(type(CLIENT+"LatteCursorProbe"),"reduced");
                boolean shader = (Boolean)call(effect,"shaderUsed");
                int impact = (Integer)call(effect,"worldImpact");
                String camera = "com.miaokatze.miaokatzecore.client.camera.";
                boolean shown = call(type(camera+"WorldCameraHooks"),"frame","gtit:latte",world)!=null;
                host.check("latte-totem-reduced", reduced && !shader && impact == 0 && !shown,
                    "Reduced motion="+reduced+" age="+age+" shader="+shader+" impact="+impact+" camera="+shown);
            }
            if ("guard".equals(name)) {
                Object pose = call(live, "pose");
                int age = (Integer)field(type(CLIENT+"LatteTotem"), "age");
                if ("RESCUE".equals(pose.toString()) || age >= 0 ||
                    (Boolean)call(type(CLIENT+"LatteCursorProbe"),"reduced"))
                    throw new AssertionError("Unexpected totem during ordinary guard: age="+age+" pose="+pose);
                System.out.println("[GTIT-LATTE-GUARD] pose="+pose+" view="+field(state,"pose")+" totem="+age);
            }
            if (rescuing) {
                Object pose = call(live, "pose");
                if (!"RESCUE".equals(pose.toString()) || !pose.equals(field(state,"pose"))) return;
                System.out.println("[GTIT-LATTE-RESCUE] " + name + " age=" + rescueAge + " pose=" + pose
                    + " view=" + field(state,"pose") + " shader=" + rescueShader + " impact=" + peakImpact + " id=" + field(state,"actor"));
            }
            if ("welcome".equals(name)) {
                if (!"HELLO".equals(call(live, "pose").toString())) return;
                if (!"WELCOME".equals(String.valueOf(field(bubble, "current")))) return;
                if ((Integer)field(bubble, "age") < 32) return;
            }
            if ("nap".equals(name) && !"NAP".equals(call(live,"pose").toString())) return;
            if ("home-seat".equals(name) || "nap".equals(name)) {
                call(type(CLIENT+"LatteCompanionProbe"),"quiet",name);
            }
            verifyPack(name);
            // Keep the original frame even if the serving is missing. Report both time samples after the rest of the tour.
            if ("book-bite".equals(name) || "book-feed".equals(name)) {
                java.util.Queue<?> inbox = (java.util.Queue<?>) field(type(CORE+"LatteChannel"), "INBOX");
                Object inboxHead = inbox.peek();
                int clock = ((Number)field(type(CLIENT+"LatteClient"), "clock")).intValue();
                int applied = ((Number)field(type(CLIENT+"LatteClient"), "received")).intValue();
                if ("book-bite".equals(name)) {
                    if (!"FEED".equals(String.valueOf(field(bubble,"current"))))
                        throw new AssertionError("The meal did not start its own reply");
                    mealTiming = field(bubble,"timing");
                    mealLength = (Integer)call(mealTiming,"length");
                    firstBite = (Integer) field(bubble,"age");
                    mealStarted = clock - firstBite;
                    checkMealLine();
                }
                String detail = name+" actor="+call(live,"pose")+" item="+call(live,"serving")
                    +" view="+field(published,"pose")+" item="+field(published,"serving")+" age="+field(bubble,"age")
                    +" drawn="+field(state,"pose")+" phase="+field(state,"posePhase")+" sinceApplied="+(clock-applied)
                    +" identical="+(state==published)+" inbox="+inbox.size()+" next="
                    +(inboxHead == null ? "none" : field(inboxHead,"pose")+"/"+field(inboxHead,"serving"))
                    +" server="+field(type(CORE+"LattePlaythrough"),"mealTelemetry");
                boolean matches = Boolean.TRUE.equals(call(type(CORE+"LattePlaythrough"),"eating",name,live,state));
                System.out.println("[GTIT-LATTE-MEAL] "+detail+" steak="+matches);
                if (!matches) mealIssues.add(detail);
            }
            if (("snack".equals(name) || name.startsWith("book-brew"))
                && !Boolean.TRUE.equals(call(type(CORE+"LattePlaythrough"),"eating",name,live,state))) {
                if (host.ticks-since > 20) throw new AssertionError("Missing synchronized serving on "+name);
                return;
            }
            if (!margin(name)) return;
            if (("book-settings".equals(name) || "portrait-hud".equals(name)) && !cursorScenes.contains(name)) {
                boolean hud = "portrait-hud".equals(name);
                if (hud && !portraitReady(state)) return;
                if (hud && call(live,"pose") != field(state,"pose") && host.ticks-since < 12) return;
                String mounted = hud ? mountedPose(state,live) : "";
                String observed = (String) call(type(CLIENT+"LatteCursorProbe"), "cursorIsolation", hud);
                if (hud && !mounted.equals(mountedPose(state,live)))
                    throw new AssertionError("The cursor changed the mounted pose");
                if (observed == null) return;
                observed += mounted;
                String id = "latte-cursor-"+(hud ? "hud" : "mui")+(observed.startsWith("direct ") ? "-direct" : "-live");
                System.out.println("[GTIT-LATTE-CURSOR-ISOLATION] "+id+" "+observed);
                host.captureFramebuffer(id+".png");
                host.check(id, Files.isRegularFile(host.out.resolve("screenshots/"+id+".png")), observed);
                cursorScenes.add(name);
                // Keep the normal frame separate, after Minecraft has rendered it again without our sample.
                return;
            }
            String file="latte-"+name+".png";
            try { host.captureFramebuffer(file); } finally { restoreSnackHud(); }
            host.check("latte-"+name,Files.isRegularFile(host.out.resolve("screenshots/"+file)),
                "Client entity + actual framebuffer, form="+field(state,"form")+", trial="+field(state,"trial"));
            seen.add(name);
            if (MATRIX && (PAGES.contains(name) || "book-frame-night".equals(name))) page = new PageCapture(name, gui);
            else if (!rescuing && !"book-bite".equals(name)) pending = name;
        } catch (Throwable failure) {
            abortCapture(failure);
            host.finish(failure);
        }
    }
}
