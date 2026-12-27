package dev.cursedarts.core;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;

/** Частица CE с цветом владельца. */
public record CEOptions(ParticleType<CEOptions> type, int color) implements ParticleOptions {
    @SuppressWarnings("deprecation")
    public static final ParticleOptions.Deserializer<CEOptions> DESERIALIZER = new ParticleOptions.Deserializer<CEOptions>() {
        @Override
        public CEOptions fromCommand(ParticleType<CEOptions> type, StringReader reader) throws CommandSyntaxException {
            reader.expect(' ');
            return new CEOptions(type, reader.readInt());
        }

        @Override
        public CEOptions fromNetwork(ParticleType<CEOptions> type, FriendlyByteBuf buf) {
            return new CEOptions(type, buf.readInt());
        }
    };

    @Override
    public ParticleType<CEOptions> getType() { return type; }

    @Override
    public void writeToNetwork(FriendlyByteBuf buf) { buf.writeInt(color); }

    @Override
    public String writeToString() { return BuiltInRegistries.PARTICLE_TYPE.getKey(type) + " " + color; }
}
