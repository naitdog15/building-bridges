package com.temog.notminelegacy.buildingbridges.client.configui.widget;

import net.minecraft.client.gui.Font;

/**
 * Shared colours, sizes and layout budgets for the Building Bridges config screens.
 * Every number is in scaled GUI pixels. Pure helpers; safe to call from any render code.
 */
public final class ConfigUiTheme {
    public static final int ROW_HEIGHT = 24, PAD = 4;
    public static final int COLOR_ON = 0xFF3FBF5F, COLOR_OFF = 0xFF7F3F3F, COLOR_MIXED = 0xFFBFA03F;
    public static final int COLOR_TEXT = 0xFFFFFFFF, COLOR_DIM = 0xFFA0A0A0, COLOR_WARN = 0xFFFFC040, COLOR_ERROR = 0xFFFF5555;

    public static final int SCROLLBAR_RESERVE = 14, GAP = 4, RESET_W = 20, STATUS_RESERVE = 12, MIN_WIDGET_W = 60;

    /** Extra colours used by the list and widgets (not part of the binding table, free for C2 to use). */
    public static final int COLOR_PENDING = 0xFF6F6F8F, COLOR_FAINT = 0xFF707070, COLOR_HEADER = 0xFFE0D090;
    public static final int COLOR_ROW_DIM_OVERLAY = 0x90000000, COLOR_BADGE_BG = 0x50000000;

    private static final String ELLIPSIS = "...";

    private ConfigUiTheme() {}

    /** {@code min(screenWidth - 20, 440)}, never negative. */
    public static int contentWidth(int screenWidth) {
        return Math.max(0, Math.min(screenWidth - 20, 440));
    }

    /**
     * Widths for a row of buttons sharing {@code width} with {@code gap} between them. Equal widths when every label
     * fits; otherwise widths follow label width so short labels give room to long ones. Each is at least 20 px; a
     * label that still does not fit scrolls inside its button (vanilla behaviour).
     */
    public static int[] buttonWidths(Font f, net.minecraft.network.chat.Component[] labels, int width, int gap) {
        int n = labels.length;
        int[] out = new int[n];
        if (n == 0) return out;
        int avail = Math.max(20 * n, width - (n - 1) * gap);
        int[] natural = new int[n];
        int total = 0, widest = 0;
        for (int i = 0; i < n; i++) {
            natural[i] = Math.max(20, (f == null ? 40 : f.width(labels[i])) + 10);
            total += natural[i];
            widest = Math.max(widest, natural[i]);
        }
        int used = 0;
        for (int i = 0; i < n - 1; i++) {
            out[i] = widest * n <= avail ? avail / n : Math.max(20, (int) ((long) natural[i] * avail / total));
            used += out[i];
        }
        out[n - 1] = Math.max(20, avail - used);
        return out;
    }

    /** Cuts {@code s} to fit {@code maxWidth}, ending in "..." when cut. Null-safe (null becomes ""). */
    public static String ellipsize(Font f, String s, int maxWidth) {
        if (s == null || s.isEmpty()) return "";
        if (f == null) return s;
        if (maxWidth <= 0) return "";
        if (f.width(s) <= maxWidth) return s;
        int dots = f.width(ELLIPSIS);
        if (dots >= maxWidth) return f.plainSubstrByWidth(s, maxWidth);
        String cut = f.plainSubstrByWidth(s, maxWidth - dots);
        // Do not leave a dangling space before the dots.
        int end = cut.length();
        while (end > 0 && Character.isWhitespace(cut.charAt(end - 1))) end--;
        return cut.substring(0, end) + ELLIPSIS;
    }

    /** Inner row width of a list inside content width {@code cw}: {@code cw - SCROLLBAR_RESERVE}. */
    public static int rowWidth(int cw) {
        return Math.max(0, cw - SCROLLBAR_RESERVE);
    }

    /** Option rows switch to the two-line layout below 300 px of row width. */
    public static boolean stacked(int rowWidth) {
        return rowWidth < 300;
    }

    /** Label budget of an option row (5.6). */
    public static int labelWidth(int rowWidth) {
        if (stacked(rowWidth)) return Math.max(0, rowWidth - RESET_W - GAP);
        return Math.max(0, (rowWidth - RESET_W - 2 * GAP) * 45 / 100);
    }

    /** Widget budget of an option row (5.6). */
    public static int widgetWidth(int rowWidth) {
        if (stacked(rowWidth)) return Math.max(0, rowWidth - RESET_W - GAP);
        return Math.max(0, rowWidth - RESET_W - 2 * GAP - labelWidth(rowWidth));
    }
}
