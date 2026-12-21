package com.temog.notminelegacy.buildingbridges.mixin.compat;

import javax.annotation.Nullable;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import org.spongepowered.asm.mixin.Mixin;

import org.violetmoon.quark.base.Quark;
import org.violetmoon.quark.content.automation.block.EnderWatcherBlock;
import org.violetmoon.quark.content.automation.block.be.EnderWatcherBlockEntity;

import com.temog.notminelegacy.remnantstars.core.stardust.IStardustSelectionSource;

/**
 * Feeds Quark's Ender Watcher into the Stardust network as a {@link IStardustSelectionSource}:
 * whenever the Watcher is being looked at, an adjacent Stardust Current wire (see
 * {@code StardustCurrentBlockEntity#pollAdjacentSelectionSources}) picks up the watching player's
 * position and carries it through the network like a sculk sensor's vibration origin, instead of
 * the Watcher's own (fixed, already-known-by-adjacency) position.
 *
 * <p>Only applied when both Quark and remnantstars are loaded (guarded by
 * {@link com.temog.notminelegacy.buildingbridges.mixin.BuildingBridgesMixinPlugin}) — this class
 * references both {@link EnderWatcherBlockEntity} and {@link IStardustSelectionSource} directly.
 */
@Mixin(value = EnderWatcherBlockEntity.class, remap = false)
public abstract class EnderWatcherStardustBridgeMixin implements IStardustSelectionSource {

    // Mirrors EnderWatcherBlockEntity.tick's own AABB radius, so the re-scan below considers
    // exactly the same players Quark itself just considered.
    private static final int WATCH_RANGE = 80;

    @Override
    @Nullable
    public BlockPos getStardustSelection() {
        // Master switch (config menu): off = the Watcher feeds nothing into the Stardust network.
        if (!com.temog.notminelegacy.buildingbridges.config.toggle.EnderWatcherStardustToggle.on()) {
            return null;
        }
        EnderWatcherBlockEntity self = (EnderWatcherBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null) {
            return null;
        }

        BlockState state = level.getBlockState(self.getBlockPos());
        if (!state.getValue(EnderWatcherBlock.WATCHED)) {
            return null;
        }

        return buildingbridges$findWatchingPlayerPos(level, self.getBlockPos());
    }

    @Override
    public int getStardustSelectionPriority() {
        EnderWatcherBlockEntity self = (EnderWatcherBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null) {
            return 10;
        }

        // POWER is already 0-15, scored by how close to the face center the player is looking —
        // the same scale TargetPacket clamps priority to, so a dead-center watch outranks a
        // glancing one exactly the way Quark's own redstone signal would.
        return level.getBlockState(self.getBlockPos()).getValue(EnderWatcherBlock.POWER);
    }

    /**
     * Re-derives WHICH player is watching, using the exact criteria as
     * {@link EnderWatcherBlockEntity#tick}. Quark's own block state only remembers the winning
     * centeredness score (POWER), not the player who produced it, so there is nothing to read off
     * — this recomputes it with Quark's own raytracing utility and ender-mask check rather than
     * inventing new detection logic.
     */
    @Nullable
    private static BlockPos buildingbridges$findWatchingPlayerPos(Level level, BlockPos pos) {
        List<Player> players = level.getEntitiesOfClass(Player.class,
                new AABB(pos.offset(-WATCH_RANGE, -WATCH_RANGE, -WATCH_RANGE).getCenter(),
                        pos.offset(WATCH_RANGE, WATCH_RANGE, WATCH_RANGE).getCenter()));
        if (players.isEmpty()) {
            return null;
        }

        EnderMan fakeEnderman = new EnderMan(EntityType.ENDERMAN, level);
        fakeEnderman.setPos(pos.getX() + 0.5, pos.getY() + 0.5 - fakeEnderman.getEyeHeight(), pos.getZ() + 0.5);

        Player bestPlayer = null;
        int bestWatch = -1;
        for (Player player : players) {
            ItemStack helm = player.getItemBySlot(EquipmentSlot.HEAD);
            fakeEnderman.lookAt(player, 180, 180);
            if (!helm.isEmpty() && Quark.ZETA.itemExtensions.get(helm).isEnderMaskZeta(helm, player, fakeEnderman)) {
                continue;
            }

            HitResult result = Quark.ZETA.raytracingUtil.rayTrace(player, level, player,
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, 64);
            if (result == null || result.getType() != HitResult.Type.BLOCK
                    || !((BlockHitResult) result).getBlockPos().equals(pos)) {
                continue;
            }

            Vec3 vec = result.getLocation();
            Direction dir = ((BlockHitResult) result).getDirection();
            double x = Math.abs(vec.x - pos.getX() - 0.5) * (1 - Math.abs(dir.getStepX()));
            double y = Math.abs(vec.y - pos.getY() - 0.5) * (1 - Math.abs(dir.getStepY()));
            double z = Math.abs(vec.z - pos.getZ() - 0.5) * (1 - Math.abs(dir.getStepZ()));
            // 0.7071067811865476 = hypotenuse of an isosceles triangle with cathetus 0.5 (Quark's
            // own constant, kept identical so our recomputed score matches its POWER exactly).
            double fract = 1 - (Math.sqrt(x * x + y * y + z * z) / 0.7071067811865476);
            int playerWatch = (int) Math.ceil(fract * 15);

            if (playerWatch > bestWatch) {
                bestWatch = playerWatch;
                bestPlayer = player;
            }
        }

        return bestPlayer != null ? bestPlayer.blockPosition() : null;
    }
}
