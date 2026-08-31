#!/usr/bin/env python3
# -*- coding: utf-8 -*-
# SCRIPT_VERSION: 13
"""Deterministic 8x8 symbolic status-effect particle renderer.

The Java engine mirrors this glyph library, keyword dictionary, coarse icon-form classifier,
CRC32 selection order, and sorted-set collision allocator. Icon pixels are never resampled or
rendered as the glyph. Every output pixel is placed directly at 8x8 with binary alpha, up to
five hue-shifted tones, no halo, and no glow. A meaningful registered potion tint is the primary
colour source; only degenerate tints use the most-saturated dominant icon-colour cluster.
Neutral sources never receive an invented hue.

REV 6 (density): the glyph library favours open/outline/scattered silhouettes over filled
discs, targeting Particle Effects' own measured ~26% coverage (was ~41%) -- small/sparse
glyphs may render as few as three tones rather than always spending the full five.

REV 6 (lightness correction): tone lightness is anchored to the chosen colour source's own
HSL lightness (a room-adaptive spread around it) instead of a fixed absolute ramp, so a pale
registered colour renders pale instead of being remapped into the same mid-dark band as every
other effect. See PALETTE_LIGHTNESS_GAP.

REV 7 (head-noun-first keyword scan + modifier accent): English compound effect names put the
HEAD noun last -- "lava vision" is a kind of vision, "poison resistance" is a kind of
resistance -- so ``keyword_glyph`` now scans name tokens RIGHT TO LEFT and returns the first
(rightmost) dictionary hit, falling back leftward only when nothing to its right matched. The
previous left-to-right scan picked up incidental leading words ("lava_vision" -> "lava" ->
flame) and never reached the actual subject of the name. A second, independent scan
(``keyword_modifier``) looks for one more token -- other than the head -- that ALSO maps to a
(different) family; when found, its family contributes a tiny 2-6px ACCENT_MOTIFS overlay
composited around the head glyph (e.g. lava_vision's flame lick beside its eye) instead of
being discarded, so the chosen family and its context both read in the final icon. The
palette/lightness/coverage machinery below is untouched by this pass -- the accent is spliced
into the glyph's own row-strings before they ever reach the renderer, so it is subject to the
exact same tone/coverage rules as a hand-authored glyph.

REV 8 (semantic collision fallback): the set-aware allocator (``assign_glyphs``) used to treat a
family as fully claimed the instant ANY effect used it, so a second effect preferring that same
family was bumped to whatever family happened to be least-used across the whole set -- often a
family with no conceptual relationship at all ("resilience" landing on "wave", "fear" landing on
"rook"). Collisions now fall through three tiers before a choice is made, in order: (1) another
VARIANT of the same preferred family (a family is only truly exhausted once every one of its
variants -- e.g. skull/skull_horned/skull_cracked/skull_hollow -- is already spoken for; each
variant already carries its own guaranteed-unique silhouette, so reusing a family via a different
variant is free), (2) the family's hand-curated ``SEMANTIC_NEIGHBORS`` -- meaning-adjacent
families walked in order (shield -> rook -> anchor -> chain, never shield -> wave), and only then
(3) the old least-used-family behaviour, which is now logged to stderr so a genuine last resort
is never silent. "shield" and "eye" each gained a second variant (``shield_cross``,
``eye_narrow``) since real-world effect names collide on them often enough that tier 1 alone
resolves most of the previously-reported cases. The keyword dictionary also gained a few missing
synonyms (``dread``, ``fury``, ``wrath``, ``perception``, ``awareness``) and moved ``valor``/
``valour`` out of "asterisk" into "wing", where they belong next to "valkyrie".

REV 9 (fallback repair + last-resort cleanup): ``render_fallback_frame`` referenced five
``PALETTE_*_LIGHTNESS`` constants that no longer exist -- they belonged to the pre-REV-6 fixed
absolute lightness ramp and were removed when the palette was rewritten to anchor lightness to
each effect's own colour (``palette_lightness_bands``). This left ``--fallback`` mode raising a
``NameError`` for both frames and producing zero output. Repaired to build its neutral (fully
desaturated, no invented hue) five-band ramp the same way every other palette does: spread via
``palette_lightness_bands`` around a fixed ``FALLBACK_LIGHTNESS_ANCHOR`` (there is no per-effect
colour source to anchor to). Separately, ``aether:inebriation`` and ``aether:remedy`` matched no
keyword at all and were falling all the way to the arbitrary hash-picked last-resort tier --
stealing ``wide_eye`` and ``barb`` from effects that had a genuine claim on them via
``SEMANTIC_NEIGHBORS`` ("fear" and "debilitating_sting" respectively). Added ``inebriation``/
``inebriated``/``drunk``/``tipsy``/``intoxicated`` to "spiral" (dizziness/nausea family, alongside
``dizzy``/``nausea``) and ``remedy``/``cure``/``antidote``/``restore`` to "heart" (healing
family), so both resolve meaningfully and the last-resort tier is no longer reachable by either.

REV 10 (deep cleanup + per-effect procedural variation): removed the dead 24x24-era debug-frame
plane (``render_effect_frames``' ``with_debug``/``halo``/``shimmer``/``sparkles`` dict, never
constructed by any real caller) and the ``noise_enabled`` passthrough it existed alongside --
symbolic 8x8 art has no noise, so nothing ever varied it from its default. Behaviour was proven
byte-identical against the full 32-effect covered set before and after.

On top of that frozen baseline: (A) ``keyword_modifiers`` generalises REV 7's single modifier
accent to EVERY other family-mapped token in the name, right-to-left, budget-capped by the same
collision/coverage rule a single accent already used (``apply_modifier_accents``). (B) 1-3
structural mutations -- horizontal mirror, a limb/isolated-pixel offset, a stroke-weight nudge,
an accent corner re-pick, and a frame-2 state-change variation -- are chosen deterministically
from ``effect_seed`` (CRC32 of the full ``namespace:path`` id, so even an unmapped token still
shapes the outcome) and composed over the row-grid representation (``apply_variation``), so two
effects sharing a base glyph still render distinguishably. (C) When an icon is staged, coarse
bounding-box features (aspect/fill/cluster -- never the icon's own pixels) nudge which mutation
options are preferred (``analyze_icon_features``); an effect with no icon mutates from its name
alone. A final validity re-check (``_valid_rows``) guarantees the composed result can never ship
outside the coverage/tone/frame-diff contract, degrading to the accent-only or fully unmutated
glyph instead.
"""

import colorsys
import json
import re
import sys
import zlib
from pathlib import Path

try:
    from PIL import Image
except ImportError:
    sys.stderr.write(
        "SWIRL_GEN_FATAL: Pillow (PIL) is not installed for this Python interpreter\n"
    )
    sys.exit(3)


# Keep these output and selection constants in parity with GeneratedSwirlArtSpec.
SCRIPT_VERSION = 13
ART_SPEC_VERSION = 12
FRAME_COUNT = 2
CYCLE_TICKS = 16
CANVAS = 8
TRIM_ALPHA_THRESHOLD = 8

# REV 6 (density): permitted opaque-pixel coverage per rendered frame, replacing the
# rev-1..5 14-34px rule (see GeneratedSwirlArtSpec.COVERAGE_MIN_PX/MAX_PX).
COVERAGE_MIN_PX = 6
COVERAGE_MAX_PX = 26
# REV 6 (density): permitted distinct rendered-tone count per frame; small/sparse glyphs are
# expected at the low end (3-4), larger/denser ones use the full five-tone ramp.
TONE_MIN_COUNT = 3
TONE_MAX_COUNT = 5

REGISTERED_COLOR_MIN_SATURATION = 0.25
REGISTERED_COLOR_MIN_LIGHTNESS = 0.08
REGISTERED_COLOR_MAX_LIGHTNESS = 0.90
ICON_CLUSTER_MIN_SATURATION = 0.35
ICON_CLUSTER_MIN_LIGHTNESS = 0.08
ICON_CLUSTER_MAX_LIGHTNESS = 0.92
ICON_CLUSTER_MIN_OPAQUE_FRACTION = 0.06
ICON_CLUSTER_CHANNEL_SHIFT = 4
PALETTE_NEUTRAL_SATURATION_CAP = 0.12
PALETTE_BASE_SATURATION_FLOOR = 0.52
PALETTE_OUTLINE_SATURATION_FLOOR = 0.30
PALETTE_SHADOW_SATURATION_FLOOR = 0.38
PALETTE_LIGHT_SATURATION_FLOOR = 0.48
PALETTE_HIGHLIGHT_SATURATION_FLOOR = 0.34
PALETTE_OUTLINE_HUE_SHIFT = 36.0
PALETTE_SHADOW_HUE_SHIFT = 24.0
PALETTE_LIGHT_HUE_SHIFT = -10.0
PALETTE_HIGHLIGHT_HUE_SHIFT = -18.0
# REV 6 (lightness correction): nominal delta between adjacent tone bands, spread
# symmetrically around the chosen colour source's own lightness (room-adaptive at the
# extremes) instead of five fixed absolute lightness constants -- see
# GeneratedSwirlArtSpec.PALETTE_LIGHTNESS_GAP for the full rationale and tuning notes.
PALETTE_LIGHTNESS_GAP = 0.05
# The anchor lightness is clamped to this range before the gap spread is applied so a
# genuinely degenerate (e.g. pure-black neutral) source still leaves room for five
# numerically distinct bands. Registered/icon-cluster sources are already gated well inside
# this range; only the neutral fallback's unbounded lightness can reach these edges.
PALETTE_LIGHTNESS_ANCHOR_MIN = 0.04
PALETTE_LIGHTNESS_ANCHOR_MAX = 0.96
# REV 9 (fallback repair): the runtime-tintable fallback frames (see ``render_fallback_frame``)
# have no per-effect colour to anchor lightness to, so they use this fixed mid-tone anchor
# instead -- comfortably inside [PALETTE_LIGHTNESS_ANCHOR_MIN, PALETTE_LIGHTNESS_ANCHOR_MAX] so
# `palette_lightness_bands` has full room on both sides and produces five numerically distinct,
# legal lightness values.
FALLBACK_LIGHTNESS_ANCHOR = 0.5

FORM_WIDE_ASPECT = 1.35
FORM_TALL_ASPECT = 0.74
FORM_SCATTERED_FILL = 0.34
FORM_RING_MAX_FILL = 0.60
FORM_CROSS_MAX_FILL = 0.43
FORM_RADIAL_MISMATCH_MAX = 0.18
FORM_CENTERED_OFFSET_MAX = 0.10
# REV 10 (icon-feature modulation): an icon whose opaque pixels fill this much of its own
# bounding box (see ``analyze_icon``'s ``fill_ratio``) reads as visually "dense/solid" rather than
# "open/linework" -- nudges the structural-mutation pass toward its thicker stroke option instead
# of thinner. Coarse feature only, never the icon's own pixels/silhouette.
ICON_DENSE_FILL_RATIO = 0.55

SAFE_KEY_PATTERN = re.compile(r"^[a-z0-9_]{1,64}$")


# Each frame is authored at final resolution. Characters are transparent/dark/base/highlight.
# Library order is load-bearing for the no-icon CRC32 fallback and matches Glyph.values() in Java.
GLYPHS = {
    "arrow": (
        (
            "........", "...2....", "....2...", ".1111.2.",
            "..3....2", ".1111.2.", "....2...", "...2....",
        ),
        (
            "........", "..2.....", "...2....", "1111.2..",
            ".3....2.", "1111.2..", "...2....", "..2.....",
        ),
    ),
    "chevrons": (
        (
            "...2....", "..2.2...", ".23.32..", "21...12.",
            "........", "........", "........", "21...12.",
        ),
        (
            "21...12.", ".23.32..", "..22....", "........",
            "21...12.", "........", "........", "...2....",
        ),
    ),
    "heart": (
        (
            "........", ".13..31.", "1..33..1", ".1....1.",
            "..2..2..", "...22...", "........", "........",
        ),
        (
            "........", "........", ".13..31.", "1..33..1",
            ".1....1.", "..2..2..", "...22...", "........",
        ),
    ),
    "broken_heart": (
        (
            "........", ".13..31.", "1..33..1", ".1......",
            "..1...2.", "...2..2.", "........", "........",
        ),
        (
            "........", ".13..31.", "1..33..1", "1.......",
            "..1....2", "...2...2", "........", "........",
        ),
    ),
    "skull": (
        (
            "........", "..1111..", ".1....1.", "1.3..3.1",
            "12.33.21", ".1....1.", "..1..1..", "........",
        ),
        (
            "........", "..1111..", ".1....1.", "1.3..3.1",
            "12.3...1", ".12..21.", "...11...", "........",
        ),
    ),
    "skull_horned": (
        (
            "1......1", ".1....1.", "..1111..", ".12..21.",
            "1..3...1", ".1....1.", "..1..1..", "........",
        ),
        (
            ".1....1.", "1......1", ".111111.", ".1....1.",
            "1..3...1", ".12...1.", "...11...", "........",
        ),
    ),
    "skull_cracked": (
        (
            "........", "..1111..", ".1....1.", "1.3.3..1",
            "1..3...1", ".1...21.", "..1..1..", "...11...",
        ),
        (
            "........", "..1111..", ".1....1.", "1..3.3.1",
            "1...3..1", ".12...1.", "..1..1..", "...11...",
        ),
    ),
    "skull_hollow": (
        (
            "........", ".111111.", "12.....1", "1.3..3.1",
            "1..33..1", ".1....1.", "..1..1..", "...11...",
        ),
        (
            "........", "..1111..", ".12...1.", "1.3..3.1",
            "1..33..1", ".1....1.", ".1....1.", "..1111..",
        ),
    ),
    "flame": (
        (
            "...1....", "..131...", ".1...1..", "1.....1.",
            ".1...1..", "..222...", "...1....", "........",
        ),
        (
            "....1...", "...131..", "..1...1.", ".1.....1",
            "..1...1.", "...222..", "....1...", "........",
        ),
    ),
    "droplet": (
        (
            "........", "...3....", "..232...", "..123...",
            ".12..2..", ".1....1.", ".1....1.", "..1111..",
        ),
        (
            "........", "....3...", "...232..", "...123..",
            "..123.2.", ".1.....1", ".1.....1", "..11111.",
        ),
    ),
    "droplet_double": (
        (
            ".3...3..", "2.2.2.2.", "1...1...", ".21...1.",
            "..1...1.", "........", "........", "........",
        ),
        (
            "........", "..3...3.", ".2.2.2.2", ".1...1.3",
            "..1..1..", "...1..1.", "........", "........",
        ),
    ),
    "droplet_poison": (
        (
            ".....1..", "...3.2..", "..2.21..", ".12.32..",
            "1..3..1.", ".1....1.", "..1..1..", "...11...",
        ),
        (
            "..1.....", "..2.3...", "..12.2..", "..23.21.",
            ".1..3..1", ".1....1.", "..1..1..", "...11...",
        ),
    ),
    "droplet_split": (
        (
            "...33...", "..2..2..", "........", "..1..1..",
            ".12...1.", "1..33..1", ".1....1.", "........",
        ),
        (
            "........", "...33...", "..2.....", ".1....1.",
            "1..33..1", ".1....1.", "..1..1..", "...11...",
        ),
    ),
    "splash": (
        (
            "..3..2..", "1.......", ".2...3..", ".......1",
            "........", "........", ".1...1..", "...1....",
        ),
        (
            ".....3..", "..2.....", "1...22..", "...3...1",
            "........", "........", ".....1..", ".1......",
        ),
    ),
    "sparkle": (
        (
            "...1....", "...2....", "...3....", "122.2..1",
            "........", "........", "...1....", "........",
        ),
        (
            "1......1", ".2....2.", "..3..3..", "........",
            "........", "..3..3..", "........", "1......1",
        ),
    ),
    "sparkle_diamond": (
        (
            "........", "...1....", "..2.2...", ".23.32..",
            "1.....31", ".2...2..", "........", "...1....",
        ),
        (
            "........", "..1..1..", ".23..32.", "..233...",
            "........", ".2....2.", "..1..1..", "........",
        ),
    ),
    "sparkle_comet": (
        (
            ".....3..", "...233..", "..23..1.", ".1...1..",
            "..1.1...", "...1....", "........", "........",
        ),
        (
            "........", "....3...", "..233...", ".23..1..",
            "1...1...", ".1.1....", "..1.....", "........",
        ),
    ),
    "sparkle_cluster": (
        (
            ".....1..", ".1..2.2.", "1.1.3..1", ".1..2...",
            "...1....", "..1.1...", "...1....", "........",
        ),
        (
            "........", "..1.....", ".1.1..1.", "..1.23..",
            "...1...1", "..1.2...", ".1.1..1.", "..1.....",
        ),
    ),
    "asterisk": (
        (
            "..1..1..", "...22...", "1..33..1", ".2....2.",
            ".2....2.", "1......1", "...22...", "..1..1..",
        ),
        (
            "...1....", ".1.2.1..", "..232...", "12...221",
            "........", ".1...1..", "...1....", "........",
        ),
    ),
    "spiral": (
        (
            "..1111..", ".12..21.", "1..33..1", "1..1...1",
            "1......1", ".1....1.", "..111...", "........",
        ),
        (
            "..111...", ".12...1.", "1......1", "1..1...1",
            "1..33..1", ".12...1.", "..1111..", "........",
        ),
    ),
    "ring": (
        (
            "..1111..", ".13...1.", "12.....1", "1......1",
            "1......1", "1......1", ".1....1.", "..1111..",
        ),
        (
            "...11...", ".123.21.", "1......1", "1......1",
            "1......1", "1......1", ".1....1.", "...11...",
        ),
    ),
    "eye": (
        (
            "........", "..1111..", ".12..21.", "12.3...1",
            ".1....1.", "..1111..", "........", "........",
        ),
        (
            "........", "........", "..1111..", ".123321.",
            "1......1", ".1....1.", "..1111..", "........",
        ),
    ),
    "crescent": (
        (
            "...111..", "..12.1..", ".1..1...", ".1.3....",
            ".1.3....", ".1..1...", "..1..1..", "...111..",
        ),
        (
            "..111...", "..1.21..", "...1..1.", "....3.1.",
            "....3.1.", "...1..1.", "..1..1..", "..111...",
        ),
    ),
    "lightning": (
        (
            "....31..", "...32...", "..3.....", ".1...1..",
            "....2...", "..32....", "..1.....", ".1......",
        ),
        (
            "..13....", "...23...", ".....3..", "..1...1.",
            "...2....", "....23..", ".....1..", "......1.",
        ),
    ),
    "web": (
        (
            "1..11..1", ".2....2.", "..23....", "1......1",
            "1......1", "........", ".2....2.", "1..11..1",
        ),
        (
            "..1..1..", "1..22..1", ".2....2.", "...3....",
            "........", ".2....2.", "1..2...1", "..1..1..",
        ),
    ),
    "web_funnel": (
        (
            "11....11", ".22..22.", "..23.2..", "........",
            "..1..1..", ".1....1.", "1......1", "1......1",
        ),
        (
            "1......1", "12....21", ".12..21.", "..1..1..",
            "...3....", "..2..2..", "........", "11....11",
        ),
    ),
    "web_tangled": (
        (
            "1.1..1.1", ".2.33.2.", "1.2..2.1", "........",
            ".2....2.", "1......1", ".2.11.2.", "1......1",
        ),
        (
            "1......1", ".2.11.2.", "1.2..2.1", ".2....2.",
            "...33...", "1......1", ".2....2.", "1.1..1.1",
        ),
    ),
    "web_strand": (
        (
            "1......1", ".1....1.", "..233...", ".1....1.",
            "1......1", ".1....1.", "..1..1..", "...11...",
        ),
        (
            ".1....1.", "1......1", ".12..21.", "..23.2..",
            ".1....1.", "1......1", ".1....1.", "..1..1..",
        ),
    ),
    "shield": (
        (
            "........", "..1111..", ".122221.", "123....1",
            ".1....1.", "..1..1..", "...11...", "........",
        ),
        (
            "........", ".111111.", "12233..1", ".1....1.",
            ".1....1.", "..1..1..", "...11...", "........",
        ),
    ),
    "crack": (
        (
            "..1.....", "..21.1..", ".....1..", ".12.....",
            "....31..", "..12..1.", ".1....1.", "........",
        ),
        (
            ".....1..", "..1.12..", "..1.....", ".....21.",
            "..13....", ".12..1..", ".1....1.", "........",
        ),
    ),
    "wing": (
        (
            "........", ".....1..", "..1.122.", ".1233..1",
            "1.....1.", ".1..21..", "..11....", "........",
        ),
        (
            "........", "..1.....", ".122.1..", "123.3.1.",
            ".1.....1", "..12..1.", "....11..", "........",
        ),
    ),
    "barb": (
        (
            "........", "...1....", "...21...", "1....2..",
            ".1...321", "..2....1", "...12...", "...1....",
        ),
        (
            "........", "....1...", "...12...", "..2....1",
            "123...1.", "1....2..", "...21...", "....1...",
        ),
    ),
    "insect": (
        (
            "..1..1..", "...22...", "..1331..", ".1....1.",
            "1......1", ".1.33.1.", "..1..1..", ".1....1.",
        ),
        (
            "1......1", ".1.22.1.", "1.1..1.1", ".1....1.",
            "1......1", ".1.33.1.", "1.1..1.1", "........",
        ),
    ),
    "broken_down": (
        (
            "..1..1..", "..2..2..", "..3..3..", ".1.3...1",
            "..2.....", "........", "...111..", "....1...",
        ),
        (
            "..1.....", "..2..1..", "..3..2..", ".1......",
            "......2.", "....2...", "..1.11..", "...1....",
        ),
    ),
    "wisp": (
        (
            "...11...", "..1231..", ".1....1.", ".1....1.",
            "..2..2..", "...32...", "..12....", ".11.....",
        ),
        (
            "..11....", ".1231...", "1....1..", "1....1..",
            ".2..2...", "..32....", "...21...", "...11...",
        ),
    ),
    "wide_eye": (
        (
            "........", ".11..11.", "12322..1", "2......2",
            "1..22..1", ".11..11.", "........", "..1..1..",
        ),
        (
            "........", "..1..1..", ".123321.", "123....1",
            "2......2", "12.22.21", "..1..1..", "........",
        ),
    ),
    "withered_branch": (
        (
            "...1....", "..1.....", ".1.3.1..", "..2.1...",
            "...1..1.", "..12.2..", ".1...1..", "11......",
        ),
        (
            "....1...", "...21...", ".1.3.1..", "..1.....",
            ".1..1...", "..2..1..", ".1....1.", "11....1.",
        ),
    ),
    "sun_rays": (
        (
            "...1....", ".1.2.1..", "..2.3...", "12....21",
            "..2.....", ".1.2.1..", "...1....", "........",
        ),
        (
            "1......1", "..1..1..", "..2332..", ".2....2.",
            ".2....2.", "..23....", "..1..1..", "1......1",
        ),
    ),
    "clover": (
        (
            "..3..3..", "........", ".1....1.", "1......1",
            ".1....1.", "........", "....2...", "...22...",
        ),
        (
            "..2..2..", "........", ".1....1.", "1......1",
            ".1....1.", "........", "....3...", "...33...",
        ),
    ),
    "star": (
        (
            "...1....", "...2....", ".11.11..", "..2..2..",
            "12....21", "...3....", "..1.21..", ".11..11.",
        ),
        (
            "1......1", ".21..12.", "..2332..", "11....11",
            "........", ".1....1.", "..1..1..", "...11...",
        ),
    ),
    "splatter": (
        (
            ".1...1..", "..2.....", "....3.1.", ".1...2..",
            "..2.....", "1.....2.", "..1...1.", "....1...",
        ),
        (
            "..1..1..", "1...2...", "..3...1.", ".2...1..",
            "........", ".2...1.1", "...1....", ".1....1.",
        ),
    ),
    "trefoil": (
        (
            "..1..1..", ".1....1.", "..1..1..", "12.33.21",
            "...11...", "12....21", "..2..2..", "...11...",
        ),
        (
            "...11...", "..2..2..", "12....21", "...11...",
            "12.33.21", "..1..1..", ".1....1.", "..1..1..",
        ),
    ),
    "sheen_streak": (
        (
            "1.......", ".21...1.", "..32.1..", ".....1..",
            "..1.....", ".1......", "1..2..1.", "....1..1",
        ),
        (
            "...1...1", "..1..12.", ".1...3..", "..1.3...",
            ".....1..", "......1.", ".21...1.", "1.......",
        ),
    ),
    "claw": (
        (
            "1..1..1.", "2.....2.", ".3...3..", ".2.2....",
            "..1.1...", "........", "........", "...1....",
        ),
        (
            ".1..1..1", ".2.....2", "..3...3.", "..2.2...",
            "...1.1..", "........", "........", "....1...",
        ),
    ),
    "hourglass": (
        (
            ".111111.", "..2..2..", "...3....", "........",
            "..1..1..", ".1....1.", ".111111.", "........",
        ),
        (
            ".111111.", "..1..1..", "...2....", "...3....",
            "..2..2..", ".1....1.", ".111111.", "........",
        ),
    ),
    "bubble": (
        (
            ".1221...", "12...1..", "........", "1....1..",
            ".1..1.1.", ".....2..", "..1..3..", "...11...",
        ),
        (
            "...1221.", "..12...1", "........", "..1....1",
            ".1.1..1.", "..2.....", "..3..1..", "...11...",
        ),
    ),
    # REV 7 (richer vocabulary): the ten glyphs below are new head silhouettes added so more
    # specific status-effect concepts (stabilize, weight, binding, frost, magnetism, refraction,
    # light sources, charging, tides, mechanism) have their own icon rather than falling through
    # to an unrelated keyword or the icon-form/hash fallback. Same open/outline authoring style
    # and constraints as every glyph above (6-26px coverage, >=1 of each tone, frame-2 state
    # change, unique silhouette).
    "rook": (
        (
            ".1.3.1..", ".111111.", "..1..1..", "..1..1..",
            "..2..2..", "..1..1..", ".111111.", "........",
        ),
        (
            ".3.1.1..", ".111111.", "..1..1..", "..1..1..",
            "..1..2..", "..2..1..", ".111111.", "........",
        ),
    ),
    "anchor": (
        (
            "...3....", "...1....", "..111...", "...1....",
            "1..1..1.", ".2.1.2..", "..111...", "........",
        ),
        (
            "....3...", "....1...", "...111..", "....1...",
            ".1..1..1", "..2.1.2.", "...111..", "........",
        ),
    ),
    "chain": (
        (
            "........", ".13.....", "1..1....", ".11.11..",
            "....2..1", ".....11.", "........", "........",
        ),
        (
            "........", "....13..", "...1..1.", "..11.11.",
            ".1..2...", "11......", "........", "........",
        ),
    ),
    "snowflake": (
        (
            "...1....", ".1.2.1..", "..131...", "1..2..1.",
            "..131...", ".1.2.1..", "...1....", "........",
        ),
        (
            "...1....", ".1.1.1..", "..232...", "1..1..1.",
            "..232...", ".1.1.1..", "...1....", "........",
        ),
    ),
    "magnet": (
        (
            "1..1....", "1..1....", "1..1....", "1223221.",
            "1......1", "........", "........", "........",
        ),
        (
            ".1..1...", ".1..1...", ".1..1...", ".1223221",
            "1......1", "........", "........", "........",
        ),
    ),
    "prism": (
        (
            "...1....", "..1.1...", ".1...1..", "12332211",
            "........", "........", "........", "........",
        ),
        (
            "....1...", "...1.1..", "..1...1.", "11223321",
            "........", "........", "........", "........",
        ),
    ),
    "lantern": (
        (
            "..1111..", ".13..31.", ".1....1.", ".122221.",
            "..1..1..", "...11...", "....1...", "........",
        ),
        (
            "..1111..", ".1....1.", ".122221.", ".13..31.",
            "..1..1..", "...11...", "....1...", "........",
        ),
    ),
    "horn": (
        (
            "1.......", ".1......", "..1.....", "...1....",
            "....2...", ".....13.", "......1.", "........",
        ),
        (
            ".1......", "..1.....", "...1....", "....1...",
            ".....2..", "......13", ".......1", "........",
        ),
    ),
    "wave": (
        (
            "........", "........", "1......1", ".11..11.",
            "..3..3..", "..2..2..", "........", "........",
        ),
        (
            "........", "1......1", ".11..11.", "..3..3..",
            "..2..2..", "........", "........", "........",
        ),
    ),
    "gear": (
        (
            "..3..1..", ".111111.", "1.2..2.1", ".1....1.",
            "1.2..2.1", ".111111.", "..1..1..", "........",
        ),
        (
            "..3..1..", ".111111.", "1..2..21", "1......1",
            "1..2..21", ".111111.", "..1..1..", "........",
        ),
    ),
    # REV 8 (semantic collision fallback): a second variant each for "shield" and "eye" -- the
    # two families real-world effect names collide on most often (multiple synonyms for
    # resistance/protection and for sight/senses all funnel into one head family) -- so tier 1
    # of the new collision fallback (another variant of the SAME family) resolves most of those
    # collisions directly instead of ever reaching the semantic-neighbour or last-resort tiers.
    "shield_cross": (
        (
            "........", "..1111..", ".1.22.1.", "1..33..1",
            ".1.33.1.", "..1..1..", "...11...", "........",
        ),
        (
            "........", ".111111.", "1.2..2.1", ".1.33.1.",
            "1..22..1", ".1....1.", "..1..1..", "...11...",
        ),
    ),
    "eye_narrow": (
        (
            "........", "........", "..1111..", ".1.22.1.",
            ".1.33.1.", "..1111..", "........", "........",
        ),
        (
            "........", "........", ".1....1.", "..2222..",
            "..3333..", ".1....1.", "........", "........",
        ),
    ),
}


FORM_CLASS_GLYPHS = {
    "round-solid": (
        "heart", "broken_heart", "skull", "shield",
        "wide_eye", "clover", "trefoil", "lantern",
    ),
    "tall-thin": (
        "flame", "droplet", "lightning", "barb",
        "wisp", "withered_branch", "hourglass", "rook", "anchor", "horn",
    ),
    "wide-flat": (
        "arrow", "chevrons", "wing", "sheen_streak", "claw", "magnet", "prism",
    ),
    "cross-like": ("sparkle", "asterisk", "crack", "sun_rays", "star", "snowflake"),
    "scattered": ("splash", "web", "splatter", "chain", "wave"),
    "ring-like": ("spiral", "ring", "eye", "crescent", "bubble", "gear"),
}

GLYPH_VARIANTS = {
    "arrow": ("arrow",),
    "chevrons": ("chevrons",),
    "heart": ("heart",),
    "broken_heart": ("broken_heart",),
    "skull": ("skull", "skull_horned", "skull_cracked", "skull_hollow"),
    "flame": ("flame",),
    "droplet": (
        "droplet", "droplet_double", "droplet_poison", "droplet_split",
    ),
    "splash": ("splash",),
    "sparkle": (
        "sparkle", "sparkle_diamond", "sparkle_comet", "sparkle_cluster",
    ),
    "asterisk": ("asterisk",),
    "spiral": ("spiral",),
    "ring": ("ring",),
    "eye": ("eye", "eye_narrow"),
    "crescent": ("crescent",),
    "lightning": ("lightning",),
    "web": ("web", "web_funnel", "web_tangled", "web_strand"),
    "shield": ("shield", "shield_cross"),
    "crack": ("crack",),
    "wing": ("wing",),
    "barb": ("barb",),
    "insect": ("insect",),
    "broken_down": ("broken_down",),
    "wisp": ("wisp",),
    "wide_eye": ("wide_eye",),
    "withered_branch": ("withered_branch",),
    "sun_rays": ("sun_rays",),
    "clover": ("clover",),
    "star": ("star",),
    "splatter": ("splatter",),
    "trefoil": ("trefoil",),
    "sheen_streak": ("sheen_streak",),
    "claw": ("claw",),
    "hourglass": ("hourglass",),
    "bubble": ("bubble",),
    "rook": ("rook",),
    "anchor": ("anchor",),
    "chain": ("chain",),
    "snowflake": ("snowflake",),
    "magnet": ("magnet",),
    "prism": ("prism",),
    "lantern": ("lantern",),
    "horn": ("horn",),
    "wave": ("wave",),
    "gear": ("gear",),
}
FAMILY_ORDER = tuple(GLYPH_VARIANTS)
GLYPH_TO_FAMILY = {
    glyph: family
    for family, variants in GLYPH_VARIANTS.items()
    for glyph in variants
}


KEYWORD_GROUPS = {
    "arrow": ("speed", "swift", "swiftness", "fleet", "dash", "haste", "footed"),
    "chevrons": ("jump", "jumps", "leap", "bounce", "levitation"),
    # REV 9: "remedy"/"cure"/"antidote"/"restore" added alongside the existing healing synonyms
    # so "aether:remedy" (previously an unmapped last-resort hash pick) resolves to "heart".
    "heart": (
        "heal", "health", "regen", "regeneration", "life", "vitality",
        "remedy", "cure", "antidote", "restore",
    ),
    "broken_heart": ("weak", "weakness", "broken", "debilitate", "debilitating"),
    "skull": ("death", "curse", "doom", "omen"),
    "wisp": ("soul", "soulsteal", "spirit", "spectral"),
    "wide_eye": ("fear", "terror", "panic", "fright", "dread"),
    "withered_branch": ("wither", "decay", "blight"),
    "flame": ("fire", "lava", "burn", "blaze", "heat", "flammable", "sunbird"),
    "droplet": ("water", "aqua", "rain", "wet", "mermorph"),
    "trefoil": ("poison", "venom", "toxic"),
    "splatter": ("blood", "exsanguination"),
    "bubble": ("breath", "breathing", "bubble", "bubbles"),
    "splash": ("splash", "ooze", "oozing", "repel", "repellent"),
    "sparkle": ("sparkle", "glitter", "shimmer", "heightened"),
    "sun_rays": ("bless", "blessing", "sunny"),
    "clover": ("luck", "fortune"),
    "star": ("star", "hero"),
    # REV 8: "valor"/"valour" moved out to "wing" (next to "valkyrie", where they read better);
    # "fury"/"wrath" added alongside "rage" (all three were previously unmapped).
    "asterisk": ("strength", "might", "rage", "fury", "wrath"),
    # REV 9: "inebriation"/"inebriated"/"drunk"/"tipsy"/"intoxicated" added alongside the existing
    # dizziness/nausea synonyms so "aether:inebriation" (previously an unmapped last-resort hash
    # pick) resolves to "spiral".
    "spiral": (
        "confusion", "nausea", "flu", "dizzy", "ender",
        "inebriation", "inebriated", "drunk", "tipsy", "intoxicated",
    ),
    "shield": (
        "resist", "resistance", "shield", "guard", "armor", "knockback",
        "trial", "resilience",
    ),
    "eye": (
        "sight", "vision", "eye", "eyes", "blind", "blindness", "senses",
        "perception", "awareness",
    ),
    "crescent": ("moon", "night", "dark", "darkness"),
    "lightning": ("shock", "volt", "electric", "spark", "lightning", "transmission"),
    "web": ("web", "cling", "clinging", "snare", "sticky"),
    "sheen_streak": ("oil", "oiled", "slick", "grease"),
    "crack": ("quake", "earth", "earthquake", "crush", "crack"),
    "wing": ("wing", "fly", "flight", "feather", "valkyrie", "valor", "valour"),
    "claw": ("tiger", "tigers", "beast", "claw", "fang"),
    "barb": ("sting", "barb", "thorn"),
    "hourglass": ("slow", "slowness", "fatigue", "sluggish"),
    "insect": ("bug", "insect", "pheromone", "pheromones", "swarm", "mosquito"),
    "broken_down": ("sap", "drain", "enervate", "enervated", "down"),
    # REV 7 (richer vocabulary): new concepts with their own head glyph (see GLYPHS above).
    "rook": (
        "rook", "stabilize", "stabilized", "stabilization", "fortify", "fortified",
        "bulwark", "tower",
    ),
    "anchor": (
        "anchor", "weight", "weighted", "heavy", "ballast", "burden",
        "overencumbered", "encumbered",
    ),
    "chain": ("chain", "chained", "bind", "bound", "tether", "tethered", "shackle", "shackled"),
    "snowflake": (
        "snowflake", "frost", "frosted", "freeze", "frozen", "chill", "chilled",
        "ice", "icy",
    ),
    "magnet": ("magnet", "magnetic", "attract", "attraction", "pull", "gravity"),
    "prism": ("prism", "rainbow", "refract", "refraction", "spectrum", "vertex"),
    "lantern": ("lantern", "illuminate", "illuminated", "radiant", "glow", "glowing"),
    "horn": ("horn", "horned", "ram", "charge", "bull"),
    "wave": ("wave", "tide", "tidal", "current", "surge", "swell", "orca", "orcas"),
    "gear": ("gear", "gears", "mechanism", "engineer", "tinker", "clockwork"),
}
KEYWORD_GLYPHS = {
    keyword: glyph
    for glyph, keywords in KEYWORD_GROUPS.items()
    for keyword in keywords
}


# REV 7 (modifier accent): a tiny 2-4 point motif per family, authored in a 3x3 footprint
# anchored at (0, 0), that ``apply_modifier_accent`` overlays near a corner of the head glyph
# when a modifier token resolves to that family. Values are (dx, dy, tone) tuples using the same
# '1'/'2'/'3' tone characters as GLYPHS -- '1' outline, '2' shadow/base, '3' light/highlight --
# so the accent is rendered by the exact same untouched palette machinery as the glyph itself.
# Deliberately excludes "ring": it has no KEYWORD_GROUPS entry, so it can never be chosen as a
# head or a modifier via keyword_modifier and would never be used.
ACCENT_MOTIFS = {
    "arrow": ((0, 0, "1"), (1, 0, "1"), (2, 0, "3")),
    "chevrons": ((0, 1, "1"), (1, 0, "1")),
    "heart": ((0, 1, "1"), (1, 0, "3"), (2, 1, "1")),
    "broken_heart": ((0, 0, "1"), (1, 1, "2")),
    "skull": ((0, 0, "1"), (1, 0, "1"), (0, 1, "2"), (1, 1, "2")),
    "flame": ((0, 1, "1"), (0, 0, "3")),
    "droplet": ((0, 0, "1"), (0, 1, "2")),
    "splash": ((0, 0, "2"), (1, 0, "1")),
    "sparkle": ((0, 0, "3"), (1, 1, "3")),
    "asterisk": ((1, 0, "1"), (0, 1, "1"), (2, 1, "1"), (1, 2, "1")),
    "spiral": ((0, 0, "1"), (1, 1, "1"), (2, 0, "2")),
    "eye": ((0, 0, "1"), (2, 0, "1"), (1, 1, "3")),
    "crescent": ((0, 0, "1"), (1, 1, "2")),
    "lightning": ((0, 0, "3"), (1, 1, "1")),
    "web": ((0, 0, "1"), (1, 1, "1"), (1, 0, "2"), (0, 1, "2")),
    "shield": ((0, 0, "1"), (1, 0, "1"), (0, 1, "1")),
    "crack": ((0, 0, "1"), (1, 1, "1"), (0, 1, "2")),
    "wing": ((0, 1, "1"), (1, 0, "3")),
    "barb": ((0, 1, "1"), (1, 0, "1")),
    "insect": ((0, 0, "1"), (1, 0, "1"), (0, 1, "3")),
    "broken_down": ((0, 0, "2"), (0, 1, "1")),
    "wisp": ((0, 0, "3"), (1, 1, "1"), (0, 2, "2")),
    "wide_eye": ((0, 0, "1"), (2, 0, "1")),
    "withered_branch": ((0, 0, "1"), (1, 1, "2"), (2, 0, "1")),
    "sun_rays": ((1, 0, "3"), (0, 1, "1"), (2, 1, "1")),
    "clover": ((0, 0, "1"), (1, 0, "1"), (0, 1, "3"), (1, 1, "3")),
    "star": ((0, 0, "1"), (1, 0, "3"), (2, 0, "1")),
    "splatter": ((0, 0, "2"), (1, 1, "1")),
    "trefoil": ((0, 0, "1"), (1, 0, "3"), (0, 1, "1")),
    "sheen_streak": ((0, 0, "1"), (1, 1, "2"), (2, 2, "1")),
    "claw": ((0, 0, "1"), (1, 1, "1"), (2, 2, "2")),
    "hourglass": ((0, 0, "1"), (0, 1, "2"), (0, 2, "1")),
    "bubble": ((0, 0, "1"), (1, 1, "3")),
    "rook": ((0, 0, "1"), (2, 0, "1"), (1, 1, "2")),
    "anchor": ((1, 0, "1"), (0, 1, "1"), (2, 1, "1"), (1, 2, "2")),
    "chain": ((0, 0, "1"), (1, 1, "1"), (2, 0, "1")),
    "snowflake": ((1, 0, "3"), (0, 1, "1"), (2, 1, "1"), (1, 2, "3")),
    "magnet": ((0, 0, "1"), (0, 1, "1"), (1, 1, "3")),
    "prism": ((1, 0, "3"), (0, 1, "1"), (2, 1, "1")),
    "lantern": ((1, 0, "3"), (0, 1, "1"), (2, 1, "1"), (1, 2, "1")),
    "horn": ((0, 0, "1"), (1, 1, "1")),
    "wave": ((0, 1, "1"), (1, 0, "2"), (2, 1, "1")),
    "gear": ((0, 0, "1"), (2, 0, "1"), (1, 1, "2"), (1, 2, "1")),
}
# Corner orientations tried in order when placing an accent: (flip_x, flip_y). Coordinates in
# ACCENT_MOTIFS are authored top-left-relative; a flipped axis is mirrored across the canvas
# (``CANVAS - 1 - value``) so the same motif can anchor at whichever corner is actually free.
ACCENT_ORIENTATIONS = ((False, False), (True, False), (False, True), (True, True))

# REV 10 (structural mutation framework): the five per-effect mutation kinds from the user's
# request. Three are grid transforms over the row-string representation that touch frame 0 (so
# they read as an actual silhouette change, not just an animation tweak) -- ``mirror_h``,
# ``limb_offset``, ``stroke_weight``, all in ``_STRUCTURAL_MUTATORS``. "accent_orientation" has no
# grid transform of its own -- it instead picks a different ``ACCENT_ORIENTATIONS`` corner for
# Part A's accent placement, which must happen once, before any grid transform touches the
# composited rows, so it is resolved first whenever it is chosen (see ``apply_variation``). These
# four (``_PRIMARY_MUTATION_KINDS``) rotate per-effect via ``choose_mutation_kinds``, exactly like
# ``FAMILY_ORDER`` above -- order is load-bearing for determinism/parity. "frame_state_variation"
# only ever touches frame 1 (see ``mutate_frame_state``), so ``choose_mutation_kinds`` always
# tries it last, after the four silhouette-visible kinds, rather than folding it into the same
# rotation. ``MUTATION_KINDS`` is the full reporting/introspection order (primary + the trailing
# frame-only kind); production selection logic uses ``_PRIMARY_MUTATION_KINDS`` directly.
_PRIMARY_MUTATION_KINDS = ("mirror_h", "limb_offset", "stroke_weight", "accent_orientation")
MUTATION_KINDS = _PRIMARY_MUTATION_KINDS + ("frame_state_variation",)


# REV 8 (semantic collision fallback): meaning-adjacent families tried, in order, once EVERY
# variant of an effect's preferred family is already claimed by an earlier (alphabetically
# sorted) effect -- see ``assign_glyphs``. Each list is hand-curated so a collision degrades to
# something that still reads as the same idea (shield -> rook/anchor/chain, all protection or
# steadfastness; sun_rays -> star/lantern/sparkle/clover, all warmth/light/fortune) instead of
# to whatever family happens to be least-used across the whole set. Consulted only for the
# effect's HEAD (keyword) family and only ever walked one level deep -- a neighbour's own
# neighbours are never chased, so this stays a small, auditable table rather than a graph
# search. Every one of the 44 families has an entry, even ones unlikely to collide in practice,
# so a future keyword addition never silently skips straight to the last-resort tier.
SEMANTIC_NEIGHBORS = {
    "arrow": ("chevrons", "wing", "lightning"),
    "chevrons": ("arrow", "wing", "lightning"),
    "heart": ("clover", "sun_rays", "star"),
    "broken_heart": ("hourglass", "broken_down", "crack"),
    "skull": ("wide_eye", "withered_branch", "wisp"),
    "flame": ("lantern", "sun_rays", "lightning"),
    "droplet": ("splatter", "bubble", "wave"),
    "splash": ("droplet", "splatter", "bubble"),
    "sparkle": ("star", "sun_rays", "prism"),
    "asterisk": ("claw", "horn", "sparkle"),
    "spiral": ("crack", "web", "hourglass"),
    "ring": ("eye", "bubble", "gear"),
    "eye": ("wide_eye", "prism", "lantern"),
    "crescent": ("star", "wisp", "snowflake"),
    "lightning": ("flame", "magnet", "arrow"),
    "web": ("chain", "insect", "spiral"),
    "shield": ("rook", "anchor", "chain"),
    "crack": ("withered_branch", "splatter", "broken_down"),
    "wing": ("chevrons", "arrow", "sun_rays"),
    "barb": ("claw", "insect", "splatter"),
    "insect": ("barb", "web", "splatter"),
    "broken_down": ("broken_heart", "hourglass", "crack"),
    "wisp": ("skull", "wide_eye", "crescent"),
    "wide_eye": ("eye", "skull", "wisp"),
    "withered_branch": ("skull", "broken_down", "crack"),
    "sun_rays": ("star", "lantern", "sparkle", "clover"),
    "clover": ("sun_rays", "star", "heart"),
    "star": ("sun_rays", "clover", "sparkle"),
    "splatter": ("droplet", "barb", "crack"),
    "trefoil": ("droplet", "insect", "barb"),
    "sheen_streak": ("droplet", "splash", "wave"),
    "claw": ("barb", "asterisk", "horn"),
    "hourglass": ("broken_down", "broken_heart", "chain"),
    "bubble": ("droplet", "splash", "wave"),
    "rook": ("shield", "anchor", "chain"),
    "anchor": ("rook", "chain", "shield"),
    "chain": ("shield", "rook", "web"),
    "snowflake": ("prism", "sparkle", "bubble"),
    "magnet": ("gear", "anchor", "wave"),
    "prism": ("sparkle", "snowflake", "eye"),
    "lantern": ("sun_rays", "flame", "eye"),
    "horn": ("claw", "asterisk", "arrow"),
    "wave": ("droplet", "bubble", "splash"),
    "gear": ("magnet", "anchor", "rook"),
}


def pick_unused_variant(family, seed, used_glyphs):
    """REV 8 (semantic collision fallback): deterministically pick the first not-yet-used
    variant of ``family`` in the same seeded rotation order ``select_glyph`` itself would use,
    or ``None`` once every variant of the family is already claimed by an earlier
    (alphabetically-sorted) effect in this batch. Distinctness lives at the VARIANT level, not
    the family level -- each variant already carries its own guaranteed-unique silhouette
    (enforced by ``run_golden_assertions``), so two effects sharing a family via two different
    variants is exactly as safe as two effects landing in two different families.
    """
    variants = GLYPH_VARIANTS[family]
    offset = seed % len(variants)
    for index in range(len(variants)):
        candidate = variants[(offset + index) % len(variants)]
        if candidate not in used_glyphs:
            return candidate
    return None


def effect_seed(effect_id):
    return zlib.crc32(effect_id.encode("utf-8")) & 0xFFFFFFFF


def channel(value):
    return max(0, min(255, int(value + 0.5)))


def hsl_rgba(hue, saturation, lightness):
    red, green, blue = colorsys.hls_to_rgb(
        (hue % 360.0) / 360.0,
        lightness,
        min(1.0, max(0.0, saturation)),
    )
    return (
        channel(red * 255.0),
        channel(green * 255.0),
        channel(blue * 255.0),
        255,
    )


def dominant_icon_cluster(icon_path):
    if icon_path is None:
        return None
    try:
        with Image.open(icon_path) as source:
            image = source.convert("RGBA")
        if (
            image.width <= 0
            or image.height <= 0
            or image.width * image.height > 512 * 512
        ):
            return None
        clusters = {}
        opaque_pixels = 0
        for red, green, blue, alpha in image.getdata():
            if alpha <= TRIM_ALPHA_THRESHOLD:
                continue
            opaque_pixels += 1
            _hue, lightness, saturation = colorsys.rgb_to_hls(
                red / 255.0,
                green / 255.0,
                blue / 255.0,
            )
            if (
                saturation < ICON_CLUSTER_MIN_SATURATION
                or lightness < ICON_CLUSTER_MIN_LIGHTNESS
                or lightness > ICON_CLUSTER_MAX_LIGHTNESS
            ):
                continue
            key = (
                ((red >> ICON_CLUSTER_CHANNEL_SHIFT) << 8)
                | ((green >> ICON_CLUSTER_CHANNEL_SHIFT) << 4)
                | (blue >> ICON_CLUSTER_CHANNEL_SHIFT)
            )
            score, count = clusters.get(key, (0.0, 0))
            clusters[key] = (score + saturation, count + 1)
        minimum_cluster_pixels = max(
            1, int(opaque_pixels * ICON_CLUSTER_MIN_OPAQUE_FRACTION + 0.999999999)
        )
        dominant_clusters = {
            key: value
            for key, value in clusters.items()
            if value[1] >= minimum_cluster_pixels
        }
        if not dominant_clusters:
            return None

        best_key = min(
            dominant_clusters,
            key=lambda key: (
                -dominant_clusters[key][0],
                -dominant_clusters[key][1],
                key,
            ),
        )
        exact_counts = {}
        for red, green, blue, alpha in image.getdata():
            if alpha <= TRIM_ALPHA_THRESHOLD:
                continue
            key = (
                ((red >> ICON_CLUSTER_CHANNEL_SHIFT) << 8)
                | ((green >> ICON_CLUSTER_CHANNEL_SHIFT) << 4)
                | (blue >> ICON_CLUSTER_CHANNEL_SHIFT)
            )
            if key == best_key:
                rgb = (red << 16) | (green << 8) | blue
                exact_counts[rgb] = exact_counts.get(rgb, 0) + 1
        if not exact_counts:
            return None
        best_rgb = min(
            exact_counts,
            key=lambda rgb: (
                -exact_counts[rgb],
                -colorsys.rgb_to_hls(
                    ((rgb >> 16) & 0xFF) / 255.0,
                    ((rgb >> 8) & 0xFF) / 255.0,
                    (rgb & 0xFF) / 255.0,
                )[2],
                rgb,
            ),
        )
        return (
            (best_rgb >> 16) & 0xFF,
            (best_rgb >> 8) & 0xFF,
            best_rgb & 0xFF,
        )
    except Exception:
        return None


def compute_palette_choice(color_int, icon_path=None):
    red = ((color_int >> 16) & 0xFF) / 255.0
    green = ((color_int >> 8) & 0xFF) / 255.0
    blue = (color_int & 0xFF) / 255.0
    effect_hue, effect_lightness, effect_saturation = colorsys.rgb_to_hls(
        red, green, blue
    )
    registered = (
        effect_saturation >= REGISTERED_COLOR_MIN_SATURATION
        and effect_lightness >= REGISTERED_COLOR_MIN_LIGHTNESS
        and effect_lightness <= REGISTERED_COLOR_MAX_LIGHTNESS
    )
    icon_rgb = None if registered else dominant_icon_cluster(icon_path)
    if registered:
        hue = effect_hue
        saturation = effect_saturation
        source_lightness = effect_lightness
        source_kind = "registered"
        source_rgb = color_int & 0xFFFFFF
        neutral = False
    elif icon_rgb is not None:
        hue, icon_lightness, saturation = colorsys.rgb_to_hls(
            *(component / 255.0 for component in icon_rgb)
        )
        source_lightness = icon_lightness
        source_kind = "icon-cluster"
        source_rgb = (icon_rgb[0] << 16) | (icon_rgb[1] << 8) | icon_rgb[2]
        neutral = False
    else:
        hue = effect_hue
        saturation = effect_saturation
        source_lightness = effect_lightness
        source_kind = "neutral"
        source_rgb = color_int & 0xFFFFFF
        neutral = True
    hue *= 360.0
    saturation = (
        min(saturation, PALETTE_NEUTRAL_SATURATION_CAP)
        if neutral
        else max(saturation, PALETTE_BASE_SATURATION_FLOOR)
    )
    outline_saturation = (
        saturation * 0.55
        if neutral
        else max(PALETTE_OUTLINE_SATURATION_FLOOR, saturation * 0.55)
    )
    shadow_saturation = (
        saturation * 0.72
        if neutral
        else max(PALETTE_SHADOW_SATURATION_FLOOR, saturation * 0.72)
    )
    light_saturation = (
        saturation * 0.88
        if neutral
        else max(PALETTE_LIGHT_SATURATION_FLOOR, saturation * 0.88)
    )
    highlight_saturation = (
        saturation * 0.65
        if neutral
        else max(PALETTE_HIGHLIGHT_SATURATION_FLOOR, saturation * 0.65)
    )
    bands = palette_lightness_bands(source_lightness)
    palette = (
        hsl_rgba(hue + PALETTE_OUTLINE_HUE_SHIFT, outline_saturation, bands[0]),
        hsl_rgba(hue + PALETTE_SHADOW_HUE_SHIFT, shadow_saturation, bands[1]),
        hsl_rgba(hue, saturation, bands[2]),
        hsl_rgba(hue + PALETTE_LIGHT_HUE_SHIFT, light_saturation, bands[3]),
        hsl_rgba(hue + PALETTE_HIGHLIGHT_HUE_SHIFT, highlight_saturation, bands[4]),
    )
    return palette, {
        "color_source": source_kind,
        "source_rgb": source_rgb,
        "source_hue": hue,
        "source_saturation": saturation,
        "neutral": neutral,
    }


def palette_lightness_bands(lightness):
    """REV 6 (lightness correction): outline/shadow/base/light/highlight lightness, spread
    symmetrically around ``lightness`` (the chosen colour source's own HSL lightness) instead
    of at fixed absolute positions. The spread shrinks ("room-adaptive") whichever side of the
    anchor is close to 0 or 1 so every band stays a legal, numerically distinct lightness --
    base always equals the (clamped) anchor exactly, so a pale registered colour stays pale."""
    anchor = max(PALETTE_LIGHTNESS_ANCHOR_MIN, min(PALETTE_LIGHTNESS_ANCHOR_MAX, lightness))
    nominal_spread = 2.0 * PALETTE_LIGHTNESS_GAP
    scale_below = min(1.0, anchor / nominal_spread)
    scale_above = min(1.0, (1.0 - anchor) / nominal_spread)
    return (
        anchor - nominal_spread * scale_below,
        anchor - PALETTE_LIGHTNESS_GAP * scale_below,
        anchor,
        anchor + PALETTE_LIGHTNESS_GAP * scale_above,
        anchor + nominal_spread * scale_above,
    )


def compute_palette(color_int, icon_path=None):
    return compute_palette_choice(color_int, icon_path)[0]


def _keyword_tokens(effect_id):
    path = effect_id.lower().split(":", 1)[-1]
    return path, re.split(r"[^a-z0-9]+", path)


def keyword_glyph(effect_id):
    """REV 7 (head-noun-first): pick the family for the HEAD concept of the effect name.

    English compound names put the head noun LAST -- "lava vision" is a kind of vision,
    "poison resistance" is a kind of resistance -- so tokens are scanned RIGHT TO LEFT and the
    first (rightmost) dictionary hit wins. A token to the right that ISN'T in the dictionary is
    simply skipped, so the scan keeps walking leftward until it finds one that is (e.g. an
    unmapped last token would fall back to an earlier mapped one, such as "bug" -> insect if a
    hypothetical last token were ever left off the insect keyword list). The old left-to-right
    scan instead locked onto whichever incidental leading word matched first, which is why
    "lava_vision" used to render as a flame and never reached "vision" at all.
    """
    path, tokens = _keyword_tokens(effect_id)
    if path == "power_down":
        return "power_down", "broken_down"
    for token in reversed(tokens):
        family = KEYWORD_GLYPHS.get(token)
        if family is not None:
            return token, family
    return None


def keyword_modifiers(effect_id, head_token, head_family):
    """REV 10 (full-name consumption): find EVERY other token -- besides the head -- that maps to
    a family, so each one can contribute its own small accent (REV 7's single-modifier idea,
    generalised). Scans right-to-left like the head, so the returned list is in the same
    right-to-left PRIORITY order the caller must place accents in. The literal head token is
    excluded, a hit resolving to the head's own family is skipped (nothing new to add), and a
    second token repeating a family already collected is also skipped -- one accent per distinct
    family, not one per token, since a family's motif looks identical however many synonyms named
    it. A token that maps to no family at all is simply absent from this list, but it still
    shaped ``effect_seed`` (the whole id's CRC32) upstream, so it is never entirely without
    effect -- see ``apply_variation``.
    """
    path, tokens = _keyword_tokens(effect_id)
    if path == "power_down":
        return []
    seen_families = {head_family}
    modifiers = []
    for token in reversed(tokens):
        if token == head_token:
            continue
        family = KEYWORD_GLYPHS.get(token)
        if family is None or family in seen_families:
            continue
        seen_families.add(family)
        modifiers.append((token, family))
    return modifiers


def keyword_modifier(effect_id, head_token, head_family):
    """REV 7 (modifier accent): the single highest-priority modifier, i.e. ``keyword_modifiers``'s
    first entry -- kept as its own function because it is the exact REV 7 contract the golden
    assertions below still pin byte-for-byte.
    """
    modifiers = keyword_modifiers(effect_id, head_token, head_family)
    return modifiers[0] if modifiers else None


def _accent_cell(dx, dy, orientation):
    flip_x, flip_y = orientation
    x = CANVAS - 1 - dx if flip_x else dx
    y = CANVAS - 1 - dy if flip_y else dy
    return x, y


def apply_modifier_accent(glyph_rows, modifier_family, orientation_offset=0):
    """REV 7 (modifier accent): overlay ``ACCENT_MOTIFS[modifier_family]`` onto both frames of
    ``glyph_rows`` (a 2-tuple of 8 row-strings each), trying each corner orientation with the
    full motif before shrinking it, so the accent never collides with an existing opaque pixel
    and never pushes either frame's coverage past ``COVERAGE_MAX_PX``. Returns a new 2-tuple of
    row-string tuples, or ``None`` if the family has no motif or no placement fits even at the
    2-point minimum -- callers must fall back to rendering the head glyph unmodified.

    REV 10 (accent orientation mutation): ``orientation_offset`` rotates which entry of
    ``ACCENT_ORIENTATIONS`` is tried first (still trying every orientation before giving up, just
    in a different starting order), so a per-effect mutation can steer an accent into a different
    free corner than the default placement without touching the collision/budget rules at all.
    Defaults to 0, i.e. today's fixed starting order, for every REV 7-era call site.
    """
    motif = ACCENT_MOTIFS.get(modifier_family)
    if not motif:
        return None
    frame0 = [list(row) for row in glyph_rows[0]]
    frame1 = [list(row) for row in glyph_rows[1]]
    opaque0 = sum(character != "." for row in glyph_rows[0] for character in row)
    opaque1 = sum(character != "." for row in glyph_rows[1] for character in row)

    offset = orientation_offset % len(ACCENT_ORIENTATIONS)
    orientations = ACCENT_ORIENTATIONS[offset:] + ACCENT_ORIENTATIONS[:offset]
    for orientation in orientations:
        for length in range(len(motif), 1, -1):
            candidate = motif[:length]
            cells = [(*_accent_cell(dx, dy, orientation), tone) for dx, dy, tone in candidate]
            if any(frame0[y][x] != "." or frame1[y][x] != "." for x, y, _tone in cells):
                continue
            if opaque0 + len(cells) > COVERAGE_MAX_PX or opaque1 + len(cells) > COVERAGE_MAX_PX:
                continue
            placed0 = [row[:] for row in frame0]
            placed1 = [row[:] for row in frame1]
            for x, y, tone in cells:
                placed0[y][x] = tone
                placed1[y][x] = tone
            return (
                tuple("".join(row) for row in placed0),
                tuple("".join(row) for row in placed1),
            )
    return None


def apply_modifier_accents(glyph_rows, modifier_families, orientation_offset=0):
    """REV 10 (full-name consumption): applies EVERY family in ``modifier_families`` (already in
    right-to-left priority order -- see ``keyword_modifiers``) in turn, threading the row-strings
    through so each accent sees the ones placed before it and shares the same
    ``COVERAGE_MAX_PX`` budget and collision rule ``apply_modifier_accent`` already enforced for a
    single accent. A family whose motif does not fit anywhere (collision or budget) is simply
    omitted -- exactly REV 7's single-accent fallback, generalised -- so the caller never needs
    its own retry logic. Returns ``(rows, applied_families)``; ``rows`` is ``glyph_rows``
    unchanged and ``applied_families`` is empty when ``modifier_families`` is empty or every
    family was skipped.
    """
    rows = glyph_rows
    applied = []
    for family in modifier_families:
        candidate = apply_modifier_accent(rows, family, orientation_offset=orientation_offset)
        if candidate is not None:
            rows = candidate
            applied.append(family)
    return rows, applied


# ---------------------------------------------------------------------------------------------
# REV 10 -- structural mutation framework (Part B). A small set of composable transforms over the
# row-grid representation shared by every glyph (2 frames x CANVAS row-strings); no per-glyph
# special-casing lives here or in the Java mirror. Each ``_mutate_*`` function either returns a
# new, already-invariant-checked ``rows`` 2-tuple, or ``None`` when it cannot apply to THIS glyph
# (a no-op like mirroring an already-symmetric silhouette, no eligible pixel, or the result would
# breach coverage/frame-diff) -- ``apply_variation`` treats ``None`` exactly like a collision-
# blocked accent placement: skip it and try the next candidate kind.
# ---------------------------------------------------------------------------------------------

def _grid(rows):
    return [list(row) for row in rows]


def _rows_from_grid(grid):
    return tuple("".join(row) for row in grid)


def _opaque_count(grid):
    return sum(character != "." for row in grid for character in row)


def _tone_counts(grid):
    counts = {"1": 0, "2": 0, "3": 0}
    for row in grid:
        for character in row:
            if character in counts:
                counts[character] += 1
    return counts


def _degree(grid, x, y):
    """Count of orthogonally-adjacent opaque cells -- 0-1 marks a "limb tip"/isolated dot rather
    than a structurally load-bearing interior pixel."""
    count = 0
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        nx, ny = x + dx, y + dy
        if 0 <= nx < CANVAS and 0 <= ny < CANVAS and grid[ny][nx] != ".":
            count += 1
    return count


def _sorted_positions(grid, predicate):
    """Every (x, y) satisfying ``predicate(grid, x, y)``, in the same diagonal/row/column order
    ``render_glyph_with_palette`` already uses for its own pixel picks, so candidate selection
    reads as one consistent house convention rather than a fresh ordering per mutation."""
    positions = [
        (x, y)
        for y in range(CANVAS)
        for x in range(CANVAS)
        if predicate(grid, x, y)
    ]
    positions.sort(key=lambda position: (position[0] + position[1], position[1], position[0]))
    return positions


def _frames_changed(rows):
    return sum(
        first != second
        for first_row, second_row in zip(rows[0], rows[1])
        for first, second in zip(first_row, second_row)
    )


def _valid_rows(rows):
    """The same per-glyph contract ``run_golden_assertions`` enforces on the hand-authored
    library (binary tone alphabet, 6-26px coverage, all three tones present, >=4px frame change) --
    reused here as ``apply_variation``'s safety net so a mutation bug can degrade to "skip the
    mutation", never to invariant-breaking output."""
    if len(rows) != FRAME_COUNT:
        return False
    for frame in rows:
        if len(frame) != CANVAS or any(len(row) != CANVAS for row in frame):
            return False
        if any(character not in ".123" for row in frame for character in row):
            return False
        opaque = sum(character != "." for row in frame for character in row)
        if not (COVERAGE_MIN_PX <= opaque <= COVERAGE_MAX_PX):
            return False
        for tone in "123":
            if sum(character == tone for row in frame for character in row) < 1:
                return False
    return _frames_changed(rows) >= 4


def mutate_mirror_h(rows, seed):
    """Horizontal mirror of both frames together (so the frame-to-frame diff count is unchanged
    -- mirroring is a bijection applied identically to both). Inapplicable (returns ``None``) when
    the glyph is already horizontally symmetric, since that would be a pixel-for-pixel no-op."""
    del seed
    mirrored = (
        tuple(row[::-1] for row in rows[0]),
        tuple(row[::-1] for row in rows[1]),
    )
    if mirrored == rows:
        return None
    return mirrored


def mutate_limb_offset(rows, seed, direction_bias=None):
    """Shifts one limb-tip/isolated pixel (degree <= 1) by exactly one cell, preserving that
    frame's coverage count and every tone count exactly (it is the same pixel, relocated).
    Always targets frame 0 -- the base silhouette -- so this mutation's effect is visible on the
    frame the "pixels changed vs base" measurement is taken on; ``mutate_frame_state`` is the
    dedicated mechanism for varying frame 1's relationship to frame 0. ``direction_bias`` (REV 10c
    icon modulation: a "wide" icon) tries the horizontal directions before the vertical ones."""
    frame_index = 0
    grid = _grid(rows[frame_index])
    candidates = _sorted_positions(
        grid, lambda grid, x, y: grid[y][x] != "." and _degree(grid, x, y) <= 1
    )
    if not candidates:
        return None
    if direction_bias == "horizontal":
        directions = ((1, 0), (-1, 0), (0, 1), (0, -1))
    else:
        directions = ((0, 1), (0, -1), (1, 0), (-1, 0))
    x, y = candidates[seed % len(candidates)]
    tone = grid[y][x]
    for step in range(len(directions)):
        dx, dy = directions[(seed + step) % len(directions)]
        nx, ny = x + dx, y + dy
        if not (0 <= nx < CANVAS and 0 <= ny < CANVAS) or grid[ny][nx] != ".":
            continue
        candidate_grid = [row[:] for row in grid]
        candidate_grid[y][x] = "."
        candidate_grid[ny][nx] = tone
        new_rows = list(rows)
        new_rows[frame_index] = _rows_from_grid(candidate_grid)
        new_rows = tuple(new_rows)
        if _valid_rows(new_rows):
            return new_rows
    return None


def mutate_stroke_weight(rows, seed, prefer_thicker=False, scattered=False):
    """Adds or removes exactly one pixel -- "thicken" grows the outline by one cell touching an
    existing opaque pixel (or, when ``scattered`` -- REV 10c, a "scattered" icon -- an isolated
    cell with no opaque neighbour at all, i.e. a scatter mote), "thin" removes one non-tip outline
    ('1') pixel. Never removes the last pixel of any tone or breaches the coverage band. Always
    targets frame 0 (see ``mutate_limb_offset``'s note on why). ``prefer_thicker`` (REV 10c: a
    "dense" icon) tries thicken first."""
    frame_index = 0
    grid = _grid(rows[frame_index])
    opaque = _opaque_count(grid)
    thicken_first = prefer_thicker or (seed % 2 == 0)
    for thicken in (thicken_first, not thicken_first):
        if thicken:
            if opaque + 1 > COVERAGE_MAX_PX:
                continue
            if scattered:
                candidates = _sorted_positions(
                    grid, lambda grid, x, y: grid[y][x] == "." and _degree(grid, x, y) == 0
                )
            else:
                candidates = _sorted_positions(
                    grid, lambda grid, x, y: grid[y][x] == "." and _degree(grid, x, y) >= 1
                )
            if not candidates:
                continue
            x, y = candidates[seed % len(candidates)]
            neighbour_tones = [
                grid[y + dy][x + dx]
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))
                if 0 <= x + dx < CANVAS and 0 <= y + dy < CANVAS
                and grid[y + dy][x + dx] != "."
            ]
            tone = neighbour_tones[0] if neighbour_tones else "1"
            candidate_grid = [row[:] for row in grid]
            candidate_grid[y][x] = tone
        else:
            if opaque - 1 < COVERAGE_MIN_PX:
                continue
            candidates = _sorted_positions(
                grid, lambda grid, x, y: grid[y][x] == "1" and _degree(grid, x, y) >= 2
            )
            if not candidates or _tone_counts(grid)["1"] <= 1:
                continue
            x, y = candidates[seed % len(candidates)]
            candidate_grid = [row[:] for row in grid]
            candidate_grid[y][x] = "."
        new_rows = list(rows)
        new_rows[frame_index] = _rows_from_grid(candidate_grid)
        new_rows = tuple(new_rows)
        if _valid_rows(new_rows):
            return new_rows
    return None


def mutate_frame_state(rows, seed):
    """REV 10 frame-2 state-change variation: converts one pixel that is currently OPAQUE AND
    IDENTICAL in both frames (i.e. not part of today's animation at all) into a new state-change
    point by clearing it in frame 2 alone. Only ever ADDS a differing position, so the >=4px
    frame-diff floor can only rise, never fall, under this mutation."""
    grid0 = _grid(rows[0])
    grid1 = _grid(rows[1])
    candidates = _sorted_positions(
        grid0, lambda grid, x, y: grid[y][x] == grid1[y][x] and grid[y][x] != "."
    )
    if not candidates or _opaque_count(grid1) - 1 < COVERAGE_MIN_PX:
        return None
    for step in range(len(candidates)):
        x, y = candidates[(seed + step) % len(candidates)]
        if _tone_counts(grid1)[grid1[y][x]] <= 1:
            continue
        candidate_grid1 = [row[:] for row in grid1]
        candidate_grid1[y][x] = "."
        new_rows = (rows[0], _rows_from_grid(candidate_grid1))
        if _valid_rows(new_rows):
            return new_rows
    return None


_STRUCTURAL_MUTATORS = {
    "mirror_h": lambda rows, seed, icon_features: mutate_mirror_h(rows, seed),
    "limb_offset": lambda rows, seed, icon_features: mutate_limb_offset(
        rows, seed,
        direction_bias="horizontal" if icon_features and icon_features["wide"] else None,
    ),
    "stroke_weight": lambda rows, seed, icon_features: mutate_stroke_weight(
        rows, seed,
        prefer_thicker=bool(icon_features and icon_features["dense"]),
        scattered=bool(icon_features and icon_features["scattered"]),
    ),
    "frame_state_variation": lambda rows, seed, icon_features: mutate_frame_state(rows, seed),
}


def choose_mutation_kinds(seed):
    """REV 10: 1-3 mutations per effect (``target_count``), chosen deterministically from
    ``seed`` alone -- the SAME ``effect_seed`` used for glyph/variant/accent selection, i.e.
    CRC32 of the full ``namespace:path`` id, so any token that maps to no keyword family at all
    still shapes the outcome instead of being silently discarded.

    ``ordered`` rotates the four SILHOUETTE-visible kinds (``_PRIMARY_MUTATION_KINDS``) to start
    at a seed-chosen offset -- the exact ``pick_unused_variant`` idiom this file already uses for
    glyph variants -- with "frame_state_variation" always appended last. That kind only ever
    touches frame 1 (see ``mutate_frame_state``), so it can never, by itself, make frame 0 visibly
    differ from the library base glyph; trying it last means it only ever fills a mutation slot
    the four silhouette-visible kinds could not, instead of occasionally winning the whole budget
    on a low ``target_count`` roll and leaving frame 0 untouched.
    """
    target_count = 1 + (seed % 3)
    primary_count = len(_PRIMARY_MUTATION_KINDS)
    offset = seed % primary_count
    ordered = tuple(_PRIMARY_MUTATION_KINDS[(offset + index) % primary_count]
                     for index in range(primary_count))
    ordered += ("frame_state_variation",)
    return ordered, target_count


def apply_variation(effect_id, base_rows, modifier_families, icon_features):
    """REV 10 entry point tying Parts A-C together for one effect's final row-strings.

    Part A: every family in ``modifier_families`` (right-to-left priority order from
    ``keyword_modifiers``) may contribute its accent, budget-capped exactly as a single REV 7
    accent already was (``apply_modifier_accents``).

    Part B: 1-3 structural mutations chosen from ``effect_seed(effect_id)`` (see
    ``choose_mutation_kinds``), applied in rotation order; an inapplicable kind is skipped in
    favour of the next untried one so the same seed always tries the same kinds in the same
    order and a sparse glyph is not left unmutated just because its first pick didn't fit.
    "accent_orientation" has no grid transform of its own -- when chosen, it re-places Part A's
    accents with an alternate ``ACCENT_ORIENTATIONS`` starting corner BEFORE any grid-transform
    mutation runs (accent placement must settle once, up front, since a later mutation reasons
    about whatever pixels already exist).

    Part C: ``icon_features`` (see ``analyze_icon_features`` -- coarse bounding-box aspect/fill/
    cluster measurements only, never the icon's own pixels) nudges which structural-mutation
    options are preferred; effects with no staged icon pass ``icon_features=None`` and mutate from
    ``effect_id`` alone.

    A final ``_valid_rows`` check is the safety net: if the composed result would somehow breach
    coverage/tone/frame-diff (it should not, by construction, but a future glyph or mutator could
    interact in an unforeseen way), this degrades to the accent-only rows, then to ``base_rows``
    unmodified, rather than ever shipping invalid output.

    Returns ``(rows, mutations_applied, accent_families_applied)``.
    """
    seed = effect_seed(effect_id)
    ordered_kinds, target_count = choose_mutation_kinds(seed)
    applied = []

    orientation_offset = 0
    if modifier_families and "accent_orientation" in ordered_kinds[:target_count]:
        alternate_offset = 1 + (seed % (len(ACCENT_ORIENTATIONS) - 1))
        default_rows, _default_families = apply_modifier_accents(base_rows, modifier_families)
        alternate_rows, _alternate_families = apply_modifier_accents(
            base_rows, modifier_families, orientation_offset=alternate_offset
        )
        if alternate_rows != default_rows and _valid_rows(alternate_rows):
            orientation_offset = alternate_offset
            applied.append("accent_orientation")

    current_rows, accent_families = apply_modifier_accents(
        base_rows, modifier_families, orientation_offset=orientation_offset
    )

    for kind in ordered_kinds:
        if len(applied) >= target_count:
            break
        if kind == "accent_orientation" or kind in applied:
            continue
        candidate = _STRUCTURAL_MUTATORS[kind](current_rows, seed, icon_features)
        if candidate is None:
            continue
        current_rows = candidate
        applied.append(kind)

    if not _valid_rows(current_rows):
        current_rows, accent_families = apply_modifier_accents(base_rows, modifier_families)
        applied = []
        if not _valid_rows(current_rows):
            current_rows, accent_families = base_rows, []

    return current_rows, applied, accent_families


def analyze_icon_features(icon_path):
    """REV 10 (icon-feature modulation, Part C): coarse, deterministic nudges only -- reuses
    ``analyze_icon``'s existing measurements/thresholds so an icon classifying as "wide-flat" or
    "scattered" for icon-form fallback purposes triggers the same intuition here. Returns
    ``None`` when no icon is staged or it fails to analyze; every caller treats ``None`` as "no
    nudge" so an effect with no icon still renders correctly, seeded from its name alone -- this
    feature can only ever bias a mutation choice, never supply glyph identity on its own. Cache
    correctness needs no new field for this: the manifest already keys each effect's cached art on
    ``iconFingerprint`` (an icon change already regenerates) and the effect id it is keyed under
    cannot change post-hoc, so whatever this function returns is already covered.
    """
    if icon_path is None:
        return None
    try:
        analysis = analyze_icon(Path(icon_path))
    except Exception:
        return None
    return {
        "wide": analysis["aspect_ratio"] >= FORM_WIDE_ASPECT,
        "scattered": analysis["form_class"] == "scattered",
        "dense": analysis["fill_ratio"] >= ICON_DENSE_FILL_RATIO,
    }


def count_clusters(opaque, width, height):
    visited = [False] * len(opaque)
    clusters = 0
    for start, is_opaque in enumerate(opaque):
        if not is_opaque or visited[start]:
            continue
        clusters += 1
        visited[start] = True
        pending = [start]
        while pending:
            index = pending.pop()
            x = index % width
            y = index // width
            neighbours = []
            if x > 0:
                neighbours.append(index - 1)
            if x + 1 < width:
                neighbours.append(index + 1)
            if y > 0:
                neighbours.append(index - width)
            if y + 1 < height:
                neighbours.append(index + width)
            for neighbour in neighbours:
                if opaque[neighbour] and not visited[neighbour]:
                    visited[neighbour] = True
                    pending.append(neighbour)
    return clusters


def analyze_icon(icon_path):
    with Image.open(icon_path) as source:
        image = source.convert("RGBA")
    width, height = image.size
    if width <= 0 or height <= 0 or width * height > 512 * 512:
        raise ValueError("icon dimensions are invalid")

    pixels = list(image.getdata())
    opaque = [pixel[3] > TRIM_ALPHA_THRESHOLD for pixel in pixels]
    coordinates = [
        (index % width, index // width)
        for index, is_opaque in enumerate(opaque)
        if is_opaque
    ]
    if len(coordinates) < 4:
        raise ValueError("icon has fewer than four opaque pixels")

    left = min(x for x, _ in coordinates)
    top = min(y for _, y in coordinates)
    right = max(x for x, _ in coordinates)
    bottom = max(y for _, y in coordinates)
    bounds_width = right - left + 1
    bounds_height = bottom - top + 1
    bounds_area = bounds_width * bounds_height
    aspect_ratio = bounds_width / bounds_height
    fill_ratio = len(coordinates) / bounds_area
    centre_x = (left + right) / 2.0
    centre_y = (top + bottom) / 2.0
    mass_x = sum(x for x, _ in coordinates) / len(coordinates)
    mass_y = sum(y for _, y in coordinates) / len(coordinates)
    centre_offset = (
        ((mass_x - centre_x) ** 2 + (mass_y - centre_y) ** 2) ** 0.5
        / max(bounds_width, bounds_height)
    )

    symmetry_mismatches = 0
    centre_opaque = False
    for y in range(top, bottom + 1):
        for x in range(left, right + 1):
            pixel = opaque[y * width + x]
            opposite = opaque[(top + bottom - y) * width + (left + right - x)]
            if pixel != opposite:
                symmetry_mismatches += 1
            if abs(x - centre_x) <= 0.5 and abs(y - centre_y) <= 0.5 and pixel:
                centre_opaque = True
    radial_mismatch = symmetry_mismatches / bounds_area
    radial_symmetry = radial_mismatch <= FORM_RADIAL_MISMATCH_MAX
    cluster_count = count_clusters(opaque, width, height)
    centre_clear = not centre_opaque

    if cluster_count >= 3 or (
        cluster_count > 1 and fill_ratio < FORM_SCATTERED_FILL
    ):
        form_class = "scattered"
    elif aspect_ratio >= FORM_WIDE_ASPECT:
        form_class = "wide-flat"
    elif aspect_ratio <= FORM_TALL_ASPECT:
        form_class = "tall-thin"
    elif radial_symmetry and centre_clear and fill_ratio <= FORM_RING_MAX_FILL:
        form_class = "ring-like"
    elif fill_ratio <= FORM_CROSS_MAX_FILL and (
        radial_symmetry or centre_offset <= FORM_CENTERED_OFFSET_MAX
    ):
        form_class = "cross-like"
    else:
        form_class = "round-solid"

    return {
        "trim_bounds": (left, top, right, bottom),
        "aspect_ratio": aspect_ratio,
        "fill_ratio": fill_ratio,
        "centre_offset": centre_offset,
        "cluster_count": cluster_count,
        "radial_symmetry": radial_symmetry,
        "centre_clear": centre_clear,
        "form_class": form_class,
    }


def family_preferences(effect_id, icon_path=None):
    seed = effect_seed(effect_id)
    ordered = []
    keyword = keyword_glyph(effect_id)
    primary_rule = "hash"
    if keyword is not None:
        token, family = keyword
        ordered.append(family)
        primary_rule = f"keyword:{token}"
    if icon_path is not None:
        try:
            analysis = analyze_icon(Path(icon_path))
            candidates = FORM_CLASS_GLYPHS[analysis["form_class"]]
            offset = seed % len(candidates)
            for index in range(len(candidates)):
                family = candidates[(offset + index) % len(candidates)]
                if family not in ordered:
                    ordered.append(family)
            if keyword is None:
                primary_rule = f"icon-form:{analysis['form_class']}"
        except Exception:
            pass
    return ordered, primary_rule


def assign_glyphs(inputs):
    """REV 8 (semantic collision fallback): a claimed family used to be treated as fully
    exhausted the moment ANY effect used it, so a second effect that wanted the same family (two
    effects both preferring "shield", say) was bumped straight to whatever family happened to be
    least-used across the whole set -- often a family with no conceptual relationship at all
    ("resilience" -> "wave", "fear" -> "rook"). Collisions now fall through three tiers, each
    preserving as much of the original meaning as possible:

      1. The OTHER variants of the SAME preferred family (``pick_unused_variant``) -- a family
         is only truly exhausted once every one of its variants is in use; each variant already
         has its own guaranteed-unique silhouette, so reusing a family via a different variant
         costs nothing. Applied to every entry in ``preferences`` in turn (the keyword family
         first, then any icon-form candidates), not only the first.
      2. ``SEMANTIC_NEIGHBORS`` of the effect's HEAD (keyword) family -- meaning-adjacent
         families curated by hand, tried in order.
      3. The least-used family in the whole library (the pre-REV-8 behaviour) -- a genuine last
         resort, logged to stderr so it is never silent.

    Distinctness is tracked per GLYPH VARIANT (``used_glyphs``), not per family, since it is
    variants -- not families -- that must never repeat.
    """
    usage = {family: 0 for family in FAMILY_ORDER}
    used_glyphs = set()
    assignments = {}
    for entry in sorted(inputs, key=lambda item: item["id"]):
        effect_id = entry["id"]
        if effect_id in assignments:
            raise ValueError(f"duplicate effect id {effect_id}")
        raw_icon_path = entry.get("iconPath")
        icon_path = Path(raw_icon_path) if raw_icon_path else None
        seed = effect_seed(effect_id)
        preferences, primary_rule = family_preferences(effect_id, icon_path)

        chosen_family = None
        chosen_glyph = None
        preference_index = -1
        fallback_tier = "preferred"

        # Tier 1: walk the preference list itself (keyword family, then any icon-form
        # candidates); for EACH candidate, exhaust its own variants before moving to the next.
        for index, candidate in enumerate(preferences):
            glyph = pick_unused_variant(candidate, seed, used_glyphs)
            if glyph is not None:
                chosen_family, chosen_glyph, preference_index = candidate, glyph, index
                fallback_tier = "preferred" if index == 0 else "preferred-set"
                break

        # Tier 2: the head family's curated semantic neighbours.
        if chosen_family is None and preferences:
            for neighbour in SEMANTIC_NEIGHBORS.get(preferences[0], ()):
                glyph = pick_unused_variant(neighbour, seed, used_glyphs)
                if glyph is not None:
                    chosen_family, chosen_glyph = neighbour, glyph
                    fallback_tier = "neighbourhood"
                    break

        # Tier 3: genuine last resort -- least-used family with any variant still free.
        if chosen_family is None:
            eligible = [
                family for family in FAMILY_ORDER
                if pick_unused_variant(family, seed, used_glyphs) is not None
            ]
            if not eligible:
                raise ValueError(f"no glyph variants remain for effect {effect_id!r}")
            minimum_usage = min(usage[family] for family in eligible)
            offset = seed % len(FAMILY_ORDER)
            for index in range(len(FAMILY_ORDER)):
                candidate = FAMILY_ORDER[(offset + index) % len(FAMILY_ORDER)]
                if candidate in eligible and usage[candidate] == minimum_usage:
                    chosen_family = candidate
                    chosen_glyph = pick_unused_variant(candidate, seed, used_glyphs)
                    fallback_tier = "last-resort"
                    break
            sys.stderr.write(
                "swirl_gen: last-resort family fallback for "
                f"{effect_id!r} ({primary_rule}) -> {chosen_family!r}\n"
            )

        usage[chosen_family] += 1
        used_glyphs.add(chosen_glyph)
        variant_index = GLYPH_VARIANTS[chosen_family].index(chosen_glyph)
        selection_rule = (
            primary_rule
            if preference_index == 0
            else f"set-fallback:{primary_rule}->{chosen_family}[{fallback_tier}]"
        )
        assignments[effect_id] = {
            "glyph": chosen_glyph,
            "glyph_family": chosen_family,
            "variant_index": variant_index,
            "source_kind": "set-assigned",
            "selection_rule": selection_rule,
            "preference_index": preference_index,
            "form_class": "none",
        }
    return assignments


def select_glyph(effect_id, icon_path=None, assigned_glyph=None):
    # REV 7 (modifier accent): the modifier is a property of the effect's OWN name, independent
    # of which branch below ends up choosing the rendered glyph (assigned/keyword/icon/hash), so
    # it is computed once up front and attached to every returned decision. It is only ever
    # non-None when `keyword_glyph` itself matched (icon/hash are reached precisely when it
    # didn't), which is exactly the case where "render the head glyph exactly as today" has
    # nothing to fall back to.
    keyword = keyword_glyph(effect_id)
    modifier_token, modifier_family = (None, None)
    # REV 10 (full-name consumption): every other family-mapped token, right-to-left, not just the
    # first -- attached to every returned decision alongside the REV 7 single-modifier fields
    # above (which the golden assertions still pin verbatim), for ``apply_variation`` to consume.
    modifier_families = []
    if keyword is not None:
        modifier = keyword_modifier(effect_id, keyword[0], keyword[1])
        if modifier is not None:
            modifier_token, modifier_family = modifier
        modifier_families = [family for _token, family in keyword_modifiers(
            effect_id, keyword[0], keyword[1]
        )]

    if assigned_glyph is not None:
        if assigned_glyph not in GLYPHS:
            raise ValueError(f"unknown assigned glyph {assigned_glyph!r}")
        family = GLYPH_TO_FAMILY[assigned_glyph]
        return {
            "glyph": assigned_glyph,
            "glyph_family": family,
            "variant_index": GLYPH_VARIANTS[family].index(assigned_glyph),
            "source_kind": "set-assigned",
            "selection_rule": f"set-assigned:{assigned_glyph}",
            "form_class": "none",
            "modifier_token": modifier_token,
            "modifier_family": modifier_family,
            "modifier_families": modifier_families,
        }
    seed = effect_seed(effect_id)
    if keyword is not None:
        token, family = keyword
        variants = GLYPH_VARIANTS[family]
        variant_index = seed % len(variants)
        return {
            "glyph": variants[variant_index],
            "glyph_family": family,
            "variant_index": variant_index,
            "source_kind": "keyword",
            "selection_rule": f"keyword:{token}",
            "form_class": "none",
            "modifier_token": modifier_token,
            "modifier_family": modifier_family,
            "modifier_families": modifier_families,
        }

    if icon_path is not None:
        try:
            analysis = analyze_icon(Path(icon_path))
            candidates = FORM_CLASS_GLYPHS[analysis["form_class"]]
            family = candidates[seed % len(candidates)]
            variants = GLYPH_VARIANTS[family]
            variant_index = seed % len(variants)
            return {
                "glyph": variants[variant_index],
                "glyph_family": family,
                "variant_index": variant_index,
                "source_kind": "icon",
                "selection_rule": f"icon-form:{analysis['form_class']}",
                "modifier_token": None,
                "modifier_family": None,
                "modifier_families": [],
                **analysis,
            }
        except Exception:
            pass

    names = tuple(GLYPHS)
    return {
        "glyph": names[seed % len(names)],
        "glyph_family": names[seed % len(names)],
        "variant_index": 0,
        "source_kind": "hash",
        "selection_rule": "hash",
        "form_class": "none",
        "modifier_token": None,
        "modifier_family": None,
        "modifier_families": [],
    }


def render_glyph_with_palette(glyph_name, palette, frame, rows_override=None):
    # `rows_override` lets a caller (render_effect_frames, for the REV 7 modifier accent) supply
    # already-composited row-strings -- e.g. a head glyph with a small accent spliced in -- while
    # every other call site keeps looking the glyph up by name. The tone-distribution logic below
    # is unchanged either way; it only ever reads `rows`.
    rows = rows_override[frame] if rows_override is not None else GLYPHS[glyph_name][frame]
    shadow_base = sorted(
        (
            (x, y)
            for y, row in enumerate(rows)
            for x, character in enumerate(row)
            if character == "2"
        ),
        key=lambda position: (position[0] + position[1], position[1], position[0]),
    )
    light_highlight = sorted(
        (
            (x, y)
            for y, row in enumerate(rows)
            for x, character in enumerate(row)
            if character == "3"
        ),
        key=lambda position: (position[0] + position[1], position[1], position[0]),
    )
    base_count = min(
        len(shadow_base) - 1,
        max(1, (len(shadow_base) + 1) // 2),
    )
    highlight_count = min(
        len(light_highlight) - 1,
        max(1, (len(light_highlight) + 2) // 3),
    )
    base_pixels = set(shadow_base[:base_count])
    highlight_pixels = set(light_highlight[:highlight_count])
    transparent = (0, 0, 0, 0)
    pixels = []
    for y, row in enumerate(rows):
        for x, character in enumerate(row):
            if character == "1":
                pixels.append(palette[0])
            elif character == "2":
                pixels.append(palette[2] if (x, y) in base_pixels else palette[1])
            elif character == "3":
                pixels.append(
                    palette[4] if (x, y) in highlight_pixels else palette[3]
                )
            else:
                pixels.append(transparent)
    image = Image.new("RGBA", (CANVAS, CANVAS), (0, 0, 0, 0))
    image.putdata(pixels)
    return image


def render_glyph(glyph_name, color_int, frame, icon_path=None):
    return render_glyph_with_palette(
        glyph_name,
        compute_palette(color_int & 0xFFFFFF, icon_path),
        frame,
    )


def render_effect_frames(
    effect_id,
    color_int,
    category,
    icon_path=None,
    *,
    canvas=CANVAS,
    assigned_glyph=None,
):
    del category
    if canvas != CANVAS:
        raise ValueError(f"symbolic particles must render at {CANVAS}x{CANVAS}")
    decision = select_glyph(effect_id, icon_path, assigned_glyph)
    palette, palette_decision = compute_palette_choice(
        color_int & 0xFFFFFF, icon_path
    )
    del palette_decision
    # REV 10 (procedural variation): every family-mapped token beyond the head may contribute its
    # own accent (Part A), then 1-3 CRC32(effect_id)-seeded structural mutations are layered on
    # top (Part B), optionally nudged by coarse icon features (Part C) -- see ``apply_variation``.
    # Icon changes are already covered by the manifest's own ``iconFingerprint`` cache key and the
    # effect id this is generated under cannot change post-hoc, so no new cache field is needed.
    icon_features = analyze_icon_features(icon_path)
    final_rows, _mutations_applied, _accent_families = apply_variation(
        effect_id, GLYPHS[decision["glyph"]], decision.get("modifier_families") or [],
        icon_features,
    )
    return [
        render_glyph_with_palette(decision["glyph"], palette, frame, final_rows)
        for frame in range(FRAME_COUNT)
    ]


def render_fallback_frame(frame, canvas=CANVAS):
    """REV 9 (fallback repair): this used to reference five ``PALETTE_*_LIGHTNESS`` constants
    left over from the pre-REV-6 fixed absolute lightness ramp, which were deleted when the
    palette was rewritten to anchor lightness to each effect's own colour -- leaving this function
    raising ``NameError`` and ``--fallback`` mode producing zero files. There is no per-effect
    colour to anchor to here, so it uses the fixed ``FALLBACK_LIGHTNESS_ANCHOR`` with the same
    room-adaptive ``palette_lightness_bands`` spread every other palette uses, at zero saturation
    (a hue is still passed through for parity with every other ``hsl_rgba`` call site, but at
    ``saturation=0.0`` it contributes nothing -- every resulting pixel is exactly grayscale,
    R == G == B, as the runtime-tintable fallback contract requires).
    """
    if canvas != CANVAS:
        raise ValueError(f"fallback must render at {CANVAS}x{CANVAS}")
    bands = palette_lightness_bands(FALLBACK_LIGHTNESS_ANCHOR)
    neutral_palette = tuple(hsl_rgba(0.0, 0.0, lightness) for lightness in bands)
    return render_glyph_with_palette("sparkle", neutral_palette, frame)


def save_png(image, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, format="PNG", optimize=False)


def is_safe_key(key):
    if not isinstance(key, str) or not key:
        return False
    if "/" in key or "\\" in key or ".." in key:
        return False
    return bool(SAFE_KEY_PATTERN.fullmatch(key))


def parse_color(value):
    if isinstance(value, bool):
        raise ValueError("color must not be a boolean")
    if isinstance(value, int):
        return value & 0xFFFFFF
    if isinstance(value, str):
        text = value.strip()
        if text.lower().startswith("0x"):
            text = text[2:]
        elif text.startswith("#"):
            text = text[1:]
        return int(text, 16) & 0xFFFFFF
    raise ValueError(f"unsupported color value: {value!r}")


def run_golden_assertions():
    assert SCRIPT_VERSION == 13
    assert ART_SPEC_VERSION == 12
    assert FRAME_COUNT == 2 and CYCLE_TICKS == 16 and CANVAS == 8
    assert effect_seed("alexsmobs:earthquake") == 0x2EBB7CC9
    assert len(GLYPHS) == 58
    assert len(GLYPH_VARIANTS) == 44
    # REV 7 (head-noun-first): the head token is now the RIGHTMOST dictionary hit, so every
    # multi-token case below that used to report an earlier/leading token now reports the head
    # noun instead -- the family only changes when the old leading word and the new head word
    # belong to different families (lava_vision, tigers_blessing, poison_resistance).
    assert keyword_glyph("alexsmobs:fleet_footed") == ("footed", "arrow")
    assert keyword_glyph("alexsmobs:earthquake") == ("earthquake", "crack")
    assert keyword_glyph("alexsmobs:bug_pheromones") == ("pheromones", "insect")
    assert keyword_glyph("alexsmobs:power_down") == ("power_down", "broken_down")
    assert keyword_glyph("alexsmobs:soulsteal") == ("soulsteal", "wisp")
    assert keyword_glyph("alexsmobs:fear") == ("fear", "wide_eye")
    assert keyword_glyph("alexsmobs:sunbird_blessing") == ("blessing", "sun_rays")
    assert keyword_glyph("alexsmobs:tigers_blessing") == ("blessing", "sun_rays")
    assert keyword_glyph("alexsmobs:poison_resistance") == ("resistance", "shield")
    assert keyword_glyph("alexsmobs:exsanguination") == (
        "exsanguination", "splatter",
    )
    assert keyword_glyph("alexsmobs:oiled") == ("oiled", "sheen_streak")
    # The headline diagnosed case: "lava_vision" must resolve to the VISION head (eye), not the
    # leading "lava" token (flame) -- with "lava" surfacing instead as the modifier accent.
    assert keyword_glyph("alexsmobs:lava_vision") == ("vision", "eye")
    assert keyword_modifier("alexsmobs:lava_vision", "vision", "eye") == ("lava", "flame")
    # Fallback-when-unmapped: an unmapped LAST token must not swallow an earlier mapped one.
    assert keyword_glyph("test:unknownword_bug") == ("bug", "insect")
    # Same-family modifiers (both tokens resolve to the SAME family) contribute no accent.
    assert keyword_modifier("alexsmobs:bug_pheromones", "pheromones", "insect") is None
    assert keyword_modifier("alexsmobs:earthquake", "earthquake", "crack") is None
    # A genuine two-family compound still produces a modifier even though the head changed.
    assert keyword_modifier("alexsmobs:tigers_blessing", "blessing", "sun_rays") == (
        "tigers", "claw",
    )
    # REV 7 (richer vocabulary): spot-check a few of the new concepts, including the user's own
    # "stabilize" -> rook example.
    assert keyword_glyph("test:stabilize") == ("stabilize", "rook")
    assert keyword_glyph("test:overencumbered") == ("overencumbered", "anchor")
    assert keyword_glyph("test:frosted") == ("frosted", "snowflake")
    # REV 8 (semantic collision fallback): missing synonyms added to the keyword dictionary, and
    # "valor"/"valour" moved from "asterisk" to "wing" (next to "valkyrie").
    assert keyword_glyph("test:dread") == ("dread", "wide_eye")
    assert keyword_glyph("test:fury") == ("fury", "asterisk")
    assert keyword_glyph("test:wrath") == ("wrath", "asterisk")
    assert keyword_glyph("test:perception") == ("perception", "eye")
    assert keyword_glyph("test:awareness") == ("awareness", "eye")
    assert keyword_glyph("deep_aether:valkyrie_valor") == ("valor", "wing")
    assert keyword_glyph("test:valour") == ("valour", "wing")
    # REV 9 (last-resort cleanup): "aether:inebriation" and "aether:remedy" previously matched no
    # keyword at all and fell to the arbitrary hash-picked last-resort tier, stealing glyphs from
    # effects with a genuine semantic-neighbour claim on them ("fear" off wide_eye,
    # "debilitating_sting" off barb). Both must now resolve directly via the keyword dictionary.
    assert keyword_glyph("aether:inebriation") == ("inebriation", "spiral")
    assert keyword_glyph("aether:remedy") == ("remedy", "heart")
    assert keyword_glyph("test:drunk") == ("drunk", "spiral")
    assert keyword_glyph("test:cure") == ("cure", "heart")

    # REV 9 (fallback repair): render_fallback_frame must produce a genuinely neutral (R == G == B
    # on every opaque pixel), binary-alpha, halo-free, 6-26px, 2-frame, >=4px-changed pair -- the
    # exact same contract as every hand-authored glyph -- now that its broken palette-constant
    # references are repaired.
    fallback_frames = [render_fallback_frame(frame) for frame in range(FRAME_COUNT)]
    fallback_pixel_rows = []
    for image in fallback_frames:
        pixels = list(image.getdata())
        opaque_count = sum(1 for pixel in pixels if pixel[3])
        assert COVERAGE_MIN_PX <= opaque_count <= COVERAGE_MAX_PX, opaque_count
        for red, green, blue, alpha in pixels:
            assert alpha in (0, 255), alpha
            if alpha == 0:
                assert (red, green, blue) == (0, 0, 0), "fallback frame has a halo pixel"
            else:
                assert red == green == blue, "fallback frame invented a hue"
        fallback_pixel_rows.append(pixels)
    fallback_changed = sum(
        1
        for first, second in zip(fallback_pixel_rows[0], fallback_pixel_rows[1])
        if first != second
    )
    assert fallback_changed >= 4, fallback_changed

    lava_decision = select_glyph("alexsmobs:lava_vision")
    assert lava_decision["glyph_family"] == "eye"
    assert lava_decision["modifier_family"] == "flame"
    lava_accented = apply_modifier_accent(
        GLYPHS[lava_decision["glyph"]], lava_decision["modifier_family"]
    )
    assert lava_accented is not None
    for frame in range(FRAME_COUNT):
        opaque = sum(character != "." for character in "".join(lava_accented[frame]))
        assert COVERAGE_MIN_PX <= opaque <= COVERAGE_MAX_PX
    roomy_bands = palette_lightness_bands(0.5)
    assert all(
        second - first >= PALETTE_LIGHTNESS_GAP - 1.0e-9
        for first, second in zip(roomy_bands, roomy_bands[1:])
    )
    for extreme_anchor in (0.0, 1.0, PALETTE_LIGHTNESS_ANCHOR_MIN, PALETTE_LIGHTNESS_ANCHOR_MAX):
        extreme_bands = palette_lightness_bands(extreme_anchor)
        assert all(-1.0e-9 <= band <= 1.0 + 1.0e-9 for band in extreme_bands)
        assert all(
            second >= first - 1.0e-9
            for first, second in zip(extreme_bands, extreme_bands[1:])
        )
    black_palette = compute_palette(0x000000)
    assert len(set(black_palette)) == 5
    assert all(red == green == blue for red, green, blue, _alpha in black_palette)
    silhouette_signatures = set()
    for glyph_name, frames in GLYPHS.items():
        assert len(frames) == FRAME_COUNT
        changed = 0
        for frame in frames:
            assert len(frame) == CANVAS
            assert all(len(row) == CANVAS for row in frame)
            assert all(character in ".123" for row in frame for character in row)
            opaque = sum(character != "." for row in frame for character in row)
            assert COVERAGE_MIN_PX <= opaque <= COVERAGE_MAX_PX, (glyph_name, opaque)
            assert sum(character == "1" for row in frame for character in row) >= 1
            assert sum(character == "2" for row in frame for character in row) >= 1
            assert sum(character == "3" for row in frame for character in row) >= 1
        for first_row, second_row in zip(frames[0], frames[1]):
            changed += sum(first != second for first, second in zip(first_row, second_row))
        assert changed >= 4, (glyph_name, changed)
        signature = "".join(
            "#" if character != "." else "."
            for frame in frames
            for row in frame
            for character in row
        )
        assert signature not in silhouette_signatures, glyph_name
        silhouette_signatures.add(signature)
        for frame in range(FRAME_COUNT):
            rendered = render_glyph(glyph_name, 0xF0E9E1, frame)
            tones = {pixel for pixel in rendered.getdata() if pixel[3]}
            assert TONE_MIN_COUNT <= len(tones) <= TONE_MAX_COUNT, (glyph_name, frame, tones)

    # REV 8 (semantic collision fallback): two effects that both prefer "shield" (only "shield"
    # itself has no head collision left to demonstrate at 1 variant, so exercise it directly)
    # must land on two DIFFERENT shield variants -- tier 1 -- rather than one of them being
    # bumped to an unrelated family.
    shield_pair = assign_glyphs([
        {"id": "test:alpha_resistance"},
        {"id": "test:beta_resistance"},
    ])
    assert {
        shield_pair["test:alpha_resistance"]["glyph_family"],
        shield_pair["test:beta_resistance"]["glyph_family"],
    } == {"shield"}
    assert (
        shield_pair["test:alpha_resistance"]["glyph"]
        != shield_pair["test:beta_resistance"]["glyph"]
    )
    # A third simultaneous "shield" seeker, once both shield variants are spoken for, must fall
    # to tier 2 (a curated SEMANTIC_NEIGHBORS entry -- "rook" or "anchor" or "chain"), never to
    # an arbitrary least-used family such as "wave".
    shield_trio = assign_glyphs([
        {"id": "test:alpha_resistance"},
        {"id": "test:beta_resistance"},
        {"id": "test:gamma_resistance"},
    ])
    # "rook" is the first entry of SEMANTIC_NEIGHBORS["shield"] and nothing else in this batch
    # has touched it, so the third seeker deterministically lands there, not on "anchor"/
    # "chain" (both still legal neighbours) or any unrelated family.
    assert shield_trio["test:gamma_resistance"]["glyph_family"] == "rook"
    # The headline regression: "sunny" (sun_rays) must NEVER be pushed all the way to
    # "snowflake" merely because some other effect got to "sun_rays" first, and a genuine
    # "frosted"/snowflake effect must still get its own rightful family untouched.
    sun_and_frost = assign_glyphs([
        {"id": "aaa:already_sunny"},
        {"id": "buzzier_bees:sunny"},
        {"id": "twilightforest:frosted"},
    ])
    assert sun_and_frost["buzzier_bees:sunny"]["glyph_family"] != "snowflake"
    assert sun_and_frost["twilightforest:frosted"]["glyph_family"] == "snowflake"

    # REV 10 (full-name consumption): a genuine three-family compound must contribute EVERY
    # other family-mapped token as its own accent, right-to-left, not just the first ("web" is
    # closer to the head "vision" than "lava" is, so it comes first).
    assert keyword_modifiers("test:lava_web_vision", "vision", "eye") == [
        ("web", "web"), ("lava", "flame"),
    ]
    # A repeated family (two tokens mapping to the SAME non-head family, via two different
    # synonyms) contributes only once, keeping the token closest to the head.
    assert keyword_modifiers("test:fire_lava_vision", "vision", "eye") == [("lava", "flame")]
    assert keyword_modifiers("alexsmobs:lava_vision", "vision", "eye") == [("lava", "flame")]
    assert keyword_modifiers("alexsmobs:bug_pheromones", "pheromones", "insect") == []

    # REV 10 (structural mutations): 1-3 kinds, FRAME_STATE_VARIATION always tried last (it can
    # never by itself change frame 0 -- see mutate_frame_state), the other four seed-rotated.
    for probe_id in ("alexsmobs:lava_vision", "test:lava_web_vision", "aether:remedy"):
        ordered, target_count = choose_mutation_kinds(effect_seed(probe_id))
        assert ordered[-1] == "frame_state_variation", (probe_id, ordered)
        assert set(ordered) == set(MUTATION_KINDS), (probe_id, ordered)
        assert 1 <= target_count <= 3, (probe_id, target_count)

    # REV 10 (apply_variation): the composed result for a real glyph/effect must still satisfy
    # every per-glyph contract (coverage/tones/frame-diff) and must actually differ from the
    # unmutated library base -- proving the mutation pipeline is reachable and not a no-op.
    flame_rows, flame_mutations, flame_accents = apply_variation(
        "supplementaries:flammable", GLYPHS["flame"], [], None
    )
    assert _valid_rows(flame_rows)
    assert flame_rows != GLYPHS["flame"]
    assert flame_mutations and flame_accents == []
    # An effect whose modifier family has no motif fit at all (or no modifiers) must still
    # degrade gracefully to a valid (if unaccented) result -- never raise, never go invalid.
    lava_rows, _lava_mutations, lava_accents = apply_variation(
        "alexsmobs:lava_vision", GLYPHS["eye_narrow"],
        [family for _token, family in keyword_modifiers("alexsmobs:lava_vision", "vision", "eye")],
        None,
    )
    assert _valid_rows(lava_rows)
    assert lava_accents == ["flame"]


def normal_mode(job_path):
    try:
        with job_path.open("r", encoding="utf-8") as handle:
            job = json.load(handle)
        if job.get("artSpecVersion") != ART_SPEC_VERSION:
            raise ValueError(
                f"artSpecVersion must be {ART_SPEC_VERSION}, "
                f"got {job.get('artSpecVersion')!r}"
            )
        out_dir = Path(job["outDir"])
        effects = job.get("effects", [])
        batch_assignments = assign_glyphs(effects)
    except Exception as exc:
        sys.stderr.write(f"swirl_gen: failed to read job file {job_path}: {exc}\n")
        return 1

    all_ok = True
    for entry in effects:
        effect_id = entry.get("id")
        safe_key = entry.get("safeKey")
        try:
            if not effect_id:
                raise ValueError("missing 'id'")
            if not is_safe_key(safe_key):
                raise ValueError(f"unsafe or missing safeKey: {safe_key!r}")
            color_int = parse_color(entry.get("color", 0xFFFFFF))
            category = entry.get("category", "NEUTRAL")
            assigned_glyph = entry.get("assignedGlyph")
            if isinstance(category, str) and "|glyph=" in category:
                category, assigned_glyph = category.split("|glyph=", 1)
            if assigned_glyph is None:
                assigned_glyph = batch_assignments[effect_id]["glyph"]
            raw_icon_path = entry.get("iconPath")
            icon_path = Path(raw_icon_path) if raw_icon_path else None
            frames = render_effect_frames(
                effect_id,
                color_int,
                category,
                icon_path,
                assigned_glyph=assigned_glyph,
            )
            effect_dir = out_dir / safe_key
            for frame, image in enumerate(frames):
                save_png(image, effect_dir / f"{frame}.png")
        except Exception as exc:
            sys.stderr.write(
                "swirl_gen: failed to generate effect "
                f"{effect_id!r} (safeKey={safe_key!r}): {exc}\n"
            )
            all_ok = False
    return 0 if all_ok else 1


def fallback_mode(out_dir):
    ok = True
    for frame in range(FRAME_COUNT):
        try:
            save_png(render_fallback_frame(frame), out_dir / f"{frame}.png")
        except Exception as exc:
            sys.stderr.write(f"swirl_gen: fallback frame {frame} failed: {exc}\n")
            ok = False
    return 0 if ok else 1


def main(argv):
    run_golden_assertions()
    if len(argv) == 2 and argv[0] == "--fallback":
        return fallback_mode(Path(argv[1]))
    if len(argv) == 1:
        return normal_mode(Path(argv[0]))
    sys.stderr.write(
        "usage: swirl_gen.py <gen_job.json> | swirl_gen.py --fallback <outDir>\n"
    )
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
