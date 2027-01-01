// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.lottery;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.storage.ISaveHandler;

import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.testutil.RewardDeliveryTestPlayer;

/** Persistent pity belongs to its world and unreadable existing records never become zero. */
public final class LotteryPersistenceTest {

    public static void main(String[] args) throws Exception {
        if (!Boolean.getBoolean("gtit.rewards.testScratch")) throw new IllegalStateException(
            "Run only in an isolated scratch working directory with -Dgtit.rewards.testScratch=true");
        if (!MinecraftTestBootstrap.enter(LotteryPersistenceTest.class, args)) return;
        // These focused fixtures bind a temporary save directory instead of starting a server.
        try {
            Field ready = ReflectTestHelper.field(LotteryManager.class, "sessionUnavailable");
            ready.setBoolean(LotteryManager.INSTANCE, false);
        } catch (AssertionError legacyBaseline) { /* Pre-fence baseline comparison. */ }
        int failed = 0;
        for (String name : new String[] { "worldSwitchSavesBeforeClearing", "corruptPityFailsClosed",
            "personalBoardsStayWithPlayer", "mergePreservesPoolMaxima", "mergeRecoversAtBothWriteBoundaries",
            "teamSnapshotOvertakesLogin", "failedWorldSwitchNeverServesOldPity" }) {
            try {
                LotteryPersistenceTest.class.getDeclaredMethod(name)
                    .invoke(null);
                System.out.println("PASS " + name);
            } catch (ReflectiveOperationException failure) {
                failed++;
                System.err.println("FAIL " + name + ": " + failure.getCause());
            }
        }
        if (failed > 0) throw new AssertionError(failed + " lottery persistence regressions failed");
    }

    private static void worldSwitchSavesBeforeClearing() throws Exception {
        LotteryManager manager = LotteryManager.INSTANCE;
        Path old = Files.createTempDirectory("gtit-lottery-old-");
        Path next = Files.createTempDirectory("gtit-lottery-new-");
        set(manager, "saveDir", old.toFile());
        Field field = ReflectTestHelper.field(LotteryManager.class, "pityCounters");
        @SuppressWarnings("unchecked")
        Map<UUID, Map<String, Integer>> counters = (Map<UUID, Map<String, Integer>>) field.get(manager);
        UUID id = UUID.randomUUID();
        counters.put(id, new java.util.HashMap<>(java.util.Collections.singletonMap("pool", 87)));
        try (RewardDeliveryTestPlayer actor = new RewardDeliveryTestPlayer(UUID.randomUUID(), false)) {
            Object handler = java.lang.reflect.Proxy.newProxyInstance(
                LotteryPersistenceTest.class.getClassLoader(),
                new Class<?>[] { ISaveHandler.class },
                (proxy, method, arguments) -> method.getName()
                    .equals("getWorldDirectory") ? next.toFile() : null);
            Field save = ReflectTestHelper.field(World.class, "saveHandler");
            save.set(actor.world, handler);
            manager.init(actor.world);
            check(Files.exists(old.resolve(id + ".dat")), "Old world's pending pity is saved before switch");
            check(manager.getPityCounter(id, "pool") == 0, "New world does not inherit prior pity");
            NBTTagCompound nbt = CompressedStreamTools.read(
                old.resolve(id + ".dat")
                    .toFile());
            check(
                nbt.getCompoundTag("pity")
                    .getInteger("pool") == 87,
                "Prior world record remains intact");
        }
    }

    private static void corruptPityFailsClosed() throws Exception {
        LotteryManager manager = LotteryManager.INSTANCE;
        Path root = Files.createTempDirectory("gtit-lottery-corrupt-");
        set(manager, "saveDir", root.toFile());
        UUID id = UUID.randomUUID();
        Path file = root.resolve(id + ".dat");
        byte[] original = { 1, 2, 3, 4, 5 };
        Files.write(file, original);
        boolean rejected = false;
        try {
            manager.loadTeamData(id);
        } catch (IllegalStateException expected) {
            rejected = true;
        }
        check(rejected, "Existing invalid data must not be treated as zero pity");
        rejected = false;
        try {
            manager.getPityCounter(id, "pool");
        } catch (IllegalStateException expected) {
            rejected = true;
        }
        check(rejected, "Draw cannot continue using an unreadable team's zero fallback");
        try {
            manager.saveTeamData(id);
        } catch (IllegalStateException expected) {}
        check(
            java.util.Arrays.equals(original, Files.readAllBytes(file)),
            "Rejected load cannot rewrite original bytes");
    }

    private static void writePity(Path path, UUID id, int a, int b) throws Exception {
        NBTTagCompound pools = new NBTTagCompound();
        pools.setInteger("a", a);
        pools.setInteger("b", b);
        NBTTagCompound record = new NBTTagCompound();
        record.setTag("pity", pools);
        CompressedStreamTools.write(
            record,
            path.resolve(id + ".dat")
                .toFile());
    }

    private static void personalBoardsStayWithPlayer() throws Exception {
        LotteryManager manager = LotteryManager.INSTANCE;
        Path root = Files.createTempDirectory("gtit-boards-");
        set(manager, "saveDir", root.toFile());
        UUID source = UUID.randomUUID(), winner = UUID.randomUUID();
        writePity(root, source, 2, 3);
        writePity(root, winner, 1, 0);
        Path file = root.resolve(source + ".dat");
        NBTTagCompound saved = CompressedStreamTools.read(file.toFile());
        NBTTagCompound boards = new NBTTagCompound();
        NBTTagCompound board = new NBTTagCompound();
        board.setInteger("round", 3);
        NBTTagCompound choices = new NBTTagCompound();
        choices.setInteger("bread", 2);
        board.setTag("choices", choices);
        boards.setTag("HV/neko", board);
        saved.setTag("boards", boards);
        CompressedStreamTools.write(saved, file.toFile());
        manager.mergePity(winner, source);
        check(
            boards.equals(
                CompressedStreamTools.read(file.toFile())
                    .getCompoundTag("boards")),
            "moving team progress preserves personal board choices");
        check(
            !CompressedStreamTools.read(
                root.resolve(winner + ".dat")
                    .toFile())
                .hasKey("boards"),
            "the receiving team does not inherit the player's board");
    }

    private static void mergePreservesPoolMaxima() throws Exception {
        LotteryManager manager = LotteryManager.INSTANCE;
        UUID winner = UUID.randomUUID(), source = UUID.randomUUID();
        Path dir = Files.createTempDirectory("gtit-pity-merge-");
        set(manager, "saveDir", dir.toFile());
        writePity(dir, winner, 8, 1);
        writePity(dir, source, 3, 7);
        manager.requireMergeable(winner, source);
        check(manager.getPityCounter(winner, "b") == 1, "Preflight never grants progress");
        manager.mergePity(winner, source);
        check(manager.getPityCounter(winner, "a") == 8, "Surviving team's higher pool retained");
        check(manager.getPityCounter(winner, "b") == 7, "Source team's higher pool inherited");
        check(
            manager.getPityCounters(source)
                .isEmpty(),
            "Retired team no longer owns progress");
        manager.discardPity(winner);
        manager.mergePity(winner, source);
        check(
            manager.getPityCounters(winner)
                .isEmpty(),
            "Replayed merge cannot restore already spent pity");
        check(!Files.exists(dir.resolve("merge.pending")), "Completed merge removes its marker");

        UUID damaged = UUID.randomUUID();
        Path bad = dir.resolve(damaged + ".dat");
        byte[] invalid = { 3, 6, 7 };
        Files.write(bad, invalid);
        try {
            manager.requireMergeable(winner, damaged);
            throw new AssertionError("damaged source accepted");
        } catch (IllegalStateException expected) {
            check(java.util.Arrays.equals(invalid, Files.readAllBytes(bad)), "Damaged ledger is preserved");
        }
    }

    private static void mergeRecoversAtBothWriteBoundaries() throws Exception {
        LotteryManager manager = LotteryManager.INSTANCE;
        for (int stage = 0; stage <= 2; stage++) {
            UUID winner = UUID.randomUUID(), source = UUID.randomUUID();
            Path root = Files.createTempDirectory("gtit-pity-recovery-");
            Path dir = Files.createDirectory(root.resolve("gtit_lottery"));
            writePity(dir, winner, 8, stage == 0 ? 1 : 7);
            writePity(dir, source, stage == 2 ? 0 : 3, stage == 2 ? 0 : 7);
            NBTTagCompound marker = new NBTTagCompound();
            marker.setString("source", source.toString());
            marker.setString("target", winner.toString());
            CompressedStreamTools.write(
                marker,
                dir.resolve("merge.pending")
                    .toFile());
            try (RewardDeliveryTestPlayer actor = new RewardDeliveryTestPlayer(UUID.randomUUID(), false)) {
                actor.setWorldDirectory(root);
                manager.init(actor.world);
                check(manager.getPityCounter(winner, "a") == 8, "Restart preserves target");
                check(manager.getPityCounter(winner, "b") == 7, "Restart retains inherited progress");
                check(
                    manager.getPityCounters(source)
                        .isEmpty(),
                    "Restart retires source");
                check(!Files.exists(dir.resolve("merge.pending")), "Restart concludes merge");
                manager.init(actor.world);
                check(manager.getPityCounter(winner, "b") == 7, "Reopened target remains durable");
                check(
                    manager.getPityCounters(source)
                        .isEmpty(),
                    "Reopened source remains empty");
            }
        }
    }

    private static void teamSnapshotOvertakesLogin() {
        LotteryClientData.resetSession();
        LotterySyncPacket login = new LotterySyncPacket(
            java.util.Collections.emptyList(),
            java.util.Collections.singletonMap("a", 8),
            null);
        login.stamp(UUID.randomUUID());
        UUID current = UUID.randomUUID();
        LotterySyncPacket change = new LotterySyncPacket(null, java.util.Collections.emptyMap(), null);
        change.stamp(current);
        LotteryClientData.applySnapshot(change);
        LotteryClientData.applySnapshot(login);
        check(
            LotteryClientData.currentTeam()
                .equals(current.toString()),
            "Old team packet rejected");
        check(LotteryClientData.getPityCounter("a") == 0, "New team's empty pity snapshot wins");
        LotteryClientData.resetSession();
    }

    private static void failedWorldSwitchNeverServesOldPity() throws Exception {
        LotteryManager manager = LotteryManager.INSTANCE;
        Path old = Files.createTempDirectory("gtit-lottery-failed-old-");
        Path next = Files.createTempDirectory("gtit-lottery-unbound-new-");
        set(manager, "saveDir", old.toFile());
        Field field = ReflectTestHelper.field(LotteryManager.class, "pityCounters");
        @SuppressWarnings("unchecked")
        Map<UUID, Map<String, Integer>> counters = (Map<UUID, Map<String, Integer>>) field.get(manager);
        UUID id = UUID.randomUUID();
        counters.put(id, new java.util.HashMap<>(java.util.Collections.singletonMap("pool", 87)));
        Path blocker = Files.createDirectory(old.resolve(id + ".dat"));
        Files.write(blocker.resolve("keep"), new byte[] { 1 });
        try (RewardDeliveryTestPlayer actor = new RewardDeliveryTestPlayer(UUID.randomUUID(), false)) {
            actor.setWorldDirectory(next);
            boolean failed = false;
            try {
                manager.init(actor.world);
            } catch (IllegalStateException expected) {
                failed = true;
            }
            check(failed, "Failed old-world write prevents rebinding");
            failed = false;
            try {
                manager.getPityCounter(id, "pool");
            } catch (IllegalStateException expected) {
                failed = true;
            }
            check(failed, "Old pity cannot serve the next world after a failed transition");
            check(
                !Files.exists(
                    next.resolve("gtit_lottery")
                        .resolve(id + ".dat")),
                "Old cache never overwrites next world");
            check(Files.exists(blocker.resolve("keep")), "Old record remains intact");
        }
    }

    private static void set(LotteryManager manager, String name, Object value) throws Exception {
        Field field = ReflectTestHelper.field(LotteryManager.class, name);
        field.set(manager, value);
    }

}
