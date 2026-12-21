package com.temog.notminelegacy.buildingbridges.configui.store;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.config.ConfigTracker;
import java.util.*;
import java.util.function.Supplier;
public final class ForgeSpecStore implements ConfigStore {
    private final String fileName,modId;
    private final Supplier<ForgeConfigSpec> supplied;
    private volatile ForgeConfigSpec cachedSpec;
    private volatile ConfigNode cachedSchema;
    private ForgeSpecStore(String file,String mod,Supplier<ForgeConfigSpec> spec) {
        fileName=Objects.requireNonNull(file);
        modId=mod;
        supplied=spec;
    }
    public static String idFor(String fileName) {
        return "spec:"+Objects.requireNonNull(fileName);
    }
    public static ForgeSpecStore of(String fileName,Supplier<ForgeConfigSpec> spec) {
        return new ForgeSpecStore(fileName,"buildingbridges",Objects.requireNonNull(spec));
    }
    public static ForgeSpecStore foreign(String modId,String fileName) {
        return new ForgeSpecStore(fileName,Objects.requireNonNull(modId),null);
    }
    private ModConfig config() {
        ModConfig c=ConfigTracker.INSTANCE.fileMap().get(fileName);
        return c!=null&&c.getModId().equals(modId)&&c.getSpec() instanceof ForgeConfigSpec?c:null;
    }
    private ForgeConfigSpec spec() {
        ModConfig c=config();
        if(c==null)return null;
        ForgeConfigSpec s=(ForgeConfigSpec)c.getSpec();
        return supplied==null||s==supplied.get()?s:null;
    }
    public String id() {
        return idFor(fileName);
    }
    public String displayFile() {
        return fileName;
    }
    public StoreSide side() {
        ModConfig c=config();
        return c==null?StoreSide.COMMON:switch(c.getType()) {
            case CLIENT->StoreSide.CLIENT;
            case SERVER->StoreSide.SERVER;
            case COMMON->StoreSide.COMMON;
        };
    }
    public boolean isAvailable() {
        try {
            ForgeConfigSpec s=spec();
            return s!=null&&s.isLoaded();
        }
        catch(RuntimeException ex) {
            return false;
        }
    }
    public synchronized ConfigNode rawSchema() {
        ForgeConfigSpec s=spec();
        if(s==null)return null;
        if(cachedSchema==null||cachedSpec!=s) {
            cachedSchema=ForgeSpecWalker.walk(id(),s);
            cachedSpec=s;
        }
        return cachedSchema;
    }
    private ForgeConfigSpec.ConfigValue<?> handle(ForgeConfigSpec s,List<String> path) {
        Object v=s.getValues().get(path);
        return v instanceof ForgeConfigSpec.ConfigValue<?> c?c:null;
    }
    public synchronized Object read(List<String> path) {
        if(!isAvailable())return null;
        try {
            ForgeConfigSpec s=spec();
            ForgeConfigSpec.ConfigValue<?> cv=handle(s,path);
            ConfigNode n=rawSchema().find(path).orElse(null);
            if(cv==null||n==null)return null;
            Object raw=cv.get();
            return n.type()==NodeType.READ_ONLY?String.valueOf(raw):n.coerce(raw instanceof Enum<?> e?e.name():raw);
        }
        catch(RuntimeException ex) {
            return null;
        }
    }
    public synchronized Invalid validate(List<String> path,Object value) {
        if(!isAvailable())return Invalid.of("buildingbridges.configui.invalid.type");
        ConfigNode n=rawSchema().find(path).orElse(null);
        if(n==null)return Invalid.of("buildingbridges.configui.invalid.type");
        return n.validate(value);
    }
    @SuppressWarnings( {
        "rawtypes","unchecked"
    }) private static void set(ForgeConfigSpec.ConfigValue value,Object v) {
        value.set(v);
    }
    public synchronized void write(LinkedHashMap<List<String>,Object> values)throws ConfigWriteException {
        ForgeConfigSpec s=spec();
        if(s==null||!s.isLoaded())throw new ConfigWriteException("Store unavailable",null,List.of());
        LinkedHashMap<List<String>,Object> converted=new LinkedHashMap<>(),old=new LinkedHashMap<>();
        try {
            for(var e:values.entrySet()) {
                Invalid invalid=validate(e.getKey(),e.getValue());
                if(invalid!=null)throw new IllegalArgumentException(invalid.langKey());
                ForgeConfigSpec.ConfigValue<?> cv=handle(s,e.getKey());
                converted.put(e.getKey(),ForgeSpecWalker.toForge(e.getValue(),cv.getDefault()));
                old.put(e.getKey(),cv.get());
            }
        }
        catch(RuntimeException ex) {
            throw new ConfigWriteException("Invalid edit",ex,List.of());
        }
        com.temog.notminelegacy.buildingbridges.configui.net.ConfigUiModEvents.beginSelfWrite();
        try {
        List<List<String>> attempted=new ArrayList<>();
        try {
            for(var e:converted.entrySet()) {
                attempted.add(e.getKey());
                set(handle(s,e.getKey()),e.getValue());
            }
        }
        catch(RuntimeException ex) {
            Collections.reverse(attempted);
            List<List<String>> left=new ArrayList<>();
            for(List<String> p:attempted) {
                try {
                    set(handle(s,p),old.get(p));
                }
                catch(RuntimeException restore) {
                    left.add(p);
                }
                finally {
                    handle(s,p).clearCache();
                }
            }
            throw new ConfigWriteException("Config write failed",ex,left);
        }
        {
            List<List<String>> bad=List.of();
            for(int attempt=0;attempt<4;attempt++) {
                saveOnce();
                sleepQuietly(attempt==0?120:250);
                bad=mismatches(s,converted);
                if(bad.isEmpty())return;
                for(List<String> p:bad) {
                    try {
                        set(handle(s,p),converted.get(p));
                    }
                    catch(RuntimeException ignored) {}
                }
            }
            throw new ConfigWriteException("Config write verification failed",null,bad);
        }
        }
        finally {
            com.temog.notminelegacy.buildingbridges.configui.net.ConfigUiModEvents.endSelfWrite();
        }
    }
    private void saveOnce() {
        ModConfig c=config();
        if(c==null)return;
        try {
            c.save();
        }
        catch(RuntimeException ex) {
            // the autosave may already have written the file; verification decides
        }
    }
    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        }
        catch(InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
    private List<List<String>> mismatches(ForgeConfigSpec s,Map<List<String>,Object> expected) {
        List<List<String>> bad=new ArrayList<>();
        com.electronwill.nightconfig.core.CommentedConfig disk=null;
        ModConfig c=config();
        try {
            if(c!=null&&java.nio.file.Files.exists(c.getFullPath()))
                disk=new com.electronwill.nightconfig.toml.TomlParser().parse(new String(java.nio.file.Files.readAllBytes(c.getFullPath()),java.nio.charset.StandardCharsets.UTF_8));
        }
        catch(java.io.IOException|RuntimeException ex) {
            disk=null;
        }
        for(var e:expected.entrySet()) {
            boolean ok;
            try {
                ForgeConfigSpec.ConfigValue<?> cv=handle(s,e.getKey());
                cv.clearCache();
                ok=sameValue(cv.get(),e.getValue());
            }
            catch(RuntimeException ex) {
                ok=false;
            }
            if(ok) {
                Object d=disk==null?null:disk.get(e.getKey());
                ok=d!=null&&sameValue(d,e.getValue());
            }
            if(!ok)bad.add(e.getKey());
        }
        return bad;
    }
    private static boolean sameValue(Object a,Object b) {
        if(Objects.equals(a,b))return true;
        if(a instanceof Number x&&b instanceof Number y)return Math.abs(x.doubleValue()-y.doubleValue())<1e-9;
        if(a instanceof Enum<?> x)return sameValue(x.name(),b);
        if(b instanceof Enum<?> y)return sameValue(a,y.name());
        if(a instanceof Collection<?> x&&b instanceof Collection<?> y) {
            if(x.size()!=y.size())return false;
            Iterator<?> i=x.iterator(),j=y.iterator();
            while(i.hasNext())if(!sameValue(i.next(),j.next()))return false;
            return true;
        }
        return String.valueOf(a).equals(String.valueOf(b));
    }
}
