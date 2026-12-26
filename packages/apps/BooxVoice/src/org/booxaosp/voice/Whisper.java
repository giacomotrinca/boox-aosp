package org.booxaosp.voice;

import android.content.res.AssetManager;
import android.util.Log;

import java.nio.charset.StandardCharsets;

/** The models: "small" writes well, "base" is three times as fast, "speech" tells voices from noise. */
final class Whisper implements AutoCloseable {
    static {
        System.loadLibrary("booxvoice");
    }

    private final AssetManager mAssets;
    private final long[] mOpen = new long[2];
    private long mSpeech;

    Whisper(AssetManager assets) {
        mAssets = assets;
    }

    private long model(boolean good) {
        int i = good ? 1 : 0;
        if (mOpen[i] == 0) mOpen[i] = open(mAssets, good ? "small.bin" : "base.bin", false);
        if (mOpen[i] == 0) throw new IllegalStateException("Model not read");
        return mOpen[i];
    }

    void warm() {
        model(true);
    }

    boolean speaks(short[] pcm, int from, int n) {
        if (mSpeech == 0) mSpeech = open(mAssets, "speech.bin", true);
        if (mSpeech == 0) return true;
        int ms = speech(mSpeech, pcm, from, n);
        return ms < 0 || ms >= 250;
    }

    String guess(short[] pcm, int from, int n) {
        String l = language(model(false), pcm, from, Math.min(n, 16000 * 28));
        return l == null ? "it" : l;
    }

    /** @return null if it was stopped. */
    String write(short[] pcm, int from, int n, String language, String before, boolean good) {
        long start = System.currentTimeMillis();
        // The big cores: the small ones would only keep them waiting
        byte[] b = write(model(good), pcm, from, n, language, before, 4);
        if (Log.isLoggable("BooxVoice", Log.DEBUG)) {
            Log.d("BooxVoice", (good ? "small" : "base") + ": " + n / 16 + " ms of sound in " + (System.currentTimeMillis() - start) + " ms");
        }
        return b == null ? null : tidy(new String(b, StandardCharsets.UTF_8));
    }

    /** What whisper writes when there is little to hear: it comes from the subtitles it learnt from. */
    private static String tidy(String s) {
        s = s.replace("\uFFFD", "").replaceAll("\\s+", " ").trim();
        String low = s.toLowerCase(java.util.Locale.ROOT);
        if (low.contains("amara.org") || low.contains("qtss") || low.contains("thanks for watching")
                || low.contains("sottotitoli a cura") || low.contains("sottotitoli creati") || low.contains("grazie per aver guardato")) return "";
        return s.matches("[\\p{Punct}\\s…]*") ? "" : s;
    }

    @Override
    public void close() {
        for (int i = 0; i < 2; i++) if (mOpen[i] != 0) close(mOpen[i], false);
        if (mSpeech != 0) close(mSpeech, true);
        mOpen[0] = mOpen[1] = mSpeech = 0;
    }

    private static native long open(AssetManager assets, String name, boolean speech);
    private static native void close(long model, boolean speech);
    static native void stop(boolean stop);
    private static native int speech(long model, short[] pcm, int from, int n);
    private static native String language(long model, short[] pcm, int from, int n);
    private static native byte[] write(long model, short[] pcm, int from, int n, String language, String before, int threads);
}
