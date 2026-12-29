package com.limo.emumod.client.sound;

import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

import java.util.concurrent.CompletableFuture;

public class EmuSoundInstance extends AbstractSoundInstance implements TickableSoundInstance {
    private static final Identifier SOUND = Identifier.fromNamespaceAndPath("emumod", "console");

    private final int id;
    private final int sampleRate;

    public EmuSoundInstance(int id, int sampleRate, SpeakerLocator.Spot spot) {
        super(SOUND, SoundSource.RECORDS, SoundInstance.createUnseededRandom());
        this.id = id;
        this.sampleRate = sampleRate;
        moveTo(spot);
    }

    public void moveTo(SpeakerLocator.Spot spot) {
        x = spot.pos().x;
        y = spot.pos().y;
        z = spot.pos().z;
        relative = spot.relative();
    }

    @Override
    public CompletableFuture<AudioStream> getAudioStream(SoundBufferLibrary library, Identifier id, boolean repeatInstantly) {
        return CompletableFuture.completedFuture(new EmuAudioStream(this.id, sampleRate));
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public boolean isStopped() {
        return false;
    }

    @Override
    public void tick() { }
}
