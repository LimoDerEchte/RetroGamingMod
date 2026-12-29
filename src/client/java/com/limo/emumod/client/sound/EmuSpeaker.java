package com.limo.emumod.client.sound;

import com.limo.emumod.client.mixin.SoundEngineAccessor;
import com.limo.emumod.client.mixin.SoundManagerAccessor;
import com.mojang.blaze3d.audio.Channel;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.world.phys.Vec3;

import static com.limo.emumod.client.EmuModClient.mc;

public class EmuSpeaker {
    private static final double START_DISTANCE = 18;
    private static final double STOP_DISTANCE = 24;
    private static final int RETRY_TICKS = 20;

    private final int id;
    private final int sampleRate;
    private int retryDelay = 0;

    private EmuSoundInstance sound;
    private volatile ChannelAccess.ChannelHandle channel;

    public EmuSpeaker(int id, int sampleRate) {
        this.id = id;
        this.sampleRate = sampleRate;
    }

    public void tick(SpeakerLocator.Spot spot, Vec3 listener) {
        if(sound != null && !mc.getSoundManager().isActive(sound))
            stop();

        double range = sound == null ? START_DISTANCE : STOP_DISTANCE;
        if(spot == null || !spot.relative() && spot.pos().distanceToSqr(listener) > range * range) {
            stop();
            return;
        }

        if(sound == null)
            start(spot);
        else
            move(spot);
    }

    private void start(SpeakerLocator.Spot spot) {
        if(retryDelay > 0) {
            retryDelay--;
            return;
        }

        EmuSoundInstance instance = new EmuSoundInstance(id, sampleRate, spot);
        if(mc.getSoundManager().play(instance) == SoundEngine.PlayResult.NOT_STARTED) {
            retryDelay = RETRY_TICKS;
            return;
        }
        sound = instance;
        SoundEngine engine = ((SoundManagerAccessor) mc.getSoundManager()).emumod$soundEngine();
        channel = ((SoundEngineAccessor) engine).emumod$channels().get(instance);
    }

    private void move(SpeakerLocator.Spot spot) {
        ChannelAccess.ChannelHandle handle = channel;
        if(sound == null || handle == null)
            return;

        if(sound.isRelative() != spot.relative()) {
            handle.execute(source -> {
                source.setRelative(spot.relative());
                source.setSelfPosition(spot.pos());
            });
        }
        sound.moveTo(spot);
    }

    public void stop() {
        channel = null;
        if(sound != null)
            mc.getSoundManager().stop(sound);
        sound = null;
    }

    public void pump() {
        ChannelAccess.ChannelHandle handle = channel;
        if(handle != null)
            handle.execute(source -> refill(handle, source));
    }

    private void refill(ChannelAccess.ChannelHandle handle, Channel source) {
        if(channel != handle)
            return;
        source.updateStream();
        if(source.stopped())
            source.play();
    }
}
