package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineDialogs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileAudioFxPrefs;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Phone-native Audio Equalizer + Stable Volume control dialog. Applies changes live to the active
 * ExoPlayer audio session (including background audio playback).
 */
public final class MobileAudioFxDialog {
    private static final int MIN_MB = -1000;
    private static final int MAX_MB = 1000;
    private static final int RANGE_STEPS = 40; // 0.5 dB steps (-10dB .. +10dB)

    private MobileAudioFxDialog() {}

    private static boolean isContextAlive(Context context) {
        Context c = context;
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) {
                Activity a = (Activity) c;
                if (a.isFinishing()) return false;
                return Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR1 || !a.isDestroyed();
            }
            c = ((ContextWrapper) c).getBaseContext();
        }
        return c != null;
    }

    public static void show(Context context, Runnable onChanged) {
        if (!isContextAlive(context)) return;
        final boolean vi = MobileAudioFxPrefs.isVietnamese(context);
        final float d = context.getResources().getDisplayMetrics().density;
        int padH = Math.round(20 * d);
        int padV = Math.round(12 * d);

        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(padH, padV, padH, padV);
        scroll.addView(root);

        // Stable Volume switch
        CheckBox stableCheck = new CheckBox(context);
        stableCheck.setText(context.getString(
                MobileAudioFxPrefs.isStableVolumeEnabled(context)
                        ? R.string.mobile_stable_volume_on
                        : R.string.mobile_stable_volume_off));
        stableCheck.setChecked(MobileAudioFxPrefs.isStableVolumeEnabled(context));
        stableCheck.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        stableCheck.setOnCheckedChangeListener((btn, checked) -> {
            MobileAudioFxPrefs.setStableVolumeEnabled(context, checked);
            btn.setText(context.getString(checked
                    ? R.string.mobile_stable_volume_on : R.string.mobile_stable_volume_off));
            MobileAudioFxController.instance(context).applyCurrentSettings();
            if (onChanged != null) onChanged.run();
        });
        root.addView(stableCheck);

        // Equalizer master switch
        CheckBox eqCheck = new CheckBox(context);
        eqCheck.setText(R.string.mobile_equalizer_enable);
        eqCheck.setChecked(MobileAudioFxPrefs.isEqEnabled(context));
        eqCheck.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        LinearLayout.LayoutParams eqLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        eqLp.topMargin = Math.round(6 * d);
        eqCheck.setLayoutParams(eqLp);
        root.addView(eqCheck);

        // Preset selector row
        TextView presetBtn = new TextView(context);
        presetBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        presetBtn.setTextColor(0xFF38BDF8);
        presetBtn.setBackgroundResource(R.drawable.bg_mobile_panel_pill);
        presetBtn.setPadding(Math.round(14 * d), Math.round(10 * d), Math.round(14 * d), Math.round(10 * d));
        LinearLayout.LayoutParams presetLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        presetLp.topMargin = Math.round(10 * d);
        presetLp.bottomMargin = Math.round(10 * d);
        presetBtn.setLayoutParams(presetLp);
        root.addView(presetBtn);

        final SeekBar[] bars = new SeekBar[AudioFxPolicy.BAND_COUNT];
        final TextView[] valueViews = new TextView[AudioFxPolicy.BAND_COUNT];
        final boolean[] programmatic = { false };

        Runnable syncUi = () -> {
            programmatic[0] = true;
            boolean eqOn = MobileAudioFxPrefs.isEqEnabled(context);
            int preset = MobileAudioFxPrefs.getEqPreset(context);
            presetBtn.setText(context.getString(R.string.mobile_equalizer_preset)
                    + ": " + AudioFxPolicy.presetName(preset, vi) + "  ▾");
            int[] bands = MobileAudioFxPrefs.getBandLevelsMb(context);
            for (int i = 0; i < AudioFxPolicy.BAND_COUNT; i++) {
                if (bars[i] != null) {
                    bars[i].setEnabled(eqOn);
                    bars[i].setProgress(mbToStep(bands[i]));
                }
                if (valueViews[i] != null) {
                    valueViews[i].setText(AudioFxPolicy.formatDb(bands[i]));
                    valueViews[i].setAlpha(eqOn ? 1f : 0.45f);
                }
            }
            programmatic[0] = false;
        };

        for (int i = 0; i < AudioFxPolicy.BAND_COUNT; i++) {
            final int bandIdx = i;
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rowLp.topMargin = Math.round(6 * d);
            row.setLayoutParams(rowLp);

            TextView label = new TextView(context);
            label.setText(AudioFxPolicy.BAND_LABELS[i]);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            label.setLayoutParams(new LinearLayout.LayoutParams(Math.round(54 * d), LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(label);

            SeekBar bar = new SeekBar(context);
            bar.setMax(RANGE_STEPS);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            bar.setLayoutParams(barLp);
            row.addView(bar);

            TextView val = new TextView(context);
            val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            val.setGravity(Gravity.END);
            val.setLayoutParams(new LinearLayout.LayoutParams(Math.round(56 * d), LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(val);

            bars[i] = bar;
            valueViews[i] = val;

            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (!fromUser || programmatic[0]) return;
                    int mb = stepToMb(progress);
                    val.setText(AudioFxPolicy.formatDb(mb));
                    MobileAudioFxPrefs.setCustomBandLevelMb(context, bandIdx, mb);
                    presetBtn.setText(context.getString(R.string.mobile_equalizer_preset)
                            + ": " + AudioFxPolicy.presetName(AudioFxPolicy.PRESET_CUSTOM, vi) + "  ▾");
                    MobileAudioFxController.instance(context).applyCurrentSettings();
                    if (onChanged != null) onChanged.run();
                }

                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });

            root.addView(row);
        }

        eqCheck.setOnCheckedChangeListener((btn, checked) -> {
            MobileAudioFxPrefs.setEqEnabled(context, checked);
            MobileAudioFxController.instance(context).applyCurrentSettings();
            syncUi.run();
            if (onChanged != null) onChanged.run();
        });

        presetBtn.setOnClickListener(v -> {
            CharSequence[] names = new CharSequence[AudioFxPolicy.presetCount() - 1];
            for (int i = 0; i < names.length; i++) {
                names[i] = AudioFxPolicy.presetName(i, vi);
            }
            int cur = MobileAudioFxPrefs.getEqPreset(context);
            OfflineDialogs.builder(context)
                    .setTitle(R.string.mobile_equalizer_preset)
                    .setSingleChoiceItems(names, cur < names.length ? cur : -1, (d2, which) -> {
                        d2.dismiss();
                        MobileAudioFxPrefs.setEqEnabled(context, true);
                        MobileAudioFxPrefs.setEqPreset(context, which);
                        eqCheck.setChecked(true);
                        MobileAudioFxController.instance(context).applyCurrentSettings();
                        syncUi.run();
                        if (onChanged != null) onChanged.run();
                    })
                    .show();
        });

        syncUi.run();

        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_equalizer_title)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton(R.string.mobile_equalizer_reset, (d1, w1) -> {
                    MobileAudioFxPrefs.setEqPreset(context, AudioFxPolicy.PRESET_FLAT);
                    MobileAudioFxController.instance(context).applyCurrentSettings();
                    if (onChanged != null) onChanged.run();
                })
                .show();

        if (!MobileAudioFxController.instance(context).hasActiveSession()) {
            Toast.makeText(context, R.string.mobile_equalizer_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private static int mbToStep(int mb) {
        int clamped = Math.max(MIN_MB, Math.min(MAX_MB, mb));
        return Math.round(((clamped - MIN_MB) / (float) (MAX_MB - MIN_MB)) * RANGE_STEPS);
    }

    private static int stepToMb(int step) {
        float ratio = step / (float) RANGE_STEPS;
        return Math.round(MIN_MB + ratio * (MAX_MB - MIN_MB));
    }
}
