package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigNode;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigValues;
import com.temog.notminelegacy.buildingbridges.configui.model.NodeType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * INT / LONG / DOUBLE option. Small finite ranges get a {@link NumberSlider} plus a 48 px edit box kept in sync both
 * ways; everything else gets a plain numeric edit box. Text that does not coerce stays visible as raw draft text
 * (and blocks Done) instead of being replaced by the last valid number.
 */
public class NumberOptionEntry extends OptionEntry {
    private static final int BOX_W = 48;
    private static final long INT_SLIDER_MAX_SPAN = 10_000L;
    private static final double DOUBLE_SLIDER_MAX_SPAN = 1.0e6D;

    private final boolean integral;
    @Nullable
    private final NumberSlider slider;
    private final ValidatedEditBox box;
    private boolean compact;
    private boolean boxMode;
    private int boxModeIdleFrames;
    private long lastSliderClick;

    public NumberOptionEntry(BridgeSettingsScreen screen, ConfigNode node, int depth) {
        super(screen, node, depth);
        this.integral = node.type() != NodeType.DOUBLE;
        Object v = this.value();
        this.slider = this.createSlider(v);
        this.box = new ValidatedEditBox(font(), 0, 0, BOX_W, WIDGET_H, this.label, ValidatedEditBox.NUMBER_MAX);
        this.box.setValueSilently(this.textFor(v));
        this.box.setOnEdit(this::onText);
        this.refresh();
    }

    @Nullable
    private NumberSlider createSlider(@Nullable Object v) {
        Number min = this.node.min();
        Number max = this.node.max();
        if (min == null || max == null) {
            return null;
        }
        double span;
        if (this.integral) {
            long s;
            try {
                s = Math.subtractExact(max.longValue(), min.longValue());
            } catch (ArithmeticException e) {
                return null;
            }
            if (s <= 0 || s > INT_SLIDER_MAX_SPAN) {
                return null;
            }
            span = s;
        } else {
            span = max.doubleValue() - min.doubleValue();
            if (!Double.isFinite(span) || span <= 0 || span > DOUBLE_SLIDER_MAX_SPAN) {
                return null;
            }
        }
        Double override = this.node.step();
        double step = override != null && override > 0 && Double.isFinite(override)
                ? override
                : (this.integral ? 1.0D : NumberSlider.niceStep(span / 100.0D));
        return new NumberSlider(0, 0, 100, WIDGET_H, this.integral, min, max, step,
                v instanceof Number n ? n : null,
                n -> Component.literal(format(n)),
                this::onSliderChanging, this::onSliderCommit);
    }

    /** Model value to edit-box text: integers exactly, doubles in plain notation unless very large or small. */
    public static String format(@Nullable Object v) {
        if (v == null) {
            return "";
        }
        if (v instanceof Double || v instanceof Float) {
            double d = ((Number) v).doubleValue();
            if (!Double.isFinite(d)) {
                return Double.toString(d);
            }
            double a = Math.abs(d);
            if (a != 0 && (a >= 1.0e7 || a < 1.0e-4)) {
                return Double.toString(d);
            }
            try {
                String s = BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
                return s.indexOf('.') < 0 ? s + ".0" : s;
            } catch (NumberFormatException e) {
                return Double.toString(d);
            }
        }
        if (v instanceof Number n) {
            return Long.toString(n.longValue());
        }
        return String.valueOf(v);
    }

    private String textFor(@Nullable Object v) {
        String raw = this.screen.draft().raw(this.key);
        return raw != null ? raw : format(v);
    }

    /** True when the box text already shows the draft state, so a refresh must not move the cursor. */
    private boolean textMatches(String text, @Nullable Object v) {
        String raw = this.screen.draft().raw(this.key);
        if (raw != null) {
            return raw.equals(text);
        }
        if (v == null) {
            return text.isEmpty();
        }
        Object c;
        try {
            c = this.node.coerce(text);
        } catch (RuntimeException e) {
            c = null;
        }
        return c != null && ConfigValues.same(c, v);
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

    private void onSliderChanging(Number n) {
        this.box.setValueSilently(format(this.integral ? (Object) n.longValue() : (Object) n.doubleValue()));
    }

    private void onSliderCommit(Number n) {
        if (!this.editable || n == null) {
            this.refresh();
            return;
        }
        Object model = this.integral ? (Object) n.longValue() : (Object) n.doubleValue();
        if (!this.screen.draft().set(this.key, model)) {
            this.refresh();
            return;
        }
        this.screen.onValueChanged(this.key);
    }

    @Override
    protected void refreshWidget(@Nullable Object v) {
        if (!this.textMatches(this.box.getValue(), v)) {
            this.box.setValueSilently(this.textFor(v));
        }
        this.box.setEditable(this.editable);
        this.box.active = this.editable;
        if (this.slider != null) {
            if (!this.slider.isDragging()) {
                this.slider.setNumber(v instanceof Number n ? n : null);
            }
            this.slider.active = this.editable && v instanceof Number;
        }
    }

    @Override
    protected List<AbstractWidget> widgets() {
        if (this.slider == null) {
            return List.of(this.box);
        }
        if (!this.compact) {
            return List.of(this.slider, this.box);
        }
        return this.boxMode ? List.of(this.box) : List.of(this.slider);
    }

    @Override
    protected void layoutWidgets(int x, int y, int w, int h) {
        if (this.slider == null) {
            this.box.setX(x + 1);
            this.box.setY(y + 1);
            this.box.setWidth(Math.max(10, w - 2));
            this.box.setHeight(h - 2);
            return;
        }
        this.compact = w - BOX_W - ConfigUiTheme.GAP < ConfigUiTheme.MIN_WIDGET_W;
        if (!this.compact) {
            this.boxMode = false;
            this.slider.setX(x);
            this.slider.setY(y);
            this.slider.setWidth(w - BOX_W - ConfigUiTheme.GAP);
            this.box.setX(x + w - BOX_W + 1);
            this.box.setY(y + 1);
            this.box.setWidth(BOX_W - 2);
            this.box.setHeight(h - 2);
        } else if (this.boxMode) {
            this.box.setX(x + 1);
            this.box.setY(y + 1);
            this.box.setWidth(Math.max(10, w - 2));
            this.box.setHeight(h - 2);
        } else {
            this.slider.setX(x);
            this.slider.setY(y);
            this.slider.setWidth(w);
        }
    }

    @Override
    protected void renderExtras(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (this.boxMode) {
            if (this.box.isFocused()) {
                this.boxModeIdleFrames = 0;
            } else if (++this.boxModeIdleFrames > 2) {
                this.boxMode = false;
                this.boxModeIdleFrames = 0;
            }
        }
    }

    private void enterBoxMode() {
        if (this.slider == null || !this.compact || !this.editable) {
            return;
        }
        this.slider.finishDrag();
        this.boxMode = true;
        this.boxModeIdleFrames = 0;
        this.box.setValueSilently(this.textFor(this.value()));
        this.screen.focusChild(this, this.box);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.compact && !this.boxMode && this.slider != null && this.getFocused() == this.slider
                && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            this.enterBoxMode();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && this.compact && !this.boxMode && this.slider != null && this.slider.isMouseOver(mouseX, mouseY)) {
            long now = Util.getMillis();
            if (now - this.lastSliderClick < 300L) {
                this.lastSliderClick = 0L;
                this.enterBoxMode();
                return true;
            }
            this.lastSliderClick = now;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void onMouseReleasedAnywhere() {
        if (this.slider != null) {
            this.slider.finishDrag();
        }
    }

    @Override
    public void tick() {
        this.box.tick();
    }

    @Override
    @Nullable
    protected List<Component> widgetTooltip() {
        List<Component> out = new ArrayList<>();
        Number min = this.node.min();
        Number max = this.node.max();
        if (min != null || max != null) {
            out.add(BridgeSettingsScreen.tr("range", "Range: %s - %s",
                    min == null ? "-" : format(this.integral ? (Object) min.longValue() : (Object) min.doubleValue()),
                    max == null ? "-" : format(this.integral ? (Object) max.longValue() : (Object) max.doubleValue())));
        }
        if (this.slider != null && this.compact && !this.boxMode && this.editable) {
            out.add(BridgeSettingsScreen.tr("slider_type_hint", "Press Enter or double-click to type a value")
                    .copy().withStyle(ChatFormatting.GRAY));
        }
        return out;
    }
}
