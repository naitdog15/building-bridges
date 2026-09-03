package com.temog.notminelegacy.buildingbridges.compat.nekomasfixed;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.NekomasQuarkConfig;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import org.slf4j.Logger;
import org.violetmoon.zeta.module.IDisableable;

/**
 * The Java half of the {@code hollow-log-unify} bridge, and the only ordinary (non-mixin) class in
 * the hollow-log work that imports a Zeta type at all -- classloaded strictly from behind the {@code nekomasfixed}
 * + {@code quark} double gate at the call site in {@code BuildingBridges.onCommonSetup}, the exact
 * {@code QuarkPickarangSoundBridge.init()} precedent (see that class's javadoc for why the gate
 * belongs at the call site and not inside this class: a self-gate still classloads the class that
 * references the foreign types, and that load is the thing that must never happen when Quark is
 * absent).
 *
 * <p><b>Creative tab / JEI hide.</b> Not a {@code BuildCreativeModeTabContentsEvent}
 * removal: Zeta registers its own {@code CreativeTabManager::buildContents} listener at {@code
 * EventPriority.LOWEST} (verified in {@code ForgeZeta}), so a same-priority BB removal listener
 * would win or lose on mod registration order -- undefined. Going through Zeta's own gate instead
 * is ordering-proof: {@code CreativeTabManager.isItemEnabled} calls {@code IDisableable.isEnabled()},
 * which is {@code getModule().isEnabled() && doesConditionApply()}, and {@code
 * doesConditionApply()} on every one of these ten blocks is a bare {@code
 * enabledSupplier.getAsBoolean()} -- evaluated fresh on every call, so a supplier that reads BB's
 * config is live and reversible with no restart, and {@code zeta-common.toml}'s {@code "Hide
 * Disabled Content" = true} carries it into JEI for free.
 *
 * <p>The ten ids are Quark's own vanilla-wood hollow logs -- the exact set NF's twelve also cover,
 * minus the two woods (bamboo, pale oak) Quark has none of. Quark's three Quark-wood hollow logs
 * ({@code blossom}/{@code azalea}/{@code ancient}) are deliberately NOT in this list: they carry
 * their own {@code WoodSetHandler} condition already and are disjoint from NF's woods, so nothing
 * here should ever touch them. Each id is resolved fresh through {@link ForgeRegistries#BLOCKS}
 * and tolerated on a miss (a debug line, never a crash) -- nothing is cached in a field, matching
 * the standing cross-mod-lookup rule, even though in practice {@code init()} only ever runs once
 * per launch, after common setup has frozen the registries.
 *
 * <p>Lossless, verified against the shipped jar: {@code HollowLogsModule.register} constructs
 * these ten blocks in a loop with no {@code setCondition} call of its own, and {@code
 * ZetaPillarBlock}'s constructor seeds {@code enabledSupplier = BooleanSuppliers.TRUE} -- there is
 * no pre-existing condition on any of them for {@link IDisableable#setCondition} to clobber.
 *
 * <p><b>Worldgen is not handled here.</b> A hollow fallen log becomes Nekoma's Fixed's block for
 * that wood inside Quark's own generator ({@code QuarkFallenHollowLogSwapMixin}), at the moment the
 * log is placed, so nothing of Quark's own state -- not its {@code hollowChance}, not its Fallen
 * Logs module, not any of its config -- is written from this class or from anywhere else in this
 * feature.
 */
public final class NekomasHollowLogUnify {

    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * The ten Quark vanilla-wood hollow-log block ids NF also covers -- see {@code
     * data/quark/recipes/building/crafting/hollowlogs/} in {@code Quark-4.0-462.jar} for the
     * verified path list. Stems use no {@code _log} suffix (Quark's own naming), unlike the eight
     * plain logs.
     */
    private static final String[] HOLLOW_LOG_PATHS = {
            "hollow_oak_log", "hollow_spruce_log", "hollow_birch_log", "hollow_jungle_log",
            "hollow_acacia_log", "hollow_dark_oak_log", "hollow_mangrove_log", "hollow_cherry_log",
            "hollow_crimson_stem", "hollow_warped_stem"
    };

    private NekomasHollowLogUnify() {}

    /**
     * Called once from {@code BuildingBridges.onCommonSetup}'s {@code enqueueWork}, behind the
     * {@code nekomasfixed} + {@code quark} gate -- after registries are frozen, which is what the
     * block-id resolution below needs.
     */
    public static void init() {
        for (String path : HOLLOW_LOG_PATHS) {
            Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("quark", path));
            if (block == null) {
                LOGGER.debug("[buildingbridges] Could not resolve quark:{} -- skipping hollow-log hide for it", path);
                continue;
            }
            if (block instanceof IDisableable<?> disableable) {
                disableable.setCondition(() -> !NekomasQuarkConfig.hideQuarkHollowLogs());
            } else {
                LOGGER.debug("[buildingbridges] quark:{} resolved but is not IDisableable -- skipping hide", path);
            }
        }
    }
}
