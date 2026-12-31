package com.me.jarvis;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import com.k2fsa.sherpa.onnx.*;
import java.io.*;

/** Microphone, voiceprint and speech-to-text. Everything runs on the phone. */
class Voice {
    static final int RATE = 16000;

    static String asset(Context c, String name) throws IOException {
        File out = new File(c.getFilesDir(), name);
        if (!out.exists()) {
            File tmp = new File(c.getFilesDir(), name + ".tmp");
            try (InputStream in = c.getAssets().open(name); OutputStream os = new FileOutputStream(tmp)) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) os.write(buf, 0, n);
            }
            if (!tmp.renameTo(out)) throw new IOException("Could not save " + name);
        }
        return out.getAbsolutePath();
    }

    static SpeakerEmbeddingExtractor speaker(Context c) throws IOException {
        return new SpeakerEmbeddingExtractor(SpeakerEmbeddingExtractorConfig.builder()
                .setModel(asset(c, "speaker.onnx")).setNumThreads(2).build());
    }

    static OfflineRecognizer recognizer(Context c) throws IOException {
        OfflineWhisperModelConfig whisper = OfflineWhisperModelConfig.builder()
                .setEncoder(asset(c, "encoder.onnx")).setDecoder(asset(c, "decoder.onnx")).build();
        OfflineModelConfig model = OfflineModelConfig.builder()
                .setWhisper(whisper).setTokens(asset(c, "tokens.txt")).setNumThreads(2).build();
        return new OfflineRecognizer(OfflineRecognizerConfig.builder().setOfflineModelConfig(model).build());
    }

    static float[] embed(SpeakerEmbeddingExtractor e, float[] audio) {
        OnlineStream s = e.createStream();
        s.acceptWaveform(audio, RATE);
        s.inputFinished();
        float[] v = e.isReady(s) ? e.compute(s) : null;
        s.release();
        return v;
    }

    static float similarity(float[] a, float[] b) {
        double dot = 0, x = 0, y = 0;
        for (int i = 0; i < a.length; i++) { dot += a[i] * b[i]; x += a[i] * a[i]; y += b[i] * b[i]; }
        return (float) (dot / Math.sqrt(x * y + 1e-12));
    }

    static AudioRecord mic() {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        return new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE * 2));
    }

    /** Waits for someone to speak and returns that sentence, or null when told to stop. */
    static float[] sentence(AudioRecord mic, java.util.function.BooleanSupplier running) {
        short[] frame = new short[RATE / 10];
        float[] out = new float[RATE * 10];
        short[] previous = new short[frame.length];
        int length = 0, quiet = 0;
        double noise = 200;
        while (running.getAsBoolean()) {
            int n = mic.read(frame, 0, frame.length);
            if (n <= 0) return null;
            double sum = 0;
            for (int i = 0; i < n; i++) sum += (double) frame[i] * frame[i];
            double level = Math.sqrt(sum / n);
            boolean loud = level > Math.max(500, noise * 3);
            if (length == 0 && !loud) {
                noise = noise * 0.95 + level * 0.05;
                System.arraycopy(frame, 0, previous, 0, n);
                continue;
            }
            if (length == 0) for (short v : previous) out[length++] = v / 32768f;
            for (int i = 0; i < n && length < out.length; i++) out[length++] = frame[i] / 32768f;
            quiet = loud ? 0 : quiet + 1;
            if (quiet >= 8 || length == out.length) return java.util.Arrays.copyOf(out, length);
        }
        return null;
    }
}
