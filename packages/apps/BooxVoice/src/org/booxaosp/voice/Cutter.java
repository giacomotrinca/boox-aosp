package org.booxaosp.voice;

/** Divides the sound where one takes a breath, in pieces short enough to be written while one speaks. */
final class Cutter {
    static final int RATE = 16000;
    private static final int FRAME = RATE * 30 / 1000;
    private static final int MIN = 5 * RATE, MAX = 13 * RATE;
    private static final int BREATH = RATE * 55 / 100, PAUSE = RATE * 14 / 10, PARAGRAPH = 2 * RATE;

    interface Out {
        /** Samples from the beginning, and whether a pause came before. */
        void piece(long from, long to, boolean starts);
    }

    private final Out mOut;
    private final short[] mFrame = new short[FRAME];
    private int mIn;
    private long mAt;
    private double mFloor = 1e4;
    private long mFrom = -1; // where the voice began
    private long mVoice; // where it was last heard
    private long mLastEnd = -PARAGRAPH;
    private long mQuietAt; // the quietest moment of the last seconds, where to cut someone who never stops
    private double mQuiet = Double.MAX_VALUE;

    Cutter(long at, Out out) {
        mAt = at;
        mLastEnd = at - PARAGRAPH;
        mOut = out;
    }

    void add(short[] pcm, int n) {
        for (int i = 0; i < n; i++) {
            mFrame[mIn++] = pcm[i];
            if (mIn == FRAME) {
                frame();
                mIn = 0;
            }
        }
    }

    private void frame() {
        double e = 0;
        for (short s : mFrame) e += (double) s * s;
        e /= FRAME;
        mAt += FRAME;
        // The noise of the room: falls at once, rises slowly
        mFloor = Math.max(30, e < mFloor ? 0.7 * mFloor + 0.3 * e : mFloor * 1.004);
        boolean voice = e > mFloor * 4;
        if (voice) {
            if (mFrom < 0) mFrom = Math.max(mLastEnd, mAt - FRAME - RATE * 3 / 10);
            mVoice = mAt;
        }
        if (mFrom < 0) return;
        long length = mAt - mFrom;
        if (length > MAX - 4 * RATE && e < mQuiet) {
            mQuiet = e;
            mQuietAt = mAt;
        }
        long silence = mAt - mVoice;
        if (silence >= PAUSE || silence >= BREATH && length >= MIN) cut(mVoice + RATE / 4);
        else if (length >= MAX) cut(mQuietAt);
    }

    private void cut(long to) {
        to = Math.min(to, mAt);
        if (to - mFrom >= RATE * 4 / 10) mOut.piece(mFrom, to, mFrom - mLastEnd >= PARAGRAPH);
        mLastEnd = to;
        // Cut within the voice: the rest begins there
        mFrom = mVoice > to ? to : -1;
        mQuiet = Double.MAX_VALUE;
    }

    /** What remains when the recording ends. */
    void end() {
        if (mFrom >= 0) cut(mAt);
        mFrom = -1;
    }
}
