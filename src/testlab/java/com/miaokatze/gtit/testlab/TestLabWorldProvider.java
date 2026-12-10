// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.testlab;

import com.miaokatze.miaokatzecore.testlab.base.TestLabWorldProviderBase;

/** Empty world; never alters shared overworld WorldInfo, weather or gamerules. */
public final class TestLabWorldProvider extends TestLabWorldProviderBase {

    static final String SAVE_FOLDER = "GTIT-TESTLAB";
    static final int SPAWN_X = 0;
    static final int SPAWN_Y = 64;
    static final int SPAWN_Z = 0;

    public TestLabWorldProvider() {
        setSpawnCoordinates(SPAWN_X, SPAWN_Y, SPAWN_Z);
    }

    @Override
    public String getDimensionName() {
        return "GTIT Test Laboratory";
    }

    @Override
    public String getSaveFolder() {
        return SAVE_FOLDER;
    }

    @Override
    protected String chunkProviderLabel() {
        return "GTIT test laboratory void";
    }
}
