package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * An {@link EditBox} that separates user edits from programmatic updates and draws a red frame while invalid.
 * Vanilla {@code setValue} fires the responder and the default max length is 32, so both are handled here.
 */
public class ValidatedEditBox extends EditBox {
    public static final int STRING_MAX = 1024;
    public static final int NUMBER_MAX = 64;

    private boolean silent;
    private String lastText = "";
    private Consumer<String> onEdit = s -> { };
    @Nullable
    private Component invalid;

    public ValidatedEditBox(Font font, int x, int y, int w, int h, Component label, int maxLength) {
        super(font, x, y, w, h, label);
        this.setMaxLength(Math.max(1, maxLength));
        super.setResponder(this::fire);
    }

    /** Vanilla also calls the responder on every cursor move; only real text changes are forwarded. */
    private void fire(String text) {
        String t = text == null ? "" : text;
        if (this.silent) {
            this.lastText = t;
            return;
        }
        if (t.equals(this.lastText)) {
            return;
        }
        this.lastText = t;
        this.onEdit.accept(t);
    }

    /** Receives every user edit (typing, paste, delete). Never fired by {@link #setValueSilently}. */
    public void setOnEdit(@Nullable Consumer<String> onEdit) {
        this.onEdit = onEdit == null ? s -> { } : onEdit;
    }

    /** Routes vanilla responders through the same user-edit path, so they are also silent on refresh. */
    @Override
    public void setResponder(Consumer<String> responder) {
        this.setOnEdit(responder);
    }

    /** Replaces the text without notifying the edit callback. */
    public void setValueSilently(@Nullable String text) {
        this.silent = true;
        try {
            this.setValue(text == null ? "" : text);
            this.moveCursorToStart();
        } finally {
            this.silent = false;
        }
    }

    public void setInvalid(@Nullable Component reason) {
        this.invalid = reason;
    }

    @Nullable
    public Component invalid() {
        return this.invalid;
    }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderWidget(g, mouseX, mouseY, partialTick);
        if (this.invalid != null && this.isVisible()) {
            g.renderOutline(this.getX() - 1, this.getY() - 1, this.width + 2, this.height + 2, ConfigUiTheme.COLOR_ERROR);
        }
    }
}
