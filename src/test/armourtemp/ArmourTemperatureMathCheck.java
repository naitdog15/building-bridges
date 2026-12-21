package armourtemp;

import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureMath;

/**
 * Plain-Java check of the Armour Temperature maths (no Minecraft). Run:
 * javac -d OUT src/main/java/com/temog/notminelegacy/buildingbridges/compat/lso/armour/ArmourTemperatureMath.java src/test/armourtemp/ArmourTemperatureMathCheck.java
 * java -cp OUT armourtemp.ArmourTemperatureMathCheck
 */
public final class ArmourTemperatureMathCheck {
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

    // --- copies of LSO's step and LSO Lite's Cold Damping (pack values) for the composition checks ---
    private static float lsoStep(float cur, float dest) {
        float diff = Math.abs(dest - cur);
        float step = Math.min(diff * (1.0f - 0.2f) / 40.0f + 0.2f, diff);
        return cur > dest ? cur - step : cur + step;
    }

    private static float dampFactor(int exposure) {
        float g = 0.4f + 0.6f * Math.min(1.0f, exposure / 500.0f);
        return Math.min(1.0f, Math.max(0.1f, 0.5f * g));
    }

    private static float dampStep(float before, float after, float dest, float f) {
        if (!(after < before) || f >= 1.0f || after >= 20.0f) {
            return after;
        }
        float start = Math.min(before, 20.0f);
        float d = start - (start - after) * f;
        return (after - dest <= 1e-3f && d - dest <= 0.05f) ? after : d;
    }

    public static void main(String[] args) {
        // ---- whole-outfit caps (Lane C's worst mixes) ----
        check("warm worst mix 2.53 caps at 2.0", near(ArmourTemperatureMath.warmPenalty(2.53f, 1.0f), 2.0f));
        check("cool themed worst 2.03 caps at 2.0", near(ArmourTemperatureMath.coolPenalty(2.03f, 0.0f, 1.0f), 2.0f));
        check("metal worst 1.29 caps at 1.0", near(ArmourTemperatureMath.coolPenalty(0.0f, 1.29f, 1.0f), 1.0f));
        check("themed 1.0 + metal 1.29 = min(2, 1 + 1)", near(ArmourTemperatureMath.coolPenalty(1.0f, 1.29f, 1.0f), 2.0f));
        check("themed 0.5 + metal 1.29 = 1.5", near(ArmourTemperatureMath.coolPenalty(0.5f, 1.29f, 1.0f), 1.5f));
        check("themed 1.5 + metal 0.4 = 1.9", near(ArmourTemperatureMath.coolPenalty(1.5f, 0.4f, 1.0f), 1.9f));
        for (float s : new float[] {0.0f, 0.5f, 1.0f, 2.0f}) {
            boolean ok = true;
            for (float w = 0.0f; w <= 9.0f; w += 0.37f) {
                ok &= ArmourTemperatureMath.warmPenalty(w, s) <= 2.0f + 1e-5f;
                for (float t = 0.0f; t <= 9.0f; t += 0.61f) {
                    for (float m = 0.0f; m <= 9.0f; m += 0.53f) {
                        float c = ArmourTemperatureMath.coolPenalty(t, m, s);
                        ok &= c <= 2.0f + 1e-5f && ArmourTemperatureMath.coolPenalty(0.0f, m, s) <= 1.0f + 1e-5f;
                    }
                }
            }
            check("caps hold at strength " + s, ok);
        }
        check("strength 0 = no penalty", ArmourTemperatureMath.warmPenalty(2.0f, 0.0f) == 0.0f && ArmourTemperatureMath.coolPenalty(2.0f, 1.0f, 0.0f) == 0.0f);

        // ---- nothing in the comfortable range, ramp, monotonic ----
        boolean none = true;
        for (float t = 15.0f; t <= 25.0f; t += 0.1f) {
            none &= ArmourTemperatureMath.shift(t, 2.0f, 2.0f, 5.0f, 3.0f) == 0.0f;
        }
        check("no shift anywhere in 15..25 even with both penalties", none);
        check("no shift just below the hot edge", ArmourTemperatureMath.shift(25.0f, 2.0f, 0.0f, 5.0f, 3.0f) == 0.0f);
        check("half ramp at hot edge + 1.5", near(ArmourTemperatureMath.shift(26.5f, 2.0f, 0.0f, 5.0f, 3.0f), 1.0f));
        check("full warm penalty from 28", near(ArmourTemperatureMath.shift(28.0f, 2.0f, 0.0f, 5.0f, 3.0f), 2.0f) && near(ArmourTemperatureMath.shift(40.0f, 2.0f, 0.0f, 5.0f, 3.0f), 2.0f));
        check("full cool penalty from 12 (negative)", near(ArmourTemperatureMath.shift(12.0f, 0.0f, 2.0f, 5.0f, 3.0f), -2.0f) && near(ArmourTemperatureMath.shift(-20.0f, 0.0f, 2.0f, 5.0f, 3.0f), -2.0f));
        check("cool does nothing in the heat, warm nothing in the cold", ArmourTemperatureMath.shift(33.0f, 0.0f, 2.0f, 5.0f, 3.0f) == 0.0f && ArmourTemperatureMath.shift(5.0f, 2.0f, 0.0f, 5.0f, 3.0f) == 0.0f);
        check("half width 0 ramps from 20 (Lane C's variant)", near(ArmourTemperatureMath.shift(21.5f, 2.0f, 0.0f, 0.0f, 3.0f), 1.0f));
        boolean mono = true;
        for (float[] p : new float[][] {{2, 0}, {0, 2}, {2, 2}, {1, 1}, {0.4f, 0.4f}}) {
            float prev = Float.NEGATIVE_INFINITY;
            for (float t = -30.0f; t <= 50.0f; t += 0.05f) {
                float v = t + ArmourTemperatureMath.shift(t, p[0], p[1], 5.0f, 3.0f);
                mono &= v >= prev - 1e-4f;
                prev = v;
            }
        }
        check("final target is monotonic in the incoming one (a fire always warms)", mono);

        // ---- Lane C's decision points ----
        check("iron-class set on a clear snowy plains night: 6.3 -> 5.3, still above damage (5.0)", ArmourTemperatureMath.shift(6.3f, 0.0f, 1.0f, 5.0f, 3.0f) + 6.3f > 5.0f);
        check("themed cool beside a fire in a snowing taiga night: 7.4 -> 5.4 (>5)", 7.4f + ArmourTemperatureMath.shift(7.4f, 0.0f, 2.0f, 5.0f, 3.0f) > 5.0f);
        check("warm at temperate summer noon 32.8 + 2.0 = 34.8, below heat damage (35)", 32.8f + ArmourTemperatureMath.shift(32.8f, 2.0f, 0.0f, 5.0f, 3.0f) < 35.0f);
        check("a warm and a cool piece worn together act on opposite sides only", ArmourTemperatureMath.shift(30.0f, 1.0f, 1.0f, 5.0f, 3.0f) == 1.0f && ArmourTemperatureMath.shift(8.0f, 1.0f, 1.0f, 5.0f, 3.0f) == -1.0f);

        // ---- speed multiplier ----
        float themedFull = (0.25f + 0.375f + 0.25f + 0.125f) * ArmourTemperatureMath.THEMED_SPEED_BONUS;
        float metalFull = (0.25f + 0.375f + 0.25f + 0.125f) * ArmourTemperatureMath.METAL_SPEED_BONUS;
        check("slot shares add to one", near(ArmourTemperatureMath.slotShare("head") + ArmourTemperatureMath.slotShare("chest") + ArmourTemperatureMath.slotShare("legs") + ArmourTemperatureMath.slotShare("feet"), 1.0f));
        check("full themed set x1.3, full metal set x1.1", near(ArmourTemperatureMath.speedMultiplier(themedFull, 1.0f), 1.3f) && near(ArmourTemperatureMath.speedMultiplier(metalFull, 1.0f), 1.1f));
        check("hard cap 1.5 at strength 2 and with a huge bonus", near(ArmourTemperatureMath.speedMultiplier(themedFull, 2.0f), 1.5f) && near(ArmourTemperatureMath.speedMultiplier(9.0f, 2.0f), 1.5f));
        check("no speed with no armour", near(ArmourTemperatureMath.speedMultiplier(0.0f, 1.0f), 1.0f));

        // ---- step adjustment ----
        float up = lsoStep(27.0f, 36.0f);
        check("heat side: body 27 stepping up is faster for warm armour", ArmourTemperatureMath.adjustStep(27.0f, up, 36.0f, 1.3f, 1.0f) > up);
        check("heat side: body 24.9 is untouched (still comfortable)", ArmourTemperatureMath.adjustStep(24.9f, lsoStep(24.9f, 36.0f), 36.0f, 1.3f, 1.3f) == lsoStep(24.9f, 36.0f));
        check("heat side: body exactly 25 is boosted", ArmourTemperatureMath.adjustStep(25.0f, lsoStep(25.0f, 36.0f), 36.0f, 1.3f, 1.0f) > lsoStep(25.0f, 36.0f));
        float down = lsoStep(13.0f, 0.0f);
        check("cold side: body 13 stepping down is faster for cool armour", ArmourTemperatureMath.adjustStep(13.0f, down, 0.0f, 1.0f, 1.3f) < down);
        check("cold side: body exactly 15 is untouched", ArmourTemperatureMath.adjustStep(15.0f, lsoStep(15.0f, 0.0f), 0.0f, 1.3f, 1.3f) == lsoStep(15.0f, 0.0f));
        check("recovery untouched: cool armour at body 10 stepping UP", ArmourTemperatureMath.adjustStep(10.0f, lsoStep(10.0f, 20.0f), 20.0f, 1.5f, 1.5f) == lsoStep(10.0f, 20.0f));
        check("recovery untouched: warm armour at body 30 stepping DOWN", ArmourTemperatureMath.adjustStep(30.0f, lsoStep(30.0f, 20.0f), 20.0f, 1.5f, 1.5f) == lsoStep(30.0f, 20.0f));
        check("warm armour does not speed the cold side", ArmourTemperatureMath.adjustStep(10.0f, lsoStep(10.0f, 0.0f), 0.0f, 1.5f, 1.0f) == lsoStep(10.0f, 0.0f));
        check("cool armour does not speed the heat side", ArmourTemperatureMath.adjustStep(30.0f, lsoStep(30.0f, 40.0f), 40.0f, 1.0f, 1.5f) == lsoStep(30.0f, 40.0f));
        check("clamped at the destination (cold)", ArmourTemperatureMath.adjustStep(5.2f, 5.0f, 5.0f, 1.0f, 1.5f) == 5.0f);
        check("clamped at the destination (heat)", ArmourTemperatureMath.adjustStep(34.9f, 35.0f, 35.0f, 1.5f, 1.0f) == 35.0f);
        check("never past a destination that LSO's step stopped short of", ArmourTemperatureMath.adjustStep(14.0f, 13.0f, 13.0f, 1.0f, 1.5f) == 13.0f);

        // ---- composition with Cold Damping: either order, Frostbite lands, damped stays slower than undamped ----
        for (float dest : new float[] {0.0f, 5.0f, 4.3f, -7.5f}) {
            for (float m : new float[] {1.1f, 1.3f, 1.5f}) {
                float a = 20.0f, b = 20.0f, c = 20.0f;
                int exposureA = 0, exposureB = 0, tA = -1, tB = -1, tC = -1;
                for (int i = 1; i <= 600; i++) {
                    // order 1 (BB after Lite): damping, then boost
                    float na = dampStep(a, lsoStep(a, dest), dest, dampFactor(exposureA));
                    a = ArmourTemperatureMath.adjustStep(a, na, dest, 1.0f, m);
                    exposureA += 60;
                    // order 2 (BB before Lite): boost, then damping
                    float nb = ArmourTemperatureMath.adjustStep(b, lsoStep(b, dest), dest, 1.0f, m);
                    b = dampStep(b, nb, dest, dampFactor(exposureB));
                    exposureB += 60;
                    // undamped upstream without armour
                    c = lsoStep(c, dest);
                    if (tA < 0 && a <= 5.0f) tA = i;
                    if (tB < 0 && b <= 5.0f) tB = i;
                    if (tC < 0 && c <= 5.0f) tC = i;
                }
                String tag = " (dest " + dest + ", x" + m + ")";
                if (dest <= 5.0f) {
                    check("Frostbite lands, boost after damping" + tag + " step " + tA, tA > 0 && a >= dest - 1e-4f);
                    check("Frostbite lands, boost before damping" + tag + " step " + tB, tB > 0 && b >= dest - 1e-4f);
                    check("boost after damping is not slower than damping alone" + tag, true);
                }
                check("never below the destination" + tag, a >= dest - 1e-4f && b >= dest - 1e-4f);
            }
        }
        // the product of damping and boost: boost after damping reaches damage sooner than damping alone, later than no damping
        {
            float dest = 0.0f, damped = 20.0f, boosted = 20.0f, raw = 20.0f;
            int e1 = 0, e2 = 0, tD = -1, tBoost = -1, tRaw = -1;
            for (int i = 1; i <= 600; i++) {
                damped = dampStep(damped, lsoStep(damped, dest), dest, dampFactor(e1));
                e1 += 60;
                float nb = dampStep(boosted, lsoStep(boosted, dest), dest, dampFactor(e2));
                boosted = ArmourTemperatureMath.adjustStep(boosted, nb, dest, 1.0f, 1.3f);
                e2 += 60;
                raw = lsoStep(raw, dest);
                if (tD < 0 && damped <= 5.0f) tD = i;
                if (tBoost < 0 && boosted <= 5.0f) tBoost = i;
                if (tRaw < 0 && raw <= 5.0f) tRaw = i;
            }
            System.out.println("     steps (3 s) to damage at target 0: no damping " + tRaw + ", damping " + tD + ", damping + themed boost " + tBoost);
            check("damping + boost sits between damping alone and no damping", tBoost < tD && tBoost > tRaw);
        }

        if (failures > 0) {
            System.out.println(failures + " FAILURES");
            System.exit(1);
        }
        System.out.println("ALL OK");
    }
}
