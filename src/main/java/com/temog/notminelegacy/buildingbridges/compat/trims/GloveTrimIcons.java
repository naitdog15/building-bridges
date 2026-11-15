package com.temog.notminelegacy.buildingbridges.compat.trims;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.geometry.UnbakedGeometryHelper;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Trim item icons for Aether-style gloves (Aether, Umbral Skies, Deep Aether, anything extending Aether's
 * {@code GlovesItem}). Their item models pick the trim layer through vanilla {@code trim_type} overrides, so modded
 * materials take the colour of whichever vanilla material shares their {@code item_model_index} (knightmetal shows
 * quartz, electrum gold) and starstone (0.05) shows none. This wraps each glove's inventory model: a trimmed stack
 * gets the untrimmed base plus an overlay of {@code aether:trims/items/gloves_trim_<palette>} from the blocks atlas
 * (the sprites BB's palette merge already builds for every material), the same way Overdue Overhauls draws armour
 * icons. Untrimmed stacks and stacks whose sprite is missing keep the original model and overrides.
 *
 * <p>Client only, gated on {@code aether} and {@link TrimBridgeConfig#GLOVE_ICONS}. No Aether class is linked: the
 * glove class is found with {@code Class.forName} after the ModList check, and {@code getMaterial()} is called
 * reflectively. Idempotent: models that are already a trim wrapper (this class, OO's {@code TrimmedArmorBakedModel},
 * NML's {@code TrimOverlayModel}) are left alone. Today OO only wraps {@code ArmorItem}s, which gloves are not.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GloveTrimIcons {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String GLOVES_CLASS = "com.aetherteam.aether.item.accessories.gloves.GlovesItem";
    private static final String WORN_PREFIX = "trims/models/armor/";

    private GloveTrimIcons() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        if (!ModList.get().isLoaded("aether") || !TrimBridgeConfig.isEnabled(TrimBridgeConfig.GLOVE_ICONS)) {
            return;
        }
        Class<?> glovesClass;
        try {
            glovesClass = Class.forName(GLOVES_CLASS);
        } catch (ClassNotFoundException | LinkageError e) {
            LOGGER.warn("[BuildingBridges] Aether loaded but {} not found; glove trim icons skipped", GLOVES_CLASS);
            return;
        }
        Map<ResourceLocation, BakedModel> models = event.getModels();
        int wrapped = 0, skipped = 0;
        for (Item item : ForgeRegistries.ITEMS) {
            if (!glovesClass.isInstance(item)) {
                continue;
            }
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
            if (id == null) {
                continue;
            }
            ModelResourceLocation loc = new ModelResourceLocation(id, "inventory");
            BakedModel existing = models.get(loc);
            if (existing == null) {
                continue;
            }
            if (isTrimWrapper(existing)) {
                skipped++;
                continue;
            }
            models.put(loc, new Wrapper(existing, item));
            wrapped++;
        }
        LOGGER.info("[BuildingBridges] Glove trim icons: wrapped {} glove models ({} already wrapped by a trim icon reader)", wrapped, skipped);
    }

    private static boolean isTrimWrapper(BakedModel model) {
        if (model instanceof Wrapper) {
            return true;
        }
        String n = model.getClass().getName();
        return n.endsWith("TrimOverlayModel") || n.endsWith("TrimmedArmorBakedModel") || n.contains("TrimOverlayModel$")
                || n.contains("TrimmedArmorBakedModel$");
    }

    /** Palette the worn glove trim uses: suffix of {@code outerTexture(gloves.getMaterial())}, else the asset name. */
    static String palette(Item item, ArmorTrim trim) {
        String asset = trim.material().value().assetName();
        try {
            Method m = item.getClass().getMethod("getMaterial");
            Object o = m.invoke(item);
            if (o instanceof ArmorMaterial material) {
                String prefix = WORN_PREFIX + trim.pattern().value().assetId().getPath() + "_";
                String path = trim.outerTexture(material).getPath();
                if (path.startsWith(prefix) && path.length() > prefix.length()) {
                    return path.substring(prefix.length());
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // plain asset name
        }
        return asset;
    }

    private static final class Wrapper implements BakedModel {
        private final BakedModel base;
        private final Item item;
        private final ItemOverrides overrides = new Overrides();
        /** palette -> composite; Optional.empty() = no sprite for it. Per instance, so a reload starts clean. */
        private final Map<String, Optional<BakedModel>> cache = new ConcurrentHashMap<>();

        Wrapper(BakedModel base, Item item) {
            this.base = base;
            this.item = item;
        }

        @Nullable
        private BakedModel composite(String palette, String asset) {
            String key = palette + "|" + asset;
            Optional<BakedModel> c = cache.get(key);
            if (c != null) {
                return c.orElse(null);
            }
            TextureAtlas atlas;
            try {
                atlas = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
            } catch (RuntimeException e) {
                return null; // atlas not ready; not cached
            }
            TextureAtlasSprite sprite = null;
            ResourceLocation found = null;
            for (String p : palette.equals(asset) ? List.of(asset) : List.of(palette, asset)) {
                ResourceLocation rl = new ResourceLocation("aether", "trims/items/gloves_trim_" + p);
                TextureAtlasSprite s = atlas.getSprite(rl);
                if (s != null && !s.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
                    sprite = s;
                    found = rl;
                    break;
                }
            }
            BakedModel result = null;
            if (sprite != null) {
                final TextureAtlasSprite sp = sprite;
                List<BlockElement> elements = UnbakedGeometryHelper.createUnbakedItemElements(2, sp.contents());
                List<BakedQuad> raw = UnbakedGeometryHelper.bakeElements(elements, m -> sp, BlockModelRotation.X0_Y0, found);
                List<BakedQuad> quads = new ArrayList<>(raw.size());
                for (BakedQuad q : raw) {
                    // untinted: leather gloves tint their dye layers, never the trim
                    quads.add(new BakedQuad(q.getVertices(), -1, q.getDirection(), q.getSprite(), q.isShade()));
                }
                if (!quads.isEmpty()) {
                    result = new Composite(base, quads);
                }
            } else {
                LOGGER.info("[BuildingBridges] Glove trim icon sprite missing for {} palette {} (asset {})",
                        ForgeRegistries.ITEMS.getKey(item), palette, asset);
            }
            cache.put(key, Optional.ofNullable(result));
            return result;
        }

        private final class Overrides extends ItemOverrides {
            @Override
            @Nullable
            public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level,
                                      @Nullable LivingEntity entity, int seed) {
                if (level != null && stack.getTag() != null && stack.getTag().contains("Trim")) {
                    try {
                        Optional<ArmorTrim> trim = ArmorTrim.getTrim(level.registryAccess(), stack);
                        if (trim.isPresent()) {
                            BakedModel c = composite(palette(stack.getItem(), trim.get()),
                                    trim.get().material().value().assetName());
                            if (c != null) {
                                return c;
                            }
                        }
                    } catch (RuntimeException e) {
                        // fall back to the original overrides
                    }
                }
                BakedModel original = base.getOverrides().resolve(base, stack, level, entity, seed);
                return original != null ? original : base;
            }
        }

        @Override
        @SuppressWarnings("deprecation")
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
            return base.getQuads(state, side, random);
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
                                        ModelData data, @Nullable RenderType renderType) {
            return base.getQuads(state, side, random, data, renderType);
        }

        @Override public boolean useAmbientOcclusion() { return base.useAmbientOcclusion(); }
        @Override public boolean isGui3d() { return base.isGui3d(); }
        @Override public boolean usesBlockLight() { return base.usesBlockLight(); }
        @Override public boolean isCustomRenderer() { return base.isCustomRenderer(); }
        @Override @SuppressWarnings("deprecation") public TextureAtlasSprite getParticleIcon() { return base.getParticleIcon(); }
        @Override @SuppressWarnings("deprecation") public ItemTransforms getTransforms() { return base.getTransforms(); }
        @Override public ItemOverrides getOverrides() { return overrides; }
        @Override public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) { return base.getRenderTypes(stack, fabulous); }
        @Override public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) { return base.getRenderPasses(stack, fabulous); }
        @Override public BakedModel applyTransform(ItemDisplayContext ctx, PoseStack pose, boolean leftHand) { return base.applyTransform(ctx, pose, leftHand); }
    }

    /** Base glove quads plus the trim overlay. */
    private static final class Composite implements BakedModel {
        private final BakedModel base;
        private final List<BakedQuad> overlay;

        Composite(BakedModel base, List<BakedQuad> overlay) {
            this.base = base;
            this.overlay = overlay;
        }

        private List<BakedQuad> join(List<BakedQuad> b) {
            List<BakedQuad> out = new ArrayList<>(b.size() + overlay.size());
            out.addAll(b);
            out.addAll(overlay);
            return out;
        }

        @Override
        @SuppressWarnings("deprecation")
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
            return side != null ? base.getQuads(state, side, random) : join(base.getQuads(state, null, random));
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
                                        ModelData data, @Nullable RenderType renderType) {
            return side != null ? base.getQuads(state, side, random, data, renderType)
                    : join(base.getQuads(state, null, random, data, renderType));
        }

        @Override public boolean useAmbientOcclusion() { return base.useAmbientOcclusion(); }
        @Override public boolean isGui3d() { return base.isGui3d(); }
        @Override public boolean usesBlockLight() { return base.usesBlockLight(); }
        @Override public boolean isCustomRenderer() { return base.isCustomRenderer(); }
        @Override @SuppressWarnings("deprecation") public TextureAtlasSprite getParticleIcon() { return base.getParticleIcon(); }
        @Override @SuppressWarnings("deprecation") public ItemTransforms getTransforms() { return base.getTransforms(); }
        @Override public ItemOverrides getOverrides() { return ItemOverrides.EMPTY; }
        @Override public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) { return base.getRenderTypes(stack, fabulous); }
        /** Must be this model, so ItemRenderer asks us (not the base) for quads. */
        @Override public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) { return List.of(this); }

        @Override
        public BakedModel applyTransform(ItemDisplayContext ctx, PoseStack pose, boolean leftHand) {
            base.applyTransform(ctx, pose, leftHand);
            return this;
        }
    }
}
