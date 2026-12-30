// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade;

/** Page navigation identity, independent of preset ownership and per-trade default overrides. */
public enum NekoPageSource {

    DEFAULT,
    PRESET,
    CUSTOM;

    public boolean canCreateTrade() {
        return this != PRESET;
    }
}
