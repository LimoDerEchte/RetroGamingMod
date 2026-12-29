package com.limo.emumod.client.sound;

import com.limo.emumod.client.bridge.NativeClient;
import net.minecraft.client.sounds.AudioStream;
import org.lwjgl.BufferUtils;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;

public class EmuAudioStream implements AudioStream {
    private static final int CHUNK_SAMPLES = 960;

    private final int id;
    private final AudioFormat format;
    private final short[] samples = new short[CHUNK_SAMPLES];

    public EmuAudioStream(int id, int sampleRate) {
        this.id = id;
        this.format = new AudioFormat(sampleRate, 16, 1, true, false);
    }

    @Override
    public AudioFormat getFormat() {
        return format;
    }

    @Override
    public ByteBuffer read(int size) {
        NativeClient.readAudio(id, samples);
        ByteBuffer buffer = BufferUtils.createByteBuffer(samples.length * Short.BYTES);
        buffer.asShortBuffer().put(samples);
        return buffer;
    }

    @Override
    public void close() { }
}
