package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

public interface CockroachSpiderHolder {
    void buildingbridges$onSpiderHurt();

    /**
     * Runs this entity's own per-tick cockroach-held-prey bookkeeping (target search/repath,
     * holding, dropping). Exposed as one bridge method — rather than many granular field
     * accessors — so a small dispatch mixin on a shared vanilla ancestor (needed because the
     * entity's own {@code aiStep} override is reobfuscated to an SRG name in the raw jar, and
     * Mixin's refmap AP doesn't cover a vanilla-inherited method reached through a third-party
     * class reference) can invoke the real, state-holding implementation without needing direct
     * access to any of its {@code @Unique} fields.
     */
    void buildingbridges$tickCockroachPredation();
}
