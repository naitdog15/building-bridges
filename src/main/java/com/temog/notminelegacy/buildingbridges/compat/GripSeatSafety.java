package com.temog.notminelegacy.buildingbridges.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;

/**
 * Terrain-safety check for the crocodilian jaw-grip seat, shared by {@code AlligatorGrabRiderMixin}
 * and {@code AMCrocodileGripStateMixin}.
 *
 * <p>The first version of this check used the blanket {@code Level.noCollision(Entity, AABB)} —
 * rejecting ANY overlap anywhere in the victim's full bounding box against ANY block with a
 * collision shape. That turned out far stricter than the actual danger it exists to prevent: near
 * real underwater terrain (rocks, seafloor, coral) it rejected the seat constantly, since a
 * predator dragging a victim through open water routinely brushes a foot or shoulder past terrain
 * that was never actually going to suffocate anyone — which broke Crocodile's own death-roll dive
 * entirely (the grip kept ejecting the instant it approached the seafloor, trapping the pair at
 * the open, obstruction-free surface instead of dragging them down).
 *
 * <p>Replaced with a direct port of vanilla's own suffocation check, {@code Entity.isInWall()} — a
 * thin horizontal slice ({@code width*0.8}, height ~0) at EYE level, only counting blocks that are
 * both non-air and {@code BlockState.isSuffocating(...)} (excludes slabs, stairs, fences, leaves,
 * kelp, seagrass, and other non-full/non-opaque shapes vanilla itself doesn't consider dangerous),
 * with an actual geometric overlap test — not just "any collision shape present anywhere in the
 * body." {@code isInWall()} itself can't be called for a hypothetical future position (it always
 * reads the entity's CURRENT position), so this reimplements its exact logic parameterized by a
 * candidate seat position instead of the entity's real one.
 */
public final class GripSeatSafety {

    /** True if placing {@code passenger}'s feet at the given coordinates would suffocate them. */
    public static boolean wouldSuffocateAt(Entity passenger, double seatX, double seatY, double seatZ) {
        Level level = passenger.level();
        Vec3 eyePos = new Vec3(seatX, seatY + passenger.getEyeHeight(), seatZ);
        float halfWidth = passenger.getBbWidth() * 0.8F;
        AABB probe = AABB.ofSize(eyePos, halfWidth, 1.0E-6D, halfWidth);
        return BlockPos.betweenClosedStream(probe).anyMatch(pos -> {
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || !state.isSuffocating(level, pos)) return false;
            return Shapes.joinIsNotEmpty(
                    state.getCollisionShape(level, pos).move(pos.getX(), pos.getY(), pos.getZ()),
                    Shapes.create(probe),
                    BooleanOp.AND);
        });
    }

    private GripSeatSafety() {}
}
