// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.gui;

import java.util.Collections;
import java.util.function.Consumer;

import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widgets.textfield.TextEditorWidget;

/** Keep a valid cursor row even for an empty draft. MUI2 reports edits through the field handler. */
public class NekoComposeTextEditor extends TextEditorWidget {

    private Consumer<String> changeListener;

    public NekoComposeTextEditor() {
        handler.setMaxLines(20);
        setComposeText("");
        setTextAlignment(Alignment.TopLeft);
        padding(4, 4);
        hintColor(NekoVendingTheme.MUTED);
    }

    public String getComposeText() {
        return handler.getTextAsString();
    }

    public void setComposeText(String text) {
        handler.getText()
            .clear();
        Collections.addAll(handler.getText(), (text == null ? "" : text).split("\n", -1));
        handler.setCursor(0, 0, false);
    }

    public void clearText() {
        setComposeText("");
        onTextChanged();
    }

    public NekoComposeTextEditor setChangeListener(Consumer<String> listener) {
        changeListener = listener;
        return this;
    }

    @Override
    protected void onTextChanged() {
        super.onTextChanged();
        if (changeListener != null) changeListener.accept(getComposeText());
    }
}
