package com.temog.notminelegacy.buildingbridges.mixin.endbridge.trueending;

import com.temog.notminelegacy.buildingbridges.config.EndDragonFightConfig;
import net.minecraft.commands.CommandFunction;
import net.minecraft.advancements.Advancement;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.ServerFunctionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;

/**
 * True Ending is a datapack, so its only way in is the function manager (load tag, tick tag and
 * advancement rewards). When the config picks another fight, those entry points are not run.
 */
@Mixin(ServerFunctionManager.class)
public abstract class ServerFunctionManagerMixin {
    @Unique
    private static volatile Boolean buildingbridges$activeTrueEnding;

    @Inject(method = "execute(Lnet/minecraft/commands/CommandFunction;Lnet/minecraft/commands/CommandSourceStack;Lnet/minecraft/server/ServerFunctionManager$TraceCallbacks;)I",
            at = @At("HEAD"), cancellable = true)
    private void buildingbridges$gateTrueEnding(CommandFunction function, CommandSourceStack source,
            ServerFunctionManager.TraceCallbacks callbacks, CallbackInfoReturnable<Integer> cir) {
        ResourceLocation id = function.getId();
        if (!"true_ending".equals(id.getNamespace())) {
            return;
        }
        if ("load".equals(id.getPath()) || buildingbridges$activeTrueEnding == null) {
            buildingbridges$activeTrueEnding = EndDragonFightConfig.trueEnding();
        }
        if (!buildingbridges$activeTrueEnding) {
            buildingbridges$revokeReward(id.getPath(), source);
            cir.setReturnValue(0);
        }
    }

    @Unique
    private static void buildingbridges$revokeReward(String path, CommandSourceStack source) {
        String name;
        switch (path) {
            case "other/kill_dragon" -> name = "kill_dragon";
            case "other/teleport_end" -> name = "enter_the_end";
            case "respawning/place_end_crystal" -> name = "place_end_crystal_on_bedrock";
            default -> {
                return;
            }
        }
        if (source.getEntity() instanceof ServerPlayer player) {
            Advancement advancement = source.getServer().getAdvancements()
                    .getAdvancement(new ResourceLocation("true_ending", name));
            if (advancement != null) {
                ArrayList<String> done = new ArrayList<>();
                for (String criterion : player.getAdvancements().getOrStartProgress(advancement).getCompletedCriteria()) {
                    done.add(criterion);
                }
                for (String criterion : done) {
                    player.getAdvancements().revoke(advancement, criterion);
                }
            }
        }
    }
}
