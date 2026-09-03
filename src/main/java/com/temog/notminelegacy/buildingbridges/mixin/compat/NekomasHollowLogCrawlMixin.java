package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.nekomasfixed.NekomasHollowLogSupport;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;

import org.violetmoon.quark.api.ICrawlSpaceBlock;

/**
 * Gives Nekoma's Fixed's hollow logs Quark's crawl-through semantics (BR-01). Quark's
 * {@code HollowLogsModule.tryClimb} tests {@code state.getBlock() instanceof ICrawlSpaceBlock} --
 * an interface check no tag or event can satisfy -- so this mixes the interface directly onto
 * NF's single hollow-log class, targeted BY STRING since {@code nekomasfixed} is not, and must
 * not become, a compile dependency of this module (see {@code build.gradle}; nothing here imports
 * an NF type).
 *
 * <p>Only {@link ICrawlSpaceBlock#canCrawl} is implemented -- the interface's sole abstract
 * method. {@code crawlHeight} defaults to {@code 0.13} and is already correct as-is: NF's bore
 * walls are 2px thick, exactly like Quark's own {@code HollowPillarBlock}, so the crawl floor
 * sits at 2/16 = 0.125 =~ 0.13 for both mods' logs. {@code isLog} defaults to {@code true}, which
 * is what makes {@code tryClimb} fire {@code HollowLogsModule.crawlTrigger} -- the manual trigger
 * registered as {@code quark:hollow_log_crawl} and consumed by Quark's own advancement file
 * {@code quark:crawl_in_hollow_log}. Neither default needs overriding.
 *
 * <p>All blockstate reads go through {@link NekomasHollowLogSupport}, which resolves them BY NAME
 * off the target's own {@code StateDefinition} -- this class never imports a nekomasfixed type,
 * and neither does its support helper. Covers all 12 NF hollow logs in one shot: every one of
 * them is constructed from {@code net.greenjab.nekomasfixed.registry.block.HollowLogBlock}, so
 * this single string-targeted mixin is the whole set.
 *
 * <p>Applied only when both {@code nekomasfixed} and {@code quark} are loaded -- gated in
 * {@code BuildingBridgesMixinPlugin}, same as every other optional-mod mixin in this module. If
 * NF ever renames or moves {@code HollowLogBlock}, this mixin silently never applies -- it adds
 * an interface, it injects nothing, so a target miss is inert rather than a crash.
 */
@Mixin(targets = "net.greenjab.nekomasfixed.registry.block.HollowLogBlock", remap = false)
public abstract class NekomasHollowLogCrawlMixin implements ICrawlSpaceBlock {

    @Override
    public boolean canCrawl(Level level, BlockState state, BlockPos pos, Direction direction) {
        return NekomasHollowLogSupport.canCrawl(state, direction);
    }
}
