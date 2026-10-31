package com.temog.notminelegacy.buildingbridges.compat.dunes;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Remaps spawner entity ids at structure placement. Works on a copy of the block entity NBT and
 * changes only entity id strings (SpawnData.entity.id, SpawnPotentials[].data.entity.id and the
 * ntrials 1.8.0 SpawnEntity string); gear, attributes and weights are kept. Fail-open everywhere.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class DunesSpawnerRemapProcessor extends StructureProcessor {
    private static final Logger LOGGER = LoggerFactory.getLogger(DunesSpawnerRemapProcessor.class);
    private static final long SALT2 = 0x5B4A3L;
    private static final String PARCHED = "$parched";
    private static final String SULFUR_CUBE = "$sulfur_cube";
    private static final List<String> DEFAULT_BLOCKS = List.of(
            "minecraft:spawner", "dungeonnowloading:fairkeeper_spawner", "ntrials:trial_spawner");

    public record Entry(String from, String to, boolean mummyHook) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("from").forGetter(Entry::from),
                Codec.STRING.fieldOf("to").forGetter(Entry::to),
                Codec.BOOL.optionalFieldOf("mummy_hook", false).forGetter(Entry::mummyHook)
        ).apply(i, Entry::new));
    }

    public static final Codec<DunesSpawnerRemapProcessor> CODEC = RecordCodecBuilder.create(i -> i.group(
            Entry.CODEC.listOf().fieldOf("remap").forGetter(p -> p.remap),
            Codec.STRING.listOf().optionalFieldOf("blocks", DEFAULT_BLOCKS).forGetter(p -> p.blocks)
    ).apply(i, DunesSpawnerRemapProcessor::new));

    public static final StructureProcessorType<DunesSpawnerRemapProcessor> TYPE = () -> CODEC;

    @SubscribeEvent
    public static void onRegister(RegisterEvent e) {
        e.register(Registries.STRUCTURE_PROCESSOR,
                h -> h.register(new ResourceLocation(BuildingBridges.MODID, "dunes_spawner_remap"), TYPE));
    }

    private final List<Entry> remap;
    private final List<String> blocks;

    public DunesSpawnerRemapProcessor(List<Entry> remap, List<String> blocks) {
        this.remap = remap;
        this.blocks = blocks;
    }

    @Override
    protected StructureProcessorType<?> getType() {
        return TYPE;
    }

    @Override
    @Nullable
    public StructureBlockInfo processBlock(LevelReader level, BlockPos offsetPos, BlockPos structurePos,
                                           StructureBlockInfo original, StructureBlockInfo processed,
                                           StructurePlaceSettings settings) {
        if (processed == null) return null;
        try {
            CompoundTag nbt = processed.nbt();
            if (nbt == null || !DunesRemapConfig.enabled()) return processed;
            ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(processed.state().getBlock());
            if (!blocks.contains(blockId.toString())) return processed;

            CompoundTag copy = nbt.copy();
            Map<String, Decision> decisions = new HashMap<>();
            BlockPos pos = processed.pos();
            boolean changed = false;

            ListTag potentials = copy.contains("SpawnPotentials", Tag.TAG_LIST)
                    ? copy.getList("SpawnPotentials", Tag.TAG_COMPOUND) : new ListTag();
            boolean hasPotentials = !potentials.isEmpty();

            if (copy.contains("SpawnData", Tag.TAG_COMPOUND)) {
                CompoundTag entity = copy.getCompound("SpawnData").getCompound("entity");
                if (entity.contains("id", Tag.TAG_STRING)) {
                    String r = resolve(level, pos, entity.getString("id"), !hasPotentials, decisions);
                    if (r != null) {
                        entity.putString("id", r);
                        if (isSulfurId(r)) markChamber(entity);
                        changed = true;
                    }
                }
            }

            List<CompoundTag> appended = new ArrayList<>();
            for (int k = 0; k < potentials.size(); k++) {
                CompoundTag entry = potentials.getCompound(k);
                CompoundTag entity = entry.getCompound("data").getCompound("entity");
                if (!entity.contains("id", Tag.TAG_STRING)) continue;
                String from = entity.getString("id");
                String r = resolve(level, pos, from, false, decisions);
                if (r != null) {
                    entity.putString("id", r);
                    changed = true;
                }
                Decision d = decisions.get(from);
                if (d != null && d.addSulfur) {
                    int w = Math.max(1, entry.contains("weight", Tag.TAG_ANY_NUMERIC) ? entry.getInt("weight") : 1);
                    int sw = DunesRemapConfig.sulfurCubeWeight();
                    CompoundTag ent = new CompoundTag();
                    ent.putString("id", d.sulfurId);
                    markChamber(ent);
                    CompoundTag data = new CompoundTag();
                    data.put("entity", ent);
                    CompoundTag e2 = new CompoundTag();
                    e2.put("data", data);
                    e2.putInt("weight", Math.max(1, Math.round(w * sw / (float) (100 - sw))));
                    appended.add(e2);
                }
            }
            for (CompoundTag a : appended) {
                potentials.add(a);
                changed = true;
            }

            if (copy.contains("SpawnEntity", Tag.TAG_STRING)) {
                String r = resolve(level, pos, copy.getString("SpawnEntity"), true, decisions);
                if (r != null) {
                    copy.put("SpawnEntity", StringTag.valueOf(r));
                    changed = true;
                }
            }

            return changed ? new StructureBlockInfo(processed.pos(), processed.state(), copy) : processed;
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] dunes_spawner_remap failed at {}, keeping original", processed.pos(), e);
            return processed;
        }
    }

    /** ForgeData marker read by {@link DunesHostileCubes}; only spawner-remapped cubes carry it. */
    private static void markChamber(CompoundTag entity) {
        CompoundTag forge = entity.getCompound("ForgeData");
        forge.putBoolean(DunesHostileCubes.MARKER, true);
        entity.put("ForgeData", forge);
    }

    private static boolean isSulfurId(String id) {
        return DunesEntityResolver.sulfurCube().map(rl -> rl.toString().equals(id)).orElse(false);
    }

    private static final class Decision {
        String replacement;
        boolean addSulfur;
        String sulfurId;
    }

    /** Replacement id for a direct swap, or null to keep. One decision per from-id per spawner. */
    @Nullable
    private String resolve(LevelReader level, BlockPos pos, String from, boolean singleMob,
                           Map<String, Decision> decisions) {
        Decision d = decisions.get(from);
        if (d == null) {
            d = decide(level, pos, from, singleMob);
            decisions.put(from, d);
        }
        return d.replacement;
    }

    private Decision decide(LevelReader level, BlockPos pos, String from, boolean singleMob) {
        Decision d = new Decision();
        Entry match = null;
        for (Entry e : remap) {
            if (e.from.equals(from)) {
                match = e;
                break;
            }
        }
        if (match == null) return d;
        RandomSource rnd = RandomSource.create(Mth.getSeed(pos) ^ SALT2 ^ from.hashCode());
        String to = match.to;

        if (PARCHED.equals(to)) {
            Optional<ResourceLocation> p = DunesEntityResolver.parched();
            if (p.isPresent()) d.replacement = p.get().toString();
            return d;
        }
        if (SULFUR_CUBE.equals(to)) {
            int w = DunesRemapConfig.sulfurCubeWeight();
            Optional<ResourceLocation> s = DunesEntityResolver.sulfurCube();
            if (w <= 0 || s.isEmpty() || !biomeAllowed(level, pos)) return d;
            if (singleMob) {
                // Single-mob spawners (ntrials SpawnEntity): every slime spot becomes a hostile chamber cube
                // (user ruling 2026-10-24); the weight only shapes mixed SpawnPotentials pools below.
                d.replacement = s.get().toString();
            } else {
                d.addSulfur = true;
                d.sulfurId = s.get().toString();
            }
            return d;
        }

        if (match.mummyHook) {
            String mid = DunesRemapConfig.mummyId();
            if (!mid.isEmpty() && DunesEntityResolver.plain(mid).isPresent()
                    && rnd.nextFloat() < DunesRemapConfig.mummyShare()) {
                d.replacement = mid;
                return d;
            }
        }
        if (DunesEntityResolver.plain(to).isPresent()) d.replacement = to;
        return d;
    }

    private static boolean biomeAllowed(LevelReader level, BlockPos pos) {
        List<String> gate = DunesRemapConfig.sulfurCubeBiomes();
        if (gate.isEmpty()) return true;
        try {
            Holder<Biome> biome = level.getBiome(pos);
            for (String g : gate) {
                if (g.startsWith("#")) {
                    ResourceLocation t = ResourceLocation.tryParse(g.substring(1));
                    if (t != null && biome.is(TagKey.create(Registries.BIOME, t))) return true;
                } else {
                    ResourceLocation id = ResourceLocation.tryParse(g);
                    if (id != null && biome.is(id)) return true;
                }
            }
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }
}
