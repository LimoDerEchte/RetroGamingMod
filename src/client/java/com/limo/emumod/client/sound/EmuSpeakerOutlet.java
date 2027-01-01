package com.limo.emumod.client.sound;

import com.limo.emumod.client.mixin.SoundEngineAccessor;
import com.limo.emumod.client.mixin.SoundManagerAccessor;
import com.mojang.blaze3d.audio.Channel;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;

import static com.limo.emumod.client.EmuModClient.mc;

public class EmuSpeakerOutlet {
    private static final int RETRY_TICKS = 20;

    private final Object key;
    private final EmuAudioFeed feed;
    private final int sampleRate;
    private int retryDelay = 0;

    private EmuSoundInstance sound;
    private EmuAudioStream stream;
    private volatile ChannelAccess.ChannelHandle channel;

    public EmuSpeakerOutlet(Object key, EmuAudioFeed feed, int sampleRate) {
        this.key = key;
        this.feed = feed;
        this.sampleRate = sampleRate;
    }

    public Object key() {
        return key;
    }

    public void tick(SpeakerLocator.Spot spot) {
        if(sound != null && !mc.getSoundManager().isActive(sound))
            stop();

        if(sound == null)
            start(spot);
        else
            sound.moveTo(spot);
    }

    private void start(SpeakerLocator.Spot spot) {
        if(retryDelay > 0) {
            retryDelay--;
            return;
        }

        EmuAudioStream audio = new EmuAudioStream(feed, sampleRate);
        EmuSoundInstance instance = new EmuSoundInstance(audio, spot);
        if(mc.getSoundManager().play(instance) == SoundEngine.PlayResult.NOT_STARTED) {
            retryDelay = RETRY_TICKS;
            return;
        }
        sound = instance;
        stream = audio;
        SoundEngine engine = ((SoundManagerAccessor) mc.getSoundManager()).emumod$soundEngine();
        channel = ((SoundEngineAccessor) engine).emumod$channels().get(instance);
    }

    public void stop() {
        channel = null;
        if(sound != null)
            mc.getSoundManager().stop(sound);
        sound = null;
    }

    public void pump() {
        ChannelAccess.ChannelHandle handle = channel;
        EmuAudioStream audio = stream;
        if(handle != null)
            handle.execute(source -> refill(handle, source, audio));
    }

    private void refill(ChannelAccess.ChannelHandle handle, Channel source, EmuAudioStream audio) {
        if(channel != handle)
            return;
        source.updateStream();
        if(source.stopped())
            source.play();
        audio.sync(source);
    }
}
