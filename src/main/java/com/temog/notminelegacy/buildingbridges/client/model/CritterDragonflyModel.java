package com.temog.notminelegacy.buildingbridges.client.model;

import com.temog.notminelegacy.buildingbridges.client.ClientCritterColours;
import com.temog.notminelegacy.buildingbridges.client.texture.CritterDragonflyTextureFactory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;

/**
 * Drop-in replacement for the {@code DefaultedEntityGeoModel("crittersandcompanions:dragonfly")} that
 * CAC's DragonflyRenderer builds. It is constructed with the very same resource id, so geometry,
 * animation and the fallback texture paths are exactly CAC's; only the texture is overridden, to the
 * runtime-generated blue/green/red variant when one is synced for the entity.
 * Server authoritative, clients render what they receive: no colour config is read on the client.
 */
@OnlyIn(Dist.CLIENT)
public class CritterDragonflyModel extends DefaultedEntityGeoModel<GeoAnimatable> {

    public CritterDragonflyModel() {
        super(new ResourceLocation("crittersandcompanions", "dragonfly"));
    }

    @Override
    public ResourceLocation getTextureResource(GeoAnimatable animatable) {
        ResourceLocation original = super.getTextureResource(animatable);
        try {
            if (animatable instanceof Entity entity) {
                int variant = ClientCritterColours.getDragonfly(entity.getId());
                if (variant >= 0 && variant <= 2) {
                    ResourceLocation made = CritterDragonflyTextureFactory.get(variant);
                    if (made != null) return made;
                }
            }
        } catch (Throwable ignored) {
            // keep CAC's texture
        }
        return original;
    }
}
