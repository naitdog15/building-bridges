package com.temog.notminelegacy.buildingbridges.events;

import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IRhinocerosBridge;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Target-acquisition guards for AM's {@link EntityRhinoceros}, both enforced at the single choke
 * point every {@code setTarget(...)} passes through ({@link LivingChangeTargetEvent}). Cancelling
 * the event vetoes the target change; clearing a target (new target {@code null}) is always allowed.
 *
 * <ol>
 *   <li><b>Undead don't hunt rhinos on sight.</b> A zombie or skeleton may target a rhino only in
 *       genuine retaliation — i.e. when that rhino is the undead's own {@code getLastHurtByMob()} —
 *       never unprovoked (mirrors this codebase's neutral-wolf "won't hunt on sight, only retaliate"
 *       precedent in {@code TwilightWolfEvents}). The intended dynamic is that the <em>rhino</em> is
 *       the aggressor: a protective parent treats an undead near its calf as a {@code young_threats}
 *       predator and charges it — the undead is a victim being driven off, not a hunter. This blocks
 *       the unprovoked targeting that DOES occur in practice: most commonly vanilla
 *       {@code HurtByTargetGoal.alertOthers()} propagating the rhino to nearby zombies the instant it
 *       charges ONE of them, so undead that the rhino never touched suddenly path onto it. Because a
 *       calf never deals damage it can never be a valid {@code lastHurtByMob}, so calves are never
 *       targeted at all — the stronger guarantee the previous, calf-only version gave, now extended to
 *       adults with a retaliation carve-out.</li>
 *   <li><b>A rhino never abandons its home for a fight.</b> While a rhino has strayed more than
 *       {@link IRhinocerosBridge#HOME_LEASH} blocks from its {@linkplain
 *       IRhinocerosBridge#buildingbridges$getHomeAnchor() home anchor} (its calf, or a herd-mate), it
 *       cannot acquire <em>any</em> new target. This complements {@code AMRhinocerosBridgeMixin}'s
 *       watchdog, which drops the <em>current</em> target when the rhino strays: without this veto a
 *       goal (or AM's hurt-by-target) would just re-set it on the next tick, thrashing against the
 *       watchdog. Together they hold the target at {@code null} while out of bounds, so
 *       {@code AMRhinocerosReturnHomeGoal} can walk the rhino home; normal targeting resumes the
 *       moment it is back inside the leash. A lone rhino (no anchor) is never restricted this way.</li>
 * </ol>
 *
 * Registered on the Forge bus only when {@code alexsmobs} is loaded (this class references AM types
 * directly, so it must not load otherwise).
 */
public final class AMRhinocerosTargetGuardEvents {

    private AMRhinocerosTargetGuardEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(AMRhinocerosTargetGuardEvents.class);
    }

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity newTarget = event.getNewTarget();
        if (newTarget == null) return;   // clearing a target is never vetoed

        LivingEntity hunter = event.getEntity();

        // (2) A rhino straying from its home cannot pick up a new fight until it returns.
        if (hunter instanceof EntityRhinoceros rhino) {
            if (rhino.level().isClientSide()) return;
            LivingEntity anchor = ((IRhinocerosBridge) rhino).buildingbridges$getHomeAnchor();
            if (anchor != null && rhino.distanceTo(anchor) > IRhinocerosBridge.HOME_LEASH) {
                event.setCanceled(true);
            }
            return;
        }

        // (1) Zombies/skeletons may target a rhino ONLY in retaliation for being hurt by that same
        //     rhino — never unprovoked. A calf never deals damage, so it can never be a valid
        //     lastHurtByMob → calves are never targeted at all; an adult is targetable only after it
        //     has actually struck the undead (e.g. its protective charge connected).
        if ((hunter instanceof Zombie || hunter instanceof AbstractSkeleton)
                && newTarget instanceof EntityRhinoceros
                && newTarget != hunter.getLastHurtByMob()) {
            event.setCanceled(true);
        }
    }
}
