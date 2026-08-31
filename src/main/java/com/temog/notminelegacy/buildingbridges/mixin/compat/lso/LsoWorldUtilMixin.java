package com.temog.notminelegacy.buildingbridges.mixin.compat.lso;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.temog.notminelegacy.buildingbridges.compat.lso.scan.LsoUndergroundEffectCache;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import sfiomn.legendarysurvivaloverhaul.util.WorldUtil;

/**
 * Correctness fix for LSO's underground-effect memo. {@code WorldUtil} keeps the result of
 * {@code getUndergroundEffectAtPos} in a single {@code static Pair<BlockPos, Float>} field
 * ({@code WorldUtil.java:28}) that is neither thread-confined nor dimension-keyed:
 *
 * <ul>
 *   <li>in single player the client render thread and the server thread are both inside this
 *       method, and the key check and the value read are separate statements against a shared
 *       field — so a caller can be handed a depth computed for another thread's position;</li>
 *   <li>the key is a bare {@link BlockPos}, so identical coordinates in two dimensions collide and
 *       return each other's value.</li>
 * </ul>
 *
 * <p>The whole method is handed to {@link LsoUndergroundEffectCache} rather than being patched in
 * place, matching {@code LsoBlockModifierMixin}, so the replacement stays readable Java. Its
 * <b>sampling arithmetic</b> is upstream's verbatim and is still a line-by-line diff against both
 * the unpatched jar and the Legendary Survival Lite fork. Its <b>memo</b> deliberately is not: the
 * fork's {@code Pair}/{@code ThreadLocal} version allocates on every call, and this one is
 * allocation-free. See that class's javadoc before "restoring parity".
 *
 * <p>Its one caller is {@code ModifierBase#applyUndergroundEffect}
 * ({@code ModifierBase.java:100}), which every temperature modifier with an underground variant
 * funnels through, so a wrong answer here is silently wrong temperature everywhere.
 *
 * <p>{@code remap = false} — LSO's own methods keep their source names in the shipped jar.
 * {@code getUndergroundEffectAtPos} is a static method declared on {@link WorldUtil} itself, so
 * the inherited-target restriction does not apply.
 *
 * <p>Gated in {@code BuildingBridgesMixinPlugin} on LSO 2.4.6. <b>Not</b> config-gated: a thread
 * race and a cross-dimension collision have no "preserve LSO's behaviour" reading worth keeping,
 * so this joins {@code LsoSereneSeasonsMixin} and {@code LsoTemperatureBlockListenerMixin} as an
 * always-on correctness patch.
 */
@Mixin(value = WorldUtil.class, remap = false)
public abstract class LsoWorldUtilMixin {

    @Inject(
            method = "getUndergroundEffectAtPos(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)F",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 1)
    private static void buildingbridges$replaceUndergroundEffect(Level level, BlockPos pos, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(LsoUndergroundEffectCache.getUndergroundEffectAtPos(level, pos));
    }
}
