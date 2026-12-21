package com.temog.notminelegacy.buildingbridges.configui.store;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import java.util.*;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
public final class ConfigStores {
    private static final Logger LOG=LogUtils.getLogger();
    private static final Map<String,ConfigStore> STORES=new LinkedHashMap<>();
    private ConfigStores() {
    }
    public static synchronized void register(ConfigStore s) {
        Objects.requireNonNull(s);
        if(STORES.putIfAbsent(s.id(),s)!=null)LOG.warn("Duplicate config UI store: {}",s.id());
    }
    public static synchronized Optional<ConfigStore> get(String id) {
        return Optional.ofNullable(STORES.get(id));
    }
    public static synchronized Collection<ConfigStore> all() {
        return List.copyOf(STORES.values());
    }
    public static ValueSource localValues() {
        return key->get(key.storeId()).map(s->s.read(key.path())).orElse(null);
    }
}
