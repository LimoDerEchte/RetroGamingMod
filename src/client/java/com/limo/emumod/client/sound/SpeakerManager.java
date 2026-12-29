package com.limo.emumod.client.sound;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.limo.emumod.client.EmuModClient.mc;

public class SpeakerManager {
    private static final int PUMP_INTERVAL_MS = 10;

    private static final Map<UUID, EmuSpeaker> speakers = new ConcurrentHashMap<>();

    public static void init() {
        SpeakerLocator.init();
        ClientTickEvents.END_CLIENT_TICK.register(_ -> tick());
        Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("EmuMod Audio").factory())
                .scheduleAtFixedRate(() -> speakers.values().forEach(EmuSpeaker::pump),
                        PUMP_INTERVAL_MS, PUMP_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    public static void register(UUID console, int id, int sampleRate) {
        unregister(console);
        speakers.put(console, new EmuSpeaker(id, sampleRate));
    }

    public static void unregister(UUID console) {
        EmuSpeaker speaker = speakers.remove(console);
        if(speaker != null)
            speaker.stop();
    }

    public static void clear() {
        speakers.values().forEach(EmuSpeaker::stop);
        speakers.clear();
    }

    private static void tick() {
        if(speakers.isEmpty() || mc.isPaused() || mc.level == null || mc.player == null)
            return;

        Vec3 listener = mc.gameRenderer.getMainCamera().position();
        Map<UUID, SpeakerLocator.Spot> spots = SpeakerLocator.locate(mc.level, mc.player, listener);
        speakers.forEach((console, speaker) -> speaker.tick(spots.get(console), listener));
    }
}
