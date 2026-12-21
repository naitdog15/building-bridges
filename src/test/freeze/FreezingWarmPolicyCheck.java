package freeze;

import com.temog.notminelegacy.buildingbridges.compat.lso.FreezingWarmPolicy;

/** Run: javac -d OUT FreezingWarmPolicy.java FreezingWarmPolicyCheck.java && java -cp OUT freeze.FreezingWarmPolicyCheck */
public final class FreezingWarmPolicyCheck {
    private static int failures;
    private static void check(String n, boolean ok) { if (!ok) failures++; System.out.println((ok ? "ok   " : "FAIL ") + n); }

    public static void main(String[] a) {
        int s = 0, ended = -1;
        for (int t = 1; t <= 300 && ended < 0; t++) { s = FreezingWarmPolicy.nextStreak(s, true); if (FreezingWarmPolicy.shouldEnd(s)) ended = t; }
        check("continuous NORMAL ends effect at grace", ended == FreezingWarmPolicy.GRACE_TICKS);
        s = 0;
        for (int t = 0; t < 99; t++) s = FreezingWarmPolicy.nextStreak(s, true);
        s = FreezingWarmPolicy.nextStreak(s, false);
        check("one cold tick resets streak", s == 0 && !FreezingWarmPolicy.shouldEnd(s));
        check("single NORMAL reading does not end", !FreezingWarmPolicy.shouldEnd(FreezingWarmPolicy.nextStreak(0, true)));
        check("cold forever never ends", !FreezingWarmPolicy.shouldEnd(FreezingWarmPolicy.nextStreak(50, false)));
        check("body NORMAL, target cold -> not warm", !FreezingWarmPolicy.isWarm(20f, 8f));
        check("body cold, target warm -> not warm", !FreezingWarmPolicy.isWarm(12f, 20f));
        check("body and target NORMAL -> warm", FreezingWarmPolicy.isWarm(20f, 17.5f));
        if (failures > 0) { System.out.println(failures + " failures"); System.exit(1); }
        System.out.println("ALL OK");
    }
}
