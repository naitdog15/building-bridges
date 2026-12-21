package com.temog.notminelegacy.buildingbridges.compat.concord.pillage;

import com.temog.notminelegacy.buildingbridges.config.toggle.ConcordBridgesToggle;
import com.temog.notminelegacy.concord.ConcordConfig;
import com.temog.notminelegacy.concord.ConcordReputation;
import com.temog.notminelegacy.concord.ConcordService;
import com.temog.notminelegacy.concord.EntityClassification;
import com.temog.notminelegacy.concord.VanillaContent;
import com.temog.notminelegacy.concord.VillageKeyResolver;
import com.temog.notminelegacy.concord.reputation.Subject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Puts the It Takes a Pillage illagers in the vanilla pillager faction. Concord only charges hurt and kill
 * reputation for vanilla ids, so this records the existing pillager actions for these three.
 */
final class PillageConcordBridge {

    private static final Set<ResourceLocation> MEMBERS = Set.of(
            new ResourceLocation("takesapillage", "archer"),
            new ResourceLocation("takesapillage", "skirmisher"),
            new ResourceLocation("takesapillage", "legioner"));

    /** A hurt held to tick end: a later listener may cancel it, or the blow may turn out lethal. */
    private record PendingHurt(ServerPlayer player, LivingEntity victim, long gameTime, LivingHurtEvent event) {
    }

    /** A death held to tick end, because a later listener may still cancel it. */
    private record PendingKill(ServerPlayer player, LivingEntity victim, long gameTime, LivingDeathEvent event) {
    }

    private static final List<PendingHurt> PENDING_HURTS = new ArrayList<>();
    private static final List<PendingKill> PENDING_KILLS = new ArrayList<>();

    private static boolean registered;

    private PillageConcordBridge() {
    }

    static void register() {
        if (registered) {
            return;
        }
        registered = true;
        EntityClassification pillagers =
                new EntityClassification(VanillaContent.RACE_ILLAGER, VanillaContent.FACTION_PILLAGERS);
        for (ResourceLocation member : MEMBERS) {
            ConcordService.registerEntityClassification(member, pillagers);
        }
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingHurtEvent.class,
                PillageConcordBridge::onLivingHurt);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingDeathEvent.class,
                PillageConcordBridge::onLivingDeath);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ServerTickEvent.class,
                PillageConcordBridge::onServerTick);
    }

    private static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        ServerPlayer player = attacker(victim, event.getSource());
        if (player != null) {
            PENDING_HURTS.add(new PendingHurt(player, victim, victim.level().getGameTime(), event));
        }
    }

    private static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        ServerPlayer player = attacker(victim, event.getSource());
        if (player != null) {
            PENDING_KILLS.add(new PendingKill(player, victim, victim.level().getGameTime(), event));
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (PENDING_HURTS.isEmpty() && PENDING_KILLS.isEmpty())) {
            return;
        }
        List<PendingKill> kills = new ArrayList<>(PENDING_KILLS);
        List<PendingHurt> hurts = new ArrayList<>(PENDING_HURTS);
        PENDING_KILLS.clear();
        PENDING_HURTS.clear();
        // A lethal blow is charged once, as a kill.
        Set<LivingEntity> killed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (PendingKill p : kills) {
            if (!p.event().isCanceled() && killed.add(p.victim()) && !p.player().hasDisconnected()) {
                record(p.player(), VanillaContent.ACT_KILL_PILLAGER, p.victim(), p.gameTime());
            }
        }
        for (PendingHurt p : hurts) {
            if (!p.event().isCanceled() && !killed.contains(p.victim())
                    && p.victim().isAlive() && !p.player().hasDisconnected()) {
                record(p.player(), VanillaContent.ACT_HURT_PILLAGER, p.victim(), p.gameTime());
            }
        }
    }

    /** The player to charge, or null when this blow is not ours to record. */
    @Nullable
    private static ServerPlayer attacker(LivingEntity victim, DamageSource source) {
        if (!ConcordBridgesToggle.on() || !ConcordConfig.isVanillaHooksEnabled() || victim.level().isClientSide()) {
            return null;
        }
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return null;
        }
        ResourceLocation typeId = ForgeRegistries.ENTITY_TYPES.getKey(victim.getType());
        return typeId != null && MEMBERS.contains(typeId) ? player : null;
    }

    private static void record(ServerPlayer player, ResourceLocation actionId, LivingEntity victim, long gameTime) {
        Optional<UUID> villageKey = victim.level() instanceof ServerLevel level
                ? VillageKeyResolver.resolve(level, victim)
                : Optional.empty();
        ConcordReputation.record(player, actionId, Subject.of(victim, villageKey), gameTime);
    }
}
