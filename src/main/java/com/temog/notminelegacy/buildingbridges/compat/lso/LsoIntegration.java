package com.temog.notminelegacy.buildingbridges.compat.lso;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.dunes.lso.DunesHeatwaveModifier;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.lso.IrradiumFurnaceModifier;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;
import org.slf4j.Logger;
import sfiomn.legendarysurvivaloverhaul.api.temperature.ModifierBase;
import sfiomn.legendarysurvivaloverhaul.registry.TemperatureModifierRegistry;

/**
 * Gated entry point for everything that needs a real, compile-time reference to a Legendary
 * Survival Overhaul (LSO) class — temperature modifier registration today, LSO-targeting
 * mixins' supporting code later (see {@code buildingbridges-lso-bridge.md}, workstreams B/C/D).
 *
 * <p><b>This is the ONLY class in {@code compat/lso/} allowed to import LSO types.</b> It is
 * safe to do so because this class is never classloaded unless {@code legendarysurvivaloverhaul}
 * is present on the classpath: every call site into this class ({@link #registerModifiers} from
 * {@code BuildingBridges}' constructor, {@link #init()} from its {@code onCommonSetup}) sits
 * behind a {@code ModList.get().isLoaded("legendarysurvivaloverhaul")} gate at the CALLER, not
 * inside this class. That is CLAUDE.md's inter-module dependency preference #2 ("gate +
 * classload isolation") — a plain cross-jar import is only safe when the importing class itself
 * can never load without the other side present, and isolating the import into its own
 * dedicated compat class (this one) behind an external gate is exactly how that's achieved here.
 * A missing LSO jar simply means this class's bytecode is never resolved, so no
 * {@code NoClassDefFoundError} is possible.
 *
 * <p>Contrast with {@link LsoBridge}, which stays permanently import-free: it is the
 * always-loaded presence-detection entry point (touched regardless of whether LSO is installed),
 * so it can never rely on a gate protecting it — it has to be safe to classload unconditionally.
 * {@code LsoBridge} answers "is LSO here"; this class is only reached after the answer is yes.
 */
public final class LsoIntegration {

    private static final Logger LOGGER = LogUtils.getLogger();

    private LsoIntegration() {}

    private static boolean initialized;

    /**
     * BuildingBridges' own temperature modifiers, registered into LSO's own public Forge
     * registry ({@link TemperatureModifierRegistry#MODIFIERS_RESOURCE}) under this module's
     * namespace rather than LSO's. LSO's {@code TemperatureUtilInternal.getPlayerTargetTemperature}
     * iterates {@code TemperatureModifierRegistry.MODIFIERS_REGISTRY.get().getValues()} with no
     * hardcoded list, so any {@link ModifierBase} registered here is picked up automatically —
     * no mixin required to ADD behaviour this way (a mixin is only needed to neutralise or
     * harden one of LSO's OWN existing modifier entries, which is out of scope for this class).
     *
     * <p>Exposed as a {@code public static final} field (rather than kept private inside
     * {@link #registerModifiers}) so later agents can add {@code MODIFIERS.register(...)}
     * entries of their own without editing this file.
     */
    public static final DeferredRegister<ModifierBase> MODIFIERS =
            DeferredRegister.create(TemperatureModifierRegistry.MODIFIERS_RESOURCE, "buildingbridges");

    // -------------------------------------------------------------------------------------
    // Modifier entries go here (e.g. MODIFIERS.register("some_modifier", SomeModifier::new)).
    // None are registered yet — this is WS-A Foundation only; later workstreams (WS-B Serene
    // Seasons etc.) add entries above this comment.
    //
    // IMPORTANT: DeferredRegister entries must be added during MOD CONSTRUCTION (i.e. before
    // registerModifiers(IEventBus) below runs, which itself must be called from the module's
    // constructor) — NEVER from FMLCommonSetupEvent#enqueueWork. DeferredRegister.register(bus)
    // subscribes a RegisterEvent listener at the moment it's called; entries added to MODIFIERS
    // after that point are simply never picked up.
    // -------------------------------------------------------------------------------------

    /**
     * Subscribes {@link #MODIFIERS} to the mod event bus. Must be called during mod
     * construction (from {@code BuildingBridges}' constructor, behind the
     * {@code ModList.get().isLoaded("legendarysurvivaloverhaul")} gate), matching every other
     * {@link DeferredRegister} in this module (see {@code registry.BuildingBridgesParticles}).
     */
    public static void registerModifiers(IEventBus modEventBus) {
        // Double-sided rule: LSO (the caller's gate) AND The Dunes. Entries must be added BEFORE
        // MODIFIERS.register(bus) below. The supplier is lazy, so DunesHeatwaveModifier is only
        // classloaded at the registry event, and only when this line ran (thedunes present).
        if (ModList.get().isLoaded("thedunes")) {
            MODIFIERS.register("dunes_heatwave", DunesHeatwaveModifier::new);
        }
        // Double-sided rule: LSO AND Enlightend (Irradium Furnace). Same lazy-supplier reasoning as above.
        if (ModList.get().isLoaded("enlightened_end")) {
            MODIFIERS.register("irradium_furnace", IrradiumFurnaceModifier::new);
        }
        MODIFIERS.register(modEventBus);
        // Armour Temperature bridge: protection (LSO item-attribute registry) and target shift (LSO dynamic-modifier registry).
        com.temog.notminelegacy.buildingbridges.compat.lso.armour.impl.ArmourLsoWiring.register(modEventBus);
    }

    /**
     * Idempotent init hook, called from {@code FMLCommonSetupEvent#enqueueWork} immediately
     * after {@link LsoBridge#init()}, behind the same {@code ModList} gate at the call site.
     * Guard shape mirrors {@code ParticleEffectsBridge#init()}.
     */
    public static void init() {
        if (initialized) return;
        initialized = true;
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(new LsoFreezingBridge());
        com.temog.notminelegacy.buildingbridges.compat.lso.armour.impl.ArmourLsoWiring.init();
        if (ModList.get().isLoaded("createnuclear")) {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(new LsoNitrogenBridge());
        }

        LOGGER.debug("[BuildingBridges] LSO integration wired — temperature modifier registry ({}) hooked, no modifiers registered yet", TemperatureModifierRegistry.MODIFIERS_RESOURCE);
    }
}
