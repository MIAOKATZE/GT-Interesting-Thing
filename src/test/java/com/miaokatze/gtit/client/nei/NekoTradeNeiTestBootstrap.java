// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.nei;

import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;

/** Install NEI's NBT access rules before the test suite or vanilla bootstrap resolves NBT classes. */
public final class NekoTradeNeiTestBootstrap {

    public static void main(String[] args) throws Exception {
        if (NekoTradeNeiTestBootstrap.class.getClassLoader() instanceof net.minecraft.launchwrapper.LaunchClassLoader) {
            java.lang.reflect.Field side = ReflectTestHelper
                .field(cpw.mods.fml.relauncher.FMLRelaunchLog.class, "side");
            side.set(null, cpw.mods.fml.relauncher.Side.SERVER);
            ReflectTestHelper
                .set(cpw.mods.fml.relauncher.FMLRelaunchLog.class, null, "minecraftHome", new java.io.File("."));
            ((net.minecraft.launchwrapper.LaunchClassLoader) NekoTradeNeiTestBootstrap.class.getClassLoader())
                .registerTransformer("com.miaokatze.gtit.client.nei.NekoTradeNeiAccessTransformer");
        }
        if (!MinecraftTestBootstrap.enter(NekoTradeNeiTestBootstrap.class, args)) return;
        NekoTradeRecipeHandlerTest.main(args);
    }
}
