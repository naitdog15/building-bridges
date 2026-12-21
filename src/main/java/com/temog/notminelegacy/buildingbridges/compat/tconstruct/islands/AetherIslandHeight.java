package com.temog.notminelegacy.buildingbridges.compat.tconstruct.islands;

import com.temog.notminelegacy.buildingbridges.config.AetherSlimeIslandConfig;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Places Tinkers' sky slime islands in open sky when the Aether generates them.
 * Tinkers picks Y as min(lowest of four terrain heights + 60 + random(50), genDepth - 20); in the Aether that puts islands
 * inside the terrain and the dungeons. This replaces it with genDepth + min_offset..max_offset (config, default 2..7), where
 * genDepth is the terrain top: 128 in the plain Aether, 144 with Aether Redux's island noise.
 * Only chunk generators whose noise settings are listed in the config (default aether:skylands) are touched; everything else
 * keeps Tinkers' own result. The hook fails open (any error returns Tinkers' height) and a server-start probe reports the effect.
 */
public final class AetherIslandHeight {
    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges/AetherIslands");
    static final String TARGET = "slimeknights.tconstruct.world.worldgen.islands.IslandPlacement$1";

    private static final java.util.concurrent.atomic.AtomicBoolean WARNED = new java.util.concurrent.atomic.AtomicBoolean();

    private AetherIslandHeight() {}

    public static boolean modsPresent() {
        ModList l = ModList.get();
        return l.isLoaded("tconstruct") && l.isLoaded("aether");
    }

    /** Called by the mixin with Tinkers' own result; returns the Y to use. */
    public static int adjust(ChunkGenerator generator, RandomSource random, int original) {
        // Runs on worldgen worker threads: fail open, so a missing or unloaded config can never crash world generation.
        try {
            if (!AetherSlimeIslandConfig.SPEC.isLoaded() || !AetherSlimeIslandConfig.ENABLED.get() || !isAether(generator)) return original;
            int[] band = band(generator);
            return band[0] + (band[1] > band[0] ? random.nextInt(band[1] - band[0] + 1) : 0);
        } catch (RuntimeException e) {
            if (WARNED.compareAndSet(false, true)) LOGGER.warn("Aether slime island height hook failed once ({}); using Tinkers' own height. Further failures are not logged.", e.toString());
            return original;
        }
    }

    /** {min, max} base Y: configured offsets above the terrain top, which is the generator depth (128 plain Aether, 144 with Redux noise). */
    static int[] band(ChunkGenerator generator) {
        int top = generator.getGenDepth();
        int min = top + AetherSlimeIslandConfig.MIN_OFFSET.get();
        int max = Math.max(min, top + AetherSlimeIslandConfig.MAX_OFFSET.get());
        return new int[] {min, max};
    }

    static boolean isAether(ChunkGenerator generator) {
        if (!(generator instanceof NoiseBasedChunkGenerator noise)) return false;
        var key = noise.generatorSettings().unwrapKey();
        if (key.isEmpty()) return false;
        String id = key.get().location().toString();
        return AetherSlimeIslandConfig.NOISE_SETTINGS.get().contains(id);
    }


    /**
     * Proof of the effect itself, not just of the merge: calls Tinkers' real SKY getHeight with the Aether's own
     * generator (no chunks are generated; it only samples noise columns) and checks the result is inside the band.
     * Logs VERIFIED, an ERROR when the hook is on but the result is out of band, or NOT VERIFIED when it cannot be tested.
     */
    public static void onServerStarted(ServerStartedEvent event) {
        try {
            ServerLevel aether = event.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation("aether", "the_aether")));
            if (aether == null) { LOGGER.warn("Aether slime island probe: NOT VERIFIED (no aether:the_aether dimension on this server)."); return; }
            ChunkGenerator gen = aether.getChunkSource().getGenerator();
            if (!isAether(gen)) { LOGGER.warn("Aether slime island probe: NOT VERIFIED (the Aether's noise settings are not in aether_noise_settings, so the hook would not act)."); return; }
            Class<?> placement = Class.forName("slimeknights.tconstruct.world.worldgen.islands.IslandPlacement", true, AetherIslandHeight.class.getClassLoader());
            Object sky = placement.getField("SKY").get(null);
            java.lang.reflect.Method m = placement.getDeclaredMethod("getHeight", ChunkPos.class, ChunkGenerator.class, LevelHeightAccessor.class,
                    Rotation.class, net.minecraft.util.RandomSource.class, RandomState.class);
            m.setAccessible(true);
            int[] band = band(gen);
            int min = band[0], max = band[1];
            int bad = 0, buried = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int i = 0; i < 16; i++) {
                int y = (Integer) m.invoke(sky, new ChunkPos(i * 5 - 40, i * 3 - 20), gen, aether, Rotation.values()[i % 4],
                        net.minecraft.util.RandomSource.create(1000L + i), aether.getChunkSource().randomState());
                lo = Math.min(lo, y); hi = Math.max(hi, y);
                if (y < min || y > max) bad++;
                // terrain clearance: the island base must be above the real surface at the centre and the four corners it samples
                int cx = (i * 5 - 40) * 16 + 7, cz = (i * 3 - 20) * 16 + 7;
                int surface = 0;
                for (int[] d : new int[][] {{0, 0}, {5, 5}, {-5, 5}, {5, -5}, {-5, -5}}) {
                    surface = Math.max(surface, gen.getBaseHeight(cx + d[0], cz + d[1], net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, aether, aether.getChunkSource().randomState()));
                }
                if (y <= surface) buried++;
            }
            if (buried > 0 && AetherSlimeIslandConfig.ENABLED.get()) {
                LOGGER.error("Aether slime island probe FAILED: {} of 16 sample islands would start at or below the real terrain surface. Raise min_offset in the slime islands config.", buried);
            }
            if (!AetherSlimeIslandConfig.ENABLED.get()) {
                LOGGER.info("Aether slime island probe: hook is switched off in the config; Tinkers' own height is in use (sampled Y {}..{}).", lo, hi);
            } else if (bad == 0 && buried == 0) {
                LOGGER.info("Aether slime island probe: VERIFIED. 16 samples of Tinkers' real getHeight gave Y {}..{}, inside the band {}..{}, clear of the terrain surface ({} buried).", lo, hi, min, max, buried);
            } else if (bad > 0) {
                LOGGER.error("Aether slime island probe FAILED: {} of 16 samples of Tinkers' real getHeight were outside the band {}..{} (sampled Y {}..{}). The hook is not taking effect.", bad, min, max, lo, hi);
            }
        } catch (Throwable t) {
            LOGGER.warn("Aether slime island probe: NOT VERIFIED ({}).", t.toString());
        }
    }

    /** Registered on the mod bus only when both mods are present. Logs an ERROR if the mixin did not apply. */
    public static void onCommonSetup(FMLCommonSetupEvent event) {
        try {
            Class<?> target = Class.forName(TARGET, false, AetherIslandHeight.class.getClassLoader());
            if (IslandHeightHook.class.isAssignableFrom(target)) {
                LOGGER.info("Aether slime island height hook applied.");
            } else {
                LOGGER.error("Aether slime island height hook did NOT apply to {}: islands in the Aether will use Tinkers' own height (Y 60-108, inside terrain).", TARGET);
            }
        } catch (Throwable t) {
            LOGGER.error("Aether slime island height hook could not be checked ({}): islands in the Aether may use Tinkers' own height.", t.toString());
        }
    }
}
