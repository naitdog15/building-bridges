package com.temog.notminelegacy.buildingbridges.compat.naturalist;

/**
 * Bridge for {@code NaturalistTortoiseWithdrawMixin}'s per-tick fear-scan, called from
 * {@code NaturalistTortoiseTickMixin} (dispatches onto vanilla {@code Mob}, since Tortoise's own
 * {@code aiStep} is a genuine vanilla override and Mixin's refmap AP doesn't cover a
 * vanilla-inherited method reached through a third-party class reference). One bridge method
 * rather than exposing the underlying synced accessor directly, so the dispatch mixin needs no
 * knowledge of the accessor's existence.
 */
public interface ITortoiseFearWithdraw {
    void buildingbridges$tickFearScan();
}
