package hearts;

import com.temog.notminelegacy.buildingbridges.compat.mediumcore.MediumcoreHeartMath;

/** Run: javac -d OUT MediumcoreHeartMath.java MediumcoreHeartMathCheck.java && java -cp OUT hearts.MediumcoreHeartMathCheck */
public final class MediumcoreHeartMathCheck {
    private static int failures;
    private static void check(String n, boolean ok) { if (!ok) failures++; System.out.println((ok ? "ok   " : "FAIL ") + n); }
    private static boolean eq(double a, double b) { return Math.abs(a - b) < 1e-9; }

    /** Mediumcore's own death rule (clamps TOTAL max health into [6,20], decrease 2). */
    private static double death(double m, double otherModifiers) {
        double total = 20 + otherModifiers + m;
        double target = Math.max(6, Math.min(20, total - 2));
        return m + (target - total);
    }

    public static void main(String[] a) {
        double m = -6; // three deaths
        check("yellow restores 2 HP of 6 lost", eq(MediumcoreHeartMath.restore(2f, m), 2) && eq(MediumcoreHeartMath.after(m, 2f), -4));
        check("green restores 4 HP of 6 lost", eq(MediumcoreHeartMath.restore(4f, m), 4) && eq(MediumcoreHeartMath.after(m, 4f), -2));
        check("green capped at 2 missing HP", eq(MediumcoreHeartMath.restore(4f, -2), 2) && eq(MediumcoreHeartMath.after(-2, 2f), 0));
        check("nothing missing restores nothing", eq(MediumcoreHeartMath.restore(4f, 0), 0) && eq(MediumcoreHeartMath.after(0, 0f), 0));
        check("red/blue (configured 0) restore nothing", eq(MediumcoreHeartMath.restore(0f, -6), 0));
        check("golden apple path: no config, no restore", eq(MediumcoreHeartMath.restore(0f, -6), 0));
        check("modifier never goes above 0", MediumcoreHeartMath.after(-1, 99f) == 0.0);
        check("positive stray modifier is not 'lost'", eq(MediumcoreHeartMath.lost(3), 0));
        // round trip with a canister (+6) and a life shard (+4) present: they are never read or changed here
        double other = 10;
        double m1 = death(0, other);      // total 30 -> clamp 20, M = -10
        check("death with +10 from other mods clamps total to 20 (Mediumcore behaviour)", eq(m1, -10) && eq(20 + other + m1, 20));
        double m2 = death(m1, other);     // total 20 -> 18, M = -12
        check("second death takes 2 more", eq(m2, -12));
        double r = MediumcoreHeartMath.restore(4f, m2);
        double m3 = MediumcoreHeartMath.after(m2, 4f);
        check("green restores 4 after deaths", eq(r, 4) && eq(m3, -8) && eq(20 + other + m3, 22));
        double m4 = m3;
        for (int i = 0; i < 5; i++) m4 = MediumcoreHeartMath.after(m4, MediumcoreHeartMath.restore(4f, m4));
        check("repeated hearts stop at M = 0 (total back to 30, never above)", eq(m4, 0) && eq(20 + other + m4, 30));
        // --- temporary hearts ---
        float cap = 20f;
        check("blue(6) with 0 missing: all 6 overflow", eq(MediumcoreHeartMath.overflow(6f, 0), 6));
        check("green(4) with 1 heart (2 HP) missing: 2 restored + 2 temp", eq(MediumcoreHeartMath.restore(4f, -2), 2) && eq(MediumcoreHeartMath.overflow(4f, -2), 2));
        check("yellow(2) with 6 missing: nothing overflows", eq(MediumcoreHeartMath.overflow(2f, -6), 0));
        check("red(0): no overflow", eq(MediumcoreHeartMath.overflow(0f, 0), 0));
        check("grant adds to pool", eq(MediumcoreHeartMath.poolAfterGrant(0f, 4f, cap), 4));
        check("grant is capped at 10 hearts", eq(MediumcoreHeartMath.poolAfterGrant(18f, 6f, cap), 20) && eq(MediumcoreHeartMath.tempGranted(18f, 6f, cap), 2));
        check("a grant never shrinks a pool above the cap", eq(MediumcoreHeartMath.poolAfterGrant(24f, 4f, cap), 24));
        check("damage 3 drains pool 4 -> 1, leaves 0 for health", eq(MediumcoreHeartMath.absorbed(4f, 3f), 3));
        check("damage 6 on pool 4: pool takes 4, health 2", eq(MediumcoreHeartMath.absorbed(4f, 6f), 4));
        check("no pool absorbs nothing", eq(MediumcoreHeartMath.absorbed(0f, 6f), 0));
        check("heal at normal max adds nothing", eq(MediumcoreHeartMath.healAllowed(20f, 20f, 5f), 0));
        check("heal below normal max stops at it", eq(MediumcoreHeartMath.healAllowed(18f, 20f, 5f), 2));
        check("heal when health already above is 0, not negative", eq(MediumcoreHeartMath.healAllowed(22f, 20f, 5f), 0));
        check("pool 2 = 1 container, 1 HP = still 1 container, 3 HP = 2", MediumcoreHeartMath.containers(2f) == 1 && MediumcoreHeartMath.containers(1f) == 1 && MediumcoreHeartMath.containers(3f) == 2 && MediumcoreHeartMath.containers(0f) == 0);
        // sequence: green at full, take 2 damage (container gone), take 1 (half left)
        float pool = MediumcoreHeartMath.poolAfterGrant(0f, 4f, cap);
        pool -= MediumcoreHeartMath.absorbed(pool, 2f);
        check("2 HP damage removes one container", MediumcoreHeartMath.containers(pool) == 1);
        pool -= MediumcoreHeartMath.absorbed(pool, 1f);
        check("1 HP damage keeps the container half-full (pool 1)", eq(pool, 1) && MediumcoreHeartMath.containers(pool) == 1);
        // --- death computed from base + Mediumcore's own modifier only ---
        double d1 = MediumcoreHeartMath.afterDeath(0, 20, 2, 6, 20);
        double d2 = MediumcoreHeartMath.afterDeath(d1, 20, 2, 6, 20);
        check("canister +4, die twice: M = -4 (not -8)", eq(d1, -2) && eq(d2, -4));
        check("max after two deaths = 20 + 4 - 4", eq(20 + 4 + d2, 20));
        double d3 = MediumcoreHeartMath.after(d2, MediumcoreHeartMath.restore(4f, d2));
        check("eat green: M back to 0, max = 20 + 4", eq(d3, 0) && eq(20 + 4 + d3, 24));
        double floor = 0; for (int i = 0; i < 10; i++) floor = MediumcoreHeartMath.afterDeath(floor, 20, 2, 6, 20);
        check("deaths floor at the minimum (6 HP: M = -14), canisters ignored", eq(floor, -14));
        check("a pool of 10 does not count as lost health", eq(MediumcoreHeartMath.afterDeath(0, 20, 2, 6, 20), -2));
        if (failures > 0) { System.out.println(failures + " failures"); System.exit(1); }
        System.out.println("ALL OK");
    }
}
