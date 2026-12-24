package dev.ragoyo.hyperstorm.network;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
public record StormStatePayload(boolean stormActive, boolean tornadoActive,
 double stormX,double stormY,double stormZ,double tornadoX,double tornadoY,double tornadoZ,long worldTicks) implements CustomPayload {
 public static final Id<StormStatePayload> ID = new Id<>(Identifier.of("hyperstorm","storm_state"));
 public static final PacketCodec<RegistryByteBuf,StormStatePayload> CODEC = PacketCodec.of(StormStatePayload::write,StormStatePayload::new);
 private StormStatePayload(RegistryByteBuf b) { this(b.readBoolean(),b.readBoolean(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readVarLong()); }
 private void write(RegistryByteBuf b) { b.writeBoolean(stormActive); b.writeBoolean(tornadoActive); b.writeDouble(stormX); b.writeDouble(stormY); b.writeDouble(stormZ); b.writeDouble(tornadoX); b.writeDouble(tornadoY); b.writeDouble(tornadoZ); b.writeVarLong(worldTicks); }
 @Override public Id<? extends CustomPayload> getId() { return ID; }
}