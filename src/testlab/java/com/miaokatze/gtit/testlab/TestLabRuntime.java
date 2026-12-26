// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.testlab;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.event.world.WorldEvent;

import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.api.testlab.LabEvents;
import com.miaokatze.miaokatzecore.api.testlab.LabRegistry;
import com.miaokatze.miaokatzecore.api.testlab.LabResult;
import com.miaokatze.miaokatzecore.testlab.MiaoTestCommand;
import com.miaokatze.miaokatzecore.testlab.runtime.ChunkTicketGuard;
import com.miaokatze.miaokatzecore.testlab.runtime.ReportRetryWriter;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Cooperative single-run scheduler. World operations stay on the server thread; completed reports use Core
 * {@link ReportRetryWriter} with atomic publishing and bounded cross-tick retries.
 */
public final class TestLabRuntime {

    public static final TestLabRuntime INSTANCE = new TestLabRuntime();
    private static final Map<String, ProbeScenario> SCENARIOS = new LinkedHashMap<>();
    private final Deque<ProbeScenario> remaining = new ArrayDeque<>();
    private final List<Double> tickSamples = new ArrayList<>();
    private final ReportRetryWriter reportWriter = new ReportRetryWriter();
    private TestLabReport report;
    private volatile TestLabReport lastCompleted;
    private TestLabReport pendingReport;
    private int pendingReportCompletedBaseline;
    private ProbeContext context;
    private ProbeTask task;
    private WorldServer world;
    private boolean resetting;
    private boolean refresh;
    private String refreshRequestId;
    private int taskTicks;
    private int tickCount;
    private long stepNanos;
    private long worstStepNanos;
    private long tickStarted;
    private long startNanos;
    private long cleanupNanos;
    private boolean executing;
    private boolean finishRequested;
    private ChunkTicketGuard<WorldServer, ForgeChunkManager.Ticket> ticketGuard;
    private final List<net.minecraft.entity.Entity> spawned = new ArrayList<>();

    private TestLabRuntime() {}

    public static void initialize(FMLPreInitializationEvent event) {
        TestLabConfig.load(event.getModConfigurationDirectory());
        if (!TestLabConfig.enabled) return;
        try {
            Class
                .forName("com.miaokatze.miaokatzecore.testlab.LabDriver", false, TestLabRuntime.class.getClassLoader());
        } catch (ClassNotFoundException absent) {
            throw new IllegalStateException(
                "GTIT testlab requires the matching MiaoKatzeCore -testlab replacement JAR for isolated world policy.",
                absent);
        }
        TestLabDimension.register();
        if (TestLabDimension.problem() != null) return;
        com.miaokatze.gtit.latte.LatteWeaponProbe.registerCarbine();
        registerScenarios();
        FMLCommonHandler.instance()
            .bus()
            .register(INSTANCE);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(INSTANCE);
        TestLabUiNetwork.initialize();
        TestLabModule module = new TestLabModule();
        LabRegistry.register(module);
        MiaoTestCommand.registerOpisHoldHook(module.id(), module);
        ForgeChunkManager.setForcedChunkLoadingCallback(
            GTInterestingThing.instance,
            (tickets, loadedWorld) -> {
                for (ForgeChunkManager.Ticket stale : tickets) ForgeChunkManager.releaseTicket(stale);
            });
    }

    static void registerScenarios() {
        BasicProbeScenarios.register();
        com.miaokatze.gtit.testlab.scenario.NativeProbeScenarios.register();
        TestLabUiNetwork.registerScenario();
        register(new TestLabVendingFixture());
    }

    public static void register(ProbeScenario scenario) {
        if (scenario == null || !scenario.id()
            .matches("[a-z0-9][a-z0-9_-]{0,63}") || SCENARIOS.putIfAbsent(scenario.id(), scenario) != null)
            throw new IllegalArgumentException("Duplicate or invalid test scenario");
    }

    public static void serverStarting(FMLServerStartingEvent event) {
        if (TestLabConfig.enabled && TestLabDimension.problem() == null)
            event.registerServerCommand(new TestLabCommand());
    }

    static List<ProbeScenario> scenarios() {
        return new ArrayList<>(SCENARIOS.values());
    }

    public static List<String> scenarioIds() {
        return new ArrayList<>(SCENARIOS.keySet());
    }

    public Map<String, Object> snapshot() {
        Map<String, Object> facts = new LinkedHashMap<>();
        TestLabReport visible = report != null ? report : lastCompleted;
        facts.put("runId", visible == null ? null : visible.runId);
        facts.put("state", report != null ? resetting ? "cleaning" : "running" : resetting ? "cleaning" : "idle");
        facts.put("outcome", visible == null ? null : visible.status);
        facts.put(
            "reportPath",
            visible == null || TestLabConfig.reportDirectory == null ? null
                : new java.io.File(TestLabConfig.reportDirectory, visible.runId + ".json").getAbsolutePath());
        facts.put("reportWritten", visible != null && visible.written);
        facts.put("reportError", visible == null ? null : visible.writeError);
        facts.put("cleanupPending", isCleanupPending());
        facts.put("taskId", context == null ? null : context.scenarioId());
        facts.put("remainingTasks", remaining.size());
        String activeScenario = context == null ? null : context.scenarioId();
        facts.put(
            "actor",
            activeScenario == null ? null
                : activeScenario.startsWith("native-gift-host-") ? "real-integrated-host"
                    : activeScenario.startsWith("client-ui-") ? "real-test-client"
                        : activeScenario.equals("native-remote-vending-team") ? "synthetic-owned-native-session"
                            : "synthetic-disconnected");
        facts.put(
            "transport",
            activeScenario == null ? null
                : activeScenario.equals("native-remote-vending-team") ? "embedded-netty-no-socket"
                    : activeScenario.startsWith("client-ui-") ? "physical-client-network" : "in-process");
        return facts;
    }

    public String status() {
        return "enabled=" + TestLabConfig.enabled
            + " dimension="
            + TestLabConfig.dimensionId
            + " problem="
            + TestLabDimension.problem()
            + " active="
            + (report == null ? "none" : report.runId)
            + " remaining="
            + remaining.size()
            + " cleaning="
            + resetting
            + " scenarios="
            + SCENARIOS.keySet();
    }

    public String run(String mode, String id, int iterations) {
        return run(mode, id, iterations, null);
    }

    public String run(String mode, String id, int iterations, String requestId) {
        if (!TestLabConfig.enabled || TestLabDimension.problem() != null)
            throw new IllegalStateException("Test laboratory disabled or conflicted");
        if (report != null || resetting) throw new IllegalStateException("Laboratory busy; use status or reset");
        if (iterations < 1 || iterations > TestLabConfig.maxIterations)
            throw new IllegalArgumentException("Iteration limit: " + TestLabConfig.maxIterations);
        List<ProbeScenario> selected = new ArrayList<>();
        if (id != null) {
            ProbeScenario scenario = SCENARIOS.get(id);
            if (scenario == null) throw new IllegalArgumentException("Unknown scenario: " + id);
            selected.add(scenario);
        } else {
            for (ProbeScenario scenario : SCENARIOS.values())
                if (scenario.defaultEnabled() && scenario.stress() == "stress".equals(mode)) selected.add(scenario);
        }
        if (selected.isEmpty()) throw new IllegalArgumentException("No scenarios selected");
        report = new TestLabReport(mode);
        report.environment.put("requestId", requestId);
        report.environment.put("iterations", iterations);
        report.environment.put(
            "selectedScenarios",
            selected.stream()
                .map(ProbeScenario::id)
                .toArray(String[]::new));
        for (int i = 0; i < iterations; i++) remaining.addAll(selected);
        LabEvents.publish("gtit", report.runId, null, "run.started", null, null, "pending");
        resetting = true;
        tickSamples.clear();
        tickCount = 0;
        stepNanos = worstStepNanos = startNanos = cleanupNanos = 0;
        GTInterestingThing.LOG.info(
            "[GTIT-LAB] START run={} mode={} tasks={} request={}",
            report.runId,
            mode,
            remaining.size(),
            requestId == null ? "-" : requestId);
        return report.runId;
    }

    /** Cooperative cancellation; cleanup remains pending until the normal server-tick journal is drained. */
    public String cancel(String requestId) {
        refresh = false;
        refreshRequestId = null;
        if (report == null) {
            TestLabUiNetwork.stop();
            TestLabVendingFixture.stop();
            return resetting ? "No active run; owned-fixture cleanup pending" : "No active run";
        }
        String run = report.runId;
        report.environment.put("cancelRequestId", requestId);
        report.add("harness", "cancelled", "CANCELLED", "Explicit stop/cancel; cleanup scheduled");
        LabEvents.publish(
            "gtit",
            run,
            context == null ? null : context.scenarioId(),
            "run.cancelled",
            null,
            LabResult.CANCELLED,
            "pending");
        closeTask();
        remaining.clear();
        TestLabUiNetwork.stop();
        TestLabVendingFixture.stop();
        resetting = true;
        return "Cancellation accepted run=" + run + "; cleanup pending";
    }

    public void reset(boolean runAfter) {
        reset(runAfter, null);
    }

    public void reset(boolean runAfter, String requestId) {
        if (report != null) {
            report.add("harness", "interrupted", "FAIL", "Explicit reset cancelled the active run");
            LabEvents.publish("gtit", report.runId, null, "run.cancelled", "reset", LabResult.CANCELLED, "pending");
            closeTask();
            remaining.clear();
        }
        TestLabUiNetwork.stop();
        TestLabVendingFixture.stop();
        refresh = runAfter;
        refreshRequestId = requestId;
        resetting = true;
    }

    @SubscribeEvent
    public void onEntityJoin(net.minecraftforge.event.entity.EntityJoinWorldEvent event) {
        TestLabUiNetwork.onEntityJoin(event);
        TestLabVendingFixture.onEntityJoin(event);
        boolean markedDrop = event.entity instanceof net.minecraft.entity.item.EntityItem drop && report != null
            && TestLabUiNetwork.marked(drop.getEntityItem(), report.runId);
        if (context != null && (executing || markedDrop)
            && event.world == world
            && TestLabDimension.isLab(event.world)
            && !(event.entity instanceof net.minecraft.entity.player.EntityPlayer)
            && Math.abs(event.entity.posX - context.x(0)) <= 256
            && Math.abs(event.entity.posZ) <= 256) {
            event.entity.getEntityData()
                .setString("GTITTestLabRun", report.runId);
            spawned.add(event.entity);
        }
    }

    @SubscribeEvent
    public void onLogout(cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent event) {
        TestLabUiNetwork.onLogout(event.player);
        TestLabVendingFixture.onLogout(event.player);
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        if (event.world == null || event.world.isRemote) return;
        if (!TestLabDimension.isLab(event.world)) return;
        MinecraftServer server = MinecraftServer.getServer();
        boolean serverRunning = server != null && server.isServerRunning();
        if (ticketGuard != null) {
            ticketGuard.onWorldUnload(false, serverRunning);
        }
        if (world == event.world) {
            world = null;
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            tickStarted = System.nanoTime();
            return;
        }
        TestLabUiNetwork.tick();
        tickReportWriter();
        if (report == null && !resetting) return;
        boolean measured = report != null;
        try {
            world = TestLabDimension.world();
            pin(world, 0, 0);
            TestLabOwnership owned = TestLabOwnership.get(world);
            if (resetting) {
                long begin = System.nanoTime();
                try {
                    owned.clean(world, TestLabConfig.cleanupPerTick);
                } finally {
                    cleanupNanos += System.nanoTime() - begin;
                }
                if (owned.size() != 0) return;
                resetting = false;
                if (report == null) {
                    releaseRunTickets();
                    GTInterestingThing.LOG.info("[GTIT-LAB] RESET_COMPLETE");
                    if (refresh) {
                        refresh = false;
                        run("suite", null, 1, refreshRequestId);
                        refreshRequestId = null;
                    }
                    return;
                }
            }
            if (task == null) {
                if (remaining.isEmpty()) {
                    finishRequested = true;
                    return;
                }
                ProbeScenario scenario = remaining.removeFirst();
                context = new ProbeContext(world, report, scenario.id(), scenario.stress());
                LabEvents.publish("gtit", report.runId, scenario.id(), "task.started", null, null, "pending");
                taskTicks = 0;
                long begin = System.nanoTime();
                executing = true;
                try {
                    task = scenario.start(context);
                } finally {
                    executing = false;
                    startNanos += System.nanoTime() - begin;
                }
                if (task == null) throw new IllegalStateException("Scenario returned null task: " + scenario.id());
                return;
            }
            long start = System.nanoTime();
            boolean done;
            try {
                executing = true;
                done = task.tick();
            } finally {
                executing = false;
                long duration = System.nanoTime() - start;
                stepNanos += duration;
                worstStepNanos = Math.max(worstStepNanos, duration);
            }
            if (++taskTicks >= TestLabConfig.timeoutTicks && !done) {
                context.check("timeout", false, "Scenario exceeded " + TestLabConfig.timeoutTicks + " ticks");
                done = true;
            }
            if (done) {
                closeTask();
                resetting = true;
            }
        } catch (Exception | AssertionError | LinkageError error) {
            if (report != null) {
                report.add("harness", "exception", "FAIL", error.toString());
                closeTask();
                remaining.clear();
                if (resetting) finishRequested = true;
                else resetting = true;
            }
            if (report == null) resetting = false;
            GTInterestingThing.LOG.error("[GTIT-LAB] Operation failed", error);
        } finally {
            if (measured) {
                if (tickSamples.size() < 4096) tickSamples.add((System.nanoTime() - tickStarted) / 1_000_000.0);
                tickCount++;
            }
            if (finishRequested) {
                finishRequested = false;
                finish();
                resetting = false;
                releaseRunTickets();
                if (refresh) {
                    refresh = false;
                    if (world != null && TestLabOwnership.get(world)
                        .size() == 0) run("suite", null, 1, refreshRequestId);
                    else GTInterestingThing.LOG
                        .error("[GTIT-LAB] Refresh aborted because fixture cleanup is incomplete");
                    refreshRequestId = null;
                }
            }
        }
    }

    private void closeTask() {
        long begin = System.nanoTime();
        executing = true;
        if (task != null) {
            try {
                task.close();
            } catch (Exception | AssertionError | LinkageError error) {
                if (report != null) report.add("harness", "task-cleanup", "FAIL", error.toString());
            }
        }
        task = null;
        if (context != null) {
            context.close();
            LabEvents.publish("gtit", report.runId, context.scenarioId(), "task.finished", null, null, "pending");
        }
        context = null;
        for (net.minecraft.entity.Entity entity : spawned) entity.setDead();
        spawned.clear();
        executing = false;
        cleanupNanos += System.nanoTime() - begin;
    }

    private void finish() {
        if (report == null) return;
        report.metrics.put("schedulerTicks", (double) tickCount);
        report.metrics.put("probeStepMillis", stepNanos / 1_000_000.0);
        report.metrics.put("worstProbeStepMillis", worstStepNanos / 1_000_000.0);
        report.metrics.put("scenarioStartMillis", startNanos / 1_000_000.0);
        report.metrics.put("cleanupMillis", cleanupNanos / 1_000_000.0);
        int ownedRemaining = world == null ? -1
            : TestLabOwnership.get(world)
                .size();
        report.environment.put("ownedBlocksRemaining", ownedRemaining);
        report.environment.put("ownedRemaining", ownedRemaining);
        report.environment.put("cleanupComplete", ownedRemaining == 0 && context == null && spawned.isEmpty());
        report.environment.put(
            "tickMeasurementScope",
            "ServerTick START through lab END handler, including probe start/steps/cleanup; first 4096 active ticks");
        if (ownedRemaining != 0) report.add(
            "harness",
            "owned-block-cleanup",
            "FAIL",
            "Cleanup pending; remaining=" + ownedRemaining + "; next reset retries only owned fixtures");
        if (!tickSamples.isEmpty()) {
            Collections.sort(tickSamples);
            report.metrics.put("serverTickP50Millis", tickSamples.get(tickSamples.size() / 2));
            report.metrics.put("serverTickP95Millis", tickSamples.get((tickSamples.size() - 1) * 95 / 100));
            report.metrics.put("serverTickMaxMillis", tickSamples.get(tickSamples.size() - 1));
            report.metrics.put("serverTickSamples", (double) tickSamples.size());
        }
        LabEvents.publish(
            "gtit",
            report.runId,
            null,
            "cleanup.finished",
            null,
            ownedRemaining == 0 ? LabResult.PASS : LabResult.RECOVERY_PENDING,
            ownedRemaining == 0 ? "complete" : "pending");
        report.finish();
        LabEvents.publish(
            "gtit",
            report.runId,
            null,
            "run.finished",
            null,
            LabResult.valueOf(report.status),
            ownedRemaining == 0 ? "complete" : "pending");
        TestLabReport completed = report;
        lastCompleted = completed;
        report = null;
        enqueueReport(completed);
    }

    public static void serverStopping() {
        if (!TestLabConfig.enabled) return;
        INSTANCE.closeTask();
        WorldServer loaded = net.minecraftforge.common.DimensionManager.getWorld(TestLabConfig.dimensionId);
        if (TestLabDimension.isLab(loaded) && (INSTANCE.report != null || INSTANCE.resetting)) {
            long begin = System.nanoTime();
            try {
                TestLabOwnership.get(loaded)
                    .clean(loaded, 4096);
            } catch (Exception | AssertionError | LinkageError error) {
                if (INSTANCE.report != null)
                    INSTANCE.report.add("harness", "shutdown-cleanup", "FAIL", error.toString());
                GTInterestingThing.LOG
                    .error("[GTIT-LAB] Shutdown cleanup incomplete; persistent manifest retained", error);
            } finally {
                INSTANCE.cleanupNanos += System.nanoTime() - begin;
            }
        }
        if (INSTANCE.report != null) {
            INSTANCE.report.add("harness", "server-stopped", "FAIL", "Interrupted run; never resumed as a success");
            INSTANCE.finish();
        }
        INSTANCE.remaining.clear();
        INSTANCE.world = null;
        if (INSTANCE.ticketGuard != null) {
            INSTANCE.ticketGuard.onWorldUnload(false, false);
            INSTANCE.ticketGuard = null;
        }
        INSTANCE.resetting = INSTANCE.refresh = false;
        INSTANCE.refreshRequestId = null;
        TestLabUiNetwork.stop();
        TestLabVendingFixture.stop();
        INSTANCE.flushReportsOnShutdown();
    }

    static void pin(WorldServer world, int x, int z) {
        if (!TestLabDimension.ownsWorld(world)) {
            throw new IllegalStateException("Laboratory world is not owned or no longer registered");
        }
        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        ChunkTicketGuard<WorldServer, ForgeChunkManager.Ticket> guard = INSTANCE.ticketGuard();
        guard.forceChunk(world, chunkX, chunkZ);
        guard.loadAndVerifyChunk(world, chunkX, chunkZ);
    }

    boolean isCleanupPending() {
        TestLabReport visible = report != null ? report : lastCompleted;
        return resetting || context != null
            || !spawned.isEmpty()
            || (report == null && visible != null && !Boolean.TRUE.equals(visible.environment.get("cleanupComplete")));
    }

    int activeTickets() {
        return ticketGuard == null ? 0 : ticketGuard.activeTicketCount();
    }

    void acquireOpisHold(String reason) {
        if (!TestLabConfig.enabled || TestLabDimension.problem() != null) return;
        WorldServer labWorld = TestLabDimension.world();
        ticketGuard()
            .acquireHold(labWorld, TestLabWorldProvider.SPAWN_X >> 4, TestLabWorldProvider.SPAWN_Z >> 4, reason);
    }

    void releaseOpisHold(String reason) {
        if (ticketGuard == null) return;
        ticketGuard.releaseHold(reason);
    }

    private ChunkTicketGuard<WorldServer, ForgeChunkManager.Ticket> ticketGuard() {
        if (ticketGuard == null) {
            ticketGuard = ChunkTicketGuard.forForge(GTInterestingThing.instance, "gtit-testlab");
        }
        return ticketGuard;
    }

    private void releaseRunTickets() {
        if (ticketGuard == null) return;
        if (ticketGuard.hasActiveHolds()) {
            if (ticketGuard.beginStagedRelease(Integer.MAX_VALUE) > 0) {
                ticketGuard.tickStagedRelease();
            }
        } else {
            ticketGuard.releaseAll();
        }
    }

    private void enqueueReport(TestLabReport completed) {
        int beforeCompleted = reportWriter.completedJobCount();
        if (!completed.publish(reportWriter) && reportWriter.pendingJobCount() > 0) {
            pendingReport = completed;
            pendingReportCompletedBaseline = beforeCompleted;
        }
    }

    private void tickReportWriter() {
        if (reportWriter.pendingJobCount() <= 0) return;
        if (reportWriter.tick() == 0 && pendingReport != null) {
            completePendingReport();
        }
    }

    private void flushReportsOnShutdown() {
        int maxSteps = reportWriter.maxRetryTicks() + 1;
        for (int i = 0; i < maxSteps && reportWriter.pendingJobCount() > 0; i++) {
            reportWriter.tick();
        }
        if (pendingReport != null) {
            completePendingReport();
        }
        if (!reportWriter.shutdown(3000L)) {
            GTInterestingThing.LOG.error("[GTIT-LAB] REPORT_FAILED shutdown timed out while flushing reports");
        }
    }

    private void completePendingReport() {
        TestLabReport finishedReport = pendingReport;
        pendingReport = null;
        if (reportWriter.completedJobCount() > pendingReportCompletedBaseline) {
            finishedReport.markWritten(finishedReport.reportPath());
        } else {
            finishedReport.markWriteFailed(
                "ReportRetryWriter exhausted retries for " + finishedReport.reportPath()
                    .toAbsolutePath());
        }
    }
}
