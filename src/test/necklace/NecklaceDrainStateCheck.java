package necklace;

import com.temog.notminelegacy.buildingbridges.compat.wildscapes.NecklaceDrainState;
import com.temog.notminelegacy.buildingbridges.compat.wildscapes.NecklaceDrainState.Params;

/**
 * Plain-Java check (same style as src/test/freeze; the Gradle test source set is intentionally empty).
 * Run: javac -d OUT NecklaceDrainState.java NecklaceDrainStateCheck.java && java -cp OUT necklace.NecklaceDrainStateCheck
 */
public final class NecklaceDrainStateCheck {
    private static int failures;

    private static void check(String name, boolean ok) {
        if (!ok) { failures++; System.out.println("FAIL " + name); } else System.out.println("ok   " + name);
    }

    private static final Params P = new Params(8, 2, 8, 8, 5);

    /** Extra durability BB takes over {@code ticks} ticks of continuous use from a fresh necklace. */
    private static int extraOver(NecklaceDrainState s, int ticks) {
        int sum = 0;
        for (int i = 0; i < ticks; i++) sum += s.tick(true, P);
        return sum;
    }

    /** Wildscapes' own 1 per second for {@code seconds}. */
    private static int own(int seconds) { return seconds * NecklaceDrainState.WILDSCAPES_OWN_PER_SECOND; }

    public static void main(String[] args) {
        // curve: total rate per streak second
        int[] expectRate = {2, 2, 2, 2, 2, 2, 2, 2, 3, 3, 3, 3, 3, 3, 3, 3, 4, 4, 4, 4, 4, 4, 4, 4, 5, 5, 5, 5, 5, 5, 5, 5,
                6, 6, 6, 6, 6, 6, 6, 6, 7, 7, 7, 7, 7, 7, 7, 7, 8, 8, 8, 8, 8, 8, 8, 8, 8, 8};
        boolean rates = true;
        for (int n = 1; n <= expectRate.length; n++) rates &= NecklaceDrainState.totalRate(n, P) == expectRate[n - 1];
        check("total rate per second follows 2,+1 every 8 s, cap 8", rates);
        check("rate stays at the cap", NecklaceDrainState.totalRate(1000, P) == 8);
        check("extra = total - 1", NecklaceDrainState.extraForSecond(1, P) == 1 && NecklaceDrainState.extraForSecond(57, P) == 7);

        // totals including Wildscapes' own 1/s: owner's table
        int[][] table = {{0, 8}, {8, 24}, {16, 48}, {24, 80}, {32, 120}, {40, 168}, {48, 224}, {56, 288}, {60, 320}};
        boolean tableOk = true;
        for (int[] row : table) {
            NecklaceDrainState s = new NecklaceDrainState();
            int total = row[0] == 0 ? s.tick(true, P) : extraOver(s, row[0] * 20) + own(row[0]);
            tableOk &= total == row[1];
            if (total != row[1]) System.out.println("  table " + row[0] + "s: got " + total + " want " + row[1]);
        }
        check("cumulative cost table 8/24/48/80/120/168/224/288 and 60 s = 320", tableOk);

        // activation is paid on the first tick only
        NecklaceDrainState s = new NecklaceDrainState();
        check("first tick pays the activation cost", s.tick(true, P) == 8);
        check("second tick pays nothing", s.tick(true, P) == 0);

        // 10 s burst
        s = new NecklaceDrainState();
        check("10 s burst: 8 + 8*1 + 2*2 extra = 20 (+10 own = 30)", extraOver(s, 200) == 8 + 8 * 1 + 2 * 2);

        // 5 s escape costs 18 including Wildscapes' own
        s = new NecklaceDrainState();
        check("5 s escape costs 18 in total", extraOver(s, 100) + own(5) == 18);

        // a 6 s break resets the streak; 4 s keeps it but pays activation again
        s = new NecklaceDrainState();
        extraOver(s, 20 * 20);                       // 20 s: now on rate 4
        for (int i = 0; i < 6 * 20; i++) s.tick(false, P);
        check("6 s break resets the streak", s.streakSeconds == 0 && s.isEmpty());
        int after = extraOver(s, 20);
        check("after the reset the first second is activation 8 + 1 extra", after == 9);
        s = new NecklaceDrainState();
        extraOver(s, 20 * 20);
        for (int i = 0; i < 4 * 20; i++) s.tick(false, P);
        check("4 s break keeps the streak", s.streakSeconds == 20);
        check("re-activation pays the cost again", s.tick(true, P) == 8);
        int sec = 0;
        for (int i = 0; i < 19; i++) sec += s.tick(true, P);
        check("streak continues at the old rate (second 21 -> rate 4 -> extra 3)", sec == 3);

        // params are sanitised
        Params odd = new Params(-3, 0, 0, 0, 0);
        check("sanitised params", odd.activationCost() == 0 && odd.baseRate() == 1 && odd.stepSeconds() == 1
                && odd.maxRate() == 1 && odd.resetAfterSeconds() == 1);

        // clamp: never below max-1 left
        check("clamp leaves max-1", NecklaceDrainState.clampDrain(8, 428, 432) == 3);
        check("clamp at max-1 is zero", NecklaceDrainState.clampDrain(8, 431, 432) == 0);
        check("clamp is not negative", NecklaceDrainState.clampDrain(8, 432, 432) == 0);
        check("clamp passes small drains", NecklaceDrainState.clampDrain(2, 0, 432) == 2);

        // 120 s of unbroken use from a fresh necklace runs it down to max-1 (432)
        int dmg = 0;
        NecklaceDrainState run = new NecklaceDrainState();
        int ticks = 0;
        while (dmg < 431 && ticks < 20 * 600) {
            int e = run.tick(true, P);
            ticks++;
            dmg += NecklaceDrainState.clampDrain(e + (ticks % 20 == 0 ? NecklaceDrainState.WILDSCAPES_OWN_PER_SECOND : 0), dmg, 432);
        }
        check("a full necklace lasts about 74 s (73..75)", dmg == 431 && ticks / 20 >= 73 && ticks / 20 <= 75);
        System.out.println("full necklace reached max-1 after " + ticks / 20.0 + " s");

        System.out.println(failures == 0 ? "ALL OK" : failures + " FAILED");
        if (failures != 0) System.exit(1);
    }
}
