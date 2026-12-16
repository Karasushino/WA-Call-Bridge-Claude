package com.example.watchtest;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** In-memory log shared by the screen and the call service. */
final class Logger {
    static final StringBuilder TEXT = new StringBuilder();
    static Runnable onChange;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static void log(String message) {
        String line = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(new Date())
                + "  " + message;
        Log.i("WatchTest", line);
        MAIN.post(() -> {
            TEXT.append(line).append('\n');
            if (onChange != null) onChange.run();
        });
    }

    static void snapshot(Context context, String label) {
        AudioManager audio = context.getSystemService(AudioManager.class);
        AudioDeviceInfo device = audio.getCommunicationDevice();
        log("[" + label + "] mode=" + audio.getMode()
                + " commDevice=" + (device == null ? "none"
                        : device.getProductName() + "/type " + device.getType())
                + " scoOn=" + audio.isBluetoothScoOn());
    }

    static void snapshotsOverTime(Context context, String label) {
        Context app = context.getApplicationContext();
        for (int seconds : new int[] {0, 1, 3, 8}) {
            MAIN.postDelayed(() -> snapshot(app, label + " +" + seconds + "s"), seconds * 1000L);
        }
    }
}
