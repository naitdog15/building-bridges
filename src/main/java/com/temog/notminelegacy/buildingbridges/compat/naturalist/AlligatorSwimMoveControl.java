package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Alligator;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;

/**
 * Ports vanilla {@code Turtle.TurtleMoveControl}'s water-aware move control onto Naturalist's
 * {@code Alligator} — see {@code NaturalistAlligatorSwimMixin} for the full rationale (Alligator's
 * native navigator/move-control combo has zero water-column awareness; this reuses vanilla's own
 * amphibious-reptile solution instead of reimplementing AM's proprietary aquatic move controller).
 *
 * <p>Deliberately does NOT port Turtle's "home position" speed halving or baby-speed clamp —
 * Alligator has no analogous home-pos concept. Everything else mirrors {@code TurtleMoveControl}
 * verbatim.
 */
public class AlligatorSwimMoveControl extends MoveControl {

    private final Alligator alligator;

    public AlligatorSwimMoveControl(Alligator alligator) {
        super(alligator);
        this.alligator = alligator;
    }

    private void updateSpeed() {
        if (this.alligator.isInWater()) {
            this.alligator.setDeltaMovement(this.alligator.getDeltaMovement().add(0.0D, 0.005D, 0.0D));
        }
        // Turtle's own version also halves speed every tick while on ground (Math.max(speed/2,
        // 0.06)) — a deliberate "turtles waddle awkwardly on land" design choice that doesn't
        // apply to Alligator, which should move at a normal land-predator pace matching Crocodile.
        // That branch was mechanically carried over in the initial port and silently fought the
        // MOVEMENT_SPEED attribute value set elsewhere (NaturalistAlligatorCombatMixin) no matter
        // what it was set to — removed per confirmed live-test feedback ("extremely slow on land").
    }

    @Override
    public void tick() {
        this.updateSpeed();
        if (this.operation == MoveControl.Operation.MOVE_TO && !this.alligator.getNavigation().isDone()) {
            double d0 = this.wantedX - this.alligator.getX();
            double d1 = this.wantedY - this.alligator.getY();
            double d2 = this.wantedZ - this.alligator.getZ();
            double d3 = Math.sqrt(d0 * d0 + d1 * d1 + d2 * d2);
            if (d3 < (double) 1.0E-5F) {
                this.alligator.setSpeed(0.0F);
            } else {
                d1 /= d3;
                float f = (float) (Mth.atan2(d2, d0) * (double) (180F / (float) Math.PI)) - 90.0F;
                this.alligator.setYRot(this.rotlerp(this.alligator.getYRot(), f, 90.0F));
                this.alligator.yBodyRot = this.alligator.getYRot();
                float f1 = (float) (this.speedModifier * this.alligator.getAttributeValue(Attributes.MOVEMENT_SPEED));
                this.alligator.setSpeed(Mth.lerp(0.125F, this.alligator.getSpeed(), f1));
                this.alligator.setDeltaMovement(this.alligator.getDeltaMovement().add(0.0D, (double) this.alligator.getSpeed() * d1 * 0.1D, 0.0D));
            }
        } else {
            this.alligator.setSpeed(0.0F);
        }
    }
}
