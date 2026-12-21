package com.temog.notminelegacy.buildingbridges.client.configui.widget;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Small text badges ("Client", "Restart", "Needs: alexsmobs") drawn on a faint pill behind the text.
 * Every draw returns the width used including the trailing gap, so callers can lay badges out left to right.
 */
public final class Badges {
    /** Horizontal padding inside the pill and the gap after it. */
    public static final int INNER_PAD = 2, OUTER_GAP = 3;

    private Badges() {}

    /** Draws one badge at (x, y); y is the text baseline top. Returns the width drawn including the gap. */
    public static int draw(GuiGraphics g, Font f, int x, int y, Component text, int color) {
        return draw(g, f, x, y, text, color, Integer.MAX_VALUE);
    }

    /**
     * Draws one badge, ellipsized so the pill never exceeds {@code maxWidth}. Returns the width drawn including the
     * gap, or 0 when nothing fits (fewer than one character plus padding).
     */
    public static int draw(GuiGraphics g, Font f, int x, int y, Component text, int color, int maxWidth) {
        if (g == null || f == null || text == null) return 0;
        String s = text.getString();
        if (s.isEmpty()) return 0;
        int textBudget = maxWidth == Integer.MAX_VALUE ? Integer.MAX_VALUE : maxWidth - 2 * INNER_PAD;
        if (textBudget < f.width("W...")) {
            if (textBudget < f.width(s)) return 0;
        }
        String shown = textBudget == Integer.MAX_VALUE ? s : ConfigUiTheme.ellipsize(f, s, textBudget);
        if (shown.isEmpty()) return 0;
        int tw = f.width(shown);
        g.fill(x, y - 1, x + tw + 2 * INNER_PAD, y + 9, ConfigUiTheme.COLOR_BADGE_BG);
        g.drawString(f, shown, x + INNER_PAD, y, color, false);
        return tw + 2 * INNER_PAD + OUTER_GAP;
    }

    /** Width {@link #draw} would use for {@code text}, including the gap. */
    public static int measure(Font f, Component text) {
        if (f == null || text == null) return 0;
        String s = text.getString();
        if (s.isEmpty()) return 0;
        return f.width(s) + 2 * INNER_PAD + OUTER_GAP;
    }
}
