package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.AlexsMobsSupplementariesCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AlexsMobsSoapCompatHandler {
    private AlexsMobsSoapCompatHandler() {
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!com.temog.notminelegacy.buildingbridges.config.toggle.SoapCompatToggle.onShared()) {
            return;
        }
        if (!(event.getTarget() instanceof LivingEntity target)) {
            return;
        }

        Player player = event.getEntity();
        ItemStack held = player.getItemInHand(event.getHand());
        if (!AlexsMobsSupplementariesCompat.isSoap(held)) {
            return;
        }

        if (AlexsMobsSupplementariesCompat.isRhinoceros(target)) {
            tryCleanRhinoHorn(event, player, held, target);
            return;
        }

        if (!AlexsMobsSupplementariesCompat.hasRainbowJelly(target)) {
            return;
        }

        Level level = event.getLevel();
        if (!level.isClientSide && AlexsMobsSupplementariesCompat.clearRainbowJelly(target)) {
            consumeSoap(player, held);
            level.playSound(null, target.blockPosition(), AlexsMobsSupplementariesCompat.getWashSound(),
                    SoundSource.PLAYERS, 1.0F, 1.0F);
            spawnEntityParticles((ServerLevel) level, target, AlexsMobsSupplementariesCompat.getWashParticle());
        }

        player.swing(event.getHand());
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
    }

    /**
     * Soap wash for a Rhinoceros's horn-coated potion — an additional way to clear it
     * alongside AM's own water-bottle right-click (untouched; still lives in AM's native
     * {@code mobInteract} and keeps working). No-ops (returns without consuming soap or
     * cancelling the event) when the horn isn't coated, so AM's own interact logic — water
     * bottle, breeding — still runs normally. Effects are centred on the horn's approximate
     * world position rather than the rhino's whole bounding box, so the wash visibly reads as
     * happening on the horn.
     */
    private static void tryCleanRhinoHorn(PlayerInteractEvent.EntityInteract event, Player player,
                                           ItemStack held, LivingEntity rhino) {
        if (!AlexsMobsSupplementariesCompat.hasHornPotion(rhino)) {
            return;
        }

        Level level = event.getLevel();
        if (!level.isClientSide && AlexsMobsSupplementariesCompat.clearHornPotion(rhino)) {
            consumeSoap(player, held);
            Vec3 hornPos = hornPosition(rhino);
            level.playSound(null, hornPos.x, hornPos.y, hornPos.z, AlexsMobsSupplementariesCompat.getWashSound(),
                    SoundSource.PLAYERS, 1.0F, 1.0F);
            spawnPositionParticles((ServerLevel) level, hornPos, AlexsMobsSupplementariesCompat.getWashParticle());
        }

        player.swing(event.getHand());
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
    }

    /**
     * Approximate world position of the horn tip: forward of centre along the look vector by
     * half the bounding-box width, at half the bounding-box height. AM's rhino animates via
     * Citadel (not GeckoLib), so there's no bone-transform API available here to read the
     * real horn bone — this offset is close enough for a localised particle/sound cue.
     */
    private static Vec3 hornPosition(LivingEntity rhino) {
        Vec3 forward = rhino.getLookAngle().scale(rhino.getBbWidth() * 0.5D);
        return new Vec3(rhino.getX() + forward.x, rhino.getY() + rhino.getBbHeight() * 0.5D, rhino.getZ() + forward.z);
    }

    private static void spawnPositionParticles(ServerLevel level, Vec3 pos, ParticleOptions particle) {
        level.sendParticles(particle, pos.x, pos.y, pos.z, 8, 0.08D, 0.08D, 0.08D, 0.02D);
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!com.temog.notminelegacy.buildingbridges.config.toggle.SoapCompatToggle.onShared()) {
            return;
        }
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();

        if (AlexsMobsSupplementariesCompat.getRainbowGlassBlock().map(rainbowGlass -> block != rainbowGlass).orElse(true)) {
            return;
        }

        Player player = event.getEntity();
        ItemStack held = player.getItemInHand(event.getHand());
        if (!AlexsMobsSupplementariesCompat.isSoap(held)) {
            return;
        }

        if (!level.isClientSide) {
            level.setBlock(pos, Blocks.GLASS.defaultBlockState(), 3);
            consumeSoap(player, held);
            level.playSound(null, pos, AlexsMobsSupplementariesCompat.getWashSound(), SoundSource.BLOCKS, 1.0F, 1.0F);
            spawnBlockParticles((ServerLevel) level, pos, AlexsMobsSupplementariesCompat.getWashParticle());
        }

        player.swing(event.getHand());
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
    }

    private static void consumeSoap(Player player, ItemStack stack) {
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
    }

    private static void spawnEntityParticles(ServerLevel level, LivingEntity entity, ParticleOptions particle) {
        double width = Math.max(0.35D, entity.getBbWidth());
        double height = Math.max(0.35D, entity.getBbHeight());
        level.sendParticles(particle, entity.getX(), entity.getY() + height * 0.55D, entity.getZ(),
                12, width * 0.45D, height * 0.35D, width * 0.45D, 0.02D);
    }

    private static void spawnBlockParticles(ServerLevel level, BlockPos pos, ParticleOptions particle) {
        level.sendParticles(particle, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                12, 0.35D, 0.35D, 0.35D, 0.02D);
    }
}
