package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Build;
import android.util.Log;

import com.google.android.exoplayer2.SimpleExoPlayer;
import com.google.android.exoplayer2.audio.AudioListener;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.other.ExoPlayerInitializer;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileAudioFxPrefs;

/**
 * Manages Stable Volume (DynamicsProcessing MBC + Limiter on API 28+, LoudnessEnhancer fallback on
 * API 21–27) and the 5-band Equalizer bound to ExoPlayer's live {@code audioSessionId} across
 * foreground, fullscreen, Mini-Player, and background MP3 playback.
 */
public final class MobileAudioFxController implements ExoPlayerInitializer.AudioSessionHook, AudioListener {
    private static final String TAG = "TubeTubeAudioFX";

    @SuppressLint("StaticFieldLeak")
    private static MobileAudioFxController sInstance;

    private final Context mAppContext;
    private java.lang.ref.WeakReference<SimpleExoPlayer> mActivePlayer;
    private int mSessionId = 0;
    private boolean mBluetoothOutputActive;
    private boolean mAppInBackground;
    private Equalizer mEqualizer;
    private DynamicsProcessing mDynamics;
    private LoudnessEnhancer mLegacyStable;

    private MobileAudioFxController(Context context) {
        mAppContext = context.getApplicationContext();
    }

    public static synchronized MobileAudioFxController instance(Context context) {
        if (sInstance == null && context != null) {
            sInstance = new MobileAudioFxController(context);
        }
        return sInstance;
    }

    public synchronized boolean hasActiveSession() {
        return mSessionId > 0;
    }

    /** Updates whether audio output is routed over Bluetooth A2DP / BLE Audio. */
    public synchronized void setBluetoothOutputActive(boolean active) {
        if (mBluetoothOutputActive == active) {
            return;
        }
        mBluetoothOutputActive = active;
        if (mSessionId > 0 && MobileAudioFxPrefs.isStableVolumeEnabled(mAppContext)) {
            applyStableVolumeLocked();
        }
    }

    /** Updates whether the app is currently in background so heavy BT DSP can switch to lightweight mode. */
    public synchronized void setAppInBackground(boolean inBackground) {
        if (mAppInBackground == inBackground) {
            return;
        }
        mAppInBackground = inBackground;
        if (mSessionId > 0 && mBluetoothOutputActive && MobileAudioFxPrefs.isStableVolumeEnabled(mAppContext)) {
            applyStableVolumeLocked();
        }
    }

    @Override
    public synchronized void onAttachPlayer(SimpleExoPlayer player) {
        if (player == null) return;
        SimpleExoPlayer prev = mActivePlayer != null ? mActivePlayer.get() : null;
        if (prev != null && prev != player) {
            try {
                prev.removeAudioListener(this);
            } catch (Throwable ignored) {}
        }
        mActivePlayer = new java.lang.ref.WeakReference<>(player);
        player.addAudioListener(this);
        int sid = player.getAudioSessionId();
        if (sid > 0) {
            bindSession(sid);
        }
    }

    @Override
    public synchronized void onDetachPlayer(SimpleExoPlayer player) {
        if (player != null) {
            try {
                player.removeAudioListener(this);
            } catch (Throwable ignored) {}
        }
        SimpleExoPlayer active = mActivePlayer != null ? mActivePlayer.get() : null;
        // Ignore stale detach from an older ExoPlayer instance if a newer player has already attached.
        if (player != null && active != null && active != player) {
            return;
        }
        mActivePlayer = null;
        releaseEffects();
        mSessionId = 0;
    }

    @Override
    public synchronized void onAudioSessionId(int audioSessionId) {
        if (audioSessionId > 0) {
            bindSession(audioSessionId);
        } else {
            // AudioTrack reset (AUDIO_SESSION_ID_UNSET): drop stale native effect handles immediately.
            releaseEffects();
            mSessionId = 0;
        }
    }

    /** Re-applies current Stable Volume & Equalizer prefs live without interrupting playback. */
    public synchronized void applyCurrentSettings() {
        if (mSessionId <= 0) {
            return;
        }
        applyStableVolumeLocked();
        applyEqualizerLocked();
    }

    private void bindSession(int sessionId) {
        if (sessionId == mSessionId && (mEqualizer != null || mDynamics != null || mLegacyStable != null)) {
            applyCurrentSettings();
            return;
        }
        releaseEffects();
        mSessionId = sessionId;
        applyCurrentSettings();
    }

    private void applyStableVolumeLocked() {
        boolean enabled = MobileAudioFxPrefs.isStableVolumeEnabled(mAppContext);
        if (!enabled) {
            releaseStableLocked();
            return;
        }
        boolean preferLightweight = BluetoothAudioStabilityPolicy.shouldPreferLightweightStableVolume(
                mBluetoothOutputActive, mAppInBackground);
        if (preferLightweight && mDynamics != null) {
            // Release heavy multi-band DynamicsProcessing when backgrounded on Bluetooth A2DP
            // so AudioFlinger never misses BT packet deadlines under background CPU scheduling.
            releaseDynamicsOnlyLocked();
        }
        if (!preferLightweight && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (mLegacyStable != null) {
                releaseLegacyStableOnlyLocked();
            }
            for (int attempt = 0; attempt < 2; attempt++) {
                try {
                    if (mDynamics == null) {
                        DynamicsProcessing.Config.Builder cfg = new DynamicsProcessing.Config.Builder(
                                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                                1,
                                false, 0,
                                true, 1,
                                false, 0,
                                true);
                        mDynamics = new DynamicsProcessing(0, mSessionId, cfg.build());
                    }
                    DynamicsProcessing.Mbc mbc = new DynamicsProcessing.Mbc(true, true, 1);
                    DynamicsProcessing.MbcBand band = mbc.getBand(0);
                    band.setEnabled(true);
                    band.setPreGain(AudioFxPolicy.STABLE_PRE_GAIN_DB);
                    band.setThreshold(AudioFxPolicy.STABLE_MBC_THRESHOLD_DB);
                    band.setRatio(AudioFxPolicy.STABLE_MBC_RATIO);
                    band.setKneeWidth(AudioFxPolicy.STABLE_MBC_KNEE_DB);
                    band.setAttackTime(AudioFxPolicy.STABLE_MBC_ATTACK_MS);
                    band.setReleaseTime(AudioFxPolicy.STABLE_MBC_RELEASE_MS);
                    band.setNoiseGateThreshold(-75f);
                    band.setExpanderRatio(1f);
                    band.setPostGain(0f);
                    mDynamics.setMbcAllChannelsTo(mbc);

                    DynamicsProcessing.Limiter limiter = new DynamicsProcessing.Limiter(
                            true, true, 0, 2f, 60f, 10f, AudioFxPolicy.STABLE_LIMITER_THRESHOLD_DB, 0f);
                    mDynamics.setLimiterAllChannelsTo(limiter);
                    mDynamics.setEnabled(true);
                    return;
                } catch (Throwable t) {
                    boolean hadExisting = mDynamics != null && attempt == 0;
                    releaseStableLocked();
                    if (!hadExisting) {
                        Log.w(TAG, "DynamicsProcessing unavailable, falling back to LoudnessEnhancer: " + t.getMessage());
                        break;
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            try {
                if (mLegacyStable == null) {
                    mLegacyStable = new LoudnessEnhancer(mSessionId);
                }
                mLegacyStable.setTargetGain(AudioFxPolicy.STABLE_LEGACY_GAIN_MB);
                mLegacyStable.setEnabled(true);
            } catch (Throwable t) {
                Log.w(TAG, "LoudnessEnhancer unavailable: " + t.getMessage());
                releaseStableLocked();
            }
        }
    }

    private void applyEqualizerLocked() {
        boolean enabled = MobileAudioFxPrefs.isEqEnabled(mAppContext);
        if (!enabled) {
            releaseEqualizerLocked();
            return;
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                if (mEqualizer == null) {
                    mEqualizer = new Equalizer(0, mSessionId);
                }
                short bandCount = mEqualizer.getNumberOfBands();
                short[] range = mEqualizer.getBandLevelRange();
                short minMb = (range != null && range.length >= 2) ? range[0] : (short) -1200;
                short maxMb = (range != null && range.length >= 2) ? range[1] : (short) 1200;
                short[] mapped = AudioFxPolicy.mapToDeviceBands(
                        MobileAudioFxPrefs.getBandLevelsMb(mAppContext), bandCount, minMb, maxMb);
                for (short i = 0; i < mapped.length; i++) {
                    mEqualizer.setBandLevel(i, mapped[i]);
                }
                mEqualizer.setEnabled(true);
                return;
            } catch (Throwable t) {
                boolean hadExisting = mEqualizer != null && attempt == 0;
                releaseEqualizerLocked();
                if (!hadExisting) {
                    Log.w(TAG, "Equalizer unavailable on session " + mSessionId + ": " + t.getMessage());
                    break;
                }
            }
        }
    }

    private void releaseDynamicsOnlyLocked() {
        if (mDynamics != null) {
            try {
                mDynamics.setEnabled(false);
                mDynamics.release();
            } catch (Throwable ignored) {}
            mDynamics = null;
        }
    }

    private void releaseLegacyStableOnlyLocked() {
        if (mLegacyStable != null) {
            try {
                mLegacyStable.setEnabled(false);
                mLegacyStable.release();
            } catch (Throwable ignored) {}
            mLegacyStable = null;
        }
    }

    private void releaseStableLocked() {
        releaseDynamicsOnlyLocked();
        releaseLegacyStableOnlyLocked();
    }

    private void releaseEqualizerLocked() {
        if (mEqualizer != null) {
            try {
                mEqualizer.setEnabled(false);
                mEqualizer.release();
            } catch (Throwable ignored) {}
            mEqualizer = null;
        }
    }

    private void releaseEffects() {
        releaseStableLocked();
        releaseEqualizerLocked();
    }
}
