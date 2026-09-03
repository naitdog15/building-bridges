package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.nekomasfixed.NekomasHollowLogSupport;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

import net.minecraftforge.common.extensions.IForgeBlock;

import org.spongepowered.asm.mixin.Mixin;

/**
 * Part of the {@code hollow-log-fixes} bridge. Re-adds Quark's vertical hollow-log climb to
 * Nekoma's Fixed's twelve {@code HollowLogBlock}s -- a mechanic that exists on Quark's own {@code
 * HollowPillarBlock} class and has no Quark-side equivalent for a foreign block, since {@code
 * isLadderZeta} is a plain instance method, not something a tag or a Quark event can grant.
 *
 * <p>Targeted BY STRING, {@code remap = false}, for the same reobfuscation reason documented on
 * {@link NekomasHollowLogTypeMappingMixin}: {@code nekomasfixed} carries no compile-time refmap
 * entry, so only NF-declared names, Forge interface defaults, and foreign-mod interface methods
 * are safe injection surfaces. This class uses the second of those -- {@link
 * IForgeBlock#isLadder(BlockState, LevelReader, BlockPos, LivingEntity)} is a genuine Forge
 * default (verified against {@code forge-1.20.1-47.4.10}: {@code net.minecraft.world.level.block.Block}
 * already {@code implements IForgeBlock}, so {@code HollowLogBlock} inherits every other default
 * unchanged -- this mixin only ever adds the one override), exactly like {@code
 * NekomasHollowLogCrawlMixin} adds Quark's {@code ICrawlSpaceBlock#canCrawl} through the third
 * surface. No NF type is imported; the mixin doesn't even need one, since every blockstate read
 * routes through {@link NekomasHollowLogSupport}.
 *
 * <p>Deliberately its OWN mixin class, not folded into {@code NekomasHollowLogCrawlMixin} --
 * that one is gated on {@code nekomasfixed} AND {@code quark} in {@code BuildingBridgesMixinPlugin}
 * (crawling only means something with Quark's Hollow Logs module playing the walk-into tick), but
 * a climbable vertical hollow log is NF-side value on its own and this class is gated on {@code
 * nekomasfixed} alone. Quark's own vertical hollow logs stay climbable regardless of this class,
 * since {@code isLadderZeta} lives on Quark's block and this mixin never touches it.
 *
 * <p>Geometry replicated from {@code HollowPillarBlock.isLadderZeta} -- see {@link
 * NekomasHollowLogSupport#canClimb(BlockState, BlockPos, LivingEntity)} for the exact predicate,
 * plus the one NF-specific addition ({@code filled} refusal) that Quark's own logs have no
 * equivalent of: Quark's block carries no such property, and a Quark hollow log holding a block
 * seals its own bore through its shape instead, so nothing can be standing inside one to ask.
 */
@Mixin(targets = "net.greenjab.nekomasfixed.registry.block.HollowLogBlock", remap = false)
public abstract class NekomasHollowLogLadderMixin implements IForgeBlock {

    @Override
    public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) {
        return NekomasHollowLogSupport.canClimb(state, pos, entity);
    }
}
