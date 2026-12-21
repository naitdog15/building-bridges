package com.temog.notminelegacy.buildingbridges.configui.catalog;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import com.temog.notminelegacy.buildingbridges.configui.store.*;
import java.util.*;
import java.util.function.Consumer;
public final class SchemaResolver {
    private record Cached(ConfigNode raw,ConfigNode resolved) {
    }
    private final Map<String,Cached> cache=new HashMap<>();
    private final Map<KeyRef,KeyOverride> overrides=new LinkedHashMap<>();
    /** Audited MasterSpec timing per master key; applies unless the key has an explicit timing override. */
    private final Map<KeyRef,ApplyTiming> masterTiming=new LinkedHashMap<>();
    public SchemaResolver(List<BridgeDef> bridges,Consumer<String> problems) {
        for(BridgeDef d:bridges)for(KeyOverride o:d.overrides()) {
            KeyOverride first=overrides.putIfAbsent(o.key(),o);
            if(first!=null&&!equivalent(first,o))problems.accept("Conflicting override: "+o.key().display());
        }
        for(BridgeDef d:bridges)if(d.master()!=null)for(MasterKey k:d.master().keys())
            masterTiming.merge(k.key(),d.master().timing(),ApplyTiming::worst);
    }
    private static boolean equivalent(KeyOverride a,KeyOverride b) {
        return Objects.equals(a.timingOrNull(),b.timingOrNull())&&a.isHidden()==b.isHidden()&&a.isReadOnly()==b.isReadOnly()&&a.choicesOrEmpty().equals(b.choicesOrEmpty())&&Objects.equals(a.stepOrNull(),b.stepOrNull());
    }
    public synchronized Optional<ConfigNode> store(String id) {
        ConfigStore s=ConfigStores.get(id).orElse(null);
        if(s==null||!s.isAvailable())return Optional.empty();
        ConfigNode raw=s.rawSchema();
        if(raw==null)return Optional.empty();
        Cached c=cache.get(id);
        if(c==null||c.raw!=raw) {
            c=new Cached(raw,resolve(raw));
            cache.put(id,c);
        }
        return Optional.of(c.resolved);
    }
    private ConfigNode resolve(ConfigNode n) {
        ConfigNode.Builder b=n.toBuilder().clearChildren();
        for(ConfigNode child:n.children())b.child(resolve(child));
        KeyOverride o=overrides.get(n.key());
        // Saves and restart tracking use node timing, so a master key carries its bridge's master timing.
        ApplyTiming master=masterTiming.get(n.key());
        if(master!=null&&(o==null||o.timingOrNull()==null))b.timing(master);
        if(o!=null) {
            if(o.timingOrNull()!=null)b.timing(o.timingOrNull());
            if(o.isHidden())b.hidden(true);
            if(o.isReadOnly())b.editable(false);
            if(!o.choicesOrEmpty().isEmpty())b.choices(o.choicesOrEmpty());
            if(o.stepOrNull()!=null)b.step(o.stepOrNull());
        }
        return b.build();
    }
    public Optional<ConfigNode> node(KeyRef key) {
        return store(key.storeId()).flatMap(n->n.find(key.path()));
    }
    public List<ConfigNode> scope(ScopeRef scope) {
        return store(scope.storeId()).flatMap(n->n.find(scope.pathPrefix())).map(n->n.type()==NodeType.SECTION?n.children():List.of(n)).orElse(List.of());
    }
    public long hash(String id) {
        return store(id).map(ConfigNode::schemaHash).orElse(0L);
    }
    public Optional<KeyOverride> override(BridgeDef d,KeyRef key) {
        return d.overrides().stream().filter(o->o.key().equals(key)).findFirst();
    }
}
