package com.temog.notminelegacy.buildingbridges.compat.concord.illagerinvasion;

import com.temog.notminelegacy.buildingbridges.config.toggle.ConcordBridgesToggle;
import com.temog.notminelegacy.concord.ConcordConfig;
import com.temog.notminelegacy.concord.ConcordReputation;
import com.temog.notminelegacy.concord.ConcordService;
import com.temog.notminelegacy.concord.EntityClassification;
import com.temog.notminelegacy.concord.ReputationAction;
import com.temog.notminelegacy.concord.VanillaContent;
import com.temog.notminelegacy.concord.VillageKeyResolver;
import com.temog.notminelegacy.concord.reputation.Subject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Puts the Illager Invasion illagers in the vanilla pillager faction. Concord only charges hurt and kill
 * reputation for vanilla ids, so this records the existing pillager actions for them; if Concord ever
 * dispatches by faction, these listeners would charge twice and must go.
 */
final class IllagerInvasionConcordBridge {

    private static final ResourceLocation INVOKER = new ResourceLocation("illagerinvasion", "invoker");

    private static final Set<ResourceLocation> MEMBERS = Stream.of(
                    "alchemist", "archivist", "basher", "firecaller", "inquisitor",
                    "invoker", "marauder", "necromancer", "provoker", "sorcerer")
            .map(path -> new ResourceLocation("illagerinvasion", path))
            .collect(Collectors.toUnmodifiableSet());

    /** The boss costs more than a regular illager and is recorded instead of the pillager kill. */
    private static final ResourceLocation ACT_SLAY_INVOKER =
            new ResourceLocation("buildingbridges", "slay_invoker");

    /** A hurt waiting to see whether the blow turned out lethal (resolved at tick end). */
    private record PendingHurt(ServerPlayer player, LivingEntity victim, long gameTime) {
    }

    private static final List<PendingHurt> PENDING_HURTS = new ArrayList<>();

    /** A death waiting to see that nothing called it off (resolved at tick end). */
    private record PendingKill(ServerPlayer player, ResourceLocation actionId, LivingEntity victim,
                               Subject subject, long gameTime) {
    }

    private static final List<PendingKill> PENDING_KILLS = new ArrayList<>();

    private static boolean registered;

    private IllagerInvasionConcordBridge() {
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
        ConcordService.registerAction(ReputationAction.builder(ACT_SLAY_INVOKER)
                .factionEffect(VanillaContent.FACTION_PILLAGERS, -300)
                .factionEffect(VanillaContent.FACTION_VILLAGES, 20)
                .raceEffect(VanillaContent.RACE_ILLAGER, -150)
                .build());
        // LOWEST so that a hurt or death another mod cancels is not charged.
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingHurtEvent.class,
                IllagerInvasionConcordBridge::onLivingHurt);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDeathEvent.class,
                IllagerInvasionConcordBridge::onLivingDeath);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ServerTickEvent.class,
                IllagerInvasionConcordBridge::onServerTick);
    }

    private static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (memberId(victim) == null) {
            return;
        }
        ServerPlayer player = attacker(event.getSource());
        if (player != null) {
            PENDING_HURTS.add(new PendingHurt(player, victim, victim.level().getGameTime()));
        }
    }

    private static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        ResourceLocation typeId = memberId(victim);
        if (typeId == null) {
            return;
        }
        // A lethal blow is charged once, as a kill.
        PENDING_HURTS.removeIf(p -> p.victim() == victim);
        boolean boss = INVOKER.equals(typeId);
        ServerPlayer player = boss ? killer(victim, event.getSource()) : attacker(event.getSource());
        // Keep one entry per victim: a death called off and repeated in the same tick is one kill.
        PENDING_KILLS.removeIf(p -> p.victim() == victim);
        if (player != null) {
            PENDING_KILLS.add(new PendingKill(player, boss ? ACT_SLAY_INVOKER : VanillaContent.ACT_KILL_PILLAGER,
                    victim, subject(victim), victim.level().getGameTime()));
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING_HURTS.isEmpty() && PENDING_KILLS.isEmpty()) {
            return;
        }
        List<PendingKill> kills = new ArrayList<>(PENDING_KILLS);
        PENDING_KILLS.clear();
        for (PendingKill p : kills) {
            if (!p.victim().isAlive() && online(p.player())) {
                ConcordReputation.record(p.player(), p.actionId(), p.subject(), p.gameTime());
            }
        }
        List<PendingHurt> batch = new ArrayList<>(PENDING_HURTS);
        PENDING_HURTS.clear();
        for (PendingHurt p : batch) {
            if (p.victim().isAlive() && online(p.player())) {
                ConcordReputation.record(p.player(), VanillaContent.ACT_HURT_PILLAGER, subject(p.victim()),
                        p.gameTime());
            }
        }
    }

    /** The victim's id when it is one of ours and reputation applies here, otherwise null. */
    @Nullable
    private static ResourceLocation memberId(LivingEntity victim) {
        if (!ConcordBridgesToggle.on() || !ConcordConfig.isVanillaHooksEnabled() || victim.level().isClientSide()) {
            return null;
        }
        ResourceLocation typeId = ForgeRegistries.ENTITY_TYPES.getKey(victim.getType());
        return typeId != null && MEMBERS.contains(typeId) ? typeId : null;
    }

    @Nullable
    private static ServerPlayer attacker(DamageSource source) {
        return source.getEntity() instanceof ServerPlayer player ? player : null;
    }

    /** Who slew the boss: the attacker, else the attacking pet's owner, else the kill credit. */
    @Nullable
    private static ServerPlayer killer(LivingEntity victim, DamageSource source) {
        ServerPlayer player = attacker(source);
        Entity direct = source.getEntity();
        if (player == null && direct instanceof OwnableEntity pet && pet.getOwner() instanceof ServerPlayer owner) {
            player = owner;
        }
        if (player == null && victim.getKillCredit() instanceof ServerPlayer credited) {
            player = credited;
        }
        if (player == null || player instanceof FakePlayer || !online(player)
                || player.isCreative() || player.isSpectator()) {
            return null;
        }
        return player;
    }

    /** False for a player who logged out, including a stale instance left behind by a relog. */
    private static boolean online(ServerPlayer player) {
        return !player.hasDisconnected()
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static Subject subject(LivingEntity victim) {
        Optional<UUID> villageKey = victim.level() instanceof ServerLevel level
                ? VillageKeyResolver.resolve(level, victim)
                : Optional.empty();
        return Subject.of(victim, villageKey);
    }
}
