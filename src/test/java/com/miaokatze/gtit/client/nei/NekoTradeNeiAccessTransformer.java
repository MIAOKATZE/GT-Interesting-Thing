// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.nei;

import java.io.IOException;

import com.google.common.io.CharSource;

import cpw.mods.fml.common.asm.transformers.AccessTransformer;

/** MCP-name equivalents of NEI's nei_at.cfg NBT rules for the headless Forge test loader. */
public final class NekoTradeNeiAccessTransformer extends AccessTransformer {

    public NekoTradeNeiAccessTransformer() throws IOException {
        super();
        processATFile(
            CharSource
                .wrap("public net.minecraft.nbt.NBTTagCompound tagMap\npublic net.minecraft.nbt.NBTTagList tagList\n"));
    }
}
