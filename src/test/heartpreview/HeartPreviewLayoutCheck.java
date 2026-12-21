package com.temog.notminelegacy.buildingbridges.client;

/**
 * Plain-Java check (same style as src/test/freeze; the Gradle test source set is intentionally empty). Package-private
 * HeartPreviewLayout lives in this package, hence the package line.
 * Run: javac -d OUT src/main/java/.../client/HeartPreviewLayout.java src/test/heartpreview/HeartPreviewLayoutCheck.java
 *      && java -cp OUT com.temog.notminelegacy.buildingbridges.client.HeartPreviewLayoutCheck
 */
public final class HeartPreviewLayoutCheck {
    private static int failures;

    private static void check(String name, boolean ok) {
        if (!ok) { failures++; System.out.println("FAIL " + name); } else System.out.println("ok   " + name);
    }

    public static void main(String[] args) {
        check("14 HP max: preview starts at heart 7", HeartPreviewLayout.firstIndex(14.0F, 0.0F) == 7);
        check("x of index 7 on a 427 wide screen", HeartPreviewLayout.x(427, 7) == 427 / 2 - 91 + 56);
        check("y of the bottom row", HeartPreviewLayout.y(480, 7, 14.0F, 0.0F) == 480 - 39);
        check("18 HP max has one row, vanilla spacing 11", HeartPreviewLayout.rows(18.0F, 0.0F) == 1 && HeartPreviewLayout.rowSpacing(1) == 11);
        check("index 10 wraps to the row above", HeartPreviewLayout.y(400, 10, 18.0F, 0.0F) == 400 - 39 - 11
                && HeartPreviewLayout.x(400, 10) == HeartPreviewLayout.x(400, 0));
        check("absorption containers come before the preview", HeartPreviewLayout.firstIndex(20.0F, 4.0F) == 12);
        check("20 HP + 4 absorption = 2 rows, spacing 10", HeartPreviewLayout.rows(20.0F, 4.0F) == 2 && HeartPreviewLayout.rowSpacing(2) == 10);
        check("count 0/1/2/4 HP", HeartPreviewLayout.count(0.0F) == 0 && HeartPreviewLayout.count(1.0F) == 1
                && HeartPreviewLayout.count(2.0F) == 1 && HeartPreviewLayout.count(4.0F) == 2);
        check("many rows floor the spacing at 3", HeartPreviewLayout.rowSpacing(HeartPreviewLayout.rows(200.0F, 0.0F)) == 3);
        check("temp hearts start after the normal max (13 HP -> index 7)", HeartPreviewLayout.tempStartIndex(13.0F) == 7 && HeartPreviewLayout.tempStartIndex(6.0F) == 3);
        check("stack rows 0/1/10/11", HeartPreviewLayout.stackRows(0) == 0 && HeartPreviewLayout.stackRows(1) == 1
                && HeartPreviewLayout.stackRows(10) == 1 && HeartPreviewLayout.stackRows(11) == 2);
        check("stack y follows leftHeight (armor row would be at leftHeight+10)", HeartPreviewLayout.stackY(400, 49, 0) == 351
                && HeartPreviewLayout.stackY(400, 49, 10) == 341 && HeartPreviewLayout.stackX(400, 3) == 400 / 2 - 91 + 24);
        check("inline only with room and no absorption/pool", HeartPreviewLayout.inlineFits(16.0F, 0.0F, 0.0F, 2)
                && !HeartPreviewLayout.inlineFits(16.0F, 2.0F, 0.0F, 2) && !HeartPreviewLayout.inlineFits(16.0F, 0.0F, 2.0F, 2)
                && !HeartPreviewLayout.inlineFits(18.0F, 0.0F, 0.0F, 2) && !HeartPreviewLayout.inlineFits(16.0F, 0.0F, 0.0F, 0));
        if (failures > 0) { System.out.println(failures + " FAILED"); System.exit(1); }
        System.out.println("ALL OK");
    }
}
