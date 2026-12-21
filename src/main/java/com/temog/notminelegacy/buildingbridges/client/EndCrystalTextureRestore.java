package com.temog.notminelegacy.buildingbridges.client;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.EndDragonFightConfig;
import com.temog.notminelegacy.buildingbridges.mixin.endbridge.endergetic.EndCrystalRendererAccessor;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EndCrystalRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Endergetic repaints every end crystal. The crystal texture follows the effective arena each time a
 * world is joined: vanilla for a vanilla arena, Endergetic's own for a kept Endergetic arena.
 */
@Mod.EventBusSubscriber(modid = "buildingbridges", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class EndCrystalTextureRestore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static RenderType endergeticType;

    private EndCrystalTextureRestore() {}

    @SubscribeEvent
    public static void onLoadComplete(FMLLoadCompleteEvent event) {
        if (!ModList.get().isLoaded("endergetic")) {
            return;
        }
        event.enqueueWork(() -> {
            try {
                for (Field field : EndCrystalRenderer.class.getDeclaredFields()) {
                    if (field.getType() == RenderType.class && Modifier.isStatic(field.getModifiers())) {
                        field.setAccessible(true);
                        endergeticType = (RenderType) field.get(null);
                        break;
                    }
                }
            } catch (Throwable t) {
                LOGGER.warn("End crystal texture restore: could not read the current render type", t);
            }
        });
    }

    @Mod.EventBusSubscriber(modid = "buildingbridges", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class WorldJoin {
        private WorldJoin() {}

        @SubscribeEvent
        public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
            if (!ModList.get().isLoaded("endergetic")) {
                return;
            }
            // The arena look is a server-side COMMON setting: on a remote server use the mirrored value,
            // otherwise (title screen, singleplayer, LAN host) the effective local value.
            Object arena = com.temog.notminelegacy.buildingbridges.configui.BridgeFlags.mirrored(
                    new com.temog.notminelegacy.buildingbridges.configui.model.KeyRef(
                            com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore.idFor(EndDragonFightConfig.FILE),
                            java.util.List.of("dragon_fight", "arena")),
                    () -> EndDragonFightConfig.vanillaArena() ? "VANILLA" : "ENDERGETIC",
                    "ENDERGETIC");
            RenderType type = "VANILLA".equals(String.valueOf(arena))
                    ? RenderType.entityCutoutNoCull(new ResourceLocation("textures/entity/end_crystal/end_crystal.png"))
                    : endergeticType;
            if (type == null) {
                return;
            }
            try {
                EndCrystalRendererAccessor.buildingbridges$setRenderType(type);
            } catch (Throwable t) {
                LOGGER.warn("End crystal texture restore skipped: accessor mixin not applied", t);
            }
        }
    }
}
