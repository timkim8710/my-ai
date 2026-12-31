package com.me.jarvis;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.net.Uri;
import android.os.IBinder;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.widget.Toast;
import com.k2fsa.sherpa.onnx.*;

public class ListenService extends Service {
    private volatile boolean running;
    private Thread worker;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        show("Loading...");
        if (!running) {
            running = true;
            worker = new Thread(this::listen);
            worker.start();
        }
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() { running = false; super.onDestroy(); }

    private void show(String text) {
        NotificationManager m = getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("j", "Jarvis", NotificationManager.IMPORTANCE_LOW));
        startForeground(1, new Notification.Builder(this, "j").setContentTitle("Jarvis")
                .setContentText(text).setSmallIcon(android.R.drawable.ic_btn_speak_now).build());
    }

    private void listen() {
        AudioRecord mic = null;
        try {
            float[] owner = MainActivity.loadVoiceprint(this);
            float needed = getSharedPreferences("j", 0).getFloat("needed", 0.55f);
            SpeakerEmbeddingExtractor speaker = Voice.speaker(this);
            OfflineRecognizer asr = Voice.recognizer(this);
            mic = Voice.mic();
            mic.startRecording();
            show("Say: computer, open WhatsApp");
            while (running) {
                float[] audio = Voice.sentence(mic, () -> running);
                if (audio == null) break;
                OfflineStream s = asr.createStream();
                s.acceptWaveform(audio, Voice.RATE);
                asr.decode(s);
                Command c = Command.parse(asr.getResult(s).getText());
                s.release();
                if (c == null) continue;
                float[] print = Voice.embed(speaker, audio);
                float score = print == null ? 0 : Voice.similarity(owner, print);
                if (score < needed) { show(String.format("Not your voice (%.2f)", score)); continue; }
                getMainExecutor().execute(() -> {
                    String result;
                    try { result = run(c); } catch (Exception e) { result = "Failed: " + e.getMessage(); }
                    Toast.makeText(this, result, Toast.LENGTH_SHORT).show();
                    if (running) show(String.format("%s (voice %.2f)", result, score));
                });
            }
            speaker.release();
            asr.release();
        } catch (Throwable e) {
            show("Stopped: " + e.getMessage());
        } finally {
            if (mic != null) mic.release();
            running = false;
        }
    }

    private String run(Command c) {
        if (c.action.equals("stop")) { running = false; stopSelf(); return "Stopped"; }
        if (getSystemService(KeyguardManager.class).isKeyguardLocked()) return "Unlock the phone first";
        if (c.action.equals("louder") || c.action.equals("quieter")) {
            getSystemService(AudioManager.class).adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    c.action.equals("louder") ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI);
            return "Volume changed";
        }
        ControlService control = ControlService.instance;
        if (control == null) return "Turn on Jarvis in Accessibility settings";
        if (c.action.equals("open")) return open(control, c.arg);
        if (c.action.equals("call")) return call(control, c.arg);
        return control.run(c);
    }

    // Activities are started from the accessibility service, which Android allows from the background.
    private String open(Context from, String name) {
        PackageManager pm = getPackageManager();
        Intent all = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        String wanted = name.replace(" ", "");
        String best = null;
        for (ResolveInfo app : pm.queryIntentActivities(all, 0)) {
            String label = app.loadLabel(pm).toString().toLowerCase().replace(" ", "");
            if (label.equals(wanted)) { best = app.activityInfo.packageName; break; }
            if (label.contains(wanted)) best = app.activityInfo.packageName;
        }
        if (best == null) return "No app called " + name;
        from.startActivity(pm.getLaunchIntentForPackage(best).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return "Opening " + name;
    }

    private String call(Context from, String name) {
        // Contacts only: dialled codes (*334# and the like) can move money.
        Uri uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(name));
        try (Cursor c = getContentResolver().query(uri, new String[] {Phone.NUMBER, Phone.DISPLAY_NAME}, null, null, null)) {
            if (c == null || !c.moveToFirst()) return "No contact called " + name;
            String number = c.getString(0);
            if (number.contains("*") || number.contains("#")) return "I won't dial codes";
            from.startActivity(new Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Calling " + c.getString(1);
        }
    }
}
