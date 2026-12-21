package com.temog.notminelegacy.buildingbridges.configui.store;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.toml.TomlWriter;
public final class TomlFileStore implements ConfigStore {
    private final String file;
    private final FileStoreSchema schema;
    private final StoreSide side;
    private volatile ConfigNode root;
    private TomlFileStore(String file,FileStoreSchema schema,StoreSide side) {
        this.file=Objects.requireNonNull(file);
        this.schema=Objects.requireNonNull(schema);
        this.side=side;
    }
    public static TomlFileStore of(String file,FileStoreSchema schema) {
        return new TomlFileStore(file,schema,StoreSide.COMMON);
    }
    public static TomlFileStore client(String file,FileStoreSchema schema) {
        return new TomlFileStore(file,schema,StoreSide.CLIENT);
    }
    public String id() {
        return (side==StoreSide.CLIENT?"toml-client:":"toml:")+file;
    }
    public String displayFile() {
        return file;
    }
    public StoreSide side() {
        return side;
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
        if(root==null)root=schema.root(id(),false);
        return root;
    }
    public Object read(List<String> path) {
        Path p=FileStoreSchema.path(file);
        synchronized(FileStoreSchema.lock(p)) {
            ConfigNode n=rawSchema().find(path).orElse(null);
            if(n==null||n.type()==NodeType.SECTION||!isAvailable())return null;
            try {
                CommentedConfig data=new TomlParser().parse(new String(Files.readAllBytes(p),StandardCharsets.UTF_8));
                Object raw=data.get(path);
                Object value=n.coerce(raw);
                return value==null||n.validate(value)!=null?n.defaultValue():value;
            }
            catch(IOException|RuntimeException ex) {
                return n.defaultValue();
            }
        }
    }
    public Invalid validate(List<String> path,Object v) {
        ConfigNode n=rawSchema().find(path).orElse(null);
        return n==null?Invalid.of("buildingbridges.configui.invalid.type"):n.validate(v);
    }
    public void write(LinkedHashMap<List<String>,Object> values)throws ConfigWriteException {
        Path p=FileStoreSchema.path(file);
        synchronized(FileStoreSchema.lock(p)) {
            if(!isAvailable())throw new ConfigWriteException("Store unavailable",null,List.of());
            try {
                byte[] original=Files.readAllBytes(p);
                CommentedConfig data=new TomlParser().parse(new String(original,StandardCharsets.UTF_8));
                for(var e:values.entrySet()) {
                    Invalid invalid=validate(e.getKey(),e.getValue());
                    if(invalid!=null)throw new IllegalArgumentException(invalid.langKey());
                    data.set(e.getKey(),e.getValue());
                }
                StringWriter out=new StringWriter();
                new TomlWriter().write(data,out);
                FileStoreSchema.replace(p,original,out.toString().getBytes(StandardCharsets.UTF_8));
                schema.saved();
            }
            catch(IOException|RuntimeException ex) {
                throw new ConfigWriteException("TOML write failed",ex,List.of());
            }
        }
    }
}
