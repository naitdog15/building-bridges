package freeze;

import com.temog.notminelegacy.buildingbridges.compat.lso.FreezingDamagePolicy;

/**
 * Plain-Java check (same style as src/test/parity; the Gradle test source set is intentionally empty).
 * Run: javac -d OUT FreezingDamagePolicy.java FreezingDamagePolicyCheck.java && java -cp OUT freeze.FreezingDamagePolicyCheck
 */
public final class FreezingDamagePolicyCheck {
    private static int failures;

    private static void check(String name, boolean ok) {
        if (!ok) { failures++; System.out.println("FAIL " + name); } else System.out.println("ok   " + name);
    }

    /** Hits over `ticks` ticks of a finite effect counting down from `ticks`. */
    private static int hits(boolean dangerous, boolean above, boolean immune, boolean sleeping,
                            boolean frostbite, int amp, int ticks) {
        int n = 0;
        for (int d = ticks; d > 0; d--) {
            if (FreezingDamagePolicy.shouldHurt(dangerous, above, immune, sleeping, frostbite, d, amp)) n++;
        }
        return n;
    }

    public static void main(String[] args) {
        check("amp0 hits every 40 ticks (200t -> 5)", hits(true, true, false, false, false, 0, 200) == 5);
        check("amp1 interval 20", FreezingDamagePolicy.interval(1) == 20);
        check("amp2 interval 10", FreezingDamagePolicy.interval(2) == 10);
        check("high amp floors at 10", FreezingDamagePolicy.interval(9) == 10);
        check("negative amp treated as 0", FreezingDamagePolicy.interval(-3) == 40);
        check("peaceful mode: no damage", hits(false, true, false, false, false, 0, 200) == 0);
        check("below health floor: no damage", hits(true, false, false, false, false, 0, 200) == 0);
        check("immune: no damage", hits(true, true, true, false, false, 0, 200) == 0);
        check("sleeping: no damage", hits(true, true, false, true, false, 0, 200) == 0);
        check("LSO frostbite active: no double damage", hits(true, true, false, false, true, 0, 200) == 0);
        check("damage is half a heart per hit (1.0)", FreezingDamagePolicy.DAMAGE == 1.0f);
        check("tickCount clock (infinite effect) still paces", hits(true, true, false, false, false, 0, 400) == 10);
        System.out.println(failures == 0 ? "ALL OK" : failures + " FAILED");
        if (failures != 0) System.exit(1);
    }
}
