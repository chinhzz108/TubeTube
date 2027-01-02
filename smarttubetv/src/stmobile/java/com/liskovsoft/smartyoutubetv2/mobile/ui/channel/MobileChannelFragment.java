package com.liskovsoft.smartyoutubetv2.mobile.ui.channel;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.viewpager2.widget.ViewPager2;

import android.app.AlertDialog;
import com.bumptech.glide.Glide;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.liskovsoft.mediaserviceinterfaces.ContentService;
import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata;
import com.liskovsoft.mediaserviceinterfaces.data.NotificationState;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.SimpleMediaItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineDialogs;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineDownloads;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineSupport;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.AnimatedGradientBorderDrawable;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.AuroraHeaderView;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiMotion;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiPaletteEngine;
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.VideoCardAdapter;
import com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs.MobileVideoActionsSheet;
import com.liskovsoft.smartyoutubetv2.mobile.ui.main.AppResumeRecoveryPolicy;
import com.liskovsoft.smartyoutubetv2.mobile.ui.miniplayer.MiniPlayerTasks;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileDecorPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileShortsPrefs;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import io.reactivex.Observable;
import io.reactivex.disposables.Disposable;

/**
 * Native portrait Channel screen. Implements {@link ChannelView} and is driven by the
 * existing {@link ChannelPresenter} unchanged — group loading, video clicks, sort options
 * and the menu dialog all flow through the presenter.
 *
 * Each content group the presenter emits (Videos / Shorts / Live / Playlists …) becomes a
 * tab: a {@link ViewPager2} page showing that group as a 2-column grid, with a Material
 * {@link TabLayout} strip linked by {@link TabLayoutMediator}. Per-tab pagination routes
 * back through {@code presenter.onScrollEnd}; see {@link ChannelTabsAdapter}.
 */
public class MobileChannelFragment extends Fragment implements ChannelView {
    private ChannelPresenter mPresenter;
    private boolean mFragmentCreated = true;
    private ViewPager2 mPager;
    private TabLayout mTabs;
    private TabLayoutMediator mTabsMediator;
    private RecyclerView.AdapterDataObserver mTabDataObserver;
    private AppBarLayout.OnOffsetChangedListener mAppBarOffsetListener;
    private ViewPager2.OnPageChangeCallback mPageChangeCallback;
    private SwipeRefreshLayout mSwipeRefresh;
    private ProgressBar mProgressBar;
    private TextView mTitleView;
    private ChannelTabsAdapter mTabsAdapter;
    private boolean mSwipeRefreshing;
    private TextView mSubscribeButton;
    private ImageView mBellButton;
    private AppBarLayout mAppBar;
    private View mHeaderView;
    private AuroraHeaderView mChannelAurora;
    private View mChannelAccentLine;
    private View mAvatarRing;
    private AnimatedGradientBorderDrawable mAvatarRingDrawable;
    private ImageView mAvatarView;
    private TextView mHeaderNameView;
    private TextView mSubsHeaderView;
    private int mAppBarOffset;
    private int mPagerScrollState = ViewPager2.SCROLL_STATE_IDLE;
    private MediaItemService mItemService;
    private boolean mSubscribed;
    private boolean mSubscriptionResolved;
    private boolean mUserToggledSubscribe;
    private Disposable mSubscribeAction;
    private Disposable mHeaderAction;
    private List<NotificationState> mNotificationStates;
    // In-channel search: upstream ChannelPresenter.onSearchSubmit emits its result as an
    // ACTION_REPLACE with this id at position 0; it becomes its own "Search: ..." tab.
    private static final int SEARCH_GROUP_ID = 112;
    // Our re-sorted Videos tab (the id upstream's sort uses for its replacement row).
    private static final int SORT_GROUP_ID = 144;
    private static final String STATE_CHANNEL_ID = "tt_channel_id";
    private static final String STATE_CHANNEL_TITLE = "tt_channel_title";
    private View mSearchBar;
    private EditText mSearchInput;
    private String mSearchQuery;
    private View mSortScroll;
    private LinearLayout mSortChips;
    private List<MediaGroup> mSortOptions;
    private int mSortIdx;
    private boolean mSortOptionsRequested;
    private boolean mStandardTabsActive;
    private boolean mInitialLoadFinished;
    private boolean mFirstBatchReceived;
    private boolean mShowingCachedL2;
    private int mChannelGeneration;
    @Nullable
    private ChannelFastLoader.Session mFastSession;
    @Nullable
    private String mCachedAvatarHint;
    @Nullable
    private VideoGroup mFirstPlainVideoGroup;
    private final Set<Integer> mFetchedTabs = new HashSet<>();
    private final SparseArray<Disposable> mTabFetchActions = new SparseArray<>();
    private Disposable mSortOptionsAction;
    private Disposable mSortAction;
    @Nullable
    private String mPostsNextToken;
    private boolean mPostsLoadingMore;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.mobile_channel_fragment, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mPager = view.findViewById(R.id.channel_pager);
        mTabs = view.findViewById(R.id.channel_tabs);
        mSwipeRefresh = view.findViewById(R.id.swipe_refresh);
        mProgressBar = view.findViewById(R.id.progress_bar);
        mTitleView = view.findViewById(R.id.channel_title);
        mSubscribeButton = view.findViewById(R.id.btn_subscribe);
        mBellButton = (ImageView) view.findViewById(R.id.btn_bell);
        mAppBar = view.findViewById(R.id.channel_appbar);
        mHeaderView = view.findViewById(R.id.channel_header);
        mChannelAurora = view.findViewById(R.id.channel_aurora_bg);
        mChannelAccentLine = view.findViewById(R.id.channel_accent_line);
        mAvatarRing = view.findViewById(R.id.channel_avatar_ring);
        mAvatarView = view.findViewById(R.id.channel_avatar);
        mHeaderNameView = view.findViewById(R.id.channel_header_name);
        mSubsHeaderView = view.findViewById(R.id.channel_subs);
        applyDecorTheme();

        view.findViewById(R.id.btn_back).setOnClickListener(v -> {
            if (getActivity() != null) {
                getActivity().finish();
            }
        });

        mSearchBar = view.findViewById(R.id.channel_search_bar);
        mSearchInput = view.findViewById(R.id.channel_search_input);
        mSortScroll = view.findViewById(R.id.channel_sort_scroll);
        mSortChips = view.findViewById(R.id.channel_sort_chips);
        setupSearch(view);

        // Full-width feed span (1 video per row on portrait phones so channel titles display clearly).
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int span = getResources().getInteger(R.integer.mobile_feed_span);
        int shelfCardWidth = screenWidth * getResources().getInteger(R.integer.mobile_shelf_card_percent) / 100;
        boolean hideShorts = MobileShortsPrefs.isHidden(getContext());
        mTabsAdapter = new ChannelTabsAdapter(screenWidth, span, shelfCardWidth, hideShorts,
                mVideoClick, mVideoLongClick,
                last -> {
                    if (mPresenter != null && last != null) {
                        mPresenter.onScrollEnd(last);
                    }
                });
        mTabsAdapter.setOnPostsScrollEnd(this::loadMoreCommunityPosts);
        mPager.setAdapter(mTabsAdapter);

        // TabLayoutMediator observes the adapter so tabs stay synced when Search inserts/removes.
        mTabsMediator = new TabLayoutMediator(mTabs, mPager,
                (tab, position) -> tab.setText(mTabsAdapter.getTitle(position)));
        mTabsMediator.attach();
        mTabDataObserver = new RecyclerView.AdapterDataObserver() {
            @Override
            public void onChanged() {
                updateTabStripVisibility();
            }

            @Override
            public void onItemRangeInserted(int positionStart, int itemCount) {
                updateTabStripVisibility();
            }

            @Override
            public void onItemRangeRemoved(int positionStart, int itemCount) {
                updateTabStripVisibility();
            }
        };
        mTabsAdapter.registerAdapterDataObserver(mTabDataObserver);

        if (mAppBar != null) {
            mAppBarOffsetListener = (bar, verticalOffset) -> {
                mAppBarOffset = verticalOffset;
                updateHeaderCollapseVisuals(bar, verticalOffset);
                updateSwipeRefreshEnabled();
            };
            mAppBar.addOnOffsetChangedListener(mAppBarOffsetListener);
        }

        mSwipeRefresh.setColorSchemeResources(R.color.brand_accent);
        mSwipeRefresh.setProgressBackgroundColorSchemeResource(R.color.mobile_surface);
        // Only let pull-to-refresh fire when the AppBar is fully expanded and the active page is at top.
        mSwipeRefresh.setOnChildScrollUpCallback((parent, child) ->
                mAppBarOffset != 0 || currentPageCanScrollUp());
        // Disable refresh while the pager is dragging/settling or AppBar is collapsed so horizontal
        // tab swipes and upward header re-expansion stay smooth.
        mPageChangeCallback = new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageScrollStateChanged(int state) {
                mPagerScrollState = state;
                updateSwipeRefreshEnabled();
            }

            @Override
            public void onPageSelected(int position) {
                updateSortChipsVisibility();
                maybeFetchSelectedTab(position);
                maybeLoadSortOptionsForVideosTab();
            }
        };
        mPager.registerOnPageChangeCallback(mPageChangeCallback);
        mSwipeRefresh.setOnRefreshListener(() -> {
            String channelId = mPresenter != null ? mPresenter.getChannelId() : null;
            if (channelId != null && getContext() != null) {
                if (mAppBar != null) {
                    mAppBar.setExpanded(true, true);
                }
                mSwipeRefreshing = true;
                CharSequence title = mTitleView != null ? mTitleView.getText() : null;
                attachFastSession(ChannelFastLoader.startRefreshSession(
                        getContext(), channelId,
                        title != null ? title.toString() : null, mCachedAvatarHint));
            } else {
                stopSwipeRefresh();
            }
        });

        mPresenter = ChannelPresenter.instance(getContext());
        mPresenter.setView(this);

        // Process-death recovery: restore saved channelId into the freshly-created ChannelPresenter
        // singleton, or return cleanly to Home if no channel identity survived.
        if (savedInstanceState != null && mPresenter.getChannelId() == null) {
            String savedChannelId = savedInstanceState.getString(STATE_CHANNEL_ID, null);
            String savedTitle = savedInstanceState.getString(STATE_CHANNEL_TITLE, null);
            if (!TextUtils.isEmpty(savedChannelId)) {
                mPresenter.setChannelId(savedChannelId);
                if (!TextUtils.isEmpty(savedTitle)) {
                    mTitleView.setText(savedTitle);
                    if (mHeaderNameView != null) {
                        mHeaderNameView.setText(savedTitle);
                    }
                }
            } else if (AppResumeRecoveryPolicy.shouldRecoverOrphanedScreen(true, false)) {
                if (getActivity() != null) {
                    if (getActivity().isTaskRoot()) {
                        MiniPlayerTasks.bringHomeForwardForSection(getActivity(), MiniPlayerTasks.SECTION_UNCHANGED);
                    }
                    getActivity().finish();
                }
                return;
            }
        }

        ChannelFastLoader.Session pending = ChannelFastLoader.takePendingSession();
        if (pending != null) {
            attachFastSession(pending);
            return;
        }

        initTabsForChannel();

        Video channel = mPresenter.getChannel();
        String existingChannelId = mPresenter.getChannelId();
        if (channel != null && channel.getTitle() != null) {
            mTitleView.setText(channel.getTitle());
            if (mHeaderNameView != null) {
                mHeaderNameView.setText(channel.getTitle());
            }
        }
        applyCachedHeaderIfPresent(existingChannelId, null, null);
        updateHeaderCollapseVisuals(mAppBar, mAppBarOffset);

        setupSubscribeButton(channel);

        if (!TextUtils.isEmpty(existingChannelId) && getContext() != null) {
            ChannelFastCache.ChannelSnapshot l1 = ChannelFastCache.getFreshL1(existingChannelId);
            if (l1 != null && !l1.groups.isEmpty()) {
                mFirstBatchReceived = true;
                mInitialLoadFinished = true;
                for (VideoGroup g : l1.groups) {
                    handleIncomingGroup(g);
                }
                showProgressBar(false);
                return;
            }
            tryRestoreCachedL2(existingChannelId, mChannelGeneration);
        }

        mPresenter.onViewInitialized();
    }

    /** Handles fast-opening a different channel when MobileChannelActivity is reused via singleTop. */
    void consumePendingFastSessionIfAny() {
        if (!isAdded() || mTabsAdapter == null) return;
        ChannelFastLoader.Session pending = ChannelFastLoader.takePendingSession();
        if (pending != null) {
            attachFastSession(pending);
        }
    }

    private void attachFastSession(@NonNull ChannelFastLoader.Session session) {
        if (mFastSession != null) {
            mFastSession.detach(mFastListener);
            mFastSession.cancel();
        }
        mFastSession = session;
        mCachedAvatarHint = session.avatarUrlHint;

        // Reset view state cleanly for the new channel.
        clear();

        String cid = session.channelId;
        if (!TextUtils.isEmpty(cid) && mPresenter != null) {
            mPresenter.setChannel(null);
            mPresenter.setChannelId(cid);
            if (!mStandardTabsActive) {
                initTabsForChannel();
            }
            setupSubscribeButton(null);
        }

        String displayTitle = !TextUtils.isEmpty(session.authorHint) ? session.authorHint : "";
        if (mTitleView != null) mTitleView.setText(displayTitle);
        if (mHeaderNameView != null) mHeaderNameView.setText(displayTitle);
        applyCachedHeaderIfPresent(cid, session.authorHint, session.avatarUrlHint);
        updateHeaderCollapseVisuals(mAppBar, mAppBarOffset);

        if (!session.hitFreshL1) {
            if (!TextUtils.isEmpty(cid)) {
                tryRestoreCachedL2(cid, mChannelGeneration);
            }
            if (!mShowingCachedL2) {
                showProgressBar(true);
            }
        }
        session.attach(mFastListener);
    }

    private final ChannelFastLoader.Listener mFastListener = new ChannelFastLoader.Listener() {
        @Override
        public void onChannelResolved(@NonNull String channelId, @Nullable ChannelFastCache.HeaderInfo header) {
            if (!isAdded() || mTabsAdapter == null) return;
            if (mPresenter != null) {
                mPresenter.setChannel(null);
                mPresenter.setChannelId(channelId);
            }
            if (!mStandardTabsActive) {
                initTabsForChannel();
            }
            setupSubscribeButton(null);
            if (header != null) {
                applyHeaderInfo(header);
            } else {
                applyCachedHeaderIfPresent(channelId, null, mCachedAvatarHint);
            }
            if (!mFirstBatchReceived && !mShowingCachedL2) {
                tryRestoreCachedL2(channelId, mChannelGeneration);
            }
        }

        @Override
        public void onBatch(@NonNull List<VideoGroup> batch, boolean isFirstBatch) {
            if (!isAdded() || mTabsAdapter == null || batch.isEmpty()) return;
            if (isFirstBatch && mShowingCachedL2) {
                // Swap out stale Rust L2 disk snapshot cleanly when live batch #1 lands
                // while preserving the user's currently selected tab if they already switched.
                int prevTab = mPager != null ? mPager.getCurrentItem() : 0;
                mShowingCachedL2 = false;
                mTabsAdapter.clear();
                initTabsForChannel();
                if (mPager != null && prevTab > 0 && prevTab < mTabsAdapter.getItemCount()) {
                    mPager.setCurrentItem(prevTab, false);
                }
            }
            mFirstBatchReceived = true;
            for (VideoGroup g : batch) {
                if (g != null && !g.isEmpty()) {
                    handleIncomingGroup(g);
                }
            }
            // Progressive first-paint: hide center spinner immediately on batch #1!
            if (mProgressBar != null) {
                mProgressBar.setVisibility(View.GONE);
            }
            stopSwipeRefresh();
            if (isFirstBatch && mPager != null) {
                maybeFetchSelectedTab(mPager.getCurrentItem());
            }
        }

        @Override
        public void onComplete(boolean hadError) {
            if (!isAdded()) return;
            showProgressBar(false);
        }
    };

    private void tryRestoreCachedL2(@NonNull String channelId, int expectedGen) {
        if (getContext() == null) return;
        ChannelFastCache.loadL2Async(getContext(), channelId, (shelves, ageMs, decodeUs) -> {
            if (!isAdded() || mTabsAdapter == null || expectedGen != mChannelGeneration
                    || mFirstBatchReceived || shelves == null || shelves.isEmpty()) {
                return;
            }
            mShowingCachedL2 = true;
            for (VideoGroup g : shelves) {
                if (g != null && !g.isEmpty()) {
                    handleIncomingGroup(g);
                }
            }
            if (mProgressBar != null) {
                mProgressBar.setVisibility(View.GONE);
            }
        });
    }

    private void applyCachedHeaderIfPresent(@Nullable String channelId,
                                            @Nullable String authorHint,
                                            @Nullable String avatarHint) {
        ChannelFastCache.HeaderInfo cached = !TextUtils.isEmpty(channelId)
                ? ChannelFastCache.getFreshHeader(channelId) : null;
        if (cached != null) {
            applyHeaderInfo(cached);
            return;
        }
        String name = !TextUtils.isEmpty(authorHint) ? authorHint
                : (mTitleView != null && mTitleView.getText() != null ? mTitleView.getText().toString() : "");
        if (!TextUtils.isEmpty(avatarHint)) {
            bindHeader(name, avatarHint, null);
        }
    }

    private void applyHeaderInfo(@NonNull ChannelFastCache.HeaderInfo info) {
        if (!mUserToggledSubscribe && info.subscriptionKnown) {
            mSubscribed = info.subscribed;
            Video channel = mPresenter != null ? mPresenter.getChannel() : null;
            if (channel != null) {
                channel.isSubscribed = mSubscribed;
            }
            updateSubscribeButton();
        }
        if (info.notificationStates != null && !info.notificationStates.isEmpty()) {
            mNotificationStates = info.notificationStates;
            updateBellButton();
        }
        String displayName = !TextUtils.isEmpty(info.name) ? info.name
                : (mTitleView != null && mTitleView.getText() != null ? mTitleView.getText().toString() : "");
        if (mTitleView != null && !TextUtils.isEmpty(displayName)) {
            mTitleView.setText(displayName);
        }
        bindHeader(displayName, info.avatarUrl, info.subscriberCount);
        if (info.isComplete()) {
            mSubscriptionResolved = true;
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        String channelId = mPresenter != null ? mPresenter.getChannelId() : null;
        if (!TextUtils.isEmpty(channelId)) {
            outState.putString(STATE_CHANNEL_ID, channelId);
        }
        CharSequence title = mTitleView != null ? mTitleView.getText() : null;
        if (!TextUtils.isEmpty(title)) {
            outState.putString(STATE_CHANNEL_TITLE, title.toString());
        }
    }

    /**
     * Wires the title-bar Subscribe pill. Shown only when a channel id is resolvable.
     *
     * The initial label is a provisional guess from the channel {@link Video} (same heuristic as
     * the video long-press menu). A pure-channel item carries no videoId, so its true state isn't
     * known up front — once the channel's video shelves arrive we load metadata for the first
     * upload and refine the pill from the video metadata's subscription flag (the same source the
     * player uses). See {@link #maybeResolveSubscribedState(VideoGroup)}.
     */
    private void setupSubscribeButton(@Nullable Video channel) {
        if (mSubscribeButton == null) {
            return;
        }

        String channelId = mPresenter != null ? mPresenter.getChannelId() : null;
        if (channelId == null) {
            mSubscribeButton.setVisibility(View.GONE);
            return;
        }

        mItemService = YouTubeServiceManager.instance().getMediaItemService();
        mSubscribed = channel != null
                && (channel.isSubscribed || channel.belongsToSubscriptions() || channel.belongsToChannelUploads());

        updateSubscribeButton();
        mSubscribeButton.setVisibility(View.VISIBLE);
        mSubscribeButton.setOnClickListener(v -> toggleSubscribe());
    }

    private void updateSubscribeButton() {
        if (mSubscribeButton == null) {
            return;
        }

        mSubscribeButton.setText(mSubscribed ? R.string.subscribed_to_channel : R.string.action_subscribe);

        // setBackgroundResource can clobber the XML padding; capture and restore it.
        int left = mSubscribeButton.getPaddingLeft();
        int top = mSubscribeButton.getPaddingTop();
        int right = mSubscribeButton.getPaddingRight();
        int bottom = mSubscribeButton.getPaddingBottom();
        Context ctx = getContext();
        if (mSubscribed) {
            mSubscribeButton.setBackgroundResource(R.drawable.bg_subscribe_pill_active);
            mSubscribeButton.setTextColor(getResources().getColor(R.color.mobile_text_secondary));
        } else if (ctx != null) {
            MobileDecorPrefs.AccentPack pack = MobileDecorPrefs.getAccentPack(ctx);
            mSubscribeButton.setBackground(KakashiPaletteEngine.createSubscribeCtaDrawable(
                    pack, ctx.getResources().getDisplayMetrics().density));
            mSubscribeButton.setTextColor(KakashiPaletteEngine.bestOnGradientTextColor(
                    pack.accentColor, pack.accentSecondary));
        } else {
            mSubscribeButton.setBackgroundResource(R.drawable.bg_subscribe_pill);
            mSubscribeButton.setTextColor(0xFFFFFFFF);
        }
        mSubscribeButton.setPadding(left, top, right, bottom);
    }

    private void toggleSubscribe() {
        String channelId = mPresenter != null ? mPresenter.getChannelId() : null;
        if (channelId == null || mItemService == null) {
            return;
        }

        if (!com.liskovsoft.youtubeapi.service.YouTubeSignInService.instance().isSigned()) {
            MessageHelpers.showMessage(getContext(), R.string.mobile_empty_signin_cta);
            com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter.instance(getContext()).start();
            return;
        }

        RxHelper.disposeActions(mSubscribeAction);

        final boolean prevSubscribed = mSubscribed;
        final boolean nextSubscribed = !prevSubscribed;
        mSubscribed = nextSubscribed;
        mUserToggledSubscribe = true;
        ChannelFastCache.updateSubscribed(channelId, nextSubscribed);

        Video channel = mPresenter.getChannel();
        if (channel != null) {
            channel.isSubscribed = nextSubscribed;
        }

        updateSubscribeButton();
        updateBellButton();
        if (nextSubscribed && mSubscribeButton != null) {
            KakashiMotion.likeBurst(mSubscribeButton);
        } else if (mSubscribeButton != null) {
            KakashiMotion.hapticTick(mSubscribeButton);
        }

        Observable<Void> observable = prevSubscribed
                ? mItemService.unsubscribeObserve(channelId) : mItemService.subscribeObserve(channelId);
        mSubscribeAction = RxHelper.execute(
                observable,
                err -> {
                    if (!isAdded()) return;
                    mSubscribed = prevSubscribed;
                    ChannelFastCache.updateSubscribed(channelId, prevSubscribed);
                    Video c = mPresenter != null ? mPresenter.getChannel() : null;
                    if (c != null) {
                        c.isSubscribed = prevSubscribed;
                    }
                    updateSubscribeButton();
                    updateBellButton();
                    MessageHelpers.showMessage(getContext(), R.string.mobile_playlist_action_failed);
                },
                () -> {
                    if (!isAdded()) return;
                    // Merely subscribing (without explicitly ringing the bell) or unsubscribing
                    // must NOT activate "All" push notifications for this channel.
                    com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileNotificationPrefs
                            .setExplicitChannelBellState(getContext(), channelId, false);
                    MessageHelpers.showMessage(getContext(), getString(
                            nextSubscribed ? R.string.subscribed_to_channel : R.string.unsubscribed_from_channel));
                });
    }

    private void updateBellButton() {
        if (mBellButton == null) {
            return;
        }
        boolean show = mSubscribed && mNotificationStates != null && !mNotificationStates.isEmpty();
        mBellButton.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            mBellButton.setOnClickListener(v -> showBellDialog());
        }
    }

    private void showBellDialog() {
        android.app.Activity act = getActivity();
        if (mNotificationStates == null || mNotificationStates.isEmpty() || act == null
                || act.isFinishing()
                || (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.JELLY_BEAN_MR1
                        && act.isDestroyed())) {
            return;
        }
        String[] titles = new String[mNotificationStates.size()];
        int checkedItem = -1;
        for (int i = 0; i < mNotificationStates.size(); i++) {
            NotificationState s = mNotificationStates.get(i);
            titles[i] = s.getTitle() != null ? s.getTitle() : "";
            if (s.isSelected()) {
                checkedItem = i;
            }
        }
        final int[] selected = {checkedItem};
        final Context appCtx = act.getApplicationContext();
        final String failedMsg = getString(R.string.mobile_notifications_update_failed);
        OfflineDialogs.builder(act)
                .setTitle(R.string.notification_bell)
                .setSingleChoiceItems(titles, checkedItem, (dialog, which) -> selected[0] = which)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    if (selected[0] >= 0 && selected[0] < mNotificationStates.size()) {
                        NotificationState state = mNotificationStates.get(selected[0]);
                        String chId = mPresenter != null ? mPresenter.getChannelId() : null;
                        if (chId != null) {
                            com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileNotificationPrefs
                                    .setExplicitChannelBellState(appCtx, chId, selected[0] == 0);
                        }
                        MediaServiceManager.instance().setNotificationState(state,
                                e -> MessageHelpers.showMessage(appCtx, failedMsg));
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * Resolves the real subscription state once, from the channel's first loaded upload. A channel
     * video's metadata carries whether the signed-in user is subscribed (the player's source of
     * truth), so this corrects the provisional pill label without touching shared/common code.
     */
    private void maybeResolveSubscribedState(VideoGroup group) {
        if (mSubscriptionResolved || group == null || mSubscribeButton == null
                || mSubscribeButton.getVisibility() != View.VISIBLE) {
            return;
        }

        Video video = firstPlayable(group);
        if (video == null) {
            return;
        }

        mSubscriptionResolved = true;

        // Use an independent subscription on the media service rather than the shared
        // MediaServiceManager singleton: when this page is opened from an active player (e.g. a
        // Short), the player's own constant metadata loads dispose the singleton's single in-flight
        // request, so the header/subscription callback would never arrive.
        if (mItemService == null) {
            mItemService = YouTubeServiceManager.instance().getMediaItemService();
        }
        if (mItemService == null) {
            return;
        }

        RxHelper.disposeActions(mHeaderAction);
        mHeaderAction = RxHelper.execute(
                video.mediaItem != null
                        ? mItemService.getMetadataObserve(video.mediaItem)
                        : mItemService.getMetadataObserve(video.videoId, video.getPlaylistId(),
                                video.playlistIndex, video.playlistParams),
                (MediaItemMetadata metadata) -> {
                    if (!isAdded() || metadata == null) {
                        return;
                    }
                    ChannelFastCache.rememberMetadata(getContext(), video.videoId, metadata);
                    if (!mUserToggledSubscribe) {
                        mSubscribed = metadata.isSubscribed();
                        Video channel = mPresenter != null ? mPresenter.getChannel() : null;
                        if (channel != null) {
                            channel.isSubscribed = mSubscribed;
                        }
                        updateSubscribeButton();
                    }
                    if (mTitleView != null && TextUtils.isEmpty(mTitleView.getText())
                            && !TextUtils.isEmpty(metadata.getAuthor())) {
                        mTitleView.setText(metadata.getAuthor());
                    }
                    List<NotificationState> states = metadata.getNotificationStates();
                    if (states != null && !states.isEmpty()) {
                        mNotificationStates = states;
                    }
                    updateBellButton();
                    String displayName = !TextUtils.isEmpty(metadata.getAuthor())
                            ? metadata.getAuthor()
                            : (mTitleView != null && mTitleView.getText() != null
                                    ? mTitleView.getText().toString() : "");
                    bindHeader(displayName, metadata.getAuthorImageUrl(), metadata.getSubscriberCount());
                },
                error -> {});
    }

    private void bindHeader(String name, String avatarUrl, String subscriberCount) {
        boolean hasName = name != null && !name.isEmpty();
        boolean hasAvatar = avatarUrl != null && !avatarUrl.isEmpty();
        boolean hasSubs = subscriberCount != null && !subscriberCount.isEmpty();
        if (!hasAvatar && !hasSubs) return;
        if (mAvatarView != null && hasAvatar) {
            int px = Math.round(64f * getResources().getDisplayMetrics().density);
            Glide.with(this).load(avatarUrl).override(px, px).dontAnimate().circleCrop().into(mAvatarView);
        }
        if (mHeaderNameView != null) {
            mHeaderNameView.setText(hasName ? name : "");
            mHeaderNameView.setVisibility(hasName ? View.VISIBLE : View.GONE);
        }
        if (mSubsHeaderView != null) {
            mSubsHeaderView.setText(hasSubs ? subscriberCount : "");
            mSubsHeaderView.setVisibility(hasSubs ? View.VISIBLE : View.GONE);
        }
        if (mHeaderView != null) {
            mHeaderView.setVisibility(View.VISIBLE);
        }
        if (mAppBar != null) {
            mAppBar.post(() -> updateHeaderCollapseVisuals(mAppBar, mAppBarOffset));
        }
    }

    private static Video firstPlayable(VideoGroup group) {
        if (group.getVideos() == null) {
            return null;
        }
        for (Video video : group.getVideos()) {
            if (video != null && video.videoId != null) {
                return video;
            }
        }
        return null;
    }

    @Override
    public void onResume() {
        super.onResume();
        applyDecorTheme();
        if (mChannelAurora != null) {
            mChannelAurora.setPaused(false);
        }
        if (mAvatarRingDrawable != null) {
            mAvatarRingDrawable.start();
        }
        consumePendingFastSessionIfAny();
        // Back from the player: the presenter pushes changed percent-watched as ACTION_SYNC.
        // Skip the first resume (right after creation) so it doesn't consume the changes
        // before the screen underneath gets them (same guard as MobileSearchFragment).
        if (!mFragmentCreated && mPresenter != null) {
            mPresenter.onViewResumed();
        }
        mFragmentCreated = false;
    }

    @Override
    public void onPause() {
        super.onPause();
        if (mChannelAurora != null) {
            mChannelAurora.setPaused(true);
        }
        if (mAvatarRingDrawable != null) {
            mAvatarRingDrawable.stop();
        }
    }

    private void applyDecorTheme() {
        Context ctx = getContext();
        if (ctx == null) return;
        MobileDecorPrefs.AccentPack pack = MobileDecorPrefs.getAccentPack(ctx);
        MobileDecorPrefs.MotionLevel motion = MobileDecorPrefs.getMotionLevel(ctx);
        float d = ctx.getResources().getDisplayMetrics().density;
        if (mChannelAurora != null) {
            mChannelAurora.applyDecor(pack, motion);
            mChannelAurora.setPaused(!isResumed());
        }
        if (mChannelAccentLine != null) {
            mChannelAccentLine.setBackground(KakashiPaletteEngine.createGradientBarDrawable(pack));
        }
        if (mAvatarRing != null) {
            if (mAvatarRingDrawable == null) {
                mAvatarRingDrawable = new AnimatedGradientBorderDrawable(
                        35f * d, 2.2f * d, 0x00000000, 0, true);
                mAvatarRing.setBackground(mAvatarRingDrawable);
            }
            mAvatarRingDrawable.setPalette(pack, motion);
            if (isResumed()) {
                mAvatarRingDrawable.start();
            }
        }
        if (mTabs != null) {
            int idleColor = getResources().getColor(R.color.mobile_text_secondary);
            mTabs.setSelectedTabIndicatorColor(pack.accentColor);
            mTabs.setTabTextColors(idleColor, pack.accentColor);
        }
        if (mSwipeRefresh != null) {
            mSwipeRefresh.setColorSchemeColors(pack.accentColor, pack.accentSecondary, pack.accentTertiary);
        }
        updateSubscribeButton();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (mFastSession != null) {
            mFastSession.detach(mFastListener);
            mFastSession.cancel();
            mFastSession = null;
        }
        if (mTabsMediator != null) {
            mTabsMediator.detach();
            mTabsMediator = null;
        }
        if (mTabsAdapter != null && mTabDataObserver != null) {
            try {
                mTabsAdapter.unregisterAdapterDataObserver(mTabDataObserver);
            } catch (IllegalStateException ignored) {}
            mTabDataObserver = null;
        }
        if (mAppBar != null && mAppBarOffsetListener != null) {
            mAppBar.removeOnOffsetChangedListener(mAppBarOffsetListener);
            mAppBarOffsetListener = null;
        }
        if (mPager != null) {
            if (mPageChangeCallback != null) {
                mPager.unregisterOnPageChangeCallback(mPageChangeCallback);
                mPageChangeCallback = null;
            }
            mPager.setAdapter(null);
        }
        disposeTabFetchActions();
        RxHelper.disposeActions(mSubscribeAction, mHeaderAction, mSortOptionsAction, mSortAction);
        mPager = null;
        mTabs = null;
        mSwipeRefresh = null;
        mProgressBar = null;
        mTitleView = null;
        mSubscribeButton = null;
        mBellButton = null;
        mAppBar = null;
        mHeaderView = null;
        if (mChannelAurora != null) {
            mChannelAurora.setPaused(true);
            mChannelAurora = null;
        }
        if (mAvatarRingDrawable != null) {
            mAvatarRingDrawable.stop();
            mAvatarRingDrawable = null;
        }
        mAvatarRing = null;
        mChannelAccentLine = null;
        mAvatarView = null;
        mHeaderNameView = null;
        mSubsHeaderView = null;
        mSearchBar = null;
        mSearchInput = null;
        mSortScroll = null;
        mSortChips = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mTabsMediator != null) {
            mTabsMediator.detach();
            mTabsMediator = null;
        }
        disposeTabFetchActions();
        RxHelper.disposeActions(mSubscribeAction, mHeaderAction, mSortOptionsAction, mSortAction);
        if (mPresenter != null && mPresenter.getView() == this) {
            mPresenter.onViewDestroyed();
        }
    }

    private void disposeTabFetchActions() {
        for (int i = 0; i < mTabFetchActions.size(); i++) {
            RxHelper.disposeActions(mTabFetchActions.valueAt(i));
        }
        mTabFetchActions.clear();
    }

    private void initTabsForChannel() {
        if (mTabsAdapter == null || !isAdded()) {
            return;
        }
        String channelId = mPresenter != null ? mPresenter.getChannelId() : null;
        if (channelId != null) {
            mTabsAdapter.initStandardTabs(
                    getString(R.string.mobile_channel_tab_home),
                    getString(R.string.mobile_channel_tab_videos),
                    getString(R.string.mobile_channel_tab_shorts),
                    getString(R.string.mobile_channel_tab_live),
                    getString(R.string.mobile_channel_tab_playlists),
                    getString(R.string.mobile_channel_tab_posts));
            mStandardTabsActive = true;
            if (mPager != null) {
                mPager.setCurrentItem(0, false);
            }
        } else {
            mStandardTabsActive = false;
        }
        updateTabStripVisibility();
        updateSortChipsVisibility();
    }

    private void updateHeaderCollapseVisuals(@Nullable AppBarLayout bar, int verticalOffset) {
        int range = bar != null ? bar.getTotalScrollRange() : 0;
        boolean headerVisible = mHeaderView != null && mHeaderView.getVisibility() == View.VISIBLE;
        boolean hasHeaderName = mHeaderNameView != null && !TextUtils.isEmpty(mHeaderNameView.getText());
        if (mHeaderView != null && headerVisible) {
            mHeaderView.setAlpha(ChannelTabsPolicy.computeHeaderAlpha(verticalOffset, range));
        }
        if (mTitleView != null) {
            mTitleView.setAlpha(ChannelTabsPolicy.computeToolbarTitleAlpha(
                    headerVisible, hasHeaderName, verticalOffset, range));
        }
    }

    private void updateSwipeRefreshEnabled() {
        if (mSwipeRefresh != null) {
            mSwipeRefresh.setEnabled(ChannelTabsPolicy.shouldEnableSwipeRefresh(
                    mAppBarOffset, mPagerScrollState, false));
        }
    }

    private boolean currentPageCanScrollUp() {
        RecyclerView grid = currentPageGrid();
        return grid != null && grid.canScrollVertically(-1);
    }

    private void updateTabStripVisibility() {
        if (mTabs != null && mTabsAdapter != null) {
            mTabs.setVisibility(mTabsAdapter.getItemCount() > 1 ? View.VISIBLE : View.GONE);
        }
    }

    /** The grid {@link RecyclerView} of the page currently shown by the pager, or null. */
    private RecyclerView currentPageGrid() {
        if (mPager == null || !(mPager.getChildAt(0) instanceof RecyclerView)) {
            return null;
        }
        RecyclerView inner = (RecyclerView) mPager.getChildAt(0);
        RecyclerView.ViewHolder holder = inner.findViewHolderForAdapterPosition(mPager.getCurrentItem());
        return holder != null ? holder.itemView.findViewById(R.id.tab_grid) : null;
    }

    // ----- ChannelView -----

    @Override
    public void update(VideoGroup group) {
        if (group == null || mTabsAdapter == null) {
            return;
        }
        switch (group.getAction()) {
            case VideoGroup.ACTION_REPLACE:
                if (group.getPosition() >= 0) {
                    // Positioned replace (in-channel search): show as a dedicated Search tab at 0.
                    if (!group.isEmpty()) {
                        String title = group.getId() == SEARCH_GROUP_ID && mSearchQuery != null
                                ? getString(R.string.mobile_channel_search_tab, mSearchQuery) : group.getTitle();
                        int idx = mTabsAdapter.putSearchTab(group, title);
                        mPager.setCurrentItem(idx, false);
                        if (mAppBar != null) {
                            mAppBar.setExpanded(true, true);
                        }
                        updateSortChipsVisibility();
                        scrollCurrentPageToTop();
                    }
                    break;
                }
                // A full replace wipes the tabs before re-initializing standard YouTube tabs.
                mChannelGeneration++;
                disposeTabFetchActions();
                mFetchedTabs.clear();
                mFirstPlainVideoGroup = null;
                mInitialLoadFinished = false;
                mTabsAdapter.clear();
                initTabsForChannel();
                resetSortTab();
                if (!group.isEmpty()) {
                    handleIncomingGroup(group);
                }
                break;
            case VideoGroup.ACTION_REMOVE:
            case VideoGroup.ACTION_REMOVE_AUTHOR:
                mTabsAdapter.removeVideos(group.getVideos());
                break;
            case VideoGroup.ACTION_SYNC:
                // Percent-watched refresh (e.g. back from the player): redraw the watched bars.
                mTabsAdapter.syncVideos(group.getVideos());
                break;
            default: // ACTION_APPEND / ACTION_PREPEND — continuation appends, new rows route into tabs.
                if (!group.isEmpty()) {
                    handleIncomingGroup(group);
                }
                break;
        }
    }

    private void handleIncomingGroup(VideoGroup group) {
        boolean hideShorts = MobileShortsPrefs.isHidden(getContext());
        if (group == null || (hideShorts && group.isShorts())) {
            return;
        }
        if (mTabsAdapter.appendContinuation(group)) {
            return;
        }
        if (!mStandardTabsActive) {
            mTabsAdapter.appendFallbackGroup(group);
            maybeResolveSubscribedState(group);
            return;
        }
        mTabsAdapter.appendHomeShelf(group);
        routeGroupToBucketTab(group, hideShorts);
        // Hide center progress spinner immediately as soon as the first shelf is visible!
        if (mProgressBar != null) {
            mProgressBar.setVisibility(View.GONE);
        }
        if (!mShowingCachedL2) {
            maybeResolveSubscribedState(group);
        }
        maybeLoadSortOptionsForVideosTab();
    }

    private void routeGroupToBucketTab(VideoGroup group, boolean hideShorts) {
        int bucket = classifyGroup(group);
        switch (bucket) {
            case ChannelTabsPolicy.TAB_VIDEOS:
                if (!mTabsAdapter.hasTabContent(ChannelTabsPolicy.TAB_VIDEOS)) {
                    mTabsAdapter.setTabGroup(ChannelTabsPolicy.TAB_VIDEOS, group, false);
                }
                if (mFirstPlainVideoGroup == null && isPlainVideoGroup(group)) {
                    mFirstPlainVideoGroup = group;
                }
                break;
            case ChannelTabsPolicy.TAB_SHORTS:
                if (!hideShorts) {
                    mTabsAdapter.setTabGroup(ChannelTabsPolicy.TAB_SHORTS, group, true);
                }
                break;
            case ChannelTabsPolicy.TAB_LIVE:
                mTabsAdapter.setTabGroup(ChannelTabsPolicy.TAB_LIVE, group, true);
                break;
            case ChannelTabsPolicy.TAB_PLAYLISTS:
                mTabsAdapter.setTabGroup(ChannelTabsPolicy.TAB_PLAYLISTS, group, true);
                break;
            default:
                if (mFirstPlainVideoGroup == null && isPlainVideoGroup(group)) {
                    mFirstPlainVideoGroup = group;
                }
                break;
        }
    }

    private static int classifyGroup(VideoGroup group) {
        List<Video> videos = group.getVideos();
        int checked = 0;
        int playlistCount = 0;
        int liveCount = 0;
        if (videos != null) {
            for (Video v : videos) {
                if (v == null) {
                    continue;
                }
                checked++;
                if (VideoCardAdapter.styleOf(v) == VideoCardAdapter.STYLE_PLAYLIST) {
                    playlistCount++;
                }
                if (v.isLive || v.isUpcoming) {
                    liveCount++;
                }
                if (checked >= 6) {
                    break;
                }
            }
        }
        boolean isPlaylist = checked > 0 && playlistCount * 2 >= checked;
        boolean isMostlyLive = checked > 0 && liveCount * 2 >= checked;
        return ChannelTabsPolicy.classifyGroup(group.getTitle(), group.isShorts(), isPlaylist, isMostlyLive);
    }

    private static boolean isPlainVideoGroup(VideoGroup group) {
        if (group == null || group.isShorts() || group.isEmpty()) {
            return false;
        }
        return firstPlayable(group) != null
                && VideoCardAdapter.styleOf(group.getVideos().get(0)) == VideoCardAdapter.STYLE_VIDEO;
    }

    private void maybeFetchSelectedTab(int position) {
        if (!mStandardTabsActive || mTabsAdapter == null || mPresenter == null) {
            return;
        }
        int tabType = mTabsAdapter.getTabType(position);
        if (!ChannelFastLoadPolicy.canStartLazyTabFetch(
                tabType,
                mInitialLoadFinished,
                mFirstBatchReceived,
                mTabsAdapter.hasTabContent(tabType),
                mFetchedTabs.contains(tabType),
                mTabsAdapter.isTabLoading(tabType))) {
            return;
        }
        if (tabType == ChannelTabsPolicy.TAB_POSTS) {
            String channelId = mPresenter.getChannelId();
            if (channelId == null) {
                mTabsAdapter.markTabEmpty(tabType);
                return;
            }
            mFetchedTabs.add(tabType);
            mTabsAdapter.setTabLoading(tabType, true);
            mPostsNextToken = null;
            mPostsLoadingMore = false;
            final int gen = mChannelGeneration;
            MobileChannelCommunityLoader.load(channelId, null, new MobileChannelCommunityLoader.Callback() {
                @Override
                public void onLoaded(@NonNull ChannelCommunityParser.ParsedPage page) {
                    if (!isAdded() || mTabsAdapter == null || gen != mChannelGeneration) return;
                    mPostsNextToken = page.nextToken;
                    mTabsAdapter.setCommunityPosts(page.posts, false);
                }

                @Override
                public void onError() {
                    if (!isAdded() || mTabsAdapter == null || gen != mChannelGeneration) return;
                    mPostsNextToken = null;
                    mTabsAdapter.markTabEmpty(ChannelTabsPolicy.TAB_POSTS);
                }
            });
            return;
        }
        String params = ChannelTabsPolicy.paramsForTab(tabType);
        String channelId = mPresenter.getChannelId();
        ContentService service = YouTubeServiceManager.instance().getContentService();
        if (params == null || channelId == null || service == null) {
            if (mInitialLoadFinished) {
                mTabsAdapter.markTabEmpty(tabType);
            }
            return;
        }
        mFetchedTabs.add(tabType);
        mTabsAdapter.setTabLoading(tabType, true);

        final int gen = mChannelGeneration;
        final boolean hideShorts = MobileShortsPrefs.isHidden(getContext());
        Video req = new Video();
        req.channelId = channelId;
        req.playlistParams = params;

        RxHelper.disposeActions(mTabFetchActions.get(tabType));
        Disposable action = RxHelper.execute(
                service.getChannelObserve(SimpleMediaItem.from(req)),
                (List<MediaGroup> mediaGroups) -> {
                    if (!isAdded() || mTabsAdapter == null || gen != mChannelGeneration || mediaGroups == null) {
                        return;
                    }
                    for (MediaGroup mg : mediaGroups) {
                        if (mg == null || mg.isEmpty()) {
                            continue;
                        }
                        VideoGroup vg = VideoGroup.from(mg);
                        if (vg == null || vg.isEmpty() || (hideShorts && vg.isShorts())) {
                            continue;
                        }
                        int bucket = classifyGroup(vg);
                        if (bucket == tabType) {
                            mTabsAdapter.setTabGroup(tabType, vg, tabType != ChannelTabsPolicy.TAB_VIDEOS);
                            maybeResolveSubscribedState(vg);
                            if (tabType == ChannelTabsPolicy.TAB_VIDEOS) {
                                maybeLoadSortOptionsForVideosTab();
                            }
                        } else if (bucket != ChannelTabsPolicy.TAB_HOME
                                && ChannelTabsPolicy.shouldShowTab(bucket, hideShorts)
                                && !mTabsAdapter.hasTabContent(bucket)) {
                            // If the backend returned all web tabs together, populate other empty tabs too.
                            mTabsAdapter.setTabGroup(bucket, vg, bucket != ChannelTabsPolicy.TAB_VIDEOS);
                        }
                    }
                },
                error -> finishLazyTabFetch(tabType, gen),
                () -> finishLazyTabFetch(tabType, gen));
        mTabFetchActions.put(tabType, action);
    }

    private void loadMoreCommunityPosts() {
        if (!isAdded() || mTabsAdapter == null || mPresenter == null
                || mPostsLoadingMore || TextUtils.isEmpty(mPostsNextToken)) {
            return;
        }
        String channelId = mPresenter.getChannelId();
        if (TextUtils.isEmpty(channelId)) {
            return;
        }
        mPostsLoadingMore = true;
        final String token = mPostsNextToken;
        final int gen = mChannelGeneration;
        MobileChannelCommunityLoader.load(channelId, token, new MobileChannelCommunityLoader.Callback() {
            @Override
            public void onLoaded(@NonNull ChannelCommunityParser.ParsedPage page) {
                mPostsLoadingMore = false;
                if (!isAdded() || mTabsAdapter == null || gen != mChannelGeneration) return;
                mPostsNextToken = TextUtils.equals(token, page.nextToken) ? null : page.nextToken;
                if (!page.posts.isEmpty()) {
                    mTabsAdapter.setCommunityPosts(page.posts, true);
                }
            }

            @Override
            public void onError() {
                mPostsLoadingMore = false;
            }
        });
    }

    private void finishLazyTabFetch(int tabType, int gen) {
        if (!isAdded() || mTabsAdapter == null || gen != mChannelGeneration) {
            return;
        }
        if (tabType == ChannelTabsPolicy.TAB_VIDEOS
                && !mTabsAdapter.hasTabContent(ChannelTabsPolicy.TAB_VIDEOS)
                && mFirstPlainVideoGroup != null) {
            mTabsAdapter.setTabGroup(ChannelTabsPolicy.TAB_VIDEOS, mFirstPlainVideoGroup, false);
        }
        mTabsAdapter.setTabLoading(tabType, false);
        if (!mTabsAdapter.hasTabContent(tabType)) {
            mTabsAdapter.markTabEmpty(tabType);
        }
    }

    @Override
    public void setPosition(int index) {
        // Touch UI: no D-pad focus to restore. The in-channel search result is already
        // selected as its own tab in update() (upstream calls setPosition(1) after it).
    }

    @Override
    public void showProgressBar(boolean show) {
        // While pull-to-refresh is active the SwipeRefreshLayout spinner stands in for
        // the centre bar; don't show both.
        if (mProgressBar != null) {
            mProgressBar.setVisibility(show && !mSwipeRefreshing ? View.VISIBLE : View.GONE);
        }
        if (!show) {
            stopSwipeRefresh();
            if (mStandardTabsActive && !mInitialLoadFinished && mTabsAdapter != null) {
                mInitialLoadFinished = true;
                if (!mTabsAdapter.hasTabContent(ChannelTabsPolicy.TAB_HOME)) {
                    mTabsAdapter.markTabEmpty(ChannelTabsPolicy.TAB_HOME);
                }
                if (mPager != null) {
                    maybeFetchSelectedTab(mPager.getCurrentItem());
                }
            }
        }
    }

    private void stopSwipeRefresh() {
        mSwipeRefreshing = false;
        if (mSwipeRefresh != null) {
            mSwipeRefresh.setRefreshing(false);
        }
    }

    @Override
    public void clear() {
        mChannelGeneration++;
        disposeTabFetchActions();
        RxHelper.disposeActions(mHeaderAction, mSubscribeAction, mSortOptionsAction, mSortAction);
        mHeaderAction = null;
        mSubscribeAction = null;
        mSortOptionsAction = null;
        mSortAction = null;
        mFetchedTabs.clear();
        mPostsNextToken = null;
        mPostsLoadingMore = false;
        mFirstPlainVideoGroup = null;
        mInitialLoadFinished = false;
        mFirstBatchReceived = false;
        mShowingCachedL2 = false;
        mStandardTabsActive = false;
        if (mTabsAdapter != null) {
            mTabsAdapter.clear();
        }
        mSortOptions = null;
        mSortIdx = 0;
        if (mSortChips != null) {
            mSortChips.removeAllViews();
        }
        mNotificationStates = null;
        mSubscribed = false;
        mSubscriptionResolved = false;
        mUserToggledSubscribe = false;
        if (mHeaderView != null) {
            mHeaderView.setVisibility(View.GONE);
            mHeaderView.setAlpha(1f);
        }
        if (mAvatarView != null) {
            mAvatarView.setImageDrawable(null);
        }
        if (mHeaderNameView != null) {
            mHeaderNameView.setText("");
        }
        if (mSubsHeaderView != null) {
            mSubsHeaderView.setText("");
        }
        if (mBellButton != null) {
            mBellButton.setVisibility(View.GONE);
        }
        if (mAppBar != null) {
            mAppBar.setExpanded(true, false);
            mAppBarOffset = 0;
        }
        if (mSearchBar != null && mSearchInput != null) {
            closeSearch();
        }
        Video channel = mPresenter != null ? mPresenter.getChannel() : null;
        String channelTitle = channel != null && channel.getTitle() != null ? channel.getTitle() : "";
        if (mTitleView != null) {
            mTitleView.setText(channelTitle);
            mTitleView.setAlpha(1f);
        }
        if (mHeaderNameView != null) {
            mHeaderNameView.setText(channelTitle);
        }
        initTabsForChannel();
        setupSubscribeButton(channel);
        resetSortTab();
        updateSwipeRefreshEnabled();
    }

    // ----- sort (Latest / Popular / Oldest) -----

    /** Lazily loads Videos sort chips ONLY once the user actually views the Videos tab. */
    private void maybeLoadSortOptionsForVideosTab() {
        if (!mStandardTabsActive || mPager == null || mTabsAdapter == null || mPresenter == null) {
            return;
        }
        int activeTab = mTabsAdapter.getTabType(mPager.getCurrentItem());
        String channelId = mPresenter.getChannelId();
        if (!ChannelFastLoadPolicy.shouldFetchSortOptionsNow(
                activeTab, mSortOptionsRequested, !TextUtils.isEmpty(channelId))) {
            return;
        }
        mSortOptionsRequested = true;
        mSortIdx = 0;
        if (mSortOptions != null) {
            bindSortChips();
        } else {
            loadSortOptions();
        }
    }

    private void resetSortTab() {
        mSortOptionsRequested = false;
        RxHelper.disposeActions(mSortAction);
        updateSortChipsVisibility();
    }

    private void loadSortOptions() {
        String channelId = mPresenter != null ? mPresenter.getChannelId() : null;
        ContentService service = YouTubeServiceManager.instance().getContentService();
        if (channelId == null || service == null || RxHelper.isAnyActionRunning(mSortOptionsAction)) {
            return;
        }
        mSortOptionsAction = RxHelper.execute(service.getChannelSortingOptionsObserve(channelId),
                (List<MediaGroup> options) -> {
                    if (!isAdded()) {
                        return;
                    }
                    mSortOptions = options;
                    bindSortChips();
                },
                error -> {});
    }

    private void bindSortChips() {
        if (mSortChips == null || getContext() == null) {
            return;
        }
        mSortChips.removeAllViews();
        if (mSortOptions != null) {
            float density = getResources().getDisplayMetrics().density;
            int padH = Math.round(12 * density);
            int padV = Math.round(6 * density);
            for (int i = 0; i < mSortOptions.size(); i++) {
                MediaGroup option = mSortOptions.get(i);
                if (option == null || TextUtils.isEmpty(option.getTitle())) {
                    continue;
                }
                final int idx = i;
                boolean selected = i == mSortIdx;
                TextView chip = new TextView(getContext());
                chip.setText(option.getTitle());
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                chip.setBackgroundResource(R.drawable.bg_sort_chip);
                chip.setPadding(padH, padV, padH, padV);
                chip.setSelected(selected);
                chip.setTextColor(getResources().getColor(
                        selected ? R.color.brand_accent_on : R.color.mobile_text_primary));
                chip.setOnClickListener(c -> onSortChipClicked(idx));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMarginEnd(Math.round(8 * density));
                mSortChips.addView(chip, lp);
            }
        }
        updateSortChipsVisibility();
    }

    private void onSortChipClicked(int idx) {
        ContentService service = YouTubeServiceManager.instance().getContentService();
        if (idx == mSortIdx || mSortOptions == null || idx >= mSortOptions.size() || service == null) {
            return;
        }
        final int prevSortIdx = mSortIdx;
        mSortIdx = idx;
        bindSortChips();
        RxHelper.disposeActions(mSortAction);
        showProgressBar(true);
        // Same as upstream ChannelPresenter.onSearchSettingsClicked: each option is a
        // continuation that loads the Videos tab in that order.
        mSortAction = RxHelper.execute(service.continueGroupObserve(mSortOptions.get(idx)),
                (MediaGroup mediaGroup) -> {
                    showProgressBar(false);
                    if (!isAdded() || mediaGroup == null || mTabsAdapter == null) {
                        return;
                    }
                    VideoGroup sorted = VideoGroup.from(mediaGroup);
                    sorted.setId(SORT_GROUP_ID);
                    mTabsAdapter.replaceTabByType(ChannelTabsPolicy.TAB_VIDEOS, sorted);
                    scrollCurrentPageToTop();
                },
                error -> {
                    showProgressBar(false);
                    if (isAdded() && mSortIdx == idx) {
                        mSortIdx = prevSortIdx;
                        bindSortChips();
                    }
                });
    }

    private void updateSortChipsVisibility() {
        if (mSortScroll == null) {
            return;
        }
        boolean show = mStandardTabsActive && mSortChips != null && mSortChips.getChildCount() > 1
                && mPager != null && mTabsAdapter != null
                && mTabsAdapter.getTabType(mPager.getCurrentItem()) == ChannelTabsPolicy.TAB_VIDEOS;
        mSortScroll.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    // ----- in-channel search -----

    private void setupSearch(View root) {
        root.findViewById(R.id.btn_channel_search).setOnClickListener(v -> {
            if (mSearchBar.getVisibility() == View.VISIBLE) {
                submitSearch();
            } else {
                mSearchBar.setVisibility(View.VISIBLE);
                if (mAppBar != null) {
                    mAppBar.setExpanded(true, true);
                }
                mSearchInput.requestFocus();
                showKeyboard(true);
            }
        });
        root.findViewById(R.id.btn_channel_search_close).setOnClickListener(v -> closeSearch());
        mSearchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                submitSearch();
                return true;
            }
            return false;
        });
    }

    private void submitSearch() {
        String query = mSearchInput.getText() != null ? mSearchInput.getText().toString().trim() : "";
        if (query.isEmpty() || mPresenter == null) {
            return;
        }
        mSearchQuery = query;
        showKeyboard(false);
        mSearchInput.clearFocus();
        mPresenter.onSearchSubmit(query);
    }

    private void closeSearch() {
        showKeyboard(false);
        mSearchInput.setText("");
        mSearchInput.clearFocus();
        mSearchBar.setVisibility(View.GONE);
        mSearchQuery = null;
        if (mTabsAdapter != null) {
            mTabsAdapter.removeSearchTab();
        }
        updateSortChipsVisibility();
    }

    private void showKeyboard(boolean show) {
        InputMethodManager imm = getContext() != null
                ? (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE) : null;
        if (imm == null || mSearchInput == null) {
            return;
        }
        if (show) {
            imm.showSoftInput(mSearchInput, InputMethodManager.SHOW_IMPLICIT);
        } else {
            imm.hideSoftInputFromWindow(mSearchInput.getWindowToken(), 0);
        }
    }

    private void scrollCurrentPageToTop() {
        if (mPager == null) {
            return;
        }
        mPager.post(() -> {
            RecyclerView grid = currentPageGrid();
            if (grid != null) {
                grid.scrollToPosition(0);
            }
        });
    }

    // Hosting activity declares configChanges="orientation|..." so it is NOT recreated on
    // rotation; re-read the grid span (values-sw600dp-land widens it) and re-flow every tab.
    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (mTabsAdapter != null) {
            int width = getResources().getDisplayMetrics().widthPixels;
            int span = getResources().getInteger(R.integer.mobile_feed_span);
            int shelfWidth = width * getResources().getInteger(R.integer.mobile_shelf_card_percent) / 100;
            mTabsAdapter.setSize(width, span, shelfWidth);
        }
        // The re-flow repopulates the tab strip, which scrolls back to the start; bring the
        // selected tab back into view.
        if (mTabs != null && mPager != null) {
            mTabs.post(() -> {
                if (!isAdded() || mTabs == null || mPager == null) {
                    return;
                }
                mTabs.setScrollPosition(mPager.getCurrentItem(), 0f, true);
            });
        }
    }

    // ----- callbacks -----

    private final VideoCardAdapter.OnVideoAction mVideoClick = video -> {
        if (mPresenter != null) {
            mPresenter.onVideoItemSelected(video);
            mPresenter.onVideoItemClicked(video);
        }
    };

    private final VideoCardAdapter.OnVideoAction mVideoLongClick = video -> {
        android.app.Activity act = getActivity();
        if (video == null || act == null) {
            return;
        }
        MobileVideoActionsSheet.Options opts = new MobileVideoActionsSheet.Options();
        String curChannelId = mPresenter != null ? mPresenter.getChannelId() : null;
        opts.inSameChannel = TextUtils.isEmpty(video.channelId)
                || TextUtils.equals(video.channelId, curChannelId);
        if (OfflineSupport.isSupported()
                && VideoCardAdapter.styleOf(video) == VideoCardAdapter.STYLE_PLAYLIST) {
            opts.onDownloadPlaylist = () -> {
                ContentService cs = YouTubeServiceManager.instance().getContentService();
                if (cs == null || getActivity() == null) return;
                final Context appCtx = getActivity().getApplicationContext();
                MessageHelpers.showMessage(appCtx, getString(R.string.mobile_offline_playlist_fetching));
                RxHelper.execute(
                        cs.getGroupObserve(video.mediaItem != null
                                ? video.mediaItem : SimpleMediaItem.from(video)),
                        mg -> {
                            android.app.Activity liveAct = getActivity();
                            if (!isAdded() || mg == null || liveAct == null || liveAct.isFinishing()
                                    || (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.JELLY_BEAN_MR1
                                            && liveAct.isDestroyed())) {
                                return;
                            }
                            VideoGroup vg = VideoGroup.from(mg);
                            OfflineDownloads.savePlaylistWithNotice(liveAct,
                                    vg != null ? vg.getVideos() : null, video.getTitle());
                        },
                        err -> {
                            if (isAdded()) {
                                MessageHelpers.showMessage(appCtx, appCtx.getString(R.string.mobile_offline_playlist_empty));
                            }
                        });
            };
        }
        opts.onFallbackMore = () -> {
            if (mPresenter != null) {
                mPresenter.onVideoItemLongClicked(video);
            }
        };
        MobileVideoActionsSheet.show(act, video, opts);
    };
}
