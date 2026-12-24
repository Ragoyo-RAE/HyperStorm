package dev.ragoyo.hyperstorm.client;

import dev.ragoyo.hyperstorm.HyperStorm;
import net.minecraft.client.MinecraftClient;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.concurrent.ThreadLocalRandom;

/** Client-side weather soundscape with proximity and intensity-aware mixing. */
public final class StormAudioController {
    private static int windDelay;
    private static int rainDelay;
    private static int distantThunderDelay;
    private static int closeThunderDelay;
    private static int tornadoRoarDelay;

    private StormAudioController() {}

    public static void tick(MinecraftClient client) {
        if (client.world == null || client.player == null) {
            reset();
            return;
        }

        Vec3d player = client.player.getPos();
        ThreadLocalRandom random = ThreadLocalRandom.current();

        if (ClientStormState.storm()) {
            Vec3d storm = ClientStormState.stormPos();
            double stormDistance = player.distanceTo(storm);
            float proximity = 1.0f - MathHelper.clamp((float)stormDistance / 420.0f, 0.0f, 1.0f);
            float organisation = Math.max(ClientStormState.mesocycloneRotation(),
                ClientStormState.lifecycleProgress() * 0.55f);
            float windStrength = MathHelper.clamp(ClientStormState.windSpeedMph() / 180.0f, 0.15f, 1.0f);
            float stormStrength = 0.32f + 0.68f * organisation;

            if (windDelay-- <= 0 && proximity > 0.015f) {
                float volume = proximity * (0.22f + 0.43f * windStrength);
                play(client, HyperStorm.STORM_WIND_SOUND, volume,
                    0.94f + random.nextFloat() * 0.12f);
                // Start the next ambience bed before the previous ~9-second clip ends,
                // keeping a small overlap instead of leaving audible gaps.
                windDelay = 150 + random.nextInt(20);
            }

            if (rainDelay-- <= 0 && proximity > 0.025f) {
                float rainRange = 1.0f - MathHelper.clamp((float)stormDistance / 260.0f, 0.0f, 1.0f);
                float volume = rainRange * (0.16f + 0.42f * stormStrength);
                if (volume > 0.025f) {
                    play(client, HyperStorm.HEAVY_RAIN_SOUND, volume,
                        0.96f + random.nextFloat() * 0.08f);
                }
                rainDelay = 150 + random.nextInt(20);
            }

            if (distantThunderDelay-- <= 0 && proximity > 0.04f) {
                float volume = 0.10f + proximity * (0.12f + 0.18f * stormStrength);
                play(client, HyperStorm.DISTANT_THUNDER_SOUND, volume,
                    0.88f + random.nextFloat() * 0.22f);
                distantThunderDelay = 220 + random.nextInt(180);
            }

            if (closeThunderDelay-- <= 0 && stormDistance < 145.0) {
                float close = 1.0f - (float)(stormDistance / 145.0);
                float volume = 0.34f + close * 0.72f;
                play(client, HyperStorm.THUNDER_CRACK_SOUND, volume,
                    0.92f + random.nextFloat() * 0.16f);
                closeThunderDelay = 300 + random.nextInt(260);
            }
        } else {
            windDelay = 0;
            rainDelay = 0;
            distantThunderDelay = 0;
            closeThunderDelay = 0;
        }

        if (ClientStormState.tornado()) {
            Vec3d tornado = ClientStormState.tornadoPos();
            double tornadoDistance = player.distanceTo(tornado);
            if (tornadoRoarDelay-- <= 0 && tornadoDistance < 285.0) {
                float near = 1.0f - MathHelper.clamp((float)tornadoDistance / 285.0f, 0.0f, 1.0f);
                float efGain = 0.55f + ClientStormState.efScale() * 0.09f;
                float volume = (0.18f + near * 0.78f) * efGain;
                play(client, HyperStorm.TORNADO_ROAR_SOUND, volume,
                    0.92f + random.nextFloat() * 0.16f);
                tornadoRoarDelay = 150 + random.nextInt(20);
            }
        } else {
            tornadoRoarDelay = 0;
        }
    }

    private static void play(MinecraftClient client, SoundEvent sound, float volume, float pitch) {
        if (client.world == null || client.player == null || volume <= 0.01f) return;
        client.world.playSound(null,
            client.player.getX(), client.player.getY(), client.player.getZ(),
            sound, SoundCategory.WEATHER, MathHelper.clamp(volume, 0.0f, 1.0f), pitch);
    }

    public static void reset() {
        windDelay = 0;
        rainDelay = 0;
        distantThunderDelay = 0;
        closeThunderDelay = 0;
        tornadoRoarDelay = 0;
    }
}
