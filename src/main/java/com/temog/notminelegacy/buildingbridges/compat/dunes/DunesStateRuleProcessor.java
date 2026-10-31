package com.temog.notminelegacy.buildingbridges.compat.dunes;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * buildingbridges:dunes_state_rule. A property-preserving block swap used by the gated Dunes
 * cross-compat packs. Ids are decoded as plain strings so a missing foreign block never fails the
 * whole processor_list; outputs resolve lazily and a missing output disables only its own rule.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class DunesStateRuleProcessor extends StructureProcessor {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Salt so this never correlates with vanilla RuleProcessor, which seeds with Mth.getSeed(pos). */
    private static final long SALT = 0x5D0E5L;

    public record Rule(String input, ResourceLocation output, float chance, List<String> biomes,
                       Map<String, String> properties, boolean keepNbt, Optional<String> adjacentTo) {
        public static final Codec<Rule> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("input").forGetter(Rule::input),
                ResourceLocation.CODEC.fieldOf("output").forGetter(Rule::output),
                Codec.floatRange(0f, 1f).optionalFieldOf("chance", 1f).forGetter(Rule::chance),
                Codec.STRING.listOf().optionalFieldOf("biomes", List.of()).forGetter(Rule::biomes),
                Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("properties", Map.of())
                        .forGetter(Rule::properties),
                Codec.BOOL.optionalFieldOf("keep_nbt", false).forGetter(Rule::keepNbt),
                Codec.STRING.optionalFieldOf("adjacent_to").forGetter(Rule::adjacentTo)
        ).apply(i, Rule::new));
    }

    public static final Codec<DunesStateRuleProcessor> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("requires_mod").forGetter(p -> p.requiresMod),
            Codec.STRING.optionalFieldOf("unless_mod").forGetter(p -> p.unlessMod),
            Rule.CODEC.listOf().fieldOf("rules").forGetter(p -> p.rules)
    ).apply(i, DunesStateRuleProcessor::new));

    public static final StructureProcessorType<DunesStateRuleProcessor> TYPE = () -> CODEC;

    @SubscribeEvent
    public static void onRegister(RegisterEvent event) {
        event.register(Registries.STRUCTURE_PROCESSOR, helper ->
                helper.register(new ResourceLocation(BuildingBridges.MODID, "dunes_state_rule"), TYPE));
    }

    /** Parsed id-or-tag reference. */
    private record Ref(boolean tag, ResourceLocation id) {
        static Ref parse(String s) {
            boolean tag = s.startsWith("#");
            ResourceLocation id = ResourceLocation.tryParse(tag ? s.substring(1) : s);
            return id == null ? null : new Ref(tag, id);
        }
    }

    /** A rule with parsed inputs and biomes and a lazily cached output block. */
    private static final class Compiled {
        final Rule rule;
        final Ref input;
        final List<Ref> biomes;
        /** Optional neighbour predicate; such rules are resolved in finalizeProcessing. */
        Ref adjacent;
        private boolean resolved;
        private volatile Block output;

        Compiled(Rule rule, Ref input, List<Ref> biomes) {
            this.rule = rule;
            this.input = input;
            this.biomes = biomes;
        }

        /** The output block, or null when the rule is disabled (output id missing). */
        Block output() {
            if (!resolved) {
                synchronized (this) {
                    if (!resolved) {
                        Block b = null;
                        if (ForgeRegistries.BLOCKS.containsKey(rule.output())) {
                            Block found = ForgeRegistries.BLOCKS.getValue(rule.output());
                            // getValue falls back to air for unknown ids; air only counts when asked for.
                            if (found != Blocks.AIR || "minecraft:air".equals(rule.output().toString())) {
                                b = found;
                            }
                        }
                        if (b == null) {
                            LOGGER.warn("[BB dunes_state_rule] output {} not found; rule for input {} disabled",
                                    rule.output(), rule.input());
                        }
                        output = b;
                        resolved = true;
                    }
                }
            }
            return output;
        }
    }

    private final Optional<String> requiresMod;
    /** When set and that mod is loaded, this processor is a no-op. */
    private final Optional<String> unlessMod;
    private final List<Rule> rules;
    private volatile List<Compiled> compiled;
    private volatile Boolean modOk;

    public DunesStateRuleProcessor(Optional<String> requiresMod, List<Rule> rules) {
        this(requiresMod, Optional.empty(), rules);
    }

    public DunesStateRuleProcessor(Optional<String> requiresMod, Optional<String> unlessMod, List<Rule> rules) {
        this.requiresMod = requiresMod;
        this.unlessMod = unlessMod;
        this.rules = List.copyOf(rules);
    }

    @Override
    protected StructureProcessorType<?> getType() {
        return TYPE;
    }

    private boolean modLoaded() {
        Boolean ok = modOk;
        if (ok == null) {
            ok = requiresMod.isEmpty() || requiresMod.get().isEmpty()
                    || (ModList.get() != null && ModList.get().isLoaded(requiresMod.get()));
            if (ok && unlessMod.isPresent() && !unlessMod.get().isEmpty()
                    && ModList.get() != null && ModList.get().isLoaded(unlessMod.get())) {
                ok = false;
            }
            modOk = ok;
        }
        return ok;
    }

    private List<Compiled> compiled() {
        List<Compiled> c = compiled;
        if (c == null) {
            synchronized (this) {
                c = compiled;
                if (c == null) {
                    List<Compiled> out = new ArrayList<>();
                    for (Rule r : rules) {
                        Ref in = Ref.parse(r.input());
                        if (in == null) {
                            LOGGER.warn("[BB dunes_state_rule] bad input '{}'; rule skipped", r.input());
                            continue;
                        }
                        List<Ref> bs = new ArrayList<>();
                        for (String b : r.biomes()) {
                            Ref br = Ref.parse(b);
                            if (br != null) {
                                bs.add(br);
                            } else {
                                LOGGER.warn("[BB dunes_state_rule] bad biome '{}' ignored", b);
                            }
                        }
                        Compiled comp = new Compiled(r, in, List.copyOf(bs));
                        if (r.adjacentTo().isPresent() && !r.adjacentTo().get().isEmpty()) {
                            comp.adjacent = Ref.parse(r.adjacentTo().get());
                            if (comp.adjacent == null) {
                                LOGGER.warn("[BB dunes_state_rule] bad adjacent_to '{}'; rule skipped",
                                        r.adjacentTo().get());
                                continue;
                            }
                        }
                        out.add(comp);
                    }
                    c = List.copyOf(out);
                    compiled = c;
                }
            }
        }
        return c;
    }

    private static boolean inputMatches(Compiled c, BlockState state) {
        if (c.input.tag()) {
            return state.is(TagKey.create(Registries.BLOCK, c.input.id()));
        }
        return c.input.id().equals(ForgeRegistries.BLOCKS.getKey(state.getBlock()));
    }

    private static boolean biomeMatches(Compiled c, LevelReader level, BlockPos pos) {
        if (c.biomes.isEmpty()) {
            return true;
        }
        try {
            Holder<Biome> holder = level.getBiome(pos);
            for (Ref b : c.biomes) {
                if (b.tag() ? holder.is(TagKey.create(Registries.BIOME, b.id()))
                        : holder.is(ResourceKey.create(Registries.BIOME, b.id()))) {
                    return true;
                }
            }
        } catch (Exception e) {
            // fail open: not matching, the next rule applies
        }
        return false;
    }

    @Override
    public StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos,
                                           StructureBlockInfo original, StructureBlockInfo current,
                                           StructurePlaceSettings settings) {
        if (current == null || !modLoaded()) {
            return current;
        }
        BlockState in = current.state();
        RandomSource rnd = null;
        for (Compiled c : compiled()) {
            if (c.adjacent != null || !inputMatches(c, in) || !biomeMatches(c, level, current.pos())) {
                continue;
            }
            if (c.rule.chance() < 1f) {
                if (rnd == null) {
                    rnd = RandomSource.create(Mth.getSeed(current.pos()) ^ SALT);
                }
                if (!(rnd.nextFloat() < c.rule.chance())) {
                    continue;
                }
            }
            Block out = c.output();
            if (out == null) {
                continue;
            }
            return new StructureBlockInfo(current.pos(), convert(in, out, c.rule),
                    c.rule.keepNbt() && current.nbt() != null ? current.nbt().copy() : null);
        }
        return current;
    }

    private static boolean adjMatches(Ref ref, BlockState st) {
        return ref.tag() ? st.is(TagKey.create(Registries.BLOCK, ref.id()))
                : ref.id().equals(ForgeRegistries.BLOCKS.getKey(st.getBlock()));
    }

    /**
     * Adjacency rules: matched against the original (unprocessed) state, neighbours looked up in the
     * processed template list first, then in the world when that chunk is loaded. Adjacency rules take
     * priority over plain rules. Fails open (any error leaves the block untouched).
     */
    @Override
    public List<StructureBlockInfo> finalizeProcessing(ServerLevelAccessor level, BlockPos offset, BlockPos pos,
                                                       List<StructureBlockInfo> originalList,
                                                       List<StructureBlockInfo> processedList,
                                                       StructurePlaceSettings settings) {
        try {
            if (!modLoaded()) {
                return processedList;
            }
            List<Compiled> adj = new ArrayList<>();
            for (Compiled c : compiled()) {
                if (c.adjacent != null) {
                    adj.add(c);
                }
            }
            if (adj.isEmpty()) {
                return processedList;
            }
            Map<BlockPos, BlockState> orig = new java.util.HashMap<>();
            // originalList holds template-local positions; processedList holds world positions. Map the
            // originals into world space exactly like StructureTemplate.processBlockInfos does.
            for (StructureBlockInfo i : originalList) {
                orig.put(net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate
                        .calculateRelativePosition(settings, i.pos()).offset(offset), i.state());
            }
            List<StructureBlockInfo> out = new ArrayList<>(processedList.size());
            for (StructureBlockInfo cur : processedList) {
                StructureBlockInfo result = cur;
                BlockState before = orig.get(cur.pos());
                if (before != null) {
                    for (Compiled c : adj) {
                        if (!inputMatches(c, before) || !biomeMatches(c, level, cur.pos())) {
                            continue;
                        }
                        if (!touches(c.adjacent, cur.pos(), orig, level)) {
                            continue;
                        }
                        if (c.rule.chance() < 1f && !(RandomSource.create(Mth.getSeed(cur.pos()) ^ SALT)
                                .nextFloat() < c.rule.chance())) {
                            continue;
                        }
                        Block o = c.output();
                        if (o == null) {
                            continue;
                        }
                        result = new StructureBlockInfo(cur.pos(), convert(before, o, c.rule),
                                c.rule.keepNbt() && cur.nbt() != null ? cur.nbt().copy() : null);
                        break;
                    }
                }
                out.add(result);
            }
            return out;
        } catch (Exception e) {
            return processedList;
        }
    }

    private static boolean touches(Ref ref, BlockPos p, Map<BlockPos, BlockState> template, LevelReader level) {
        for (Direction d : Direction.values()) {
            BlockPos n = p.relative(d);
            BlockState st = template.get(n);
            if (st == null) {
                try {
                    if (!level.hasChunkAt(n)) {
                        continue;
                    }
                    st = level.getBlockState(n);
                } catch (Exception e) {
                    continue;
                }
            }
            if (adjMatches(ref, st)) {
                return true;
            }
        }
        return false;
    }

    private static BlockState convert(BlockState in, Block out, Rule rule) {
        boolean wasWet = in.hasProperty(BlockStateProperties.WATERLOGGED)
                && in.getValue(BlockStateProperties.WATERLOGGED);
        BlockState result = out.defaultBlockState();
        for (Property<?> p : in.getProperties()) {
            Property<?> op = out.getStateDefinition().getProperty(p.getName());
            if (op != null) {
                result = withName(result, op, nameOf(in, p));
            }
        }
        for (Map.Entry<String, String> e : rule.properties().entrySet()) {
            Property<?> op = out.getStateDefinition().getProperty(e.getKey());
            if (op != null) {
                result = withName(result, op, e.getValue());
            }
        }
        if (wasWet && (result.isAir() || !result.hasProperty(BlockStateProperties.WATERLOGGED))) {
            return Blocks.WATER.defaultBlockState();
        }
        return result;
    }

    private static <T extends Comparable<T>> String nameOf(BlockState s, Property<T> p) {
        return p.getName(s.getValue(p));
    }

    private static <T extends Comparable<T>> BlockState withName(BlockState s, Property<T> p, String name) {
        Optional<T> v = p.getValue(name);
        return v.isPresent() ? s.setValue(p, v.get()) : s;
    }
}
