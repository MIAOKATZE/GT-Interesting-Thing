// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.testlab;

import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.testlab.base.TestLabDimensionBase;

/** Never remap an existing dimension or adopt its saved data. */
public final class TestLabDimension {

    private static volatile TestLabDimensionBase delegate;
    private static volatile String problem = "disabled";

    private TestLabDimension() {}

    static void register() {
        if (!TestLabConfig.enabled) {
            problem = "disabled";
            return;
        }
        TestLabDimensionBase base = new TestLabDimensionBase(
            TestLabConfig.dimensionId,
            TestLabWorldProvider.class,
            false,
            "GTIT");
        if (!base.register(true)) {
            problem = base.problem();
            GTInterestingThing.LOG.error("[GTIT-LAB] {}. No existing world was modified.", problem);
            return;
        }
        delegate = base;
        problem = null;
    }

    public static String problem() {
        return problem;
    }

    static boolean isRegistered() {
        TestLabDimensionBase base = delegate;
        return TestLabConfig.enabled && problem == null && base != null && base.isRegistered();
    }

    static boolean isLoaded() {
        if (!TestLabConfig.enabled || problem != null) return false;
        return ownsWorld(DimensionManager.getWorld(TestLabConfig.dimensionId));
    }

    public static boolean isLab(World world) {
        if (!TestLabConfig.enabled || problem != null) return false;
        TestLabDimensionBase base = delegate;
        if (base != null) return base.isLab(world);
        return world != null && world.provider instanceof TestLabWorldProvider
            && world.provider.dimensionId == TestLabConfig.dimensionId;
    }

    /** 4-layer exact-world ownership check delegating to {@link TestLabDimensionBase}. */
    public static boolean ownsWorld(World world) {
        if (!TestLabConfig.enabled || problem != null) return false;
        TestLabDimensionBase base = delegate;
        if (base != null) return base.ownsWorld(world);
        return TestLabDimensionBase
            .ownsWorld(world, TestLabConfig.dimensionId, TestLabConfig.dimensionId, TestLabWorldProvider.class);
    }

    public static WorldServer world() {
        if (problem != null) throw new IllegalStateException(problem);
        TestLabDimensionBase base = delegate;
        if (base != null) return base.world();
        throw new IllegalStateException("GTIT laboratory dimension is not registered");
    }
}
