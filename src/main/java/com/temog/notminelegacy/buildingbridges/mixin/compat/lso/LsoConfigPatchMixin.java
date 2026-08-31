package com.temog.notminelegacy.buildingbridges.mixin.compat.lso;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

import com.temog.notminelegacy.buildingbridges.compat.lso.LsoEarlyConfig;

import sfiomn.legendarysurvivaloverhaul.config.Config;

/**
 * Patches three separate defects in the <em>declaration</em> of LSO's COMMON config spec, by
 * rewriting arguments of the {@code ForgeConfigSpec.Builder} calls inside
 * {@code Config$Common}'s constructor. Nothing here reads or writes a config <em>value</em>; it only
 * changes the key and the default a spec entry is built with.
 *
 * <h2>What each item fixes</h2>
 * <ul>
 *   <li><b>Item 2 — the unreachable in-water multiplier (upstream typo).</b> {@code Config.java:570-578}
 *       declares two <em>different</em> fields under the <em>same</em> path string,
 *       {@code "Temperature Influence Outside Distance Multiplier"}:
 *       {@code tempInfluenceInWaterDistMultiplier} (default {@code 0.25}) and
 *       {@code tempInfluenceOutsideDistMultiplier} (default {@code 0.5}). One path in the spec means
 *       last writer wins, so the in-water multiplier is unreachable and silently reads the outside
 *       value. This renames the first of the two to
 *       {@code "Temperature Influence In Water Distance Multiplier"}, which is the same fix the
 *       Legendary Survival Lite fork applies at source level.
 *       <b>This changes gameplay:</b> underwater thermal reach drops from 0.5&times; to its intended
 *       0.25&times; of the maximum influence distance.</li>
 *   <li><b>Item 4 — four expensive shipped defaults.</b> The temperature block scan, the temperature
 *       tick, the routine sync packet and the wetness tick all default to values that cost far more
 *       than they buy on a large modpack. Note this changes <em>defaults only</em>: an LSO config
 *       file that already exists on disk keeps whatever it already says.</li>
 *   <li><b>Item 4b — the generated comments that sit next to those defaults.</b> LSO's comments were
 *       written for its original values, so rewriting a default without rewriting its comment can
 *       leave a freshly generated {@code legendarysurvivaloverhaul-common.toml} contradicting
 *       itself. One of the four is genuinely wrong once patched ({@code Wetness Tick Timer}'s
 *       comment states "every 10 ticks" in prose); two more are still accurate but unhelpfully
 *       silent about why their new default is so much lower than upstream's. All three are brought
 *       in line with the Lite fork's wording. {@code Routine Packet Sync} is deliberately left
 *       alone — its comment carries no number and the fork did not touch it either.
 *       <b>These handlers read the same {@code overridePerformanceDefaults} toggle as the values
 *       they describe</b>, so turning the values off cannot leave a comment claiming 30 above a
 *       value of 10.</li>
 *   <li><b>Item 1a — list defaults that cannot pass their own validator.</b> Three
 *       {@code defineListAllowEmpty} defaults ship ids belonging to optional mods
 *       ({@code alexscaves}, {@code immersive_machinery}, {@code farmersdelight}) while their element
 *       validators ({@code Config::validateEntityType} / {@code Config::validateEffectName}) demand
 *       live registry presence. With those mods absent the shipped default can never validate, so
 *       Forge corrects and rewrites the file, re-reads it, fails again, and loops. Stripping the
 *       absent-mod ids out of the defaults removes the root cause for the shipped values.
 *       (Hand-typed bad ids are a separate matter — that is item 1b's validator relaxation, which is
 *       audited and decided independently.)</li>
 * </ul>
 *
 * <h2>Why the toggles come from {@link LsoEarlyConfig} and not {@code LsoBridgeConfig}</h2>
 * These handlers run while LSO's {@code Config} class is being <em>initialised</em>, during LSO's
 * mod construction. {@code mods.toml} orders BuildingBridges <b>AFTER</b> LSO, so BuildingBridges'
 * own Forge config is not loaded yet at that moment and
 * {@code ForgeConfigSpec.ConfigValue#get()} throws {@link IllegalStateException} until it is —
 * config-gating these the normal way would crash startup rather than merely misbehave.
 * {@link LsoEarlyConfig} therefore parses the very same
 * {@code config/buildingbridges/legendarysurvivaloverhaul-advisories.toml} file directly with
 * NightConfig and can never throw. The keys stay declared in {@code LsoBridgeConfig} so the file is
 * still generated with proper comments; one file, two readers.
 *
 * <h2>Injection notes</h2>
 * <ul>
 *   <li>{@code remap = false} on the {@code @Mixin} and on every selector — LSO's own members keep
 *       their source names in the shipped jar, and so do Forge's own
 *       ({@code ForgeConfigSpec$Builder}); only <em>Minecraft</em>-owned members are reobfuscated.</li>
 *   <li>Every {@code @ModifyArg} is bounded by a {@link Slice} anchored on a string constant that is
 *       <b>unique in the whole of {@code Config.java}</b> (verified against
 *       {@code reference/LegendarySurvivalOverhaul-1.20.1/}), plus {@code ordinal = 0} on the
 *       {@code INVOKE}. The ordinal is load-bearing: a slice with only a {@code from} bound runs to
 *       the end of the method, so without it every later call of the same shape in the constructor
 *       would be modified too.</li>
 *   <li>Item 2 anchors on the {@code .comment(...)} line directly above its call, <b>not</b> on the
 *       key string — the key string is exactly what is duplicated across the two call sites, so it
 *       cannot tell them apart, and hitting the wrong one would silently retune the <em>outside</em>
 *       multiplier instead. The chosen anchor is the only line in the file that lacks the leading
 *       space every other comment line has.</li>
 *   <li>{@code require = 1} everywhere, so a moved target fails loudly instead of no-op'ing. It does
 *       <em>not</em> protect against a slice matching the wrong instruction — that is what the
 *       uniqueness check above is for.</li>
 *   <li><b>{@code ForgeConfigSpec.Builder} has TWO {@code comment} overloads and the item-4b
 *       handlers target both — do not "unify" them.</b> Forge declares
 *       {@code comment(String)} <em>and</em> {@code comment(String...)} (verified in the
 *       {@code 1.20.1-47.4.10} sources; identical in {@code 47.2.0}, and LSO 2.4.6 builds against
 *       {@code 47.4.0}). Java overload resolution picks the non-varargs form for a call with
 *       exactly one {@code String}, so {@code .comment(a)} compiles to
 *       {@code comment(Ljava/lang/String;)} and only {@code .comment(a, b)} compiles to
 *       {@code comment([Ljava/lang/String;)}. Retargeting a single-argument call site at the array
 *       descriptor would match nothing and trip {@code require = 1} at launch.</li>
 *   <li><b>Extra comment <em>lines</em> do not need extra {@code comment} arguments.</b> Forge
 *       accumulates every {@code addComment} into one list and emits
 *       {@code Joiner.on("\n").join(list)}, so a single argument containing {@code \n} produces a
 *       byte-identical config comment to two separate arguments. That is what lets the two
 *       single-argument call sites gain the fork's second line without changing the call shape.</li>
 * </ul>
 *
 * <p>Target is the {@code public static} nested class {@code Config.Common}; the injected method is
 * its package-private constructor {@code Common(ForgeConfigSpec.Builder)}, which it declares itself.
 *
 * <p>Gated in {@code BuildingBridgesMixinPlugin} on LSO presence + the 2.4.6 pin.
 */
@Mixin(value = Config.Common.class, remap = false)
public abstract class LsoConfigPatchMixin {

    // ----------------------------------------------------------------------------------------
    // Item 2 — give the in-water distance multiplier its own, reachable config key.
    // ----------------------------------------------------------------------------------------

    @ModifyArg(
            method = "<init>(Lnet/minecraftforge/common/ForgeConfigSpec$Builder;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$Builder;defineInRange(Ljava/lang/String;DDD)Lnet/minecraftforge/common/ForgeConfigSpec$DoubleValue;",
                    ordinal = 0,
                    remap = false),
            slice = @Slice(
                    from = @At(
                            value = "CONSTANT",
                            args = "stringValue=The under water maximum distance is defined as the maximum distance * this value",
                            remap = false)),
            index = 0,
            require = 1,
            remap = false)
    private String buildingbridges$renameInWaterDistanceKey(String originalKey) {
        if (!LsoEarlyConfig.fixInWaterDistanceKey()) {
            return originalKey;
        }
        return "Temperature Influence In Water Distance Multiplier";
    }

    // ----------------------------------------------------------------------------------------
    // Item 4 — cheaper defaults for the four hot integer settings.
    // ----------------------------------------------------------------------------------------

    /** {@code Temperature Influence Maximum Distance}: 20 -> 8 (range 1..40). */
    @ModifyArg(
            method = "<init>(Lnet/minecraftforge/common/ForgeConfigSpec$Builder;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$Builder;defineInRange(Ljava/lang/String;III)Lnet/minecraftforge/common/ForgeConfigSpec$IntValue;",
                    ordinal = 0,
                    remap = false),
            slice = @Slice(
                    from = @At(
                            value = "CONSTANT",
                            args = "stringValue=Temperature Influence Maximum Distance",
                            remap = false)),
            index = 1,
            require = 1,
            remap = false)
    private int buildingbridges$tempInfluenceMaximumDistanceDefault(int original) {
        return LsoEarlyConfig.overridePerformanceDefaults() ? 8 : original;
    }

    /** {@code Temperature Tick Time}: 20 -> 60 (range 5..Integer.MAX_VALUE). */
    @ModifyArg(
            method = "<init>(Lnet/minecraftforge/common/ForgeConfigSpec$Builder;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$Builder;defineInRange(Ljava/lang/String;III)Lnet/minecraftforge/common/ForgeConfigSpec$IntValue;",
                    ordinal = 0,
                    remap = false),
            slice = @Slice(
                    from = @At(
                            value = "CONSTANT",
                            args = "stringValue=Temperature Tick Time",
                            remap = false)),
            index = 1,
            require = 1,
            remap = false)
    private int buildingbridges$tempTickTimeDefault(int original) {
        return LsoEarlyConfig.overridePerformanceDefaults() ? 60 : original;
    }

    /** {@code Routine Packet Sync}: 30 -> 120 (range 1..Integer.MAX_VALUE). */
    @ModifyArg(
            method = "<init>(Lnet/minecraftforge/common/ForgeConfigSpec$Builder;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$Builder;defineInRange(Ljava/lang/String;III)Lnet/minecraftforge/common/ForgeConfigSpec$IntValue;",
                    ordinal = 0,
                    remap = false),
            slice = @Slice(
                    from = @At(
                            value = "CONSTANT",
                            args = "stringValue=Routine Packet Sync",
                            remap = false)),
            index = 1,
            require = 1,
            remap = false)
    private int buildingbridges$routinePacketSyncDefault(int original) {
        return LsoEarlyConfig.overridePerformanceDefaults() ? 120 : original;
    }

    /** {@code Wetness Tick Timer}: 10 -> 30 (range 1..100000). */
    @ModifyArg(
            method = "<init>(Lnet/minecraftforge/common/ForgeConfigSpec$Builder;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$Builder;defineInRange(Ljava/lang/String;III)Lnet/minecraftforge/common/ForgeConfigSpec$IntValue;",
                    ordinal = 0,
                    remap = false),
            slice = @Slice(
                    from = @At(
                            value = "CONSTANT",
                            args = "stringValue=Wetness Tick Timer",
                            remap = false)),
            index = 1,
            require = 1,
            remap = false)
    private int buildingbridges$wetnessTickTimerDefault(int original) {
        return LsoEarlyConfig.overridePerformanceDefaults() ? 30 : original;
    }

    // ----------------------------------------------------------------------------------------
    // Item 4b — keep LSO's own generated comments honest about the defaults patched just above.
    //
    // Each of these anchors its slice on the COMMENT STRING, whose LDC immediately precedes the
    // comment() call it belongs to. Anchoring on the entry's config KEY instead would be wrong in
    // a way `require = 1` cannot catch: the key's LDC is emitted AFTER comment() returns, so a
    // slice starting there would run on to the NEXT entry and silently rewrite the documentation
    // of a setting we never meant to touch.
    //
    // Every anchor below was checked to occur exactly once in LSO 2.4.6's Config.java. Mixin does
    // not trim `args`, so the leading space each LSO comment line carries is part of the anchor
    // and must be preserved verbatim.
    //
    // NOTE: `Routine Packet Sync` (30 -> 120) deliberately gets NO handler. Its comment states no
    // number — " Lower values will increase accuracy at the cost of performance." is still true at
    // 120 — and the Lite fork left it untouched as well. Adding one here would be drift, not parity.
    //
    // NOTE: the in-water multiplier's comment (item 2's slice anchor,
    // "The under water maximum distance ...") must never gain a handler here. Its LDC is a
    // load-bearing bytecode anchor; a @ModifyArg on that call would not remove the LDC, but the
    // literal itself must stay exactly as LSO ships it.
    // ----------------------------------------------------------------------------------------

    /**
     * {@code Temperature Influence Maximum Distance} — the comment is accurate but says nothing
     * about cost, which is unhelpful next to a default we just cut from 20 to 8. Appends the
     * fork's guidance line.
     *
     * <p>Single-argument call site, so the target is {@code comment(String)}, and the extra line is
     * carried as an embedded {@code \n} rather than a second argument (see the class javadoc — the
     * generated file is identical either way). Appending to {@code original} rather than restating
     * it keeps LSO's own sentence authoritative.
     */
    @ModifyArg(
            method = "<init>(Lnet/minecraftforge/common/ForgeConfigSpec$Builder;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$Builder;comment(Ljava/lang/String;)Lnet/minecraftforge/common/ForgeConfigSpec$Builder;",
                    ordinal = 0,
                    remap = false),
            slice = @Slice(
                    from = @At(
                            value = "CONSTANT",
                            args = "stringValue= Maximum influence distance, in blocks, where thermal sources will have an effect on temperature.",
                            remap = false)),
            index = 0,
            require = 1,
            remap = false)
    private String buildingbridges$tempInfluenceMaximumDistanceComment(String original) {
        if (!LsoEarlyConfig.overridePerformanceDefaults()) {
            return original;
        }
        return original
                + "\n This value dominates the cost of the temperature block scan: the searched"
                + " volume scales roughly with the cube of this distance, so lower values are"
                + " significantly cheaper.";
    }

    /**
     * {@code Temperature Tick Time} — same treatment as the maximum distance above: accurate, but
     * silent about the fact that this interval is what gates the expensive block scan, which is the
     * whole reason the default moves from 20 to 60. Appends the fork's guidance line.
     *
     * <p>Single-argument call site, so the target is {@code comment(String)}.
     */
    @ModifyArg(
            method = "<init>(Lnet/minecraftforge/common/ForgeConfigSpec$Builder;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$Builder;comment(Ljava/lang/String;)Lnet/minecraftforge/common/ForgeConfigSpec$Builder;",
                    ordinal = 0,
                    remap = false),
            slice = @Slice(
                    from = @At(
                            value = "CONSTANT",
                            args = "stringValue= Amount of time in ticks between 2 player temperature modification. The bigger is this value, the more time it takes between temperature adjustments.",
                            remap = false)),
            index = 0,
            require = 1,
            remap = false)
    private String buildingbridges$tempTickTimeComment(String original) {
        if (!LsoEarlyConfig.overridePerformanceDefaults()) {
            return original;
        }
        return original
                + "\n This controls how often the (expensive) temperature block scan runs; higher"
                + " values are significantly cheaper.";
    }

    /**
     * {@code Wetness Tick Timer} — the only one of the three that is genuinely <em>wrong</em> once
     * patched, rather than merely thin: LSO's second comment line spells the default out in prose
     * (" By default, every 10 ticks, ...") while the value above is now 30, so a freshly generated
     * config file would contradict itself.
     *
     * <p>Two-argument call site, so the target is {@code comment(String...)} and {@code index = 0}
     * receives the whole {@code String[]}. Because a middle element has to be corrected — not just
     * appended to — the array is restated in full rather than copied and edited; element 0 is
     * reproduced verbatim from LSO 2.4.6 and elements 1 and 2 match the fork exactly.
     * {@code original} is never mutated: it is live caller state on the operand stack, and writing
     * through it would corrupt the builder call even in the branch where we return it unchanged.
     */
    @ModifyArg(
            method = "<init>(Lnet/minecraftforge/common/ForgeConfigSpec$Builder;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$Builder;comment([Ljava/lang/String;)Lnet/minecraftforge/common/ForgeConfigSpec$Builder;",
                    ordinal = 0,
                    remap = false),
            slice = @Slice(
                    from = @At(
                            value = "CONSTANT",
                            args = "stringValue= How frequently the wetness is modified.",
                            remap = false)),
            index = 0,
            require = 1,
            remap = false)
    private String[] buildingbridges$wetnessTickTimerComment(String[] original) {
        if (!LsoEarlyConfig.overridePerformanceDefaults()) {
            return original;
        }
        return new String[] {
                " How frequently the wetness is modified.",
                " By default, every 30 ticks, the wetness will either increase or decrease, based on the conditions.",
                " Higher values are cheaper to compute."
        };
    }

    // ----------------------------------------------------------------------------------------
    // Item 1a — list defaults that can pass their own validator with no optional mod installed.
    // ----------------------------------------------------------------------------------------

    /**
     * {@code Wetness Immunity Mounts}: drop all five entries. Every shipped id belongs to Alex's
     * Caves or Immersive Machinery, so with neither installed the whole default is invalid; the
     * empty list is the only self-valid value, and the setting is opt-in by nature anyway.
     */
    @ModifyArg(
            method = "<init>(Lnet/minecraftforge/common/ForgeConfigSpec$Builder;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$Builder;defineListAllowEmpty(Ljava/lang/String;Ljava/util/List;Ljava/util/function/Predicate;)Lnet/minecraftforge/common/ForgeConfigSpec$ConfigValue;",
                    ordinal = 0,
                    remap = false),
            slice = @Slice(
                    from = @At(
                            value = "CONSTANT",
                            args = "stringValue=Wetness Immunity Mounts",
                            remap = false)),
            index = 1,
            require = 1,
            remap = false)
    private List<String> buildingbridges$wetnessImmunityMountsDefault(List<String> original) {
        return LsoEarlyConfig.fixInvalidListDefaults() ? List.of() : original;
    }

    /**
     * {@code Passive Limb Regeneration On Effects}: drop {@code farmersdelight:comfort} only, keep
     * {@code minecraft:regeneration} — the vanilla entry always validates, so removing it would
     * change behaviour for no reason.
     */
    @ModifyArg(
            method = "<init>(Lnet/minecraftforge/common/ForgeConfigSpec$Builder;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$Builder;defineListAllowEmpty(Ljava/lang/String;Ljava/util/List;Ljava/util/function/Predicate;)Lnet/minecraftforge/common/ForgeConfigSpec$ConfigValue;",
                    ordinal = 0,
                    remap = false),
            slice = @Slice(
                    from = @At(
                            value = "CONSTANT",
                            args = "stringValue=Passive Limb Regeneration On Effects",
                            remap = false)),
            index = 1,
            require = 1,
            remap = false)
    private List<String> buildingbridges$passiveLimbRegenerationEffectsDefault(List<String> original) {
        return LsoEarlyConfig.fixInvalidListDefaults() ? List.of("minecraft:regeneration") : original;
    }

    /**
     * {@code First Aid Supplies Boosted On Effects}: same treatment as the passive-regeneration
     * list above — drop {@code farmersdelight:comfort}, keep {@code minecraft:regeneration}.
     */
    @ModifyArg(
            method = "<init>(Lnet/minecraftforge/common/ForgeConfigSpec$Builder;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$Builder;defineListAllowEmpty(Ljava/lang/String;Ljava/util/List;Ljava/util/function/Predicate;)Lnet/minecraftforge/common/ForgeConfigSpec$ConfigValue;",
                    ordinal = 0,
                    remap = false),
            slice = @Slice(
                    from = @At(
                            value = "CONSTANT",
                            args = "stringValue=First Aid Supplies Boosted On Effects",
                            remap = false)),
            index = 1,
            require = 1,
            remap = false)
    private List<String> buildingbridges$firstAidSuppliesBoostedEffectsDefault(List<String> original) {
        return LsoEarlyConfig.fixInvalidListDefaults() ? List.of("minecraft:regeneration") : original;
    }
}
