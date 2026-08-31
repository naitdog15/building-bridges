package com.temog.notminelegacy.buildingbridges.compat.particleeffects;

import com.mojang.logging.LogUtils;
import net.minecraft.core.particles.ParticleOptions;
import org.slf4j.Logger;

import java.lang.reflect.Method;

/**
 * Reflective, zero-compile-time-dependency handle onto the Particle Effects mod's
 * {@code net.lopymine.pe.capture.ParticleCaptures} thread-local "the particle about to be spawned
 * is an effect swirl, please swap its texture" marker.
 *
 * <h2>Why this exists</h2>
 * Particle Effects only re-textures a particle if its own
 * {@code ParticleEffectsManager.swapParticle(...)} sees that marker set to the exact
 * {@link ParticleOptions} instance being spawned:
 * <pre>
 *     if (ParticleCaptures.getParticle() != original) {
 *         return markDebugData(11, originalCall);   // -&gt; plain vanilla swirl
 *     }
 * </pre>
 * The marker is set in exactly four places on their side, one of which is their
 * {@code LivingEntityMixin}'s {@code @WrapOperation} around the single
 * {@code Level.addParticle} call inside {@code LivingEntity#tickEffects}. Any status-effect
 * swirl spawned from anywhere else — including from a merged mixin handler method of ours —
 * is invisible to their pipeline and silently falls back to vanilla's tinted swirl.
 *
 * <p>So when {@code ParticleEffectsMultiEffectParticleMixin} takes over that spawn and emits one
 * swirl per active effect, it has to raise the same marker around each of its own
 * {@code addParticle} calls. Doing so lets Particle Effects' <em>own</em> colour-&gt;particle
 * registry decide the texture for every one of them, which means we never need to know their
 * particle ids, their {@code PEStatusEffect} duck interface, or their per-type colour field —
 * and effects they have no texture for (any non-{@code minecraft} namespace effect, e.g. our own
 * {@code remnantstars:blight}) automatically fall through to their vanilla-swirl branch, which is
 * exactly the fallback we want.
 *
 * <h2>Decoupling</h2>
 * Nothing here is imported from {@code particle_effects}; the class and method are resolved by
 * name at first use, in the same spirit as
 * {@link com.temog.notminelegacy.buildingbridges.compat.MixedBlessingsEffectBridge}'s
 * registry-name lookup of MixedBlessings' effect. Two properties make the reflective target
 * unusually safe:
 * <ul>
 *   <li>{@code ParticleCaptures#setParticle} is a mod-owned method name, so it is never SRG
 *       remapped — the same string is correct in dev and in a reobfuscated production jar.</li>
 *   <li>{@link ParticleOptions} is a vanilla <em>class</em>; class names are already official in
 *       1.20.1, so the parameter type resolves identically in both environments.</li>
 * </ul>
 * If resolution fails for any reason (mod absent, renamed internals in a future Particle Effects
 * release), {@link #isSwapAvailable()} returns {@code false} permanently and the calling mixin
 * bails out <em>without</em> cancelling vanilla, leaving today's behaviour completely untouched.
 */
public final class ParticleEffectsSwapBridge {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Particle Effects' internal capture holder. Mod-owned name — not mapping sensitive. */
    private static final String CAPTURES_CLASS = "net.lopymine.pe.capture.ParticleCaptures";
    private static final String SET_PARTICLE_METHOD = "setParticle";

    private static boolean resolved;
    private static Method setParticle;

    private ParticleEffectsSwapBridge() {}

    /**
     * True once the Particle Effects capture hook has been located. Resolution is attempted at
     * most once per game session; every later call is a single boolean read, which matters
     * because the caller runs inside {@code LivingEntity#tickEffects}.
     *
     * <p>Deliberately does <em>not</em> re-check {@link net.minecraftforge.fml.ModList} — the
     * owning mixin is already gated off entirely by {@code BuildingBridgesMixinPlugin} when
     * {@code particle_effects} is absent, so a {@link ClassNotFoundException} here can only mean
     * "present but restructured", which is handled the same way as "absent".
     */
    public static boolean isSwapAvailable() {
        if (!resolved) {
            resolve();
        }
        return setParticle != null;
    }

    private static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            Class<?> captures = Class.forName(CAPTURES_CLASS, false,
                    ParticleEffectsSwapBridge.class.getClassLoader());
            Method method = captures.getMethod(SET_PARTICLE_METHOD, ParticleOptions.class);
            method.setAccessible(true);
            setParticle = method;
            LOGGER.info("[BuildingBridges] Particle Effects multi-effect patch armed — {}#{} resolved.",
                    CAPTURES_CLASS, SET_PARTICLE_METHOD);
        } catch (Throwable t) {
            setParticle = null;
            LOGGER.warn("[BuildingBridges] Particle Effects is loaded but {}#{} could not be resolved ({}); "
                            + "leaving its multi-effect particle behaviour untouched.",
                    CAPTURES_CLASS, SET_PARTICLE_METHOD, t.toString());
        }
    }

    /**
     * Marks {@code options} as the swirl currently being spawned, so Particle Effects swaps its
     * texture. MUST be paired with {@link #endSwap()} in a {@code finally} block — the marker is a
     * {@link ThreadLocal} on their side and leaving it set would make an unrelated later particle
     * of the same type get swapped.
     */
    public static void beginSwap(ParticleOptions options) {
        invoke(options);
    }

    /** Clears the marker raised by {@link #beginSwap(ParticleOptions)}. */
    public static void endSwap() {
        invoke(null);
    }

    private static void invoke(ParticleOptions options) {
        Method method = setParticle;
        if (method == null) {
            return;
        }
        try {
            method.invoke(null, options);
        } catch (Throwable t) {
            // Disable permanently rather than throw once per particle per tick.
            setParticle = null;
            LOGGER.warn("[BuildingBridges] Particle Effects capture hook failed; disabling the multi-effect patch.", t);
        }
    }
}
