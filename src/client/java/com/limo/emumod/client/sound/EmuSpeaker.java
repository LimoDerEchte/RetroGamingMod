package com.limo.emumod.client.sound;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class EmuSpeaker {
    private final EmuAudioFeed feed;
    private final int sampleRate;
    private final List<EmuSpeakerOutlet> outlets = new CopyOnWriteArrayList<>();

    public EmuSpeaker(int id, int sampleRate) {
        this.feed = new EmuAudioFeed(id);
        this.sampleRate = sampleRate;
    }

    public void tick(List<SpeakerLocator.Spot> spots) {
        for(SpeakerLocator.Spot spot : spots) {
            EmuSpeakerOutlet outlet = find(spot);
            if(outlet == null) {
                outlet = new EmuSpeakerOutlet(spot.key(), feed, sampleRate);
                outlets.add(outlet);
            }
            outlet.tick(spot);
        }

        for(EmuSpeakerOutlet outlet : outlets) {
            if(spots.stream().noneMatch(spot -> spot.key().equals(outlet.key()))) {
                outlet.stop();
                outlets.remove(outlet);
            }
        }
    }

    public boolean has(SpeakerLocator.Spot spot) {
        return find(spot) != null;
    }

    private EmuSpeakerOutlet find(SpeakerLocator.Spot spot) {
        for(EmuSpeakerOutlet outlet : outlets) {
            if(outlet.key().equals(spot.key()))
                return outlet;
        }
        return null;
    }

    public void stop() {
        outlets.forEach(EmuSpeakerOutlet::stop);
        outlets.clear();
    }

    public void pump() {
        outlets.forEach(EmuSpeakerOutlet::pump);
    }
}
