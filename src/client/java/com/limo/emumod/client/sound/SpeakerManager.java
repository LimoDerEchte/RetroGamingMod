package com.limo.emumod.client.sound;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.limo.emumod.client.EmuModClient.mc;

public class SpeakerManager {
    private static final int PUMP_INTERVAL_MS = 10;
    private static final int MAX_OUTLETS = 6;
    private static final double START_DISTANCE = 18;
    private static final double STOP_DISTANCE = 24;

    private static final Map<UUID, EmuSpeaker> speakers = new ConcurrentHashMap<>();

    @SuppressWarnings("resource")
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

        Vec3 listener = mc.gameRenderer.mainCamera().position();
        Map<UUID, Set<SpeakerLocator.Spot>> spots = SpeakerLocator.locate(mc.level, mc.player);
        List<Candidate> candidates = new ArrayList<>();
        speakers.forEach((console, speaker) -> {
            for(SpeakerLocator.Spot spot : spots.getOrDefault(console, Set.of())) {
                double range = speaker.has(spot) ? STOP_DISTANCE : START_DISTANCE;
                double distance = spot.relative() ? 0 : spot.pos().distanceTo(listener);
                if(distance <= range)
                    candidates.add(new Candidate(speaker, spot, distance / range));
            }
        });
        candidates.sort(Comparator.comparingDouble(Candidate::priority));

        List<Candidate> audible = candidates.subList(0, Math.min(MAX_OUTLETS, candidates.size()));
        for(EmuSpeaker speaker : speakers.values())
            speaker.tick(audible.stream().filter(c -> c.speaker() == speaker).map(Candidate::spot).toList());
    }

    private record Candidate(EmuSpeaker speaker, SpeakerLocator.Spot spot, double priority) { }
}
