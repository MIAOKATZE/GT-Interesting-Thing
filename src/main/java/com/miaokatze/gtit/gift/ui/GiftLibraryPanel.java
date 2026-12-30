// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.gift.ui;

import com.miaokatze.gtit.client.gui.NekoWorkbenchPanel;

/** All normal close routes, including Escape, pass through the same draft guard. */
final class GiftLibraryPanel extends NekoWorkbenchPanel {

    private Runnable requestClose = () -> {};

    GiftLibraryPanel() {
        super("gift_library");
    }

    void requestClose(Runnable requestClose) {
        this.requestClose = requestClose;
    }

    @Override
    public void closeIfOpen() {
        if (isOpen()) requestClose.run();
    }

    void closeApproved() {
        super.closeIfOpen();
    }
}
