package com.temog.notminelegacy.buildingbridges.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.client.BuildingBridgesClientEvents;
import com.temog.notminelegacy.buildingbridges.client.model.JarredNaturalistFireflyModel;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import com.temog.notminelegacy.buildingbridges.config.FireflyConfig;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class JarredFireflyWorldRenderer {
    private static final ResourceLocation FIREFLY_JAR_ID = new ResourceLocation("twilightforest", "firefly_jar");
    private static final ResourceLocation PARTICULAR_FIREFLY_ID = new ResourceLocation("particular", "firefly");
    private static final ResourceLocation FIREFLY_TEXTURE =
            new ResourceLocation("naturalist", "textures/entity/firefly/firefly.png");
    private static final int HORIZONTAL_RADIUS = 12;
    private static final int VERTICAL_RADIUS = 8;

    private static JarredNaturalistFireflyModel model;
    private static Block fireflyJarBlock;
    private static ParticleOptions jarParticle;
    private static boolean particleResolved;
    private static final Map<Long, Long> LAST_JAR_PARTICLE_TICK = new HashMap<>();

    private JarredFireflyWorldRenderer() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        if (!FireflyBridgeCompat.isCoreBlanketLinked()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        Level level = minecraft.level;
        if (level == null) {
            return;
        }

        Block jarBlock = resolveFireflyJarBlock();
        if (jarBlock == null) {
            return;
        }

        JarredNaturalistFireflyModel fireflyModel = resolveModel(minecraft);
        if (fireflyModel == null) {
            return;
        }

        Vec3 camera = event.getCamera().getPosition();
        BlockPos cameraPos = BlockPos.containing(camera);
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.entityCutoutNoCull(FIREFLY_TEXTURE));
        float age = level.getGameTime() + event.getPartialTick();

        for (BlockPos pos : BlockPos.betweenClosed(
                cameraPos.offset(-HORIZONTAL_RADIUS, -VERTICAL_RADIUS, -HORIZONTAL_RADIUS),
                cameraPos.offset(HORIZONTAL_RADIUS, VERTICAL_RADIUS, HORIZONTAL_RADIUS))) {
            BlockState state = level.getBlockState(pos);
            if (!state.is(jarBlock)) {
                continue;
            }
            emitJarParticle(level, pos, camera);
            renderJarredFirefly(level, pos, camera, age, poseStack, consumer, fireflyModel);
        }

        buffers.endBatch(RenderType.entityCutoutNoCull(FIREFLY_TEXTURE));
    }

    private static void renderJarredFirefly(Level level, BlockPos pos, Vec3 camera, float age,
                                            PoseStack poseStack, VertexConsumer consumer,
                                            JarredNaturalistFireflyModel fireflyModel) {
        int seed = pos.getX() * 73428767 ^ pos.getY() * 912931 ^ pos.getZ() * 42317861;
        float phase = age * 0.12F + (seed & 1023) * 0.017F;
        double bob = Math.sin(phase * 1.8F) * 0.045D;
        float turnPhase = age * 0.005F + (seed & 255) * 0.025F;
        float yaw = (float)(Math.sin(turnPhase) * 180.0D + Math.sin(turnPhase * 0.41F) * 180.0D);

        poseStack.pushPose();
        poseStack.translate(
                pos.getX() + 0.5D - camera.x,
                pos.getY() + 0.44D + bob - camera.y,
                pos.getZ() + 0.5D - camera.z);
        poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(180.0F));
        poseStack.scale(0.6F, 0.6F, 0.6F);

        fireflyModel.setupAnim(age + (seed & 31));
        fireflyModel.renderToBuffer(
                poseStack,
                consumer,
                LevelRenderer.getLightColor(level, pos),
                OverlayTexture.NO_OVERLAY,
                1.0F, 1.0F, 1.0F, 1.0F);
        poseStack.popPose();
    }

    private static void emitJarParticle(Level level, BlockPos pos, Vec3 camera) {
        if (!FireflyConfig.bridgeEnabledMirrored() || !FireflyConfig.TRAIL_ENABLED.get() || !FireflyBridgeCompat.isParticularLoaded()) {
            return;
        }
        resolveParticle();
        if (jarParticle == null) {
            return;
        }

        double maxDistance = FireflyConfig.TRAIL_MAX_DISTANCE_BLOCKS.get();
        if (camera.distanceToSqr(Vec3.atCenterOf(pos)) > maxDistance * maxDistance) {
            return;
        }

        long gameTime = level.getGameTime();
        long posKey = pos.asLong();
        long lastTick = LAST_JAR_PARTICLE_TICK.getOrDefault(posKey, Long.MIN_VALUE);
        int interval = Math.max(FireflyConfig.TRAIL_INTERVAL_TICKS.get(), 4);
        if (gameTime - lastTick < interval) {
            return;
        }
        LAST_JAR_PARTICLE_TICK.put(posKey, gameTime);
        if (LAST_JAR_PARTICLE_TICK.size() > 512) {
            LAST_JAR_PARTICLE_TICK.entrySet().removeIf(entry -> gameTime - entry.getValue() > 200L);
        }

        double x = pos.getX() + 0.5D + (level.random.nextDouble() - 0.5D) * 0.35D;
        double y = pos.getY() + 0.55D + level.random.nextDouble() * 0.35D;
        double z = pos.getZ() + 0.5D + (level.random.nextDouble() - 0.5D) * 0.35D;
        level.addParticle(jarParticle, x, y, z, 0.0D, -0.004D, 0.0D);
    }

    private static void resolveParticle() {
        if (particleResolved) {
            return;
        }
        particleResolved = true;
        ParticleType<?> type = ForgeRegistries.PARTICLE_TYPES.getValue(PARTICULAR_FIREFLY_ID);
        if (type instanceof SimpleParticleType simple) {
            jarParticle = simple;
        }
    }

    private static JarredNaturalistFireflyModel resolveModel(Minecraft minecraft) {
        if (model == null) {
            model = new JarredNaturalistFireflyModel(
                    minecraft.getEntityModels().bakeLayer(BuildingBridgesClientEvents.JARRED_NATURALIST_FIREFLY));
        }
        return model;
    }

    private static Block resolveFireflyJarBlock() {
        if (fireflyJarBlock == null) {
            fireflyJarBlock = ForgeRegistries.BLOCKS.getValue(FIREFLY_JAR_ID);
        }
        return fireflyJarBlock;
    }
}
