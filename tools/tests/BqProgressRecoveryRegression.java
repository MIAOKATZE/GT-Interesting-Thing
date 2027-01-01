package com.miaokatze.gtit.crossmod.bq;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.event.world.WorldEvent;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.miaokatze.gtit.util.ServerTaskScheduler;

import betterquesting.api.properties.NativeProps;
import betterquesting.api.storage.BQ_Settings;
import betterquesting.api.utils.NBTConverter;
import betterquesting.api2.utils.BQThreadedIO;
import betterquesting.handlers.SaveLoadHandler;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.QuestInstance;
import betterquesting.questing.QuestLine;
import betterquesting.questing.QuestLineDatabase;
import betterquesting.questing.QuestLineEntry;
import betterquesting.questing.tasks.TaskRegistry;
import bq_standard.tasks.TaskCheckbox;
import bq_standard.tasks.factory.FactoryTaskCheckbox;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Native BQ completion/claim/task recovery through the complete production inject entry point. */
public final class BqProgressRecoveryRegression {

    private static final long HIGH = 5139813699862659072L;
    private static final String ROOT = "assets/gtit/bqquests/";
    private static final UUID MIAO_QUEST = new UUID(5569054221778550784L, 1);
    private static final UUID QUEST = new UUID(HIGH, 1);
    private static final String CURRENT_STAMP = "{\"version\":\"test-same\",\"definitionRevision\":3}";
    private static final UUID UNLISTED = new UUID(HIGH, 99);
    private static final UUID FOREIGN = new UUID(12, 34);
    private static final UUID PLAYER = new UUID(123, 456);
    private static final Method LOAD_PLAYER = playerLoader();
    private static Path work;
    private static int checks;
    private static int failures;

    public static void main(String[] args) throws Exception {
        work = Paths.get(args[0]);
        try {
            net.minecraft.init.Bootstrap.func_151354_b();
            TaskRegistry.INSTANCE.register(FactoryTaskCheckbox.INSTANCE);
            TaskRegistry.INSTANCE.register(bq_standard.tasks.factory.FactoryTaskRetrieval.INSTANCE);
            TaskRegistry.INSTANCE.register(bq_standard.tasks.factory.FactoryTaskCrafting.INSTANCE);
            BqCompat.detect();
            check("commit verifier runs after native BQ save priority",
                BqQuestInjector.CommitVerifier.class.getMethod("saved", WorldEvent.Save.class)
                    .getAnnotation(SubscribeEvent.class).priority() == EventPriority.LOWEST);
            writeResources();
            ownedCommit();
            deferredCommit();
            recreate(false);
            recreate(true);
            precedence(false);
            precedence(true);
            retained(false, false);
            retained(true, false);
            retained(false, true);
            retained(true, true);
            retainedOwnedDuringRecovery(false, false);
            retainedOwnedDuringRecovery(true, false);
            retainedOwnedDuringRecovery(false, true);
            retainedOwnedDuringRecovery(true, true);
            unrelated(FOREIGN, false);
            unrelated(FOREIGN, true);
            prunedOwned();
            mixedOwnershipRestart();
            chapterOrderRestart();
            missingStampRetained();
            malformedStampRetained();
            failedStampNonfatal();
            sameVersionDefinitionCommit();
            mixedUnknown();
            fresh();
            migration(true);
            migration(false);
            partialOnly("checkbox");
            partialOnly("retrieval");
            partialOnly("crafting");
            check("server-start injection never broadcasts",
                betterquesting.network.handlers.NetSettingSync.sends == 0
                    && betterquesting.network.handlers.NetQuestSync.sends == 0
                    && betterquesting.network.handlers.NetChapterSync.sends == 0);
            System.out.println("RESULT checks=" + checks + " failures=" + failures);
            if (failures != 0) throw new AssertionError(failures + " recovery contract failures");
        } finally {
            betterquesting.api2.utils.BQThreadedIO.INSTANCE.shutdown();
            betterquesting.api2.utils.BQThreadedIO.DISK_IO.shutdown();
        }
    }

    private static void recreate(boolean legacy) throws Exception {
        String name = legacy ? "aggregate-only" : "per-player";
        reset(name);
        seed(QUEST, true);
        writeProgress(legacy ? "QuestProgress.json" : playerFile());
        current().resetUser(PLAYER, true);
        nativeLoadProgress();
        if (legacy && LOAD_PLAYER != null) {
            check(name + " per-player loader leaves aggregate completion for Core",
                current().getCompletionInfo(PLAYER) == null && !current().isComplete(PLAYER));
            check(name + " per-player loader leaves aggregate checkbox for Core", !checkbox(current()).isComplete(PLAYER));
        } else {
            check(name + " native disk load restores completion and serialized claim", completeAndClaimed(current()));
            check(name + " native disk load restores native checkbox progress", checkbox(current()).isComplete(PLAYER));
        }
        nativeDefaultReload(false);
        check(name + " definition really absent during defaults window", QuestDatabase.INSTANCE.get(QUEST) == null);
        Map<Path, byte[]> disk = snapshotDisk();
        BqQuestInjector.inject();
        check(name + " recovered completion and serialized claim", completeAndClaimed(current()));
        check(name + " recovered native checkbox progress", checkbox(current()).isComplete(PLAYER));
        check(name + " same-version stamp and all progress bytes unchanged", diskEquals(disk));
        QuestInstance same = current();
        same.resetUser(PLAYER, true);
        BqQuestInjector.inject();
        check(name + " second inject keeps same definition and newer live reset", current() == same && !same.isComplete(PLAYER));
        check(name + " second inject does not rewrite saved files", diskEquals(disk));
    }

    private static void precedence(boolean perPlayerClaimed) throws Exception {
        reset("precedence-" + perPlayerClaimed);
        seed(QUEST, !perPlayerClaimed);
        writeProgress("QuestProgress.json");
        seed(QUEST, perPlayerClaimed);
        writeProgress(playerFile());
        current().resetUser(PLAYER, true);
        nativeLoadProgress();
        check("native per-player precedence " + perPlayerClaimed, claimed(current()) == perPlayerClaimed);
        nativeDefaultReload(false);
        Map<Path, byte[]> disk = snapshotDisk();
        BqQuestInjector.inject();
        check("recovery matches native per-player precedence " + perPlayerClaimed,
            current().isComplete(PLAYER) && claimed(current()) == perPlayerClaimed);
        check("precedence preserves saved files " + perPlayerClaimed, diskEquals(disk));
    }

    /** Native default reload retains its in-memory snapshot; stale disk is not authoritative afterward. */
    private static void retained(boolean reset, boolean refresh) throws Exception {
        String name = "retained-" + (reset ? "reset" : "claim") + "-refresh-" + refresh;
        reset(name);
        seed(QUEST, reset);
        writeProgress(playerFile());
        nativeLoadProgress();
        if (reset) current().resetUser(PLAYER, true);
        else current().setClaimed(PLAYER, 999);
        nativeDefaultReload(true);
        QuestInstance live = current();
        NBTTagCompound before = live.writeProgressToNBT(new NBTTagCompound(), null);
        if (refresh) writeWorld("gtit-injected.json", "{\"gtit\":\"older\",\"miao\":\"test-same\"}");
        Map<Path, byte[]> disk = snapshotProgressDisk();
        check(name + " native reload retained latest memory state", reset ? !live.isComplete(PLAYER) : claimed(live));
        BqQuestInjector.inject();
        check(name + " inject preserves exact live progress and identity",
            current() == live && before.equals(live.writeProgressToNBT(new NBTTagCompound(), null)));
        check(name + " progress files unchanged", diskEquals(disk));
        if (refresh) saveDefinitionsAndVerify();
        check(name + " final stamp current", stampCurrent());
    }

    /** Keep recovery active by removing the listed quest, while a distinct definition survives native reload. */
    private static void unrelated(UUID id, boolean reset) throws Exception {
        String name = "unrelated-" + id + "-reset-" + reset;
        reset(name);
        seed(QUEST, true);
        seed(id, reset);
        writeProgress(playerFile());
        nativeLoadProgress();
        QuestInstance other = (QuestInstance) QuestDatabase.INSTANCE.get(id);
        if (reset) other.resetUser(PLAYER, true);
        else other.setClaimed(PLAYER, 999);
        nativeDefaultReload(false);
        other = (QuestInstance) QuestDatabase.INSTANCE.get(id);
        NBTTagCompound before = other.writeProgressToNBT(new NBTTagCompound(), null);
        Map<Path, byte[]> disk = snapshotDisk();
        BqQuestInjector.inject();
        check(name + " owned recovery still works", completeAndClaimed(current()));
        check(name + " unrelated definition and live progress unchanged",
            QuestDatabase.INSTANCE.get(id) == other && before.equals(other.writeProgressToNBT(new NBTTagCompound(), null)));
        check(name + " saved files unchanged", diskEquals(disk));
    }

    private static void mixedUnknown() throws Exception {
        reset("mixed-unknown");
        seed(QUEST, true);
        seed(FOREIGN, true);
        writeProgress(playerFile());
        QuestDatabase.INSTANCE.clear();
        writeWorld("QuestProgress/ignore.txt", "untouched non-JSON file");
        writeWorld("QuestProgress/broken.json", "not valid JSON");
        Map<Path, byte[]> disk = snapshotDisk();
        BqQuestInjector.inject();
        check("valid per-player progress survives malformed sibling", completeAndClaimed(current()));
        check("foreign saved record does not create a definition", QuestDatabase.INSTANCE.get(FOREIGN) == null);
        check("malformed and unknown files are not rewritten or deleted", diskEquals(disk));
    }


    /** Reconstruct one listed quest while a different listed quest in the SAME namespace survives. */
    private static void retainedOwnedDuringRecovery(boolean reset, boolean refresh) throws Exception {
        String name = "retained-owned-active-recovery-reset-" + reset + "-refresh-" + refresh;
        reset(name);
        UUID retainedId = new UUID(HIGH, 2);
        Path resources = work.resolve("resources");
        NBTTagCompound definition = definition().writeToNBT(new NBTTagCompound());
        NBTConverter.UuidValueType.QUEST.writeId(retainedId, definition);
        write(resources.resolve("retained-quest.json"), NBTConverter.NBTtoJSON_Compound(definition, new JsonObject(), true).toString());
        write(resources.resolve("retained-entry.json"), "{\"questIDHigh:4\":" + HIGH + ",\"questIDLow:4\":2}");
        JsonObject index = new com.google.gson.JsonParser().parse(new String(Files.readAllBytes(
            resources.resolve(ROOT + "index.json")), StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject entry = new JsonObject();
        entry.addProperty("questFile", "retained-quest.json"); entry.addProperty("entryFile", "retained-entry.json");
        index.getAsJsonArray("questLines").get(0).getAsJsonObject().getAsJsonArray("entries").add(entry);
        write(resources.resolve(ROOT + "index.json"), index.toString());
        seed(QUEST, true);
        seed(retainedId, reset);
        writeProgress("QuestProgress.json");
        writeProgress(playerFile());
        nativeLoadProgress();
        QuestInstance retained = (QuestInstance) QuestDatabase.INSTANCE.get(retainedId);
        if (reset) retained.resetUser(PLAYER, true);
        else retained.setClaimed(PLAYER, 987);
        nativeDefaultReload(false);
        retained = (QuestInstance) QuestDatabase.INSTANCE.get(retainedId);
        NBTTagCompound before = retained.writeProgressToNBT(new NBTTagCompound(), null);
        if (refresh) writeWorld("gtit-injected.json", "{\"gtit\":\"older\",\"miao\":\"test-same\"}");
        Map<Path, byte[]> disk = snapshotProgressDisk();
        BqQuestInjector.inject();
        check(name + " missing listed quest is recovered", completeAndClaimed(current()));
        check(name + " different retained listed owned quest keeps exact live state", QuestDatabase.INSTANCE.get(retainedId) == retained
            && before.equals(retained.writeProgressToNBT(new NBTTagCompound(), null)));
        check(name + " recovery preserves all input progress files", diskEquals(disk));
        writeResources();
    }

    private static void prunedOwned() throws Exception {
        reset("owned-pruning");
        seed(QUEST, true);
        seed(UNLISTED, true);
        writeProgress(playerFile());
        nativeLoadProgress();
        nativeDefaultReload(false);
        Map<Path, byte[]> disk = snapshotDisk();
        BqQuestInjector.inject();
        check("listed owned quest recovers while unlisted-owned quest is pruned", completeAndClaimed(current())
            && QuestDatabase.INSTANCE.get(UNLISTED) == null);
        check("pruning does not rewrite original progress files", diskEquals(disk));
        BqQuestInjector.inject();
        check("repeat pass never resurrects pruned owned progress", QuestDatabase.INSTANCE.get(UNLISTED) == null);
    }

    private static void chapterOrderRestart() throws Exception {
        reset("chapter-order");
        seed(QUEST, true);
        UUID steam4 = new UUID(0x4754535200000000L, 4);
        UUID steam3 = new UUID(0x4754535200000000L, 3);
        UUID wireless = new UUID(0x4754574E00000000L, 1);
        UUID blueprint = new UUID(0x47544D4200000000L, 1);
        QuestLineDatabase lines = QuestLineDatabase.INSTANCE;
        for (UUID id : Arrays.asList(FOREIGN, blueprint, wireless, MIAO_QUEST, steam4, steam3)) {
            lines.createNew(id);
            lines.getOrderIndex(id);
        }
        UUID[] expected = { steam4, steam3, wireless, QUEST, blueprint, FOREIGN, MIAO_QUEST };
        for (int pass = 0; pass < 2; pass++) {
            BqQuestInjector.inject();
            check("chapter order with GTMB and non-numeric steam order, pass " + pass,
                chapterOrderMatches(expected));
            check("chapter moves preserve completion and claim, pass " + pass, completeAndClaimed(current()));
            NBTTagList saved = lines.writeToNBT(new NBTTagList(), null);
            lines.clear();
            lines.readFromNBT(saved, false);
            check("persisted chapter order, pass " + pass, chapterOrderMatches(expected));
        }
    }

    private static boolean chapterOrderMatches(UUID[] expected) {
        QuestLineDatabase lines = QuestLineDatabase.INSTANCE;
        if (lines.size() != expected.length) return false;
        for (int i = 0; i < expected.length; i++) if (lines.getOrderIndex(expected[i]) != i) return false;
        return true;
    }

    private static void mixedOwnershipRestart() throws Exception {
        reset("mixed-ownership");
        seed(QUEST, true);
        seed(UNLISTED, true);
        seed(MIAO_QUEST, true);
        seed(FOREIGN, true);
        for (UUID id : new UUID[] { UNLISTED, MIAO_QUEST, FOREIGN }) {
            QuestLine chapter = new QuestLine();
            chapter.setProperty(NativeProps.NAME, "preserve " + id);
            chapter.put(id, new QuestLineEntry(1, 1, 24, 24));
            QuestLineDatabase.INSTANCE.put(id, chapter);
        }
        writeProgress(playerFile());
        writeWorld("gtit-injected.json", "{\"gtit\":\"older\",\"miao\":\"retained\",\"metadata\":{\"keep\":7}}");
        nativeSaveDefinitions();
        BqQuestInjector.inject();
        BqQuestInjector.verifyCommit();
        check("mixed world cannot commit stale disk definitions", !stampCurrent());
        check("mixed world removes only withdrawn GTIT quest and chapter",
            QuestDatabase.INSTANCE.get(UNLISTED) == null && QuestLineDatabase.INSTANCE.get(UNLISTED) == null);
        check("mixed world keeps current GTIT claim", completeAndClaimed(current()));
        for (UUID id : new UUID[] { MIAO_QUEST, FOREIGN }) {
            check("mixed world retains external claim and chapter " + id,
                completeAndClaimed((QuestInstance) QuestDatabase.INSTANCE.get(id)) && QuestLineDatabase.INSTANCE.get(id) != null);
        }
        saveDefinitionsAndVerify();
        check("mixed world updates only verified GTIT key", stampCurrent()
            && "retained".equals(readStamp().get("miao").getAsString())
            && readStamp().getAsJsonObject("metadata").get("keep").getAsInt() == 7);
        QuestDatabase.INSTANCE.clear();
        QuestLineDatabase.INSTANCE.clear();
        SaveLoadHandler.INSTANCE = new SaveLoadHandler();
        String saved = new String(Files.readAllBytes(BQ_Settings.curWorldDir.toPath().resolve("QuestDatabase.json")),
            StandardCharsets.UTF_8);
        NBTTagCompound definitions = NBTConverter.JSONtoNBT_Object(
            new com.google.gson.JsonParser().parse(saved).getAsJsonObject(), new NBTTagCompound(), true);
        QuestDatabase.INSTANCE.readFromNBT(definitions.getTagList("questDatabase", 10), false);
        QuestLineDatabase.INSTANCE.readFromNBT(definitions.getTagList("questLines", 10), false);
        nativeLoadProgress();
        Map<Path, byte[]> disk = snapshotDisk();
        BqQuestInjector.inject();
        check("mixed restart preserves claim and cannot recreate withdrawn GTIT quest",
            completeAndClaimed(current()) && QuestDatabase.INSTANCE.get(UNLISTED) == null);
        for (UUID id : new UUID[] { MIAO_QUEST, FOREIGN }) {
            check("mixed restart retains external claim and chapter " + id,
                completeAndClaimed((QuestInstance) QuestDatabase.INSTANCE.get(id)) && QuestLineDatabase.INSTANCE.get(id) != null);
        }
        check("mixed restart does not rewrite stamps or progress", diskEquals(disk));
    }

    private static void missingStampRetained() throws Exception {
        retainedStamp("missing-stamp", null);
    }

    private static void malformedStampRetained() throws Exception {
        retainedStamp("malformed-stamp", "{not valid JSON");
    }

    private static void retainedStamp(String name, String stamp) throws Exception {
        reset(name);
        seed(QUEST, false);
        writeProgress(playerFile());
        current().setClaimed(PLAYER, 987);
        NBTTagCompound latest = current().writeProgressToNBT(new NBTTagCompound(), null);
        if (stamp == null) Files.delete(BQ_Settings.curWorldDir.toPath().resolve("gtit-injected.json"));
        else writeWorld("gtit-injected.json", stamp);
        Map<Path, byte[]> disk = snapshotProgressDisk();
        BqQuestInjector.inject();
        check(name + " refresh keeps exact retained completion/claim/task state", latest.equals(current().writeProgressToNBT(new NBTTagCompound(), null)));
        check(name + " injection leaves saved progress unchanged", diskEquals(disk));
        saveDefinitionsAndVerify();
        if (stamp == null) check(name + " completes missing stamp after native database save", stampCurrent());
        else check(name + " preserves malformed stamp bytes and leaves progress unchanged", stamp.equals(new String(
            Files.readAllBytes(BQ_Settings.curWorldDir.toPath().resolve("gtit-injected.json")), StandardCharsets.UTF_8)));
    }

    private static void failedStampNonfatal() throws Exception {
        reset("failed-stamp-publication");
        Path stamp = BQ_Settings.curWorldDir.toPath().resolve("gtit-injected.json");
        Files.delete(stamp);
        write(stamp.resolve("keep.txt"), "preserve existing destination");
        BqQuestInjector.inject();
        check("failed stamp publication does not prevent quest injection", current() != null);
        nativeSaveDefinitions();
        Map<Path, byte[]> disk = snapshotDisk();
        BqQuestInjector.verifyCommit();
        check("failed stamp publication preserves destination and leaves no temp", diskEquals(disk));
    }

    private static void ownedCommit() throws Exception {
        reset("selective-commit");
        writeWorld("gtit-injected.json", "{\"miao\":\"keep\"}");
        seed(FOREIGN, true);
        QuestLineDatabase.INSTANCE.put(FOREIGN, new QuestLine());
        BqQuestInjector.inject();
        nativeSaveDefinitions();
        Path file = BQ_Settings.curWorldDir.toPath().resolve("QuestDatabase.json");
        String saved = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        JsonObject root = new com.google.gson.JsonParser().parse(saved).getAsJsonObject();
        JsonObject rows = root.getAsJsonObject("questDatabase:9");
        root.addProperty("questLines:8", "ambiguous");
        writeWorld("QuestDatabase.json", root.toString());
        BqQuestInjector.verifyCommit();
        check("conflicting list type rejects commit", !stampCurrent());
        root.remove("questLines:8");
        JsonObject owned = null;
        for (Map.Entry<String, com.google.gson.JsonElement> entry : rows.entrySet()) {
            JsonObject row = entry.getValue().getAsJsonObject();
            if (row.get("questIDHigh:4").getAsLong() == HIGH) {
                owned = row;
                break;
            }
        }
        if (owned == null) throw new AssertionError("expected owned native record");
        rows.add("999:10", owned);
        writeWorld("QuestDatabase.json", root.toString());
        BqQuestInjector.verifyCommit();
        check("duplicate owned record cannot advance stamp", !stampCurrent());
        rows.remove("999:10");
        rows.add("999:10", new JsonObject());
        writeWorld("QuestDatabase.json", root.toString());
        BqQuestInjector.verifyCommit();
        check("missing identity in skipped record rejects commit", !stampCurrent());
        writeWorld("QuestDatabase.json", saved + "{}");
        BqQuestInjector.verifyCommit();
        check("trailing data rejects commit", !stampCurrent());
        writeWorld("QuestDatabase.json", saved);
        seed(UNLISTED, false);
        BqQuestInjector.verifyCommit();
        check("unexpected live GTIT quest rejects commit", !stampCurrent());
        QuestDatabase.INSTANCE.remove(UNLISTED);
        QuestDatabase.INSTANCE.put(FOREIGN, new QuestInstance() {
            @Override public NBTTagCompound writeToNBT(NBTTagCompound tag) {
                throw new AssertionError("foreign live definitions must not be serialized twice");
            }
        });
        BqQuestInjector.verifyCommit();
        check("owned commit leaves native database and sibling keys unchanged", stampCurrent()
            && "keep".equals(readStamp().get("miao").getAsString())
            && Arrays.equals(saved.getBytes(StandardCharsets.UTF_8), Files.readAllBytes(file)));
    }

    private static void prepareCommit(String name) throws Exception {
        reset(name);
        writeWorld("gtit-injected.json", "{\"miao\":\"keep\"}");
        BqQuestInjector.inject();
        nativeSaveDefinitions();
    }

    private static void queueCheck() throws Exception {
        Future<?> job = BqQuestInjector.verifyCommit(true);
        if (job == null) throw new AssertionError("expected a deferred BQ read");
        job.get(10, TimeUnit.SECONDS);
    }

    private static void endTick() {
        ServerTaskScheduler.INSTANCE.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END));
    }

    private static void deferredCommit() throws Exception {
        prepareCommit("deferred-commit");
        File owner = BQ_Settings.curWorldDir;
        Path database = owner.toPath().resolve("QuestDatabase.json");
        queueCheck();
        check("worker cannot publish before the server tick", !stampCurrent());
        BQ_Settings.curWorldDir = new File(owner.getPath());
        endTick();
        check("same path with a different world identity rejects late publication", !stampCurrent());
        BQ_Settings.curWorldDir = owner;

        queueCheck();
        SaveLoadHandler.INSTANCE = new SaveLoadHandler();
        endTick();
        check("replaced native save handler rejects late publication", !stampCurrent());

        queueCheck();
        BqQuestInjector.inject();
        endTick();
        check("reinjection rejects a previous generation even with identical definitions", !stampCurrent());
        nativeSaveDefinitions();
        String saved = new String(Files.readAllBytes(database), StandardCharsets.UTF_8);
        queueCheck();
        String edited = saved.replaceFirst(" ", "\t");
        if (edited.equals(saved)) throw new AssertionError("expected formatted native database");
        writeWorld("QuestDatabase.json", edited);
        endTick();
        check("same-size disk changes invalidate a queued snapshot", !stampCurrent());
        writeWorld("QuestDatabase.json", saved);

        queueCheck();
        current().setProperty(NativeProps.NAME, "edited while reading");
        endTick();
        check("live quest changes during read reject the old snapshot", !stampCurrent());
        current().setProperty(NativeProps.NAME, "progress fixture");

        queueCheck();
        writeWorld("QuestDatabase.json", saved + "{}");
        queueCheck();
        writeWorld("QuestDatabase.json", saved);
        endTick();
        check("newer failed save supersedes a queued valid save", !stampCurrent());
        queueCheck();
        writeWorld("gtit-injected.json", "{\"miao\":\"newer\"}");
        endTick();
        check("server tick publishes only GTIT after a successful retry",
            stampCurrent() && "newer".equals(readStamp().get("miao").getAsString()));
        check("completed verification queues no later work", BqQuestInjector.verifyCommit(true) == null);

        prepareCommit("shutdown-commit");
        queueCheck();
        ServerTaskScheduler.clear();
        check("cleared callback leaves stamp pending for shutdown", !stampCurrent());
        BqQuestInjector.verifyCommit(false);
        check("shutdown save commits synchronously without another tick", stampCurrent());

        prepareCommit("rejected-commit");
        BQThreadedIO.DISK_IO.shutdown();
        try {
            check("unavailable native pool falls back to synchronous verification",
                BqQuestInjector.verifyCommit(true) == null && stampCurrent());
        } finally {
            BQThreadedIO.DISK_IO.init();
        }
    }

    private static void sameVersionDefinitionCommit() throws Exception {
        for (boolean claim : new boolean[] { false, true }) {
            String name = "same-version-definition-commit-claimed-" + claim;
            reset(name);
            writeWorld("gtit-injected.json",
                "{\"gtit\":\"test-same\",\"miao\":\"test-same\",\"metadata\":{\"keep\":7}}");
            QuestInstance live = seed(QUEST, claim);
            live.setProperty(NativeProps.NAME, "old task");
            QuestLine line = new QuestLine();
            line.setProperty(NativeProps.NAME, "old line");
            line.setProperty(NativeProps.DESC, "old intro");
            line.put(QUEST, new QuestLineEntry(77, 23, 24, 24));
            QuestLineDatabase.INSTANCE.put(QUEST, line);
            nativeSaveDefinitions();

            BqQuestInjector.inject();
            check(name + " legacy same-release string refreshes task, chapter copy and coordinates",
                current() == live && "progress fixture".equals(live.getProperty(NativeProps.NAME))
                    && "fixture chapter".equals(line.getProperty(NativeProps.NAME))
                    && "fixture intro".equals(line.getProperty(NativeProps.DESC))
                    && line.get(QUEST).getPosX() != 77);
            check(name + " preserves completion and exact claim bit",
                current().isComplete(PLAYER) && claimed(current()) == claim && checkbox(current()).isComplete(PLAYER));
            BqQuestInjector.verifyCommit();
            check(name + " stale native database cannot advance old stamp", !stampCurrent());
            var desiredEntry = line.get(QUEST);
            line.put(QUEST, new QuestLineEntry(79, 23, 24, 24));
            nativeSaveDefinitions();
            line.put(QUEST, desiredEntry);
            BqQuestInjector.verifyCommit();
            check(name + " correct native text with stale coordinates cannot advance old stamp", !stampCurrent());
            QuestDatabase.INSTANCE.remove(QUEST);
            QuestLineDatabase.INSTANCE.remove(QUEST);
            saveDefinitionsAndVerify();
            check(name + " late reload cannot commit a database missing the expected pack", !stampCurrent());
            QuestDatabase.INSTANCE.put(QUEST, live);
            QuestLineDatabase.INSTANCE.put(QUEST, line);
            saveDefinitionsAndVerify();
            check(name + " verified native database advances GTIT while retaining sibling keys", stampCurrent()
                && "test-same".equals(readStamp().get("miao").getAsString())
                && readStamp().getAsJsonObject("metadata").get("keep").getAsInt() == 7);

            String database = new String(Files.readAllBytes(
                BQ_Settings.curWorldDir.toPath().resolve("QuestDatabase.json")), StandardCharsets.UTF_8);
            NBTTagCompound saved = NBTConverter.JSONtoNBT_Object(
                new com.google.gson.JsonParser().parse(database).getAsJsonObject(), new NBTTagCompound(), true);
            QuestDatabase.INSTANCE.readFromNBT(saved.getTagList("questDatabase", 10), false);
            QuestLineDatabase.INSTANCE.readFromNBT(saved.getTagList("questLines", 10), false);
            QuestLineDatabase.INSTANCE.get(QUEST).setProperty(NativeProps.DESC, "local editor intro");
            BqQuestInjector.inject();
            check(name + " same revision after native reload keeps local chapter edits",
                "local editor intro".equals(QuestLineDatabase.INSTANCE.get(QUEST).getProperty(NativeProps.DESC)));
        }
    }

    private static JsonObject readStamp() throws Exception {
        return new com.google.gson.JsonParser().parse(new String(Files.readAllBytes(
            BQ_Settings.curWorldDir.toPath().resolve("gtit-injected.json")), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static void fresh() throws Exception {
        reset("fresh");
        Files.delete(BQ_Settings.curWorldDir.toPath().resolve("gtit-injected.json"));
        Files.delete(BQ_Settings.curWorldDir.toPath()); // Actual missing BQ parent on a fresh world.
        BqQuestInjector.inject();
        check("fresh no-progress world creates quest without completion", current() != null && !current().isComplete(PLAYER));
        check("fresh no-progress world has no premature stamp", !stampCurrent());
        saveDefinitionsAndVerify();
        check("fresh no-progress world publishes current stamp", stampCurrent());
    }

    @SuppressWarnings("unchecked")
    private static void partialOnly(String family) throws Exception {
        String name = "partial-only-" + family;
        reset(name);
        QuestInstance quest = new QuestInstance();
        betterquesting.api.questing.tasks.ITask task;
        if (family.equals("checkbox")) {
            task = new TaskCheckbox();
            quest.getTasks().add(1, new TaskCheckbox()); // One of two done: genuinely incomplete quest.
        } else if (family.equals("retrieval")) {
            bq_standard.tasks.TaskRetrieval retrieval = new bq_standard.tasks.TaskRetrieval();
            retrieval.requiredItems.add(new betterquesting.api.utils.BigItemStack(net.minecraft.init.Items.apple, 2));
            task = retrieval;
        } else {
            bq_standard.tasks.TaskCrafting crafting = new bq_standard.tasks.TaskCrafting();
            crafting.requiredItems.add(new betterquesting.api.utils.BigItemStack(net.minecraft.init.Items.apple, 2));
            task = crafting;
        }
        quest.getTasks().add(0, task);
        NBTTagCompound definition = quest.writeToNBT(new NBTTagCompound());
        NBTConverter.UuidValueType.QUEST.writeId(QUEST, definition);
        write(work.resolve("resources/quest.json"), NBTConverter.NBTtoJSON_Compound(definition, new JsonObject(), true).toString());
        if (family.equals("checkbox")) task.setComplete(PLAYER);
        else {
            NBTTagCompound user = new NBTTagCompound();
            user.setString("uuid", PLAYER.toString());
            user.setIntArray("data", new int[] { 1 }); // Native 1-of-2 item progress, without task completion.
            NBTTagList users = new NBTTagList(); users.appendTag(user);
            NBTTagCompound progress = new NBTTagCompound(); progress.setTag("userProgress", users);
            task.readProgressFromNBT(progress, false);
        }
        QuestDatabase.INSTANCE.put(QUEST, quest);
        writeProgress("QuestProgress.json");
        quest.resetUser(PLAYER, true);
        SaveLoadHandler handler = nativeLoadProgress();
        Field dirty = SaveLoadHandler.class.getDeclaredField("dirtyPlayers"); dirty.setAccessible(true);
        java.util.Set<UUID> dirtyUsers = (java.util.Set<UUID>) dirty.get(handler);
        if (LOAD_PLAYER != null) {
            check(name + " per-player loader leaves aggregate task progress for Core",
                current().getCompletionInfo(PLAYER) == null && !partialState(family));
        } else {
            check(name + " native load restores partial state without a completion entry", partialState(family));
        }
        check(name + " native initial legacy migration does not discover task-only user", !dirtyUsers.contains(PLAYER));
        UUID alreadyDirty = new UUID(901, 902);
        handler.addDirtyPlayers(alreadyDirty);
        nativeDefaultReload(false);
        Map<Path, byte[]> disk = snapshotDisk();
        BqQuestInjector.inject();
        check(name + " pre-existing dirty user remains queued", dirtyUsers.contains(alreadyDirty));
        check(name + " injection restores exact partial state without completing quest", partialState(family));
        check(name + " recovered partial-only user queued by known native envelope", dirtyUsers.contains(PLAYER));
        check(name + " injector does not mutate progress files", diskEquals(disk));
        Method save = SaveLoadHandler.class.getDeclaredMethod("saveProgress"); save.setAccessible(true);
        for (java.util.concurrent.Future<Void> future : (java.util.List<java.util.concurrent.Future<Void>>) save.invoke(handler)) future.get();
        check(name + " native save writes offline per-player file", Files.isRegularFile(BQ_Settings.curWorldDir.toPath().resolve(playerFile())));
        checkPlayerRecord(name);
        QuestDatabase.INSTANCE.clear();
        quest = new QuestInstance(); quest.readFromNBT(definition); QuestDatabase.INSTANCE.put(QUEST, quest);
        nativeLoadProgress();
        check(name + " native reload retains partial progress and no completion entry", partialState(family));
        writeResources();
    }

    private static boolean partialState(String family) {
        QuestInstance quest = current();
        if (quest == null || quest.isComplete(PLAYER) || quest.getCompletionInfo(PLAYER) != null) return false;
        betterquesting.api.questing.tasks.ITask task = quest.getTasks().getValue(0);
        if (family.equals("checkbox")) return task.isComplete(PLAYER) && !quest.getTasks().getValue(1).isComplete(PLAYER);
        if (family.equals("retrieval")) return !task.isComplete(PLAYER) && ((bq_standard.tasks.TaskRetrieval) task).getUsersProgress(PLAYER)[0] == 1;
        return !task.isComplete(PLAYER) && ((bq_standard.tasks.TaskCrafting) task).getUsersProgress(PLAYER)[0] == 1;
    }

    @SuppressWarnings("unchecked")
    private static void migration(boolean definitionAtInitialLoad) throws Exception {
        String name = "offline-native-migration-initial-definition-" + definitionAtInitialLoad;
        reset(name);
        seed(QUEST, true);
        writeProgress("QuestProgress.json");
        if (definitionAtInitialLoad) current().resetUser(PLAYER, true);
        else QuestDatabase.INSTANCE.clear();
        SaveLoadHandler handler = nativeLoadProgress();
        Field dirty = SaveLoadHandler.class.getDeclaredField("dirtyPlayers");
        dirty.setAccessible(true);
        java.util.Set<UUID> dirtyUsers = (java.util.Set<UUID>) dirty.get(handler);
        if (LOAD_PLAYER != null) {
            check(name + " per-player loader does not migrate aggregate files", !dirtyUsers.contains(PLAYER)
                && (current() == null || current().getCompletionInfo(PLAYER) == null));
        } else {
            check(name + " initial native dirty-user behavior", dirtyUsers.contains(PLAYER) == definitionAtInitialLoad);
        }
        UUID alreadyDirty = new UUID(901, 902);
        handler.addDirtyPlayers(alreadyDirty);
        nativeDefaultReload(false);
        Map<Path, byte[]> disk = snapshotDisk();
        BqQuestInjector.inject();
        check(name + " completion and claim restored before save", completeAndClaimed(current()));
        check(name + " recovered user queued without replacing existing dirty set",
            dirtyUsers.contains(PLAYER) && dirtyUsers.contains(alreadyDirty));
        check(name + " injector itself leaves every input byte unchanged", diskEquals(disk));
        Method save = SaveLoadHandler.class.getDeclaredMethod("saveProgress");
        save.setAccessible(true);
        java.util.List<java.util.concurrent.Future<Void>> futures =
            (java.util.List<java.util.concurrent.Future<Void>>) save.invoke(handler);
        for (java.util.concurrent.Future<Void> future : futures) future.get();
        Path perPlayer = BQ_Settings.curWorldDir.toPath().resolve(playerFile());
        check(name + " native save creates offline per-player file", Files.isRegularFile(perPlayer));
        checkPlayerRecord(name);
        QuestDatabase.INSTANCE.clear();
        QuestDatabase.INSTANCE.put(QUEST, definition());
        nativeLoadProgress();
        check(name + " next native load retains serialized completion and claim", completeAndClaimed(current()));
        check(name + " next native load retains native checkbox progress", checkbox(current()).isComplete(PLAYER));
    }

    // 3.8.96 uses on-demand player loading. Only older versions read the aggregate on startup.
    private static Method playerLoader() {
        try {
            return SaveLoadHandler.class.getMethod("ensurePlayerProgressLoaded", UUID.class);
        } catch (NoSuchMethodException legacy) {
            return null;
        }
    }

    private static void checkPlayerRecord(String name) throws Exception {
        if (LOAD_PLAYER == null) return;
        Path file = BQ_Settings.curWorldDir.toPath().resolve(playerFile());
        JsonObject record = new com.google.gson.JsonParser().parse(
            new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).getAsJsonObject();
        check(name + " native save writes version 3 progress", record.get("version").getAsInt() == 3);
    }

    private static SaveLoadHandler nativeLoadProgress() throws Exception {
        SaveLoadHandler handler = new SaveLoadHandler();
        SaveLoadHandler.INSTANCE = handler;
        Field directory = SaveLoadHandler.class.getDeclaredField("dirProgress");
        directory.setAccessible(true);
        directory.set(handler, new File(BQ_Settings.curWorldDir, "QuestProgress"));
        if (LOAD_PLAYER != null) {
            if (!Boolean.TRUE.equals(LOAD_PLAYER.invoke(handler, PLAYER))) throw new AssertionError("Player load failed");
            return handler;
        }
        Field aggregate = SaveLoadHandler.class.getDeclaredField("fileProgress");
        aggregate.setAccessible(true);
        aggregate.set(handler, new File(BQ_Settings.curWorldDir, "QuestProgress.json"));
        Method load = SaveLoadHandler.class.getDeclaredMethod("loadProgress");
        load.setAccessible(true);
        load.invoke(handler);
        return handler;
    }

    private static void nativeSaveDefinitions() throws Exception {
        SaveLoadHandler handler = SaveLoadHandler.INSTANCE;
        Field field = SaveLoadHandler.class.getDeclaredField("fileDatabase");
        field.setAccessible(true);
        field.set(handler, new File(BQ_Settings.curWorldDir, "QuestDatabase.json"));
        Method save = SaveLoadHandler.class.getDeclaredMethod("saveConfig");
        save.setAccessible(true);
        Field version = cpw.mods.fml.common.Loader.class.getField("reportBqVersion");
        version.setBoolean(null, true);
        try {
            ((Future<?>) save.invoke(handler)).get();
        } finally {
            version.setBoolean(null, false);
        }
    }

    private static void saveDefinitionsAndVerify() throws Exception {
        nativeSaveDefinitions();
        BqQuestInjector.verifyCommit();
    }

    /** Same native snapshot/reload/restore operations used by QuestCommandDefaults. */
    private static void nativeDefaultReload(boolean retainOwned) throws Exception {
        NBTTagList definitions = QuestDatabase.INSTANCE.writeToNBT(new NBTTagList(), null);
        NBTTagList selected = new NBTTagList();
        for (int i = 0; i < definitions.tagCount(); i++) {
            NBTTagCompound entry = definitions.getCompoundTagAt(i);
            if (retainOwned || !QUEST.equals(NBTConverter.UuidValueType.QUEST.readId(entry))) selected.appendTag(entry);
        }
        if (LOAD_PLAYER != null) {
            NBTTagList progress = (NBTTagList) QuestDatabase.class
                .getMethod("writeLoadedProgressToNBT", NBTTagList.class, java.util.List.class)
                .invoke(QuestDatabase.INSTANCE, new NBTTagList(), null);
            QuestDatabase.INSTANCE.readFromNBT(selected, false);
            QuestDatabase.class.getMethod("readLoadedProgressFromNBT", NBTTagList.class, boolean.class)
                .invoke(QuestDatabase.INSTANCE, progress, false);
        } else {
            NBTTagList progress = QuestDatabase.INSTANCE.writeProgressToNBT(new NBTTagList(), null);
            QuestDatabase.INSTANCE.readFromNBT(selected, false);
            QuestDatabase.INSTANCE.readProgressFromNBT(progress, false);
        }
        QuestLineDatabase.INSTANCE.clear();
    }

    private static void reset(String name) throws Exception {
        QuestDatabase.INSTANCE.clear();
        QuestLineDatabase.INSTANCE.clear();
        SaveLoadHandler.INSTANCE = new SaveLoadHandler();
        Path worlds = work.resolve("worlds");
        Files.createDirectories(worlds);
        BQ_Settings.curWorldDir = Files.createTempDirectory(worlds, name + "-").toFile();
        writeWorld("gtit-injected.json", "{\"gtit\":" + CURRENT_STAMP + ",\"miao\":\"test-same\"}");
    }

    private static QuestInstance seed(UUID id, boolean claim) {
        QuestInstance quest = definition();
        quest.setComplete(PLAYER, 123);
        if (claim) quest.setClaimed(PLAYER, 124);
        checkbox(quest).setComplete(PLAYER);
        QuestDatabase.INSTANCE.put(id, quest);
        return quest;
    }

    private static QuestInstance definition() {
        QuestInstance quest = new QuestInstance();
        quest.setProperty(NativeProps.NAME, "progress fixture");
        quest.getTasks().add(0, new TaskCheckbox());
        return quest;
    }

    private static TaskCheckbox checkbox(QuestInstance quest) {
        return (TaskCheckbox) quest.getTasks().getValue(0);
    }

    private static QuestInstance current() {
        return (QuestInstance) QuestDatabase.INSTANCE.get(QUEST);
    }

    /** Deliberately inspect the persisted bit, not hasClaimed's zero-reward shortcut. */
    private static boolean claimed(QuestInstance quest) {
        return quest.getCompletionInfo(PLAYER) != null && quest.getCompletionInfo(PLAYER).getBoolean("claimed");
    }

    private static boolean completeAndClaimed(QuestInstance quest) {
        return quest != null && quest.isComplete(PLAYER) && claimed(quest);
    }

    private static void writeProgress(String file) throws Exception {
        NBTTagCompound root = new NBTTagCompound();
        root.setTag("questProgress", QuestDatabase.INSTANCE.writeProgressToNBT(new NBTTagList(), null));
        writeWorld(file, NBTConverter.NBTtoJSON_Compound(root, new JsonObject(), true).toString());
    }

    private static String playerFile() {
        return "QuestProgress/" + PLAYER + ".json";
    }

    private static void writeWorld(String file, String contents) throws Exception {
        write(BQ_Settings.curWorldDir.toPath().resolve(file), contents);
    }

    private static void write(Path file, String contents) throws Exception {
        Files.createDirectories(file.getParent());
        Files.write(file, contents.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean stampCurrent() throws Exception {
        if (!Files.isRegularFile(BQ_Settings.curWorldDir.toPath().resolve("gtit-injected.json"))) return false;
        return new com.google.gson.JsonParser().parse(CURRENT_STAMP).equals(readStamp().get("gtit"));
    }

    private static Map<Path, byte[]> snapshotProgressDisk() throws Exception {
        Map<Path, byte[]> files = snapshotDisk();
        files.remove(BQ_Settings.curWorldDir.toPath().resolve("gtit-injected.json"));
        return files;
    }

    private static Map<Path, byte[]> snapshotDisk() throws Exception {
        Map<Path, byte[]> files = new LinkedHashMap<>();
        try (Stream<Path> paths = Files.walk(BQ_Settings.curWorldDir.toPath())) {
            for (Path path : (Iterable<Path>) paths.filter(Files::isRegularFile)::iterator) files.put(path, Files.readAllBytes(path));
        }
        return files;
    }

    private static boolean diskEquals(Map<Path, byte[]> expected) throws Exception {
        Map<Path, byte[]> current = snapshotDisk();
        current.keySet().removeIf(p -> p.getFileName().toString().equals("gtit-injected.json") && !expected.containsKey(p));
        if (!current.keySet().equals(expected.keySet())) return false;
        for (Path path : expected.keySet()) if (!Arrays.equals(expected.get(path), current.get(path))) return false;
        return true;
    }

    private static void writeResources() throws Exception {
        UUID questId = QUEST;
        Path resources = work.resolve("resources");
        long high = questId.getMostSignificantBits(), low = questId.getLeastSignificantBits();
        NBTTagCompound quest = definition().writeToNBT(new NBTTagCompound());
        NBTConverter.UuidValueType.QUEST.writeId(questId, quest);
        write(resources.resolve("quest.json"), NBTConverter.NBTtoJSON_Compound(quest, new JsonObject(), true).toString());
        write(resources.resolve("entry.json"), "{\"questIDHigh:4\":" + high + ",\"questIDLow:4\":" + low + "}");
        QuestLine chapter = new QuestLine();
        chapter.setProperty(NativeProps.NAME, "fixture chapter");
        chapter.setProperty(NativeProps.DESC, "fixture intro");
        NBTTagCompound chapterTag = chapter.writeToNBT(new NBTTagCompound());
        NBTConverter.UuidValueType.QUEST_LINE.writeId(new UUID(high, 1), chapterTag);
        write(resources.resolve("line.json"), NBTConverter.NBTtoJSON_Compound(chapterTag, new JsonObject(), true).toString());
        JsonObject entry = new JsonObject();
        entry.addProperty("questFile", "quest.json");
        entry.addProperty("entryFile", "entry.json");
        JsonArray entries = new JsonArray(); entries.add(entry);
        JsonObject line = new JsonObject();
        line.addProperty("idHigh", high); line.addProperty("idLow", 1); line.addProperty("orderIndex", 900);
        line.addProperty("lineFile", "line.json"); line.add("entries", entries);
        JsonArray lines = new JsonArray(); lines.add(line);
        JsonObject index = new JsonObject(); index.add("questLines", lines);
        write(resources.resolve(ROOT + "index.json"), index.toString());
    }

    private static void check(String name, boolean passed) {
        checks++;
        if (!passed) failures++;
        System.out.println((passed ? "PASS " : "FAIL ") + name);
    }
}
