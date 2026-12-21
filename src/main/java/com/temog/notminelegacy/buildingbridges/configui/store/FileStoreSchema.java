package com.temog.notminelegacy.buildingbridges.configui.store;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import java.util.*;
import java.util.function.Predicate;
import java.nio.file.*;
import java.io.IOException;
import java.security.*;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
public final class FileStoreSchema {
    private final List<Entry> entries;
    private final List<Runnable> invalidators;
    private record Entry(List<String> path,NodeType type,Object def,Number min,Number max,List<String> choices,String comment,Predicate<Object> valid,Predicate<String> element,ApplyTiming timing,boolean hidden) {
    }
    private FileStoreSchema(Builder b) {
        entries=List.copyOf(b.entries.values());
        invalidators=List.copyOf(b.invalidators);
    }
    public static Builder builder() {
        return new Builder();
    }
    ConfigNode root(String id,boolean props) {
        return tree(id,List.of(),entries,props);
    }
    private ConfigNode tree(String id,List<String> path,List<Entry> all,boolean props) {
        Entry own=all.stream().filter(e->e.path.equals(path)).findFirst().orElse(null);
        ConfigNode.Builder b=ConfigNode.builder(NodeType.SECTION,new KeyRef(id,path)).comment(own==null?null:own.comment).hidden(own!=null&&own.hidden).timing(own==null?ApplyTiming.RESTART:own.timing);
        LinkedHashSet<String> childNames=new LinkedHashSet<>();
        for(Entry e:all)if(e.path.size()>path.size()&&e.path.subList(0,path.size()).equals(path))childNames.add(e.path.get(path.size()));
        for(String name:childNames) {
            List<String> p=new ArrayList<>(path);
            p.add(name);
            Entry e=all.stream().filter(x->x.path.equals(p)).findFirst().orElse(null);
            if(e==null||e.type==NodeType.SECTION)b.child(tree(id,p,all,props));
            else b.child(ConfigNode.builder(e.type,new KeyRef(id,p)).defaultValue(e.def).range(e.min,e.max).choices(e.choices).comment(e.comment).timing(e.timing).hidden(e.hidden).validator(e.valid).elementValidator(s->(!props||PropertiesCodec.validateListElement(s)==null)&&e.element.test(s)).build());
        }
        return b.build();
    }
    void saved() {
        for(Runnable r:invalidators)try {
            r.run();
        }
        catch(RuntimeException ex) {
            LOG.warn("Config UI cache invalidation failed",ex);
        }
    }
    private static final Logger LOG=LogUtils.getLogger();
    private static final Map<String,Object> LOCKS=new ConcurrentHashMap<>();
    private static final Set<String> WARNED=ConcurrentHashMap.newKeySet();
    static Object lock(Path path) {
        String key=path.toAbsolutePath().normalize().toString();
        if(System.getProperty("os.name","").toLowerCase(Locale.ROOT).contains("win"))key=key.toLowerCase(Locale.ROOT);
        return LOCKS.computeIfAbsent(key,k->new Object());
    }
    static Path path(String relative) {
        Path root=net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get().toAbsolutePath().normalize();
        Path rel=Path.of(Objects.requireNonNull(relative));
        Path p=root.resolve(rel).normalize();
        if(rel.isAbsolute()||!p.startsWith(root)||p.equals(root))throw new IllegalArgumentException("Invalid config path");
        return p;
    }
    static void replace(Path path,byte[] original,byte[] data)throws ConfigWriteException {
        boolean existed=Files.exists(path);
        Path temp=null;
        try {
            Files.createDirectories(path.getParent());
            temp=Files.createTempFile(path.getParent(),path.getFileName().toString()+".",".tmp");
            Files.write(temp,data);
            // Checked as late as possible; a refused write still removes the temp file in finally.
            byte[] now=Files.exists(path)?Files.readAllBytes(path):new byte[0];
            if(existed!=Files.exists(path)||!MessageDigest.isEqual(hash(original),hash(now)))throw new ConfigWriteException("modified externally",null,List.of());
            try {
                Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            }
            catch(AtomicMoveNotSupportedException ex) {
                if(WARNED.add(path.toString()))LOG.warn("Atomic replacement unavailable for config file {}",path);
                Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);
            }
            temp=null;
        }
        catch(IOException ex) {
            throw new ConfigWriteException("File write failed",ex,List.of());
        }
        finally {
            if(temp!=null)try {
                Files.deleteIfExists(temp);
            }
            catch(IOException ex) {
                LOG.warn("Could not remove temporary config file {}",temp,ex);
            }
        }
    }
    private static byte[] hash(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        }
        catch(NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
    public static final class Builder {
        private final LinkedHashMap<List<String>,Entry> entries=new LinkedHashMap<>();
        private final List<Runnable> invalidators=new ArrayList<>();
        public Builder() {
        }
        private Builder add(String dotted,NodeType type,Object def,Number min,Number max,List<String> choices,String comment,Predicate<Object> valid,Predicate<String> element) {
            List<String> path=KeyRef.of("schema",dotted).path();
            if(path.isEmpty()||entries.containsKey(path))throw new IllegalArgumentException("Duplicate or empty schema path");
            entries.put(path,new Entry(path,type,def,min,max,List.copyOf(choices),comment,valid,element,ApplyTiming.RESTART,false));
            return this;
        }
        public Builder bool(String p,boolean d,String c) {
            return add(p,NodeType.BOOL,d,null,null,List.of(),c,v->true,s->true);
        }
        public Builder intRange(String p,int d,int a,int z,String c) {
            return add(p,NodeType.INT,d,a,z,List.of(),c,v->true,s->true);
        }
        public Builder doubleRange(String p,double d,double a,double z,String c) {
            return add(p,NodeType.DOUBLE,d,a,z,List.of(),c,v->true,s->true);
        }
        public Builder string(String p,String d,String c,Predicate<String> valid) {
            Objects.requireNonNull(valid);
            return add(p,NodeType.STRING,d,null,null,List.of(),c,v->valid.test((String)v),s->true);
        }
        public Builder choice(String p,String d,List<String> choices,String c) {
            return add(p,NodeType.STRING,d,null,null,choices,c,v->true,s->true);
        }
        public Builder list(String p,List<String> d,String c,Predicate<String> valid) {
            return add(p,NodeType.LIST,List.copyOf(d),null,null,List.of(),c,v->true,Objects.requireNonNull(valid));
        }
        public Builder section(String p,String c) {
            return add(p,NodeType.SECTION,null,null,null,List.of(),c,v->true,s->true);
        }
        private Builder update(String dotted,ApplyTiming timing,boolean hidden) {
            List<String> p=KeyRef.of("schema",dotted).path();
            Entry e=entries.get(p);
            if(e==null)throw new IllegalArgumentException("Unknown schema path");
            entries.put(p,new Entry(p,e.type,e.def,e.min,e.max,e.choices,e.comment,e.valid,e.element,timing==null?e.timing:timing,e.hidden||hidden));
            return this;
        }
        public Builder timing(String p,ApplyTiming t) {
            return update(p,Objects.requireNonNull(t),false);
        }
        public Builder hidden(String p) {
            return update(p,null,true);
        }
        public Builder onSaved(Runnable r) {
            invalidators.add(Objects.requireNonNull(r));
            return this;
        }
        public FileStoreSchema build() {
            FileStoreSchema schema=new FileStoreSchema(this);
            schema.root("schema",false);
            for(Entry e:schema.entries)for(Entry other:schema.entries)if(e.type!=NodeType.SECTION&&other.path.size()>e.path.size()&&other.path.subList(0,e.path.size()).equals(e.path))throw new IllegalStateException("Leaf has descendants");
            return schema;
        }
    }
}
