package com.temog.notminelegacy.buildingbridges.mixin.compat.lso;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.lso.LsoEarlyConfig;

import net.minecraft.resources.ResourceLocation;

import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import sfiomn.legendarysurvivaloverhaul.config.Config;

/**
 * Item 1b — makes LSO's two identifier validators <b>syntax-only</b> instead of
 * registry-presence checks, matching the Legendary Survival Lite fork.
 *
 * <h2>What LSO does today</h2>
 * {@code Config.validateEffectName} / {@code Config.validateEntityType} (LSO 2.4.6
 * {@code Config.java:1095} and {@code :1100}) are the element validators for eleven
 * {@code defineListAllowEmpty} lists. Both demand that the id already resolve in
 * {@code ForgeRegistries.MOB_EFFECTS} / {@code ForgeRegistries.ENTITY_TYPES} at the moment the
 * common config is <em>loaded</em>. Two consequences:
 * <ul>
 *   <li>An id belonging to a mod that is not installed can never validate, so Forge strips it and
 *       rewrites the file — every launch, and again on every file-watcher reload. When a whole list
 *       is stripped, {@code ValueSpec#correct} falls back to the shipped default, which is itself
 *       invalid, so the correction never converges. That is the rewrite loop item 1 exists to kill;
 *       LSO's own shipped defaults trip it (see {@code LsoConfigPatchMixin}, item 1a).</li>
 *   <li>A <em>syntactically</em> invalid, hand-typed id is worse than that: both validators build a
 *       {@code new ResourceLocation(...)} with no guard, so a stray space or capital letter throws
 *       {@code ResourceLocationException} out of the validator, straight through Forge's config
 *       correction, and takes the game down during mod loading. Item 1a cannot help there, because
 *       the offending value came from the user's file, not from a default.</li>
 * </ul>
 *
 * <h2>Why relaxing is safe (audited 2026-08-11 against LSO 2.4.6 source)</h2>
 * Loosening these validators lets ids for absent mods survive into the baked config, so every
 * consumer of the eleven guarded lists has to tolerate an id that does not resolve. All of them do —
 * there are only three consumer sites, and each was traced end to end:
 * <ol>
 *   <li>{@code WetnessCapability:125} ("Wetness Immunity Mounts") compares
 *       {@code entityRegistryName.toString()} against the list with {@code List#contains}. It never
 *       resolves the configured strings at all, so an unresolvable id simply never matches.</li>
 *   <li>{@code BodyDamageUtilInternal#initLimbEffects} ({@code :101-125}, the two first-aid effect
 *       lists) resolves with {@code ForgeRegistries.MOB_EFFECTS.getValue(...)} and skips a
 *       {@code null} result ({@code :107-110}, {@code :119-122}).</li>
 *   <li>{@code BodyDamageUtilInternal#initMalusConfig} ({@code :68-99}, all eight body-part effect
 *       lists via {@code MalusBodyPartEnum}) does the same and skips {@code null} at
 *       {@code :79-82}, with {@code continue} keeping the effect/amplifier/threshold indices
 *       aligned.</li>
 * </ol>
 * Both {@code BodyDamageUtilInternal} entry points run from {@code FMLLoadCompleteEvent}
 * ({@code LegendarySurvivalOverhaul.java:262-263}), i.e. long after the registries are populated, so
 * "unresolvable" there really does mean "the mod is absent" and not "too early to tell".
 *
 * <h2>The one rule this must keep (do NOT "simplify" it)</h2>
 * The replacement has to stay <b>{@code ResourceLocation.tryParse(s) != null}</b>. It must not
 * become a bare {@code instanceof String}. {@code BodyDamageUtilInternal} constructs
 * {@code new ResourceLocation(...)} unguarded at {@code :76}, {@code :106} and {@code :118} — the
 * {@code isValidResourceLocation} calls at {@code :103} and {@code :115} only <em>log</em>, they do
 * not {@code continue} — so a syntactically invalid string reaching those lines throws
 * {@code ResourceLocationException} during load-complete and crashes the game. {@code tryParse} is
 * exactly {@code new ResourceLocation} in a try/catch, so keeping the check syntax-tight is what
 * guarantees those three lines can never throw.
 *
 * <h2>Deliberate behaviour change</h2>
 * A typo'd id used to be silently deleted (with the surrounding list reset); now it survives in the
 * file and is skipped at resolve time, where LSO already logs {@code "Unknown effect {}"}. That is
 * the point: the value the player wrote is preserved for when the mod that owns it is installed.
 *
 * <p>{@code remap = false} on the {@code @Mixin} and on both selectors — LSO's own members keep
 * their source names in the shipped jar. Both methods are {@code private static} and are declared on
 * the <b>outer</b> {@code Config} class, not on {@code Config$Common}, so neither the nested-target
 * nor the inherited-target Mixin restriction applies.
 *
 * <p>Reads its toggle through {@link LsoEarlyConfig}, never through
 * {@code LsoBridgeConfig}: these validators fire while LSO's common config is being loaded, before
 * BuildingBridges' own config exists, where {@code ConfigValue#get()} throws
 * {@code IllegalStateException}.
 *
 * <p>Gated in {@code BuildingBridgesMixinPlugin} on LSO 2.4.6.
 */
@Mixin(value = Config.class, remap = false)
public abstract class LsoConfigValidatorMixin {

    /**
     * Deliberately no {@code static final Logger} field: a mixin field initialiser has to be merged
     * into the <em>target's</em> {@code <clinit>}, and {@code Config}'s {@code <clinit>} is the one
     * that builds both {@code ForgeConfigSpec}s. Nothing is gained by adding code to it when the
     * logger is wanted at most once per process, so it is fetched on demand instead. The rest of the
     * module's mixins keeping a static logger field is fine — none of them target a class whose
     * static init does this much.
     */
    @Unique
    private static boolean buildingbridges$loggedRelaxation;

    @Inject(
            method = "validateEffectName(Ljava/lang/Object;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 1)
    private static void buildingbridges$relaxEffectNameValidation(Object obj, CallbackInfoReturnable<Boolean> cir) {
        if (!LsoEarlyConfig.relaxIdentifierValidators()) {
            return;
        }
        buildingbridges$logOnce();
        cir.setReturnValue(buildingbridges$isSyntacticallyValidId(obj));
    }

    @Inject(
            method = "validateEntityType(Ljava/lang/Object;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 1)
    private static void buildingbridges$relaxEntityTypeValidation(Object obj, CallbackInfoReturnable<Boolean> cir) {
        if (!LsoEarlyConfig.relaxIdentifierValidators()) {
            return;
        }
        buildingbridges$logOnce();
        cir.setReturnValue(buildingbridges$isSyntacticallyValidId(obj));
    }

    /**
     * Syntax-only, and it must stay that way — see the class javadoc. {@code tryParse} returns null
     * instead of throwing, which is the whole reason a hand-typed bad id stops being a crash.
     */
    @Unique
    private static boolean buildingbridges$isSyntacticallyValidId(Object obj) {
        return obj instanceof String id && ResourceLocation.tryParse(id) != null;
    }

    @Unique
    private static void buildingbridges$logOnce() {
        if (buildingbridges$loggedRelaxation) {
            return;
        }
        buildingbridges$loggedRelaxation = true;
        Logger logger = LogUtils.getLogger();
        logger.info("[BuildingBridges] lsoconfig.relaxIdentifierValidators is on — Legendary Survival "
                + "Overhaul's effect/entity config lists now accept any well-formed id. Ids belonging to absent mods "
                + "are kept in the file and skipped when the lists are resolved, instead of being stripped and the "
                + "config rewritten on every launch.");
    }
}
