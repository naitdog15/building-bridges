package com.temog.notminelegacy.buildingbridges.configui.catalog;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import com.temog.notminelegacy.buildingbridges.configui.store.*;
import java.util.*;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
public final class BridgeCatalog {
    private static final Logger LOG=LogUtils.getLogger();
    private static BridgeCatalog instance;
    private static List<BridgeCatalogPart> parts;
    private static final List<String> PART_PROBLEMS=new ArrayList<>();
    private final List<BridgeDef> bridges;
    private final Map<String,BridgeDef> ids;
    private final List<String> problems=new ArrayList<>();
    private final SchemaResolver schemas;
    private BridgeCatalog() {
        List<BridgeDef> defs=new ArrayList<>();
        Map<String,String> aliases=new LinkedHashMap<>();
        Set<String> seen=new HashSet<>();
        CatalogSink sink=new CatalogSink() {
            public void store(ConfigStore s) {
                if(ConfigStores.get(s.id()).isPresent())problem("Duplicate store id: "+s.id());
                ConfigStores.register(s);
            }
            public void bridge(BridgeDef d) {
                if(!seen.add(d.id()))problem("Duplicate bridge id: "+d.id());
                else defs.add(d);
            }
            public void alias(String alias,String canonical) {
                Objects.requireNonNull(alias);
                Objects.requireNonNull(canonical);
                String old=aliases.putIfAbsent(alias,canonical);
                if(old!=null&&!old.equals(canonical))problem("Conflicting alias: "+alias);
            }
        };
        for(BridgeCatalogPart p:parts())try {
            p.contribute(sink);
        }
        catch(RuntimeException|LinkageError ex) {
            problem("Catalog contribution failed: "+p.getClass().getSimpleName());
            LOG.warn("Catalog contribution failed",ex);
        }
        problems.addAll(PART_PROBLEMS);
        defs.sort(Comparator.comparing(BridgeDef::group).thenComparing(BridgeDef::displayName));
        SchemaResolver resolver=new SchemaResolver(defs,this::problem);
        List<BridgeDef> timed=new ArrayList<>();
        for(BridgeDef d:defs) {
            ApplyTiming timing=d.timing();
            for(ScopeRef scope:d.scopes())for(ConfigNode n:resolver.scope(scope))for(ConfigNode leaf:n.leaves().toList())timing=ApplyTiming.worst(timing,leaf.timing());
            for(MasterKey key:d.master().keys()) {
                ConfigNode node=resolver.node(key.key()).orElse(null);
                if(node!=null)timing=ApplyTiming.worst(timing,node.timing());
            }
            timed.add(d.withTiming(timing));
        }
        bridges=List.copyOf(timed);
        Map<String,BridgeDef> lookup=new LinkedHashMap<>();
        for(BridgeDef d:bridges) {
            lookup.put(d.id(),d);
            for(String alias:d.aliases())sink.alias(alias,d.id());
        }
        for(var e:aliases.entrySet()) {
            String target=e.getValue();
            Set<String> chain=new HashSet<>();
            while(!lookup.containsKey(target)&&aliases.containsKey(target)&&chain.add(target))target=aliases.get(target);
            BridgeDef d=lookup.get(target);
            if(d==null)problem("Unknown or cyclic alias: "+e.getKey());
            else if(lookup.putIfAbsent(e.getKey(),d)!=null&&lookup.get(e.getKey())!=d)problem("Alias collides with bridge: "+e.getKey());
        }
        ids=Map.copyOf(lookup);
        schemas=resolver;
        check();
        for(String p:problems)LOG.warn("Config UI catalog: {}",p);
    }
    public static synchronized BridgeCatalog get() {
        if(instance==null) {
            instance=new BridgeCatalog();
            // First catalog build = JVM restart baseline (never at mod construction: get() is only reached at use time).
            try {
                com.temog.notminelegacy.buildingbridges.configui.net.RestartTracker.captureJvmBaseline(ConfigStores.localValues(),instance.schemas());
            }
            catch(RuntimeException ex) {
                LOG.warn("Config UI: restart baseline capture failed",ex);
            }
        }
        return instance;
    }
    public List<BridgeDef> bridges() {
        return bridges;
    }
    public Optional<BridgeDef> byId(String id) {
        return Optional.ofNullable(ids.get(id));
    }
    public synchronized List<String> problems() {
        return List.copyOf(problems);
    }
    public SchemaResolver schemas() {
        return schemas;
    }
    private synchronized void problem(String message) {
        if(!problems.contains(message))problems.add(message);
    }
    public static synchronized List<BridgeCatalogPart> parts() {
        if(parts==null) {
            List<BridgeCatalogPart> out=new ArrayList<>();
            for(int i=0;i<=26;i++) {
                String name=String.format(Locale.ROOT,"com.temog.notminelegacy.buildingbridges.configui.catalog.CatalogPart%02d",i);
                try {
                    out.add((BridgeCatalogPart)Class.forName(name).getConstructor().newInstance());
                }
                catch(ReflectiveOperationException|LinkageError ex) {
                    String p="Missing or invalid catalog part: "+name;
                    PART_PROBLEMS.add(p);
                    LOG.warn(p,ex);
                }
            }
            parts=List.copyOf(out);
        }
        return parts;
    }
    private void check() {
        Map<KeyRef,String> fileKeys=new HashMap<>();
        for(ConfigStore s:ConfigStores.all()) {
            if(s instanceof PropertiesFileStore||s instanceof TomlFileStore) {
                ConfigNode raw=s.rawSchema();
                if(raw!=null)raw.leaves().forEach(n-> {
                    String file=s.displayFile().replace('\\','/').toLowerCase(Locale.ROOT);KeyRef identity=new KeyRef(file,n.key().path());String first=fileKeys.putIfAbsent(identity,s.id());if(first!=null&&!first.equals(s.id()))problem("File key claimed by two stores: "+identity.display());
                });
            }
        }
        for(BridgeDef d:bridges) {
            Set<StoreSide> sides=new HashSet<>();
            for(ScopeRef scope:d.scopes()) {
                ConfigStore s=ConfigStores.get(scope.storeId()).orElse(null);
                if(s==null)problem("Unknown scope store: "+scope.storeId());
                else sides.add(s.side()==StoreSide.CLIENT?StoreSide.CLIENT:StoreSide.COMMON);
            }
            if(sides.size()>1&&!d.id().equals("generated-effect-swirls"))problem("Bridge mixes scope sides: "+d.id());
            for(MasterKey key:d.master().keys()) {
                checkKey(key.key(),"master");
                if(d.master().mode()==MasterMode.SINGLE_KEY)rawNode(key.key()).ifPresent(n-> {
                    if(n.type()!=NodeType.BOOL)problem("Single master is not BOOL: "+key.key().display());
                });
            }
            for(KeyOverride o:d.overrides())checkKey(o.key(),"override");
            for(KeyRef k:d.mirrorKeys()) {
                checkKey(k,"mirror");
                ConfigStores.get(k.storeId()).ifPresent(s-> {
                    if(s.side()==StoreSide.CLIENT)problem("CLIENT key mirrored: "+k.display());
                });
            }
        }
    }
    private Optional<ConfigNode> rawNode(KeyRef key) {
        return ConfigStores.get(key.storeId()).map(ConfigStore::rawSchema).flatMap(n->n.find(key.path()));
    }
    private void checkKey(KeyRef key,String kind) {
        if(ConfigStores.get(key.storeId()).isEmpty())problem("Unknown "+kind+" store: "+key.storeId());
        else {
            ConfigNode root=ConfigStores.get(key.storeId()).orElseThrow().rawSchema();
            if(root!=null&&root.find(key.path()).isEmpty())problem("Unknown "+kind+" key: "+key.display());
        }
    }
}
