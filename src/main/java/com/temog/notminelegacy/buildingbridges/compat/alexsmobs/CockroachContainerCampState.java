package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.core.BlockPos;

public interface CockroachContainerCampState {
    boolean buildingbridges$isCampingInContainerAt(BlockPos pos);

    void buildingbridges$enterContainerCamp(BlockPos pos);

    void buildingbridges$ejectFromContainerCamp(boolean frantic);

    void buildingbridges$clearContainerCampForRespawn();

    void buildingbridges$queueOothecaAfterContainerRelease(BlockPos food);
}
