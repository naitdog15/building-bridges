import com.temog.notminelegacy.buildingbridges.compat.mediumcore.MediumcoreHeartMath;

/** Plain-Java check of the red heart maths. javac MediumcoreHeartMath.java RedHeartMathCheck.java */
public class RedHeartMathCheck {
    static int bad;
    static void check(String n, boolean ok) { System.out.println((ok ? "ok   " : "FAIL ") + n); if (!ok) bad++; }
    public static void main(String[] a) {
        // max health: 2 HP given back, never more than was taken, so never above the original max
        check("lost 6 -> restores 2", MediumcoreHeartMath.restore(2.0f, -6.0) == 2.0f);
        check("lost 1 -> restores only 1 (capped at what is missing)", MediumcoreHeartMath.restore(2.0f, -1.0) == 1.0f);
        check("nothing lost -> restores 0", MediumcoreHeartMath.restore(2.0f, 0.0) == 0.0f);
        check("modifier moves 2 toward 0", MediumcoreHeartMath.after(-6.0, 2.0f) == -4.0);
        check("modifier never above 0", MediumcoreHeartMath.after(-1.0, 2.0f) == 0.0);
        // heal: the heart's own 20 is capped at 2
        check("heart heal 20 capped at 2", MediumcoreHeartMath.redHeal(20.0f, 2.0f) == 2.0f);
        check("a smaller heal passes", MediumcoreHeartMath.redHeal(1.0f, 2.0f) == 1.0f);
        check("config 0 heals nothing", MediumcoreHeartMath.redHeal(20.0f, 0.0f) == 0.0f);
        check("negative heal clamps to 0", MediumcoreHeartMath.redHeal(-5.0f, 2.0f) == 0.0f);
        // eating
        check("full health, nothing lost: not eaten", !MediumcoreHeartMath.redUseful(0.0f, 20.0f, 20.0f));
        check("hurt: eaten", MediumcoreHeartMath.redUseful(0.0f, 14.0f, 20.0f));
        check("max missing, full health: eaten", MediumcoreHeartMath.redUseful(4.0f, 14.0f, 14.0f));
        check("original max with canisters 30: full at 30 is not eaten", !MediumcoreHeartMath.redUseful(0.0f, 30.0f, 30.0f));
        // order: max first, then 2 HP of heal fills the new heart (health 12/12, lost 6 -> 14 max, heal 2 -> 14)
        float max = 12.0f + MediumcoreHeartMath.restore(2.0f, -6.0), health = Math.min(max, 12.0f + MediumcoreHeartMath.redHeal(20.0f, 2.0f));
        check("12/12 lost 6: after one red heart 14/14 (never 16)", max == 14.0f && health == 14.0f);
        float max2 = 20.0f + MediumcoreHeartMath.restore(2.0f, 0.0), health2 = Math.min(max2, 15.0f + MediumcoreHeartMath.redHeal(20.0f, 2.0f));
        check("nothing lost, 15/20: heals exactly 2 -> 17/20", max2 == 20.0f && health2 == 17.0f);
        check("max complete 5/30 (canisters): heals to full 30 (needs 25)", MediumcoreHeartMath.redFullHeal(20.0f, 5.0f, 30.0f) == 25.0f);
        check("max complete 15/20: heart's own 20 is kept (clamped by max later)", MediumcoreHeartMath.redFullHeal(20.0f, 15.0f, 20.0f) == 20.0f);
        check("max complete and full: nothing to add beyond the heart's own heal", MediumcoreHeartMath.redFullHeal(0.0f, 20.0f, 20.0f) == 0.0f);
        System.out.println(bad == 0 ? "ALL OK" : bad + " FAILED"); System.exit(bad == 0 ? 0 : 1);
    }
}
