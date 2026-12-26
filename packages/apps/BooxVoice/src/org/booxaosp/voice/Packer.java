package org.booxaosp.voice;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** From the plain sound, 115 MB an hour, to AAC: 14 MB. */
final class Packer {
    static void pack(File wav, File to) throws IOException {
        File next = new File(to.getPath() + ".new");
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, Cutter.RATE, 1);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 32000);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        MediaCodec c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        MediaMuxer m = new MediaMuxer(next.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try (RandomAccessFile in = new RandomAccessFile(wav, "r")) {
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            c.start();
            in.seek(Wav.HEAD);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            byte[] buf = new byte[4096];
            long samples = 0;
            int track = -1;
            boolean end = false;
            while (true) {
                int i = end ? -1 : c.dequeueInputBuffer(10000);
                if (i >= 0) {
                    ByteBuffer b = c.getInputBuffer(i);
                    int n = in.read(buf, 0, Math.min(buf.length, b.capacity()));
                    end = n <= 0;
                    if (!end) b.put(buf, 0, n);
                    c.queueInputBuffer(i, 0, Math.max(0, n), samples * 1000000 / Cutter.RATE, end ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    samples += Math.max(0, n) / 2;
                }
                int o = c.dequeueOutputBuffer(info, end ? 10000 : 0);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = m.addTrack(c.getOutputFormat());
                    m.start();
                } else if (o >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) m.writeSampleData(track, c.getOutputBuffer(o), info);
                    c.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            m.stop();
        } finally {
            c.release();
            m.release();
        }
        if (!next.renameTo(to)) throw new IOException("Not written: " + to);
    }

    /** Back to plain sound, to write it again. */
    static void unpack(File from, File wav) throws IOException {
        File next = new File(wav.getPath() + ".new");
        next.delete();
        MediaExtractor in = new MediaExtractor();
        MediaCodec c = null;
        try (Wav out = new Wav(next, true)) {
            in.setDataSource(from.getPath());
            in.selectTrack(0);
            MediaFormat f = in.getTrackFormat(0);
            c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
            c.configure(f, null, null, 0);
            c.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean end = false;
            while (true) {
                int i = end ? -1 : c.dequeueInputBuffer(10000);
                if (i >= 0) {
                    int n = in.readSampleData(c.getInputBuffer(i), 0);
                    end = n < 0;
                    c.queueInputBuffer(i, 0, Math.max(0, n), Math.max(0, in.getSampleTime()), end ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    in.advance();
                }
                int o = c.dequeueOutputBuffer(info, end ? 10000 : 0);
                if (o < 0) continue;
                short[] pcm = new short[info.size / 2];
                ByteBuffer b = c.getOutputBuffer(o);
                b.position(info.offset);
                b.order(ByteOrder.nativeOrder()).asShortBuffer().get(pcm);
                out.write(pcm, pcm.length);
                c.releaseOutputBuffer(o, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
        } finally {
            if (c != null) c.release();
            in.release();
        }
        if (!next.renameTo(wav)) throw new IOException("Not written: " + wav);
    }

    private Packer() {}
}
