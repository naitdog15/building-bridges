package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.github.alexthe666.alexsmobs.entity.EntityCatfish;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCatfishHuntMeleeGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.ICatfishHuntBridge;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tier 2 behaviour graft for AM's {@code EntityCatfish} (canonical over Naturalist's own
 * Catfish — see {@code data/buildingbridges/collision/catfish.json}).
 *
 * <p>Naturalist's Catfish had exactly one real gameplay feature AM's lacked: a genuine
 * predator AI (see the deleted-in-comparison {@code Catfish.registerGoals} — a
 * {@code NearestAttackableTargetGoal<WaterAnimal>} + a cooldown-gated {@code MeleeAttackGoal}).
 * This mixin grafts that same shape onto AM's entity, data-driven off the three synthetic
 * per-size ecosystem profiles ({@code catfish_small/medium/large.json}) via
 * {@link EntityCatfish#getCatfishSize()} instead of a single hardcoded prey tag — the
 * "future consuming goal" those files' own doc blocks said didn't exist yet.
 *
 * <p>Two goals added, both server-only (targeting is never meaningful client-side):
 * <ul>
 *   <li><b>Hunt</b> — {@code targetSelector} priority 1 (AM's own {@code registerGoals} never
 *       touches targetSelector, so no conflict) + {@link AMCatfishHuntMeleeGoal} at
 *       {@code goalSelector} priority 3 (shares AM's native {@code TargetFoodGoal} slot —
 *       both carry the MOVE flag, so only one runs a given tick; that's the intended
 *       either/or between "bite a smaller fish" and "swallow/scavenge", not a bug).
 *       Reads {@code water_prey} from this catfish's own size-keyed profile.</li>
 *   <li><b>Fear</b> — {@code goalSelector} priority 2 (alongside AM's native {@code PanicGoal}),
 *       a vanilla {@link AvoidEntityGoal} filtered against the size-keyed profile's
 *       {@code fears} set. This is the first real consumer of {@link EcosystemSpec#isFear} —
 *       every other ecosystem JSON's {@code fears} array has been reserved/undocumented data
 *       until now.</li>
 * </ul>
 *
 * <p>Hunt cooldown ({@code bb$huntCooldown}) is server-only, never synced — it only gates
 * goal selection, no client-visible state depends on it.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCatfish", remap = false)
public abstract class AMCatfishBridgeMixin extends WaterAnimal implements ICatfishHuntBridge {

    @Unique private int bb$huntCooldown = 0;

    protected AMCatfishBridgeMixin(EntityType<? extends WaterAnimal> type, Level level) {
        super(type, level);
    }

    // method = "m_8099_"/"m_8119_" (registerGoals/tick's real SRG names) — AM's own compiled
    // EntityCatfish override ships under these SRG names even in the "deobfuscated" dev jar
    // (confirmed via javap against run/mods_raw/alexsmobs-*.jar), so the literal readable names
    // fail to bind at runtime. See NaturalistAlligatorNestTargetVetoMixin's javadoc.
    @Inject(method = {"registerGoals", "m_8099_"}, remap = false, at = @At("TAIL"))
    private void bb$addHuntAndFearGoals(CallbackInfo ci) {
        EntityCatfish self = (EntityCatfish) (Object) this;

        this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(self, LivingEntity.class, 10, true, false,
            target -> {
                if (target == self) return false;
                if (EcosystemTameGuard.isProtectedPet(target)) return false;
                EcosystemSpec spec = EcosystemLoader.get(bb$sizeKey(self));
                if (spec == null || spec.hasNoWaterPrey()) return false;
                if (spec.isNeutral(target.getType())) return false;
                return spec.isWaterPrey(target.getType());
            }));
        this.goalSelector.addGoal(3, new AMCatfishHuntMeleeGoal(self, 1.0D));

        this.goalSelector.addGoal(2, new AvoidEntityGoal<>(self, LivingEntity.class, 10.0F, 1.1D, 1.4D,
            target -> {
                EcosystemSpec spec = EcosystemLoader.get(bb$sizeKey(self));
                return spec != null && spec.isFear(target.getType());
            }));
    }

    @Inject(method = {"tick", "m_8119_"}, remap = false, at = @At("TAIL"))
    private void bb$tickHuntCooldown(CallbackInfo ci) {
        if (this.level().isClientSide()) return;
        if (bb$huntCooldown > 0) {
            bb$huntCooldown--;
        }
    }

    /** Builds the synthetic per-size ecosystem key — see catfish_small.json's doc block. */
    @Unique
    private static ResourceLocation bb$sizeKey(EntityCatfish catfish) {
        int size = catfish.getCatfishSize();
        String suffix = size >= 2 ? "large" : size == 1 ? "medium" : "small";
        return new ResourceLocation("alexsmobs", "catfish_" + suffix);
    }

    @Override
    public int buildingbridges$getHuntCooldown() {
        return bb$huntCooldown;
    }

    @Override
    public void buildingbridges$setHuntCooldown(int ticks) {
        bb$huntCooldown = ticks;
    }
}
