package com.temog.notminelegacy.buildingbridges.registry;

import com.google.common.collect.ImmutableSet;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class BuildingBridgesPOI {
    private BuildingBridgesPOI() {}

    public static final DeferredRegister<PoiType> POI_TYPES =
            DeferredRegister.create(Registries.POINT_OF_INTEREST_TYPE, BuildingBridges.MODID);

    /**
     * POI for bear den marker blocks. Registered so that
     * {@code /locate poi buildingbridges:bear_den} works in-game.
     *
     * maxTickets=1  — one bear per den (thematic, not enforced by AI)
     * validRange=1  — we don't use vanilla POI assignment; bears find home via finalizeSpawn scan
     */
    public static final RegistryObject<PoiType> BEAR_DEN = POI_TYPES.register("bear_den",
            () -> new PoiType(
                    ImmutableSet.copyOf(BuildingBridgesBlocks.BEAR_DEN_MARKER.get()
                            .getStateDefinition().getPossibleStates()),
                    1,
                    1
            ));

    public static void register(IEventBus bus) {
        POI_TYPES.register(bus);
    }
}
