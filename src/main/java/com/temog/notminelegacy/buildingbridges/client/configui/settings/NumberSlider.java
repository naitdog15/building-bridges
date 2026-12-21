package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.navigation.CommonInputs;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/**
 * Ranged numeric slider snapped to a step. Integral sliders use exact long arithmetic (no double round trip for
 * the value itself). While the mouse drags, {@code onChanging} previews the value; the value is committed once on
 * release (or through {@link #finishDrag()} when the release happens outside the slider), so one drag is one undo
 * step. Arrow keys move by exactly one step and commit each press.
 */
public class NumberSlider extends AbstractSliderButton {
    private final boolean integral;
    private final double min;
    private final double max;
    private final double step;
    private final long minL;
    private final long maxL;
    private final long stepL;
    private final int scale;
    private final Function<Number, Component> formatter;
    private final Consumer<Number> onChanging;
    private final Consumer<Number> onCommit;
    private Number current;
    private boolean dragging;
    private boolean adjusting;

    public NumberSlider(int x, int y, int w, int h, boolean integral, Number min, Number max, double step,
                        Number initial, Function<Number, Component> formatter,
                        Consumer<Number> onChanging, Consumer<Number> onCommit) {
        super(x, y, w, h, Component.empty(), 0.0D);
        this.integral = integral;
        this.min = min.doubleValue();
        this.max = max.doubleValue();
        this.minL = min.longValue();
        this.maxL = max.longValue();
        double s = step > 0 && Double.isFinite(step) ? step : (integral ? 1.0D : niceStep((this.max - this.min) / 100.0D));
        this.stepL = Math.max(1L, Math.round(s));
        this.step = integral ? this.stepL : s;
        this.scale = integral ? 0 : Math.max(0, BigDecimal.valueOf(this.step).stripTrailingZeros().scale());
        this.formatter = formatter;
        this.onChanging = onChanging == null ? n -> { } : onChanging;
        this.onCommit = onCommit == null ? n -> { } : onCommit;
        this.setNumber(initial);
    }

    /** Smallest 1, 2 or 5 times a power of ten that is at least {@code x}. */
    public static double niceStep(double x) {
        if (!(x > 0) || !Double.isFinite(x)) {
            return 1.0D;
        }
        double p = Math.pow(10.0D, Math.floor(Math.log10(x)));
        for (double m : new double[]{1.0D, 2.0D, 5.0D, 10.0D}) {
            if (m * p >= x - 1e-12 * p) {
                return m * p;
            }
        }
        return 10.0D * p;
    }

    /** Sets the displayed value without firing any callback. A null (unknown) value parks the handle at the minimum. */
    public void setNumber(Number n) {
        if (n == null) {
            this.current = this.integral ? (Number) this.minL : (Number) this.min;
            this.value = 0.0D;
        } else {
            this.current = this.integral ? (Number) clampL(n.longValue()) : (Number) clampD(n.doubleValue());
            this.value = this.fractionOf(this.current);
        }
        this.updateMessage();
    }

    public Number number() {
        return this.current;
    }

    public boolean isDragging() {
        return this.dragging;
    }

    /** Commits a drag whose mouse release was not delivered to this widget. */
    public void finishDrag() {
        if (this.dragging) {
            this.dragging = false;
            this.onCommit.accept(this.current);
        }
    }

    private long clampL(long v) {
        return Math.max(this.minL, Math.min(this.maxL, v));
    }

    private double clampD(double v) {
        return Math.max(this.min, Math.min(this.max, v));
    }

    private double fractionOf(Number n) {
        if (this.integral) {
            long span = this.maxL - this.minL;
            return span <= 0 ? 0.0D : Mth.clamp((double) (n.longValue() - this.minL) / (double) span, 0.0D, 1.0D);
        }
        double span = this.max - this.min;
        return span <= 0 ? 0.0D : Mth.clamp((n.doubleValue() - this.min) / span, 0.0D, 1.0D);
    }

    private Number snap(double fraction) {
        if (this.integral) {
            long span = this.maxL - this.minL;
            long raw = this.minL + Math.round(fraction * (double) span);
            long k = Math.round((double) (raw - this.minL) / (double) this.stepL);
            long v = raw >= this.maxL ? this.maxL : this.minL + k * this.stepL;
            return clampL(v);
        }
        double raw = this.min + fraction * (this.max - this.min);
        if (fraction >= 1.0D) {
            return this.max;
        }
        double k = Math.round((raw - this.min) / this.step);
        return clampD(round(this.min + k * this.step));
    }

    private double round(double v) {
        if (!Double.isFinite(v)) {
            return v;
        }
        try {
            return BigDecimal.valueOf(v).setScale(this.scale, RoundingMode.HALF_UP).doubleValue();
        } catch (ArithmeticException | NumberFormatException e) {
            return v;
        }
    }

    @Override
    protected void updateMessage() {
        Component c = this.formatter == null ? null : this.formatter.apply(this.current);
        this.setMessage(c == null ? Component.literal(String.valueOf(this.current)) : c);
    }

    @Override
    protected void applyValue() {
        Number before = this.current;
        this.current = this.snap(this.value);
        this.value = this.fractionOf(this.current);
        if (same(before, this.current)) {
            return;
        }
        if (this.dragging) {
            this.onChanging.accept(this.current);
        } else {
            this.onCommit.accept(this.current);
        }
    }

    private static boolean same(Number a, Number b) {
        if (a == null || b == null) {
            return a == b;
        }
        if ((a instanceof Long || a instanceof Integer) && (b instanceof Long || b instanceof Integer)) {
            return a.longValue() == b.longValue();
        }
        return Double.compare(a.doubleValue(), b.doubleValue()) == 0;
    }

    private void stepBy(int dir) {
        Number next;
        if (this.integral) {
            next = clampL(this.current.longValue() + dir * this.stepL);
        } else {
            next = clampD(round(this.current.doubleValue() + dir * this.step));
        }
        if (same(next, this.current)) {
            return;
        }
        this.current = next;
        this.value = this.fractionOf(next);
        this.updateMessage();
        this.onCommit.accept(next);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        this.dragging = true;
        super.onClick(mouseX, mouseY);
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        super.onRelease(mouseX, mouseY);
        this.finishDrag();
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (!focused) {
            this.adjusting = false;
            this.finishDrag();
        } else {
            InputType t = Minecraft.getInstance().getLastInputType();
            if (t == InputType.MOUSE || t == InputType.KEYBOARD_TAB) {
                this.adjusting = true;
            }
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!this.active) {
            return false;
        }
        if (CommonInputs.selected(keyCode)) {
            this.adjusting = !this.adjusting;
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (this.adjusting && (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT)) {
            this.stepBy(keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 1);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
