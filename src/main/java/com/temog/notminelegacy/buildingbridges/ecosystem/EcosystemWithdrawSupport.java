package com.temog.notminelegacy.buildingbridges.ecosystem;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * Species-agnostic query backing {@code defense_response: "withdraw"/"armor"}: is a mob
 * whose own ecosystem spec asks for that response currently within range of something it
 * fears?
 *
 * <p>This helper is deliberately the ONLY reusable half of the withdraw feature. The other
 * half — actually driving a mob's native shell/retreat state — is unavoidably a thin
 * per-species mixin adapter, because neither of today's two consumers has anything
 * resembling a shared Goal-shaped extension point: Naturalist's Tortoise gates a plain
 * {@code canHide()} boolean consulted from damage math, knockback math, AND a client-side
 * GeckoLib animation predicate, while AM's {@code EntityTerrapin} has no Goal behind
 * shell-retreat at all — it's pure {@code tick()} state ({@code RETREATED} /
 * {@code hideInShellTimer}). A generic {@code EcosystemWithdrawGoal extends Goal} would only
 * ever cover the goal-selector-arbitration angle for one of the two and would have nothing
 * to attach to for the other. Keeping the reusable slice down to "is there a fear nearby"
 * and letting each mixin decide how to apply that to its own species' native mechanism is
 * the shape that actually works for both.
 *
 * <h2>Dedicated-server pitfall — read before wiring a new caller</h2>
 * {@link EcosystemLoader} is populated by a {@code SimpleJsonResourceReloadListener}
 * registered via {@code AddReloadListenerEvent}, which only ever fires on the
 * logical/integrated server — data-pack content is never delivered to a genuine remote
 * multiplayer client. Any caller that invokes this helper from a code path that ALSO runs
 * independently on the client (the way Tortoise's own GeckoLib {@code hidePredicate} calls
 * {@code canHide()} live from the renderer every frame) will silently see an empty spec map
 * on a dedicated-server + remote-client topology and never trigger — with no error, no log,
 * just a mob that never appears to react to predators for that one player. Callers MUST
 * compute the result once server-side and mirror it into a synced
 * {@code EntityDataAccessor}, then have any client-reachable logic read that synced flag
 * instead of re-invoking this helper directly. This is a hard requirement, not a style
 * preference — see {@code NaturalistTortoiseWithdrawMixin} for the reference pattern.
 */
public final class EcosystemWithdrawSupport {

    private EcosystemWithdrawSupport() {}

    /**
     * True if {@code self}'s own ecosystem spec declares {@code defense_response} of
     * {@link EcosystemSpec#RESPONSE_WITHDRAW} or {@link EcosystemSpec#RESPONSE_ARMOR} AND at
     * least one living, feared neighbor is within {@code radius} blocks.
     *
     * <p>Every "nothing to do" case returns {@code false} cleanly and cheaply, without a
     * world scan: no spec loaded yet (data pack not reloaded, or this entity type has no
     * ecosystem json at all), a {@code defense_response} other than withdraw/armor (a
     * flee/stand mob must never be upgraded into a shell-retreat by a caller that forgets to
     * check this itself — that's exactly why the gate lives here, once, instead of being
     * re-checked at every call site), or an empty {@code fears} set.
     *
     * <p>Server-side only in practice — see the class javadoc's dedicated-server pitfall.
     * Callers must not invoke this from a path that can also execute on a remote client.
     */
    public static boolean hasFearedNeighbor(Mob self, double radius) {
        ResourceLocation typeId = ForgeRegistries.ENTITY_TYPES.getKey(self.getType());
        if (typeId == null) return false;

        EcosystemSpec spec = EcosystemLoader.get(typeId);
        if (spec == null) return false;
        if (!EcosystemSpec.RESPONSE_WITHDRAW.equals(spec.defenseResponse)
                && !EcosystemSpec.RESPONSE_ARMOR.equals(spec.defenseResponse)) {
            return false;
        }
        if (spec.fears.isEmpty()) return false;

        List<LivingEntity> nearby = self.level().getEntitiesOfClass(LivingEntity.class,
                self.getBoundingBox().inflate(radius),
                e -> e != self && e.isAlive() && spec.isFear(e.getType()));
        return !nearby.isEmpty();
    }
}
