package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsItem;
import com.liskovsoft.smartyoutubetv2.common.misc.AppDataSourceManager;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiPaletteEngine;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MobileActivity;
import com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs.SettingsSearchTarget;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.List;

/**
 * Clean, compact phone Settings screen with live value subtitles and cross-section search
 * (including grouped Playback and Advanced sub-items).
 */
public class MobileSettingsActivity extends MobileActivity {
    private List<SettingsItem> mUpstream;
    private MobileSettingsRows.BuiltSettings mBuilt;
    private SettingsItemAdapter mAdapter;
    private SettingsSearchIndex.CompiledIndex mCompiledIndex;
    private SettingsSearchAdapter mSearchAdapter;
    private RecyclerView mResults;
    private View mEmpty;
    private EditText mSearchBox;
    private View mAccentLine;

    public static void start(Context context, boolean fromPlayer) {
        Intent intent = new Intent(context, MobileSettingsActivity.class);
        if (fromPlayer) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        }
        if (!(context instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        context.startActivity(intent);
    }

    @Override
    protected void initTheme() {
        setTheme(R.style.Theme_SmarterTube_Mobile_TranslucentPanel);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.mobile_settings_activity);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        mAccentLine = findViewById(R.id.settings_accent_line);
        applyDecorAccentLine();

        mUpstream = AppDataSourceManager.instance().getSettingItems(this);
        mBuilt = MobileSettingsRows.buildStructured(this, mUpstream);

        RecyclerView list = findViewById(R.id.settings_list);
        list.setLayoutManager(new LinearLayoutManager(this));
        mAdapter = new SettingsItemAdapter(mBuilt.items, mBuilt.subtitles, mBuilt.badges);
        list.setAdapter(mAdapter);

        setupSearch();
    }

    private void applyDecorAccentLine() {
        if (mAccentLine != null) {
            mAccentLine.setBackground(KakashiPaletteEngine.createGradientBarDrawable(
                    MobileDecorPrefs.getAccentPack(this)));
        }
    }

    void reloadSettingsRows() {
        applyDecorAccentLine();
        if (mUpstream == null) {
            mUpstream = AppDataSourceManager.instance().getSettingItems(this);
        }
        mBuilt = MobileSettingsRows.buildStructured(this, mUpstream);
        if (mAdapter != null) {
            mAdapter.replaceAll(mBuilt.items, mBuilt.subtitles, mBuilt.badges);
        }
    }

    private void setupSearch() {
        mSearchBox = findViewById(R.id.settings_search);
        mResults = findViewById(R.id.settings_search_results);
        mEmpty = findViewById(R.id.settings_search_empty);
        View clear = findViewById(R.id.settings_search_clear);

        mSearchAdapter = new SettingsSearchAdapter(this::openResult);
        mResults.setLayoutManager(new LinearLayoutManager(this));
        mResults.setAdapter(mSearchAdapter);

        clear.setOnClickListener(v -> mSearchBox.setText(""));
        mSearchBox.setOnEditorActionListener((v, actionId, event) -> {
            hideKeyboard();
            return true;
        });
        mSearchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                clear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                updateResults(s.toString());
            }
        });
    }

    private void updateResults(String query) {
        boolean searching = !query.trim().isEmpty();
        mResults.setVisibility(searching ? View.VISIBLE : View.GONE);
        if (!searching) {
            mEmpty.setVisibility(View.GONE);
            return;
        }
        if (mCompiledIndex == null && mBuilt != null) {
            mCompiledIndex = SettingsSearchIndex.compile(
                    MobileSettingsSearch.build(mBuilt.allSearchItems, mBuilt.scannable));
        }
        List<SettingsSearchIndex.Entry> results = mCompiledIndex != null
                ? mCompiledIndex.filter(query) : java.util.Collections.emptyList();
        mSearchAdapter.setResults(results);
        mEmpty.setVisibility(results.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void openResult(SettingsSearchIndex.Entry entry) {
        hideKeyboard();
        if (mBuilt == null || entry.sectionPos < 0 || entry.sectionPos >= mBuilt.allSearchItems.size()) {
            return;
        }
        SettingsItem section = mBuilt.allSearchItems.get(entry.sectionPos);
        SettingsSearchTarget.set(entry.category, entry.optionTitle);
        if (section.onClick != null) {
            section.onClick.run();
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && mSearchBox != null) {
            imm.hideSoftInputFromWindow(mSearchBox.getWindowToken(), 0);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        reloadSettingsRows();
        if (mCompiledIndex != null) {
            mCompiledIndex.release();
            mCompiledIndex = null;
        }
        if (mSearchBox != null && mSearchBox.length() > 0) {
            updateResults(mSearchBox.getText().toString());
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mCompiledIndex != null) {
            mCompiledIndex.release();
            mCompiledIndex = null;
        }
    }

    @Override
    protected boolean registersInViewStack() {
        return false;
    }
}
