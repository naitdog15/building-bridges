package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.NekomasQuarkConfig;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

import net.minecraftforge.registries.ForgeRegistries;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * Widens the termite's wood table -- one HEAD inject on {@code HollowLogType.getHollowBlock(Block)},
 * seven entries. Renamed from the mangrove-only version this replaces, since it now covers six more
 * woods than its old name described.
 *
 * <p>Two of the seven rows -- {@code minecraft:crimson_stem} and {@code minecraft:warped_stem} --
 * exist only because Nekoma's own table maps the <b>hyphae</b> for those two woods
 * ({@code CRIMSON(Blocks.CRIMSON_HYPHAE, …)}, {@code WARPED(Blocks.WARPED_HYPHAE, …)}) and never the
 * stem, even though both stems already sit inside {@code #minecraft:logs}. They change the termite's
 * table and nothing about its habitat: mounds still generate only in savanna and desert, so a stem
 * only gets chewed when a player brings termites to the Nether or a stem to a mound. The worldgen this
 * round adds is the organic source for those two blocks.
 *
 * <p>Targeted BY STRING, {@code remap = false}: {@code nekomasfixed} is deliberately not on this
 * module's compile classpath, and the shipped jar is SRG-reobfuscated, so the Mixin annotation
 * processor cannot generate a refmap entry for a {@code targets = "…"} string -- a selector naming a
 * vanilla-inherited method would resolve in dev and fail in production. {@code getHollowBlock(Block)}
 * survives unobfuscated because it is declared directly on {@code HollowLogType} and overrides
 * nothing. It is also the single choke point for every fix here: {@code getHollowState(BlockState)}
 * calls it internally, and {@code Termite$SearchForLogGoal} goes through {@code getHollowState}, so
 * one injection covers every caller with no change to the termite's own goal logic.
 *
 * <p>Every base id and every product id is resolved through {@link ForgeRegistries#BLOCKS} on every
 * call, never cached -- an id miss simply falls through to NF's own (buggy, for mangrove) or default
 * (no mapping, for the other four) behaviour. That is what lets this single {@code nekomasfixed}-only
 * mixin cover woods that need Vanilla Backport (pale oak) or Quark (blossom, azalea, ancient) without
 * joining either mod's gate set -- with either absent, those two rows simply never resolve a product
 * and nothing else changes.
 */
@Mixin(targets = "net.greenjab.nekomasfixed.registry.block.enums.HollowLogType", remap = false)
public abstract class NekomasHollowLogTypeMappingMixin {

    private static final ResourceLocation MANGROVE_LOG_ID = new ResourceLocation("minecraft", "mangrove_log");
    private static final ResourceLocation HOLLOW_MANGROVE_LOG_ID = new ResourceLocation("nekomasfixed", "hollow_mangrove_log");

    private static final ResourceLocation PALE_OAK_LOG_ID = new ResourceLocation("minecraft", "pale_oak_log");
    private static final ResourceLocation HOLLOW_PALE_OAK_LOG_ID = new ResourceLocation("nekomasfixed", "hollow_pale_oak_log");

    private static final ResourceLocation BLOSSOM_LOG_ID = new ResourceLocation("quark", "blossom_log");
    private static final ResourceLocation HOLLOW_BLOSSOM_LOG_ID = new ResourceLocation("quark", "hollow_blossom_log");

    private static final ResourceLocation AZALEA_LOG_ID = new ResourceLocation("quark", "azalea_log");
    private static final ResourceLocation HOLLOW_AZALEA_LOG_ID = new ResourceLocation("quark", "hollow_azalea_log");

    private static final ResourceLocation ANCIENT_LOG_ID = new ResourceLocation("quark", "ancient_log");
    private static final ResourceLocation HOLLOW_ANCIENT_LOG_ID = new ResourceLocation("quark", "hollow_ancient_log");

    private static final ResourceLocation CRIMSON_STEM_ID = new ResourceLocation("minecraft", "crimson_stem");
    private static final ResourceLocation HOLLOW_CRIMSON_STEM_ID = new ResourceLocation("nekomasfixed", "hollow_crimson_stem");

    private static final ResourceLocation WARPED_STEM_ID = new ResourceLocation("minecraft", "warped_stem");
    private static final ResourceLocation HOLLOW_WARPED_STEM_ID = new ResourceLocation("nekomasfixed", "hollow_warped_stem");

    /** Base log id -> hollow product id, for every row this mixin can produce. */
    private static final Map<ResourceLocation, ResourceLocation> WOOD_TABLE = Map.of(
            MANGROVE_LOG_ID, HOLLOW_MANGROVE_LOG_ID,
            PALE_OAK_LOG_ID, HOLLOW_PALE_OAK_LOG_ID,
            BLOSSOM_LOG_ID, HOLLOW_BLOSSOM_LOG_ID,
            AZALEA_LOG_ID, HOLLOW_AZALEA_LOG_ID,
            ANCIENT_LOG_ID, HOLLOW_ANCIENT_LOG_ID,
            CRIMSON_STEM_ID, HOLLOW_CRIMSON_STEM_ID,
            WARPED_STEM_ID, HOLLOW_WARPED_STEM_ID);

    @Inject(method = "getHollowBlock", at = @At("HEAD"), cancellable = true)
    private static void buildingbridges$widenTermiteWoodTable(Block baseLog, CallbackInfoReturnable<Block> cir) {
        ResourceLocation baseId = ForgeRegistries.BLOCKS.getKey(baseLog);
        if (baseId == null) {
            return;
        }

        ResourceLocation hollowId = WOOD_TABLE.get(baseId);
        if (hollowId == null || !buildingbridges$isRowEnabled(baseId)) {
            return;
        }

        Block hollow = ForgeRegistries.BLOCKS.getValue(hollowId);
        if (hollow == null) {
            return;
        }

        cir.setReturnValue(hollow);
    }

    private static boolean buildingbridges$isRowEnabled(ResourceLocation baseId) {
        if (MANGROVE_LOG_ID.equals(baseId)) {
            return NekomasQuarkConfig.FIX_MANGROVE_TERMITE_MAPPING.get();
        }
        if (PALE_OAK_LOG_ID.equals(baseId)) {
            return NekomasQuarkConfig.TERMITE_PALE_OAK.get();
        }
        if (CRIMSON_STEM_ID.equals(baseId) || WARPED_STEM_ID.equals(baseId)) {
            return NekomasQuarkConfig.TERMITE_NETHER_STEMS.get();
        }
        // The three quark: rows share one toggle -- see the class javadoc for why this stays inside
        // the nekomasfixed-only gate set even though its effect needs Quark loaded to resolve.
        return NekomasQuarkConfig.TERMITE_QUARK_WOODS.get();
    }
}
