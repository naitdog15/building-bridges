package tinkerstemp;

import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureMath;
import com.temog.notminelegacy.buildingbridges.compat.lso.tinkers.TinkersTemperatureMath;

/** Plain-Java check of the Tinkers temperature maths. Run: javac -d OUT TinkersTemperatureMath.java TinkersTemperatureMathCheck.java; java -cp OUT tinkerstemp.TinkersTemperatureMathCheck */
public final class TinkersTemperatureMathCheck {
    private static int failures;

    private static void check(String name, boolean ok) {
        if (!ok) {
            failures++;
        }
        System.out.println((ok ? "ok   " : "FAIL ") + name);
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 1e-4f;
    }

    public static void main(String[] args) {
        final float FULL = 1.0f; // slot shares of a full set add to 1
        // ---- good side ----
        check("full set cooling = 3.0", near(TinkersTemperatureMath.good(TinkersTemperatureMath.weight(FULL, false, 0.25f), 3.0f, 3.5f), 3.0f));
        check("full set + held = 3.75 capped at 3.5", near(TinkersTemperatureMath.good(TinkersTemperatureMath.weight(FULL, true, 0.25f), 3.0f, 3.5f), 3.5f));
        check("held tool alone = 0.75", near(TinkersTemperatureMath.good(TinkersTemperatureMath.weight(0.0f, true, 0.25f), 3.0f, 3.5f), 0.75f));
        check("chest + legs = 1.875", near(TinkersTemperatureMath.good(0.625f, 3.0f, 3.5f), 1.875f));
        check("nothing = 0", TinkersTemperatureMath.good(0.0f, 3.0f, 3.5f) == 0.0f);
        check("good never negative", TinkersTemperatureMath.good(-1.0f, 3.0f, 3.5f) == 0.0f);
        // ---- goodShift ----
        check("cooling lowers a hot target by 3", near(ArmourTemperatureMath.goodShift(31.0f, 3.0f, 0.0f), -3.0f));
        check("cooling never past 20 (target 21.5 -> -1.5)", near(ArmourTemperatureMath.goodShift(21.5f, 3.0f, 0.0f), -1.5f));
        check("cooling does nothing in the cold", ArmourTemperatureMath.goodShift(6.3f, 3.0f, 0.0f) == 0.0f);
        check("warmth raises a cold target by 3", near(ArmourTemperatureMath.goodShift(6.3f, 0.0f, 3.0f), 3.0f));
        check("warmth never past 20 (18.5 -> +1.5)", near(ArmourTemperatureMath.goodShift(18.5f, 0.0f, 3.0f), 1.5f));
        check("warmth does nothing in the heat", ArmourTemperatureMath.goodShift(31.0f, 0.0f, 3.0f) == 0.0f);
        check("both together act on opposite sides", near(ArmourTemperatureMath.goodShift(31.0f, 2.0f, 2.0f), -2.0f) && near(ArmourTemperatureMath.goodShift(8.0f, 2.0f, 2.0f), 2.0f));
        check("exactly 20: nothing", ArmourTemperatureMath.goodShift(20.0f, 3.0f, 3.0f) == 0.0f);
        // ---- bad side ----
        check("full set bad = 1.0", near(TinkersTemperatureMath.bad(1.0f, 1.0f, 1.0f), 1.0f));
        check("held bad = 0.25", near(TinkersTemperatureMath.bad(0.25f, 1.0f, 1.0f), 0.25f));
        check("full set + held bad is capped at 1.0 (was 1.25)", near(TinkersTemperatureMath.bad(1.25f, 1.0f, 1.0f), 1.0f));
        check("a raised cap lets a raised bad side through", near(TinkersTemperatureMath.bad(1.25f, 2.0f, 4.0f), 2.5f));
        check("cap 0 = no bad side", near(TinkersTemperatureMath.bad(1.0f, 1.0f, 0.0f), 0.0f));
        // ---- whole-outfit caps with an add-on ----
        check("warm plus: table 1.5 + add-on 1.0 = 2.0 (capped)", near(ArmourTemperatureMath.warmPenaltyPlus(1.5f, 1.0f, 1.0f), 2.0f));
        check("warm plus: strength scales the table only (1.0 x 2 + 0.5 = 2.0 cap; 0.5 x 1 + 0.5 = 1.0)", near(ArmourTemperatureMath.warmPenaltyPlus(1.0f, 2.0f, 0.5f), 2.0f) && near(ArmourTemperatureMath.warmPenaltyPlus(1.0f, 0.5f, 0.5f), 1.0f));
        check("cool plus: themed 0.5 + add-on 1.0 + metal 1.29 -> min(2, 0.5 + 1.0 + 1.0) = 2.0", near(ArmourTemperatureMath.coolPenaltyPlus(0.5f, 1.29f, 1.0f, 1.0f), 2.0f));
        check("cool plus: add-on alone 1.0 = 1.0", near(ArmourTemperatureMath.coolPenaltyPlus(0.0f, 0.0f, 1.0f, 1.0f), 1.0f));
        check("cool plus at strength 2 and a big add-on still capped at 2.0", near(ArmourTemperatureMath.coolPenaltyPlus(2.0f, 2.0f, 2.0f, 5.0f), 2.0f));
        check("plus with nothing = the plain functions", near(ArmourTemperatureMath.warmPenaltyPlus(1.2f, 1.0f, 0.0f), ArmourTemperatureMath.warmPenalty(1.2f, 1.0f)) && near(ArmourTemperatureMath.coolPenaltyPlus(0.7f, 0.4f, 1.0f, 0.0f), ArmourTemperatureMath.coolPenalty(0.7f, 0.4f, 1.0f)));
        // ---- shield ----
        check("1 piece = 25%", near(TinkersTemperatureMath.shield(1, false, 0.25f, 1.0f), 0.25f));
        check("3 pieces = 75%", near(TinkersTemperatureMath.shield(3, false, 0.25f, 1.0f), 0.75f));
        check("full set = 100%", near(TinkersTemperatureMath.shield(4, false, 0.25f, 1.0f), 1.0f));
        check("held tool alone = 100%", near(TinkersTemperatureMath.shield(0, true, 0.25f, 1.0f), 1.0f));
        check("more than 4 pieces still capped at 100%", near(TinkersTemperatureMath.shield(9, false, 0.25f, 1.0f), 1.0f));
        check("held shield below worn: the larger wins, no sum", near(TinkersTemperatureMath.shield(2, true, 0.25f, 0.4f), 0.5f));
        check("100% shield leaves 0 damage", TinkersTemperatureMath.afterShield(1.0f, 1.0f) == 0.0f);
        check("75% shield leaves a quarter", near(TinkersTemperatureMath.afterShield(1.0f, 0.75f), 0.25f));
        check("0% shield leaves all", near(TinkersTemperatureMath.afterShield(1.0f, 0.0f), 1.0f));
        check("shield above 1 treated as 1", TinkersTemperatureMath.afterShield(1.0f, 2.0f) == 0.0f);
        // ---- pull ----
        check("full armour set pull = 0.20", near(TinkersTemperatureMath.pull(4, false, 0.20f, 0.30f), 0.20f));
        check("two pieces pull = 0.10", near(TinkersTemperatureMath.pull(2, false, 0.20f, 0.30f), 0.10f));
        check("held tool pull = 0.30", near(TinkersTemperatureMath.pull(0, true, 0.20f, 0.30f), 0.30f));
        check("tool + armour: larger wins, not 0.50", near(TinkersTemperatureMath.pull(4, true, 0.20f, 0.30f), 0.30f));
        check("applyPull from 10 with k 0.3 -> 13", near(TinkersTemperatureMath.applyPull(10.0f, 0.3f), 13.0f));
        check("applyPull from 33 with k 0.3 -> 29.1", near(TinkersTemperatureMath.applyPull(33.0f, 0.3f), 29.1f));
        check("applyPull never past 20", near(TinkersTemperatureMath.applyPull(19.0f, 1.0f), 20.0f) && near(TinkersTemperatureMath.applyPull(22.0f, 5.0f), 20.0f));
        check("applyPull k 0 = unchanged", TinkersTemperatureMath.applyPull(5.0f, 0.0f) == 5.0f);
        check("applyPull at 20 unchanged", TinkersTemperatureMath.applyPull(20.0f, 0.5f) == 20.0f);
        // the pull converges and never overshoots
        float b = -5.0f;
        boolean mono = true;
        for (int i = 0; i < 60; i++) {
            float n = TinkersTemperatureMath.applyPull(b, 0.2f);
            mono &= n >= b && n <= 20.0f;
            b = n;
        }
        check("repeated pull rises monotonically toward 20 and stays below it", mono && b > 19.9f);
        if (failures > 0) {
            System.out.println(failures + " FAILURES");
            System.exit(1);
        }
        System.out.println("ALL OK");
    }
}
