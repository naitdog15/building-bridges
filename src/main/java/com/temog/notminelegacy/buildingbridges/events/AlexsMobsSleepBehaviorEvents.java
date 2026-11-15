package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemSleepGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.sleep.CacSleepSync;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Attach site of the BB sleep cycle (FX-33 {@link EcosystemSleepGoal}) on the Alex's Mobs mobs that never sleep
 * natively: {@code alexsmobs:raccoon} and {@code alexsmobs:tasmanian_devil} (wave B2 of the AM/Nat sleep
 * treatment; same structure as {@link NaturalistSleepBehaviorEvents}). No Alex's Mobs imports: the mobs are
 * identified by registry id. Registered only when {@code alexsmobs} is loaded (see {@code BuildingBridges}).
 *
 * <p>One goal per id at a priority read from the class's own {@code registerGoals} (javap of alexsmobs-1.22.9
 * {@code m_8099_}, identical to the dev source), a dedup guard, and the goal re-reads its profile and config at every
 * decision boundary. Tamed mobs are refused by the goal itself ({@code EcosystemTameGuard} + vanilla
 * {@code isTame}): a tamed raccoon never BB-sleeps, so it never fights its owner's sit/follow/wander commands
 * (AM's raccoon keeps its own SITTING data and overrides {@code setOrderedToSit}; vanilla {@code isOrderedToSit}
 * stays false on it, so {@code isTame} is the guard that matters). Pre-emption by a higher goal counts as a wake
 * ({@code preemptCountsAsWake = true}, as in wave B1).
 *
 * <p>Priorities (ahead of wander and look; panic is reached through the damage wake):
 * <ul>
 *   <li>raccoon: Sit0, Breed1, RaccoonAIWash2, FollowOwner3, Float4, LeapAtTarget5, MeleeAttack6,
 *       AnimalAILootChests7, FollowParent8, RaccoonAIBeg9, AnimalAIPanicBaby10, StealFromVillagers11, Stroll12,
 *       DestroyTurtleEggs13, WanderRanged14, LookAtPlayer15, RandomLookAround15; BB EcosystemFearAvoid3, BB prey
 *       MeleeAttack4. Sleep = <b>7</b> (ties LootChests: neither pre-empts the other). Strictly ahead of
 *       RaccoonAIBeg (9), which would otherwise wake it whenever a player within 32 blocks holds any food.
 *       AnimalAIPanicBaby (10) is babies only, and babies never BB-sleep. Damage wakes the goal on its next tick,
 *       so panic still runs after a hit.</li>
 *   <li>tasmanian devil: Float0, MeleeAttack1, Tempt2, RandomStroll3, Breed4, LookAtPlayer5, RandomLookAround6;
 *       BB EcosystemFearAvoid0, BB AMTasmanianDevilHowlGoal2 (LOOK only), BB prey MeleeAttack2. Sleep = <b>2</b>.
 *       It is strictly ahead of RandomStroll, so a nap can start mid-stroll. It ties Tempt and the howl trigger,
 *       so a sleeping devil does not howl at a passing zombie. The noise or fear wake comes first, then it howls.</li>
 * </ul>
 *
 * <p>Species busy (never fall asleep / wake when it becomes true): babies of both (AM renders the young with a 0.5
 * global scale plus a 1.65x head, so the adult FK-checked pose is not valid for them: same rule as the B1 fawn);
 * a raccoon holding FOOD in its paw (it wants to wash and eat it first; non-food loot such as a stolen book does not
 * block sleep, and AM's {@code LayerRaccoonItem} then draws it at the tucked head); a devil in a Citadel animation
 * (mid-howl or mid-bite).
 *
 * <p><b>Wave 2</b> (AM gorilla, capuchin monkey, kangaroo, sugar glider, skunk, maned wolf, seal, warped toad; javap
 * alexsmobs-1.22.9 {@code m_8099_} = dev source). Native goals, BB-added goals, and the sleep slot:
 * <ul>
 *   <li>gorilla: Float0, SitWhenOrdered1, Melee2, FollowCaravan2, ChargeLooker3 (silverback, a player staring within
 *       20), Tempt4, RideParent4, ForageLeaves5, Breed5, WalkIdle6, LookAtPlayer7, RandomLook8. Sleep = <b>1</b>:
 *       GorillaAIFollowCaravan (2, MOVE) keeps running for as long as a non-silverback stays in its troop (its
 *       canContinueToUse only ends when the chain to the silverback breaks), so at any later slot a troop gorilla could
 *       never start a nap. At 1 the sleep replaces it (its stop() leaves the caravan; it rejoins after waking, within
 *       15 blocks). Melee (2) needs a target, which wakes the mob first; SitWhenOrdered (1, tie) is tamed-only.</li>
 *   <li>capuchin: Float1, Sit2, Melee3, Ranged3, Tempt4, FollowOwner6, Breed7, Stroll8; BB FearAvoid2. Sleep =
 *       <b>4</b> (ties Tempt, ahead of the stroll).</li>
 *   <li>kangaroo: Sit0, Melee1, Float2, FollowOwner2, Breed3, RideParent4, Tempt4, WanderRanged5; BB FearAvoid0.
 *       Sleep = <b>4</b> (ties Tempt, ahead of the wander).</li>
 *   <li>sugar glider: Float0, Sit1, FollowOwner2, Tempt3, Breed4, Glide5, Panic6, Wander7; BB FearAvoid2. Sleep =
 *       <b>3</b> (ties Tempt, ahead of the glide; the goal only starts on the ground, never wall-attached).</li>
 *   <li>skunk: Float0, Spray1, Panic1, Breed2, Tempt3, AvoidEntity3 (skunk_fears incl. players, 10 blocks), Stroll4;
 *       BB Repel2 (wolf/fox/bears, 8). Sleep = <b>3</b>: ties Avoid, so a sneaking player is not fled from in its
 *       sleep; the player wake (11) and fear wake (12) sit above Avoid's 10. A fox within 8 still pre-empts it
 *       through the repel goal (counts as a wake: the skunk wakes to spray).</li>
 *   <li>maned wolf: Float0, Panic1, Breed2, Tempt3, Stroll4, FollowParent5; BB FearAvoid2, prey Melee3. Sleep =
 *       <b>3</b>.</li>
 *   <li>seal: SealAIBask0 (MOVE+JUMP; AM sets basking 1 in 15 per tick on land), BreathAir1, Breed2, FindWater3
 *       (after ~1000 ticks ashore), LeaveWater3, HerdPanic4, Melee4/5, AvoidOrca9; BB FearAvoid3. Sleep = <b>-1</b>:
 *       the only slot that can start while the bask goal runs (an equal or later slot never replaces a running goal)
 *       and that FindWater cannot cut short. The seal adapter keeps basking off while asleep.</li>
 *   <li>warped toad: Sit0, TongueAttack1, FollowOwner2, FindWater3, LeaveWater3, Breed3, Tempt4, RandomSwim5,
 *       LeapRandomly6, Wander7. Sleep = <b>3</b>: ties FindWater, which wants water after 200 ticks ashore and would
 *       otherwise cut every nap short.</li>
 * </ul>
 * Wave-2 species busy: babies of all eight (AM renders them with a 1.35-1.75x head; same rule as B2); a gorilla
 * holding anything (it is eating); a spraying skunk; a dancing or shaking maned wolf. Tamed mobs never sleep (goal).
 * A mob carrying a passenger never sleeps (goal structural rule): a kangaroo with a joey, a gorilla mother with a
 * baby on her back. The kangaroo adapter refuses new passengers while asleep, so a joey cannot climb in mid-nap.
 *
 * <p><b>Wave 3a</b> (AM bison, gazelle, tusklin, anteater, gelada monkey, platypus; javap alexsmobs-1.22.9
 * {@code m_8099_} = dev source). All six extend {@code Animal} (none is tamable, so the tame rule never applies):
 * <ul>
 *   <li>bison: Float0, Melee1, PanicBaby3, Breed4, Tempt4, FollowParent5, ChargeFurthest6 (MOVE+LOOK, herd jostle),
 *       WanderRanged7, LookAtPlayer7, RandomLook7; targets AttackNearPlayers1 (3 blocks), HurtBy2, BB CalfDefense3.
 *       Sleep = <b>4</b> (ties Tempt, ahead of the jostle and the wander). The adapter keeps the sleeper's charge
 *       cooldown up so no herd mate picks it as a jostle partner.</li>
 *   <li>gazelle: Float0, HerdPanic1, Breed2, FollowParent4, Tempt4, WanderRanged5, LookAtPlayer6, RandomLook7; BB
 *       FearAvoid2 (10). Sleep = <b>4</b>.</li>
 *   <li>tusklin: Float1, MeleeNearby2 (needs a target), Ride3, PanicBaby4, Breed5, FollowParent6, WanderRanged7,
 *       LookAtPlayer8, RandomLook8; targets HurtBy1, NearestAttackable&lt;Player&gt;2 (hostile unless fed mushrooms).
 *       Sleep = <b>5</b> (ties Breed, ahead of the wander).</li>
 *   <li>anteater: Float1, Melee2 (needs a target), RaidNest3 (MoveToBlock, leafcutter nests), Breed4, RideParent5,
 *       Tempt6, WanderRanged7, LookAtPlayer8, RandomLook9; targets TargetItems1, HurtBy2, TargetAnts3. Sleep =
 *       <b>3</b>: ties the nest raid, which would otherwise pre-empt a nap whenever its ant cooldown ran out.</li>
 *   <li>gelada monkey: Float0, Melee1, ClearGrass2 (only after a player feeds it), HerdPanic3, FollowParent4,
 *       Breed5, Tempt6, Groom7, Stroll8, LookAtPlayer9, RandomLook10; BB FearAvoid1 (12). Sleep = <b>6</b> (ties
 *       Tempt, ahead of grooming and the stroll). AM has no troop-follow goal (only spawn grouping, herd panic and
 *       grooming), so nothing holds a sleeper's MOVE: it naps where it is and strolls back among the troop after
 *       waking. A groomer may still walk up and groom a sleeper.</li>
 *   <li>platypus: BreathAir0, FindWater1, LeaveWater1, Mate2/LayEgg2/Breed2, Panic3, Tempt3, Tempt5, Dig5,
 *       RandomSwim6, Stroll7; BB FearAvoid2 (10). Sleep = <b>1</b>: ties FindWater, which wants water after about
 *       1000 ticks ashore and would otherwise cut every nap short (the seal/toad lesson). Land only (profile).</li>
 * </ul>
 * Wave-3a species busy: babies of all six; a charging bison; a running (herd-bolting) gazelle; an anteater with an
 * ant on its tongue, an item in its paw, reared up or angry; a digging, sensing or egg-carrying platypus. A mother
 * carrying a baby (anteater) is a vehicle and does not sleep; a baby climbing on wakes her (goal structural rule).
 *
 * <p><b>Wave 3b/3c</b> (AM komodo dragon, emu, shoebill, anaconda, crocodile, caiman, orca; javap alexsmobs-1.22.9
 * {@code m_8099_} = dev source). The komodo, crocodile, caiman and orca extend {@code TamableAnimal}: a tamed one never
 * sleeps (goal tame rule; AM's crocodile/caiman keep their own SITTING data, vanilla {@code isOrderedToSit} stays false).
 * <ul>
 *   <li>komodo dragon: Float0, SitWhenOrdered1, Melee2, FollowOwner3, Jostle4 (MOVE+LOOK+TARGET, the rival shove),
 *       Tempt5, FleeAdult5 (babies only), Breed6, Stroll6, LookAtPlayer7, RandomLook8; targets OwnerHurtBy1,
 *       OwnerHurt2, HurtBy3, TargetItems4, NearestAttackable&lt;Komodo&gt;6 (hurt or baby), &lt;Player&gt;7,
 *       NearestTarget3D8. Sleep = <b>4</b> (ties the jostle, ahead of tempt, breed and stroll). The adapter keeps the
 *       sleeper's jostle cooldown up, so no rival picks it as a partner (same idea as the bison).</li>
 *   <li>emu: Float0, Melee1 (needs a target), HerdPanic2, Breed3, FollowParent4, Tempt4, WanderRanged5,
 *       LookAtPlayer6, RandomLook7. Sleep = <b>4</b>. HerdPanic (2) pre-empts = a wake, so the flock bolts together.</li>
 *   <li>shoebill: WadeSwimming0, Fish1 (MoveToBlock to the water edge whenever its fishing cooldown runs out),
 *       Melee3, FlightFlee4 (needs revengeCooldown: after a hit), Tempt5, Stroll6, Look7; BB FearAvoid0 (10). Sleep =
 *       <b>1</b>: ties the fishing goal, which would otherwise cut a nap every 60-120 s.</li>
 *   <li>anaconda: PanicBaby1, AIMelee2 (needs a target), FindWater3, LeaveWater3, Tempt4, Breed5, FollowParent6,
 *       WanderRanged7, SemiAquaticSwim8, Look9; BB FearAvoid1 (10). Sleep = <b>3</b>: ties FindWater (wants water
 *       after 1000 ticks ashore, the platypus lesson).</li>
 *   <li>crocodile: SitWhenOrdered0, Mate1, LayEgg1, BreathAir2, FindWater2, LeaveWater2, BB CrocodilianFlee3
 *       (AMCrocodileGripStateMixin, hippo within 10) and BB ReturnToNest3, CrocodileMelee4, Swim5, Look6/7; targets
 *       BB NestDefense0, HurtByNotBaby1, Owner2/3, Player4 (ambush hunter: EntityAINearestTarget3D, chance 80),
 *       LivingEntity tag5, Monster6 (tamed only), BB prey3/4 (duck, tortoise, deer). Sleep = <b>2</b>: ties FindWater
 *       (1000 ticks ashore) and LeaveWater (600 ticks afloat), so neither cuts a nap on the bank or in the shallows.
 *       The flee (3) cannot pre-empt; the fear wake (12) sits above its 10-block scan, so the croc wakes first and
 *       then flees. AM's random land basking (SITTING for 1000-1750 ticks) is held off by the adapter while asleep.</li>
 *   <li>caiman: SitWhenOrdered0, Mate1, LayEgg1, CaimanMelee2, BreathAir3, FollowOwnerWater4, Melee5, Tempt6,
 *       FindWater7, LeaveWater7, Bellow8 (in water only), Swim9, Stroll10, Look11; BB FearAvoid1 (10), BB
 *       ReturnToNest9. Sleep = <b>6</b>: ties Tempt (vanilla tempt reaches 10 blocks, past the 8-block player wake, so
 *       at 7 a player holding fish would end every nap inside AM's own distance), strictly ahead of FindWater/LeaveWater
 *       (7; FindWater also fires whenever its bellow cooldown is 0), the bellow, the swim, the stroll and the nest
 *       return.</li>
 *   <li>orca: BreathAir0, TryFindWater1, SwimWithPlayer2 (a swimming player within 24), RandomSwim4, Look4,
 *       LookAtPlayer5, Jump5, MeleeJump6, Melee6, FollowBoat8. Sleep = <b>2</b>: ties the swim-with-player goal (the
 *       player wake radius decides instead); BreathAir (0, air below 140 of 4800) and TryFindWater (1, beached)
 *       pre-empt = a wake, so it surfaces for air. AMOrcaSleepFloatMixin holds it still and level at its depth.</li>
 * </ul>
 * Wave-3b/3c species busy: babies of all seven (AM draws them with a 1.75x head / 0.35 body); a jostling komodo; a
 * flying shoebill; a strangling anaconda; a crocodile carrying or digging an egg, or stunned (shield block); a
 * caiman with an egg, holding a mob or bellowing. A crocodile gripping prey is a vehicle (structural rule). While
 * asleep the crocodile's player ambush, every NearestAttackableTargetGoal (incl. AM's EntityAINearestTarget3D
 * subclasses and the BB prey goals) and the item hunts are target-gated by the B2 gate mixins through
 * {@link #isBbAsleep}; HurtBy and the BB nest-defense target goals are not gated, so a hit or a nest raider wakes it.
 *
 * <p>No stale-state clear on join: the BB sleep visual of these two mobs is a non-persisted mixin flag, so a mob
 * saved mid-nap reloads awake.
 */
public final class AlexsMobsSleepBehaviorEvents {

    private static final String AM = "alexsmobs";
    public static final ResourceLocation RACCOON = new ResourceLocation(AM, "raccoon");
    public static final ResourceLocation TASMANIAN_DEVIL = new ResourceLocation(AM, "tasmanian_devil");
    // Wave 2
    public static final ResourceLocation GORILLA = new ResourceLocation(AM, "gorilla");
    public static final ResourceLocation CAPUCHIN_MONKEY = new ResourceLocation(AM, "capuchin_monkey");
    public static final ResourceLocation KANGAROO = new ResourceLocation(AM, "kangaroo");
    public static final ResourceLocation SUGAR_GLIDER = new ResourceLocation(AM, "sugar_glider");
    public static final ResourceLocation SKUNK = new ResourceLocation(AM, "skunk");
    public static final ResourceLocation MANED_WOLF = new ResourceLocation(AM, "maned_wolf");
    public static final ResourceLocation SEAL = new ResourceLocation(AM, "seal");
    public static final ResourceLocation WARPED_TOAD = new ResourceLocation(AM, "warped_toad");
    // Wave 3a
    public static final ResourceLocation BISON = new ResourceLocation(AM, "bison");
    public static final ResourceLocation GAZELLE = new ResourceLocation(AM, "gazelle");
    public static final ResourceLocation TUSKLIN = new ResourceLocation(AM, "tusklin");
    public static final ResourceLocation ANTEATER = new ResourceLocation(AM, "anteater");
    public static final ResourceLocation GELADA_MONKEY = new ResourceLocation(AM, "gelada_monkey");
    public static final ResourceLocation PLATYPUS = new ResourceLocation(AM, "platypus");
    // Wave 3b/3c
    public static final ResourceLocation KOMODO_DRAGON = new ResourceLocation(AM, "komodo_dragon");
    public static final ResourceLocation EMU = new ResourceLocation(AM, "emu");
    public static final ResourceLocation SHOEBILL = new ResourceLocation(AM, "shoebill");
    public static final ResourceLocation ANACONDA = new ResourceLocation(AM, "anaconda");
    public static final ResourceLocation CROCODILE = new ResourceLocation(AM, "crocodile");
    public static final ResourceLocation CAIMAN = new ResourceLocation(AM, "caiman");
    public static final ResourceLocation ORCA = new ResourceLocation(AM, "orca");

    /** Sleep goal priority per id (see the class comment for the native goal lists). */
    private static final Map<ResourceLocation, Integer> SLEEP_PRIORITY = Map.ofEntries(
            Map.entry(RACCOON, 7),
            Map.entry(TASMANIAN_DEVIL, 2),
            // Wave 2 (see the wave-2 paragraph of the class comment)
            Map.entry(GORILLA, 1),
            Map.entry(CAPUCHIN_MONKEY, 4),
            Map.entry(KANGAROO, 4),
            Map.entry(SUGAR_GLIDER, 3),
            Map.entry(SKUNK, 3),
            Map.entry(MANED_WOLF, 3),
            Map.entry(SEAL, -1),
            Map.entry(WARPED_TOAD, 3),
            // Wave 3a (see the wave-3a paragraph of the class comment)
            Map.entry(BISON, 4),
            Map.entry(GAZELLE, 4),
            Map.entry(TUSKLIN, 5),
            Map.entry(ANTEATER, 3),
            Map.entry(GELADA_MONKEY, 6),
            Map.entry(PLATYPUS, 1),
            // Wave 3b/3c (see the wave-3b/3c paragraph of the class comment)
            Map.entry(KOMODO_DRAGON, 4),
            Map.entry(EMU, 4),
            Map.entry(SHOEBILL, 0),
            Map.entry(ANACONDA, 3),
            Map.entry(CROCODILE, 2),
            Map.entry(CAIMAN, 6),
            Map.entry(ORCA, 2));

    /** Every id this class puts to sleep (the target gates act on exactly these). */
    private static final Set<ResourceLocation> SLEEPERS = Set.copyOf(SLEEP_PRIORITY.keySet());

    private AlexsMobsSleepBehaviorEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(AlexsMobsSleepBehaviorEvents.class);
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();
        if (!(entity instanceof PathfinderMob mob)) return;
        ResourceLocation typeId = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (typeId == null) return;
        Integer priority = SLEEP_PRIORITY.get(typeId);
        if (priority == null) return;
        if (mob.goalSelector.getAvailableGoals().stream()
                .anyMatch(g -> g.getGoal() instanceof EcosystemSleepGoal)) {
            return;
        }
        mob.goalSelector.addGoal(priority, new EcosystemSleepGoal(mob, speciesBusy(typeId), true));
    }

    @Nullable
    private static Predicate<Mob> speciesBusy(ResourceLocation typeId) {
        if (RACCOON.equals(typeId)) {
            return m -> m.isBaby() || RaccoonFood.holdsFood(m);
        }
        if (TASMANIAN_DEVIL.equals(typeId)) {
            return m -> m.isBaby() || citadelAnimationRunning(m);
        }
        // Wave 2. Deliberately NOT the devil's "any Citadel animation" rule: the gorilla (chest pound), capuchin
        // (head tilt) and kangaroo (eat grass) start idle animations at random every few seconds; their adapters
        // hold those off while asleep instead (AM*SleepStateMixin), and attack animations come with a target, which
        // wakes the mob through combat_target.
        if (GORILLA.equals(typeId)) {
            return m -> m.isBaby() || !m.getMainHandItem().isEmpty(); // eating (AM forces a sit while it eats)
        }
        if (SKUNK.equals(typeId)) {
            return m -> m.isBaby() || W2Busy.skunkSpraying(m);
        }
        if (MANED_WOLF.equals(typeId)) {
            return m -> m.isBaby() || W2Busy.manedWolfBusy(m);
        }
        if (CAPUCHIN_MONKEY.equals(typeId) || KANGAROO.equals(typeId) || SUGAR_GLIDER.equals(typeId)
                || SEAL.equals(typeId) || WARPED_TOAD.equals(typeId)) {
            return Mob::isBaby;
        }
        // Wave 3a. Same rule as wave 2: idle animations are held off by the adapters (AM*SleepStateMixin), not
        // treated as busy.
        if (BISON.equals(typeId)) {
            return m -> m.isBaby() || W3aBusy.bisonCharging(m);
        }
        if (GAZELLE.equals(typeId)) {
            return m -> m.isBaby() || W3aBusy.gazelleRunning(m);
        }
        if (ANTEATER.equals(typeId)) {
            return m -> m.isBaby() || W3aBusy.anteaterBusy(m);
        }
        if (PLATYPUS.equals(typeId)) {
            return m -> m.isBaby() || W3aBusy.platypusBusy(m);
        }
        if (TUSKLIN.equals(typeId) || GELADA_MONKEY.equals(typeId)) {
            return Mob::isBaby;
        }
        // Wave 3b/3c. Same rule: idle animations and AM's random basking are held off by the adapters
        // (AM*SleepStateMixin), not treated as busy.
        if (KOMODO_DRAGON.equals(typeId)) {
            return m -> m.isBaby() || W3bcBusy.komodoJostling(m);
        }
        if (SHOEBILL.equals(typeId)) {
            return m -> m.isBaby() || W3bcBusy.shoebillFlying(m);
        }
        if (ANACONDA.equals(typeId)) {
            return m -> m.isBaby() || W3bcBusy.anacondaStrangling(m);
        }
        if (CROCODILE.equals(typeId)) {
            return m -> m.isBaby() || W3bcBusy.crocodileBusy(m);
        }
        if (CAIMAN.equals(typeId)) {
            return m -> m.isBaby() || W3bcBusy.caimanBusy(m);
        }
        if (EMU.equals(typeId) || ORCA.equals(typeId)) {
            return Mob::isBaby;
        }
        return null;
    }

    /**
     * True while a Citadel one-shot animation (howl, bite) plays. Citadel's {@code IAnimatedEntity} is referenced
     * only from a nested holder that loads when this predicate first runs; this class is registered only when AM
     * is loaded, and Citadel is AM's hard dependency.
     */
    private static boolean citadelAnimationRunning(Mob m) {
        return CitadelAnim.running(m);
    }

    /**
     * True while the raccoon holds FOOD in its paw: it then wants to wash and eat it (AM's own eat timer or
     * RaccoonAIWash), so it should finish that first. Non-food loot (a book or tool stolen from a villager by
     * AIStealFromVillagers) is never eaten and nothing ever replaces it, so it must not block sleep: such a raccoon
     * sleeps with its loot (AM's LayerRaccoonItem then draws it at the tucked head, as for an awake raccoon carrying
     * it). AM-only reference kept in this holder (same pattern as {@link CitadelAnim}).
     */
    private static final class RaccoonFood {
        static boolean holdsFood(Mob m) {
            net.minecraft.world.item.ItemStack held = m.getMainHandItem();
            return !held.isEmpty() && com.github.alexthe666.alexsmobs.entity.EntityRaccoon.isRaccoonFood(held);
        }
    }

    /** Wave-2 AM-only checks, in a holder like {@link RaccoonFood} (loads on first use, AM is present then). */
    private static final class W2Busy {
        static boolean skunkSpraying(Mob m) {
            return m instanceof com.github.alexthe666.alexsmobs.entity.EntitySkunk s && s.getSprayTime() > 0;
        }

        static boolean manedWolfBusy(Mob m) {
            return m instanceof com.github.alexthe666.alexsmobs.entity.EntityManedWolf w
                    && (w.isDancing() || w.isShaking());
        }
    }

    /** Wave-3a AM-only checks, in a holder like {@link W2Busy} (loads on first use, AM is present then). */
    private static final class W3aBusy {
        /** Mid-charge (a jostle with a herd mate, or at a target): finish it first. */
        static boolean bisonCharging(Mob m) {
            return m instanceof com.github.alexthe666.alexsmobs.entity.EntityBison b && b.isCharging();
        }

        /** The herd bolts after any gazelle within 15 blocks is hurt (revengeCooldown spread in hurt()). */
        static boolean gazelleRunning(Mob m) {
            return m instanceof com.github.alexthe666.alexsmobs.entity.EntityGazelle g && g.isRunning();
        }

        /** Eating (ant on the tongue or an insect item in the paw), reared up, or angry. */
        static boolean anteaterBusy(Mob m) {
            if (!(m instanceof com.github.alexthe666.alexsmobs.entity.EntityAnteater a)) return false;
            return a.hasAntOnTongue() || !a.getMainHandItem().isEmpty() || a.isStanding() || a.isAngry();
        }

        /** Digging in the river bed, sensing (fed a chargeable), or carrying an egg it wants to lay. */
        static boolean platypusBusy(Mob m) {
            return m instanceof com.github.alexthe666.alexsmobs.entity.EntityPlatypus p
                    && (p.isDigging() || p.isSensing() || p.hasEgg());
        }
    }

    /** Wave-3b/3c AM-only checks, in a holder like {@link W3aBusy} (loads on first use, AM is present then). */
    private static final class W3bcBusy {
        /** Mid-shove with a rival (KomodoDragonAIJostle): finish it first. */
        static boolean komodoJostling(Mob m) {
            return m instanceof com.github.alexthe666.alexsmobs.entity.EntityKomodoDragon k && k.isJostling();
        }

        /** In the air (its flight flee after a hit, or landing): the goal only starts on the ground anyway. */
        static boolean shoebillFlying(Mob m) {
            return m instanceof com.github.alexthe666.alexsmobs.entity.EntityShoebill s && s.isFlying();
        }

        /** Coiled round prey. */
        static boolean anacondaStrangling(Mob m) {
            return m instanceof com.github.alexthe666.alexsmobs.entity.EntityAnaconda a && a.isStrangling();
        }

        /** Carrying an egg it wants to lay, digging the nest, or stunned after biting a shield. */
        static boolean crocodileBusy(Mob m) {
            return m instanceof com.github.alexthe666.alexsmobs.entity.EntityCrocodile c
                    && (c.hasEgg() || c.isDigging() || c.getStunTicks() > 0);
        }

        /** Carrying an egg, holding a mob in its jaws, or bellowing. */
        static boolean caimanBusy(Mob m) {
            return m instanceof com.github.alexthe666.alexsmobs.entity.EntityCaiman c
                    && (c.hasEgg() || c.getHeldMobId() != -1 || c.isBellowing());
        }
    }

    private static final class CitadelAnim {
        static boolean running(Mob m) {
            if (m instanceof com.github.alexthe666.citadel.animation.IAnimatedEntity a) {
                return a.getAnimation() != null
                        && a.getAnimation() != com.github.alexthe666.citadel.animation.IAnimatedEntity.NO_ANIMATION;
            }
            return false;
        }
    }

    /**
     * True for a mob of this class's ids (B2 raccoon / devil, wave-2 gorilla, capuchin, kangaroo, sugar glider, skunk,
     * maned wolf, seal, warped toad) that BB's sleep goal has asleep right now (server side). Used by the target gates
     * so a sleeping one does not acquire new prey or walk to a dropped item.
     * Cheap: one id-set lookup first (false for nearly every mob), then the type check.
     */
    public static boolean isBbAsleep(@Nullable Mob mob) {
        if (mob == null || !CacSleepSync.isAsleep(mob)) return false;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        return id != null && SLEEPERS.contains(id);
    }
}
