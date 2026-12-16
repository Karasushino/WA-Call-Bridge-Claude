package com.example.watchtest;

import android.os.Build;
import android.os.OutcomeReceiver;
import android.telecom.CallAudioState;
import android.telecom.CallEndpoint;
import android.telecom.CallEndpointException;
import android.telecom.Connection;
import android.telecom.ConnectionRequest;
import android.telecom.ConnectionService;
import android.telecom.DisconnectCause;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;

import java.util.List;

/** Test 2: one self-managed call, routed to Bluetooth through Telecom only. */
public class FakeCallService extends ConnectionService {
    static FakeConnection current;

    @Override
    public Connection onCreateIncomingConnection(PhoneAccountHandle account,
            ConnectionRequest request) {
        Logger.log("Fake call created");
        FakeConnection connection = new FakeConnection();
        connection.setConnectionProperties(Connection.PROPERTY_SELF_MANAGED);
        connection.setAudioModeIsVoip(true);
        // Allow hold, so another app's call can be resumed while this one stays up.
        connection.setConnectionCapabilities(
                Connection.CAPABILITY_HOLD | Connection.CAPABILITY_SUPPORT_HOLD);
        connection.setCallerDisplayName("Watch test", TelecomManager.PRESENTATION_ALLOWED);
        connection.setRinging();
        current = connection;
        return connection;
    }

    @Override
    public void onCreateIncomingConnectionFailed(PhoneAccountHandle account,
            ConnectionRequest request) {
        Logger.log("Android REFUSED the fake call");
    }

    class FakeConnection extends Connection {
        private List<CallEndpoint> endpoints;
        private boolean answered;
        private boolean routed;

        @Override
        public void onShowIncomingCallUi() {
            Logger.log("Ringing. Answer on the watch.");
        }

        @Override
        public void onAnswer() {
            Logger.log("Answered from watch or system");
            answered = true;
            setActive();
            route();
            Logger.snapshotsOverTime(FakeCallService.this, "fake call");
        }

        @Override
        public void onAvailableCallEndpointsChanged(List<CallEndpoint> available) {
            endpoints = available;
            for (CallEndpoint e : available) {
                Logger.log("Endpoint: " + e.getEndpointName() + " type " + e.getEndpointType());
            }
            if (answered && !routed) route();
        }

        @Override
        public void onCallEndpointChanged(CallEndpoint endpoint) {
            Logger.log("Endpoint now: " + endpoint.getEndpointName());
        }

        @SuppressWarnings("deprecation")
        @Override
        public void onCallAudioStateChanged(CallAudioState state) {
            Logger.log("Audio state: " + state);
        }

        @SuppressWarnings("deprecation")
        private void route() {
            if (Build.VERSION.SDK_INT < 34) {
                setAudioRoute(CallAudioState.ROUTE_BLUETOOTH);
                return;
            }
            if (endpoints == null) return;
            for (CallEndpoint e : endpoints) {
                if (e.getEndpointType() != CallEndpoint.TYPE_BLUETOOTH) continue;
                routed = true;
                requestCallEndpointChange(e, getMainExecutor(),
                        new OutcomeReceiver<Void, CallEndpointException>() {
                            @Override
                            public void onResult(Void result) {
                                Logger.log("Route to Bluetooth accepted");
                            }

                            @Override
                            public void onError(CallEndpointException error) {
                                Logger.log("Route failed: " + error.getMessage());
                            }
                        });
                return;
            }
            Logger.log("No Bluetooth endpoint offered");
        }

        @Override
        public void onHold() {
            Logger.log("Android asked to HOLD the fake call");
            setOnHold();
            Logger.snapshotsOverTime(FakeCallService.this, "fake call held");
        }

        @Override
        public void onUnhold() {
            Logger.log("Android asked to UNHOLD the fake call");
            setActive();
        }

        @Override
        public void onReject() {
            end(DisconnectCause.REJECTED);
        }

        @Override
        public void onDisconnect() {
            end(DisconnectCause.LOCAL);
        }

        void end(int cause) {
            Logger.log("Fake call ended, cause " + cause);
            setDisconnected(new DisconnectCause(cause));
            destroy();
            if (current == this) current = null;
        }
    }
}
