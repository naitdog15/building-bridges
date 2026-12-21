package com.temog.notminelegacy.buildingbridges.configui.catalog;

/**
 * Catalog batch 10: alias-only. Writes no store and no bridge of its own.
 *
 * <ul>
 *   <li>heart-preview: the canonical row (same id) is defined in batch 04; nothing to write here.</li>
 *   <li>nekomas-vanilla-backport-content-audit: old id of the row defined in batch 05.</li>
 *   <li>nml-scale-crossover: old id of nml-scale-crossovers; batch 05 already declares it through
 *       {@code BridgeDef.Builder.alias}, so it is not repeated here.</li>
 * </ul>
 */
public final class CatalogPart10 implements BridgeCatalogPart {

    public CatalogPart10() {}

    @Override
    public void contribute(CatalogSink sink) {
        sink.alias("nekomas-vanilla-backport-content-audit", "nekomas-vanilla-backport-audit");
    }
}
