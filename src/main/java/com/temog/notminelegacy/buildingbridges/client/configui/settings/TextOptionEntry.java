package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.configui.model.ConfigNode;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.components.AbstractWidget;

/** Free-text STRING option (max 1024 chars), validated on every keystroke through the draft. */
public class TextOptionEntry extends OptionEntry {
    private final ValidatedEditBox box;

    public TextOptionEntry(BridgeSettingsScreen screen, ConfigNode node, int depth) {
        super(screen, node, depth);
        this.box = new ValidatedEditBox(font(), 0, 0, 100, WIDGET_H, this.label, ValidatedEditBox.STRING_MAX);
        this.box.setValueSilently(this.textFor(this.value()));
        this.box.setOnEdit(this::onText);
        this.refresh();
    }

    private String textFor(@Nullable Object v) {
        String raw = this.screen.draft().raw(this.key);
        if (raw != null) {
            return raw;
        }
        return v == null ? "" : String.valueOf(v);
    }

    private void onText(String text) {
        if (!this.editable) {
            return;
        }
        if (!this.screen.draft().setTyped(this.key, text)) {
            this.screen.draft().setRaw(this.key, text);
        }
        this.screen.onValueChanged(this.key);
    }

    @Override
    protected void refreshWidget(@Nullable Object v) {
        String want = this.textFor(v);
        if (!want.equals(this.box.getValue())) {
            this.box.setValueSilently(want);
        }
        this.box.setEditable(this.editable);
        this.box.active = this.editable;
    }

    @Override
    protected List<AbstractWidget> widgets() {
        return List.of(this.box);
    }

    @Override
    protected void layoutWidgets(int x, int y, int w, int h) {
        this.box.setX(x + 1);
        this.box.setY(y + 1);
        this.box.setWidth(Math.max(10, w - 2));
        this.box.setHeight(h - 2);
    }

    @Override
    public void tick() {
        this.box.tick();
    }
}
