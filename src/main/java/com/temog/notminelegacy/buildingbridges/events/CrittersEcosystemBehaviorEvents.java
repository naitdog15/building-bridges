package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.CacSnailLayEggGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemFearAvoidGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemFlyingFearAvoidGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemScavengeItemsGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemSleepGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.sleep.CacSleepSync;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Attach site for ecosystem behaviour goals on Critters and Companions mobs. No CAC imports:
 * the mobs are identified by registry id. Registered only when {@code crittersandcompanions}
 * is loaded (see {@code BuildingBridges}). Tamed CAC mobs are protected by
 * {@code EcosystemTameGuard} inside the goals themselves.
 *
 * <p>Order on join: (1) FX-33 sleep goal for every CAC id in {@link #SLEEP_PRIORITY} (before the dragonfly
 * early return, and independent of {@code sleepDisabledMobs()} / {@code sleepEnabled()}: the goal re-reads
 * the config at every decision boundary, so a hot config change needs no respawn); (2) wild-only stale
 * native sleep state clear for ferret, red panda and dumbo; (3) the pre-existing dragonfly and snail
 * branches, unchanged.
 */
public final class CrittersEcosystemBehaviorEvents {

    private static final String CAC = "crittersandcompanions";
    private static final ResourceLocation SNAIL = new ResourceLocation(CAC, "snail");
    private static final ResourceLocation DRAGONFLY = new ResourceLocation(CAC, "dragonfly");

    /**
     * Sleep goal priority per CAC entity id (FX-33 section 6): the native wander slot, so sleep yields to
     * every higher-priority native goal. Deliberately the CAC ids only; the Naturalist dragonfly and snail
     * are different registry ids and are not listed.
     */
    private static final Map<ResourceLocation, Integer> SLEEP_PRIORITY = Map.ofEntries(
            Map.entry(DRAGONFLY, 7),
            Map.entry(cac("dumbo_octopus"), 2),
            Map.entry(cac("ferret"), 13),
            Map.entry(cac("jumping_spider"), 9),
            Map.entry(cac("koi_fish"), 3),
            Map.entry(cac("ladybug"), 7),
            Map.entry(cac("leaf_insect"), 6),
            Map.entry(cac("otter"), 7),
            Map.entry(cac("red_panda"), 11),
            Map.entry(cac("roly_poly"), 8),
            Map.entry(cac("sea_bunny"), 4),
            Map.entry(cac("shima_enaga"), 7),
            Map.entry(SNAIL, 7),
            Map.entry(cac("stag_beetle"), 8),
            Map.entry(cac("stick_bug"), 7),
            Map.entry(cac("weevil"), 7));

    /** Mobs whose native sleeping/resting flag is saved to NBT and is written by BB only (wild instances). */
    private static final Set<ResourceLocation> STALE_SLEEP_STATE = Set.of(
            cac("ferret"), cac("red_panda"), cac("dumbo_octopus"));

    private CrittersEcosystemBehaviorEvents() {}

    private static ResourceLocation cac(String path) {
        return new ResourceLocation(CAC, path);
    }

    public static void register() {
        MinecraftForge.EVENT_BUS.register(CrittersEcosystemBehaviorEvents.class);
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();
        if (!(entity instanceof PathfinderMob snail)) return;
        ResourceLocation typeId = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (typeId == null) return;

        attachSleepGoal(snail, typeId);
        clearStaleSleepState(snail, typeId);

        if (DRAGONFLY.equals(typeId)) {
            // CAC dragonfly goalSelector: Float0, FlyingTamablePanic1, Sit2, AvoidSpiders3, Melee4,
            // FollowOwner5, Tempt6, RandomFly7. Priority 3 ties the spider-avoid (benign) and sits
            // behind panic/sit; the goal itself never runs for a tamed dragonfly.
            if (snail.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemFlyingFearAvoidGoal)) {
                snail.goalSelector.addGoal(3, new EcosystemFlyingFearAvoidGoal(snail, 10.0D, 1.2D));
            }
            return;
        }
        if (!SNAIL.equals(typeId)) return;

        // CAC snail registers no targetSelector goals, so slot 1 is free (same as Naturalist's
        // snail). Exclude/callback are null, exactly as the Naturalist branch.
        if (snail.targetSelector.getAvailableGoals().stream()
                .noneMatch(g -> g.getGoal() instanceof EcosystemScavengeItemsGoal)) {
            snail.targetSelector.addGoal(1, new EcosystemScavengeItemsGoal(snail, null, null));
        }
        // CAC snail goalSelector: Float0, Panic1, Sit2, Breed3, Tempt4, FollowParent5,
        // FollowOwner6, DancingStroll7, Look8. Priority 6 sits strictly ahead of the stroll (7)
        // and behind sit/tempt/follow-parent; it only ties with FollowOwner (tamed only, and
        // tamed CAC snails never run this goal via EcosystemTameGuard).
        if (snail.goalSelector.getAvailableGoals().stream()
                .noneMatch(g -> g.getGoal() instanceof EcosystemFearAvoidGoal)) {
            snail.goalSelector.addGoal(6, new EcosystemFearAvoidGoal(snail, 10.0D, 1.1D, 1.4D));
        }
        // Egg laying (see CritterSnailEggEvents): only while the feature is active (toggle on, hatch
        // conversion on, Naturalist's egg block registered). Priority 5 never preempts panic/sit/breed/
        // tempt (strictly lower numbers win) and does take over owner-following, fear avoidance and
        // stroll while the snail is pregnant. canUse is a no-op for non-pregnant snails.
        if (CritterSnailEggEvents.isActive() && snail.goalSelector.getAvailableGoals().stream()
                .noneMatch(g -> g.getGoal() instanceof CacSnailLayEggGoal)) {
            snail.goalSelector.addGoal(5, new CacSnailLayEggGoal(snail, 1.0D));
        }
    }

    /**
     * FX-33: one {@link EcosystemSleepGoal} per CAC mob at the tabled priority (the native wander slot).
     * Attached for all 16 ids even when the id is in {@code sleepDisabledMobs()}: the goal checks the
     * config itself. The snail passes the pregnancy check so a pregnant snail never holds the sit pose
     * (CacSnailLayEggGoal refuses while it is set).
     */
    private static void attachSleepGoal(PathfinderMob mob, ResourceLocation typeId) {
        Integer priority = SLEEP_PRIORITY.get(typeId);
        if (priority == null) return;
        if (mob.goalSelector.getAvailableGoals().stream()
                .anyMatch(g -> g.getGoal() instanceof EcosystemSleepGoal)) {
            return;
        }
        Predicate<Mob> speciesBusy = SNAIL.equals(typeId) ? m -> CritterSnailEggEvents.isPregnant(m) : null;
        mob.goalSelector.addGoal(priority, new EcosystemSleepGoal(mob, speciesBusy));
    }

    /**
     * Ferret and red panda save a {@code Sleeping} flag, dumbo a {@code Resting} flag. For WILD instances BB
     * is the only writer of the sleeping flag, so a true value on join (saved while BB had the mob asleep)
     * is stale: no sleep goal is running yet on a freshly joined mob. Cleared through the adapter mixin
     * interface. A tamed or owned mob is never touched (native owner-bed sleep). A dumbo's native rest timer
     * is transient, so it would end by itself; it is cleared the same way for tidiness.
     */
    private static void clearStaleSleepState(PathfinderMob mob, ResourceLocation typeId) {
        if (!STALE_SLEEP_STATE.contains(typeId)) return;
        if (!(mob instanceof EcosystemSleepVisual visual)) return; // adapter mixin not applied
        if (mob instanceof TamableAnimal t && (t.isTame() || t.getOwnerUUID() != null)) return;
        if (CacSleepSync.isAsleep(mob)) return; // a running BB sleep (defensive: join is fired before any goal tick)
        try {
            if (visual.bb$isSleepVisual()) {
                visual.bb$setSleepVisual(false);
            }
        } catch (RuntimeException ignored) {
            // cosmetic cleanup; never break the join
        }
    }
}
