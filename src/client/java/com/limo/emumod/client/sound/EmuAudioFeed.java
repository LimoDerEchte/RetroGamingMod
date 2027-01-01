package com.limo.emumod.client.sound;

import com.limo.emumod.client.bridge.NativeClient;

public class EmuAudioFeed {
    public static final int CHUNK_SAMPLES = 960;
    private static final int QUEUED_CHUNKS = 4;
    private static final int HISTORY = 16;

    private final int id;
    private final short[][] chunks = new short[HISTORY][CHUNK_SAMPLES];
    private long head = 0;

    private EmuAudioStream leader;

    public EmuAudioFeed(int id) {
        this.id = id;
    }

    public long joinPosition() {
        return leader == null ? head : Math.max(0, head - QUEUED_CHUNKS);
    }

    public long oldest() {
        return Math.max(0, head - HISTORY);
    }

    public short[] chunk(long index) {
        short[] chunk = chunks[(int) (index % HISTORY)];
        if(index == head) {
            NativeClient.readAudio(id, chunk);
            head++;
        }
        return chunk;
    }

    public EmuAudioStream leader() {
        return leader;
    }

    public void lead(EmuAudioStream stream) {
        leader = stream;
    }
}
