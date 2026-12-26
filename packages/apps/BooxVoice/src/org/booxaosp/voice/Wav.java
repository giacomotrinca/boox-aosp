package org.booxaosp.voice;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Sound of 16000 samples a second: written while it comes, and read back in pieces. */
final class Wav implements Closeable {
    static final int HEAD = 44;
    private final RandomAccessFile mFile;
    private long mSamples;

    Wav(File f, boolean write) throws IOException {
        mFile = new RandomAccessFile(f, write ? "rw" : "r");
        if (write) head();
        else mSamples = Math.max(0, (mFile.length() - HEAD) / 2);
    }

    long samples() {
        return mSamples;
    }

    void write(short[] pcm, int n) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.asShortBuffer().put(pcm, 0, n);
        mFile.write(b.array());
        long before = mSamples;
        mSamples += n;
        // Every ten seconds the length is right, even if the tablet dies
        if (before / 160000 != mSamples / 160000) head();
    }

    short[] read(long from, long to) throws IOException {
        byte[] b = new byte[(int) Math.max(0, (to - from) * 2)];
        mFile.seek(HEAD + from * 2);
        int n = 0;
        for (int k; n < b.length && (k = mFile.read(b, n, b.length - n)) > 0;) n += k;
        short[] s = new short[n / 2];
        ByteBuffer.wrap(b, 0, n / 2 * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(s);
        return s;
    }

    private void head() throws IOException {
        ByteBuffer b = ByteBuffer.allocate(HEAD).order(ByteOrder.LITTLE_ENDIAN);
        int bytes = (int) (mSamples * 2);
        b.put("RIFF".getBytes()).putInt(36 + bytes).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(Cutter.RATE).putInt(Cutter.RATE * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(bytes);
        mFile.seek(0);
        mFile.write(b.array());
        mFile.seek(HEAD + mSamples * 2);
    }

    @Override
    public void close() throws IOException {
        if (mSamples > 0) try {
            head();
        } catch (IOException e) {
            // open for reading only
        }
        mFile.close();
    }
}
