package com.temog.notminelegacy.buildingbridges.client;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.client.layer.ElephantMudOverlayLayer;
import com.temog.notminelegacy.buildingbridges.client.layer.VariantChestOverlayLayer;
import com.temog.notminelegacy.buildingbridges.client.model.JarredNaturalistFireflyModel;
import com.temog.notminelegacy.buildingbridges.client.particle.BlightSwirlParticle;
import com.temog.notminelegacy.buildingbridges.client.particle.GeneratedSwirlParticle;
import com.temog.notminelegacy.buildingbridges.client.particle.ImmobilizedSwirlParticle;
import com.temog.notminelegacy.buildingbridges.client.particle.SkyStoneMeteorParticle;
import com.temog.notminelegacy.buildingbridges.compat.aether.BetterAerbunnyModel;
import com.temog.notminelegacy.buildingbridges.compat.chestvariants.ChestVariantBridge;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesParticles;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BuildingBridgesClientEvents {
    public static final ModelLayerLocation JARRED_NATURALIST_FIREFLY =
            new ModelLayerLocation(new ResourceLocation(BuildingBridges.MODID, "jarred_naturalist_firefly"), "main");

    public static final ModelLayerLocation BETTER_AERBUNNY =
            new ModelLayerLocation(new ResourceLocation(BuildingBridges.MODID, "better_aerbunny"), "main");

    private BuildingBridgesClientEvents() {}

    /**
     * Particle providers for the "Particle Effects" compat bridge (see
     * {@link com.temog.notminelegacy.buildingbridges.compat.particleeffects.ParticleEffectsBridge}).
     *
     * <p>{@code blight_swirl_enhanced} is a texture-variant carrier only — the server never sends
     * that type ({@code BlightParticleEvents} always sends {@code BLIGHT_SWIRL}). Its
     * {@link net.minecraft.client.particle.SpriteSet} is captured into
     * {@link BlightSwirlParticle}'s static holder so the BASE type's provider can borrow it when
     * the enhancement is active. It still returns a real provider (rather than null) so the
     * registration behaves exactly like every other entry here, even though nothing ever calls
     * {@code createParticle} on it in practice. Mirrors
     * {@code RemnantStarsClientModEvents.onRegisterParticleProviders}' handling of
     * {@code blight_burst_enhanced}.
     *
     * <p>The {@code IMMOBILIZED}/{@code IMMOBILIZED_ENHANCED} pair follows the exact same shape
     * for {@code mixedblessings:immobilized} — see {@link ImmobilizedSwirlParticle}.
     */
    @SubscribeEvent
    public static void onRegisterParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(BuildingBridgesParticles.BLIGHT_SWIRL.get(), BlightSwirlParticle.Provider::new);
        event.registerSpriteSet(BuildingBridgesParticles.BLIGHT_SWIRL_ENHANCED.get(), sprites -> {
            BlightSwirlParticle.setEnhancedSprites(sprites);
            return new BlightSwirlParticle.Provider(sprites);
        });
        event.registerSpriteSet(BuildingBridgesParticles.IMMOBILIZED.get(), ImmobilizedSwirlParticle.Provider::new);
        event.registerSpriteSet(BuildingBridgesParticles.IMMOBILIZED_ENHANCED.get(), sprites -> {
            ImmobilizedSwirlParticle.setEnhancedSprites(sprites);
            return new ImmobilizedSwirlParticle.Provider(sprites);
        });
        event.registerSpriteSet(BuildingBridgesParticles.GENERATED_EFFECT_SWIRL.get(),
                sprites -> new GeneratedSwirlParticle.Provider());
        // Sky Stone (AE2) meteor look.
        event.registerSpriteSet(BuildingBridgesParticles.SKY_STONE_FLAME.get(),
                sprites -> new SkyStoneMeteorParticle.Provider(sprites, SkyStoneMeteorParticle.Kind.FLAME));
        event.registerSpriteSet(BuildingBridgesParticles.SKY_STONE_SMOKE.get(),
                sprites -> new SkyStoneMeteorParticle.Provider(sprites, SkyStoneMeteorParticle.Kind.SMOKE));
        event.registerSpriteSet(BuildingBridgesParticles.SKY_STONE_FLASH.get(),
                sprites -> new SkyStoneMeteorParticle.Provider(sprites, SkyStoneMeteorParticle.Kind.FLASH));
        event.registerSpriteSet(BuildingBridgesParticles.SKY_STONE_SPARK.get(),
                sprites -> new SkyStoneMeteorParticle.Provider(sprites, SkyStoneMeteorParticle.Kind.SPARK));
        event.registerSpriteSet(BuildingBridgesParticles.SKY_STONE_BURST.get(),
                sprites -> new SkyStoneMeteorParticle.Provider(sprites, SkyStoneMeteorParticle.Kind.BURST));
    }

    @SubscribeEvent
    public static void onRegisterLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(JARRED_NATURALIST_FIREFLY, JarredNaturalistFireflyModel::createBodyLayer);
        event.registerLayerDefinition(BETTER_AERBUNNY, BetterAerbunnyModel::createBodyLayer);
    }

    /**
     * Variant mounted-chest overlay layers. Vanilla donkey/mule renderers get one
     * whenever any chest-provider mod is present — variants reach donkeys through
     * Quark's fresh-equip handler AND OverdueOverhauls' own chest-swap QOL feature
     * (which works without Quark on an already-chested donkey by writing the same
     * NBT key format, independently of this mod). The capybara_uam capybara
     * renderer gets one when that mod is present. The layers themselves no-op
     * unless a synced variant key resolves through {@link ChestVariantBridge},
     * so an inactive chain costs nothing per frame.
     */
    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        boolean anyProvider = ModList.get().isLoaded(ChestVariantBridge.QUARK_MODID)
                || ModList.get().isLoaded(ChestVariantBridge.ASCENDED_QUARK_MODID)
                || ModList.get().isLoaded(ChestVariantBridge.TWILIGHT_FOREST_MODID);
        if (anyProvider) {
            addChestOverlayLayer(event.getEntityRenderer(EntityType.DONKEY), VariantChestOverlayLayer.Target.DONKEY_MULE);
            addChestOverlayLayer(event.getEntityRenderer(EntityType.MULE), VariantChestOverlayLayer.Target.DONKEY_MULE);
        }

        if (ModList.get().isLoaded(ChestVariantBridge.CAPYBARA_MODID)) {
            EntityType<?> capybaraType = ForgeRegistries.ENTITY_TYPES.getValue(
                    new ResourceLocation(ChestVariantBridge.CAPYBARA_MODID, "capybara"));
            if (capybaraType != null) {
                addChestOverlayLayer(event.getEntityRenderer(capybaraType), VariantChestOverlayLayer.Target.CAPYBARA);
            }
        }

        // Mud/dust wallow decal for AM's canonical elephant (grafted Naturalist behaviour +
        // young-defense/sleep — see AMElephantBridgeMixin). The closed-eye sleep look is a full
        // getTextureLocation() swap instead (see RenderElephantSleepTextureMixin), not a layer.
        // ElephantMudOverlayLayer.attach() owns every AM class reference, so nothing AM-typed
        // loads unless the mod is actually present.
        if (ModList.get().isLoaded("alexsmobs")) {
            EntityType<?> elephantType = ForgeRegistries.ENTITY_TYPES.getValue(
                    new ResourceLocation("alexsmobs", "elephant"));
            if (elephantType != null
                    && event.getEntityRenderer(elephantType) instanceof LivingEntityRenderer<?, ?> living) {
                ElephantMudOverlayLayer.attach(living);
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void addChestOverlayLayer(EntityRenderer<?> renderer,
                                             VariantChestOverlayLayer.Target target) {
        if (!(renderer instanceof LivingEntityRenderer living)) return;
        // 'layers' is AT'd public (see accesstransformer.cfg); addLayer() is protected.
        living.layers.add(new VariantChestOverlayLayer<>(living, target));
    }

}
