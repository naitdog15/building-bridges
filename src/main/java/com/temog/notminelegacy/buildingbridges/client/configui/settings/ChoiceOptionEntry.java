package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.configui.model.ConfigNode;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/** ENUM option, or a STRING option whose catalog override supplies choices: a {@link ChoiceCycleButton}. */
public class ChoiceOptionEntry extends OptionEntry {
    private static final int TOOLTIP_CHOICES = 12;

    private final ChoiceCycleButton button;

    public ChoiceOptionEntry(BridgeSettingsScreen screen, ConfigNode node, int depth) {
        super(screen, node, depth);
        Object v = this.value();
        this.button = new ChoiceCycleButton(0, 0, 100, WIDGET_H, node.choices(), v == null ? null : String.valueOf(v),
                ChoiceCycleButton::defaultDisplay, this::onChoice);
        this.refresh();
    }

    private void onChoice(String choice) {
        if (!this.editable || choice == null) {
            this.refresh();
            return;
        }
        if (!this.screen.draft().set(this.key, choice)) {
            this.refresh();
            return;
        }
        this.screen.onValueChanged(this.key);
    }

    @Override
    protected void refreshWidget(@Nullable Object v) {
        this.button.setCurrent(v == null ? null : String.valueOf(v));
        this.button.active = this.editable && !this.button.choices().isEmpty();
    }

    @Override
    protected List<AbstractWidget> widgets() {
        return List.of(this.button);
    }

    @Override
    protected void layoutWidgets(int x, int y, int w, int h) {
        this.button.setX(x);
        this.button.setY(y);
        this.button.setWidth(w);
    }

    @Override
    @Nullable
    protected List<Component> widgetTooltip() {
        List<Component> out = new ArrayList<>();
        List<String> choices = this.button.choices();
        String cur = this.button.current();
        int shown = Math.min(TOOLTIP_CHOICES, choices.size());
        for (int i = 0; i < shown; i++) {
            String c = choices.get(i);
            Component line = Component.literal((c.equals(cur) ? "> " : "  ")).append(ChoiceCycleButton.defaultDisplay(c));
            out.add(c.equals(cur) ? line.copy().withStyle(ChatFormatting.WHITE) : line.copy().withStyle(ChatFormatting.GRAY));
        }
        if (choices.size() > shown) {
            out.add(BridgeSettingsScreen.tr("more", "+%s more", choices.size() - shown).copy().withStyle(ChatFormatting.GRAY));
        }
        if (this.editable) {
            out.add(BridgeSettingsScreen.tr("cycle_hint", "Click: next. Right-click or Shift: previous.")
                    .copy().withStyle(ChatFormatting.DARK_GRAY));
        }
        return out;
    }
}
