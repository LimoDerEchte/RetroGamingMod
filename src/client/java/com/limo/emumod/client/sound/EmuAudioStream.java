package com.limo.emumod.client.sound;

import com.limo.emumod.client.mixin.ChannelAccessor;
import com.mojang.blaze3d.audio.Channel;
import net.minecraft.client.sounds.AudioStream;
import org.jspecify.annotations.NonNull;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;

import static com.limo.emumod.client.sound.EmuAudioFeed.CHUNK_SAMPLES;

@SuppressWarnings("resource")
public class EmuAudioStream implements AudioStream {
    private static final int SYNC_TOLERANCE = 2;

    private final EmuAudioFeed feed;
    private final AudioFormat format;

    private long next = -1;
    private int source;
    private boolean drifting = false;

    public EmuAudioStream(EmuAudioFeed feed, int sampleRate) {
        this.feed = feed;
        this.format = new AudioFormat(sampleRate, 16, 1, true, false);
    }

    @Override
    public @NonNull AudioFormat getFormat() {
        return format;
    }

    @Override
    public @NonNull ByteBuffer read(int size) {
        next = next < 0 ? feed.joinPosition() : Math.max(next, feed.oldest());
        short[] samples = feed.chunk(next++);
        ByteBuffer buffer = BufferUtils.createByteBuffer(samples.length * Short.BYTES);
        buffer.asShortBuffer().put(samples);
        return buffer;
    }

    public void sync(Channel channel) {
        source = ((ChannelAccessor) channel).emumod$source();
        int queued = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED) * CHUNK_SAMPLES;
        if(queued == 0)
            return;
        if(feed.leader() == null)
            feed.lead(this);
        if(feed.leader() == this)
            return;

        long difference = feed.leader().position() - position();
        boolean apart = Math.abs(difference) > SYNC_TOLERANCE;
        if(!apart || !drifting) {
            drifting = apart;
            return;
        }

        drifting = false;
        long offset = AL10.alGetSourcei(source, AL11.AL_SAMPLE_OFFSET) + difference;
        if(offset < 0)
            feed.lead(this);
        else
            AL10.alSourcei(source, AL11.AL_SAMPLE_OFFSET, (int) Math.min(offset, queued - 1));
    }

    public long position() {
        long start = (next - AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED)) * CHUNK_SAMPLES;
        return start + AL10.alGetSourcei(source, AL11.AL_SAMPLE_OFFSET);
    }

    @Override
    public void close() {
        if(feed.leader() == this)
            feed.lead(null);
    }
}
