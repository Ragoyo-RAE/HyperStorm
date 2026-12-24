package dev.ragoyo.hyperstorm.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Server snapshot for storm/tornado positions and the horizontal storm wind vector. */
public record StormStatePayload(
    boolean stormActive,
    boolean tornadoActive,
    double stormX,
    double stormY,
    double stormZ,
    double tornadoX,
    double tornadoY,
    double tornadoZ,
    float windX,
    float windZ,
    long worldTicks
) implements CustomPayload {
    public static final Id<StormStatePayload> ID =
        new Id<>(Identifier.of("hyperstorm", "storm_state"));

    public static final PacketCodec<RegistryByteBuf, StormStatePayload> CODEC =
        PacketCodec.of(StormStatePayload::write, StormStatePayload::new);

    private StormStatePayload(RegistryByteBuf buffer) {
        this(
            buffer.readBoolean(),
            buffer.readBoolean(),
            buffer.readDouble(),
            buffer.readDouble(),
            buffer.readDouble(),
            buffer.readDouble(),
            buffer.readDouble(),
            buffer.readDouble(),
            buffer.readFloat(),
            buffer.readFloat(),
            buffer.readVarLong()
        );
    }

    private void write(RegistryByteBuf buffer) {
        buffer.writeBoolean(stormActive);
        buffer.writeBoolean(tornadoActive);
        buffer.writeDouble(stormX);
        buffer.writeDouble(stormY);
        buffer.writeDouble(stormZ);
        buffer.writeDouble(tornadoX);
        buffer.writeDouble(tornadoY);
        buffer.writeDouble(tornadoZ);
        buffer.writeFloat(windX);
        buffer.writeFloat(windZ);
        buffer.writeVarLong(worldTicks);
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
