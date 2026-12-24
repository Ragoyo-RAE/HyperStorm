package dev.ragoyo.hyperstorm;
import dev.ragoyo.hyperstorm.network.StormStatePayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
public final class HyperStorm implements ModInitializer {
 public static final Identifier SIREN_ID = Identifier.of("hyperstorm", "tornado_siren");
 public static final SoundEvent TORNADO_SIREN_SOUND = registerSound("tornado_siren");
 public static final SoundEvent STORM_WIND_SOUND = registerSound("storm_wind");
 public static final SoundEvent HEAVY_RAIN_SOUND = registerSound("heavy_rain");
 public static final SoundEvent DISTANT_THUNDER_SOUND = registerSound("distant_thunder");
 public static final SoundEvent THUNDER_CRACK_SOUND = registerSound("thunder_crack");
 public static final SoundEvent TORNADO_ROAR_SOUND = registerSound("tornado_roar");
 public static final Block TORNADO_SIREN =
     Registry.register(Registries.BLOCK, SIREN_ID,
         new TornadoSirenBlock(AbstractBlock.Settings.create()
             .strength(3.0f).sounds(BlockSoundGroup.METAL).nonOpaque()));
 public static final Item TORNADO_SIREN_ITEM =
     Registry.register(Registries.ITEM, SIREN_ID, new BlockItem(TORNADO_SIREN, new Item.Settings()));

 private static SoundEvent registerSound(String path) {
  Identifier id = Identifier.of("hyperstorm", path);
  return Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id));
 }

 @Override public void onInitialize() {
  ItemGroupEvents.modifyEntriesEvent(ItemGroups.REDSTONE)
      .register(entries -> entries.add(TORNADO_SIREN_ITEM));
  PayloadTypeRegistry.playS2C().register(StormStatePayload.ID, StormStatePayload.CODEC);
  StormController.registerCommands();
  ServerTickEvents.END_SERVER_TICK.register(StormController::tick);
  ServerLifecycleEvents.SERVER_STOPPING.register(StormController::reset);
  System.out.println("[HyperStorm] Storm simulation, warning sirens and audio events initialised.");
 }
}
