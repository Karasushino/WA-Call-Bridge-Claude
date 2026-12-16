package com.example.watchtest;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.telecom.DisconnectCause;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public class MainActivity extends Activity {
    private BluetoothHeadset headset;
    private PhoneAccountHandle account;
    private TextView output;
    private boolean askedOnce;

    private final BroadcastReceiver scoReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // 10 = disconnected, 11 = connecting, 12 = connected
            Logger.log("Watch audio link state: "
                    + intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1));
        }
    };
    private final AudioManager.OnModeChangedListener modeListener =
            mode -> Logger.log("Audio mode changed to " + mode);
    private final AudioManager.OnCommunicationDeviceChangedListener deviceListener =
            device -> Logger.log("Comm device changed to "
                    + (device == null ? "none" : device.getProductName()));

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(32, 120, 32, 32);
        button(column, "Grant permissions (Nearby devices + Phone)", this::grantPermission);
        button(column, "Check: is WhatsApp an Android call?", this::checkTelecom);
        button(column, "Test 1: open watch audio (no fake call)", this::startVoiceLink);
        button(column, "Stop test 1", this::stopVoiceLink);
        button(column, "Test 4: wake watch and route (no call)", this::wakeAndRoute);
        button(column, "Stop test 4", () -> VoiceRoute.stop(this));
        button(column, "Test 2: ring a fake call", this::ringFakeCall);
        button(column, "End fake call", () -> {
            if (FakeCallService.current != null) {
                FakeCallService.current.end(DisconnectCause.LOCAL);
            }
        });
        button(column, "Copy log", this::copyLog);

        output = new TextView(this);
        output.setTextIsSelectable(true);
        column.addView(output);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(column);
        setContentView(scroll);

        Logger.onChange = () -> output.setText(Logger.TEXT);
        output.setText(Logger.TEXT);

        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED) {
            connectHeadsetProfile();
        } else {
            askedOnce = true;
            requestPermissions(new String[] {Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.READ_PHONE_STATE}, 1);
        }

        AudioManager audio = getSystemService(AudioManager.class);
        audio.addOnModeChangedListener(getMainExecutor(), modeListener);
        audio.addOnCommunicationDeviceChangedListener(getMainExecutor(), deviceListener);

        IntentFilter filter = new IntentFilter(BluetoothHeadset.ACTION_AUDIO_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(scoReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(scoReceiver, filter);
        }

        registerAccount();
        Logger.log("Android API " + Build.VERSION.SDK_INT + ", " + Build.MODEL
                + ", " + Build.VERSION.INCREMENTAL);
    }

    private void grantPermission() {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
                == PackageManager.PERMISSION_GRANTED) {
            Logger.log("Permissions already granted. Nothing else is needed.");
            connectHeadsetProfile();
        } else if (askedOnce && !shouldShowRequestPermissionRationale(
                Manifest.permission.BLUETOOTH_CONNECT)
                && !shouldShowRequestPermissionRationale(
                Manifest.permission.READ_PHONE_STATE)) {
            // Android no longer shows the prompt: open the app's settings page.
            Logger.log("Allow 'Nearby devices' and 'Phone' under Permissions, then come back");
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
        } else {
            askedOnce = true;
            requestPermissions(new String[] {Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.READ_PHONE_STATE}, 1);
        }
    }

    /** isInCall() counts self-managed calls from any app, so it shows if WhatsApp uses Telecom. */
    private void checkTelecom() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED) {
            Logger.log("Grant the Phone permission first");
        } else if (FakeCallService.current != null) {
            Logger.log("End the fake call first");
        } else {
            Logger.log("Android call in progress: "
                    + getSystemService(TelecomManager.class).isInCall()
                    + ", audio mode "
                    + getSystemService(AudioManager.class).getMode());
        }
    }

    private void button(LinearLayout parent, String text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setOnClickListener(v -> {
            Logger.log("--- " + text + " ---");
            try {
                action.run();
            } catch (RuntimeException e) {
                Logger.log("ERROR " + e);
            }
        });
        parent.addView(button);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            connectHeadsetProfile();
        } else {
            Logger.log("Bluetooth permission denied");
        }
    }

    private void connectHeadsetProfile() {
        getSystemService(BluetoothManager.class).getAdapter().getProfileProxy(this,
                new BluetoothProfile.ServiceListener() {
                    @Override
                    public void onServiceConnected(int profile, BluetoothProfile proxy) {
                        headset = (BluetoothHeadset) proxy;
                        Logger.log("Headset profile ready");
                    }

                    @Override
                    public void onServiceDisconnected(int profile) {
                        headset = null;
                    }
                }, BluetoothProfile.HEADSET);
    }

    /** The watch if one is connected by name, otherwise the first headset. */
    private BluetoothDevice watch() {
        if (headset == null) {
            Logger.log("Headset profile not ready");
            return null;
        }
        List<BluetoothDevice> devices = headset.getConnectedDevices();
        BluetoothDevice chosen = null;
        for (BluetoothDevice device : devices) {
            String name = String.valueOf(device.getName());
            Logger.log("Connected for calls: " + name);
            if (chosen == null || name.toLowerCase().contains("watch")) chosen = device;
        }
        if (chosen == null) Logger.log("No device connected for calls");
        return chosen;
    }

    private void startVoiceLink() {
        Logger.snapshot(this, "before");
        BluetoothDevice device = watch();
        if (device == null) return;
        Logger.log("startVoiceRecognition returned " + headset.startVoiceRecognition(device));
        Logger.snapshotsOverTime(this, "voice link");
    }

    private void wakeAndRoute() {
        BluetoothDevice device = watch();
        if (device != null) VoiceRoute.start(this, headset, device);
    }

    private void stopVoiceLink() {
        BluetoothDevice device = watch();
        if (device != null) {
            Logger.log("stopVoiceRecognition returned " + headset.stopVoiceRecognition(device));
        }
    }

    private void registerAccount() {
        account = new PhoneAccountHandle(
                new ComponentName(this, FakeCallService.class), "watch-test");
        Bundle extras = new Bundle();
        // Lets the Bluetooth service, and so the watch, see the call.
        extras.putBoolean(PhoneAccount.EXTRA_ADD_SELF_MANAGED_CALLS_TO_INCALLSERVICE, true);
        getSystemService(TelecomManager.class).registerPhoneAccount(
                PhoneAccount.builder(account, "Watch Audio Test")
                        .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
                        .setExtras(extras)
                        .build());
    }

    private void ringFakeCall() {
        if (FakeCallService.current != null) {
            Logger.log("A fake call already exists");
            return;
        }
        Logger.snapshot(this, "before");
        getSystemService(TelecomManager.class).addNewIncomingCall(account, new Bundle());
    }

    private void copyLog() {
        Logger.snapshot(this, "at copy");
        getSystemService(ClipboardManager.class)
                .setPrimaryClip(ClipData.newPlainText("watch test log", Logger.TEXT.toString()));
    }

    @Override
    protected void onDestroy() {
        AudioManager audio = getSystemService(AudioManager.class);
        audio.removeOnModeChangedListener(modeListener);
        audio.removeOnCommunicationDeviceChangedListener(deviceListener);
        unregisterReceiver(scoReceiver);
        Logger.onChange = null;
        super.onDestroy();
    }
}
