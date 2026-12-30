// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.asm;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import com.gtnewhorizon.gtnhmixins.ILateMixinLoader;
import com.gtnewhorizon.gtnhmixins.LateMixin;

/** Only BetterQuesting owns the distinction between a new completion and copied progress. */
@LateMixin
public final class GtitBqLateMixinLoader implements ILateMixinLoader {

    @Override
    public String getMixinConfig() {
        return "mixins.gtit.bq.json";
    }

    @Override
    public List<String> getMixins(Set<String> loadedMods) {
        return loadedMods != null && loadedMods.contains("betterquesting")
            ? Collections.singletonList("bq.MixinQuestInstanceGift")
            : Collections.emptyList();
    }
}
