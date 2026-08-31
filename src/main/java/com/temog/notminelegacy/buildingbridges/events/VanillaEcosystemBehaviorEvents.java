package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemFearAvoidGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemPreyHuntGoal;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.GlowSquid;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cod;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Dolphin;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.Ocelot;
import net.minecraft.world.entity.animal.Panda;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.PolarBear;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Salmon;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.entity.animal.TropicalFish;
import net.minecraft.world.entity.animal.Turtle;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.frog.Tadpole;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.horse.Mule;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Attach site for the ecosystem-data-driven behaviour goals on plain vanilla entities
 * (2026-07-12 vanilla wildlife extension — see the ecosystem tree full-roster memory note).
 *
 * <p>Every goal added here reads its parameters live from {@code EcosystemLoader}, so each goal
 * no-ops via its own {@code canUse()} whenever the species' JSON lacks the relevant section
 * (or has no ecosystem spec at all — see {@link EcosystemFearAvoidGoal}'s own javadoc). Species
 * selection is the data, not this class. Registered unconditionally (no {@code ModList} gate) —
 * every entity referenced below is {@code net.minecraft.world.entity.*}, always on the classpath
 * regardless of which compat mods are installed (see {@code BuildingBridges}). All goals are
 * added server-side on join with per-goal dedup guards (dimension travel re-fires this event on
 * the same entity instance).
 */
public final class VanillaEcosystemBehaviorEvents {

    private VanillaEcosystemBehaviorEvents() {}

    // EcosystemFearAvoidGoal constructor tuning mirrors AMCatfishBridgeMixin's AvoidEntityGoal —
    // the first working fears consumer in the codebase — as the reference point, same convention
    // as AMEcosystemBehaviorEvents/NaturalistEcosystemBehaviorEvents.
    private static final double FEAR_MAX_DIST = 10.0D;
    private static final double FEAR_WALK_SPEED = 1.1D;
    private static final double FEAR_SPRINT_SPEED = 1.4D;

    // EcosystemPreyHuntGoal scan range — matches the ~10-block radius vanilla's own
    // NearestAttackableTargetGoal already uses for Fox/Ocelot/PolarBear's native hunt goals.
    private static final int HUNT_SCAN_RANGE = 10;

    public static void register() {
        MinecraftForge.EVENT_BUS.register(VanillaEcosystemBehaviorEvents.class);
    }

    /**
     * Attaches {@link EcosystemFearAvoidGoal} to {@code mob}'s goalSelector at {@code priority},
     * with the standard dedup guard (dimension travel re-fires {@link EntityJoinLevelEvent} on
     * the same entity instance). No-ops harmlessly for any mob whose spec has no {@code fears}
     * entries, no spec at all, or a non-flee {@code defense_response} — see that class's javadoc.
     */
    private static void attachFearGoal(PathfinderMob mob, int priority) {
        if (mob.goalSelector.getAvailableGoals().stream()
                .noneMatch(g -> g.getGoal() instanceof EcosystemFearAvoidGoal)) {
            mob.goalSelector.addGoal(priority,
                    new EcosystemFearAvoidGoal(mob, FEAR_MAX_DIST, FEAR_WALK_SPEED, FEAR_SPRINT_SPEED));
        }
    }

    /**
     * Attaches {@link EcosystemPreyHuntGoal} to {@code mob}'s targetSelector at {@code priority},
     * with the same dedup guard as {@link #attachFearGoal}. No-ops harmlessly for any mob whose
     * spec has no {@code small_prey}/{@code large_prey} entries — see that class's javadoc.
     */
    private static void attachHuntGoal(PathfinderMob mob, int priority) {
        if (mob.targetSelector.getAvailableGoals().stream()
                .noneMatch(g -> g.getGoal() instanceof EcosystemPreyHuntGoal)) {
            mob.targetSelector.addGoal(priority, new EcosystemPreyHuntGoal(mob, HUNT_SCAN_RANGE));
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();

        if (entity instanceof Rabbit rabbit) {
            attachFearGoal(rabbit, 7);

        } else if (entity instanceof Chicken chicken) {
            attachFearGoal(chicken, 7);
            // Priority 1: Chicken.registerGoals() adds ZERO targetSelector goals natively
            // (chickens never fight back), so any priority is free — 1 matches the codebase's
            // usual "item/target goal claims the low slot" convention (AM's CreatureAITargetItems,
            // Naturalist Snail's EcosystemScavengeItemsGoal).
            attachHuntGoal(chicken, 1);

        // MushroomCow extends Cow, so it must be checked first or its branch is unreachable
        // (identical attach args today, but keep the branches honest for future divergence).
        } else if (entity instanceof MushroomCow mooshroom) {
            attachFearGoal(mooshroom, 7);

        } else if (entity instanceof Cow cow) {
            attachFearGoal(cow, 7);

        } else if (entity instanceof Pig pig) {
            attachFearGoal(pig, 7);

        } else if (entity instanceof Sheep sheep) {
            attachFearGoal(sheep, 7);

        } else if (entity instanceof Goat goat) {
            attachFearGoal(goat, 7);

        } else if (entity instanceof Llama llama) {
            attachFearGoal(llama, 7);

        } else if (entity instanceof Donkey donkey) {
            attachFearGoal(donkey, 7);

        } else if (entity instanceof Mule mule) {
            attachFearGoal(mule, 7);

        } else if (entity instanceof Horse horse) {
            attachFearGoal(horse, 7);

        } else if (entity instanceof Wolf wolf) {
            attachFearGoal(wolf, 6);

        } else if (entity instanceof Fox fox) {
            attachFearGoal(fox, 6);
            // Priority 7: Fox's native targetSelector occupies 3 (DefendTrustedTargetGoal) and
            // 4/6 (landTargetGoal/turtleEggTargetGoal/fishTargetGoal, variant-dependent, added
            // lazily in setTargetGoals() on spawn) — strictly after the highest native slot (6)
            // so this never preempts or ties with a live native fox hunt goal.
            attachHuntGoal(fox, 7);

        } else if (entity instanceof Cat cat) {
            // Priority 8 ties with the native CatAvoidEntityGoal<Player>/<AbstractSkeleton> slot
            // (also 8) — harmless per the codebase's tie convention (see AMEcosystemBehaviorEvents'
            // EntityTasmanianDevil/EntitySeal branches).
            attachFearGoal(cat, 8);
            // Priority 2: Cat's native targetSelector is both priority 1 (NonTameRandomTargetGoal
            // for Rabbit and for baby Turtle) — strictly after so a real predator hunt never
            // contends with the native untamed-cat prey goals.
            attachHuntGoal(cat, 2);

        } else if (entity instanceof Ocelot ocelot) {
            attachFearGoal(ocelot, 6);
            // Priority 2: Ocelot's native targetSelector is priority 1 (NearestAttackableTargetGoal
            // for Chicken and for baby Turtle) — strictly after.
            attachHuntGoal(ocelot, 2);

        } else if (entity instanceof PolarBear polarBear) {
            attachFearGoal(polarBear, 6);
            // Priority 6: PolarBear's native targetSelector occupies 1-5 (HurtByTarget,
            // AttackPlayers, angry-Player NearestAttackableTargetGoal, Fox NearestAttackableTargetGoal,
            // ResetUniversalAngerTarget) — strictly after the highest native slot (5).
            attachHuntGoal(polarBear, 6);

        } else if (entity instanceof Panda panda) {
            attachFearGoal(panda, 7);

        } else if (entity instanceof Bat) {
            // No goal attached: Bat extends AmbientCreature -> Mob directly (NOT PathfinderMob),
            // so it cannot satisfy EcosystemFearAvoidGoal's PathfinderMob constructor parameter —
            // vanilla's own AvoidEntityGoal (which this class wraps) has the identical
            // PathfinderMob requirement. A bespoke non-AvoidEntityGoal flee implementation for
            // bats is out of scope for this data-driven attach-site pass; documented here rather
            // than silently dropped from the design list.

        } else if (entity instanceof Turtle turtle) {
            attachFearGoal(turtle, 7);

        } else if (entity instanceof Frog frog) {
            attachFearGoal(frog, 6);

        } else if (entity instanceof Axolotl axolotl) {
            attachFearGoal(axolotl, 7);

        } else if (entity instanceof Salmon salmon) {
            attachFearGoal(salmon, 8);

        } else if (entity instanceof Cod cod) {
            attachFearGoal(cod, 8);

        } else if (entity instanceof TropicalFish tropicalFish) {
            attachFearGoal(tropicalFish, 8);

        } else if (entity instanceof Pufferfish pufferfish) {
            attachFearGoal(pufferfish, 8);

        } else if (entity instanceof GlowSquid glowSquid) {
            // GlowSquid extends Squid, so this branch must precede the plain Squid branch below
            // (an if/else-if chain — the more specific subtype needs its own branch, since
            // GlowSquid would otherwise never be reached if Squid were checked first).
            attachFearGoal(glowSquid, 8);

        } else if (entity instanceof Squid squid) {
            attachFearGoal(squid, 8);

        } else if (entity instanceof Dolphin dolphin) {
            attachFearGoal(dolphin, 6);
            // Priority 2: Dolphin's native targetSelector is priority 1 only
            // (HurtByTargetGoal<Guardian>) — strictly after.
            attachHuntGoal(dolphin, 2);

        } else if (entity instanceof Parrot parrot) {
            attachFearGoal(parrot, 7);

        } else if (entity instanceof Bee bee) {
            attachFearGoal(bee, 8);

        } else if (entity instanceof Tadpole tadpole) {
            attachFearGoal(tadpole, 8);
        }
    }
}
