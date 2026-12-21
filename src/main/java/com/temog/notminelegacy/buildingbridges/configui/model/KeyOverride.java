package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public final class KeyOverride {
    private final KeyRef key;
    private String label,labelKey,note;
    private ApplyTiming timing;
    private boolean hidden,readOnly,frozen;
    private List<String> choices=List.of();
    private Double step;
    private KeyOverride(KeyRef key) {
        this.key=Objects.requireNonNull(key);
    }
    public static KeyOverride at(String store,String dotted) {
        return at(KeyRef.of(store,dotted));
    }
    public static KeyOverride at(KeyRef key) {
        return new KeyOverride(key);
    }
    private void mutable() {
        if(frozen)throw new IllegalStateException("Catalog override is immutable");
    }
    public KeyOverride label(String s) {
        mutable();
        label=Objects.requireNonNull(s);
        return this;
    }
    public KeyOverride labelKey(String s) {
        mutable();
        labelKey=Objects.requireNonNull(s);
        return this;
    }
    public KeyOverride note(String s) {
        mutable();
        note=Objects.requireNonNull(s);
        return this;
    }
    public KeyOverride timing(ApplyTiming t) {
        mutable();
        timing=Objects.requireNonNull(t);
        return this;
    }
    public KeyOverride hidden() {
        mutable();
        hidden=true;
        return this;
    }
    public KeyOverride readOnly() {
        mutable();
        readOnly=true;
        return this;
    }
    public KeyOverride choices(String...v) {
        mutable();
        choices=List.of(v);
        return this;
    }
    public KeyOverride step(double s) {
        mutable();
        if(!Double.isFinite(s)||s<=0)throw new IllegalArgumentException("Invalid step");
        step=s;
        return this;
    }
    public KeyRef key() {
        return key;
    }
    public String labelOrNull() {
        return label;
    }
    public String labelKeyOrNull() {
        return labelKey;
    }
    public String noteOrNull() {
        return note;
    }
    public ApplyTiming timingOrNull() {
        return timing;
    }
    public boolean isHidden() {
        return hidden;
    }
    public boolean isReadOnly() {
        return readOnly;
    }
    public List<String> choicesOrEmpty() {
        return choices;
    }
    public Double stepOrNull() {
        return step;
    }
    public KeyOverride immutableCopy() {
        KeyOverride o=new KeyOverride(key);
        o.label=label;
        o.labelKey=labelKey;
        o.note=note;
        o.timing=timing;
        o.hidden=hidden;
        o.readOnly=readOnly;
        o.choices=choices;
        o.step=step;
        o.frozen=true;
        return o;
    }
}
