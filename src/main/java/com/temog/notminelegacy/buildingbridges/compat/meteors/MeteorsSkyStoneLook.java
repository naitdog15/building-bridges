package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Registers the Sky Stone (AE2) meteor look with Oh No, More Meteors! (ONMM) through InterModComms. Only JDK and
 * Minecraft types cross the boundary (a Supplier of Map.Entry of String and CompoundTag), so BB needs no ONMM classes.
 *
 * <p>Method "register_variant_look", sent to "ohnomoremeteors". The entry key is the claim string
 * ("buildingbridges:ae2", the value BB writes under the ForgeData key "omm_variant"); the value describes the look:
 * three body textures, a glow colour, five particle types, a trail density, two distant sounds and a burns flag.
 * ONMM refuses a claim from a foreign namespace, any "ohnomoremeteors:" claim and duplicates.
 *
 * <p>The art and sound files (textures/entity/meteor/sky_stone_meteor_*.png, textures/particle/sky_stone_*,
 * sounds/distant/sky_stone) are owned by BB. Registered only when ONMM, AE2 and Oh My Meteors are all present
 * and the variant is switched on.
 */
public final class MeteorsSkyStoneLook {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsSkyStoneLook.class);

    public static final String ONMM_MODID = "ohnomoremeteors";
    public static final String IMC_METHOD = "register_variant_look";
    /** The claim string, identical to MeteorsAe2Marker.CLAIM_VALUE. */
    public static final String CLAIM = MeteorsAe2Marker.CLAIM_VALUE;
    /** The variant id the rites use. */
    public static final String VARIANT_ID = "sky_stone";

    /** Violet-cyan sky glow, 0xRRGGBB. */
    public static final int GLOW_RGB = 0x7A5CE0;

    /** Optional ONMM query used to confirm acceptance: public static boolean isRegistered(String). */
    private static final String ONMM_LOOKS_CLASS = "com.temog.notminelegacy.ohnomoremeteors.meteor.ForeignVariantLooks";

    /** True once the IMC message was enqueued. */
    private static volatile boolean sent;
    private static volatile Method registeredQuery;
    private static volatile boolean queryResolved;
    private static volatile boolean registryClassFound;

    private MeteorsSkyStoneLook() {}

    /** Hooks the enqueue listener. Call from the mod constructor when ONMM is loaded. */
    public static void register(IEventBus modBus) {
        modBus.addListener(MeteorsSkyStoneLook::onInterModEnqueue);
    }

    private static void onInterModEnqueue(InterModEnqueueEvent event) {
        try {
            ModList mods = ModList.get();
            if (mods == null || !mods.isLoaded(ONMM_MODID) || !MeteorsCompatModule.isActive()
                    || !MeteorsCompatConfig.ae2VariantEnabled()) {
                return;
            }
            Supplier<Map.Entry<String, CompoundTag>> payload = () -> Map.entry(CLAIM, buildLook());
            InterModComms.sendTo(ONMM_MODID, IMC_METHOD, payload);
            sent = true;
            LOGGER.info("[BuildingBridges] Sent the Sky Stone meteor look to Oh No, More Meteors! ({})", CLAIM);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("[BuildingBridges] Could not send the Sky Stone meteor look to Oh No, More Meteors!", e);
        }
    }

    /** The IMC payload value. Texture, particle and sound ids are plain resource location strings. */
    static CompoundTag buildLook() {
        CompoundTag look = new CompoundTag();

        CompoundTag textures = new CompoundTag();
        textures.putString("cold", "buildingbridges:textures/entity/meteor/sky_stone_meteor_cold.png");
        textures.putString("mid", "buildingbridges:textures/entity/meteor/sky_stone_meteor_mid.png");
        textures.putString("hot", "buildingbridges:textures/entity/meteor/sky_stone_meteor_hot.png");
        look.put("textures", textures);

        look.putInt("glow", GLOW_RGB);
        look.putFloat("glowWeight", 1.0F);
        look.putFloat("glowLift", 0.0F);

        CompoundTag particles = new CompoundTag();
        particles.putString("flame", "buildingbridges:sky_stone_flame");
        particles.putString("smoke", "buildingbridges:sky_stone_smoke");
        particles.putString("flash", "buildingbridges:sky_stone_flash");
        particles.putString("spark", "buildingbridges:sky_stone_spark");
        particles.putString("burst", "buildingbridges:sky_stone_burst");
        look.put("particles", particles);

        look.putFloat("trailDensity", 1.0F);

        CompoundTag distant = new CompoundTag();
        distant.putString("far", "buildingbridges:distant.sky_stone.far");
        distant.putString("very_far", "buildingbridges:distant.sky_stone.very_far");
        look.put("distant", distant);

        // The Sky Stone meteor does not show the burning overlay.
        look.putByte("burns", (byte) 0);
        return look;
    }

    /**
     * True when the foreign look integration is live: our look was sent AND ONMM has the foreign look registry
     * (class ForeignVariantLooks). An older ONMM silently drops the IMC message, so without that class the answer is
     * false and BB's accent trail stays on. When the class exists and exposes isRegistered(String), it must answer
     * yes; when the class exists without that method, the sent flag alone decides. While live, ONMM draws the
     * trail, glow and sound, so BB's own accent trail stays off.
     */
    public static boolean foreignLive() {
        if (!sent) {
            return false;
        }
        if (!registryPresent()) {
            return false;
        }
        Method m = query();
        if (m == null) {
            return true;
        }
        try {
            return Boolean.TRUE.equals(m.invoke(null, CLAIM));
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean registryPresent() {
        resolveRegistry();
        return registryClassFound;
    }

    private static Method query() {
        resolveRegistry();
        return registeredQuery;
    }

    private static synchronized void resolveRegistry() {
        if (!queryResolved) {
            queryResolved = true;
            try {
                Class<?> c = Class.forName(ONMM_LOOKS_CLASS, false, MeteorsSkyStoneLook.class.getClassLoader());
                registryClassFound = true;
                Method m = c.getMethod("isRegistered", String.class);
                if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class) {
                    registeredQuery = m;
                }
            } catch (Throwable ignored) {
                // The class is missing (old ONMM), or only the method is: handled by registryClassFound.
            }
        }
    }
}
