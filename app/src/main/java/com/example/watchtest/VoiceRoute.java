package com.example.watchtest;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

/**
 * Test 4: no Telecom call and no audio focus request. This app becomes the latest
 * active owner of communication mode, which gives its device choice priority.
 */
final class VoiceRoute {
    private static AudioTrack silence;
    private static BluetoothHeadset wokenHeadset;
    private static BluetoothDevice wokenDevice;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Runnable waiting;

    static void start(Context context, BluetoothHeadset headset, BluetoothDevice device) {
        if (FakeCallService.current != null) {
            Logger.log("End the fake call first");
            return;
        }
        AudioManager audio = context.getSystemService(AudioManager.class);
        Logger.snapshot(context, "before");
        cancelWaiting();
        stopSilence();
        audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
        playSilence();
        // The watch is only offered as a call device once something wakes it.
        wokenHeadset = headset;
        wokenDevice = device;
        Logger.log("startVoiceRecognition returned " + headset.startVoiceRecognition(device));
        waitForWatch(audio, 100);
        Logger.snapshotsOverTime(context, "test 4");
    }

    /** Checks every 50 ms, for at most 5 s: in test 1 the watch was gone again within 100 ms. */
    private static void waitForWatch(AudioManager audio, int triesLeft) {
        for (AudioDeviceInfo info : audio.getAvailableCommunicationDevices()) {
            if (info.getType() != AudioDeviceInfo.TYPE_BLUETOOTH_SCO) continue;
            Logger.log("Watch is available. setCommunicationDevice returned "
                    + audio.setCommunicationDevice(info));
            return;
        }
        if (triesLeft == 0) {
            Logger.log("Watch never became available");
            return;
        }
        waiting = () -> waitForWatch(audio, triesLeft - 1);
        MAIN.postDelayed(waiting, 50);
    }

    private static void cancelWaiting() {
        if (waiting != null) MAIN.removeCallbacks(waiting);
        waiting = null;
    }

    static void stop(Context context) {
        AudioManager audio = context.getSystemService(AudioManager.class);
        cancelWaiting();
        if (wokenHeadset != null) {
            wokenHeadset.stopVoiceRecognition(wokenDevice);
            wokenHeadset = null;
        }
        audio.clearCommunicationDevice();
        audio.setMode(AudioManager.MODE_NORMAL);
        stopSilence();
        Logger.snapshot(context, "test 4 stopped");
    }

    /** Android drops a mode owner that is neither playing nor recording. */
    private static void playSilence() {
        int rate = 16000;
        short[] second = new short[rate];
        silence = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(second.length * 2)
                .build();
        silence.write(second, 0, second.length);
        silence.setLoopPoints(0, second.length, -1);
        silence.play();
    }

    private static void stopSilence() {
        if (silence == null) return;
        silence.release();
        silence = null;
    }
}
