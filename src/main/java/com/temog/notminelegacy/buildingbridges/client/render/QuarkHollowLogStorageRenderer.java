package com.temog.notminelegacy.buildingbridges.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.temog.notminelegacy.buildingbridges.block.entity.QuarkHollowLogStorageBlockEntity;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws whatever block is stuffed into the bore of a Quark hollow log that has been upgraded with
 * Nekoma's Fixed's storage design. The log's own {@code hollow_log.json} model is unchanged --
 * this only paints the stored block into the hole that model already leaves open, exactly the way
 * Nekoma's Fixed does it for its own twelve hollow logs.
 *
 * <p><b>The transform is a straight port, not a guess.</b> Quark's hollow-log model walls sit at
 * {@code 0..2} and {@code 14..16} on both axes perpendicular to the log's length, which leaves a
 * {@code 2..14} bore -- and that is byte-for-byte the box Nekoma's Fixed's own hollow logs carve
 * out for their stored block. Since the two mods agree on the hole's geometry, the same
 * {@code translate(0.125, 0.125, 0.125)} / {@code scale(0.75)} that centers and shrinks a block to
 * fit Nekoma's Fixed's bore lands correctly in Quark's without any re-measurement.
 *
 * <p><b>Never config-gated.</b> The toggle that governs this feature only decides whether a
 * right-click can put something new into one of these logs -- it never decides whether something
 * already inside gets drawn. Gating the render call on that toggle would mean a player could stash
 * an item, flip the config off, and have their own block vanish from view while still physically
 * occupying the log, which is a data-loss bug wearing a feature toggle's clothes. So this class
 * reads only the block entity's own stored state and nothing from config -- it draws the truth of
 * what is actually in the log, always.
 */
public final class QuarkHollowLogStorageRenderer implements BlockEntityRenderer<QuarkHollowLogStorageBlockEntity> {

    private final BlockRenderDispatcher blockRenderer;

    public QuarkHollowLogStorageRenderer(BlockEntityRendererProvider.Context context) {
        this.blockRenderer = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(QuarkHollowLogStorageBlockEntity blockEntity, float partialTick, PoseStack poseStack,
                        MultiBufferSource buffer, int packedLight, int packedOverlay) {
        BlockState storedState = blockEntity.getStoredState();
        if (storedState.is(Blocks.AIR)) {
            return;
        }

        poseStack.pushPose();
        poseStack.translate(0.125, 0.125, 0.125);
        poseStack.scale(0.75F, 0.75F, 0.75F);
        blockRenderer.renderSingleBlock(storedState, poseStack, buffer, packedLight, packedOverlay);
        poseStack.popPose();
    }
}
