package configui;

import com.temog.notminelegacy.buildingbridges.configui.net.WireCodec;
import com.temog.notminelegacy.buildingbridges.configui.net.WireLimits;
import java.io.*;
import java.util.*;

public final class ConfigUiWireCheck {
    @FunctionalInterface interface Check { void run() throws Exception; }
    private static void rejects(Check check) throws Exception {
        try { check.run(); } catch (IOException | IllegalArgumentException expected) { return; }
        throw new AssertionError("Expected rejection");
    }
    private static DataInputStream input(byte[] bytes) { return new DataInputStream(new ByteArrayInputStream(bytes)); }
    private static byte[] bytes(CheckWriter writer) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(); writer.write(new DataOutputStream(bytes)); return bytes.toByteArray();
    }
    @FunctionalInterface interface CheckWriter { void write(DataOutputStream out) throws Exception; }
    public static void main(String[] args) throws Exception {
        var path = List.of("a.b", "Unicode \u96ea", "with space");
        byte[] key = bytes(out -> WireCodec.writeKey(out, "spec:config.toml", path));
        var decoded = WireCodec.readKey(input(key));
        if (!decoded.getKey().equals("spec:config.toml") || !decoded.getValue().equals(path)) throw new AssertionError("Key identity lost");
        for (int n : List.of(0, 127, 128, 16384, Integer.MAX_VALUE)) {
            byte[] encoded = bytes(out -> WireCodec.writeVarInt(out, n));
            if (WireCodec.readCount(input(encoded), Integer.MAX_VALUE) != n) throw new AssertionError("Count round trip");
        }
        byte[] huge = bytes(out -> WireCodec.writeVarInt(out, Integer.MAX_VALUE));
        rejects(() -> WireCodec.readCount(input(huge), WireLimits.MAX_EDITS));
        rejects(() -> WireCodec.readCount(input(new byte[]{-1,-1,-1,-1,15}), 256));
        rejects(() -> WireCodec.readCount(input(new byte[]{-128,-128,-128,-128,-128,0}), 256));
        rejects(() -> WireCodec.readCount(input(new byte[]{-1,-1,-1,-1,16}), Integer.MAX_VALUE));
        byte[] segments = bytes(out -> { WireCodec.writeString(out, "store", 128); WireCodec.writeVarInt(out, Integer.MAX_VALUE); });
        rejects(() -> WireCodec.readKey(input(segments)));
        rejects(() -> WireCodec.readString(input(huge), 64));
        byte[] longString = bytes(out -> WireCodec.writeString(out, "x".repeat(65), 128));
        rejects(() -> WireCodec.readString(input(longString), 64));
        rejects(() -> WireCodec.readString(input(new byte[]{2, (byte)0xc0, (byte)0xaf}), 64));
        rejects(() -> WireCodec.writeString(new DataOutputStream(new ByteArrayOutputStream()), "\ud800", 64));
        rejects(() -> WireCodec.readString(input(bytes(out -> WireCodec.writeString(out, "abc", 64))), 64, new WireLimits(2)));
        rejects(() -> WireCodec.writeKey(new DataOutputStream(new ByteArrayOutputStream()), "store", List.of("")));
        for (int i = 0; i < key.length; i++) {
            byte[] truncated = Arrays.copyOf(key, i); rejects(() -> WireCodec.readKey(input(truncated)));
        }
        Set<Map.Entry<String,List<String>>> seen = new HashSet<>(); WireCodec.requireUnique(seen, decoded);
        rejects(() -> WireCodec.requireUnique(seen, WireCodec.readKey(input(key))));
        System.out.println("ok");
    }
}
