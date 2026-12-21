package com.temog.notminelegacy.buildingbridges.mixin;

import com.temog.notminelegacy.compat.EarlyModCheck;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

public class BuildingBridgesMixinPlugin implements IMixinConfigPlugin {

    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges");

    private static final String QUARK_MODID          = "quark";
    private static final String VANILLABACKPORT_MODID = "vanillabackport";
    private static final String ALEXSMOBS_MODID       = "alexsmobs";
    private static final String TWILIGHTFOREST_MODID  = "twilightforest";
    private static final String NATURALIST_MODID      = "naturalist";
    private static final String CRITTERS_MODID        = "crittersandcompanions";
    /** Needs BOTH crittersandcompanions and naturalist (palette reference textures). */
    private static final String CRITTER_SNAIL_TEXTURE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.CritterSnailTextureMixin";
    /** Needs BOTH crittersandcompanions and naturalist (palette reference textures). */
    private static final String CRITTER_DRAGONFLY_RENDERER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.CritterDragonflyRendererMixin";
    /** Needs BOTH crittersandcompanions and naturalist (REPLACE mode silences CAC's dragonfly hum for Naturalist's loop). */
    private static final String CRITTER_DRAGONFLY_HUM_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.CritterDragonflyHumMixin";
    /** Needs BOTH crittersandcompanions and naturalist (bucket colour round trip). */
    private static final String NATURALIST_SNAIL_BUCKET_DATA_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistSnailBucketDataMixin";
    private static final String AETHER_MODID          = "aether";
    private static final String AETHER_II_MODID        = "aether_ii";
    private static final String AETHER_II_ALT_MODID    = "aetherii";
    /** Mirrors ParticleEffectsBridge.PARTICLE_EFFECTS_MODID as a private literal — mixin plugins
     *  run before mod classes are safely loadable, so nothing here may touch that class. */
    private static final String PARTICLE_EFFECTS_MODID = "particle_effects";
    /** Mirrors MixedBlessings.MODID as a private literal — mixin plugins run before mod classes
     *  are safely loadable, so nothing here may touch that class. */
    private static final String MIXEDBLESSINGS_MODID = "mixedblessings";
    private static final String NOADDEDSUGAR_MODID   = "noaddedsugar";
    /** Nekoma's Fixed. Mirrored as a private literal for the same reason as the entries above —
     *  a mixin plugin runs before mod classes are safely loadable. */
    private static final String NEKOMASFIXED_MODID   = "nekomasfixed";
    /** Mirrors remnantstars' own modid as a private literal — mixin plugins run before mod classes
     *  are safely loadable, so nothing here may touch that class. */
    private static final String REMNANTSTARS_MODID   = "remnantstars";
    private static final String WHATREMAINS_MODID    = "whatremains";
    private static final String DNL_MODID            = "dungeonnowloading";
    private static final String DNL_SUPPORTED_VERSION = "2.2";
    /** Untagged Mobs' login startup menu: only worth applying when that mod is present. */
    private static final String UNTAGGED_MOBS_MODID = "untagged_mobs";
    private static final String UNTAGGED_MOBS_STARTUP_SCREEN_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.UntaggedMobsStartupScreenMixin";
    private static final String DNL_GREAT_BOTTLE_ITEM_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.dnl.DnlGreatBottleItemMixin";
    private static final String DNL_GREAT_BOTTLE_ENTITY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.dnl.DnlGreatBottleEntityMixin";
    private static volatile Boolean dnlVersionSupported;
    /** Mirrors LsoBridge.LSO_MODID as a private literal — mixin plugins run before mod classes
     *  are safely loadable, so nothing here may touch that class. */
    private static final String LSO_MODID            = "legendarysurvivaloverhaul";
    private static final String SERENESEASONS_MODID  = "sereneseasons";
    private static final String OCULUS_MODID         = "oculus";
    private static final String IRIS_MODID           = "iris";
    /** The Deep Aether x Overdue Overhauls Reach merge bridge needs all of these (plus AETHER_MODID
     *  above). Mirrors ReachMergeGate's list as private literals — a mixin plugin runs before mod
     *  classes are safely loadable, so nothing here may touch that class. Change one, change both. */
    private static final String OVERDUEOVERHAULS_MODID = "overdueoverhauls";
    private static final String NOTMINELEGACY_MODID    = "notminelegacy";
    private static final String DEEP_AETHER_MODID      = "deep_aether";
    private static final String AEROBLENDER_MODID      = "aeroblender";
    private static final String CURIOS_MODID           = "curios";
    /** The one LSO build the LSO mixins below are ABI-matched against. LSO declares its version as
     *  "1.20.1-2.4.6" (its build.gradle prefixes mod_version with the MC version), so the match
     *  accepts the bare number and that prefixed form. Mirrors the pinned versionRange in both
     *  mods.toml files; enforced here as well because a mixin plugin runs long before Forge's own
     *  dependency resolution is observable. */
    private static final String LSO_SUPPORTED_VERSION = "2.4.6";

    /** AE2 x Oh My Meteors bridge: stops the Annihilation Plane making sky stone dust. Needs BOTH mods. */
    private static final String ANNIHILATION_PLANE_SKY_DUST_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AnnihilationPlaneSkyDustMixin";

    /** AE2 x Oh My Meteors bridge: hooks Oh My Meteors' explodeMeteor() to land AE2 variant meteors. Needs BOTH mods. */
    private static final String METEOR_AE2_VARIANT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.MeteorProjectileAe2VariantMixin";

    /** Sky stone trickle in plain Oh My Meteors craters: a second, never-cancelling hook on the same method. Needs BOTH mods. */
    private static final String METEOR_SKY_STONE_TRICKLE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.MeteorProjectileSkyStoneTrickleMixin";

    /** Remnant Stars meteor rites: keeps a paid plain / ONMM variant rite meteor from a plain fallback. Needs Oh My Meteors and Remnant Stars, NOT AE2. */
    private static final String METEOR_RITE_IMPACT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.MeteorProjectileRiteImpactMixin";

    /** Sky Ward impact backstop (priority 900, before Oh No, More Meteors). Needs Oh My Meteors and Remnant Stars, NOT AE2. */
    private static final String METEOR_WARD_IMPACT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.MeteorProjectileWardImpactMixin";

    private static final String CORPSE_SMALL_ENTITY_COLLISION_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.CorpseSmallEntityCollisionMixin";
    private static final String SHIBA_ARMOR_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.ShibaArmorMixin";
    private static final String SHIBA_RENDERER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.ShibaRendererMixin";
    private static final String AM_ELDER_GUARDIAN_GIANT_SQUID_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.ElderGuardianGiantSquidMixin";
    private static final String ALEXSMOBS_COCKROACH_GAP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsCockroachGapMixin";
    private static final String ALEXSMOBS_COCKROACH_PLAYER_AVOID_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsCockroachPlayerAvoidMixin";
    private static final String ALEXSMOBS_COCKROACH_RENDERER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AlexsMobsCockroachRendererMixin";
    // cockroach-behaviours-2026-09-27 (plan §3.5): all six new mixins are gated on alexsmobs alone,
    // including the vanilla-target ones (CockroachBedSleepEjectMixin/CockroachBedRemovalMixin
    // target LivingEntity/BlockBehaviour, CatCockroachHuntMixin targets Cat,
    // CockroachWallClimbRenderMixin targets LivingEntityRenderer) — every one of them exists only
    // to serve BB's own cockroach behaviours, so with Alex's Mobs absent none of them may load.
    private static final String ALEXSMOBS_COCKROACH_MOVEMENT_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsCockroachMovementStateMixin";
    private static final String COCKROACH_BED_SLEEP_EJECT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.CockroachBedSleepEjectMixin";
    private static final String COCKROACH_BED_REMOVAL_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.CockroachBedRemovalMixin";
    private static final String CAT_COCKROACH_HUNT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.CatCockroachHuntMixin";
    private static final String COCKROACH_FLIGHT_MODEL_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.CockroachFlightModelMixin";
    private static final String COCKROACH_WALL_CLIMB_RENDER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.CockroachWallClimbRenderMixin";
    private static final String ALEXSMOBS_ANIMAL_EGG_ITEM_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsAnimalEggItemMixin";
    private static final String SPIDER_COCKROACH_PREDATION_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.SpiderCockroachPredationMixin";
    private static final String COCKROACH_OOTHECA_ITEM_ENTITY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.CockroachOothecaItemEntityMixin";
    private static final String TWILIGHTFOREST_FIREFLY_RENDERER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.TwilightForestFireflyRendererMixin";
    private static final String TWILIGHTFOREST_FIREFLY_RENDER_SHAPE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.TwilightForestFireflyRenderShapeMixin";
    private static final String TWILIGHTFOREST_FIREFLY_BLOCK_ENTITY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.TwilightForestFireflyBlockEntityMixin";
    private static final String NATURALIST_FIREFLY_HIDE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistFireflyHideMixin";
    private static final String NATURALIST_FIREFLY_HIDE_CANUSE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistFireflyHideCanUseMixin";
    private static final String NATURALIST_LIZARD_COCKROACH_PREDATION_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistLizardCockroachPredationMixin";
    private static final String NATURALIST_SNAKE_COCKROACH_PREDATION_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistSnakeCockroachPredationMixin";
    private static final String NATURALIST_SNAKE_BABY_SCALE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.NaturalistSnakeBabyScaleMixin";
    private static final String NATURALIST_LION_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistLionPreyMixin";
    private static final String NATURALIST_ALLIGATOR_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistAlligatorPreyMixin";
    private static final String NATURALIST_BEAR_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistBearPreyMixin";
    private static final String NATURALIST_BEAR_TAMING_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistBearTamingMixin";
    private static final String NATURALIST_SLEEP_GOAL_FORCE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistSleepGoalForceMixin";
    /** Targets vanilla Mob#playAmbientSound but only ever mutes the Alex's Mobs / Naturalist native
     *  sleepers (NativeSleepCatalog): needs Alex's Mobs OR Naturalist, pointless with neither. */
    private static final String NATIVE_SLEEP_AMBIENT_MUTE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.NativeSleepAmbientMuteMixin";
    /** Targets vanilla Potion#getEffects() but only ever matches Naturalist's own three Forest
     *  Dasher potion registry ids (HEIGHTENED_SENSES_PLAN.md §7) — pointless to apply at all
     *  without Naturalist present, so it's gated the same as every other Naturalist-only mixin
     *  below rather than left ungated. It's separately null-safe for MixedBlessings being absent
     *  (falls through to vanilla's effects if the heightened_senses id doesn't resolve), so no
     *  MixedBlessings gate is needed here — unlike AM_GIANT_SQUID_GRIP_MIXIN below, which needs a
     *  hard dependency on MixedBlessings-owned behavior and so gates on both mods. */
    private static final String NATURALIST_FOREST_DASHER_POTION_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.NaturalistForestDasherPotionMixin";
    private static final String WEBBLOCK_BEAR_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.WebBlockBearMixin";
    private static final String NATURALIST_BEAR_RENDERER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.NaturalistBearRendererMixin";
    private static final String NATURALIST_BEAR_MODEL_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.NaturalistBearModelMixin";
    private static final String NATURALIST_BEAR_SCAVENGE_MODEL_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.NaturalistBearScavengeModelMixin";
    private static final String NATURALIST_VULTURE_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistVulturePreyMixin";
    private static final String NATURALIST_VULTURE_CORPSE_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistVultureCorpseStateMixin";
    private static final String NATURALIST_VULTURE_TICKS_SINCE_EATEN_ACCESSOR =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.VultureTicksSinceEatenAccessor";
    private static final String NATURALIST_VULTURE_ANIMATION_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistVultureAnimationMixin";
    private static final String NATURALIST_VULTURE_ANIMATION_RESOURCE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.NaturalistVultureAnimationResourceMixin";
    private static final String NATURALIST_VULTURE_BEAK_GUARD_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistVultureBeakGuardMixin";
    private static final String NATURALIST_VULTURE_DEATH_DROP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistVultureDeathDropMixin";
    private static final String AM_CROCODILE_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsCrocodilePreyMixin";
    private static final String AM_TIGER_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsTigerPreyMixin";
    private static final String AM_SNOW_LEOPARD_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsSnowLeopardPreyMixin";
    private static final String AM_RATTLESNAKE_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsRattlesnakePreyMixin";
    private static final String AM_ANACONDA_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsAnacondaPreyMixin";
    private static final String AM_BALD_EAGLE_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsBaldEaglePreyMixin";
    private static final String AM_CROW_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsCrowPreyMixin";
    private static final String AM_KOMODO_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsKomodoDragonPreyMixin";
    private static final String AM_CAIMAN_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsCaimanPreyMixin";
    private static final String AM_ROADRUNNER_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsRoadrunnerPreyMixin";
    private static final String AM_SHOEBILL_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsShoebillPreyMixin";
    private static final String AM_SEAGULL_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsSeagullPreyMixin";
    private static final String AM_SEAL_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsSealPreyMixin";
    private static final String AM_WARPED_TOAD_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsWarpedToadPreyMixin";
    private static final String AM_RACCOON_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsRaccoonPreyMixin";
    private static final String AM_CAPUCHIN_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsCapuchinMonkeyPreyMixin";
    private static final String AM_BLUEJAY_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsBluejayPreyMixin";
    private static final String AM_POTOO_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsPotooPreyMixin";
    private static final String AM_TOUCAN_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsToucanPreyMixin";
    private static final String AM_MANED_WOLF_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsManedWolfPreyMixin";
    private static final String AM_TASMANIAN_DEVIL_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsTasmanianDevilPreyMixin";
    private static final String AM_DROP_BEAR_PREY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlexsMobsDropBearPreyMixin";
    private static final String VANILLABACKPORT_FIREFLY_BUSH_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.VanillaBackportFireflyBushMixin";
    private static final String VANILLABACKPORT_BUNDLE_COLORING_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.VanillaBackportBundleColoringMixin";
    private static final String VANILLABACKPORT_BUNDLED_TABS_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.VanillaBackportBundledTabsMixin";
    private static final String AERBUNNY_MODEL_SWAP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AerbunnyModelSwapMixin";
    private static final String AERBUNNY_PHYSICS_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.AerbunnyPhysicsMixin";
    private static final String AERBUNNY_TEXTURE_VARIANT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AerbunnyTextureVariantMixin";
    private static final String AERBUNNY_AMBIENT_SOUND_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.common.AerbunnyAmbientSoundMixin";
    private static final String AM_RHINOCEROS_BRIDGE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMRhinocerosBridgeMixin";
    private static final String AM_CATFISH_BRIDGE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMCatfishBridgeMixin";
    private static final String AM_RHINOCEROS_SLEEP_MODEL_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.ModelRhinocerosSleepMixin";
    private static final String AM_RHINOCEROS_PREPARE_CHARGE_MODEL_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.ModelRhinocerosPrepareChargeMixin";
    private static final String AM_RHINOCEROS_SLEEP_TEXTURE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.RenderRhinocerosSleepTextureMixin";
    private static final String AM_ELEPHANT_BRIDGE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMElephantBridgeMixin";
    private static final String AM_KANGAROO_BRIDGE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMKangarooBridgeMixin";
    private static final String AM_GELADA_MONKEY_BRIDGE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMGeladaMonkeyBridgeMixin";
    private static final String AM_ELEPHANT_CARAVAN_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMElephantCaravanMixin";
    private static final String AM_ELEPHANT_MUD_SINK_RENDER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMElephantMudSinkRenderMixin";
    private static final String AM_ELEPHANT_SLEEP_TEXTURE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.RenderElephantSleepTextureMixin";
    private static final String AM_BLUEJAY_BRIDGE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMBlueJayBridgeMixin";
    private static final String AM_BLUEJAY_RENDERER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMBlueJayRendererMixin";
    private static final String AM_RACCOON_BRIDGE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMRaccoonBridgeMixin";
    private static final String AM_CROCODILE_NEST_DEFENSE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMCrocodileNestDefenseMixin";
    private static final String AM_BISON_CALF_DEFENSE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMBisonCalfDefenseMixin";
    private static final String AM_CAIMAN_NEST_DEFENSE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMCaimanNestDefenseMixin";
    private static final String AM_CAIMAN_BELLOW_MOVE_FIX_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMCaimanBellowMoveFixMixin";
    private static final String AM_CAIMAN_PLAIN_BITE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMCaimanPlainBiteMixin";
    private static final String AM_CROCODILE_GRIP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMCrocodileGripStateMixin";
    private static final String AM_GIANT_SQUID_GRIP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMGiantSquidGripMixin";
    private static final String AM_CACHALOT_SLEEP_FLOAT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMCachalotSleepFloatMixin";
    // Wave B2 (AM raccoon + tasmanian devil BB sleep): all AM-only (no Naturalist class referenced).
    private static final String AM_RACCOON_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMRaccoonSleepStateMixin";
    private static final String AM_TASMANIAN_DEVIL_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMTasmanianDevilSleepStateMixin";
    private static final String AM_SLEEP_ITEM_TARGET_GATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMSleepItemTargetGateMixin";
    private static final String AM_SLEEP_PREY_TARGET_GATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMSleepPreyTargetGateMixin";
    private static final String AM_RACCOON_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMRaccoonModelSleepMixin";
    private static final String AM_TASMANIAN_DEVIL_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMTasmanianDevilModelSleepMixin";
    private static final String AM_RACCOON_RENDERER_SLEEP_EYES_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMRaccoonRendererSleepEyesMixin";
    private static final String AM_TASMANIAN_DEVIL_RENDERER_SLEEP_EYES_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMTasmanianDevilRendererSleepEyesMixin";
    private static final String AM_RACCOON_EYES_LAYER_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMRaccoonEyesLayerSleepMixin";
    private static final String AM_RACCOON_ITEM_LAYER_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMRaccoonItemLayerSleepMixin";
    // Wave 2, Alex's Mobs half (gorilla, capuchin, kangaroo, sugar glider, skunk, maned wolf, seal, warped toad BB sleep):
    // all AM-only (no Naturalist class referenced).
    private static final String AM_GORILLA_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMGorillaSleepStateMixin";
    private static final String AM_CAPUCHIN_MONKEY_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMCapuchinMonkeySleepStateMixin";
    private static final String AM_KANGAROO_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMKangarooSleepStateMixin";
    private static final String AM_SEAL_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMSealSleepStateMixin";
    private static final String AM_SLEEP_FLAG_ADAPTER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMSleepFlagAdapterMixin";
    private static final String AM_GORILLA_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMGorillaModelSleepMixin";
    private static final String AM_CAPUCHIN_MONKEY_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMCapuchinMonkeyModelSleepMixin";
    private static final String AM_KANGAROO_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMKangarooModelSleepMixin";
    private static final String AM_SUGAR_GLIDER_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMSugarGliderModelSleepMixin";
    private static final String AM_SKUNK_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMSkunkModelSleepMixin";
    private static final String AM_MANED_WOLF_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMManedWolfModelSleepMixin";
    private static final String AM_SEAL_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMSealModelSleepMixin";
    private static final String AM_WARPED_TOAD_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMWarpedToadModelSleepMixin";
    private static final String AM_WAVE2_RENDERER_SLEEP_EYES_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMWave2RendererSleepEyesMixin";
    private static final String AM_GORILLA_ITEM_LAYER_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMGorillaItemLayerSleepMixin";
    private static final String AM_CAPUCHIN_MONKEY_ITEM_LAYER_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMCapuchinMonkeyItemLayerSleepMixin";
    private static final String AM_KANGAROO_ITEM_LAYER_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMKangarooItemLayerSleepMixin";
    private static final String AM_SEAL_ITEM_LAYER_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMSealItemLayerSleepMixin";
    private static final String AM_SEAL_TEARS_LAYER_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMSealTearsLayerSleepMixin";
    private static final String AM_WARPED_TOAD_BLINK_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMWarpedToadBlinkSleepMixin";
    // Wave 3a (bison, gazelle, tusklin, anteater, gelada monkey, platypus BB sleep): all AM-only.
    private static final String AM_BISON_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMBisonSleepStateMixin";
    private static final String AM_GAZELLE_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMGazelleSleepStateMixin";
    private static final String AM_TUSKLIN_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMTusklinSleepStateMixin";
    private static final String AM_ANTEATER_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMAnteaterSleepStateMixin";
    private static final String AM_GELADA_MONKEY_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMGeladaMonkeySleepStateMixin";
    private static final String AM_PLATYPUS_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMPlatypusSleepStateMixin";
    private static final String AM_BISON_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMBisonModelSleepMixin";
    private static final String AM_GAZELLE_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMGazelleModelSleepMixin";
    private static final String AM_TUSKLIN_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMTusklinModelSleepMixin";
    private static final String AM_ANTEATER_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMAnteaterModelSleepMixin";
    private static final String AM_GELADA_MONKEY_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMGeladaMonkeyModelSleepMixin";
    private static final String AM_PLATYPUS_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMPlatypusModelSleepMixin";
    private static final String AM_ANTEATER_TONGUE_ITEM_LAYER_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMAnteaterTongueItemLayerSleepMixin";
    // Wave 3b/3c (komodo dragon, emu, shoebill, anaconda, crocodile, caiman, orca BB sleep): all AM-only.
    private static final String AM_KOMODO_DRAGON_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMKomodoDragonSleepStateMixin";
    private static final String AM_EMU_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMEmuSleepStateMixin";
    private static final String AM_SHOEBILL_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMShoebillSleepStateMixin";
    private static final String AM_ANACONDA_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMAnacondaSleepStateMixin";
    private static final String AM_CROCODILE_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMCrocodileSleepStateMixin";
    private static final String AM_CAIMAN_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMCaimanSleepStateMixin";
    private static final String AM_ORCA_SLEEP_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMOrcaSleepStateMixin";
    private static final String AM_ORCA_SLEEP_FLOAT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMOrcaSleepFloatMixin";
    private static final String AM_KOMODO_DRAGON_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMKomodoDragonModelSleepMixin";
    private static final String AM_EMU_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMEmuModelSleepMixin";
    private static final String AM_SHOEBILL_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMShoebillModelSleepMixin";
    private static final String AM_ANACONDA_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMAnacondaModelSleepMixin";
    private static final String AM_CROCODILE_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMCrocodileModelSleepMixin";
    private static final String AM_CAIMAN_MODEL_SLEEP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMCaimanModelSleepMixin";
    private static final String CROCODILE_DEATH_ROLL_SPIN_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.CrocodileDeathRollSpinMixin";
    private static final String NATURALIST_ALLIGATOR_BRIDGE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistAlligatorBridgeMixin";
    private static final String NATURALIST_ALLIGATOR_EGG_IMPRINT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistAlligatorEggImprintMixin";
    private static final String NATURALIST_ALLIGATOR_TAME_INTERACT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistAlligatorTameInteractMixin";
    private static final String NATURALIST_ALLIGATOR_NEST_TARGET_VETO_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistAlligatorNestTargetVetoMixin";
    private static final String NATURALIST_ALLIGATOR_SWIM_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistAlligatorSwimMixin";
    private static final String NATURALIST_ALLIGATOR_MODEL_ANIMATION_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.NaturalistAlligatorModelAnimationMixin";
    private static final String NATURALIST_ALLIGATOR_COMBAT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistAlligatorCombatMixin";
    private static final String NATURALIST_ALLIGATOR_TARGET_OVERHAUL_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistAlligatorTargetOverhaulMixin";
    private static final String ALLIGATOR_GRAB_ATTACK_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlligatorGrabAttackMixin";
    private static final String ALLIGATOR_LIVING_ENTITY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlligatorLivingEntityMixin";
    private static final String ALLIGATOR_GRAB_RIDER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AlligatorGrabRiderMixin";
    private static final String CROCODILIAN_GRIP_STEAL_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.CrocodilianGripStealMixin";
    private static final String NATURALIST_ALLIGATOR_NEST_RAIDER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistAlligatorNestRaiderMixin";
    private static final String NATURALIST_TORTOISE_WITHDRAW_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NaturalistTortoiseWithdrawMixin";
    private static final String AM_TERRAPIN_WITHDRAW_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMTerrapinWithdrawMixin";
    private static final String AM_HUMMINGBIRD_POLLINATE_HEAL_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMHummingbirdPollinateHealMixin";
    private static final String AM_FLY_LANDED_STATE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMFlyLandedStateMixin";
    private static final String AM_FLY_LANDED_FLUTTER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.AMFlyLandedFlutterMixin";
    private static final String AM_FLY_HIT_PANIC_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.AMFlyHitPanicMixin";
    private static final String PARTICLE_EFFECTS_MULTI_EFFECT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.ParticleEffectsMultiEffectParticleMixin";
    private static final String QUARK_PICKARANG_CHARGE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.QuarkPickarangChargeMixin";
    private static final String ENDER_WATCHER_STARDUST_BRIDGE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.EnderWatcherStardustBridgeMixin";
    private static final String NEKOMAS_HOLLOW_LOG_CRAWL_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NekomasHollowLogCrawlMixin";
    private static final String NEKOMAS_HOLLOW_LOG_TYPE_MAPPING_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NekomasHollowLogTypeMappingMixin";
    private static final String NEKOMAS_HOLLOW_LOG_LADDER_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.NekomasHollowLogLadderMixin";
    private static final String QUARK_HOLLOW_LOG_STORAGE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.QuarkHollowLogStorageMixin";
    private static final String QUARK_FALLEN_HOLLOW_LOG_SWAP_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.QuarkFallenHollowLogSwapMixin";
    private static final String DEEP_AETHER_REACH_LOOT_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.DeepAetherReachLootMixin";
    private static final String LSO_SERENE_SEASONS_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.lso.LsoSereneSeasonsMixin";
    private static final String LSO_GAMERULE_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.lso.LsoGameruleMixin";
    private static final String LSO_CONFIG_PATCH_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.lso.LsoConfigPatchMixin";
    private static final String LSO_CONFIG_VALIDATOR_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.compat.lso.LsoConfigValidatorMixin";
    private static final String LSO_RENDER_BLUR_OVERLAY_MIXIN =
            "com.temog.notminelegacy.buildingbridges.mixin.client.lso.LsoRenderBlurOverlayMixin";

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.contains(".client.hearticons.")) {
            boolean mediumcore = EarlyModCheck.isModLoadedEarlySafe("mediumcore");
            if (mixinClassName.endsWith(".HeartSkinMantleMixin")) return mediumcore && EarlyModCheck.isModLoadedEarlySafe("mantle");
            if (mixinClassName.endsWith(".HeartSkinBleedingMixin")) return mediumcore && EarlyModCheck.isModLoadedEarlySafe("mixedblessings");
            if (mixinClassName.endsWith(".HeartSkinDunesMixin")) return mediumcore && EarlyModCheck.isModLoadedEarlySafe("thedunes");
            if (mixinClassName.endsWith(".HeartSkinAetherMixin")) return mediumcore && EarlyModCheck.isModLoadedEarlySafe("aether");
            if (mixinClassName.endsWith(".HeartSkinBrokenMixin")) return mediumcore && EarlyModCheck.isModLoadedEarlySafe("legendarysurvivaloverhaul");
            return mediumcore;
        }
        if (mixinClassName.equals("com.temog.notminelegacy.buildingbridges.mixin.compat.IchorloggedWallShapeMixin")) {
            String owner = targetClassName.startsWith("dev.hexnowloading.") ? DNL_MODID : "supplementaries";
            return EarlyModCheck.isModLoadedEarlySafe(owner)
                    && EarlyModCheck.isModLoadedEarlySafe("the_sift");
        }
        if (CRITTER_SNAIL_TEXTURE_MIXIN.equals(mixinClassName)
                || CRITTER_DRAGONFLY_RENDERER_MIXIN.equals(mixinClassName)
                || CRITTER_DRAGONFLY_HUM_MIXIN.equals(mixinClassName)
                || NATURALIST_SNAIL_BUCKET_DATA_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(CRITTERS_MODID)
                    && EarlyModCheck.isModLoadedEarlySafe(NATURALIST_MODID);
        }
        // Critters and Companions mixins (Critter* name prefix is the safety net).
        if (mixinClassName.equals("com.temog.notminelegacy.buildingbridges.mixin.common.CritterSnailGaryMixin")
                || mixinClassName.startsWith("com.temog.notminelegacy.buildingbridges.mixin.compat.Critter")
                || mixinClassName.startsWith("com.temog.notminelegacy.buildingbridges.mixin.common.Critter")
                || mixinClassName.startsWith("com.temog.notminelegacy.buildingbridges.mixin.client.Critter")) {
            return EarlyModCheck.isModLoadedEarlySafe("crittersandcompanions");
        }
        if (UNTAGGED_MOBS_STARTUP_SCREEN_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(UNTAGGED_MOBS_MODID);
        }
        if (DNL_GREAT_BOTTLE_ITEM_MIXIN.equals(mixinClassName)
                || DNL_GREAT_BOTTLE_ENTITY_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(DNL_MODID)
                    && EarlyModCheck.isModLoadedEarlySafe(WHATREMAINS_MODID)
                    && buildingbridges$isSupportedDnlVersion();
        }
        if (mixinClassName.endsWith(".compat.TconIslandSkyHeightMixin")) {
            return EarlyModCheck.isModLoadedEarlySafe("tconstruct") && EarlyModCheck.isModLoadedEarlySafe("aether");
        }
        if (mixinClassName.endsWith(".compat.VBSulfurCavesOverworldMixin")) {
            return EarlyModCheck.isModLoadedEarlySafe("vanillabackport")
                    && EarlyModCheck.isModLoadedEarlySafe("thedunes");
        }
        if (mixinClassName.endsWith(".compat.VBSulfurCavesTerraBlenderMixin")) {
            return EarlyModCheck.isModLoadedEarlySafe("vanillabackport")
                    && EarlyModCheck.isModLoadedEarlySafe("thedunes")
                    && EarlyModCheck.isModLoadedEarlySafe("terrablender");
        }
        if (CORPSE_SMALL_ENTITY_COLLISION_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(WHATREMAINS_MODID);
        }
        // Patches the >1-simultaneous-effect fallback to vanilla's blended swirl. Must not touch
        // LivingEntity#tickEffects at all when Particle Effects isn't installed — with the mod
        // absent there is nothing to swap to and vanilla's single blended particle is correct.
        if (PARTICLE_EFFECTS_MULTI_EFFECT_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(PARTICLE_EFFECTS_MODID);
        }
        if (SHIBA_ARMOR_MIXIN.equals(mixinClassName) || SHIBA_RENDERER_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(QUARK_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(VANILLABACKPORT_MODID);
        }
        if (ALEXSMOBS_COCKROACH_GAP_MIXIN.equals(mixinClassName)
                || ALEXSMOBS_COCKROACH_PLAYER_AVOID_MIXIN.equals(mixinClassName)
                || ALEXSMOBS_COCKROACH_RENDERER_MIXIN.equals(mixinClassName)
                || ALEXSMOBS_ANIMAL_EGG_ITEM_MIXIN.equals(mixinClassName)
                || SPIDER_COCKROACH_PREDATION_MIXIN.equals(mixinClassName)
                || COCKROACH_OOTHECA_ITEM_ENTITY_MIXIN.equals(mixinClassName)
                || AM_ELDER_GUARDIAN_GIANT_SQUID_MIXIN.equals(mixinClassName)
                || ALEXSMOBS_COCKROACH_MOVEMENT_STATE_MIXIN.equals(mixinClassName)
                || COCKROACH_BED_SLEEP_EJECT_MIXIN.equals(mixinClassName)
                || COCKROACH_BED_REMOVAL_MIXIN.equals(mixinClassName)
                || CAT_COCKROACH_HUNT_MIXIN.equals(mixinClassName)
                || COCKROACH_FLIGHT_MODEL_MIXIN.equals(mixinClassName)
                || COCKROACH_WALL_CLIMB_RENDER_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(ALEXSMOBS_MODID);
        }
        if (TWILIGHTFOREST_FIREFLY_RENDERER_MIXIN.equals(mixinClassName)
                || TWILIGHTFOREST_FIREFLY_RENDER_SHAPE_MIXIN.equals(mixinClassName)
                || TWILIGHTFOREST_FIREFLY_BLOCK_ENTITY_MIXIN.equals(mixinClassName)) {
            // Swaps TF's ambient firefly block over to our static "goo cube" so the Naturalist
            // ecosystem (goop deposits, bush hiding) can drive it instead — pointless, and actively
            // harmful, without Naturalist: it would silence TF's own animated firefly for no payoff.
            // Requires both, same as every other Nat+TF ecosystem check (FireflyBridgeCompat#isCoreBlanketLinked).
            return EarlyModCheck.isModLoadedEarlySafe(TWILIGHTFOREST_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(NATURALIST_MODID);
        }
        if (NATURALIST_FIREFLY_HIDE_MIXIN.equals(mixinClassName)
                || NATURALIST_FIREFLY_HIDE_CANUSE_MIXIN.equals(mixinClassName)
                || NATURALIST_LIZARD_COCKROACH_PREDATION_MIXIN.equals(mixinClassName)
                || NATURALIST_SNAKE_COCKROACH_PREDATION_MIXIN.equals(mixinClassName)
                || NATURALIST_SNAKE_BABY_SCALE_MIXIN.equals(mixinClassName)
                || NATURALIST_LION_PREY_MIXIN.equals(mixinClassName)
                || NATURALIST_ALLIGATOR_PREY_MIXIN.equals(mixinClassName)
                || NATURALIST_BEAR_PREY_MIXIN.equals(mixinClassName)
                || NATURALIST_BEAR_TAMING_MIXIN.equals(mixinClassName)
                || NATURALIST_SLEEP_GOAL_FORCE_MIXIN.equals(mixinClassName)
                || WEBBLOCK_BEAR_MIXIN.equals(mixinClassName)
                || NATURALIST_BEAR_RENDERER_MIXIN.equals(mixinClassName)
                || NATURALIST_BEAR_MODEL_MIXIN.equals(mixinClassName)
                || NATURALIST_BEAR_SCAVENGE_MODEL_MIXIN.equals(mixinClassName)
                || NATURALIST_VULTURE_PREY_MIXIN.equals(mixinClassName)
                || NATURALIST_VULTURE_CORPSE_STATE_MIXIN.equals(mixinClassName)
                || NATURALIST_VULTURE_TICKS_SINCE_EATEN_ACCESSOR.equals(mixinClassName)
                || NATURALIST_VULTURE_ANIMATION_MIXIN.equals(mixinClassName)
                || NATURALIST_VULTURE_ANIMATION_RESOURCE_MIXIN.equals(mixinClassName)
                || NATURALIST_VULTURE_BEAK_GUARD_MIXIN.equals(mixinClassName)
                || NATURALIST_VULTURE_DEATH_DROP_MIXIN.equals(mixinClassName)
                || NATURALIST_ALLIGATOR_BRIDGE_MIXIN.equals(mixinClassName)
                || NATURALIST_ALLIGATOR_EGG_IMPRINT_MIXIN.equals(mixinClassName)
                || NATURALIST_ALLIGATOR_TAME_INTERACT_MIXIN.equals(mixinClassName)
                || NATURALIST_ALLIGATOR_NEST_TARGET_VETO_MIXIN.equals(mixinClassName)
                || NATURALIST_ALLIGATOR_SWIM_MIXIN.equals(mixinClassName)
                || NATURALIST_ALLIGATOR_MODEL_ANIMATION_MIXIN.equals(mixinClassName)
                || NATURALIST_ALLIGATOR_COMBAT_MIXIN.equals(mixinClassName)
                || NATURALIST_ALLIGATOR_TARGET_OVERHAUL_MIXIN.equals(mixinClassName)
                || NATURALIST_ALLIGATOR_NEST_RAIDER_MIXIN.equals(mixinClassName)
                || NATURALIST_TORTOISE_WITHDRAW_MIXIN.equals(mixinClassName)
                || ALLIGATOR_GRAB_ATTACK_MIXIN.equals(mixinClassName)
                || ALLIGATOR_LIVING_ENTITY_MIXIN.equals(mixinClassName)
                || ALLIGATOR_GRAB_RIDER_MIXIN.equals(mixinClassName)
                || NATURALIST_FOREST_DASHER_POTION_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(NATURALIST_MODID);
        }
        // Safety net for Naturalist mixins added after the explicit audited list above. Their
        // class names deliberately carry the integration owner, so absence can never regress into
        // a ClassMetadataNotFoundException merely because a new constant was missed here.
        if (mixinClassName.startsWith("com.temog.notminelegacy.buildingbridges.mixin.compat.Naturalist")
                || mixinClassName.startsWith("com.temog.notminelegacy.buildingbridges.mixin.common.Naturalist")
                || mixinClassName.startsWith("com.temog.notminelegacy.buildingbridges.mixin.client.Naturalist")) {
            return EarlyModCheck.isModLoadedEarlySafe(NATURALIST_MODID);
        }
        if (CROCODILIAN_GRIP_STEAL_MIXIN.equals(mixinClassName)
                || NATIVE_SLEEP_AMBIENT_MUTE_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(NATURALIST_MODID)
                || EarlyModCheck.isModLoadedEarlySafe(ALEXSMOBS_MODID);
        }
        if (AM_CROCODILE_PREY_MIXIN.equals(mixinClassName)
                || AM_TIGER_PREY_MIXIN.equals(mixinClassName)
                || AM_SNOW_LEOPARD_PREY_MIXIN.equals(mixinClassName)
                || AM_RATTLESNAKE_PREY_MIXIN.equals(mixinClassName)
                || AM_ANACONDA_PREY_MIXIN.equals(mixinClassName)
                || AM_BALD_EAGLE_PREY_MIXIN.equals(mixinClassName)
                || AM_CROW_PREY_MIXIN.equals(mixinClassName)
                || AM_KOMODO_PREY_MIXIN.equals(mixinClassName)
                || AM_CAIMAN_PREY_MIXIN.equals(mixinClassName)
                || AM_ROADRUNNER_PREY_MIXIN.equals(mixinClassName)
                || AM_SHOEBILL_PREY_MIXIN.equals(mixinClassName)
                || AM_SEAGULL_PREY_MIXIN.equals(mixinClassName)
                || AM_SEAL_PREY_MIXIN.equals(mixinClassName)
                || AM_WARPED_TOAD_PREY_MIXIN.equals(mixinClassName)
                || AM_RACCOON_PREY_MIXIN.equals(mixinClassName)
                || AM_CAPUCHIN_PREY_MIXIN.equals(mixinClassName)
                || AM_BLUEJAY_PREY_MIXIN.equals(mixinClassName)
                || AM_POTOO_PREY_MIXIN.equals(mixinClassName)
                || AM_TOUCAN_PREY_MIXIN.equals(mixinClassName)
                || AM_MANED_WOLF_PREY_MIXIN.equals(mixinClassName)
                || AM_TASMANIAN_DEVIL_PREY_MIXIN.equals(mixinClassName)
                || AM_DROP_BEAR_PREY_MIXIN.equals(mixinClassName)
                || AM_BLUEJAY_BRIDGE_MIXIN.equals(mixinClassName)
                || AM_BLUEJAY_RENDERER_MIXIN.equals(mixinClassName)
                || AM_RACCOON_BRIDGE_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(ALEXSMOBS_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(NATURALIST_MODID);
        }
        if (VANILLABACKPORT_FIREFLY_BUSH_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(VANILLABACKPORT_MODID);
        }
        if (VANILLABACKPORT_BUNDLE_COLORING_MIXIN.equals(mixinClassName)
                || VANILLABACKPORT_BUNDLED_TABS_MIXIN.equals(mixinClassName)) {
            // Nekoma's four extra bundle colours joining Vanilla Backport's bundle recipe and tab.
            return EarlyModCheck.isModLoadedEarlySafe(VANILLABACKPORT_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(NEKOMASFIXED_MODID);
        }
        if (QUARK_PICKARANG_CHARGE_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(QUARK_MODID);
        }
        if (ENDER_WATCHER_STARDUST_BRIDGE_MIXIN.equals(mixinClassName)) {
            // References remnantstars' IStardustSelectionSource directly, in addition to Quark's
            // EnderWatcherBlockEntity, so both must be present.
            return EarlyModCheck.isModLoadedEarlySafe(QUARK_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(REMNANTSTARS_MODID);
        }
        if (NEKOMAS_HOLLOW_LOG_CRAWL_MIXIN.equals(mixinClassName)) {
            // Targets a nekomasfixed class by name and implements a Quark API interface
            // (ICrawlSpaceBlock) — both mods must be present or there is nothing to mix into and
            // nothing to implement.
            return EarlyModCheck.isModLoadedEarlySafe(NEKOMASFIXED_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(QUARK_MODID);
        }
        if (QUARK_HOLLOW_LOG_STORAGE_MIXIN.equals(mixinClassName)
                || QUARK_FALLEN_HOLLOW_LOG_SWAP_MIXIN.equals(mixinClassName)) {
            // Both target Quark classes and both exist only because Nekoma's Fixed is the pack's
            // hollow-log system. With Nekoma's Fixed absent Quark's hollow logs must be stock down to
            // their bytecode, so neither mixin may be applied on Quark's presence alone.
            return EarlyModCheck.isModLoadedEarlySafe(NEKOMASFIXED_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(QUARK_MODID);
        }
        if (NEKOMAS_HOLLOW_LOG_TYPE_MAPPING_MIXIN.equals(mixinClassName)
                || NEKOMAS_HOLLOW_LOG_LADDER_MIXIN.equals(mixinClassName)) {
            // Both target nekomasfixed classes by name and neither injects into anything of Quark's —
            // deliberately NOT gated on quark, unlike the crawl mixin above: a correct termite wood
            // table and a climbable vertical log are worth having on any load order that has Nekoma's
            // Fixed. The wood table names woods that come from other mods, but it resolves every one
            // of them by id at lookup time and skips a miss, so a Quark-less or Vanilla Backport-less
            // load order simply produces fewer rows — never a missing-class failure.
            return EarlyModCheck.isModLoadedEarlySafe(NEKOMASFIXED_MODID);
        }
        if (AERBUNNY_MODEL_SWAP_MIXIN.equals(mixinClassName)
                || AERBUNNY_PHYSICS_MIXIN.equals(mixinClassName)
                || AERBUNNY_TEXTURE_VARIANT_MIXIN.equals(mixinClassName)
                || AERBUNNY_AMBIENT_SOUND_MIXIN.equals(mixinClassName)) {
            // Needs NoAddedSugar as well as Aether: these mixins reference
            // noaddedsugar.compat.aether.NasAerbunnyVariantAccess and noaddedsugar.config
            // .NoAddedSugarConfig, so applying them without NoAddedSugar installed would fail with
            // NoClassDefFoundError on first use. Modules ship as separate jars — see CLAUDE.md's
            // inter-module dependency rule.
            return buildingbridges$isAetherPresent()
                && EarlyModCheck.isModLoadedEarlySafe(NOADDEDSUGAR_MODID);
        }
        if (AM_GIANT_SQUID_GRIP_MIXIN.equals(mixinClassName)) {
            // Its immobilize top-up is MixedBlessings-owned (see MixedBlessingsEffectBridge), so
            // this mixin needs both Alex's Mobs (the target class) and MixedBlessings present —
            // previously this was gated on Alex's Mobs alone, same as the rest of this AM group.
            return EarlyModCheck.isModLoadedEarlySafe(ALEXSMOBS_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(MIXEDBLESSINGS_MODID);
        }
        if (AM_CACHALOT_SLEEP_FLOAT_MIXIN.equals(mixinClassName)
                || AM_RACCOON_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_TASMANIAN_DEVIL_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_SLEEP_ITEM_TARGET_GATE_MIXIN.equals(mixinClassName)
                || AM_SLEEP_PREY_TARGET_GATE_MIXIN.equals(mixinClassName)
                || AM_RACCOON_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_TASMANIAN_DEVIL_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_RACCOON_RENDERER_SLEEP_EYES_MIXIN.equals(mixinClassName)
                || AM_TASMANIAN_DEVIL_RENDERER_SLEEP_EYES_MIXIN.equals(mixinClassName)
                || AM_RACCOON_EYES_LAYER_SLEEP_MIXIN.equals(mixinClassName)
                || AM_RACCOON_ITEM_LAYER_SLEEP_MIXIN.equals(mixinClassName)
                // Wave 2, Alex's Mobs half
                || AM_GORILLA_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_CAPUCHIN_MONKEY_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_KANGAROO_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_SEAL_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_SLEEP_FLAG_ADAPTER_MIXIN.equals(mixinClassName)
                || AM_GORILLA_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_CAPUCHIN_MONKEY_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_KANGAROO_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_SUGAR_GLIDER_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_SKUNK_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_MANED_WOLF_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_SEAL_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_WARPED_TOAD_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_WAVE2_RENDERER_SLEEP_EYES_MIXIN.equals(mixinClassName)
                || AM_GORILLA_ITEM_LAYER_SLEEP_MIXIN.equals(mixinClassName)
                || AM_CAPUCHIN_MONKEY_ITEM_LAYER_SLEEP_MIXIN.equals(mixinClassName)
                || AM_KANGAROO_ITEM_LAYER_SLEEP_MIXIN.equals(mixinClassName)
                || AM_SEAL_ITEM_LAYER_SLEEP_MIXIN.equals(mixinClassName)
                || AM_SEAL_TEARS_LAYER_SLEEP_MIXIN.equals(mixinClassName)
                || AM_WARPED_TOAD_BLINK_SLEEP_MIXIN.equals(mixinClassName)
                // Wave 3a, Alex's Mobs
                || AM_BISON_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_GAZELLE_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_TUSKLIN_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_ANTEATER_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_GELADA_MONKEY_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_PLATYPUS_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_BISON_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_GAZELLE_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_TUSKLIN_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_ANTEATER_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_GELADA_MONKEY_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_PLATYPUS_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_ANTEATER_TONGUE_ITEM_LAYER_SLEEP_MIXIN.equals(mixinClassName)
                // Wave 3b/3c, Alex's Mobs
                || AM_KOMODO_DRAGON_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_EMU_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_SHOEBILL_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_ANACONDA_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_CROCODILE_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_CAIMAN_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_ORCA_SLEEP_STATE_MIXIN.equals(mixinClassName)
                || AM_ORCA_SLEEP_FLOAT_MIXIN.equals(mixinClassName)
                || AM_KOMODO_DRAGON_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_EMU_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_SHOEBILL_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_ANACONDA_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_CROCODILE_MODEL_SLEEP_MIXIN.equals(mixinClassName)
                || AM_CAIMAN_MODEL_SLEEP_MIXIN.equals(mixinClassName)) {
            // Wave B2 and wave-2 AM mixins share the cachalot's AM-only gate. AMSleepPreyTargetGateMixin targets a vanilla class
            // but only ever acts on AM raccoons / devils, so it is pointless (and kept out) without Alex's Mobs.
            return EarlyModCheck.isModLoadedEarlySafe(ALEXSMOBS_MODID);
        }
        if (AM_RHINOCEROS_BRIDGE_MIXIN.equals(mixinClassName)
                || AM_RHINOCEROS_SLEEP_MODEL_MIXIN.equals(mixinClassName)
                || AM_RHINOCEROS_PREPARE_CHARGE_MODEL_MIXIN.equals(mixinClassName)
                || AM_RHINOCEROS_SLEEP_TEXTURE_MIXIN.equals(mixinClassName)
                || AM_CATFISH_BRIDGE_MIXIN.equals(mixinClassName)
                || AM_ELEPHANT_BRIDGE_MIXIN.equals(mixinClassName)
                || AM_KANGAROO_BRIDGE_MIXIN.equals(mixinClassName)
                || AM_GELADA_MONKEY_BRIDGE_MIXIN.equals(mixinClassName)
                || AM_ELEPHANT_CARAVAN_MIXIN.equals(mixinClassName)
                || AM_ELEPHANT_MUD_SINK_RENDER_MIXIN.equals(mixinClassName)
                || AM_ELEPHANT_SLEEP_TEXTURE_MIXIN.equals(mixinClassName)
                || AM_CROCODILE_NEST_DEFENSE_MIXIN.equals(mixinClassName)
                || AM_BISON_CALF_DEFENSE_MIXIN.equals(mixinClassName)
                || AM_CAIMAN_NEST_DEFENSE_MIXIN.equals(mixinClassName)
                || AM_CAIMAN_BELLOW_MOVE_FIX_MIXIN.equals(mixinClassName)
                || AM_CAIMAN_PLAIN_BITE_MIXIN.equals(mixinClassName)
                || AM_CROCODILE_GRIP_STATE_MIXIN.equals(mixinClassName)
                || AM_TERRAPIN_WITHDRAW_MIXIN.equals(mixinClassName)
                || AM_HUMMINGBIRD_POLLINATE_HEAL_MIXIN.equals(mixinClassName)
                || CROCODILE_DEATH_ROLL_SPIN_MIXIN.equals(mixinClassName)
                || AM_FLY_LANDED_STATE_MIXIN.equals(mixinClassName)
                || AM_FLY_LANDED_FLUTTER_MIXIN.equals(mixinClassName)
                || AM_FLY_HIT_PANIC_MIXIN.equals(mixinClassName)) {
            return EarlyModCheck.isModLoadedEarlySafe(ALEXSMOBS_MODID);
        }
        if (DEEP_AETHER_REACH_LOOT_MIXIN.equals(mixinClassName)) {
            // Swaps a Deep Aether loot roll for Overdue Overhauls' Reach, so it needs BOTH sides and
            // everything each side depends on, exactly like ReachMergeGate#isOpen: OO + Not Mine
            // Legacy, Deep Aether + Aether + AeroBlender, and Curios (Aether's gloves live there).
            // Applying it on either mod alone would swap a roll for an enchantment that isn't there.
            return EarlyModCheck.isModLoadedEarlySafe(OVERDUEOVERHAULS_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(NOTMINELEGACY_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(DEEP_AETHER_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(AETHER_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(AEROBLENDER_MODID)
                && EarlyModCheck.isModLoadedEarlySafe(CURIOS_MODID);
        }
        if (ANNIHILATION_PLANE_SKY_DUST_MIXIN.equals(mixinClassName)) {
            // Targets AE2's AnnihilationPlanePart by name; only meaningful together with Oh My Meteors
            // (sky dust must then come from impact craters only). The blockPlaneSkyDust config flag is
            // read at run time inside the handler, not here, because config is not loaded this early.
            return EarlyModCheck.isModLoadedEarlySafe("ae2")
                && EarlyModCheck.isModLoadedEarlySafe("ohmymeteors");
        }
        if (METEOR_AE2_VARIANT_MIXIN.equals(mixinClassName) || METEOR_SKY_STONE_TRICKLE_MIXIN.equals(mixinClassName)) {
            // Targets Oh My Meteors' MeteorProjectileEntity by name. The variant needs AE2's blocks too, so
            // both mods must be present. The ae2VariantEnabled switch and the omm_variant claim are read at
            // run time inside the handler, not here, because config is not loaded this early.
            return EarlyModCheck.isModLoadedEarlySafe("ae2")
                && EarlyModCheck.isModLoadedEarlySafe("ohmymeteors");
        }
        if (METEOR_WARD_IMPACT_MIXIN.equals(mixinClassName)) {
            // Targets Oh My Meteors' MeteorProjectileEntity by name; the ward itself lives in Remnant Stars. The
            // meteorWard.enabled switch and the Remnant Stars SkyWardApi are checked at run time inside the handler.
            return EarlyModCheck.isModLoadedEarlySafe(REMNANTSTARS_MODID)
                && EarlyModCheck.isModLoadedEarlySafe("ohmymeteors");
        }
        if (METEOR_RITE_IMPACT_MIXIN.equals(mixinClassName)) {
            // Targets Oh My Meteors' MeteorProjectileEntity by name. The rites need Remnant Stars and Oh My Meteors
            // only (the same gate as MeteorRitesGate); AE2 is not needed for plain and ONMM variant rites.
            return EarlyModCheck.isModLoadedEarlySafe(REMNANTSTARS_MODID)
                && EarlyModCheck.isModLoadedEarlySafe("ohmymeteors");
        }
        // LSO_CONFIG_PATCH_MIXIN and LSO_CONFIG_VALIDATOR_MIXIN join
        // LSO_GAMERULE_MIXIN on the recorded, deliberate
        // exception list to the double-sided init rule: they gate on LSO presence + the 2.4.6 pin
        // ONLY. Both patch LSO against ITSELF (its own duplicated config key, its own shipped
        // defaults, its own over-strict id validators), so there is no
        // second modid to gate on and inventing one would be theatre. See
        // buildingbridges-lso-bridge.md.
        if (LSO_SERENE_SEASONS_MIXIN.equals(mixinClassName)
                || LSO_GAMERULE_MIXIN.equals(mixinClassName)
                || LSO_CONFIG_PATCH_MIXIN.equals(mixinClassName)
                || LSO_CONFIG_VALIDATOR_MIXIN.equals(mixinClassName)
                || LSO_RENDER_BLUR_OVERLAY_MIXIN.equals(mixinClassName)) {
            if (!EarlyModCheck.isModLoadedEarlySafe(LSO_MODID)
                    || !buildingbridges$isSupportedLsoVersion()) {
                return false;
            }
            if (LSO_SERENE_SEASONS_MIXIN.equals(mixinClassName)) {
                return EarlyModCheck.isModLoadedEarlySafe(SERENESEASONS_MODID);
            }
            if (LSO_RENDER_BLUR_OVERLAY_MIXIN.equals(mixinClassName)) {
                // Oculus and Iris are alternative modids for the same shader capability; the blur
                // guard has nothing to guard against unless one of them is installed.
                return EarlyModCheck.isModLoadedEarlySafe(OCULUS_MODID)
                    || EarlyModCheck.isModLoadedEarlySafe(IRIS_MODID);
            }
            return true;
        }
        return true;
    }

    /**
     * Whether the LSO on the classpath is the exact build the LSO mixins are ABI-matched against.
     * Only reached once LSO's presence is already established.
     *
     * <p>Refuses on positive evidence of a different version only. If the version genuinely cannot
     * be read this early the gate degrades to presence-only with a single WARN, because failing
     * closed there would silently disable the whole bridge on a correct install — the opposite of
     * the "loud, deliberate ABI review" this pin exists to force.
     */
    private static boolean buildingbridges$isSupportedLsoVersion() {
        Boolean cached = lsoVersionSupported;
        if (cached != null) {
            return cached;
        }
        String found = buildingbridges$readModVersionEarlySafe(LSO_MODID);
        boolean supported;
        if (found == null) {
            LOGGER.warn("[BuildingBridges] Could not read the installed Legendary Survival Overhaul version this early; "
                    + "applying the LSO bridge mixins on presence alone. They are ABI-matched to {} — verify manually if LSO was updated.",
                    LSO_SUPPORTED_VERSION);
            supported = true;
        } else if (found.equals(LSO_SUPPORTED_VERSION) || found.endsWith("-" + LSO_SUPPORTED_VERSION)) {
            supported = true;
        } else {
            LOGGER.error("[BuildingBridges] Legendary Survival Overhaul {} is installed, but the LSO bridge mixins are exact-ABI patches for {}. "
                    + "Every LSO bridge mixin is DISABLED. Re-review the injection points against the new LSO source before widening the pin "
                    + "in BuildingBridgesMixinPlugin and in both mods.toml files.",
                    found, LSO_SUPPORTED_VERSION);
            supported = false;
        }
        lsoVersionSupported = supported;
        return supported;
    }

    private static volatile Boolean lsoVersionSupported;

    /**
     * Reads a loaded mod's declared version at mixin-apply time, mirroring
     * {@code EarlyModCheck.isModLoadedEarlySafe}'s reflective LoadingModList fallback because
     * {@code ModList} is not guaranteed to be populated yet. Returns null when the version cannot
     * be determined. Methods are resolved off the forgespi INTERFACES so a non-public
     * implementation class can never make them inaccessible.
     */
    private static String buildingbridges$readModVersionEarlySafe(String modId) {
        try {
            Class<?> loadingModListClass = Class.forName("net.minecraftforge.fml.loading.LoadingModList");
            Object loadingModList = loadingModListClass.getMethod("get").invoke(null);
            if (loadingModList == null) {
                return null;
            }
            Object modFileInfo = loadingModListClass.getMethod("getModFileById", String.class)
                    .invoke(loadingModList, modId);
            if (modFileInfo == null) {
                return null;
            }
            Class<?> modFileInfoInterface = Class.forName("net.minecraftforge.forgespi.language.IModFileInfo");
            Class<?> modInfoInterface = Class.forName("net.minecraftforge.forgespi.language.IModInfo");
            Method getModId = modInfoInterface.getMethod("getModId");
            Method getVersion = modInfoInterface.getMethod("getVersion");
            Object mods = modFileInfoInterface.getMethod("getMods").invoke(modFileInfo);
            if (!(mods instanceof List<?> modList)) {
                return null;
            }
            for (Object mod : modList) {
                if (modId.equals(getModId.invoke(mod))) {
                    Object version = getVersion.invoke(mod);
                    return version == null ? null : version.toString();
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean buildingbridges$isAetherPresent() {
        return EarlyModCheck.isModLoadedEarlySafe(AETHER_MODID)
            || EarlyModCheck.isModLoadedEarlySafe(AETHER_II_MODID)
            || EarlyModCheck.isModLoadedEarlySafe(AETHER_II_ALT_MODID);
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    /** DNL Great Bottle mixins are exact-ABI patches; refuse only on positive version mismatch. */
    private static boolean buildingbridges$isSupportedDnlVersion() {
        Boolean cached = dnlVersionSupported;
        if (cached != null) {
            return cached;
        }
        String found = buildingbridges$readModVersionEarlySafe(DNL_MODID);
        boolean supported;
        if (found == null) {
            LOGGER.warn("[BuildingBridges] Could not read the installed DungeonNowLoading version this early; "
                    + "applying the DNL Great Bottle mixins on presence alone. They are ABI-matched to {}.",
                    DNL_SUPPORTED_VERSION);
            supported = true;
        } else if (found.equals(DNL_SUPPORTED_VERSION) || found.endsWith("-" + DNL_SUPPORTED_VERSION)) {
            supported = true;
        } else {
            LOGGER.error("[BuildingBridges] DungeonNowLoading {} is installed, but the DNL Great Bottle mixins are exact-ABI patches for {}. "
                    + "Both DNL Great Bottle mixins are DISABLED.", found, DNL_SUPPORTED_VERSION);
            supported = false;
        }
        dnlVersionSupported = supported;
        return supported;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
