package com.temog.notminelegacy.buildingbridges.configui.net;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;

/** Byte-level protocol. Counts and byte lengths are bounded before allocation. */
public final class WireCodec {
    private WireCodec() {}
    public static void writeVarInt(DataOutput out, int v) throws IOException {
        if (v < 0) throw new IOException("Negative count");
        do { int part = v & 127; v >>>= 7; out.writeByte(part | (v == 0 ? 0 : 128)); } while (v != 0);
    }
    public static int readCount(DataInput in, int max) throws IOException {
        int value = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            int b = in.readUnsignedByte();
            if (shift == 28 && (b & 0xF8) != 0) throw new IOException("Varint overflow");
            value |= (b & 127) << shift;
            if ((b & 128) == 0) return WireLimits.count(value, max);
        }
        throw new IOException("Varint too long");
    }
    public static void writeString(DataOutput out, String s, int maxChars) throws IOException {
        if (s == null || s.length() > maxChars) throw new IOException("String outside limit");
        byte[] bytes;
        try {
            ByteBuffer buffer = StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT)
                    .encode(java.nio.CharBuffer.wrap(s));
            bytes = new byte[buffer.remaining()]; buffer.get(bytes);
        } catch (CharacterCodingException e) { throw new IOException("Invalid unicode", e); }
        writeVarInt(out, bytes.length); out.write(bytes);
    }
    public static String readString(DataInput in, int maxChars) throws IOException {
        return readString(in, maxChars, new WireLimits());
    }
    public static String readString(DataInput in, int maxChars, WireLimits budget) throws IOException {
        int length = readCount(in, Math.multiplyExact(maxChars, 4));
        budget.claim(Math.multiplyExact(length, 3));
        byte[] bytes = new byte[length]; in.readFully(bytes);
        try {
            String s = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            if (s.length() > maxChars) throw new IOException("String outside limit");
            return s;
        } catch (CharacterCodingException e) { throw new IOException("Invalid UTF-8", e); }
    }
    public static void writeKey(DataOutput out, String storeId, List<String> path) throws IOException {
        WireLimits.key(storeId, path);
        writeString(out, storeId, WireLimits.STORE_CHARS); writeVarInt(out, path.size());
        for (String segment : path) writeString(out, segment, WireLimits.SEGMENT_CHARS);
    }
    public static Map.Entry<String, List<String>> readKey(DataInput in) throws IOException {
        return readKey(in, new WireLimits());
    }
    public static Map.Entry<String, List<String>> readKey(DataInput in, WireLimits budget) throws IOException {
        String store = readString(in, WireLimits.STORE_CHARS, budget);
        int count = readCount(in, WireLimits.MAX_PATH); budget.claim(count * 16);
        List<String> path = new ArrayList<>(count);
        for (int i = 0; i < count; i++) path.add(readString(in, WireLimits.SEGMENT_CHARS, budget));
        WireLimits.key(store, path);
        return Map.entry(store, List.copyOf(path));
    }
    public static <T> void requireUnique(Set<T> seen, T key) throws IOException {
        if (!seen.add(key)) throw new IOException("Duplicate key");
    }
}
