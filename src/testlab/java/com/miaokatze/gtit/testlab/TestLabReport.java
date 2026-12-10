// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.testlab;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.gson.GsonBuilder;
import com.miaokatze.gtit.Tags;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.api.testlab.ArtifactIdentity;
import com.miaokatze.miaokatzecore.api.testlab.LabEvents;
import com.miaokatze.miaokatzecore.api.testlab.LabResult;
import com.miaokatze.miaokatzecore.testlab.runtime.ReportRetryWriter;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;

final class TestLabReport {

    final int schema = 1;
    final String runId = UUID.randomUUID()
        .toString();
    final String mode;
    final String startedAt = Instant.now()
        .toString();
    String finishedAt;
    String status;
    transient volatile boolean written;
    transient volatile String writeError;
    final Map<String, Object> environment = new LinkedHashMap<>();
    final Map<String, Double> metrics = new LinkedHashMap<>();
    final List<Map<String, String>> cases = new ArrayList<>();
    private transient final long startNanos = System.nanoTime();

    TestLabReport(String mode) {
        this(mode, true);
    }

    TestLabReport(String mode, boolean captureEnvironment) {
        this.mode = mode;
        if (!captureEnvironment) return;
        environment.put("gtitVersion", Tags.VERSION);
        environment.put(
            "artifactIdentity",
            ArtifactIdentity.capture(GTInterestingThing.class)
                .asMap());
        environment.put(
            "testlabIdentity",
            ArtifactIdentity.capture(TestLabReport.class)
                .asMap());
        environment.put("javaVersion", System.getProperty("java.version"));
        environment.put("jvm", System.getProperty("java.vm.name"));
        environment.put("os", System.getProperty("os.name"));
        environment.put(
            "processors",
            Runtime.getRuntime()
                .availableProcessors());
        environment.put(
            "maxHeapBytes",
            Runtime.getRuntime()
                .maxMemory());
        environment.put("dimensionId", TestLabConfig.dimensionId);
        environment.put("visualAcceptance", "not performed; client acknowledgements only establish screen opening");
        Map<String, String> mods = new LinkedHashMap<>();
        for (ModContainer mod : Loader.instance()
            .getActiveModList()) mods.put(mod.getModId(), mod.getVersion());
        environment.put("mods", mods);
    }

    void add(String scenario, String name, String result, String detail) {
        Map<String, String> entry = new LinkedHashMap<>();
        entry.put("scenario", scenario);
        entry.put("check", name);
        entry.put("status", result);
        entry.put("detail", detail);
        cases.add(entry);
        LabEvents.publish(
            "gtit",
            runId,
            scenario,
            "FAIL".equals(result) ? "failure" : "check",
            name,
            LabResult.valueOf(result),
            "pending");
    }

    void finish() {
        finishedAt = Instant.now()
            .toString();
        metrics.put("wallMillis", (System.nanoTime() - startNanos) / 1_000_000.0);
        long failed = cases.stream()
            .filter(entry -> "FAIL".equals(entry.get("status")))
            .count();
        long passed = cases.stream()
            .filter(entry -> "PASS".equals(entry.get("status")))
            .count();
        long cancelled = cases.stream()
            .filter(entry -> "CANCELLED".equals(entry.get("status")))
            .count();
        long skipped = cases.stream()
            .filter(entry -> "SKIP".equals(entry.get("status")))
            .count();
        metrics.put("passed", (double) passed);
        metrics.put("failed", (double) failed);
        metrics.put("skipped", (double) skipped);
        metrics.put("cancelled", (double) cancelled);
        boolean incompleteCoverage = false;
        Object selected = environment.get("selectedScenarios");
        if (selected instanceof String[]ids) for (String id : ids) {
            boolean executed = cases.stream()
                .anyMatch(
                    entry -> id.equals(entry.get("scenario"))
                        && ("PASS".equals(entry.get("status")) || "FAIL".equals(entry.get("status"))));
            if (!executed) incompleteCoverage = true;
        }
        status = failed > 0 ? "FAIL"
            : cancelled > 0 ? "CANCELLED" : passed > 0 && !incompleteCoverage ? "PASS" : "SKIP";
    }

    Path reportPath() {
        return new File(TestLabConfig.reportDirectory, runId + ".json").toPath();
    }

    /** Enqueues atomic report publication via Core {@link ReportRetryWriter} with cross-tick retry support. */
    boolean publish(ReportRetryWriter retryWriter) {
        Path output = reportPath();
        Path errorReceipt = output.resolveSibling(runId + ".error.json");
        try {
            byte[] payload = new GsonBuilder().setPrettyPrinting()
                .disableHtmlEscaping()
                .create()
                .toJson(this)
                .getBytes(StandardCharsets.UTF_8);
            boolean immediate = retryWriter.enqueue(Collections.singletonMap(output, payload), errorReceipt, null);
            if (immediate) {
                markWritten(output);
            } else if (retryWriter.pendingJobCount() == 0) {
                markWriteFailed("ReportRetryWriter failed to publish " + output.toAbsolutePath());
            }
            return immediate;
        } catch (Exception | LinkageError error) {
            markWriteFailed(error);
            return false;
        }
    }

    void markWritten(Path output) {
        written = true;
        writeError = null;
        LabEvents.publish(
            "gtit",
            runId,
            null,
            "report.written",
            null,
            LabResult.valueOf(status),
            Boolean.TRUE.equals(environment.get("cleanupComplete")) ? "complete" : "pending");
        GTInterestingThing.LOG
            .info("[GTIT-LAB] COMPLETE run={} status={} report={}", runId, status, output.toAbsolutePath());
    }

    void markWriteFailed(String reason) {
        writeError = reason;
        LabEvents.publish("gtit", runId, null, "report.failed", null, LabResult.FAIL, "unknown");
        GTInterestingThing.LOG.error("[GTIT-LAB] REPORT_FAILED run={} reason={}", runId, reason);
    }

    private void markWriteFailed(Throwable error) {
        writeError = error.toString();
        LabEvents.publish("gtit", runId, null, "report.failed", null, LabResult.FAIL, "unknown");
        GTInterestingThing.LOG.error("[GTIT-LAB] REPORT_FAILED run=" + runId, error);
    }
}
