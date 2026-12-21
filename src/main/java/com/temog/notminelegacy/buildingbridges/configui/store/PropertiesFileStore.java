package com.temog.notminelegacy.buildingbridges.configui.store;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import java.util.*;
import java.nio.file.*;
import java.io.IOException;
public final class PropertiesFileStore implements ConfigStore {
    private final String file;
    private final FileStoreSchema schema;
    private volatile ConfigNode root;
    private PropertiesFileStore(String file,FileStoreSchema schema) {
        this.file=Objects.requireNonNull(file);
        this.schema=Objects.requireNonNull(schema);
    }
    public static PropertiesFileStore of(String file,FileStoreSchema schema) {
        return new PropertiesFileStore(file,schema);
    }
    public String id() {
        return "props:"+file;
    }
    public String displayFile() {
        return file;
    }
    public StoreSide side() {
        return StoreSide.COMMON;
    }
    public boolean isAvailable() {
        try {
            return Files.isReadable(FileStoreSchema.path(file));
        }
        catch(RuntimeException ex) {
            return false;
        }
    }
    public synchronized ConfigNode rawSchema() {
        if(root==null)root=schema.root(id(),true);
        return root;
    }
    public Object read(List<String> path) {
        Path p=FileStoreSchema.path(file);
        synchronized(FileStoreSchema.lock(p)) {
            ConfigNode n=rawSchema().find(path).orElse(null);
            if(n==null||n.type()==NodeType.SECTION||!isAvailable())return null;
            try {
                String raw=PropertiesCodec.read(Files.readAllBytes(p)).get(String.join(".",path));
                if(raw==null)return n.defaultValue();
                // Owning readers trim before parsing booleans (for example "enabled=false ").
                if(n.type()==NodeType.BOOL)raw=raw.trim();
                Object input=n.type()==NodeType.LIST?Arrays.stream(raw.split(",")).map(String::trim).filter(s->!s.isEmpty()).toList():raw;
                Object value=n.coerce(input);
                return value==null||n.validate(value)!=null?n.defaultValue():value;
            }
            catch(IOException|RuntimeException ex) {
                return n.defaultValue();
            }
        }
    }
    public Invalid validate(List<String> path,Object value) {
        ConfigNode n=rawSchema().find(path).orElse(null);
        if(n==null)return Invalid.of("buildingbridges.configui.invalid.type");
        if(value instanceof List<?> l)for(Object e:l)if(e instanceof String s&&PropertiesCodec.validateListElement(s)!=null)return Invalid.of("buildingbridges.configui.invalid.delimiter",",");
        return n.validate(value);
    }
    public void write(LinkedHashMap<List<String>,Object> values)throws ConfigWriteException {
        Path p=FileStoreSchema.path(file);
        synchronized(FileStoreSchema.lock(p)) {
            if(!isAvailable())throw new ConfigWriteException("Store unavailable",null,List.of());
            try {
                LinkedHashMap<String,String> edits=new LinkedHashMap<>();
                for(var e:values.entrySet()) {
                    Invalid invalid=validate(e.getKey(),e.getValue());
                    if(invalid!=null)throw new IllegalArgumentException(invalid.langKey());
                    Object v=e.getValue();
                    edits.put(String.join(".",e.getKey()),v instanceof List<?> l?String.join(",",l.stream().map(String.class::cast).toList()):String.valueOf(v));
                }
                byte[] original=Files.readAllBytes(p);
                byte[] data=PropertiesCodec.rewrite(original,edits);
                FileStoreSchema.replace(p,original,data);
                schema.saved();
            }
            catch(IOException|RuntimeException ex) {
                throw new ConfigWriteException("Properties write failed",ex,List.of());
            }
        }
    }
}
