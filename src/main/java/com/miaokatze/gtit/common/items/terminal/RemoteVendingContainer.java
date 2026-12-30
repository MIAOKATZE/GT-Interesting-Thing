// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.terminal;

import com.cleanroommc.modularui.screen.ModularContainer;

/** Standard MUI container with an explicit per-opening remote authority. */
public final class RemoteVendingContainer extends ModularContainer {

    private final RemoteVendingSession session;

    public RemoteVendingContainer(RemoteVendingSession session) {
        this.session = session;
    }

    public RemoteVendingSession getRemoteSession() {
        return session;
    }
}
