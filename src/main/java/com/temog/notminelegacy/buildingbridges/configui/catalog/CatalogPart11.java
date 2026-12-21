package com.temog.notminelegacy.buildingbridges.configui.catalog;

/**
 * Catalog batch 11: alias-only. Writes no store and no bridge of its own.
 *
 * <ul>
 *   <li>deep-aether-overdue-overhauls-reach: same id as its canonical row (batch 05); nothing to write.</li>
 *   <li>spawn-framework: same id as its canonical row (batch 06); nothing to write.</li>
 *   <li>meteors-compat: old id of the meteors-ae2 row defined in batch 00.</li>
 * </ul>
 */
public final class CatalogPart11 implements BridgeCatalogPart {

    public CatalogPart11() {}

    @Override
    public void contribute(CatalogSink sink) {
        sink.alias("meteors-compat", "meteors-ae2");
    }
}
