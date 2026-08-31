package com.temog.notminelegacy.buildingbridges.effectswirl.client;

/**
 * Canonical constants for the generated 8x8 symbolic status-effect particles.
 *
 * <p>The bundled Python generator mirrors these values. Output pixels are deliberately placed
 * at native resolution with binary alpha: there is no icon resampling, supersampling, halo,
 * glow, shimmer, or rim-darkening stage. Up to five hue-shifted tones provide a hard outline and
 * separated shadow, base, light, and highlight bands, but the glyph library is deliberately
 * sparse (REV 6 density pass) — small/scattered glyphs may collapse to as few as three tones
 * rather than always spending the full five, matching Particle Effects' own measured ~26%
 * coverage and ~3.6-tone average instead of a uniformly filled disc. A meaningfully chromatic
 * registered potion tint supplies the palette hue; only degenerate registered colours fall back
 * to a saturated histogram peak from the icon, and genuinely neutral sources remain neutral.
 *
 * <p><b>Lightness is anchored to the chosen colour source, not a fixed ramp (REV 6 correction).</b>
 * The five tone bands are computed as a room-adaptive spread around the source's own HSL
 * lightness ({@code base} sits at, or as near as the legal range allows to, that lightness) —
 * replacing an earlier scheme with five fixed absolute lightness constants, which remapped every
 * effect into the same mid-range band and rendered pale registered colours (e.g. a near-white
 * potion tint) as dark mid-tone mush. See {@link #PALETTE_LIGHTNESS_GAP}.
 *
 * <p><b>Keyword selection is head-noun-first, with a modifier accent (REV 7).</b> English
 * compound effect names put the HEAD noun last — "lava vision" is a kind of vision, "poison
 * resistance" is a kind of resistance — so the keyword scan in {@link NativeSwirlGenerator} now
 * walks name tokens right to left and keeps the rightmost dictionary hit, instead of the leftmost
 * (which used to pick up incidental leading words: "lava_vision" rendered as a flame and never
 * reached "vision"). A second token that also maps to a family, besides the head, contributes a
 * small accent motif composited around the head glyph rather than being discarded, so both the
 * subject and its context read in the icon. This pass also adds ten new head glyphs/families for
 * status-effect concepts that previously had no keyword at all.
 *
 * <p><b>Semantic collision fallback (REV 8).</b> The set-aware allocator in
 * {@link NativeSwirlGenerator#assignGlyphs} used to treat a family as fully claimed the instant
 * any effect used it, so a second effect preferring that same family was bumped to whatever
 * family happened to be least-used across the whole set — often one with no conceptual
 * relationship at all ("resilience" landing on "wave", "fear" landing on "rook"). Collisions now
 * fall through three tiers before a choice is made: another VARIANT of the same preferred family
 * first (a family is only truly exhausted once every one of its variants is claimed), then the
 * family's curated semantic neighbours (meaning-adjacent families, e.g. shield to rook to anchor
 * to chain, never shield to wave), and only as a genuine last resort the old least-used-family
 * behaviour, which is now logged rather than silent. "shield" and "eye" each gained a second
 * variant since real effect names collide on them often enough that tier 1 alone resolves most
 * previously-reported cases.
 *
 * <p><b>REV 9.</b> Repaired the Python engine's {@code render_fallback_frame} (it referenced
 * palette-lightness constants deleted by the REV 6 rewrite, so {@code --fallback} mode raised
 * {@code NameError} and produced zero output); added {@code remedy}/{@code cure}/{@code
 * antidote}/{@code restore} (HEART) and {@code inebriation}/{@code inebriated}/{@code drunk}/
 * {@code tipsy}/{@code intoxicated} (SPIRAL) to the keyword dictionary so "aether:remedy" and
 * "aether:inebriation" resolve meaningfully instead of falling to the arbitrary hash-picked
 * last-resort tier.
 *
 * <p><b>REV 10 (deep cleanup + per-effect procedural variation).</b> Removed the dead 24x24-era
 * debug-frame plane both engines still carried (halo/emblem/shimmer/sparkle layers nothing ever
 * read) and the unused per-{@code Glyph} {@code FormClass} tag, {@code SourceDecision}'s
 * always-constant percentile/chroma-forced fields, and the compatibility {@code generate}
 * overloads nothing called -- all proven byte-identical before/after against the full covered
 * set. On that frozen baseline: every OTHER name token that maps to a family (not just the first)
 * may contribute its own accent, right-to-left, budget-capped exactly as before; 1-3 structural
 * mutations (mirror, limb/pixel offset, stroke-weight nudge, accent corner re-pick, frame-2
 * state-change variation) are chosen deterministically from the effect id's own CRC32 and
 * composed over the row-grid representation; and, when an icon is staged, coarse bounding-box
 * features (never the icon's own pixels) nudge which mutation options are preferred. A final
 * validity re-check guarantees the composed result can never breach the coverage/tone/frame-diff
 * contract. Both engines remain pixel-identical.
 */
public final class GeneratedSwirlArtSpec {
    public static final int ART_SPEC_VERSION = 12;
    public static final int FRAME_COUNT = 2;
    public static final int CYCLE_TICKS = 16;
    public static final int SPRITE_SIZE = 8;

    /** Alpha threshold used by both icon staging and coarse icon-form analysis. */
    public static final int TRIM_ALPHA_THRESHOLD = 8;

    /**
     * REV 6 (density): permitted opaque-pixel coverage per rendered 8x8 frame, replacing the
     * rev-1..5 14-34px rule. Measured against Particle Effects' own 40 reference textures
     * (mean 26.0% of 64px, 9.4-53.1% range) — our sparser cap of 26px (40.6%) intentionally
     * undercuts PE's own max so nothing we produce reads as a filled disc.
     */
    public static final int COVERAGE_MIN_PX = 6;
    public static final int COVERAGE_MAX_PX = 26;
    /**
     * REV 6 (density): permitted distinct rendered-tone count per frame. Small/sparse glyphs
     * are expected to land at the low end (3-4); only the larger/denser glyphs use the full
     * five-tone ramp.
     */
    public static final int TONE_MIN_COUNT = 3;
    public static final int TONE_MAX_COUNT = 5;

    /** Registered effect colours meeting these bounds are the authoritative palette source. */
    public static final double REGISTERED_COLOR_MIN_SATURATION = 0.25;
    public static final double REGISTERED_COLOR_MIN_LIGHTNESS = 0.08;
    public static final double REGISTERED_COLOR_MAX_LIGHTNESS = 0.90;
    /** Degenerate registered colours use a quantized saturated-colour peak from the icon. */
    public static final double ICON_CLUSTER_MIN_SATURATION = 0.35;
    public static final double ICON_CLUSTER_MIN_LIGHTNESS = 0.08;
    public static final double ICON_CLUSTER_MAX_LIGHTNESS = 0.92;
    /** Rejects isolated coloured highlights in otherwise neutral scene icons. */
    public static final double ICON_CLUSTER_MIN_OPAQUE_FRACTION = 0.06;
    public static final int ICON_CLUSTER_CHANNEL_SHIFT = 4;
    /** Neutral sources retain at most this much of their own chroma; no hue is invented. */
    public static final double PALETTE_NEUTRAL_SATURATION_CAP = 0.12;
    public static final double PALETTE_BASE_SATURATION_FLOOR = 0.52;
    public static final double PALETTE_OUTLINE_SATURATION_FLOOR = 0.30;
    public static final double PALETTE_SHADOW_SATURATION_FLOOR = 0.38;
    public static final double PALETTE_LIGHT_SATURATION_FLOOR = 0.48;
    public static final double PALETTE_HIGHLIGHT_SATURATION_FLOOR = 0.34;
    public static final double PALETTE_OUTLINE_HUE_SHIFT = 36.0;
    public static final double PALETTE_SHADOW_HUE_SHIFT = 24.0;
    public static final double PALETTE_LIGHT_HUE_SHIFT = -10.0;
    public static final double PALETTE_HIGHLIGHT_HUE_SHIFT = -18.0;
    /**
     * REV 6 (lightness correction): nominal lightness delta between adjacent tone bands
     * (outline/shadow/base/light/highlight), applied symmetrically around the source colour's
     * own lightness rather than at fixed absolute positions. Tuned against all 32 of the user's
     * real covered effects: measured mean absolute delta between the opaque-pixel-weighted
     * rendered lightness and the registered hex's own lightness is ~0.06, worst-case pale-effect
     * delta ~-0.14 (both well inside the ±0.15 / -0.20 targets) at this value. A wider gap (e.g.
     * the old 0.14) drags the mean too far from pale registered colours once outline pixels
     * dominate the sprite, which REV 6's density pass makes the common case.
     */
    public static final double PALETTE_LIGHTNESS_GAP = 0.05;
    /**
     * The anchor lightness (source colour's own HSL lightness) is clamped to this range before
     * the gap spread is applied, so a genuinely degenerate (e.g. pure-black neutral) source
     * still leaves enough room for five numerically distinct bands instead of collapsing several
     * of them to the same value. Registered/icon-cluster sources are already gated well inside
     * this range ({@code [0.08, 0.92]}); only the neutral fallback's unbounded lightness can
     * reach these edges.
     */
    public static final double PALETTE_LIGHTNESS_ANCHOR_MIN = 0.04;
    public static final double PALETTE_LIGHTNESS_ANCHOR_MAX = 0.96;

    public static final double FORM_WIDE_ASPECT = 1.35;
    public static final double FORM_TALL_ASPECT = 0.74;
    public static final double FORM_SCATTERED_FILL = 0.34;
    public static final double FORM_RING_MAX_FILL = 0.60;
    public static final double FORM_CROSS_MAX_FILL = 0.43;
    public static final double FORM_RADIAL_MISMATCH_MAX = 0.18;
    public static final double FORM_CENTERED_OFFSET_MAX = 0.10;
    /**
     * REV 10 (icon-feature modulation): an icon whose opaque pixels fill this much of its own
     * bounding box reads as visually "dense/solid" rather than "open/linework" -- nudges the
     * structural-mutation pass toward its thicker stroke option instead of thinner. Coarse
     * feature only, never the icon's own pixels/silhouette.
     */
    public static final double ICON_DENSE_FILL_RATIO = 0.55;

    private GeneratedSwirlArtSpec() {}
}
