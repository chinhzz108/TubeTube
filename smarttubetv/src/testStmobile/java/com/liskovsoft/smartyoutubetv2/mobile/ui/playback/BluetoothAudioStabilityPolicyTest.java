package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Unit tests for {@link BluetoothAudioStabilityPolicy}: verifies Bluetooth output classification,
 * deep AudioTrack buffer bounds, background NO_VIDEO transition debounce, GC/trim protection during
 * active background playback, and lightweight Bluetooth background Stable Volume fallback.
 */
public class BluetoothAudioStabilityPolicyTest {

    @Test
    public void recognizesAllBluetoothMediaOutputDevices() {
        assertTrue(BluetoothAudioStabilityPolicy.isBluetoothMediaOutputType(
                BluetoothAudioStabilityPolicy.DEVICE_TYPE_BLUETOOTH_A2DP));
        assertTrue(BluetoothAudioStabilityPolicy.isBluetoothMediaOutputType(
                BluetoothAudioStabilityPolicy.DEVICE_TYPE_BLE_HEADSET));
        assertTrue(BluetoothAudioStabilityPolicy.isBluetoothMediaOutputType(
                BluetoothAudioStabilityPolicy.DEVICE_TYPE_BLE_SPEAKER));
        assertTrue(BluetoothAudioStabilityPolicy.isBluetoothMediaOutputType(
                BluetoothAudioStabilityPolicy.DEVICE_TYPE_BLE_BROADCAST));
        assertTrue(BluetoothAudioStabilityPolicy.isBluetoothMediaOutputType(
                BluetoothAudioStabilityPolicy.DEVICE_TYPE_HEARING_AID));
        // Phone speaker (2) & wired headset (3) are NOT Bluetooth media sinks
        assertFalse(BluetoothAudioStabilityPolicy.isBluetoothMediaOutputType(2));
        assertFalse(BluetoothAudioStabilityPolicy.isBluetoothMediaOutputType(3));

        assertTrue(BluetoothAudioStabilityPolicy.hasBluetoothMediaOutput(
                new int[]{ 2, BluetoothAudioStabilityPolicy.DEVICE_TYPE_BLUETOOTH_A2DP }));
        assertFalse(BluetoothAudioStabilityPolicy.hasBluetoothMediaOutput(new int[]{ 1, 2, 3 }));
        assertFalse(BluetoothAudioStabilityPolicy.hasBluetoothMediaOutput(null));
    }

    @Test
    public void bufferBoundsProvideDeepBluetoothJitterHeadroom() {
        assertTrue(BluetoothAudioStabilityPolicy.PHONE_AUDIO_TRACK_MIN_BUFFER_US >= 500_000L);
        assertTrue(BluetoothAudioStabilityPolicy.BLUETOOTH_AUDIO_TRACK_MIN_BUFFER_US
                > BluetoothAudioStabilityPolicy.PHONE_AUDIO_TRACK_MIN_BUFFER_US);
        assertTrue(BluetoothAudioStabilityPolicy.BLUETOOTH_AUDIO_TRACK_MAX_BUFFER_US
                >= BluetoothAudioStabilityPolicy.BLUETOOTH_AUDIO_TRACK_MIN_BUFFER_US);
        assertEquals(45_000, BluetoothAudioStabilityPolicy.computeAudioOnlyMaxBufferMs(false));
        assertEquals(30_000, BluetoothAudioStabilityPolicy.computeAudioOnlyMaxBufferMs(true));
    }

    @Test
    public void debouncesBackgroundAudioOnlyOnAppSwitchButImmediateOnScreenOff() {
        assertEquals(0L, BluetoothAudioStabilityPolicy.computeAudioOnlyEnterDelayMs(true, false));
        assertEquals(0L, BluetoothAudioStabilityPolicy.computeAudioOnlyEnterDelayMs(true, true));
        assertEquals(BluetoothAudioStabilityPolicy.BG_AUDIO_ONLY_DEBOUNCE_MS,
                BluetoothAudioStabilityPolicy.computeAudioOnlyEnterDelayMs(false, false));
        assertTrue(BluetoothAudioStabilityPolicy.computeAudioOnlyEnterDelayMs(false, true) > 0L);
    }

    @Test
    public void protectsLiveBackgroundAudioFromGcAndRepeatedTrimStorms() {
        assertFalse(BluetoothAudioStabilityPolicy.shouldInvokeExplicitGcInBackground(true));
        assertTrue(BluetoothAudioStabilityPolicy.shouldInvokeExplicitGcInBackground(false));

        // First trim allowed (elapsed < 0 means never trimmed yet)
        assertFalse(BluetoothAudioStabilityPolicy.shouldSkipBackgroundTrimForActiveAudio(true, false, -1L));
        // Repeated trims inside 20s cooldown skipped while audio plays (e.g. opening heavy apps)
        assertTrue(BluetoothAudioStabilityPolicy.shouldSkipBackgroundTrimForActiveAudio(true, false, 3_000L));
        assertTrue(BluetoothAudioStabilityPolicy.shouldSkipBackgroundTrimForActiveAudio(true, false, 19_999L));
        assertFalse(BluetoothAudioStabilityPolicy.shouldSkipBackgroundTrimForActiveAudio(true, false, 20_000L));
        // Severe memory pressure uses half cooldown (10s)
        assertTrue(BluetoothAudioStabilityPolicy.shouldSkipBackgroundTrimForActiveAudio(true, true, 5_000L));
        assertFalse(BluetoothAudioStabilityPolicy.shouldSkipBackgroundTrimForActiveAudio(true, true, 10_000L));
        // When NOT playing audio, never skip trims
        assertFalse(BluetoothAudioStabilityPolicy.shouldSkipBackgroundTrimForActiveAudio(false, false, 100L));
    }

    @Test
    public void switchesStableVolumeToLightweightOnlyOnBluetoothBackground() {
        assertTrue(BluetoothAudioStabilityPolicy.shouldPreferLightweightStableVolume(true, true));
        assertFalse(BluetoothAudioStabilityPolicy.shouldPreferLightweightStableVolume(true, false));
        assertFalse(BluetoothAudioStabilityPolicy.shouldPreferLightweightStableVolume(false, true));
        assertFalse(BluetoothAudioStabilityPolicy.shouldPreferLightweightStableVolume(false, false));
    }
}
