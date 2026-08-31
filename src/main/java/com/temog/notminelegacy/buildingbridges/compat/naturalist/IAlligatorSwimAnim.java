package com.temog.notminelegacy.buildingbridges.compat.naturalist;

public interface IAlligatorSwimAnim {
    float buildingbridges$getSwimProgress(); // 0f (on land) to 1f (fully swimming), smooth ramp
    boolean buildingbridges$isBasking();      // true during the new ambient basking goal
    void buildingbridges$setBasking(boolean basking); // not used by consumer, only by the entity mixin

    // Basking hysteresis (ported from EntityCrocodile.tick()'s baskingTimer/swimTimer coupling) —
    // consumed by AlligatorBaskGoal, which owns start/stop timing, and by AlligatorLivingEntityMixin,
    // which cancels an in-progress bask on taking damage (matches Crocodile's hurt() forcing
    // setOrderedToSit(false) unconditionally).
    int buildingbridges$getBaskingTimer();
    void buildingbridges$setBaskingTimer(int ticks);
    int buildingbridges$getSwimTimer();
}
