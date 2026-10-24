package com.temog.notminelegacy.buildingbridges;

import com.blackgear.vanillabackport.common.level.entities.mob.animal.wolf.ModCrackiness;
import com.temog.notminelegacy.buildingbridges.config.ShibaArmorConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerXpEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.violetmoon.quark.content.mobs.entity.Shiba;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Standalone Shiba Mending subscriber used ONLY when Overdue Overhauls is absent.
 *
 * <p>This class is physically separate from {@link ShibaWolfArmorHandler}, whose interaction,
 * damage, and death hooks remain registered in both configurations. The OO-present path registers
 * a target provider instead ({@link OverdueOverhaulsShibaMendingCompat}), making the two XP
 * consumers structurally incapable of both being live.
 *
 * <h3>Deliberate, sanctioned duplication -- do not "fix" this</h3>
 * <p>This handler is a faithful, hand-mirrored copy of
 * {@code overdueoverhauls.enchant.MendingDistributor}'s vanilla-style Mending pass
 * ({@code distribute}, {@code repairVanillaStyle},
 * {@code addTarget}, {@code isMendable}). It cannot simply call that class: this handler runs
 * ONLY when OO is absent, so importing {@code MendingDistributor} or its {@code MendingTarget}
 * would classload OO the instant this handler's containing class is touched -- exactly the hard
 * dependency the OO-absent branch exists to avoid (see CLAUDE.md's "Inter-module dependency
 * rule"). Both {@link ShibaMendingTarget} (this module's own target abstraction) and every method
 * below exist solely so that BB never has to import anything from {@code overdueoverhauls}. If
 * {@code MendingDistributor}'s semantics change, mirror the change here by hand; do NOT
 * "de-duplicate" the two implementations by importing across the module boundary.
 *
 * <h3>Targets and algorithm (mirrors {@code MendingDistributor.distribute()})</h3>
 * <ul>
 *   <li>every damaged Mending stack in {@link Player#getAllSlots()} (hands + 4 armor slots --
 *       NOT the whole inventory) -- the player's own damaged Mending gear is a PARTICIPANT in the
 *       candidate pool, never a reason to skip the pass (the old inverted "only when the player has
 *       nothing damaged" rule is gone);</li>
 *   <li>every owned, tamed Shiba's damaged Mending chest armor within {@link
 *       ShibaArmorConfig#SHIBA_MENDING_SEARCH_RADIUS} -- this radius is fallback-ONLY (see that
 *       field's config comment): there is no OO {@code wolf_armor.mendingSearchRadius} to defer
 *       to when OO is absent, so BB's own key governs here.</li>
 * </ul>
 * The Shiba AABB scan is gated on the player having a Mending item equipped or held AT ALL
 * (damaged or not), computed in the SAME single pass that collects the player's own targets --
 * cheap slot pass first, entity query only after it passes, exactly like OO's ordering. The repair
 * itself is vanilla's, not an even split: ONE damaged Mending target is picked at random and takes
 * as much of the orb as it can absorb, then whatever XP remains repeats -- see
 * {@link #repairVanillaStyle}, which also documents the two vanilla quirks it reproduces on
 * purpose (repair sized from the orb's full per-unit value, and durability converted back to XP
 * with a hardcoded {@code / 2} rather than {@link ItemStack#getXpRepairRatio()}). Targets are
 * deduplicated by object identity ({@link ItemStack} has
 * identity equality in 1.20.1), and the owner-only invariant ({@code isAlive() && isTame() &&}
 * owner UUID match) is enforced inside the Shiba query predicate, never loosened afterward.
 *
 * <p>{@link #finishCurrentPickup} is UNCHANGED by this pass: the merged-orb fix (cancel,
 * {@code takeXpDelay = 2}, {@code take(orb, 1)}, award only the leftover via
 * {@code giveExperiencePoints}, decrement {@code count} through its AccessTransformer,
 * discard the orb at zero, {@code value} never rewritten) and the {@code EventPriority.LOWEST}
 * placement are both load-bearing and untouched here.
 */
public final class ShibaMendingFallbackHandler {

    private ShibaMendingFallbackHandler() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(ShibaMendingFallbackHandler.class);
    }

    // LOWEST is load-bearing: this handler may cancel after completing the pickup, so ordinary
    // subscribers (including cross-module XP accounting) must observe the uncancelled event first.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onXpPickup(PlayerXpEvent.PickupXp event) {
        if (!ShibaArmorConfig.SHIBA_ARMOR_ENABLED.get()) return;
        Player player = event.getEntity();
        if (player.level().isClientSide() || !(player instanceof ServerPlayer)) return;

        int budget = event.getOrb().value;
        if (budget <= 0) return;

        // Mirrors MendingDistributor.distribute(): a single pass over the player's own slots both
        // collects this pickup's damaged Mending targets AND establishes whether the player has a
        // Mending item equipped or held at all (damaged or not) -- that flag, not "has a damaged
        // item", is what gates the Shiba AABB scan below. A player standing next to their Shiba
        // with full-durability Mending gear equipped must still be able to top off the Shiba's
        // armor. Player#getAllSlots() is only the two hands plus the four armor slots.
        boolean playerHasMendingEquipped = false;
        List<ShibaMendingTarget> targets = new ArrayList<>();
        Set<ItemStack> seenStacks = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ItemStack stack : player.getAllSlots()) {
            if (stack.getEnchantmentLevel(Enchantments.MENDING) > 0) {
                playerHasMendingEquipped = true;
            }
            addTarget(targets, seenStacks, ShibaMendingTarget.of(stack));
        }

        if (playerHasMendingEquipped) {
            // Fallback-only radius: see ShibaArmorConfig.SHIBA_MENDING_SEARCH_RADIUS's config
            // comment -- when OO is present it governs Shibas too, but this handler never runs
            // in that configuration.
            double radius = ShibaArmorConfig.SHIBA_MENDING_SEARCH_RADIUS.get();
            if (radius > 0.0) {
                UUID ownerId = player.getUUID();
                for (Shiba shiba : player.level().getEntitiesOfClass(
                        Shiba.class,
                        player.getBoundingBox().inflate(radius),
                        // Owner-only is a HARD invariant, deliberately never loosened to "any
                        // tamed Shiba nearby". A player must never be able to mend someone else's
                        // Shiba's armor just by standing near it and picking up XP.
                        candidate -> candidate.isAlive()
                                && candidate.isTame()
                                && ownerId.equals(candidate.getOwnerUUID()))) {
                    ItemStack armor = shiba.getItemBySlot(EquipmentSlot.CHEST);
                    if (!ShibaWolfArmorHandler.isMendableArmor(armor)) continue;
                    addTarget(targets, seenStacks, new ShibaMendingTarget(armor, (oldDamage, newDamage) ->
                            ShibaWolfArmorHandler.syncCrackLevel(
                                    shiba, ModCrackiness.WOLF_ARMOR.byDamage(armor).ordinal())));
                }
            }
        }

        if (targets.isEmpty()) return; // nothing of ours to do -- vanilla handles this orb untouched

        int consumed = repairVanillaStyle(targets, budget, player.getRandom());
        if (consumed > 0) {
            finishCurrentPickup(event, budget - consumed);
        }
    }

    /**
     * Adds only damaged Mending stacks and deduplicates by object identity. {@link ItemStack}
     * deliberately has identity equality in 1.20.1, so reference comparison is the correct test:
     * two distinct but identical-looking stacks remain two targets, while the same equipped stack
     * emitted twice can never consume two shares.
     */
    private static void addTarget(List<ShibaMendingTarget> targets, Set<ItemStack> seenStacks, ShibaMendingTarget target) {
        if (target != null && isMendable(target.stack()) && seenStacks.add(target.stack())) {
            targets.add(target);
        }
    }

    private static boolean isMendable(ItemStack stack) {
        return !stack.isEmpty()
                && stack.isDamaged()
                && stack.getEnchantmentLevel(Enchantments.MENDING) > 0;
    }

    /**
     * Reproduces vanilla {@code ExperienceOrb#repairPlayerItems} over the widened target list.
     *
     * <p>Hand-mirrored from {@code overdueoverhauls.enchant.MendingDistributor#repairVanillaStyle}
     * -- see this class's header for why the duplication is deliberate. Vanilla picks ONE damaged
     * Mending item at random, sinks as much of the orb into it as it can absorb, then repeats with
     * what is left; it is NOT an even split, and the earlier even-split version was removed because
     * with only one or two Mending items a pet permanently took an equal cut of every orb.
     *
     * <p>Two vanilla quirks are reproduced ON PURPOSE, so a Shiba's armor behaves exactly like a
     * Mending item the player is wearing: the repair is sized from the orb's FULL per-unit value
     * every round rather than from the XP still unspent, and durability converts back to XP with a
     * hardcoded {@code / 2} rather than the item's own {@code getXpRepairRatio()}.
     *
     * @return the XP actually consumed; the caller awards the remainder to the player.
     */
    private static int repairVanillaStyle(List<ShibaMendingTarget> targets, int orbValue, RandomSource random) {
        List<ShibaMendingTarget> pool = new ArrayList<>(targets);
        int consumed = 0;

        while (consumed < orbValue && !pool.isEmpty()) {
            ShibaMendingTarget target = pool.get(random.nextInt(pool.size()));
            ItemStack stack = target.stack();
            int damage = stack.getDamageValue();

            // Vanilla quirk 1: sized from orbValue, not from (orbValue - consumed).
            int repair = Math.min((int) (orbValue * stack.getXpRepairRatio()), damage);
            if (repair <= 0) {
                // DELIBERATE DIVERGENCE FROM VANILLA -- do not "correct" this to match.
                // Reachable only when a mod overrides getXpRepairRatio() low enough that
                // (int)(orbValue * ratio) floors to 0. Vanilla handles that by applying the
                // zero-durability repair and recursing with its XP unchanged, i.e. with a
                // completely unchanged state -- an infinite recursion ending in StackOverflowError
                // (ExperienceOrb.java: `return j > 0 ? this.repairPlayerItems(player, j) : 0`,
                // where j == the xp it was already called with). Vanilla never hits it because its
                // own ratio is 2.0. Reproducing a crash is not "faithful", so this target is
                // dropped instead and the remaining ones still get their chance; any XP nothing
                // can absorb is awarded to the player as normal.
                pool.remove(target);
                continue;
            }

            int newDamage = damage - repair;
            stack.setDamageValue(newDamage);
            target.afterRepair().afterRepair(damage, newDamage);

            // Vanilla quirk 2: durabilityToXp is a flat /2, independent of xpRepairRatio.
            consumed += repair / 2;

            // Vanilla re-queries with an isDamaged() filter each round, so a still-damaged item
            // stays eligible and a fully repaired one drops out. repair/2 can be 0 for a
            // 1-durability repair; the loop still terminates because damage strictly decreases.
            if (newDamage <= 0) pool.remove(target);
        }

        return Math.min(consumed, orbValue);
    }


    /**
     * Awards only this pickup's leftover while preserving the orb entity's per-unit value for all
     * remaining merged units. Canceling makes vanilla return at the event hook, so its count/take
     * bookkeeping is reproduced here exactly once.
     *
     * <p>Load-bearing and UNCHANGED by this pass: {@code value} is never touched, so a merged orb
     * yields exactly the same total XP-plus-repair as unmerged units. Do not restructure this
     * method or the caller's leftover value semantics.
     */
    private static void finishCurrentPickup(PlayerXpEvent.PickupXp event, int leftover) {
        Player player = event.getEntity();
        ExperienceOrb orb = event.getOrb();

        event.setCanceled(true);
        player.takeXpDelay = 2;
        player.take(orb, 1);
        if (leftover > 0) player.giveExperiencePoints(leftover);

        // orb.count is reached through an AccessTransformer (see META-INF/accesstransformer.cfg),
        // so these are plain field reads/writes on the pickup tick path -- no interface dispatch,
        // and no dependence on a mixin annotation surviving reobfuscation.
        int remainingUnits = orb.count - 1;
        orb.count = remainingUnits;
        if (remainingUnits == 0) orb.discard();
    }
}
