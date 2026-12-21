package com.temog.notminelegacy.buildingbridges.configui.catalog;

/**
 * Catalog batch 12: alias-only. Writes no store and no bridge of its own.
 *
 * <p>The three ids below are already the canonical ids of their rows, so there is nothing to alias:
 * <ul>
 *   <li>dunes-compat: defined in batch 03.</li>
 *   <li>armor-trims: defined in batch 03.</li>
 *   <li>aether-certus: defined in batch 00.</li>
 * </ul>
 */
public final class CatalogPart12 implements BridgeCatalogPart {

    public CatalogPart12() {}

    @Override
    public void contribute(CatalogSink sink) {
        // Intentionally empty: same-id alias rows need no sink.alias call.
    }
}
