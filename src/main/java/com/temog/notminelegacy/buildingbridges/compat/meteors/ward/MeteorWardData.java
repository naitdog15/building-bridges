package com.temog.notminelegacy.buildingbridges.compat.meteors.ward;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

/**
 * Tribute chest jobs that could not finish yet (the landing column is in an unloaded chunk) and the chests already
 * placed (so a shower's later drops merge into the same chest). Saved in the overworld's data folder
 * (data/buildingbridges_meteor_ward.dat). Fetched from the running server each time, never cached statically.
 * Server thread only.
 */
final class MeteorWardData extends SavedData {
    static final String NAME = "buildingbridges_meteor_ward";
    private static final int CHESTS_MAX = 64;

    /** One blocked meteor's chest, waiting for its chunk. */
    static final class Job {
        String dim;
        int x;
        int z;
        String particle = "";
        long created;
        final List<ItemStack> stacks = new ArrayList<>();

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("dim", dim);
            t.putInt("x", x);
            t.putInt("z", z);
            t.putString("particle", particle);
            t.putLong("created", created);
            ListTag l = new ListTag();
            for (ItemStack s : stacks) {
                l.add(s.save(new CompoundTag()));
            }
            t.put("stacks", l);
            return t;
        }

        static Job load(CompoundTag t) {
            Job j = new Job();
            j.dim = t.getString("dim");
            j.x = t.getInt("x");
            j.z = t.getInt("z");
            j.particle = t.getString("particle");
            j.created = t.getLong("created");
            ListTag l = t.getList("stacks", Tag.TAG_COMPOUND);
            for (int i = 0; i < l.size(); i++) {
                ItemStack s = ItemStack.of(l.getCompound(i));
                if (!s.isEmpty()) {
                    j.stacks.add(s);
                }
            }
            return j;
        }
    }

    /** A chest this module placed. */
    record Chest(String dim, BlockPos pos) {}

    final List<Job> jobs = new ArrayList<>();
    final List<Chest> chests = new ArrayList<>();

    static MeteorWardData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(MeteorWardData::load, MeteorWardData::new, NAME);
    }

    void addJob(Job j) {
        jobs.add(j);
        setDirty();
    }

    void removeJob(Job j) {
        if (jobs.remove(j)) {
            setDirty();
        }
    }

    void rememberChest(String dim, BlockPos pos) {
        chests.removeIf(c -> c.dim.equals(dim) && c.pos.equals(pos));
        chests.add(new Chest(dim, pos));
        while (chests.size() > CHESTS_MAX) {
            chests.remove(0);
        }
        setDirty();
    }

    void forgetChest(Chest c) {
        if (chests.remove(c)) {
            setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag jl = new ListTag();
        for (Job j : jobs) {
            jl.add(j.save());
        }
        tag.put("jobs", jl);
        ListTag cl = new ListTag();
        for (Chest c : chests) {
            CompoundTag t = new CompoundTag();
            t.putString("dim", c.dim);
            t.putInt("x", c.pos.getX());
            t.putInt("y", c.pos.getY());
            t.putInt("z", c.pos.getZ());
            cl.add(t);
        }
        tag.put("chests", cl);
        return tag;
    }

    private static MeteorWardData load(CompoundTag tag) {
        MeteorWardData d = new MeteorWardData();
        ListTag jl = tag.getList("jobs", Tag.TAG_COMPOUND);
        for (int i = 0; i < jl.size(); i++) {
            d.jobs.add(Job.load(jl.getCompound(i)));
        }
        ListTag cl = tag.getList("chests", Tag.TAG_COMPOUND);
        for (int i = 0; i < cl.size(); i++) {
            CompoundTag t = cl.getCompound(i);
            d.chests.add(new Chest(t.getString("dim"), new BlockPos(t.getInt("x"), t.getInt("y"), t.getInt("z"))));
        }
        return d;
    }
}
