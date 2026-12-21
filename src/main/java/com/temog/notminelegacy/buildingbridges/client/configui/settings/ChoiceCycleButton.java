package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Cycles through a fixed list of choices. Left click (or Enter/Space) goes forward; right click, or any
 * activation with Shift held, goes back. A current value outside the choices is shown as is until changed.
 */
public class ChoiceCycleButton extends AbstractButton {
    private final List<String> choices;
    private final Function<String, Component> display;
    private final Consumer<String> onChange;
    @Nullable
    private String current;
    private int lastButton;

    public ChoiceCycleButton(int x, int y, int w, int h, List<String> choices, @Nullable String current,
                             @Nullable Function<String, Component> display, @Nullable Consumer<String> onChange) {
        super(x, y, w, h, Component.empty());
        this.choices = choices == null ? List.of() : List.copyOf(choices);
        this.display = display == null ? ChoiceCycleButton::defaultDisplay : display;
        this.onChange = onChange == null ? s -> { } : onChange;
        this.setCurrent(current);
    }

    /** "SOME_CONSTANT" -> "Some constant"; mixed-case strings are left unchanged. */
    public static Component defaultDisplay(@Nullable String v) {
        if (v == null) {
            return Component.literal("?");
        }
        if (!v.isEmpty() && v.equals(v.toUpperCase(Locale.ROOT)) && v.chars().anyMatch(Character::isLetter)) {
            String s = v.replace('_', ' ').toLowerCase(Locale.ROOT).trim();
            if (!s.isEmpty()) {
                s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
            }
            return Component.literal(s);
        }
        return Component.literal(v);
    }

    /** Sets the shown value without firing the change callback. */
    public void setCurrent(@Nullable String value) {
        this.current = value;
        this.setMessage(this.display.apply(value));
    }

    @Nullable
    public String current() {
        return this.current;
    }

    public List<String> choices() {
        return this.choices;
    }

    @Override
    protected boolean isValidClickButton(int button) {
        return button == 0 || button == 1;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        this.lastButton = button;
        try {
            return super.mouseClicked(mouseX, mouseY, button);
        } finally {
            this.lastButton = 0;
        }
    }

    @Override
    public void onPress() {
        if (this.choices.isEmpty()) {
            return;
        }
        boolean back = this.lastButton == 1 || Screen.hasShiftDown();
        int n = this.choices.size();
        int idx = this.current == null ? -1 : this.choices.indexOf(this.current);
        if (idx < 0) {
            idx = back ? n - 1 : 0;
        } else {
            idx = Math.floorMod(idx + (back ? -1 : 1), n);
        }
        String next = this.choices.get(idx);
        this.setCurrent(next);
        this.onChange.accept(next);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        this.defaultButtonNarrationText(out);
    }
}
