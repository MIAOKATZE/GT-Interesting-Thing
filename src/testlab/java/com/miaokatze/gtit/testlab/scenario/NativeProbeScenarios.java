// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.testlab.scenario;

import com.miaokatze.gtit.latte.LatteNativeScenario;
import com.miaokatze.gtit.latte.LattePlaythrough;
import com.miaokatze.gtit.testlab.TestLabRuntime;

/** Opt-in server probes. No scenario mutates production configuration or uses an online player's identity. */
public final class NativeProbeScenarios {

    private NativeProbeScenarios() {}

    public static void register() {
        TestLabRuntime.register(new LatteNativeScenario());
        TestLabRuntime.register(new LattePlaythrough());
        TestLabRuntime.register(new PocketNativeScenario());
        TestLabRuntime.register(new PocketRuntimeNativeScenario());
        TestLabRuntime.register(new MachineNativeScenario());
        TestLabRuntime.register(new RemoteVendingNativeScenario());
        TestLabRuntime.register(new TeamWalletNativeScenario());
        TestLabRuntime.register(new BusinessLifecycleScenario());
        TestLabRuntime.register(new GiftSystemNativeScenario());
        TestLabRuntime.register(new GiftHostPersistenceScenario(true));
        TestLabRuntime.register(new GiftHostPersistenceScenario(false));
        TestLabRuntime.register(new TradePresetsNativeScenario());
        TestLabRuntime.register(new PresetCatalogCheckScenario());
        TestLabRuntime.register(new NativeStressScenario());
        TestLabRuntime.register(new NativePersistenceScenario(true));
        TestLabRuntime.register(new NativePersistenceScenario(false));
        TestLabRuntime.register(new IOPortDrainScenario(false));
        TestLabRuntime.register(new IOPortDrainScenario(true));
        TestLabRuntime.register(new ExactInfinityStockScenario(true));
        TestLabRuntime.register(new ExactInfinityStockScenario(false));
    }
}
