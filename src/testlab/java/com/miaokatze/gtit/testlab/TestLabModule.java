// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.testlab;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import net.minecraft.command.ICommandSender;
import net.minecraft.world.World;

import com.miaokatze.miaokatzecore.api.testlab.LabCase;
import com.miaokatze.miaokatzecore.api.testlab.LabModule;
import com.miaokatze.miaokatzecore.testlab.MiaoTestCommand;
import com.miaokatze.miaokatzecore.testlab.base.DimensionSnapshot;
import com.miaokatze.miaokatzecore.testlab.base.PlayerAccessPolicy;

/** Adapts the existing native scenario scheduler to the shared command and environment driver. */
public final class TestLabModule implements LabModule, MiaoTestCommand.OpisHoldHook {

    @Override
    public String id() {
        return "gtit";
    }

    @Override
    public boolean enabled() {
        return TestLabConfig.enabled && TestLabDimension.problem() == null;
    }

    @Override
    public List<LabCase> cases() {
        List<LabCase> result = new ArrayList<>();
        for (ProbeScenario scenario : TestLabRuntime.scenarios()) {
            String id = scenario.id();
            boolean ui = id.startsWith("client-ui-");
            boolean host = id.startsWith("native-gift-host-");
            LinkedHashSet<String> tags = new LinkedHashSet<>();
            tags.add(scenario.stress() ? "stress" : scenario.defaultEnabled() ? "suite" : "explicit");
            if (id.equals("client-ui-latte"))
                tags.addAll(Arrays.asList("owned-integrated", "singleplayer", "client-ui-opt-in"));
            else if (ui) tags.addAll(Arrays.asList("dedicated-test-client", "empty-inventory", "client-ui-opt-in"));
            if (id.equals("client-ui-vending")) tags.add("singleplayer");
            if (host) tags.addAll(Arrays.asList("integrated-host", "cross-jvm", "retains-real-reward"));
            if (id.startsWith("native-persistence-") || id.startsWith("native-infinity-exact-")) tags.add("cross-jvm");
            if (id.equals("native-remote-vending-team")) tags.add("empty-server-native-sessions");
            result.add(
                new LabCase(
                    id,
                    id,
                    ui ? "client-server" : host ? "client-server" : "server",
                    tags,
                    scenario.defaultEnabled() && !scenario.stress(),
                    ui || host));
        }
        return result;
    }

    @Override
    public void execute(ICommandSender sender, String[] args) {
        execute(sender, args, null);
    }

    @Override
    public void execute(ICommandSender sender, String[] args, String requestId) {
        String[] command = args.clone();
        if (command.length > 0 && "report".equals(command[0])) command[0] = "status";
        if (command.length > 0 && "run".equals(command[0])) {
            if (command.length == 1) command = new String[] { "suite" };
            else if ("all".equals(command[1])) {
                if (command.length != 2) throw new IllegalArgumentException("run all accepts no additional arguments");
                command = new String[] { "suite" };
            } else if (command.length == 2 && sender instanceof net.minecraft.entity.player.EntityPlayerMP
                && Arrays.asList("client-ui-pocket", "client-ui-vending")
                    .contains(command[1]))
                command = new String[] { "ui", "client-ui-pocket".equals(command[1]) ? "pocket" : "vending" };
            else if (Arrays.asList("suite", "stress", "profile")
                .contains(command[1])) command = Arrays.copyOfRange(command, 1, command.length);
        }
        if (requestId != null) {
            command = Arrays.copyOf(command, command.length + 2);
            command[command.length - 2] = "--request";
            command[command.length - 1] = requestId;
        }
        new TestLabCommand().executeStrict(sender, command);
    }

    @Override
    public String status() {
        return TestLabRuntime.INSTANCE.status();
    }

    @Override
    public Map<String, Object> snapshot() {
        return TestLabRuntime.INSTANCE.snapshot();
    }

    @Override
    public Map<String, Object> dimensionInfo() {
        return DimensionSnapshot.builder()
            .dimensionId(TestLabConfig.dimensionId)
            .providerId(TestLabConfig.dimensionId)
            .saveFolder(TestLabWorldProvider.SAVE_FOLDER)
            .registered(TestLabDimension.isRegistered())
            .loaded(TestLabDimension.isLoaded())
            .accessPolicy(PlayerAccessPolicy.ALLOW_PROBES)
            .spawnPos(TestLabWorldProvider.SPAWN_X, TestLabWorldProvider.SPAWN_Y, TestLabWorldProvider.SPAWN_Z)
            .activeTickets(TestLabRuntime.INSTANCE.activeTickets())
            .cleanupPending(TestLabRuntime.INSTANCE.isCleanupPending())
            .build()
            .toMap();
    }

    @Override
    public boolean ownsWorld(World world) {
        return enabled() && TestLabDimension.ownsWorld(world);
    }

    @Override
    public void acquireHold(String reason) {
        if (!enabled()) return;
        TestLabRuntime.INSTANCE.acquireOpisHold(reason);
    }

    @Override
    public void releaseHold(String reason) {
        TestLabRuntime.INSTANCE.releaseOpisHold(reason);
    }
}
