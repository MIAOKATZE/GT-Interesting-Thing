// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.pocket;

/**
 * 轻量聚合调度入口，依次调用各业务子域测试类并汇总输出。
 * 保持 {@code build.gradle.kts} 中的 {@code runPocketTest} 无需改动即可全量运行。
 */
public class NekoPocketModelTest {

    public static void main(String[] args) {
        PocketTestFixtures.ensurePlainItemRegistered();
        PocketBindingTest.runAll();
        PocketBoundaryAndArchTest.runAll();
        PocketCapPolicyTest.runAll();
        PocketChannelDriverTest.runAll();
        PocketChannelPersistTest.runAll();
        PocketConfigPanelTest.runAll();
        PocketEssenceAndLocaleTest.runAll();
        PocketEssenceDistillTest.runAll();
        PocketEssencePhialTest.runAll();
        PocketEssenceStoreTest.runAll();
        PocketFluidChannelTest.runAll();
        PocketFluidOpsTest.runAll();
        PocketGhostFlagsTest.runAll();
        PocketGhostMemoryAndDragTest.runAll();
        PocketGhostRequestTest.runAll();
        PocketKeybindAndWearableTest.runAll();
        PocketMageCrystalTest.runAll();
        PocketMagePassiveTest.runAll();
        PocketMagnetBehaviorTest.runAll();
        PocketMagnetFilterTest.runAll();
        PocketSlotMathTest.runAll();
        PocketStorageAndStackLimitTest.runAll();
        PocketUpgradeSwitchTest.runAll();
        System.out.println("[com.miaokatze.gtit.common.items.pocket.NekoPocketModelTest] 全部子套件通过");
    }
}
