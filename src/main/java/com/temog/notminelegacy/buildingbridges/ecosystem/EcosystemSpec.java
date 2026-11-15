package com.temog.notminelegacy.buildingbridges.ecosystem;

import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Immutable, pre-resolved relationship spec for a single mob type.
 *
 * All sets hold direct {@link EntityType} references built at data-pack reload time.
 * Runtime checks are a single {@link java.util.HashSet#contains} call — no tag registry
 * indirection, no string parsing.
 *
 * Unknown entity types (optional mods not installed) are silently dropped during load,
 * so specs may safely reference AM, Naturalist, etc. without making them hard deps.
 *
 * JSON fields:
 *   small_prey    — entities temper 1-2 bears will hunt (e.g. rabbit)
 *   large_prey    — entities only temper 3+ bears will hunt (e.g. capybara, catfish)
 *   water_prey    — entities this mob hunts specifically in water (fish, aquatic creatures)
 *   threats       — entities this mob aggros on sight unconditionally (apex predators).
 *                   Entries may also be objects ({@code {"id","condition","range"}}) — the id
 *                   still lands in the threats set, and the qualifier is exposed via
 *                   {@link #getThreatCondition} so a consumer can scope the aggro
 *                   (e.g. hippo territoriality gated on the target being in water).
 *   young_threats — additional entities this mob aggros on sight ONLY when young of this species are nearby
 *   neutral       — species never raided, hunted, or aggroed (own kind, allies, and mobs the
 *                   entity refuses to pick fights with — e.g. a bear leaving creepers/endermen alone)
 *   fears         — species this mob will actively flee from
 *   juvenile_prey — prey hunted ONLY while the target {@code isBaby()} (shoebill vs baby
 *                   crocodilians, orca vs whale calves); the same id may appear in fears for
 *                   its adult form without contradiction
 *   air_prey      — prey hunted on the wing (aerial insectivores); consumers should gate on
 *                   the target being airborne, mirroring how water_prey is gated on water
 *   toxic_prey    — prey this mob will still catch and eat (it doesn't "know" any better) but
 *                   that should apply a harmless-but-unpleasant status effect to the predator
 *                   afterward — real chemically-defended prey (firefly lucibufagin) eaten by a
 *                   predator with no learned aversion. Orthogonal to the other prey sets: a type
 *                   only actually gets hunted if it's ALSO listed in one of those (e.g. air_prey);
 *                   this list only flags "and it's toxic when you do"
 *   mobbing_targets — species this mob harasses as a flock to drive off (corvid mobbing):
 *                   neither hunted, feared, nor sight-aggroed to the death
 *   repels        — species this mob actively drives away (clears target + flee nudge)
 *                   without hunting or fleeing itself (skunk spray, devil howl)
 *   symbiotes     — species allowed to perch on / linger against this mob without triggering
 *                   wake or disturbance logic (oxpecker-style grooming)
 *   nest_raiders  — documented egg predators the nest-defense goals should acquire
 *                   preemptively at full range (young_threats can't express egg-block broods)
 *   scavenge_targets — species this mob displaces from a carcass or dropped meat rather than
 *                   killing outright (lion kleptoparasitism)
 *   wounded_prey  — health-gated opportunistic hunting (see {@link WoundedPrey})
 *   defense_response — how this mob reacts to entries in its fears list: {@code "flee"}
 *                   (default), {@code "withdraw"}/{@code "armor"} (shell up in place),
 *                   {@code "stand"} (no reaction)
 *   defensive_kick — one-shot defensive melee counter for cornered prey (see {@link DefensiveKick})
 *   defensive_contact_effect — status effect applied to an attacker on hurt (see
 *                   {@link DefensiveContactEffect}; platypus venom spur)
 *   retaliation   — NeutralMob-style provoked defense (see {@link Retaliation}; boar sounder)
 *   scavenge_items — dropped-item foraging for decomposers (see {@link ScavengeItems})
 *   herbivore_food_targets — optional block-food section for herbivores (see
 *                   {@link HerbivoreFoodTargets}); consumed by a per-mob foraging goal
 *   sleep_cycle   — optional rest schedule + shelter + wake rules + sleep sound tuning (see
 *                   {@link SleepCycle}); consumed by the generic sleep goal. Absent = no BB sleep
 *                   behaviour for that mob. A malformed section is dropped by the loader without
 *                   affecting the rest of the profile.
 *
 * Everything beyond the original seven relationship sets is DATA-FIRST: parsed and stored so
 * future consuming goals can read it, harmless while no consumer exists.
 */
public final class EcosystemSpec {

    /** defense_response: flee from fears (default — today's implied behaviour). */
    public static final String RESPONSE_FLEE     = "flee";
    /** defense_response: withdraw into shell/armor in place instead of fleeing. */
    public static final String RESPONSE_WITHDRAW = "withdraw";
    /** defense_response: synonym family of withdraw for armored mobs. */
    public static final String RESPONSE_ARMOR    = "armor";
    /** defense_response: no reaction to fears at all. */
    public static final String RESPONSE_STAND    = "stand";

    /** Entities temper 1-2 (and higher) mobs will opportunistically hunt on land. */
    public final Set<EntityType<?>> smallPrey;

    /** Entities only temper 3+ mobs will hunt on land (too dangerous for timid mobs). */
    public final Set<EntityType<?>> largePrey;

    /** Entities this mob hunts specifically in water (fish, aquatic creatures). */
    public final Set<EntityType<?>> waterPrey;

    /** Entities this mob aggros on sight without provocation (always active). */
    public final Set<EntityType<?>> threats;

    /**
     * Additional entities this mob aggros on only when calves/young are nearby.
     * Represents protective parent behaviour — wolves, scavengers, smaller predators
     * that wouldn't trigger aggro normally but are chased away near offspring.
     */
    public final Set<EntityType<?>> youngThreats;

    /**
     * Species this entity treats as neutral — never hunted, raided for food, or aggroed on sight.
     * Holds own species + allied species (e.g. other bears) plus any mobs the entity deliberately
     * leaves alone (e.g. a bear never picking fights with creepers or endermen).
     */
    public final Set<EntityType<?>> neutral;

    /** Species this entity will flee from. */
    public final Set<EntityType<?>> fears;

    /** Prey hunted ONLY while the target {@code isBaby()} — adult forms may sit in fears. */
    public final Set<EntityType<?>> juvenilePrey;

    /** Prey hunted on the wing — consumers gate on the target being airborne. */
    public final Set<EntityType<?>> airPrey;

    /**
     * Prey that's still hunted normally (per whichever other prey set lists it) but should
     * apply a harmless status effect to the predator on consumption — the predator has no
     * learned aversion to catch this chemically-defended prey.
     */
    public final Set<EntityType<?>> toxicPrey;

    /** Species mobbed (flock harassment, non-lethal) rather than hunted or feared. */
    public final Set<EntityType<?>> mobbingTargets;

    /** Species this mob drives away (target-clear + flee nudge) without engaging. */
    public final Set<EntityType<?>> repels;

    /** Species whitelisted from wake/disturbance logic (oxpecker-style groomers). */
    public final Set<EntityType<?>> symbiotes;

    /** Documented egg predators, acquired preemptively by nest-defense goals. */
    public final Set<EntityType<?>> nestRaiders;

    /** Species displaced from carcasses/dropped meat rather than killed (kleptoparasitism). */
    public final Set<EntityType<?>> scavengeTargets;

    /**
     * Per-threat qualifiers for object-form {@code threats} entries. A type present in
     * {@link #threats} but absent here keeps today's unconditional sight-aggro meaning.
     */
    public final Map<EntityType<?>, ThreatCondition> threatConditions;

    /** Health-gated opportunistic hunting, or null when the JSON omits the section. */
    @Nullable
    public final WoundedPrey woundedPrey;

    /** One of the {@code RESPONSE_*} constants; {@link #RESPONSE_FLEE} when absent. */
    public final String defenseResponse;

    /** Defensive kick parameters, or null when the JSON omits the section. */
    @Nullable
    public final DefensiveKick defensiveKick;

    /** On-hurt contact effect, or null when the JSON omits the section (or the effect id is unknown). */
    @Nullable
    public final DefensiveContactEffect defensiveContactEffect;

    /** Provoked-retaliation parameters, or null when the JSON omits the section. */
    @Nullable
    public final Retaliation retaliation;

    /** Dropped-item scavenging parameters, or null when the JSON omits the section. */
    @Nullable
    public final ScavengeItems scavengeItems;

    /**
     * Block-based food targets for herbivores, or null when the JSON omits the section.
     * Null means "this mob has no data-driven block foraging" — consuming goals must
     * treat null (and {@link HerbivoreFoodTargets#isEmpty()}) as a no-op.
     */
    @Nullable
    public final HerbivoreFoodTargets herbivoreFoodTargets;

    /**
     * Rest schedule / shelter / wake rules / sleep sounds, or null when the JSON omits the
     * section (or the loader rejected it as malformed). Null means "no BB sleep behaviour".
     */
    @Nullable
    public final SleepCycle sleepCycle;

    private EcosystemSpec(Builder b) {
        this.smallPrey        = Collections.unmodifiableSet(b.smallPrey);
        this.largePrey        = Collections.unmodifiableSet(b.largePrey);
        this.waterPrey        = Collections.unmodifiableSet(b.waterPrey);
        this.threats          = Collections.unmodifiableSet(b.threats);
        this.youngThreats     = Collections.unmodifiableSet(b.youngThreats);
        this.neutral          = Collections.unmodifiableSet(b.neutral);
        this.fears            = Collections.unmodifiableSet(b.fears);
        this.juvenilePrey     = Collections.unmodifiableSet(b.juvenilePrey);
        this.airPrey          = Collections.unmodifiableSet(b.airPrey);
        this.toxicPrey        = Collections.unmodifiableSet(b.toxicPrey);
        this.mobbingTargets   = Collections.unmodifiableSet(b.mobbingTargets);
        this.repels           = Collections.unmodifiableSet(b.repels);
        this.symbiotes        = Collections.unmodifiableSet(b.symbiotes);
        this.nestRaiders      = Collections.unmodifiableSet(b.nestRaiders);
        this.scavengeTargets  = Collections.unmodifiableSet(b.scavengeTargets);
        this.threatConditions = Collections.unmodifiableMap(b.threatConditions);
        this.woundedPrey      = b.woundedPrey;
        this.defenseResponse  = b.defenseResponse;
        this.defensiveKick    = b.defensiveKick;
        this.defensiveContactEffect = b.defensiveContactEffect;
        this.retaliation      = b.retaliation;
        this.scavengeItems    = b.scavengeItems;
        this.herbivoreFoodTargets   = b.herbivoreFoodTargets;
        this.sleepCycle       = b.sleepCycle;
    }

    /** True if this entity is in the small-prey set (temper 1+ mobs will hunt it). */
    public boolean isSmallPrey(EntityType<?> type)  { return smallPrey.contains(type); }

    /** True if this entity is in the large-prey set (temper 3+ mobs will hunt it on land). */
    public boolean isLargePrey(EntityType<?> type)  { return largePrey.contains(type); }

    /** True if this entity is in either land-prey set. */
    public boolean isAnyPrey(EntityType<?> type)    { return smallPrey.contains(type) || largePrey.contains(type); }

    /** True if this entity is aquatic prey (hunted in water). */
    public boolean isWaterPrey(EntityType<?> type)  { return waterPrey.contains(type); }

    /** True if this entity is a sight-aggro threat (always active). */
    public boolean isThreat(EntityType<?> type)     { return threats.contains(type); }

    /** True if this entity is a young-protection threat (only active when this mob's young are nearby). */
    public boolean isYoungThreat(EntityType<?> type) { return youngThreats.contains(type); }

    /** True if this entity is neutral to this mob — never hunted, raided, or aggroed on sight. */
    public boolean isNeutral(EntityType<?> type)    { return neutral.contains(type); }

    /** True if this entity is something this mob fears. */
    public boolean isFear(EntityType<?> type)       { return fears.contains(type); }

    /** True if this entity is prey only in its baby form (consumers must also check {@code isBaby()}). */
    public boolean isJuvenilePrey(EntityType<?> type) { return juvenilePrey.contains(type); }

    /** True if this entity is hunted on the wing (consumers must also check it is airborne). */
    public boolean isAirPrey(EntityType<?> type)    { return airPrey.contains(type); }

    /** True if eating this entity should apply a harmless status effect to the predator. */
    public boolean isToxicPrey(EntityType<?> type)  { return toxicPrey.contains(type); }

    /** True if this entity gets flock-mobbed (harassed, never engaged lethally). */
    public boolean isMobbingTarget(EntityType<?> type) { return mobbingTargets.contains(type); }

    /** True if this entity is actively driven away (repelled) by this mob. */
    public boolean isRepelTarget(EntityType<?> type) { return repels.contains(type); }

    /** True if this entity may perch on / linger against this mob without disturbing it. */
    public boolean isSymbiote(EntityType<?> type)   { return symbiotes.contains(type); }

    /** True if this entity is a documented nest raider (preemptive nest-defense target). */
    public boolean isNestRaider(EntityType<?> type) { return nestRaiders.contains(type); }

    /** True if this entity is displaced from carcasses rather than hunted. */
    public boolean isScavengeTarget(EntityType<?> type) { return scavengeTargets.contains(type); }

    /**
     * Qualifier for an object-form threats entry, or null when the threat (if listed at all)
     * is unconditional. Consumers ignoring this map keep today's unconditional semantics.
     */
    @Nullable
    public ThreatCondition getThreatCondition(EntityType<?> type) { return threatConditions.get(type); }

    /** True if both land-prey sets are empty (no land-hunting goals should fire). */
    public boolean hasNoPrey() { return smallPrey.isEmpty() && largePrey.isEmpty(); }

    /** True if the water-prey set is empty (fish hunt goal should skip live-fish scan). */
    public boolean hasNoWaterPrey() { return waterPrey.isEmpty(); }

    // ------------------------------------------------------------------ //
    //  Builder — the loader is the only constructor call site              //
    // ------------------------------------------------------------------ //

    /** Mutable assembly buffer; every field defaults to "section absent". */
    public static final class Builder {
        public Set<EntityType<?>> smallPrey       = Set.of();
        public Set<EntityType<?>> largePrey       = Set.of();
        public Set<EntityType<?>> waterPrey       = Set.of();
        public Set<EntityType<?>> threats         = Set.of();
        public Set<EntityType<?>> youngThreats    = Set.of();
        public Set<EntityType<?>> neutral         = Set.of();
        public Set<EntityType<?>> fears           = Set.of();
        public Set<EntityType<?>> juvenilePrey    = Set.of();
        public Set<EntityType<?>> airPrey         = Set.of();
        public Set<EntityType<?>> toxicPrey       = Set.of();
        public Set<EntityType<?>> mobbingTargets  = Set.of();
        public Set<EntityType<?>> repels          = Set.of();
        public Set<EntityType<?>> symbiotes       = Set.of();
        public Set<EntityType<?>> nestRaiders     = Set.of();
        public Set<EntityType<?>> scavengeTargets = Set.of();
        public Map<EntityType<?>, ThreatCondition> threatConditions = Map.of();
        @Nullable public WoundedPrey woundedPrey = null;
        public String defenseResponse = RESPONSE_FLEE;
        @Nullable public DefensiveKick defensiveKick = null;
        @Nullable public DefensiveContactEffect defensiveContactEffect = null;
        @Nullable public Retaliation retaliation = null;
        @Nullable public ScavengeItems scavengeItems = null;
        @Nullable public HerbivoreFoodTargets herbivoreFoodTargets = null;
        @Nullable public SleepCycle sleepCycle = null;

        public EcosystemSpec build() { return new EcosystemSpec(this); }
    }

    // ------------------------------------------------------------------ //
    //  Qualifier / behaviour sections                                      //
    // ------------------------------------------------------------------ //

    /**
     * Qualifier attached to an object-form {@code threats} entry:
     * <pre>{@code "threats": [ { "id": "alexsmobs:crocodile", "condition": "target_in_water", "range": 16 } ]}</pre>
     * A consumer honouring conditions only sets the target when it satisfies {@code condition}
     * within {@code range} blocks; plain-string entries stay unconditional.
     */
    public static final class ThreatCondition {
        /** Aggro only when the candidate target is in a water block (hippo territoriality). */
        public static final String TARGET_IN_WATER = "target_in_water";

        public final String condition;
        public final int    range;

        public ThreatCondition(String condition, int range) {
            this.condition = condition;
            this.range     = range;
        }
    }

    /**
     * Health-gated opportunistic hunting:
     * <pre>{@code "wounded_prey": { "entities": [...], "exclude": [...], "health_fraction": 0.3, "range": 50 }}</pre>
     * When {@code entities} is ABSENT the gate applies to any living animal (vulture's live
     * <30%-HP goal, hammerhead's INJURED_PREDICATE); when present, only the listed species
     * qualify. {@code exclude} carves exceptions out of the any-species form. Consumers build
     * a target predicate of {@code appliesTo(type) && health < maxHealth * healthFraction}.
     */
    public static final class WoundedPrey {
        /** Explicit qualifying species; only consulted when {@link #anySpecies} is false. */
        public final Set<EntityType<?>> entities;
        /** True when the JSON omitted "entities" — any animal below the threshold qualifies. */
        public final boolean anySpecies;
        /** Exceptions to the any-species form. */
        public final Set<EntityType<?>> exclude;
        /** Target qualifies only below this fraction of max health. */
        public final float healthFraction;
        /** Scan radius for the opportunistic hunt. */
        public final int range;

        public WoundedPrey(Set<EntityType<?>> entities, boolean anySpecies,
                           Set<EntityType<?>> exclude, float healthFraction, int range) {
            this.entities       = Collections.unmodifiableSet(entities);
            this.anySpecies     = anySpecies;
            this.exclude        = Collections.unmodifiableSet(exclude);
            this.healthFraction = healthFraction;
            this.range          = range;
        }

        /** Species-level check; the health gate is the consumer's job. */
        public boolean appliesTo(EntityType<?> type) {
            return anySpecies ? !exclude.contains(type) : entities.contains(type);
        }
    }

    /**
     * One-shot defensive melee counter for cornered prey (zebra/giraffe hind kick):
     * <pre>{@code "defensive_kick": { "targets": "fears", "damage": 4.0, "knockback": 1.2, "cooldown_ticks": 40, "pursue": false }}</pre>
     * {@code targets} names the relationship list the kick applies to ({@code "fears"} today).
     * A consumer fires a single kick when a listed mob closes to melee (or lands a hit), then
     * resumes fleeing — it never pursues.
     */
    public static final class DefensiveKick {
        public final String  targets;
        public final float   damage;
        public final float   knockback;
        public final int     cooldownTicks;
        public final boolean pursue;

        public DefensiveKick(String targets, float damage, float knockback, int cooldownTicks, boolean pursue) {
            this.targets       = targets;
            this.damage        = damage;
            this.knockback     = knockback;
            this.cooldownTicks = cooldownTicks;
            this.pursue        = pursue;
        }
    }

    /**
     * Defensive status effect applied to an attacker (platypus venom spur):
     * <pre>{@code "defensive_contact_effect": { "effect": "minecraft:poison", "duration_ticks": 100, "amplifier": 0, "trigger": "on_hurt_by_living" }}</pre>
     * The effect is pre-resolved at load; an unknown effect id drops the whole section.
     */
    public static final class DefensiveContactEffect {
        /** Apply when this mob is hurt by a living attacker (the only trigger defined today). */
        public static final String TRIGGER_ON_HURT_BY_LIVING = "on_hurt_by_living";

        public final MobEffect effect;
        public final int       durationTicks;
        public final int       amplifier;
        public final String    trigger;

        public DefensiveContactEffect(MobEffect effect, int durationTicks, int amplifier, String trigger) {
            this.effect        = effect;
            this.durationTicks = durationTicks;
            this.amplifier     = amplifier;
            this.trigger       = trigger;
        }
    }

    /**
     * NeutralMob-style provoked defense (boar sounder):
     * <pre>{@code "retaliation": { "when_hurt": true, "escalation_radius": 12 }}</pre>
     * Peaceful until hit; when {@code whenHurt}, the struck individual retaliates and group
     * members within {@code escalationRadius} blocks join (0 = the struck individual only).
     */
    public static final class Retaliation {
        public final boolean whenHurt;
        public final int     escalationRadius;

        public Retaliation(boolean whenHurt, int escalationRadius) {
            this.whenHurt         = whenHurt;
            this.escalationRadius = escalationRadius;
        }
    }

    /**
     * Dropped-item foraging for decomposers/scavengers (snail, slug, triops):
     * <pre>{@code "scavenge_items": { "items": [...], "tags": [...], "heal_amount": 1.0, "cooldown_ticks": 400, "triggers_breeding": false }}</pre>
     * Mirrors AM's native {@code CreatureAITargetItems} shape, but data-driven. Unknown item
     * ids are skipped at load; item tags are created unresolved (unbound tags match nothing).
     */
    public static final class ScavengeItems {
        public final Set<Item>         items;
        public final List<TagKey<Item>> tags;
        public final float             healAmount;
        public final int               cooldownTicks;
        public final boolean           triggersBreeding;

        public ScavengeItems(Set<Item> items, List<TagKey<Item>> tags,
                             float healAmount, int cooldownTicks, boolean triggersBreeding) {
            this.items            = Collections.unmodifiableSet(items);
            this.tags             = Collections.unmodifiableList(tags);
            this.healAmount       = healAmount;
            this.cooldownTicks    = cooldownTicks;
            this.triggersBreeding = triggersBreeding;
        }

        /** True if the given stack is scavengeable food for this mob. */
        public boolean matches(ItemStack stack) {
            if (items.contains(stack.getItem())) return true;
            for (TagKey<Item> tag : tags) {
                if (stack.is(tag)) return true;
            }
            return false;
        }

        /** True when neither items nor tags are present — consuming goals should no-op. */
        public boolean isEmpty() { return items.isEmpty() && tags.isEmpty(); }
    }

    // ------------------------------------------------------------------ //
    //  Herbivore block-food section                                        //
    // ------------------------------------------------------------------ //

    /**
     * Data-driven block-based food targets for herbivores.
     *
     * <p>JSON section (all fields optional):
     * <pre>{@code
     * "herbivore_food_targets": {
     *   "blocks": ["minecraft:pumpkin", "minecraft:tall_grass"],
     *   "tags":   ["minecraft:crops"],
     *   "animation": "eat",
     *   "consume_behavior": "eat",
     *   "cooldown_ticks": 200,
     *   "heal_amount": 5.0,
     *   "pollinate": false,
     *   "forage_drops": false
     * }
     * }</pre>
     *
     * <ul>
     *   <li>{@code blocks} — explicit block IDs. Unknown IDs (mod absent, typo) are skipped
     *       at load time with a debug log — same policy as unknown entity types.
     *   <li>{@code tags} — block tags matched via {@link BlockState#is(TagKey)}. Tags are
     *       created unresolved; a tag that never binds simply matches nothing (no crash).
     *   <li>{@code animation} — hint for the consuming goal: {@code "eat"}, {@code "peck"},
     *       {@code "sip"}, or {@code "none"}.
     *   <li>{@code consume_behavior} — what happens to the block. DESTRUCTIVE:
     *       {@code "eat"} (default: block is destroyed with no drop — grazed directly),
     *       {@code "break_and_drop"} (block is destroyed and its item dropped, mirroring
     *       AM's native elephant leaf-forage so the mob's own item-eating pipeline takes over),
     *       {@code "graze"} (reserved: surface conversion like sheep grass→dirt).
     *       NON-DESTRUCTIVE (the block always persists — see {@link #isNonDestructive()}):
     *       {@code "browse"} (giraffe leaf-nibble), {@code "peck"} (songbird seed peck),
     *       {@code "forage"} (sugar-glider/duck forage; with {@code forage_drops} the block's
     *       loot spawns without removing it), {@code "nibble"} (pupfish moss graze),
     *       {@code "pollinate"} and {@code "sip"} (butterfly/hummingbird flower visits).
     *       A consumer that does not implement a behaviour must SKIP the block, never
     *       fall back to destroying it.
     *   <li>{@code cooldown_ticks} — minimum ticks between two block consumptions (default 200).
     *   <li>{@code heal_amount} — HP healed on a direct consume (default 0).
     *   <li>{@code pollinate} — non-destructive visits also pollinate (bee-growable tick /
     *       nectar state), default false.
     *   <li>{@code forage_drops} — {@code "forage"} spawns the block's own loot while leaving
     *       the block intact, default false.
     * </ul>
     *
     * <p>This layer is deliberately species-agnostic: it only answers "is this block food
     * for this mob, and how is it consumed". The actual foraging AI (pathing, animations)
     * is a per-mob goal — e.g. {@code AMElephantEcosystemForageGoal} for AM's elephant.
     * Mobs without such a goal ignore this data safely.
     */
    public static final class HerbivoreFoodTargets {

        public static final String CONSUME_EAT            = "eat";
        public static final String CONSUME_BREAK_AND_DROP = "break_and_drop";
        public static final String CONSUME_GRAZE          = "graze";
        // Non-destructive behaviours — the food block always persists.
        public static final String CONSUME_BROWSE         = "browse";
        public static final String CONSUME_PECK           = "peck";
        public static final String CONSUME_FORAGE         = "forage";
        public static final String CONSUME_NIBBLE         = "nibble";
        public static final String CONSUME_POLLINATE      = "pollinate";
        public static final String CONSUME_SIP            = "sip";

        /** Explicit food blocks, pre-resolved at load time. */
        public final Set<Block> blocks;

        /** Block tags matched at runtime via {@code BlockState.is(tag)} — unbound tags match nothing. */
        public final List<TagKey<Block>> tags;

        /** Animation hint for the consuming goal: {@code "eat"}, {@code "peck"}, {@code "sip"}, or {@code "none"}. */
        public final String animation;

        /** One of the {@code CONSUME_*} constants (free-form string; consumers skip unknown values). */
        public final String consumeBehavior;

        /** Minimum ticks between two block consumptions. */
        public final int cooldownTicks;

        /** HP healed on a direct-eat consume; 0 = no healing. */
        public final float healAmount;

        /** Non-destructive visits also pollinate (nectar state / bee-growable tick). */
        public final boolean pollinate;

        /** {@code "forage"} spawns the block's own loot while leaving the block intact. */
        public final boolean forageDrops;

        public HerbivoreFoodTargets(Set<Block> blocks,
                                    List<TagKey<Block>> tags,
                                    String animation,
                                    String consumeBehavior,
                                    int cooldownTicks,
                                    float healAmount,
                                    boolean pollinate,
                                    boolean forageDrops) {
            this.blocks          = Collections.unmodifiableSet(blocks);
            this.tags            = Collections.unmodifiableList(tags);
            this.animation       = animation;
            this.consumeBehavior = consumeBehavior;
            this.cooldownTicks   = cooldownTicks;
            this.healAmount      = healAmount;
            this.pollinate       = pollinate;
            this.forageDrops     = forageDrops;
        }

        /**
         * True for the consume behaviours where the food block must survive the meal.
         * Destructive consumers (elephant-style destroy-and-eat goals) must skip these.
         */
        public boolean isNonDestructive() {
            return CONSUME_BROWSE.equals(consumeBehavior)
                || CONSUME_PECK.equals(consumeBehavior)
                || CONSUME_FORAGE.equals(consumeBehavior)
                || CONSUME_NIBBLE.equals(consumeBehavior)
                || CONSUME_POLLINATE.equals(consumeBehavior)
                || CONSUME_SIP.equals(consumeBehavior);
        }

        /**
         * True if the given state is an eligible food block for this mob.
         * Immature {@link CropBlock}s are never food — herbivores wait for the harvest.
         */
        public boolean matches(BlockState state) {
            if (state.getBlock() instanceof CropBlock crop && !crop.isMaxAge(state)) return false;
            if (blocks.contains(state.getBlock())) return true;
            for (TagKey<Block> tag : tags) {
                if (state.is(tag)) return true;
            }
            return false;
        }

        /** True when neither blocks nor tags are present — consuming goals should no-op. */
        public boolean isEmpty() { return blocks.isEmpty() && tags.isEmpty(); }
    }

    // ------------------------------------------------------------------ //
    //  Sleep cycle section                                                 //
    // ------------------------------------------------------------------ //

    /**
     * Rest schedule for one mob type (FX-33). JSON section (all fields optional except
     * {@code rest_windows}):
     * <pre>{@code
     * "sleep_cycle": {
     *   "activity_pattern": "diurnal",
     *   "rest_windows": [ { "start": 13000, "end": 23000 } ],
     *   "min_rest_ticks": 2400, "max_rest_ticks": 6000,
     *   "entry_jitter_ticks": 600, "wake_lock_ticks": 400,
     *   "shelter": { "strategy": "seek_then_fallback", "radius": 10, "vertical_radius": 4,
     *                "timeout_ticks": 200, "blocks": [...], "tags": [...],
     *                "require_ground": true, "require_water": false, "require_cover": true,
     *                "water_mode": "land", "max_sky_light": 10 },
     *   "wake_triggers": ["schedule_end", "damage", "combat_target", "feared_entity", "player_proximity"],
     *   "player_wake_radius": 3.0, "fear_wake_radius": 10.0,
     *   "noise_wake_radius": 3.0, "noise_motion_threshold": 0.1,
     *   "visual": "auto",
     *   "sounds": { "breath": { "interval": [80, 200], "volume": 1.0, "pitch": 1.0, "chance": 1.0 } }
     * }
     * }</pre>
     *
     * <ul>
     *   <li>{@code activity_pattern} — {@code diurnal | nocturnal | crepuscular}; documentation
     *       only, {@code rest_windows} is authoritative.
     *   <li>{@code rest_windows} — tick-of-day ranges, half-open, wrapping past 24000 when
     *       {@code end <= start}. See {@link RestWindow}.
     *   <li>{@code visual} — {@code auto} (default) or {@code none} (the goal still stops the
     *       mob but writes no pose).
     *   <li>{@code sounds} — optional per-kind sleep sound tuning (see {@link SoundKind});
     *       empty map when absent. Applied on top of the global config knobs by the sound player.
     *   <li>{@code use_game_time_when_fixed} — optional boolean, default {@code false}. In a fixed-time
     *       dimension (Twilight Forest: {@code fixed_time 13000}) the goal never runs unless this is true;
     *       then the rest windows are matched against {@code level.getGameTime() % 24000}. A non-boolean value
     *       is not rejected: one WARN and {@code false}. No effect in a dimension with a day cycle.
     * </ul>
     * Values are already clamped by the loader; consumers may trust the ranges.
     */
    public static final class SleepCycle {

        public static final String PATTERN_DIURNAL     = "diurnal";
        public static final String PATTERN_NOCTURNAL   = "nocturnal";
        public static final String PATTERN_CREPUSCULAR = "crepuscular";

        public static final String VISUAL_AUTO = "auto";
        public static final String VISUAL_NONE = "none";

        // Wake triggers. schedule_end and damage are always present in wakeTriggers.
        public static final String TRIGGER_SCHEDULE_END    = "schedule_end";
        public static final String TRIGGER_DAMAGE          = "damage";
        public static final String TRIGGER_COMBAT_TARGET   = "combat_target";
        public static final String TRIGGER_FEARED_ENTITY   = "feared_entity";
        public static final String TRIGGER_PLAYER_PROXIMITY = "player_proximity";
        public static final String TRIGGER_NOISE           = "noise";
        public static final String TRIGGER_RAIN_EXPOSURE   = "rain_exposure";
        public static final String TRIGGER_THUNDER         = "thunder";
        public static final String TRIGGER_WATER_LOSS      = "water_loss";

        // Sound kinds accepted in the "sounds" map.
        public static final String SOUND_SETTLE    = "settle";
        public static final String SOUND_BREATH    = "breath";
        public static final String SOUND_RARE      = "rare";
        public static final String SOUND_WAKE      = "wake";
        public static final String SOUND_WATER_LAP = "water_lap";

        /** Every accepted wake-trigger name. */
        public static final Set<String> ALLOWED_TRIGGERS = Set.of(
                TRIGGER_SCHEDULE_END, TRIGGER_DAMAGE, TRIGGER_COMBAT_TARGET, TRIGGER_FEARED_ENTITY,
                TRIGGER_PLAYER_PROXIMITY, TRIGGER_NOISE, TRIGGER_RAIN_EXPOSURE, TRIGGER_THUNDER,
                TRIGGER_WATER_LOSS);

        /** Trigger list used when the JSON omits {@code wake_triggers}. */
        public static final List<String> DEFAULT_TRIGGERS = List.of(
                TRIGGER_SCHEDULE_END, TRIGGER_DAMAGE, TRIGGER_COMBAT_TARGET, TRIGGER_FEARED_ENTITY,
                TRIGGER_PLAYER_PROXIMITY);

        /** Every accepted key of the {@code sounds} map. */
        public static final Set<String> ALLOWED_SOUND_KINDS = Set.of(
                SOUND_SETTLE, SOUND_BREATH, SOUND_RARE, SOUND_WAKE, SOUND_WATER_LAP);

        /** One of the {@code PATTERN_*} constants (documentation only). */
        public final String activityPattern;

        /** Never empty. */
        public final List<RestWindow> restWindows;

        public final int minRestTicks;
        public final int maxRestTicks;
        public final int entryJitterTicks;
        public final int wakeLockTicks;

        public final Shelter shelter;

        /** Active wake triggers; always contains schedule_end and damage. */
        public final Set<String> wakeTriggers;

        public final float playerWakeRadius;
        public final float fearWakeRadius;
        public final float noiseWakeRadius;
        public final float noiseMotionThreshold;

        /** {@link #VISUAL_AUTO} or {@link #VISUAL_NONE}. */
        public final String visual;

        /** Sleep sound tuning keyed by kind ({@code settle, breath, rare, wake, water_lap}); may be empty. */
        public final Map<String, SoundKind> sounds;

        /**
         * Optional JSON {@code use_game_time_when_fixed} (default false). In a dimension with a fixed time
         * ({@code DimensionType.hasFixedTime()}, e.g. the Twilight Forest at 13000) the sleep goal normally never
         * runs; true = it uses {@code level.getGameTime() % 24000} as the rest-window clock there instead. Ignored in
         * dimensions with a normal day cycle (they always use {@code getDayTime()}). Added for naturalist:deer
         * (wave B1); every CAC profile leaves it false.
         */
        public final boolean useGameTimeWhenFixed;

        /** Constructor without {@link #useGameTimeWhenFixed} (false). */
        public SleepCycle(String activityPattern,
                          List<RestWindow> restWindows,
                          int minRestTicks,
                          int maxRestTicks,
                          int entryJitterTicks,
                          int wakeLockTicks,
                          Shelter shelter,
                          Set<String> wakeTriggers,
                          float playerWakeRadius,
                          float fearWakeRadius,
                          float noiseWakeRadius,
                          float noiseMotionThreshold,
                          String visual,
                          Map<String, SoundKind> sounds) {
            this(activityPattern, restWindows, minRestTicks, maxRestTicks, entryJitterTicks, wakeLockTicks, shelter,
                    wakeTriggers, playerWakeRadius, fearWakeRadius, noiseWakeRadius, noiseMotionThreshold, visual, sounds,
                    false);
        }

        public SleepCycle(String activityPattern,
                          List<RestWindow> restWindows,
                          int minRestTicks,
                          int maxRestTicks,
                          int entryJitterTicks,
                          int wakeLockTicks,
                          Shelter shelter,
                          Set<String> wakeTriggers,
                          float playerWakeRadius,
                          float fearWakeRadius,
                          float noiseWakeRadius,
                          float noiseMotionThreshold,
                          String visual,
                          Map<String, SoundKind> sounds,
                          boolean useGameTimeWhenFixed) {
            this.useGameTimeWhenFixed = useGameTimeWhenFixed;
            this.activityPattern      = activityPattern;
            this.restWindows          = Collections.unmodifiableList(restWindows);
            this.minRestTicks         = minRestTicks;
            this.maxRestTicks         = maxRestTicks;
            this.entryJitterTicks     = entryJitterTicks;
            this.wakeLockTicks        = wakeLockTicks;
            this.shelter              = shelter;
            this.wakeTriggers         = Collections.unmodifiableSet(wakeTriggers);
            this.playerWakeRadius     = playerWakeRadius;
            this.fearWakeRadius       = fearWakeRadius;
            this.noiseWakeRadius      = noiseWakeRadius;
            this.noiseMotionThreshold = noiseMotionThreshold;
            this.visual               = visual;
            this.sounds               = Collections.unmodifiableMap(sounds);
        }

        /**
         * True when the given day time lies inside any rest window. Callers pass
         * {@code level.getDayTime()}; the value is reduced modulo 24000 here. Dimensions with
         * fixed time must be excluded by the caller.
         */
        public boolean inWindow(long dayTime) {
            for (RestWindow w : restWindows) {
                if (w.contains(dayTime)) return true;
            }
            return false;
        }

        /** True when the named wake trigger is active for this mob. */
        public boolean hasTrigger(String trigger) { return wakeTriggers.contains(trigger); }

        /** Sound tuning for the given kind, or null when the profile does not define it. */
        @Nullable
        public SoundKind sound(String kind) { return sounds.get(kind); }
    }

    /**
     * One rest window in tick-of-day units (0..23999). Half-open {@code [start, end)}; when
     * {@code end <= start} the window wraps past 24000 (e.g. 20000 to 4000 covers the night
     * edge). The loader rejects {@code start == end}.
     */
    public static final class RestWindow {
        public final int start;
        public final int end;

        public RestWindow(int start, int end) {
            this.start = start;
            this.end   = end;
        }

        /** True when the tick of day (any long; reduced modulo 24000) lies inside this window. */
        public boolean contains(long tickOfDay) {
            long t = Math.floorMod(tickOfDay, 24000L);
            if (end > start) return t >= start && t < end;
            return t >= start || t < end;
        }
    }

    /**
     * Shelter / rest-spot rules for the sleep goal.
     * <ul>
     *   <li>{@code strategy} — {@link #STRATEGY_REQUIRED} (no shelter, no rest),
     *       {@link #STRATEGY_SEEK_THEN_FALLBACK} (search, after {@code timeoutTicks} rest in place
     *       if safe), {@link #STRATEGY_IN_PLACE} (never search).
     *   <li>{@code blocks} — explicit preferred blocks, pre-resolved; unknown ids skipped at load.
     *   <li>{@code tags} — block tags, created unresolved; an unbound tag matches nothing.
     *   <li>{@code maxSkyLight} — 0..15; 15 means no limit.
     *   <li>{@code waterMode} — optional JSON {@code water_mode}: {@link #WATER_LAND} (rest on dry land, a
     *       mob in water never enters or keeps resting), {@link #WATER_WATER} (rest in water only) or
     *       {@link #WATER_EITHER} (rest wherever the mob is, on land or floating at the water surface).
     *       When absent it is derived from {@code require_water} (true = water, false = land), so every
     *       profile written before the field existed behaves as before. An unknown value is replaced by
     *       the derived one (one WARN). When both are present {@code water_mode} wins.
     * </ul>
     */
    public static final class Shelter {

        public static final String WATER_LAND   = "land";
        public static final String WATER_WATER  = "water";
        public static final String WATER_EITHER = "either";

        public static final String STRATEGY_REQUIRED           = "required";
        public static final String STRATEGY_SEEK_THEN_FALLBACK = "seek_then_fallback";
        public static final String STRATEGY_IN_PLACE           = "in_place";

        public final String strategy;
        public final int radius;
        public final int verticalRadius;
        public final int timeoutTicks;
        public final Set<Block> blocks;
        public final List<TagKey<Block>> tags;
        public final boolean requireGround;
        /** True only for {@link #WATER_WATER}; kept for the legacy boolean. Prefer the {@code is*} helpers. */
        public final boolean requireWater;
        public final boolean requireCover;
        public final int maxSkyLight;
        /** One of {@link #WATER_LAND}, {@link #WATER_WATER}, {@link #WATER_EITHER}. */
        public final String waterMode;

        public Shelter(String strategy,
                       int radius,
                       int verticalRadius,
                       int timeoutTicks,
                       Set<Block> blocks,
                       List<TagKey<Block>> tags,
                       boolean requireGround,
                       String waterMode,
                       boolean requireCover,
                       int maxSkyLight) {
            this.strategy       = strategy;
            this.radius         = radius;
            this.verticalRadius = verticalRadius;
            this.timeoutTicks   = timeoutTicks;
            this.blocks         = Collections.unmodifiableSet(blocks);
            this.tags           = Collections.unmodifiableList(tags);
            this.requireGround  = requireGround;
            this.waterMode      = waterMode;
            this.requireWater   = WATER_WATER.equals(waterMode);
            this.requireCover   = requireCover;
            this.maxSkyLight    = maxSkyLight;
        }

        /** Rest on dry land only. */
        public boolean isLandOnly() { return WATER_LAND.equals(waterMode); }

        /** Rest in water only. */
        public boolean isWaterOnly() { return WATER_WATER.equals(waterMode); }

        /** Rest on land or floating in water, whichever medium the mob is in. */
        public boolean isEither() { return WATER_EITHER.equals(waterMode); }

        /** True when neither blocks nor tags are listed (no block preference). */
        public boolean hasNoBlockPreference() { return blocks.isEmpty() && tags.isEmpty(); }

        /** True if the given state is one of the preferred shelter blocks. */
        public boolean matches(BlockState state) {
            if (blocks.contains(state.getBlock())) return true;
            for (TagKey<Block> tag : tags) {
                if (state.is(tag)) return true;
            }
            return false;
        }
    }

    /**
     * Per-kind sleep sound tuning, parsed from
     * {@code "sounds": { "<kind>": {"interval":[min,max],"volume":V,"pitch":P,"chance":C} }}.
     * Ranges after load: interval ticks 20..1200 with max >= min (timer-driven kinds
     * {@code breath} and {@code water_lap}); {@code [0, 0]} is kept for the kinds that are not
     * timer-driven ({@code settle, rare, wake}) and means "no interval"; volume 0..2;
     * pitch 0.5..1.5; chance 0..1. {@code volume} and {@code pitch} are multipliers on the
     * sounds.json take; {@code chance} means: breath/water_lap = chance a scheduled play happens,
     * rare = chance per breath, settle/wake = chance on the transition.
     */
    public static final class SoundKind {
        public final int   minIntervalTicks;
        public final int   maxIntervalTicks;
        public final float volume;
        public final float pitch;
        public final float chance;

        public SoundKind(int minIntervalTicks, int maxIntervalTicks, float volume, float pitch, float chance) {
            this.minIntervalTicks = minIntervalTicks;
            this.maxIntervalTicks = maxIntervalTicks;
            this.volume           = volume;
            this.pitch            = pitch;
            this.chance           = chance;
        }
    }
}
