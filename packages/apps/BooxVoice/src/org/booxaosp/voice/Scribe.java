package org.booxaosp.voice;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.util.Log;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Records and writes, also with the screen off. One thread listens, another writes what it can. */
public class Scribe extends Service {
    private static final String TAG = "BooxVoice";
    private static final int LATE = 45 * Cutter.RATE; // sound waiting to be written: time to hurry
    private static final int LONG = 28 * Cutter.RATE;
    private static final int TRIES = 3;

    private static final class Piece {
        final Take take;
        final long from;
        long to;
        final boolean starts;

        Piece(Take take, long from, long to, boolean starts) {
            this.take = take;
            this.from = from;
            this.to = to;
            this.starts = starts;
        }
    }

    // One recording at a time, and one text at a time: the screen asks here
    private static Scribe sLive;
    private static Runnable sWatcher;
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private volatile Take mTake; // being recorded, or null
    private volatile boolean mPaused;
    private volatile boolean mListening;
    private volatile boolean mLost; // the microphone went away
    private volatile boolean mDeaf; // it is there, but gives silence
    private int mFailed; // times the writer did not even begin
    private volatile Take mWriting; // whose text is being written
    private volatile float mDone; // of the text to write again, 0..1
    private final ArrayDeque<Piece> mWaiting = new ArrayDeque<>();
    private final List<Take> mToFinish = new ArrayList<>();
    private Thread mEar;
    private Thread mHand;
    private PowerManager.WakeLock mAwake;

    // ---- What the screen asks

    static void watch(Runnable r) {
        sWatcher = r;
    }

    static Take recording() {
        return sLive == null ? null : sLive.mTake;
    }

    static boolean paused() {
        return sLive != null && sLive.mPaused;
    }

    /** From 0 to 1 while the text is written again; below 0 when there is nothing to do. */
    static float progress(Take t) {
        if (sLeft.contains(t)) return 0;
        return sLive == null || sLive.mWriting != t || t == null || sLive.mTake == t ? waits(t) ? 0 : -1 : sLive.mDone;
    }

    private static boolean waits(Take t) {
        if (sLive == null) return false;
        synchronized (sLive.mToFinish) {
            return sLive.mToFinish.contains(t);
        }
    }

    /** Whether something said is not written yet. */
    static boolean behind() {
        if (sLive == null) return false;
        synchronized (sLive.mWaiting) {
            return !sLive.mWaiting.isEmpty() || sLive.mTake != null && sLive.mWriting == sLive.mTake;
        }
    }

    /** The one in memory, if it is being worked on: there must not be two copies. */
    static Take shared(Take t) {
        for (Take x : sLeft) if (x.id.equals(t.id)) return x;
        if (sLive == null) return t;
        if (sLive.mTake != null && sLive.mTake.id.equals(t.id)) return sLive.mTake;
        Take w = sLive.mWriting;
        if (w != null && w.id.equals(t.id)) return w;
        synchronized (sLive.mToFinish) {
            for (Take x : sLive.mToFinish) if (x.id.equals(t.id)) return x;
        }
        return t;
    }

    /** Whether this sound is being made now: its page may not be there yet. */
    static boolean working(String id) {
        Take next = sNext, live = recording();
        return next != null && next.id.equals(id) || live != null && live.id.equals(id);
    }

    /** Another application has taken the microphone: what is said is not heard. */
    static boolean deaf() {
        return sLive != null && sLive.mDeaf;
    }

    static void record(Context c, Take t) {
        sNext = t;
        c.startForegroundService(new Intent(c, Scribe.class));
    }

    /** Writes what was left behind: the tablet went off, or the language was another. */
    static void finish(Context c, Take t) {
        if (sLive != null) {
            sLive.toFinish(t);
            return;
        }
        sLeft.add(t);
        c.startForegroundService(new Intent(c, Scribe.class));
    }

    static void pause(boolean pause) {
        if (sLive == null) return;
        sLive.mPaused = pause;
        changed();
    }

    static void mark() {
        Take t = recording();
        if (t == null) return;
        synchronized (t) {
            t.marks.add(t.length);
        }
        changed();
    }

    static void stop() {
        if (sLive != null) sLive.mListening = false;
    }

    static void delete(Take t) {
        t.delete();
        sLeft.remove(t);
        if (sLive == null) return;
        synchronized (sLive.mToFinish) {
            sLive.mToFinish.remove(t);
        }
        if (sLive.mWriting == t) Whisper.stop(true);
    }

    private static Take sNext;
    private static final List<Take> sLeft = new ArrayList<>();
    private int mStart; // the last request

    private static void changed() {
        UI.post(() -> { if (sWatcher != null) sWatcher.run(); });
    }

    // ---- The service

    @Override
    public void onCreate() {
        super.onCreate();
        sLive = this;
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("voice", getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW));
        mAwake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BooxVoice:record");
        mAwake.acquire();
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        mStart = id;
        startForeground(1, note());
        for (Take t : sLeft) toFinish(t);
        sLeft.clear();
        Take next = sNext;
        sNext = null;
        if (next != null && mTake == null) begin(next);
        write();
        return START_NOT_STICKY;
    }

    private Notification note() {
        Take t = mTake;
        return new Notification.Builder(this, "voice").setSmallIcon(R.drawable.ic_mic)
                .setContentTitle(t == null ? getString(R.string.writing) : getString(R.string.recording))
                .setContentText(t == null ? "" : t.title).setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), 0)).build();
    }

    private void toFinish(Take t) {
        synchronized (mToFinish) {
            if (!mToFinish.contains(t)) mToFinish.add(t);
            mToFinish.notifyAll();
        }
        synchronized (mWaiting) {
            mWaiting.notifyAll();
        }
        changed();
    }

    private void begin(Take t) {
        mTake = t;
        mPaused = false;
        mListening = true;
        mLost = false;
        t.save();
        mEar = new Thread(() -> listen(t), "ear");
        mEar.start();
    }

    private void listen(Take t) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
        int min = AudioRecord.getMinBufferSize(Cutter.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        // Meant for this: no filters that spoil the words
        AudioRecord r = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Cutter.RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, Cutter.RATE * 4));
        Cutter cut = new Cutter(0, (from, to, starts) -> piece(new Piece(t, from, to, starts)));
        short[] buf = new short[Cutter.RATE / 10];
        double peak = 0;
        try (Wav wav = new Wav(t.wav(), true)) {
            r.startRecording();
            while (mListening) {
                int n = r.read(buf, 0, buf.length);
                if (n < 0) {
                    mLost = true;
                    break;
                }
                if (mPaused) continue;
                wav.write(buf, n);
                cut.add(buf, n);
                double e = 0;
                for (int i = 0; i < n; i++) e += (double) buf[i] * buf[i];
                peak = Math.max(peak, Math.sqrt(e / Math.max(1, n)));
                int before = t.length / 1000;
                synchronized (t) {
                    t.length = (int) (wav.samples() / 16);
                    if (t.length / 1000 != before) t.levels.append(level(peak));
                }
                if (t.length / 1000 != before) {
                    peak = 0;
                    AudioRecordingConfiguration now = r.getActiveRecordingConfiguration();
                    mDeaf = now != null && now.isClientSilenced();
                    changed();
                }
            }
        } catch (IOException | IllegalStateException e) {
            Log.e(TAG, "Recording interrupted", e);
            mLost = true;
        } finally {
            r.release();
            cut.end();
        }
        mDeaf = false;
        mTake = null;
        toFinish(t);
        UI.post(() -> { if (sLive == this) startForeground(1, note()); });
    }

    /** From a whisper to a shout, in ten steps. */
    static char level(double rms) {
        double db = 20 * Math.log10(Math.max(1, rms) / 32768);
        return (char) ('0' + Math.max(0, Math.min(9, (int) Math.round((db + 62) / 5))));
    }

    private void piece(Piece p) {
        synchronized (mWaiting) {
            mWaiting.add(p);
            mWaiting.notifyAll();
        }
    }

    // ---- The thread that writes

    private void write() {
        if (mHand != null) return;
        mHand = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + 2);
            try (Whisper w = new Whisper(getAssets())) {
                w.warm();
                mFailed = 0;
                while (work(w)) { /* there is more */ }
            } catch (RuntimeException | LinkageError e) {
                Log.e(TAG, "Not written", e);
                mFailed++;
            }
            UI.post(() -> {
                mHand = null;
                boolean more;
                synchronized (mToFinish) {
                    // The sound stays: it will be tried again when the application is opened
                    if (mFailed >= TRIES) mToFinish.clear();
                    more = !mToFinish.isEmpty();
                }
                if (more || mTake != null) UI.postDelayed(this::write, mFailed == 0 ? 0 : 5000);
                else if (stopSelfResult(mStart)) { // otherwise a new request is on its way
                    sLive = null;
                    mAwake.release();
                    stopForeground(true);
                    changed();
                }
            });
        }, "hand");
        mHand.start();
    }

    /** One piece of what is being said; when nobody speaks any more, what is left of the rest. */
    private boolean work(Whisper w) {
        Take live;
        Piece p = null;
        boolean good = true;
        synchronized (mWaiting) {
            live = mTake;
            if (mWaiting.isEmpty() && live != null) {
                try {
                    mWaiting.wait(2000);
                } catch (InterruptedException e) {
                    return false;
                }
            }
            if (!mWaiting.isEmpty()) {
                p = mWaiting.poll();
                long late = 0;
                for (Piece x : mWaiting) late += x.to - x.from;
                // Longer pieces cost less, if one is behind
                while (late > LATE / 3 && !mWaiting.isEmpty() && mWaiting.peek().take == p.take && !mWaiting.peek().starts
                        && mWaiting.peek().to - p.from < LONG) {
                    p.to = mWaiting.poll().to;
                }
                good = late < LATE;
            }
        }
        if (p != null) {
            Take t = p.take;
            mWriting = t;
            changed();
            Whisper.stop(false);
            try (Wav wav = new Wav(t.wav(), false)) {
                piece(w, p, wav, good);
            } catch (IOException | RuntimeException e) {
                Log.e(TAG, "Left for later", e);
                Take.Bit hole = new Take.Bit(); // a draft without words: complete() writes it
                hole.from = (int) (p.from / 16);
                hole.to = (int) (p.to / 16);
                hole.text = "";
                hole.starts = p.starts;
                hole.draft = true;
                if (!t.deleted) t.add(hole);
            }
            mWriting = null;
            changed();
            return true;
        }
        if (live != null) return true;
        Take t;
        synchronized (mToFinish) {
            t = mToFinish.isEmpty() ? null : mToFinish.get(0);
        }
        if (t == null) return false;
        mWriting = t;
        mDone = 0;
        boolean failed = false;
        try {
            complete(w, t);
        } catch (IOException | RuntimeException e) {
            if (!t.deleted) Log.e(TAG, "Not finished", e);
            failed = true; // not to try for ever: again when the application is opened
            t.save();
        }
        synchronized (mToFinish) {
            if (failed || t.done || t.deleted) mToFinish.remove(t);
        }
        mWriting = null;
        changed();
        return true;
    }

    private void piece(Whisper w, Piece p, Wav wav, boolean good) throws IOException {
        Take t = p.take;
        if (!t.corrected((int) (p.from / 16), (int) (p.to / 16))) {
            Take.Bit b = bit(w, t, wav, p.from, p.to, good);
            if (t.deleted) return;
            if (b != null) {
                b.starts = p.starts;
                t.add(b);
            }
        }
        synchronized (t) {
            t.written = (int) (p.to / 16);
        }
        t.save();
    }

    private Take.Bit bit(Whisper w, Take t, Wav wav, long from, long to, boolean good) throws IOException {
        short[] pcm = wav.read(from, to);
        if (pcm.length < Cutter.RATE / 4 || !w.speaks(pcm, 0, pcm.length)) return null;
        String before = "";
        synchronized (t) { // the last words help with the next ones
            for (Take.Bit b : t.bits) if (b.to <= from / 16 && b.to > from / 16 - 20_000) before = b.text;
        }
        if (before.length() > 160) before = before.substring(before.indexOf(' ', before.length() - 160) + 1);
        String language = t.language.equals("auto") ? w.guess(pcm, 0, pcm.length) : t.language;
        if (t.language.equals("auto")) before = "";
        String s = w.write(pcm, 0, pcm.length, language, before, good);
        if (s == null) throw new IOException("Interrupted"); // not the same as silence
        Take.Bit b = new Take.Bit();
        b.from = (int) (from / 16);
        b.to = (int) (to / 16);
        b.text = s;
        b.draft = !good;
        return b;
    }

    /** Writes the pieces that are missing, and better those written in a hurry; then packs the sound. */
    private void complete(Whisper w, Take t) throws IOException {
        Whisper.stop(false);
        if (!t.wav().exists()) {
            if (!t.packed().exists()) {
                t.done = true;
                t.save();
                return;
            }
            Packer.unpack(t.packed(), t.wav());
        }
        try (Wav wav = new Wav(t.wav(), false)) {
            synchronized (t) {
                t.length = Math.max(t.length, (int) (wav.samples() / 16));
            }
            for (int s = t.levels.length(); s < wav.samples() / Cutter.RATE; s++) { // lost with the tablet off
                double peak = 0;
                for (int k = 0; k < 10; k++) {
                    double e = 0;
                    short[] b = wav.read((s * 10L + k) * Cutter.RATE / 10, (s * 10L + k + 1) * Cutter.RATE / 10);
                    for (short x : b) e += (double) x * x;
                    peak = Math.max(peak, Math.sqrt(e / Math.max(1, b.length)));
                }
                synchronized (t) {
                    t.levels.append(level(peak));
                }
            }
            List<Piece> todo = new ArrayList<>();
            long from = t.written * 16L;
            if (wav.samples() - from > Cutter.RATE / 2) { // the tablet went off, or all is to be written again
                Cutter cut = new Cutter(from, (a, b, starts) -> todo.add(new Piece(t, a, b, starts)));
                for (long at = from; at < wav.samples(); at += Cutter.RATE) {
                    short[] s = wav.read(at, Math.min(wav.samples(), at + Cutter.RATE));
                    cut.add(s, s.length);
                }
                cut.end();
            }
            List<Take.Bit> drafts = new ArrayList<>();
            synchronized (t) {
                for (Take.Bit b : t.bits) if (b.draft && !b.mine) drafts.add(b);
            }
            int all = todo.size() + drafts.size();
            int n = 0;
            for (Take.Bit d : drafts) {
                Take.Bit b = bit(w, t, wav, d.from * 16L, d.to * 16L, true);
                if (leave(t)) return;
                synchronized (t) {
                    d.text = b == null ? "" : b.text;
                    d.draft = false;
                }
                step(t, ++n, all);
            }
            for (Piece p : todo) {
                piece(w, p, wav, true);
                if (leave(t)) return;
                step(t, ++n, all);
            }
        }
        if (!t.packed().exists()) Packer.pack(t.wav(), t.packed());
        if (t.deleted) {
            t.delete();
            return;
        }
        t.done = true;
        t.written = t.length;
        t.save();
        t.wav().delete();
    }

    private void step(Take t, int n, int all) {
        mDone = n / (float) all;
        t.save();
        changed();
    }

    /** A new recording comes first; one that was deleted is not touched any more. */
    private boolean leave(Take t) {
        return mTake != null || t.deleted;
    }

    static boolean lost() {
        return sLive != null && sLive.mLost;
    }

    @Override
    public void onDestroy() {
        mListening = false;
        if (sLive == this) sLive = null;
        if (mAwake.isHeld()) mAwake.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
