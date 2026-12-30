// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
