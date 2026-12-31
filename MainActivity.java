package com.me.jarvis;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.AudioRecord;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor;
import java.io.*;

public class MainActivity extends Activity {
    private static final int SAMPLES = 5;
    private TextView status;
    private volatile boolean recording;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(40, 80, 40, 40);
        status = new TextView(this);
        status.setTextSize(18);
        status.setText("Do steps 1 to 4 in order.");
        page.addView(status);
        button(page, "1. Allow permissions", () -> requestPermissions(new String[] {
                Manifest.permission.RECORD_AUDIO, Manifest.permission.CALL_PHONE,
                Manifest.permission.READ_CONTACTS, "android.permission.POST_NOTIFICATIONS"}, 1));
        button(page, "2. Turn on phone control", () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        button(page, "3. Teach it my voice", this::enroll);
        button(page, "4. Start listening", () -> {
            if (!new File(getFilesDir(), "voiceprint").exists()) { status.setText("Do step 3 first."); return; }
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != 0) { status.setText("Do step 1 first."); return; }
            startForegroundService(new Intent(this, ListenService.class));
        });
        button(page, "Stop", () -> stopService(new Intent(this, ListenService.class)));
        setContentView(page);
    }

    private void button(LinearLayout page, String label, Runnable action) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setOnClickListener(v -> action.run());
        page.addView(btn);
    }

    private void say(String text) { runOnUiThread(() -> status.setText(text)); }

    private void enroll() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != 0) { status.setText("Do step 1 first."); return; }
        if (recording) return;
        stopService(new Intent(this, ListenService.class));
        recording = true;
        new Thread(() -> {
            AudioRecord mic = null;
            try {
                say("Loading...");
                SpeakerEmbeddingExtractor speaker = Voice.speaker(this);
                float[][] prints = new float[SAMPLES][];
                mic = Voice.mic();
                mic.startRecording();
                for (int i = 0; i < SAMPLES; ) {
                    say("Sample " + (i + 1) + " of " + SAMPLES + ". In a quiet room say:\n\n\"Computer, open WhatsApp and show my messages\"");
                    float[] audio = Voice.sentence(mic, () -> recording);
                    if (audio == null) return;
                    if (audio.length < Voice.RATE * 2) continue;
                    prints[i] = Voice.embed(speaker, audio);
                    if (prints[i] != null) i++;
                }
                float[] mean = new float[prints[0].length];
                for (float[] p : prints) for (int i = 0; i < mean.length; i++) mean[i] += p[i] / SAMPLES;
                try (ObjectOutputStream out = new ObjectOutputStream(openFileOutput("voiceprint", MODE_PRIVATE))) {
                    out.writeObject(mean);
                }
                speaker.release();
                say("Voice saved. Now do step 4.");
            } catch (Throwable e) {
                say("Error: " + e.getMessage());
            } finally {
                if (mic != null) mic.release();
                recording = false;
            }
        }).start();
    }

    @Override protected void onStop() { recording = false; super.onStop(); }

    static float[] loadVoiceprint(Context c) throws Exception {
        try (ObjectInputStream in = new ObjectInputStream(c.openFileInput("voiceprint"))) {
            return (float[]) in.readObject();
        }
    }
}
