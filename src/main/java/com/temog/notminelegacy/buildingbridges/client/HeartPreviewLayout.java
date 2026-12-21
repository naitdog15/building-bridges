package com.temog.notminelegacy.buildingbridges.client;

/**
 * Pure geometry of the vanilla (and LSO, which keeps the vanilla grid) heart row, so the preview lines up with it and can be
 * unit tested without Minecraft: rows of 10 hearts, 8 px apart, row spacing {@code max(10 - (rows - 2), 3)}, bottom row at
 * {@code screenHeight - 39}, left edge at {@code screenWidth / 2 - 91}. Absorption containers follow the max-health ones in the
 * same grid, so the preview starts after both.
 */
final class HeartPreviewLayout {

    private HeartPreviewLayout() {}

    /** Number of heart rows vanilla draws for this much max health plus absorption (HP). */
    static int rows(float maxHealthHp, float absorptionHp) {
        return Math.max(1, (int) Math.ceil((maxHealthHp + (int) Math.ceil(absorptionHp)) / 2.0F / 10.0F));
    }

    static int rowSpacing(int rows) {
        return Math.max(10 - (rows - 2), 3);
    }

    /** Index (0-based, in the heart grid) of the first preview container. */
    static int firstIndex(float maxHealthHp, float absorptionHp) {
        return (int) Math.ceil(maxHealthHp / 2.0F) + (int) Math.ceil(absorptionHp / 2.0F);
    }

    /** Index of the first temporary heart container: right after the normal (non-temporary) max-health ones. */
    static int tempStartIndex(float normalMaxHp) {
        return (int) Math.ceil(normalMaxHp / 2.0F);
    }

    /** Count of preview containers for this restore amount (HP); a half heart still shows one container. */
    static int count(float restoreHp) {
        return restoreHp <= 0.0F ? 0 : (int) Math.ceil(restoreHp / 2.0F);
    }

    static int x(int screenWidth, int index) {
        return screenWidth / 2 - 91 + (index % 10) * 8;
    }

    static int y(int screenHeight, int index, float maxHealthHp, float absorptionHp) {
        int spacing = rowSpacing(rows(maxHealthHp, absorptionHp));
        return screenHeight - 39 - (index / 10) * spacing;
    }

    // ---- stacked extra rows (temporary hearts, overflow containers): placed with Forge's gui.leftHeight so armor/air stack above ----

    /** Rows needed for this many extra hearts (10 per row). */
    static int stackRows(int hearts) {
        return hearts <= 0 ? 0 : (hearts + 9) / 10;
    }

    static int stackX(int screenWidth, int index) {
        return screenWidth / 2 - 91 + (index % 10) * 8;
    }

    /** Top y of extra heart {@code index} when the free stack starts at {@code leftHeight} (Forge convention: top = height - leftHeight). */
    static int stackY(int screenHeight, int leftHeight, int index) {
        return screenHeight - leftHeight - (index / 10) * 10;
    }

    /**
     * True when the restorable containers can sit inline in the first heart row: they must fit in the 10 slots, and nothing
     * else (absorption hearts, temporary hearts) may already occupy the slots after the normal hearts.
     */
    static boolean inlineFits(float normalMaxHp, float absorptionHp, float poolHp, int restoredCount) {
        int start = tempStartIndex(normalMaxHp);
        return absorptionHp <= 0.0F && poolHp <= 0.0F && restoredCount > 0 && start + restoredCount <= 10;
    }
}
