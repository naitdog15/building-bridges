package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Writes (or clears) the visible "asleep" state of a mob (FX-33 section 5). Hard rules:
 * <ol>
 *   <li>profile {@code visual: none} writes nothing when turning the visual ON;</li>
 *   <li>a mob implementing {@link EcosystemSleepVisual} (CAC adapter mixin) is driven through it;</li>
 *   <li>otherwise only an UNOWNED {@link TamableAnimal}'s vanilla sitting-pose flag is written
 *       ({@code setInSittingPose}); {@code setOrderedToSit} is NEVER called (saved command state; on the
 *       CAC snail it also triggers shell armour, immobility and the wake-up freeze);</li>
 *   <li>clearing only touches the sitting pose when {@code !isOrderedToSit()}. The caller only clears a
 *       visual it set itself.</li>
 * </ol>
 * Server side only, no CAC / client imports.
 */
public final class EcosystemSleepVisualSupport {

    private EcosystemSleepVisualSupport() {}

    public static void set(Mob mob, boolean on) {
        if (mob == null) {
            return;
        }
        if (on && visualIsNone(mob)) {
            return;
        }
        if (mob instanceof EcosystemSleepVisual v) {
            v.bb$setSleepVisual(on);
            return;
        }
        if (mob instanceof TamableAnimal t) {
            if (on) {
                if (!t.isTame() && t.getOwnerUUID() == null && !t.isOrderedToSit()) {
                    t.setInSittingPose(true);
                }
            } else if (!t.isOrderedToSit()) {
                t.setInSittingPose(false);
            }
        }
        // Everything else (koi, otter, sea bunny, leaf insect): standing still is the visual.
    }

    private static boolean visualIsNone(Mob mob) {
        try {
            ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
            EcosystemSpec spec = id == null ? null : EcosystemLoader.get(id);
            return spec != null && spec.sleepCycle != null
                    && EcosystemSpec.SleepCycle.VISUAL_NONE.equals(spec.sleepCycle.visual);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
