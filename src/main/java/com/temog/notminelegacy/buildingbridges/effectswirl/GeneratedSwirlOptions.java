package com.temog.notminelegacy.buildingbridges.effectswirl;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesParticles;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Objects;

/**
 * Per-spawn identity, fallback tint, and ambience for a generated effect swirl.
 *
 * <p>Color range handling is intentionally asymmetric. Constructor, command, and packet ingress
 * mask to 24-bit RGB because those paths must remain robust against signed or oversized integer
 * carriers. Codec decoding uses {@link Codec#intRange(int, int)} and therefore rejects invalid
 * persisted data instead of silently repairing it.
 *
 * <p>The command grammar is deliberately effect-id-only. Brigadier supplies the reader positioned
 * before the leading space, which is consumed exactly like {@code DustParticleOptions}; color is
 * then derived from the registered effect and ambience defaults to false so the following token
 * remains the particle command's first coordinate.
 */
public final class GeneratedSwirlOptions implements ParticleOptions {
    public static final Codec<GeneratedSwirlOptions> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    ResourceLocation.CODEC.fieldOf("effect_id")
                            .forGetter(GeneratedSwirlOptions::effectId),
                    Codec.intRange(0, 0xFFFFFF).fieldOf("color")
                            .forGetter(GeneratedSwirlOptions::color),
                    Codec.BOOL.fieldOf("ambient")
                            .forGetter(GeneratedSwirlOptions::ambient)
            ).apply(instance, GeneratedSwirlOptions::new));

    @SuppressWarnings("deprecation")
    public static final ParticleOptions.Deserializer<GeneratedSwirlOptions> DESERIALIZER =
            new ParticleOptions.Deserializer<>() {
                @Override
                public GeneratedSwirlOptions fromCommand(
                        ParticleType<GeneratedSwirlOptions> type, StringReader reader)
                        throws CommandSyntaxException {
                    reader.expect(' ');
                    ResourceLocation effectId = ResourceLocation.read(reader);
                    MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(effectId);
                    int color = effect == null ? 0xFFFFFF : effect.getColor();
                    return new GeneratedSwirlOptions(effectId, color, false);
                }

                @Override
                public GeneratedSwirlOptions fromNetwork(
                        ParticleType<GeneratedSwirlOptions> type, FriendlyByteBuf buffer) {
                    return new GeneratedSwirlOptions(
                            buffer.readResourceLocation(),
                            buffer.readVarInt(),
                            buffer.readBoolean());
                }
            };

    private final ResourceLocation effectId;
    private final int color;
    private final boolean ambient;

    public GeneratedSwirlOptions(ResourceLocation effectId, int color, boolean ambient) {
        this.effectId = Objects.requireNonNull(effectId, "effectId");
        this.color = color & 0xFFFFFF;
        this.ambient = ambient;
    }

    public ResourceLocation effectId() {
        return this.effectId;
    }

    public int color() {
        return this.color;
    }

    public boolean ambient() {
        return this.ambient;
    }

    @Override
    public ParticleType<GeneratedSwirlOptions> getType() {
        return BuildingBridgesParticles.GENERATED_EFFECT_SWIRL.get();
    }

    @Override
    public void writeToNetwork(FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(this.effectId);
        buffer.writeVarInt(this.color);
        buffer.writeBoolean(this.ambient);
    }

    @Override
    public String writeToString() {
        return BuildingBridges.MODID + ":generated_effect_swirl " + this.effectId;
    }
}
