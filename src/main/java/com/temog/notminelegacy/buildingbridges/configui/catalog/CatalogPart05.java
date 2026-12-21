package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.NekomasBackportConfig;
import com.temog.notminelegacy.buildingbridges.config.NmlScaleConfig;
import com.temog.notminelegacy.buildingbridges.config.ReachMergeConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

/** Catalog batch 05: startup audit, scale crossovers, Deep Aether x Overdue Overhauls Reach merge. */
public final class CatalogPart05 implements BridgeCatalogPart {

    private static final String AUDIT_FILE = "buildingbridges/nekomas-fixed-&-vanilla-backport-content-audit.toml";
    private static final String SCALE_FILE = "buildingbridges/capybara-uam-&-nekomas-fixed-&-not-mine-legacy-scale.toml";
    private static final String REACH_FILE = "buildingbridges/deep-aether-&-overdue-overhauls-reach.toml";

    public CatalogPart05() {}

    @Override
    public void contribute(CatalogSink sink) {
        String audit = ForgeSpecStore.idFor(AUDIT_FILE);
        sink.store(ForgeSpecStore.of(AUDIT_FILE, () -> NekomasBackportConfig.SPEC));
        sink.bridge(BridgeDef.builder("nekomas-vanilla-backport-audit")
                .name("Nekoma's Fixed x Vanilla Backport Content Audit")
                .summary("Writes a startup report to the game log listing the minecraft ids Nekoma's Fixed expects "
                        + "from Vanilla Backport that are missing. Diagnostic only; it never changes gameplay.")
                .group(BridgeGroup.FIXES)
                .requires("nekomasfixed", "vanillabackport")
                .scope(audit)
                .master(MasterSpec.single(KeyRef.of(audit, "audit.enableStartupAudit"), ApplyTiming.RESTART)
                        .withNote("The report runs once at launch. Turning it off only silences the log lines."))
                .override(KeyOverride.at(audit, "audit.enableStartupAudit")
                        .label("Run startup report")
                        .timing(ApplyTiming.RESTART)
                        .note("Log-only: the audit runs once per launch and has no gameplay effect either way."))
                .note("Diagnostic: this switch only controls log output.")
                .icon("minecraft:writable_book")
                .build());

        String scale = ForgeSpecStore.idFor(SCALE_FILE);
        sink.store(ForgeSpecStore.of(SCALE_FILE, () -> NmlScaleConfig.SPEC));
        sink.bridge(BridgeDef.builder("nml-scale-crossovers")
                .name("Not Mine Legacy Scale Crossovers")
                .summary("Nautilus Shell judges mobs by how big they look after the /scale command instead of "
                        + "their raw hitbox. Capybara only adds a visual-size restriction on top of the hitbox "
                        + "check, so large mobs shrunk by rendering stay ineligible.")
                .group(BridgeGroup.CREATURES)
                .requires("notminelegacy")
                .optional("nekomasfixed", "capybara_uam")
                .alias("nml-scale-crossover")
                .scope(scale)
                .master(MasterSpec.single(KeyRef.of(scale, "master.enabled"), ApplyTiming.LIVE))
                .override(KeyOverride.at(scale, "scale_crossover.nautilusShellUsesScale")
                        .label("Nautilus Shell uses visual size")
                        .timing(ApplyTiming.LIVE)
                        .note("Needs Nekoma's Fixed and Not Mine Legacy; does nothing without both."))
                .override(KeyOverride.at(scale, "scale_crossover.capybaraCarryUsesScale")
                        .label("Capybara carry uses visual size")
                        .timing(ApplyTiming.LIVE)
                        .note("Needs Capybara (capybara_uam) and Not Mine Legacy; does nothing without both."))
                .note("Off restores each mod's own hitbox-based size check.")
                .icon("minecraft:nautilus_shell")
                .build());

        String reach = ForgeSpecStore.idFor(REACH_FILE);
        sink.store(ForgeSpecStore.of(REACH_FILE, () -> ReachMergeConfig.SPEC));
        sink.bridge(BridgeDef.builder("deep-aether-overdue-overhauls-reach")
                .name("Reach Merge (Deep Aether x Overdue Overhauls)")
                .summary("One Reach enchantment works on tools and Aether gloves, with a combined reach cap, and "
                        + "Reach replaces Gloves Block Reach in loot books.")
                .group(BridgeGroup.ITEMS)
                .requires("overdueoverhauls", "notminelegacy", "deep_aether", "aether", "aeroblender", "curios")
                .scope(reach)
                .master(MasterSpec.single(KeyRef.of(reach, "reach_merge.enabled"), ApplyTiming.RESTART))
                .latch("deep-aether-overdue-overhauls-reach")
                .override(KeyOverride.at(reach, "reach_merge.maxCombinedReachBonus")
                        .label("Combined reach cap")
                        .step(0.5)
                        .timing(ApplyTiming.LIVE)
                        .note("Blocks, 0 to 32. Over-cap reach is trimmed from the gloves first, never the tool."))
                .override(KeyOverride.at(reach, "reach_merge.replaceLootBooks")
                        .label("Replace Gloves Block Reach in loot")
                        .timing(ApplyTiming.LIVE))
                .note("Loot swap and glove reach stop immediately when switched off.")
                .note("Overdue Overhauls' glove targeting and the Deep Aether exclusivity rule change after a restart.")
                .lasting("Overdue Overhauls keeps accepting gloves as a Reach target until restart", false,
                        ApplyTiming.RESTART)
                .icon("minecraft:spyglass")
                .build());
    }
}
