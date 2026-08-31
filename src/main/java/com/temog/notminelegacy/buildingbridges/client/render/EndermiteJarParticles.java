package com.temog.notminelegacy.buildingbridges.client.render;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import com.temog.notminelegacy.buildingbridges.crafting.MobJarIngredient;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;

/**
 * Spawns portal particles in and around any Supplementaries jar that contains a captured endermite.
 *
 * Runs client-side only on {@link RenderLevelStageEvent.Stage#AFTER_ENTITIES}.
 *
 * Two detection paths:
 *  1. Held item in either hand — particles float near the player's carried jar.
 *  2. Placed Supplementaries jar blocks in a 10-block radius — particles rise inside the block.
 *
 * Endermite detection uses {@link MobJarIngredient#containsMobId} — the same recursive NBT scan
 * used by the recipe ingredient so behaviour is always consistent.
 *
 * Particle emission is throttled per block position to avoid visual noise.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class EndermiteJarParticles {

    private static final String ENDERMITE_ID = "minecraft:endermite";
    private static final ResourceLocation SUPP_JAR_BLOCK_ID = new ResourceLocation("supplementaries", "jar");

    private static final int BLOCK_SEARCH_RADIUS = 10;
    private static final int BLOCK_VERT_RADIUS   = 5;
    private static final int PARTICLE_THROTTLE_TICKS = 6;

    private static Block suppJarBlock;
    private static final Map<Long, Long> LAST_BLOCK_TICK = new HashMap<>();

    private EndermiteJarParticles() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        if (!FireflyBridgeCompat.isSupplementariesLoaded()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        Level level = mc.level;
        Player player = mc.player;
        long gameTime = level.getGameTime();

        spawnHeldItemParticles(level, player, gameTime);
        spawnPlacedJarParticles(level, player, gameTime);
    }

    // --- held-item particles ---

    private static void spawnHeldItemParticles(Level level, Player player, long gameTime) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (!isEndermiteJar(stack)) continue;

            // Offset the particle cloud slightly in front of and below eye level so it
            // appears to originate from the held item, not the player's head centre.
            Vec3 eye = player.getEyePosition();
            Vec3 look = player.getLookAngle();
            Vec3 base = eye.add(look.scale(0.55D)).add(0.0D, -0.25D, 0.0D);

            if (gameTime % PARTICLE_THROTTLE_TICKS == 0) {
                spawnPortalCluster(level, base, 2);
            }
        }
    }

    // --- placed-block particles ---

    private static void spawnPlacedJarParticles(Level level, Player player, long gameTime) {
        Block jarBlock = resolveJarBlock();
        if (jarBlock == null) return;

        Vec3 camera = player.position();
        BlockPos centre = BlockPos.containing(camera);

        for (BlockPos pos : BlockPos.betweenClosed(
                centre.offset(-BLOCK_SEARCH_RADIUS, -BLOCK_VERT_RADIUS, -BLOCK_SEARCH_RADIUS),
                centre.offset( BLOCK_SEARCH_RADIUS,  BLOCK_VERT_RADIUS,  BLOCK_SEARCH_RADIUS))) {

            BlockState state = level.getBlockState(pos);
            if (!state.is(jarBlock)) continue;

            // Throttle gate FIRST — the NBT check below serialises the full block entity and must
            // not run every render frame (that would stall the render thread).
            long posKey = pos.asLong();
            long lastTick = LAST_BLOCK_TICK.getOrDefault(posKey, Long.MIN_VALUE);
            if (gameTime - lastTick < PARTICLE_THROTTLE_TICKS) continue;

            // Only now pay the cost of reading block entity NBT (~once every 6 ticks).
            if (!blockEntityHasEndermite(level, pos)) continue;

            LAST_BLOCK_TICK.put(posKey, gameTime);

            if (LAST_BLOCK_TICK.size() > 256) {
                LAST_BLOCK_TICK.entrySet().removeIf(e -> gameTime - e.getValue() > 200L);
            }

            spawnPortalCluster(level, Vec3.atCenterOf(pos), 3);
        }
    }

    // --- helpers ---

    private static boolean isEndermiteJar(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (itemId == null || !"supplementaries".equals(itemId.getNamespace())) return false;
        CompoundTag tag = stack.getTag();
        return tag != null && MobJarIngredient.containsMobId(tag, ENDERMITE_ID);
    }

    private static boolean blockEntityHasEndermite(Level level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return false;
        CompoundTag nbt = be.saveWithFullMetadata();
        return MobJarIngredient.containsMobId(nbt, ENDERMITE_ID);
    }

    private static void spawnPortalCluster(Level level, Vec3 origin, int count) {
        for (int i = 0; i < count; i++) {
            double ox = (level.random.nextDouble() - 0.5D) * 0.3D;
            double oy = level.random.nextDouble() * 0.3D;
            double oz = (level.random.nextDouble() - 0.5D) * 0.3D;
            level.addParticle(ParticleTypes.PORTAL,
                    origin.x + ox, origin.y + oy, origin.z + oz,
                    (level.random.nextDouble() - 0.5D) * 0.05D,
                    -level.random.nextDouble() * 0.05D,
                    (level.random.nextDouble() - 0.5D) * 0.05D);
        }
    }

    private static Block resolveJarBlock() {
        if (suppJarBlock == null) {
            suppJarBlock = ForgeRegistries.BLOCKS.getValue(SUPP_JAR_BLOCK_ID);
        }
        return suppJarBlock;
    }
}
