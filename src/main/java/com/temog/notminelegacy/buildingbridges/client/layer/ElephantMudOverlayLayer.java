package com.temog.notminelegacy.buildingbridges.client.layer;

import com.github.alexthe666.alexsmobs.client.model.ModelElephant;
import com.github.alexthe666.alexsmobs.entity.EntityElephant;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IElephantBridge;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mud/dust coat decal for AM's elephant — the client half of the grafted Naturalist wallow
 * (Naturalist's scaffold referenced an {@code elephant_dirt.png} full-texture swap that was
 * never shipped; this renders the equivalent as an overlay on AM's model instead).
 *
 * <p>Re-renders the <em>same posed parent model instance</em> with a mostly-transparent,
 * patchy dirt texture — identical matrices → bit-identical depth → clean decal over the base
 * pixels, no z-fighting (the VariantChestOverlayLayer decal technique; AM's own chest overlay
 * layer reuses its parent model the same way). One overlay works for the plain, tusked and
 * baby variants alike since they all share {@code ModelElephant}'s UV layout.
 *
 * <p>Fading is fully client-timed (CubHoneyOverlayLayer precedent): the server syncs only the
 * boolean dirty flag on wallow/wash transitions, and this layer eases a per-entity alpha
 * toward the flag over {@value #FADE_TICKS} ticks — dirt fades on rather than popping, and
 * rinses away smoothly when washed. Map entries are dropped as soon as an elephant is fully
 * clean, so an inactive herd costs nothing per frame.
 */
public class ElephantMudOverlayLayer extends RenderLayer<EntityElephant, ModelElephant> {

    private static final ResourceLocation MUD_TEXTURE =
            new ResourceLocation("buildingbridges", "textures/entity/elephant/elephant_mud_overlay.png");
    private static final float FADE_TICKS = 20.0F;

    /** entity id → {current alpha, last render clock (ageInTicks)}. */
    private static final Map<Integer, float[]> FADE = new ConcurrentHashMap<>();

    @SuppressWarnings({"unchecked", "rawtypes"})
    private ElephantMudOverlayLayer(LivingEntityRenderer renderer) {
        super(renderer);
    }

    /**
     * Attaches the layer to AM's elephant renderer. Lives here (not in the client-events
     * class) so the unchecked parent cast — and every AM class reference — stays inside a
     * class that is only ever loaded when {@code alexsmobs} is present.
     */
    @SuppressWarnings("rawtypes")
    public static void attach(LivingEntityRenderer renderer) {
        // 'layers' is AT'd public (see accesstransformer.cfg); addLayer() is protected.
        renderer.layers.add(new ElephantMudOverlayLayer(renderer));
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, EntityElephant elephant,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        boolean dirty = elephant instanceof IElephantBridge bridge && bridge.buildingbridges$isDirty();

        float[] state = FADE.get(elephant.getId());
        if (state == null) {
            if (!dirty) return;
            state = new float[]{0.0F, ageInTicks};
            FADE.put(elephant.getId(), state);
        }
        // ageInTicks is tickCount + partialTick — a per-entity clock that keeps the fade rate
        // frame-rate independent (and multi-pass safe: a second render pass this frame sees
        // elapsed 0 and changes nothing).
        float elapsed = Math.max(0.0F, ageInTicks - state[1]);
        state[1] = ageInTicks;
        float step = elapsed / FADE_TICKS;
        state[0] = dirty ? Math.min(1.0F, state[0] + step) : Math.max(0.0F, state[0] - step);
        if (state[0] <= 0.0F) {
            // Only forget the entry once it's actually faded OUT (not dirty). On the very frame
            // an entry is first created, state[1] is seeded to this call's own ageInTicks, so
            // elapsed (and therefore step) is unavoidably 0 on that first call — removing here
            // unconditionally would purge the brand-new entry before a single tick of real time
            // ever elapsed against it, so every subsequent frame just recreates it from scratch
            // and the alpha can never climb off 0. Keeping it alive while still dirty lets the
            // NEXT frame compute a real (nonzero) elapsed against the previous frame's clock.
            if (!dirty) FADE.remove(elephant.getId());
            return;
        }

        VertexConsumer consumer = buffer.getBuffer(RenderType.entityTranslucent(MUD_TEXTURE));
        this.getParentModel().renderToBuffer(poseStack, consumer, packedLight,
                LivingEntityRenderer.getOverlayCoords(elephant, 0.0F), 1.0F, 1.0F, 1.0F, state[0]);
    }
}
