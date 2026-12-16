package com.example.watchtest;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * Test 3: no Telecom call and no audio focus request. This app becomes the latest
 * active owner of communication mode, which gives its device choice priority.
 */
final class VoiceRoute {
    private static AudioTrack silence;

    static void start(Context context) {
        if (FakeCallService.current != null) {
            Logger.log("End the fake call first");
            return;
        }
        AudioManager audio = context.getSystemService(AudioManager.class);
        AudioDeviceInfo watch = null;
        for (AudioDeviceInfo device : audio.getAvailableCommunicationDevices()) {
            if (device.getType() != AudioDeviceInfo.TYPE_BLUETOOTH_SCO) continue;
            Logger.log("Available: " + device.getProductName());
            if (watch == null
                    || String.valueOf(device.getProductName()).toLowerCase().contains("watch")) {
                watch = device;
            }
        }
        if (watch == null) {
            Logger.log("No Bluetooth call device available");
            return;
        }
        Logger.snapshot(context, "before");
        stopSilence();
        audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
        playSilence();
        Logger.log("setCommunicationDevice returned " + audio.setCommunicationDevice(watch));
        Logger.snapshotsOverTime(context, "test 3");
    }

    static void stop(Context context) {
        AudioManager audio = context.getSystemService(AudioManager.class);
        audio.clearCommunicationDevice();
        audio.setMode(AudioManager.MODE_NORMAL);
        stopSilence();
        Logger.snapshot(context, "test 3 stopped");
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
