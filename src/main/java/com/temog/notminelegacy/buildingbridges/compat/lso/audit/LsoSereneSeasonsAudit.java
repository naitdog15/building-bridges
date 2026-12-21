package com.temog.notminelegacy.buildingbridges.compat.lso.audit;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.config.LsoBridgeConfig;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;
import sfiomn.legendarysurvivaloverhaul.common.integration.sereneseasons.SereneSeasonsUtil;
import sfiomn.legendarysurvivaloverhaul.config.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Log-only coverage audit for the Serene Seasons side of the Legendary Survival Overhaul (LSO)
 * bridge. Reports two gaps a pack can silently ship with:
 *
 * <ol>
 *   <li><b>Dimension whitelist.</b> Serene Seasons applies seasons only to dimensions listed in
 *       its own {@code config/sereneseasons/seasons.toml}, which defaults to the Overworld alone.
 *       No datapack can change that — it is a pack config edit — so this audit reports it and
 *       never touches it. LSO honours the same whitelist through
 *       {@code SereneSeasonsUtil.hasSeasons}, and the bridge deliberately does NOT bypass that:
 *       seasonal temperature in a dimension where Serene Seasons' own crop, weather and visual
 *       systems still consider seasons off would be worse than the gap it papers over.</li>
 *   <li><b>Biome classification.</b> Each loaded biome should sit in exactly one of Serene
 *       Seasons' {@code blacklisted_biomes} / {@code tropical_biomes} tags or the bridge-owned
 *       {@code buildingbridges:serene_seasons_normal} tag. Membership is the only signal read
 *       here — base temperature, downfall, biome name and LSO's own biome-temperature JSON all
 *       misclassify caves, sky dimensions and volcanic biomes, so none of them are consulted.</li>
 * </ol>
 *
 * <p>It additionally warns when LSO's own config would make the tagging inert for temperature
 * purposes. That config is never modified — which way those toggles should go is a gameplay
 * decision for the pack owner.
 *
 * <p><b>Double-sided init.</b> Every code path gates on {@code legendarysurvivaloverhaul} AND
 * {@code sereneseasons} being loaded, and on {@code sereneseasons.coverageAudit}.
 *
 * <p>This class carries a Forge event subscriber, so it is classloaded unconditionally and can
 * never rely on a gate protecting it — exactly like {@link
 * com.temog.notminelegacy.buildingbridges.compat.lso.LsoBridge}. Everything needing a real LSO
 * class reference therefore lives in the nested {@link LsoProbe}, which is a separate class file
 * resolved lazily on first call from behind the gate, so an absent LSO can never produce a
 * {@code NoClassDefFoundError} here. Serene Seasons is not a compile-time dependency of this
 * project at all; its two biome tags are consumed by {@link ResourceLocation} and its dimension
 * whitelist is read through LSO's own accessor rather than by reflection or by parsing the toml.
 */
public final class LsoSereneSeasonsAudit {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String LSO_MODID = "legendarysurvivaloverhaul";
    private static final String SERENE_SEASONS_MODID = "sereneseasons";

    private static final String SS_CONFIG_PATH = "config/sereneseasons/seasons.toml";
    private static final String SS_WHITELIST_KEY = "dimension_settings.whitelisted_dimensions";
    private static final String SS_WHITELIST_RECOMMENDED =
            "[\"minecraft:overworld\", \"twilightforest:twilight_forest\", \"aether:the_aether\"]";

    private static final String LSO_CONFIG_PATH =
            "config/legendarysurvivaloverhaul/legendarysurvivaloverhaul-common.toml";

    /**
     * The dimensions this pack wants seasonal temperature in. Deep Aether and Aether Redux add
     * biomes INSIDE {@code aether:the_aether} rather than dimensions of their own, so they are
     * covered by that one entry. The Nether and the End are deliberately absent.
     */
    private static final List<ResourceLocation> WANTED_SEASONAL_DIMENSIONS = List.of(
            new ResourceLocation("minecraft", "overworld"),
            new ResourceLocation("twilightforest", "twilight_forest"),
            new ResourceLocation("aether", "the_aether"));

    private static final TagKey<Biome> SS_BLACKLISTED_BIOMES =
            TagKey.create(Registries.BIOME, new ResourceLocation(SERENE_SEASONS_MODID, "blacklisted_biomes"));
    private static final TagKey<Biome> SS_TROPICAL_BIOMES =
            TagKey.create(Registries.BIOME, new ResourceLocation(SERENE_SEASONS_MODID, "tropical_biomes"));
    private static final TagKey<Biome> BRIDGE_NORMAL_BIOMES =
            TagKey.create(Registries.BIOME, new ResourceLocation(BuildingBridges.MODID, "serene_seasons_normal"));

    private static final int MAX_IDS_PER_NAMESPACE = 12;

    /**
     * Set by {@link ServerStartedEvent} so the tag-rebind hook only fires for a genuine
     * {@code /reload}: the initial datapack load raises {@code SERVER_DATA_LOAD} too, well
     * before the server has started, and that pass is already covered by the start hook.
     */
    private static boolean auditedThisSession;

    private LsoSereneSeasonsAudit() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(LsoSereneSeasonsAudit.class);
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        auditedThisSession = true;
        run(event.getServer(), "server start");
    }

    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        if (!auditedThisSession) return;
        if (event.getUpdateCause() != TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) return;

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;

        run(server, "datapack reload");
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        auditedThisSession = false;
    }

    private static void run(MinecraftServer server, String trigger) {
        if (!ModList.get().isLoaded(LSO_MODID) || !ModList.get().isLoaded(SERENE_SEASONS_MODID)) return;
        if (!LsoBridgeConfig.bridgeEnabled() || !LsoBridgeConfig.SS_COVERAGE_AUDIT.get()) return;

        try {
            auditDimensions(server, trigger);
            auditBiomes(server, trigger);
            auditLsoConfig();
        } catch (Exception | LinkageError failure) {
            LOGGER.error("[BuildingBridges] Serene Seasons coverage audit failed ({}) — this is diagnostics only, no gameplay behaviour depends on it.", trigger, failure);
        }
    }

    private static void auditDimensions(MinecraftServer server, String trigger) {
        List<String> seasonal = new ArrayList<>();
        int loaded = 0;

        for (ServerLevel level : server.getAllLevels()) {
            loaded++;
            boolean hasSeasons;
            try {
                hasSeasons = LsoProbe.hasSeasons(level);
            } catch (Exception | LinkageError failure) {
                LOGGER.error("[BuildingBridges] Serene Seasons coverage audit ({}) could not read the live dimension whitelist, so it cannot say which dimensions are covered. The recommendation stands regardless: open {} and set {} = {}. Deep Aether and Aether Redux biomes generate INSIDE aether:the_aether so they need no entry of their own; the Nether and the End are deliberately excluded.",
                        trigger, SS_CONFIG_PATH, SS_WHITELIST_KEY, SS_WHITELIST_RECOMMENDED, failure);
                return;
            }
            if (hasSeasons) seasonal.add(level.dimension().location().toString());
        }

        LOGGER.info("[BuildingBridges] Serene Seasons coverage audit ({}) — seasons apply in {} of {} loaded dimensions: {}",
                trigger, seasonal.size(), loaded, seasonal.isEmpty() ? "none" : String.join(", ", seasonal));

        List<String> missing = new ArrayList<>();
        for (ResourceLocation wanted : WANTED_SEASONAL_DIMENSIONS) {
            if (server.getLevel(ResourceKey.create(Registries.DIMENSION, wanted)) == null) continue;
            if (!seasonal.contains(wanted.toString())) missing.add(wanted.toString());
        }
        if (missing.isEmpty()) return;

        LOGGER.error("[BuildingBridges] Serene Seasons is NOT applying seasons in {} — no datapack can fix this, it is a pack CONFIG edit: open {} and set {} = {}. Deep Aether and Aether Redux biomes generate INSIDE aether:the_aether so they need no entry of their own; the Nether and the End are deliberately excluded. Legendary Survival Overhaul honours this same whitelist, and the bridge deliberately does not bypass it — that would give seasonal temperature in a dimension where Serene Seasons' own crop, weather and visual systems still consider seasons off.",
                String.join(", ", missing), SS_CONFIG_PATH, SS_WHITELIST_KEY, SS_WHITELIST_RECOMMENDED);
    }

    private static void auditBiomes(MinecraftServer server, String trigger) {
        Registry<Biome> biomes = server.registryAccess().registryOrThrow(Registries.BIOME);

        List<String> absentTags = new ArrayList<>();
        if (biomes.getTag(SS_BLACKLISTED_BIOMES).isEmpty()) absentTags.add(SS_BLACKLISTED_BIOMES.location().toString());
        if (biomes.getTag(SS_TROPICAL_BIOMES).isEmpty()) absentTags.add(SS_TROPICAL_BIOMES.location().toString());
        if (biomes.getTag(BRIDGE_NORMAL_BIOMES).isEmpty()) absentTags.add(BRIDGE_NORMAL_BIOMES.location().toString());

        Map<String, List<String>> unclassified = new TreeMap<>();
        Map<String, List<String>> conflicting = new TreeMap<>();
        int total = 0;
        int blacklisted = 0;
        int tropical = 0;
        int normal = 0;
        int unclassifiedCount = 0;
        int conflictCount = 0;

        for (Holder.Reference<Biome> holder : biomes.holders().toList()) {
            total++;
            boolean inBlacklist = holder.is(SS_BLACKLISTED_BIOMES);
            boolean inTropical = holder.is(SS_TROPICAL_BIOMES);
            boolean inNormal = holder.is(BRIDGE_NORMAL_BIOMES);

            if (inBlacklist) blacklisted++;
            if (inTropical) tropical++;
            if (inNormal) normal++;

            int memberships = (inBlacklist ? 1 : 0) + (inTropical ? 1 : 0) + (inNormal ? 1 : 0);
            if (memberships == 1) continue;

            ResourceLocation id = holder.key().location();
            if (memberships == 0) {
                unclassifiedCount++;
                group(unclassified, id.getNamespace(), id.getPath());
            } else {
                conflictCount++;
                group(conflicting, id.getNamespace(), id.getPath() + describeMemberships(inBlacklist, inTropical, inNormal));
            }
        }

        LOGGER.info("[BuildingBridges] Serene Seasons biome classification ({}) — {} loaded biomes: {} blacklisted, {} tropical, {} bridge-normal, {} unclassified, {} in more than one tag",
                trigger, total, blacklisted, tropical, normal, unclassifiedCount, conflictCount);

        if (!absentTags.isEmpty()) {
            LOGGER.warn("[BuildingBridges] Serene Seasons biome classification — tag(s) not present in this datapack set: {}. Every biome that would have been classified by them counts as unclassified below.",
                    String.join(", ", absentTags));
        }

        if (conflictCount > 0) {
            LOGGER.warn("[BuildingBridges] Serene Seasons biome classification — {} biome(s) are in MORE THAN ONE of {} / {} / {}, which is a classification conflict:{}",
                    conflictCount, SS_BLACKLISTED_BIOMES.location(), SS_TROPICAL_BIOMES.location(),
                    BRIDGE_NORMAL_BIOMES.location(), grouped(conflicting));
        }

        if (unclassifiedCount > 0) {
            LOGGER.info("[BuildingBridges] Serene Seasons biome classification — {} biome(s) are in NONE of {} / {} / {} and fall back to uniform default-season behaviour:{}",
                    unclassifiedCount, SS_BLACKLISTED_BIOMES.location(), SS_TROPICAL_BIOMES.location(),
                    BRIDGE_NORMAL_BIOMES.location(), grouped(unclassified));
        }
    }

    private static void auditLsoConfig() {
        boolean seasonsEnabled = LsoProbe.sereneSeasonsEnabled();
        boolean tropicalEnabled = LsoProbe.tropicalSeasonsEnabled();
        boolean defaultSeasonEnabled = LsoProbe.defaultSeasonEnabled();

        // The tags are only ever read by LSO through SereneSeasonsUtil.getSeasonType, which
        // consults tropical_biomes only when Tropical Seasons Enabled is true and
        // blacklisted_biomes only when Default Season Enabled is false.
        if (seasonsEnabled && tropicalEnabled && !defaultSeasonEnabled) return;

        LOGGER.warn("[BuildingBridges] The Serene Seasons biome tags will NOT affect Legendary Survival Overhaul's temperature with its current config. LSO reads sereneseasons:tropical_biomes only while 'Tropical Seasons Enabled' is true (currently {}), reads sereneseasons:blacklisted_biomes only while 'Default Season Enabled' is false (currently {}), and reads neither while 'Serene Seasons Enabled' is false (currently {}). All three keys are in {} under [integration.serene-seasons]. Serene Seasons' own crops, weather and visuals honour the tags either way, so the tagging is still correct — it just does nothing for temperature until those keys change. The bridge deliberately leaves them alone: flipping them is a real gameplay decision for the pack owner.",
                tropicalEnabled, defaultSeasonEnabled, seasonsEnabled, LSO_CONFIG_PATH);
    }

    private static void group(Map<String, List<String>> byNamespace, String namespace, String entry) {
        byNamespace.computeIfAbsent(namespace, key -> new ArrayList<>()).add(entry);
    }

    private static String grouped(Map<String, List<String>> byNamespace) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, List<String>> entry : byNamespace.entrySet()) {
            List<String> ids = entry.getValue();
            sb.append("\n    ").append(entry.getKey()).append(" (").append(ids.size()).append("): ");
            int shown = Math.min(ids.size(), MAX_IDS_PER_NAMESPACE);
            sb.append(String.join(", ", ids.subList(0, shown)));
            if (ids.size() > shown) sb.append(", +").append(ids.size() - shown).append(" more");
        }
        return sb.toString();
    }

    private static String describeMemberships(boolean inBlacklist, boolean inTropical, boolean inNormal) {
        List<String> tags = new ArrayList<>(3);
        if (inBlacklist) tags.add("blacklisted");
        if (inTropical) tags.add("tropical");
        if (inNormal) tags.add("bridge-normal");
        return " [" + String.join("+", tags) + "]";
    }

    /**
     * The only part of this file that touches an LSO class. Kept nested (so it compiles to its
     * own class file) and reached only from behind the double {@code ModList} gate in
     * {@link #run}, so an absent LSO never resolves it. Its signatures use vanilla types only,
     * which is what keeps the enclosing class verifiable without LSO on the classpath.
     */
    static final class LsoProbe {

        private LsoProbe() {}

        /** Serene Seasons' own {@code isDimensionWhitelisted}, via LSO's wrapper — never a toml parse. */
        static boolean hasSeasons(Level level) {
            return SereneSeasonsUtil.hasSeasons(level);
        }

        static boolean sereneSeasonsEnabled() {
            return Config.Baked.sereneSeasonsEnabled;
        }

        static boolean tropicalSeasonsEnabled() {
            return Config.Baked.ssTropicalSeasonsEnabled;
        }

        static boolean defaultSeasonEnabled() {
            return Config.Baked.ssDefaultSeasonEnabled;
        }
    }
}
