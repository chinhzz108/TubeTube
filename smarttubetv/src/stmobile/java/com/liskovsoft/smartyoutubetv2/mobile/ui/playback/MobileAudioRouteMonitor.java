package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.google.android.exoplayer2.audio.DefaultAudioSink;

/**
 * Tracks active Bluetooth A2DP / BLE Audio output routing and {@code ACTION_AUDIO_BECOMING_NOISY}
 * disconnects for the phone player:
 * <ul>
 *   <li>Keeps {@link DefaultAudioSink#setBluetoothRoutingActive(boolean)} synced so Bluetooth
 *       playback uses a deep 1.0s–1.6s {@code AudioTrack} buffer immune to app-switch CPU spikes.</li>
 *   <li>Notifies {@link MobileAudioFxController} on route switches so DSP effects stay glitch-free.</li>
 *   <li>Cleanly pauses playback on {@code ACTION_AUDIO_BECOMING_NOISY} (Bluetooth speaker turned
 *       off or disconnected / wired headphones unplugged) instead of blasting phone speakers.</li>
 * </ul>
 */
final class MobileAudioRouteMonitor {
    private static final String TAG = "TubeTubeBtAudio";

    interface Listener {
        void onBecomingNoisy();
    }

    private final Context mAppContext;
    private final Listener mListener;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    @Nullable
    private AudioManager mAudioManager;
    private Object mDeviceCallback; // AudioDeviceCallback on API 23+ (Object avoids VerifyError on API < 23)
    private BroadcastReceiver mNoisyReceiver;
    private boolean mStarted;
    private boolean mBluetoothActive;

    MobileAudioRouteMonitor(Context context, Listener listener) {
        mAppContext = context.getApplicationContext();
        mListener = listener;
    }

    void start() {
        if (mStarted) {
            return;
        }
        mStarted = true;
        try {
            mAudioManager = (AudioManager) mAppContext.getSystemService(Context.AUDIO_SERVICE);
        } catch (Throwable ignored) {
            mAudioManager = null;
        }
        if (mAudioManager != null) {
            refreshBluetoothRoute();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    mDeviceCallback = Api23.register(mAudioManager, mMain, this::refreshBluetoothRoute);
                } catch (Throwable t) {
                    Log.w(TAG, "AudioDeviceCallback registration skipped: " + t.getMessage());
                }
            }
        }
        mNoisyReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent != null && AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) {
                    Log.i(TAG, "ACTION_AUDIO_BECOMING_NOISY -> pausing playback cleanly");
                    refreshBluetoothRoute();
                    if (mListener != null) {
                        mListener.onBecomingNoisy();
                    }
                }
            }
        };
        try {
            IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            if (Build.VERSION.SDK_INT >= 33) {
                mAppContext.registerReceiver(mNoisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                mAppContext.registerReceiver(mNoisyReceiver, filter);
            }
        } catch (Throwable t) {
            Log.w(TAG, "BecomingNoisy receiver registration skipped: " + t.getMessage());
            mNoisyReceiver = null;
        }
    }

    void stop() {
        if (!mStarted) {
            return;
        }
        mStarted = false;
        if (mDeviceCallback != null && mAudioManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                Api23.unregister(mAudioManager, mDeviceCallback);
            } catch (Throwable ignored) {
            }
        }
        mDeviceCallback = null;
        if (mNoisyReceiver != null) {
            try {
                mAppContext.unregisterReceiver(mNoisyReceiver);
            } catch (Throwable ignored) {
            }
            mNoisyReceiver = null;
        }
    }

    boolean isBluetoothActive() {
        return mBluetoothActive;
    }

    private void refreshBluetoothRoute() {
        boolean active = queryBluetoothMediaActive(mAudioManager);
        if (active != mBluetoothActive) {
            mBluetoothActive = active;
            Log.i(TAG, "Bluetooth audio output route active=" + active);
        }
        DefaultAudioSink.setBluetoothRoutingActive(active);
        MobileAudioFxController fx = MobileAudioFxController.instance(mAppContext);
        if (fx != null) {
            fx.setBluetoothOutputActive(active);
        }
    }

    @SuppressWarnings("deprecation")
    private static boolean queryBluetoothMediaActive(@Nullable AudioManager am) {
        if (am == null) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                AudioDeviceInfo[] outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
                if (outputs != null) {
                    int[] types = new int[outputs.length];
                    for (int i = 0; i < outputs.length; i++) {
                        types[i] = outputs[i] != null ? outputs[i].getType() : 0;
                    }
                    return BluetoothAudioStabilityPolicy.hasBluetoothMediaOutput(types);
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            return am.isBluetoothA2dpOn();
        } catch (Throwable ignored) {
            return false;
        }
    }

    @RequiresApi(Build.VERSION_CODES.M)
    private static final class Api23 {
        static Object register(AudioManager am, Handler handler, Runnable onChange) {
            AudioDeviceCallback cb = new AudioDeviceCallback() {
                @Override
                public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
                    onChange.run();
                }

                @Override
                public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
                    onChange.run();
                }
            };
            am.registerAudioDeviceCallback(cb, handler);
            return cb;
        }

        static void unregister(AudioManager am, Object callback) {
            am.unregisterAudioDeviceCallback((AudioDeviceCallback) callback);
        }
    }
}
