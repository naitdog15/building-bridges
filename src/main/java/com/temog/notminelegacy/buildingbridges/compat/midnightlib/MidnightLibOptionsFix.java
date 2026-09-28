package com.temog.notminelegacy.buildingbridges.compat.midnightlib;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * MidnightLib 1.4.2's own bundled {@code eu.midnightdust.core.mixin.MixinOptionsScreen} crashes
 * {@code OptionsScreen} with {@code NoSuchFieldError: f_96543_} in this project's mappings=official
 * dev environment — a hardcoded SRG id with no refmap loaded. Checked a newer release
 * (1.9.2+1.20.1-forge) too: same class of bug, just on the {@code @Inject} target itself instead of
 * a {@code @Shadow} field, so it is not something a version bump fixes.
 *
 * <p>Naturalist bundles midnightlib as a JarInJar dependency and its own {@code NaturalistConfig}
 * directly extends midnightlib's {@code MidnightConfig}, so midnightlib is effectively unavoidable
 * whenever Naturalist is present — it cannot simply be excluded or replaced with an empty stub
 * (confirmed: a classless stub throws {@code NoClassDefFoundError} constructing Naturalist's own mod
 * class, which aborts FML's CONSTRUCT lifecycle and cascades into breaking unrelated mods' event
 * dispatch too).
 *
 * <p>The crashing code is gated behind {@code MidnightLibConfig.config_screen_list} (a
 * {@code ConfigButton} enum: {@code TRUE}/{@code FALSE}/{@code MODMENU}) — decompiled bytecode of
 * {@code midnightlib$init} confirms setting it to {@code FALSE} returns immediately before the
 * crashing field access ever runs, skipping only the "add a config button to OptionsScreen"
 * feature and nothing else midnightlib or Naturalist do.
 */
public final class MidnightLibOptionsFix {
    private static final Logger LOGGER = LogManager.getLogger();

    private MidnightLibOptionsFix() {
    }

    /**
     * Call from {@code FMLClientSetupEvent}, not mod construction — midnightlib loads and applies
     * its own saved config during its own construct phase, so anything set earlier would just be
     * overwritten by whatever it reads from disk.
     */
    public static void apply() {
        try {
            Class<?> buttonEnum = Class.forName("eu.midnightdust.core.config.MidnightLibConfig$ConfigButton");
            @SuppressWarnings({"unchecked", "rawtypes"})
            Enum<?> off = Enum.valueOf((Class<Enum>) buttonEnum, "FALSE");

            Class<?> configClass = Class.forName("eu.midnightdust.core.config.MidnightLibConfig");
            Field field = configClass.getField("config_screen_list");
            field.set(null, off);

            try {
                Class<?> midnightConfig = Class.forName("eu.midnightdust.lib.config.MidnightConfig");
                Method write = midnightConfig.getMethod("write", String.class);
                write.invoke(null, "midnightlib");
            } catch (ReflectiveOperationException persistFailure) {
                // In-memory override above already prevents the crash; failing to persist it back
                // to disk just means the next launch re-applies it here again, which is fine.
                LOGGER.debug("[BuildingBridges] MidnightLib config_screen_list set in memory but persisting to disk failed: {}", persistFailure.toString());
            }

            LOGGER.info("[BuildingBridges] Disabled MidnightLib's OptionsScreen config button — its bundled mixin crashes with NoSuchFieldError in this mappings environment");
        } catch (ReflectiveOperationException | ClassCastException e) {
            LOGGER.debug("[BuildingBridges] MidnightLib OptionsScreen fix not applicable (internals differ from the checked 1.4.2 build): {}", e.toString());
        }
    }
}
