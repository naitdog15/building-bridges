package com.temog.notminelegacy.buildingbridges.client.configui.widget;

import com.temog.notminelegacy.buildingbridges.client.configui.ConfigUiText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.function.Consumer;

/**
 * A compact ON/OFF switch drawn with plain fills (no textures).
 *
 * <p>Click, Enter or Space flips the value (MIXED goes to ON) and then calls {@code onChange} with the new value.
 * {@link #setValue(boolean)} never calls it. While pending, the switch shows a neutral knob and ignores input.
 * The message is used for narration only ("label: On").
 */
public class ToggleSwitchButton extends AbstractButton {
    private final Consumer<Boolean> onChange;
    private boolean value;
    private boolean mixed;
    private boolean pending;
    private Component label = Component.empty();

    public ToggleSwitchButton(int x, int y, int w, int h, boolean value, Consumer<Boolean> onChange) {
        super(x, y, w, h, Component.empty());
        this.value = value;
        this.onChange = onChange;
    }

    public boolean value() {
        return value;
    }

    /** Sets the shown value without calling the callback. Also clears the mixed state. */
    public void setValue(boolean v) {
        this.value = v;
        this.mixed = false;
    }

    public void setMixed(boolean m) {
        this.mixed = m;
    }

    public boolean isMixed() {
        return mixed;
    }

    public void setPending(boolean p) {
        this.pending = p;
    }

    public boolean isPending() {
        return pending;
    }

    /** Optional label used in narration ("Heart preview: On"). */
    public void setLabel(Component label) {
        this.label = label == null ? Component.empty() : label;
    }

    @Override
    public void onPress() {
        if (pending || !active) return;
        boolean next = mixed || !value;
        this.value = next;
        this.mixed = false;
        if (onChange != null) onChange.accept(next);
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY) {
        return !pending && super.clicked(mouseX, mouseY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (pending) return false;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        if (w < 6 || h < 6) return;
        boolean enabled = active && !pending;

        int border = enabled && isHoveredOrFocused() ? 0xFFFFFFFF : 0xFF000000;
        int track;
        if (pending) track = ConfigUiTheme.COLOR_PENDING;
        else if (mixed) track = ConfigUiTheme.COLOR_MIXED;
        else track = value ? ConfigUiTheme.COLOR_ON : ConfigUiTheme.COLOR_OFF;
        if (!enabled) track = dim(track);

        g.fill(x, y, x + w, y + h, border);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, track);

        int innerW = w - 2, innerH = h - 2;
        int knobW = Math.max(4, Math.min(innerH, innerW / 3));
        int knobX;
        if (pending || mixed) knobX = x + 1 + (innerW - knobW) / 2;
        else knobX = value ? x + w - 1 - knobW : x + 1;
        int knobColor = enabled ? 0xFFE0E0E0 : 0xFF9A9A9A;
        g.fill(knobX, y + 1, knobX + knobW, y + h - 1, 0xFF303030);
        g.fill(knobX + 1, y + 2, knobX + knobW - 1, y + h - 2, knobColor);

        if (pending || mixed) return;
        Font font = Minecraft.getInstance().font;
        String text = value ? "ON" : "OFF";
        int areaX0 = value ? x + 1 : knobX + knobW;
        int areaX1 = value ? knobX : x + w - 1;
        int tw = font.width(text);
        if (tw <= areaX1 - areaX0) {
            int tx = areaX0 + (areaX1 - areaX0 - tw) / 2 + 1;
            int ty = y + (h - 8) / 2;
            g.drawString(font, text, tx, ty, enabled ? 0xFFFFFFFF : 0xFFC0C0C0, true);
        }
    }

    private static int dim(int argb) {
        int r = (argb >> 16) & 0xFF, gr = (argb >> 8) & 0xFF, b = argb & 0xFF;
        int avg = (r + gr + b) / 3;
        r = (r + avg) / 2 * 3 / 4;
        gr = (gr + avg) / 2 * 3 / 4;
        b = (b + avg) / 2 * 3 / 4;
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }

    private Component stateText() {
        if (pending) return ConfigUiText.tr("buildingbridges.configui.badge.pending", "Saving...");
        if (mixed) return ConfigUiText.tr("buildingbridges.configui.badge.mixed", "Mixed");
        return value ? ConfigUiText.tr("buildingbridges.configui.badge.on", "On")
                     : ConfigUiText.tr("buildingbridges.configui.badge.off", "Off");
    }

    @Override
    protected MutableComponent createNarrationMessage() {
        MutableComponent m = Component.empty();
        if (!label.getString().isEmpty()) m.append(label).append(": ");
        m.append(stateText());
        return wrapDefaultNarrationMessage(m);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        out.add(NarratedElementType.TITLE, createNarrationMessage());
        if (active && !pending) {
            if (isFocused()) out.add(NarratedElementType.USAGE, Component.translatable("narration.button.usage.focused"));
            else out.add(NarratedElementType.USAGE, Component.translatable("narration.button.usage.hovered"));
        }
    }
}
