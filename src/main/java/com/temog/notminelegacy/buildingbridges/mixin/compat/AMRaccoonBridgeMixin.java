package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityBlueJay;
import com.github.alexthe666.alexsmobs.entity.EntityRaccoon;
import com.github.alexthe666.alexsmobs.misc.AMTagRegistry;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IAMBlueJayBridge;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IAMRaccoonBridge;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Raccoon-side half of the blue jay/raccoon "team bond" follow-up to FX-07e (see
 * {@code AMBlueJayBridgeMixin} §5 for the jay-side half and {@code IAMRaccoonBridge}/
 * {@code IAMBlueJayBridge} for the shared contract). The pairing mechanic itself (feed jay glow
 * berries, then feed a raccoon within the window — {@code EntityRaccoon.bondWithBlueJays}) is
 * untouched native AM logic; this only layers mutual combat defense, a target leash, and a
 * glow-berry pacify/trust system on top.
 *
 * <p>Direction "raccoon is attacked → jay defends" needs no new code here: AM's own unmodified
 * {@code EntityBlueJay.tick()} already reads {@code getRaccoon().getTarget()} every tick and
 * adopts it. The one direction native AM has no equivalent for is "jay is attacked → raccoon
 * defends", pushed from the jay's mixin via {@link #buildingbridges$onAllyDamagedByAttacker}.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityRaccoon")
public abstract class AMRaccoonBridgeMixin extends TamableAnimal implements IAMRaccoonBridge {

    private static final int TRUST_WINDOW_TICKS = 1200;
    private static final double LEASH_RANGE_SQ = 24.0 * 24.0;
    private static final int LOS_GRACE_TICKS = 60;
    private static final int BOND_SCAN_RADIUS = 48;
    /** Mirrors AMBlueJayBridgeMixin.SPLIT_TICKS_NATURAL — kept in sync manually, no shared owner. */
    private static final int JAY_SPLIT_TICKS_NATURAL = 300;

    @Unique private float buildingbridges$prevHealth = -1F;
    @Unique private int buildingbridges$prevHurtByMobStamp = -1;
    @Unique private int buildingbridges$loseSightTicks = 0;
    @Unique private UUID buildingbridges$recentFeederUUID;
    @Unique private int buildingbridges$recentFeederTicks = 0;

    protected AMRaccoonBridgeMixin(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

    // ================================================================
    //  Interaction — glow-berry pacify + trust grant
    // ================================================================

    // method = "m_6071_"/"m_8119_" (mobInteract/tick's real SRG names) — AM's own compiled
    // EntityRaccoon override ships under these SRG names even in the "deobfuscated" dev jar
    // (confirmed via javap against run/mods_raw/alexsmobs-*.jar), so the literal readable names
    // fail to bind at runtime. onGetItem is AM-original (never a vanilla override) and keeps its
    // real, readable name. See NaturalistAlligatorNestTargetVetoMixin's javadoc.
    @Inject(method = {"mobInteract", "m_6071_"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void buildingbridges$handleInteract(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        ItemStack item = player.getItemInHand(hand);
        EntityRaccoon self = (EntityRaccoon) (Object) this;

        // Any glow-berry feed grants a temporary trust window, independent of AM's own
        // bondWithBlueJays pairing check below — side effect only, cir untouched here.
        if (!this.level().isClientSide() && item.is(AMTagRegistry.RACCOON_TEAMING_FOODS)) {
            this.buildingbridges$grantTrust(player);
        }

        // Force-feed pacify — glow berries drop a live (team-defense) target. Must run before
        // AM's own teaming-food branch, which doesn't touch the target at all and would leave
        // the raccoon hostile even after "successfully" being fed.
        if (self.getTarget() != null && self.getTarget().isAlive() && item.is(AMTagRegistry.RACCOON_TEAMING_FOODS)) {
            if (this.level().isClientSide()) {
                cir.setReturnValue(InteractionResult.SUCCESS);
                return;
            }
            self.setTarget(null);
            this.usePlayerItem(player, hand, item);
            cir.setReturnValue(InteractionResult.SUCCESS);
        }
    }

    /** Ground-dropped glow berries also grant trust, mirroring the mobInteract feed above. */
    @Inject(method = "onGetItem", at = @At("TAIL"), remap = false)
    private void buildingbridges$onGetItemTrust(ItemEntity e, CallbackInfo ci) {
        if (this.level().isClientSide()) {
            return;
        }
        Entity thrower = e.getOwner();
        if (thrower instanceof Player player && e.getItem().is(AMTagRegistry.RACCOON_TEAMING_FOODS)) {
            this.buildingbridges$grantTrust(player);
        }
    }

    // ================================================================
    //  Team tick — mutual defense trigger, natural-damage split notify, target leash
    // ================================================================

    @Inject(method = {"tick", "m_8119_"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$teamTick(CallbackInfo ci) {
        if (this.level().isClientSide()) {
            return;
        }
        EntityRaccoon self = (EntityRaccoon) (Object) this;

        if (buildingbridges$recentFeederTicks > 0) {
            buildingbridges$recentFeederTicks--;
            if (buildingbridges$recentFeederTicks == 0) {
                buildingbridges$recentFeederUUID = null;
            }
        }

        // Hurt-event detection — see AMBlueJayBridgeMixin's team-tick for why the stamp check
        // distinguishes an entity attacker from natural (fall/fire/drowning/etc.) damage.
        float health = self.getHealth();
        if (buildingbridges$prevHealth < 0F) {
            buildingbridges$prevHealth = health;
        }
        if (health < buildingbridges$prevHealth) {
            LivingEntity attacker = self.getLastHurtByMob();
            int stamp = self.getLastHurtByMobTimestamp();
            boolean freshAttack = attacker != null && stamp != buildingbridges$prevHurtByMobStamp;
            if (freshAttack) {
                buildingbridges$handleAttacked(self, attacker);
            } else {
                EntityBlueJay jay = buildingbridges$findBondedJay(self);
                if (jay instanceof IAMBlueJayBridge bridge) {
                    bridge.buildingbridges$startSplit(JAY_SPLIT_TICKS_NATURAL);
                }
            }
            buildingbridges$prevHurtByMobStamp = stamp;
        }
        buildingbridges$prevHealth = health;

        // Target leash — forget a target that's wandered too far or stayed out of sight too long.
        LivingEntity target = self.getTarget();
        if (target != null) {
            if (self.distanceToSqr(target) > LEASH_RANGE_SQ) {
                self.setTarget(null);
                buildingbridges$loseSightTicks = 0;
            } else if (!self.getSensing().hasLineOfSight(target)) {
                if (++buildingbridges$loseSightTicks > LOS_GRACE_TICKS) {
                    self.setTarget(null);
                    buildingbridges$loseSightTicks = 0;
                }
            } else {
                buildingbridges$loseSightTicks = 0;
            }
        } else {
            buildingbridges$loseSightTicks = 0;
        }
    }

    @Unique
    private void buildingbridges$handleAttacked(EntityRaccoon self, LivingEntity attacker) {
        if (attacker instanceof Player p && this.buildingbridges$isTrustedPlayer(p)) {
            // Correct AM's own native self-defense goal, which doesn't know about trust.
            if (self.getTarget() == attacker) {
                self.setTarget(null);
            }
            return;
        }
        EntityBlueJay jay = buildingbridges$findBondedJay(self);
        if (jay instanceof IAMBlueJayBridge bridge) {
            bridge.buildingbridges$onAllyDamagedByAttacker(attacker);
        }
    }

    @Nullable
    @Unique
    private static EntityBlueJay buildingbridges$findBondedJay(EntityRaccoon raccoon) {
        AABB box = raccoon.getBoundingBox().inflate(BOND_SCAN_RADIUS);
        for (EntityBlueJay jay : raccoon.level().getEntitiesOfClass(EntityBlueJay.class, box)) {
            UUID bond = jay.getRaccoonUUID();
            if (bond != null && bond.equals(raccoon.getUUID())) {
                return jay;
            }
        }
        return null;
    }

    // ================================================================
    //  IAMRaccoonBridge
    // ================================================================

    @Override
    public boolean buildingbridges$isTrustedPlayer(Player player) {
        UUID owner = this.getOwnerUUID();
        if (owner != null && owner.equals(player.getUUID())) {
            return true;
        }
        return buildingbridges$recentFeederTicks > 0 && player.getUUID().equals(buildingbridges$recentFeederUUID);
    }

    @Override
    public void buildingbridges$grantTrust(Player player) {
        buildingbridges$recentFeederUUID = player.getUUID();
        buildingbridges$recentFeederTicks = TRUST_WINDOW_TICKS;
    }

    @Override
    public void buildingbridges$onAllyDamagedByAttacker(LivingEntity attacker) {
        if (attacker instanceof Player p && this.buildingbridges$isTrustedPlayer(p)) {
            return;
        }
        EntityRaccoon self = (EntityRaccoon) (Object) this;
        if ((self.getTarget() == null || !self.getTarget().isAlive()) && this.canAttack(attacker)) {
            self.setTarget(attacker);
        }
    }
}
