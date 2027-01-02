package com.liskovsoft.smartyoutubetv2.mobile.ui.main;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.ComponentCallbacks2;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.bumptech.glide.Glide;
import com.bumptech.glide.GlideBuilder;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.bitmap_recycle.LruArrayPool;
import com.bumptech.glide.load.engine.bitmap_recycle.LruBitmapPool;
import com.bumptech.glide.load.engine.cache.LruResourceCache;
import com.bumptech.glide.load.engine.cache.MemorySizeCalculator;
import com.bumptech.glide.request.RequestOptions;

import com.liskovsoft.smartyoutubetv2.common.app.views.AddDeviceView;
import com.liskovsoft.smartyoutubetv2.common.app.views.AppDialogView;
import com.liskovsoft.smartyoutubetv2.common.app.views.BrowseView;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelUploadsView;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.common.app.views.SearchView;
import com.liskovsoft.smartyoutubetv2.common.app.views.SignInView;
import com.liskovsoft.smartyoutubetv2.common.app.views.SplashView;
import com.liskovsoft.smartyoutubetv2.common.app.views.ViewManager;
import com.liskovsoft.smartyoutubetv2.common.app.views.WebBrowserView;
import com.google.android.exoplayer2.audio.AudioFocusManager;
import com.google.android.exoplayer2.audio.DefaultAudioSink;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.sharedutils.okhttp.OkHttpManager;
import com.liskovsoft.sharedutils.prefs.GlobalPreferences;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.WatchProgressPolicy;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.service.SidebarService;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.settings.GeneralSettingsPresenter;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.other.ExoPlayerInitializer;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;
import com.liskovsoft.smartyoutubetv2.common.prefs.AppPrefs;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData;
import com.liskovsoft.smartyoutubetv2.common.proxy.ProxyManager;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MobileActivity;
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.ChannelAvatarLoader;
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.MobileBrowseActivity;
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.SectionMemoryCache;
import com.liskovsoft.smartyoutubetv2.mobile.ui.channel.MobileChannelActivity;
import com.liskovsoft.smartyoutubetv2.mobile.ui.channeluploads.MobileChannelUploadsActivity;
import com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs.MobileAppDialogActivity;
import com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs.MobileCommentComposer;
import com.liskovsoft.smartyoutubetv2.mobile.ui.miniplayer.MiniPlayerState;
import com.liskovsoft.smartyoutubetv2.mobile.ui.miniplayer.MiniPlayerTasks;
import com.liskovsoft.smartyoutubetv2.mobile.nativecore.TubeTubeRustBridge;
import com.liskovsoft.smartyoutubetv2.mobile.notifications.NotificationPollWorker;
import com.liskovsoft.smartyoutubetv2.mobile.stats.StatsReporter;
import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.BluetoothAudioStabilityPolicy;
import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.MobileAudioFxController;
import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.MobileLiveChatSender;
import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.MobilePlaybackActivity;
import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.SingleVideoDiskCache;
import com.liskovsoft.smartyoutubetv2.mobile.ui.playback.VideoQualitySelector;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileCardAvatarPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileIncognitoPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileNotificationPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobilePlayerStylePrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileShortsPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileThemePrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.search.MobileSearchActivity;
import com.liskovsoft.smartyoutubetv2.mobile.ui.signin.MobileSignInActivity;
import com.liskovsoft.smartyoutubetv2.tv.ui.adddevice.AddDeviceActivity;
import com.liskovsoft.smartyoutubetv2.tv.ui.main.MainApplication;
import com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity;
import com.liskovsoft.smartyoutubetv2.tv.ui.webbrowser.WebBrowserActivity;

/**
 * Application class for the phone (stmobile) flavor.
 *
 * Overrides view routing so the phone build uses its own native portrait screens
 * ({@link MobileBrowseActivity}, {@link MobileSearchActivity}, ...) instead of the TV
 * Leanback ones. The remaining screens are reused from the TV code unchanged (later
 * phases will replace them in turn).
 */
public class MobileApplication extends MainApplication {
    /**
     * Re-applies the notifications-section default whenever the active account changes.
     *
     * The sidebar is per-account state ({@code AppPrefs.getSidebarData} is profile-keyed), and
     * SidebarService reloads it on every account switch — so a one-shot enable would only ever
     * reach the account active at boot. This listener fires after SidebarService has reloaded the
     * new account's sidebar (plain listeners run after it), re-adding the section for that account.
     * {@code enableSection} is idempotent, so this never duplicates. Held as a field because
     * AppPrefs keeps listeners in a WeakHashSet and would otherwise let it be collected.
     */
    private final AppPrefs.ProfileChangeListener mEnableNotificationsSection = () -> {
        SidebarService sidebar = SidebarService.instance(this);
        sidebar.enableSection(MediaGroup.TYPE_NOTIFICATIONS, true);
        sidebar.enableSection(MediaGroup.TYPE_MUSIC, true);
        sidebar.enableSection(MediaGroup.TYPE_GAMING, true);
        sidebar.enableSection(MediaGroup.TYPE_SHORTS, !MobileShortsPrefs.isHidden(this));
        // Account switched: forget the previous account's seen uploads so the new account
        // seeds fresh (no cross-account false alerts) and re-evaluate the poll schedule.
        MobileNotificationPrefs.clearSeenIds(this);
        NotificationPollWorker.schedule(this);
        healCorruptedVideoFormat();
        defaultBackgroundPlaybackOnce();
        ensurePhoneNetworkDefaultsForActiveProfile();
    };

    private static final long BACKGROUND_TRIM_DELAY_MS = 1_500L;
    private static final long BACKGROUND_GC_DELAY_MS = 2_500L;
    /** Idle background threshold after which NAT/firewall may have dropped keep-alive TCP sockets. */
    static final long LONG_BACKGROUND_SOCKET_EVICT_MS = AppResumeRecoveryPolicy.SOCKET_EVICT_IDLE_MS;
    /** Long idle threshold after which cached YouTube format URLs / tokens may have expired. */
    static final long STALE_FORMAT_CACHE_IDLE_MS = AppResumeRecoveryPolicy.FORMAT_CACHE_IDLE_MS;
    private static final int GLIDE_MAX_MEM_CACHE_BYTES = 10 * 1024 * 1024;
    private static final int GLIDE_MAX_BITMAP_POOL_BYTES = 6 * 1024 * 1024;
    private static final int GLIDE_ARRAY_POOL_BYTES = 1 * 1024 * 1024;

    private static volatile MobileApplication sInstance;
    private static final java.util.concurrent.atomic.AtomicLong sResumeEpoch =
            new java.util.concurrent.atomic.AtomicLong(0L);
    private static final java.util.concurrent.ExecutorService sRecoveryExecutor =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "TubeTube-NetRecovery");
                t.setDaemon(true);
                return t;
            });

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private java.lang.ref.WeakReference<Activity> mForeground;
    private java.lang.ref.WeakReference<Activity> mActiveSplash;
    private java.lang.ref.WeakReference<Runnable> mAppBackgroundListener;
    private boolean mForegroundStopped;
    private boolean mSplashActive;
    private int mHomeTaskId = -1;
    private int mStartedActivityCount;
    private boolean mBackgroundTrimmed;
    private long mLastBackgroundTrimElapsedMs = -1L;
    private boolean mPoTokenReleasedThisBgStay;
    private long mBackgroundedAtElapsedMs;
    private volatile long mLastBackgroundDurationMs;

    /** True while at least one TubeTube activity is started (e.g. Home, Description, Comments, Player). */
    public static boolean isAppInForeground() {
        MobileApplication app = sInstance;
        return app != null && app.mStartedActivityCount > 0;
    }

    /** Monotonic counter incremented every time the app transitions from background to foreground. */
    public static long getResumeEpoch() {
        return sResumeEpoch.get();
    }

    /** Duration (ms) of the most recent background stay before returning to foreground. */
    public static long getLastBackgroundDurationMs() {
        MobileApplication app = sInstance;
        return app != null ? app.mLastBackgroundDurationMs : 0L;
    }

    /** Pure helper: whether returning after {@code bgDurationMs} should evict stale idle sockets. */
    static boolean shouldEvictIdleSocketsOnResume(long bgDurationMs) {
        return AppResumeRecoveryPolicy.shouldEvictIdleSockets(bgDurationMs);
    }

    /** Pure helper: whether returning after {@code bgDurationMs} should drop stale format cache. */
    static boolean shouldInvalidateFormatCacheOnResume(long bgDurationMs) {
        return AppResumeRecoveryPolicy.shouldInvalidateFormatCache(bgDurationMs);
    }

    private static final java.util.concurrent.atomic.AtomicBoolean sFullResetInFlight =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final Object sFullResetLock = new Object();
    private static final java.util.List<Runnable> sFullResetWaiters = new java.util.ArrayList<>();

    /**
     * Runs {@code action} immediately if no long-background full session reset is executing,
     * otherwise queues it on the main Looper once reset completes (capped by a 2s failsafe).
     */
    public static void runAfterFullReset(Runnable action) {
        if (action == null) return;
        if (!sFullResetInFlight.get()) {
            action.run();
            return;
        }
        final java.util.concurrent.atomic.AtomicBoolean ran = new java.util.concurrent.atomic.AtomicBoolean(false);
        final Runnable once = () -> {
            if (ran.compareAndSet(false, true)) {
                action.run();
            }
        };
        synchronized (sFullResetLock) {
            if (!sFullResetInFlight.get()) {
                once.run();
                return;
            }
            sFullResetWaiters.add(once);
        }
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(once, 2_000L);
    }

    private static void finishFullResetWaiters() {
        java.util.List<Runnable> waiters;
        synchronized (sFullResetLock) {
            sFullResetInFlight.set(false);
            if (sFullResetWaiters.isEmpty()) {
                return;
            }
            waiters = new java.util.ArrayList<>(sFullResetWaiters);
            sFullResetWaiters.clear();
        }
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        for (Runnable r : waiters) {
            main.post(r);
        }
    }

    /**
     * Thread-safe replacement for MediaServiceCore's mutableMapOf authHeaders so concurrent OkHttp
     * interceptor reads during long-background resume can never hit ConcurrentModificationException.
     */
    static final class SafeAuthHeadersMap extends java.util.concurrent.ConcurrentHashMap<String, String> {
        SafeAuthHeadersMap() {
            super();
        }

        SafeAuthHeadersMap(java.util.Map<? extends String, ? extends String> initial) {
            super();
            if (initial != null) {
                putAll(initial);
            }
        }

        @Override
        public String put(String key, String value) {
            if (key == null) return null;
            if (value == null) return super.remove(key);
            return super.put(key, value);
        }

        @Override
        public void putAll(java.util.Map<? extends String, ? extends String> m) {
            if (m == null) return;
            for (java.util.Map.Entry<? extends String, ? extends String> e : m.entrySet()) {
                put(e.getKey(), e.getValue());
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void hardenRetrofitAuthHeadersOnce() {
        try {
            Class<?> cls = Class.forName("com.liskovsoft.googlecommon.common.helpers.RetrofitOkHttpHelper");
            java.lang.reflect.Field f = cls.getDeclaredField("authHeaders");
            f.setAccessible(true);
            Object current = f.get(null);
            if (current instanceof SafeAuthHeadersMap) {
                return;
            }
            java.util.Map initial = current instanceof java.util.Map ? (java.util.Map) current : null;
            f.set(null, new SafeAuthHeadersMap(initial));
            android.util.Log.i("TubeTubeNet", "Hardened RetrofitOkHttpHelper.authHeaders with ConcurrentHashMap");
        } catch (Throwable ignored) {
            // Best-effort hardening across JVM/ART versions (resume serialization also guards races).
        }
    }

    /** Registers a weak callback invoked the instant the entire TubeTube app enters background. */
    public static void setAppBackgroundListener(Runnable listener) {
        MobileApplication app = sInstance;
        if (app != null) {
            app.mAppBackgroundListener = listener != null ? new java.lang.ref.WeakReference<>(listener) : null;
        }
    }

    /** Clears the background callback only if it still points to {@code listener} (prevents dying Activity #1 wiping Activity #2). */
    public static void clearAppBackgroundListener(Runnable listener) {
        MobileApplication app = sInstance;
        if (app != null && app.mAppBackgroundListener != null && app.mAppBackgroundListener.get() == listener) {
            app.mAppBackgroundListener = null;
        }
    }

    private final Runnable mBackgroundTrimRunnable = () -> {
        if (mStartedActivityCount <= 0 && !mBackgroundTrimmed) {
            mBackgroundTrimmed = true;
            performBackgroundMemoryTrim("all_activities_stopped", false);
        }
    };

    /**
     * Runs once after ExoPlayer's async {@code NO_VIDEO} track release + {@code DefaultAllocator.trim()}
     * have returned freed 64 KB video chunks, encouraging Android 15 ART to {@code madvise(MADV_DONTNEED)}
     * Large Object Space pages back to the kernel while TubeTube runs in background MP3 mode.
     */
    private final Runnable mBackgroundGcRunnable = () -> {
        // Never force stop-the-world / concurrent ART GC while live background audio (especially
        // Bluetooth A2DP) is streaming; ART reclaims freed video chunks naturally without audio glitches.
        if (mStartedActivityCount <= 0
                && BluetoothAudioStabilityPolicy.shouldInvokeExplicitGcInBackground(isBackgroundPlaybackActive())) {
            Runtime.getRuntime().gc();
        }
    };

    @Override
    public void onCreate() {
        sInstance = this;
        // Apply the persisted Theme choice (System / Light / Dark) before any activity
        // is created so the first frame uses the correct values/ vs values-night/ tokens
        // - avoids a recreate-flicker on cold start.
        MobileThemePrefs.apply(this);
        // YouTube's notifications inbox endpoint is dead (HTTP 400 -> "Can't load content"), so the
        // Notifications tab shows the uploads the upload-notifications poll has picked up instead.
        // Set before super.onCreate() so it's in place before BrowsePresenter is ever created.
        BrowsePresenter.sNotificationsSource = () ->
                MobileNotificationPrefs.getMode(this) == MobileNotificationPrefs.MODE_ALL_SUBSCRIPTIONS
                        ? MobileNotificationPrefs.getHistory(this)
                        : java.util.Collections.emptyList();
        // Ensure GlobalPreferences singleton & process-wide runtime hooks are ALWAYS initialized
        // in Application.onCreate() — not only in SplashPresenter.runOnceTasks() — so Android
        // process death restoration from Recents directly onto Browse/Playback/Channel never
        // crashes on RxJava UndeliverableException or uninitialized services.
        RxHelper.setupGlobalErrorHandler();
        GlobalPreferences.instance(this);
        WatchProgressPolicy.setEnhancedResumeEnabled(true);
        MobileIncognitoPrefs.syncOnStartup(this);
        // Configure deep phone & Bluetooth A2DP/BLE AudioTrack PCM buffers (600ms-1.2s phone,
        // 1.0s-1.6s Bluetooth) + AudioTrack dead-object auto-recovery to eliminate background stutter.
        DefaultAudioSink.setMobileAudioBufferConfig(
                BluetoothAudioStabilityPolicy.PHONE_AUDIO_TRACK_MIN_BUFFER_US,
                BluetoothAudioStabilityPolicy.PHONE_AUDIO_TRACK_MAX_BUFFER_US,
                BluetoothAudioStabilityPolicy.BLUETOOTH_AUDIO_TRACK_MIN_BUFFER_US,
                BluetoothAudioStabilityPolicy.BLUETOOTH_AUDIO_TRACK_MAX_BUFFER_US);
        ExoPlayerInitializer.setAudioSessionHook(MobileAudioFxController.instance(this));
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.ErrorFixerController
                .setPoTokenResetHook(() -> {
                    // TvPoTokenProvider.reset() is lock-free; clear persisted token + TV cache immediately,
                    // and ALWAYS offload WebPoTokenProvider.reset() to sRecoveryExecutor to avoid AB-BA
                    // deadlock with PoTokenWebView4 waiting on the main thread while holding WebPoTokenGenLock.
                    clearKeptTvPoToken();
                    resetSinglePoTokenProvider("com.liskovsoft.youtubeapi.app.potokennp2.TvPoTokenProvider", true);
                    sRecoveryExecutor.execute(() ->
                            resetSinglePoTokenProvider("com.liskovsoft.youtubeapi.app.potokennp2.WebPoTokenProvider", true));
                });
        VideoStateService.instance(this);
        if (GeneralData.instance(this).isProxyEnabled()) {
            try {
                new ProxyManager(this).configureSystemProxy();
            } catch (Throwable ignored) {
            }
        }
        // Save crashes locally for the opt-in crash reports. Installed BEFORE super.onCreate() so
        // upstream's handler (MainApplication.setupGlobalExceptionHandler) wraps this one and the
        // exceptions it deliberately swallows are never recorded as crashes.
        StatsReporter.installCrashHandler(this);
        super.onCreate();
        hardenRetrofitAuthHeadersOnce();
        com.liskovsoft.smartyoutubetv2.mobile.ui.browse.MobileSettingsRows.registerPhoneDialogFilters(this);
        configureCompactGlideMemory();
        TubeTubeRustBridge.logStartupStatus();
        // Re-enable HTTP keep-alive (MainApplication static block disables it for legacy TV boxes)
        // and apply phone-optimized networking BEFORE any OkHttp/YouTube client is built.
        System.setProperty("http.keepAlive", "true");
        optimizePhonePlaybackNetworkingOnce();
        upgradePhoneBufferSizeOnce();
        SingleVideoDiskCache.install(this, hasAtLeast4GbRam());
        healCorruptedVideoFormat();
        enableWatchLaterMenuDefaultOnce();

        // Opt-in anonymous usage heartbeat: at most once a day, whenever any screen starts.
        // No-op unless the user opted in (see StatsReporter).
        registerActivityLifecycleCallbacks(new ActivityStartedCallback() {
            @Override
            public void onActivityStarted(Activity activity) {
                StatsReporter.onForeground(activity);
            }
        });

        // Unified single-task tracking: keeps every screen in ONE task and records live browse
        // screens in Z-order so minimising/closing the player always reveals the exact underlying
        // TubeTube screen (even after leaving the app to Launcher/another app and returning).
        registerActivityLifecycleCallbacks(new ActivityStartedCallback() {
            @Override
            public void onActivityStarted(Activity activity) {
                boolean returningFromBackground = mStartedActivityCount == 0 && mBackgroundedAtElapsedMs > 0L;
                mStartedActivityCount++;
                mBackgroundTrimmed = false;
                mPoTokenReleasedThisBgStay = false;
                mMainHandler.removeCallbacks(mBackgroundTrimRunnable);
                mMainHandler.removeCallbacks(mBackgroundGcRunnable);
                MobileAudioFxController fx = MobileAudioFxController.instance(MobileApplication.this);
                if (fx != null) {
                    fx.setAppInBackground(false);
                }
                if (returningFromBackground) {
                    long bgMs = Math.max(0L, SystemClock.elapsedRealtime() - mBackgroundedAtElapsedMs);
                    mBackgroundedAtElapsedMs = 0L;
                    mLastBackgroundDurationMs = bgMs;
                    onAppReturnedFromBackground(bgMs);
                }
            }

            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                if (activity instanceof SplashActivity) {
                    mSplashActive = true;
                    mActiveSplash = new java.lang.ref.WeakReference<>(activity);
                } else if (activity instanceof MobileBrowseActivity) {
                    mHomeTaskId = activity.getTaskId();
                }
                if (activity instanceof MobileActivity && ((MobileActivity) activity).isMiniPlayerHost()) {
                    MiniPlayerTasks.onBrowseActivityCreated(activity.getClass());
                }
            }

            @Override
            public void onActivityResumed(Activity activity) {
                mForeground = new java.lang.ref.WeakReference<>(activity);
                mForegroundStopped = false;
                if (activity instanceof MobileActivity && ((MobileActivity) activity).isMiniPlayerHost()) {
                    MiniPlayerTasks.onBrowseActivityResumed(activity.getClass());
                }
            }

            @Override
            public void onActivityStopped(Activity activity) {
                if (mForeground != null && mForeground.get() == activity) {
                    mForegroundStopped = true;
                }
                mStartedActivityCount = Math.max(0, mStartedActivityCount - 1);
                if (mStartedActivityCount == 0 && !activity.isChangingConfigurations()) {
                    mBackgroundedAtElapsedMs = SystemClock.elapsedRealtime();
                    MobileAudioFxController fx = MobileAudioFxController.instance(MobileApplication.this);
                    if (fx != null) {
                        fx.setAppInBackground(true);
                    }
                    // Stop foreground single-video Flash prefetching immediately on leaving the app.
                    SingleVideoDiskCache.onAppBackgrounded();
                    // Notify active player that the entire app has now left foreground so it can
                    // transition cleanly to 131 MB background MP3 mode (never during in-app Mini-Player
                    // or Description/Comments screens where mStartedActivityCount stays >= 1).
                    Runnable bgListener = mAppBackgroundListener != null ? mAppBackgroundListener.get() : null;
                    if (bgListener != null) {
                        bgListener.run();
                    }
                    // Android 15 often withholds TRIM_MEMORY_UI_HIDDEN while MediaNotificationService
                    // holds a mediaPlayback foreground service. Schedule a debounced trim so
                    // background MP3 mode still sheds Java browse graphs + Glide bitmaps right away.
                    mMainHandler.removeCallbacks(mBackgroundTrimRunnable);
                    mMainHandler.postDelayed(mBackgroundTrimRunnable, BACKGROUND_TRIM_DELAY_MS);
                }
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
                if (activity instanceof SplashActivity) {
                    mSplashActive = false;
                    if (mActiveSplash != null && mActiveSplash.get() == activity) {
                        mActiveSplash = null;
                    }
                }
                if (activity instanceof MobileActivity && ((MobileActivity) activity).isMiniPlayerHost()) {
                    MiniPlayerTasks.onBrowseActivityDestroyed(activity.getClass());
                }
                if (mForeground != null && mForeground.get() == activity) {
                    mForeground = null;
                }
            }
        });
        ViewManager viewManager = ViewManager.instance(this);
        viewManager.setForegroundActivityProvider(() -> {
            // Launch directly from SplashActivity while it is running onCreate() so Android keeps
            // the exact windowing mode (Freeform / Gaming Sidebar floating window / Split-Screen)
            // instead of falling back to ApplicationContext + FLAG_ACTIVITY_NEW_TASK (fullscreen).
            Activity splash = mActiveSplash != null ? mActiveSplash.get() : null;
            if (splash != null && !splash.isFinishing()) {
                return splash;
            }
            Activity a = mForeground != null ? mForeground.get() : null;
            if (a == null || a.isFinishing()) {
                return null;
            }
            if (mForegroundStopped && mSplashActive) {
                return null;
            }
            return a;
        });
        viewManager.setIntentModifier((foreground, intent) -> {
            if (intent != null && intent.getComponent() != null
                    && getPackageName().equals(intent.getComponent().getPackageName())) {
                String target = intent.getComponent().getClassName();
                if (MiniPlayerTasks.isSingleTaskReusableTarget(target)
                        && (intent.getFlags() & android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP) == 0) {
                    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                }
                if (target.endsWith("MobilePlaybackActivity")) {
                    MiniPlayerState.setMinimised(false);
                }
            }
        });

        // Configure default phone sections: keep public Music/Gaming feeds & Notifications;
        // Shorts visibility follows MobileShortsPrefs (enabled on GitHub builds, hidden on -PnoShorts=true).
        boolean hideShorts = MobileShortsPrefs.initAndGet(this);
        SidebarService sidebar = SidebarService.instance(this);
        sidebar.enableSection(MediaGroup.TYPE_NOTIFICATIONS, true);
        sidebar.enableSection(MediaGroup.TYPE_MUSIC, true);
        sidebar.enableSection(MediaGroup.TYPE_GAMING, true);
        sidebar.enableSection(MediaGroup.TYPE_SHORTS, !hideShorts);
        AppPrefs.instance(this).addListener(mEnableNotificationsSection);

        // Defer WorkManager scheduling off the cold-start main thread critical path so the first
        // Home frame renders faster (WorkManager SQLite init takes 60-150ms on cold boot).
        mMainHandler.postDelayed(() -> NotificationPollWorker.schedule(this), 1500);

        // Allow watching videos during active voice/video calls without getting blocked by Android's
        // exclusive call audio-focus lock or disrupting the call stream.
        AudioFocusManager.setAllowPlaybackDuringCall(true);

        // Phone seek/stall hardening hooks (keep TV defaults untouched in common/).
        com.liskovsoft.smartyoutubetv2.common.exoplayer.other.PlaybackBufferHooks.sUseFastMediaTimeouts = true;
        com.liskovsoft.smartyoutubetv2.common.exoplayer.other.PlaybackBufferHooks.sDisableClosestSyncForTextureView = true;
        com.liskovsoft.smartyoutubetv2.common.exoplayer.other.PlaybackBufferHooks.sUseNativeSetOutputSurfaceOnApi23Plus = true;
        com.liskovsoft.smartyoutubetv2.common.exoplayer.other.PlaybackBufferHooks.sSeekListener =
                com.liskovsoft.smartyoutubetv2.mobile.ui.playback.SingleVideoDiskCache::onUserSeek;
        com.liskovsoft.smartyoutubetv2.common.misc.BufferingDetector.setBufferingDurationMs(12_000L);

        // Must run before the *Once() defaults below: it tells a fresh install from an existing
        // one by whether those one-time flags have been written yet.
        choosePlayerStyleOnce();
        MobilePlayerStylePrefs.ensurePhoneDefaultsOnce(this);
        keepSystemBarsVisibleOnPhone();
        enableTextureViewForSmoothMotionOnce();
        hideScreenDimmingButtonOnce();
        keepVideoSizeUnderDialogsOnce();
        defaultBackgroundPlaybackOnce();
        defaultRememberShortVideoPositionOnce();

        // Ticking a context-menu item in Settings > General just enables it (in its default slot)
        // instead of popping a "Position of …" picker after every tick — a TV-remote flow that
        // reads as broken on a touchscreen. Reordering stays under "Context menu sorting".
        GeneralSettingsPresenter.sAskMenuItemPosition = false;
    }

    /**
     * Phone playback speed & reliability defaults (applied once on fresh install or upgrade):
     * 1. Switch ExoPlayer from bundled 2022 Cronet (whose QUIC implementation frequently stalls
     *    for 20s on mobile networks / googlevideo CDNs) to OkHttp with persistent TLS 1.3
     *    keep-alive connection pooling (ConnectionPool 20/5min) + HTTP/1.1 seek safety.
     * 2. Reset PreferredDnsType back to DNS_TYPE_SYSTEM (heals devices previously hijacked to
     *    PublicDnsResolver 8.8.8.8, which blocked 500ms per lookup and bypassed local ISP CDN edge
     *    caches).
     * 3. Disable ErrorFixerController's destructive auto-switch-to-Google-DNS + ProcessPhoenix
     *    full-app restart loop, eliminating random app reloads and "Fixing stalled client..." spirals.
     * 4. Default TV's 4K60 VP9 preset down to crisp phone 1080p60 (VIDEO_FHD_VP9_60) once so first
     *    frame downloads 3-5x faster on mobile Wi-Fi/4G (users can still pick 1440p/4K anytime).
     */
    private void optimizePhonePlaybackNetworkingOnce() {
        SharedPreferences prefs = getSharedPreferences("mobile_player_prefs", MODE_PRIVATE);
        if (!prefs.getBoolean("phone_playback_net_opt_v1", false)) {
            GlobalPreferences.instance(this).setPreferredDnsType(GlobalPreferences.DNS_TYPE_SYSTEM);
            OkHttpManager.unhold(); // ensure OkHttp singleton rebuilds with System DNS

            PlayerTweaksData tweaks = PlayerTweaksData.instance(this);
            tweaks.setPreferredDnsType(PlayerTweaksData.DNS_TYPE_SYSTEM);
            tweaks.setPlayerDataSource(PlayerTweaksData.PLAYER_DATA_SOURCE_OKHTTP);
            tweaks.setNetworkErrorFixingDisabled(true);
            tweaks.persistNow();

            PlayerData playerData = PlayerData.instance(this);
            FormatItem currentVideo = playerData.getFormat(FormatItem.TYPE_VIDEO);
            if (currentVideo == null || FormatItem.VIDEO_4K_VP9_60.equals(currentVideo)) {
                playerData.setFormat(FormatItem.VIDEO_FHD_VP9_60);
                playerData.persistNow();
            }

            prefs.edit().putBoolean("phone_playback_net_opt_v1", true).apply();
        }
        ensurePhoneNetworkDefaultsForActiveProfile();
    }

    /** Ensures every signed-in/guest profile keeps network error auto-fixing off so stalled-client loops never trigger. */
    private void ensurePhoneNetworkDefaultsForActiveProfile() {
        try {
            PlayerTweaksData tweaks = PlayerTweaksData.instance(this);
            boolean changed = false;
            if (!tweaks.isNetworkErrorFixingDisabled()) {
                tweaks.setNetworkErrorFixingDisabled(true);
                changed = true;
            }
            if (tweaks.getPreferredDnsType() != PlayerTweaksData.DNS_TYPE_SYSTEM) {
                tweaks.setPreferredDnsType(PlayerTweaksData.DNS_TYPE_SYSTEM);
                changed = true;
            }
            if (changed) {
                tweaks.persistNow();
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Smooth long-multitasking recovery: after sitting in Android's Cached Apps Freezer / Recents,
     * NAT & ISP firewalls silently drop idle keep-alive sockets (causing 10-20s stalls on first
     * requests), in-flight avatar/browse calls freeze, OAuth headers (60 min TTL) & PoToken expire,
     * and YouTube format/continuation URLs become invalid. Recover cleanly off the main thread
     * without ever disrupting active background audio playback.
     */
    private void onAppReturnedFromBackground(long bgDurationMs) {
        sResumeEpoch.incrementAndGet();
        boolean bgAudioPlaying = isBackgroundPlaybackActive();
        ViewManager.instance(this).resetStaleTaskFlags();
        if (!bgAudioPlaying) {
            ViewManager.instance(this).blockTop(null);
        }
        if (AppResumeRecoveryPolicy.shouldCancelStaleInFlightRequests(bgDurationMs)) {
            ChannelAvatarLoader.cancelStaleInFlight();
        }
        if (AppResumeRecoveryPolicy.shouldResetFullServiceSession(bgDurationMs, bgAudioPlaying)) {
            SectionMemoryCache.clearAllActive();
            sFullResetInFlight.set(true);
            sRecoveryExecutor.execute(() -> {
                try {
                    evictIdleSocketsSync("full_reset_" + (bgDurationMs / 1000L) + "s");
                    // Clear persisted TV PoToken BEFORE invalidateCache() so the single reset inside
                    // FormatInfoWrapper.resetClient() -> PoTokenGate.resetCache() doesn't race a fresh mint.
                    clearKeptTvPoToken();
                    // Refresh expired OAuth headers (YouTubeSignInService), AppService, and format cache.
                    com.liskovsoft.youtubeapi.service.YouTubeServiceManager.instance().invalidateCache();
                    com.liskovsoft.youtubeapi.service.YouTubeServiceManager.instance().warmUpCacheIfNeeded();
                    android.util.Log.i("TubeTubeNet", "Full session reset completed after "
                            + (bgDurationMs / 60_000L) + "m in background");
                } catch (Throwable ignored) {
                } finally {
                    finishFullResetWaiters();
                }
            });
            return;
        }
        if (shouldEvictIdleSocketsOnResume(bgDurationMs)) {
            evictIdleSocketsAsync("resume_" + (bgDurationMs / 1000L) + "s");
        }
        if (shouldInvalidateFormatCacheOnResume(bgDurationMs)) {
            sRecoveryExecutor.execute(() -> {
                try {
                    com.liskovsoft.youtubeapi.service.YouTubeServiceManager.instance().invalidateFormatCache();
                    if (!bgAudioPlaying) {
                        resetPoTokenProvider(false);
                    }
                } catch (Throwable ignored) {
                }
            });
        }
    }

    /** Public helper for player stale-stream recovery after long Recents pause. */
    public static void prepareFreshNetworkSessionAsync(String reason, boolean forcePoTokenReset) {
        sRecoveryExecutor.execute(() -> {
            evictIdleSocketsSync(reason);
            try {
                com.liskovsoft.youtubeapi.service.YouTubeServiceManager.instance().invalidateFormatCache();
                resetPoTokenProvider(forcePoTokenReset);
            } catch (Throwable ignored) {
            }
        });
    }

    private void evictIdleSocketsAsync(String reason) {
        sRecoveryExecutor.execute(() -> evictIdleSocketsSync(reason));
    }

    private static void evictIdleSocketsSync(String reason) {
        try {
            // OkHttp ConnectionPool.evictAll() closes ONLY idle sockets, leaving any active
            // background audio/video stream untouched while clearing frozen dead sockets
            // (shared by OkHttpManager, RetrofitOkHttpHelper, and SabrVodDiskCache).
            OkHttpManager.instance().getClient().connectionPool().evictAll();
            android.util.Log.i("TubeTubeNet", "Evicted idle OkHttp sockets (" + reason + ")");
        } catch (Throwable ignored) {
        }
    }

    /**
     * Resets MediaServiceCore's WebPoTokenProvider and TvPoTokenProvider (plus KeptTokens TV cache
     * when forced) safely via reflection so expired/pending PoTokens never wedge playback.
     */
    private static void resetPoTokenProvider(boolean force) {
        if (force) {
            clearKeptTvPoToken();
        }
        resetSinglePoTokenProvider("com.liskovsoft.youtubeapi.app.potokennp2.WebPoTokenProvider", force);
        resetSinglePoTokenProvider("com.liskovsoft.youtubeapi.app.potokennp2.TvPoTokenProvider", force);
    }

    private static void clearKeptTvPoToken() {
        try {
            Class<?> kept = Class.forName("com.liskovsoft.youtubeapi.service.internal.KeptTokens");
            kept.getMethod("clearTvPoToken").invoke(null);
        } catch (Throwable ignored) {
            // Best-effort cleanup across MediaServiceCore versions.
        }
    }

    private static void resetSinglePoTokenProvider(String className, boolean force) {
        try {
            Class<?> cls = Class.forName(className);
            Object instance = cls.getField("INSTANCE").get(null);
            boolean expired = force;
            if (!expired) {
                Object res = cls.getMethod("isPotExpired").invoke(instance);
                expired = Boolean.TRUE.equals(res);
            }
            if (expired) {
                cls.getMethod("reset").invoke(instance);
                android.util.Log.i("TubeTubeNet", "Reset " + cls.getSimpleName() + " (force=" + force + ")");
            }
        } catch (Throwable ignored) {
            // Best-effort cleanup (not present on JVM host tests).
        }
    }

    /**
     * Configures Glide's global in-memory caches BEFORE any screen calls {@code Glide.with()}
     * (runs alongside upstream {@code GlideCachingModule}, which only sets disk cache).
     * Caps decoded bitmap RAM at <=10 MB LruResourceCache + <=6 MB BitmapPool + 1 MB ArrayPool
     * (down from ~35-65 MB defaults on 1080p/QHD phones) and defaults opaque bitmaps to RGB_565.
     */
    @android.annotation.SuppressLint("VisibleForTests")
    @SuppressWarnings("VisibleForTests")
    private void configureCompactGlideMemory() {
        try {
            MemorySizeCalculator calc = new MemorySizeCalculator.Builder(this)
                    .setMemoryCacheScreens(0.75f)
                    .setBitmapPoolScreens(0.5f)
                    .setArrayPoolSize(GLIDE_ARRAY_POOL_BYTES)
                    .build();
            int memCacheBytes = Math.min(calc.getMemoryCacheSize(), GLIDE_MAX_MEM_CACHE_BYTES);
            int bitmapPoolBytes = Math.min(calc.getBitmapPoolSize(), GLIDE_MAX_BITMAP_POOL_BYTES);
            int arrayPoolBytes = Math.min(calc.getArrayPoolSizeInBytes(), GLIDE_ARRAY_POOL_BYTES);
            GlideBuilder builder = new GlideBuilder()
                    .setMemoryCache(new LruResourceCache(memCacheBytes))
                    .setBitmapPool(new LruBitmapPool(bitmapPoolBytes))
                    .setArrayPool(new LruArrayPool(arrayPoolBytes))
                    .setDefaultRequestOptions(new RequestOptions()
                            .format(DecodeFormat.PREFER_RGB_565)
                            .dontAnimate());
            Glide.init(this, builder);
            android.util.Log.i("TubeTubeMemory", "Glide budget: memCache=" + (memCacheBytes / 1024)
                    + "KB bitmapPool=" + (bitmapPoolBytes / 1024) + "KB arrayPool="
                    + (arrayPoolBytes / 1024) + "KB default=RGB_565");
        } catch (Throwable ignored) {
            // Safe fallback to Glide defaults if already initialized in tests.
        }
    }

    /**
     * Tunes default phone ExoPlayer buffer once based on device RAM to maximize smoothness while
     * preventing ExoPlayer's Java Heap Large-Object-Space bloat:
     * - < 4 GB RAM phones: BUFFER_MEDIUM (30s forward, 0s back-buffer, targetBufferBytes=UNSET)
     *   -> saves ~18-25 MB foreground 1080p60 Java Heap and drops cleanly to 3.45 MB in bg MP3.
     * - >= 4 GB RAM phones: BUFFER_HIGH (50s forward + 50s back-buffer, targetBufferBytes=UNSET)
     *   -> avoids upstream BUFFER_HIGHEST's fixed targetBufferBytesOverwrite bug that pinned up to
     *   196 MB of video buffers permanently in DefaultAllocator during background MP3 playback!
     * Users who explicitly chose BUFFER_LOW keep their choice.
     */
    private void upgradePhoneBufferSizeOnce() {
        SharedPreferences prefs = getSharedPreferences("mobile_player_prefs", MODE_PRIVATE);
        if (!prefs.getBoolean("phone_buffer_tier_v3", false)) {
            PlayerData playerData = PlayerData.instance(this);
            int cur = playerData.getVideoBufferType();
            if (cur == PlayerData.BUFFER_MEDIUM || cur == PlayerData.BUFFER_HIGH
                    || cur == PlayerData.BUFFER_HIGHEST) {
                int target = hasAtLeast4GbRam() ? PlayerData.BUFFER_HIGH : PlayerData.BUFFER_MEDIUM;
                if (cur != target) {
                    playerData.setVideoBufferType(target);
                    playerData.persistNow();
                }
            }
            prefs.edit()
                    .putBoolean("phone_buffer_high_v1", true)
                    .putBoolean("phone_buffer_tier_v2", true)
                    .putBoolean("phone_buffer_tier_v3", true)
                    .apply();
        }
    }

    private boolean hasAtLeast4GbRam() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                // 4 GB phones typically report ~3.6-3.9 GB usable totalMem after kernel carveouts.
                return mi.totalMem >= 3_600_000_000L;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * Proactive memory trimming: the instant TubeTube enters the background (e.g. background MP3
     * mode -> TRIM_MEMORY_UI_HIDDEN) or the system signals memory pressure, compact all Java browse
     * tab graphs into Rust's off-heap LZ arena, clear Java avatar LRU maps (preserved off-heap in
     * Rust AvatarStore), and release Glide's decoded Bitmap caches so Android keeps background audio
     * alive with minimal PSS footprint.
     */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        boolean appBackgrounded = mStartedActivityCount <= 0;
        boolean uiHidden = level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN;
        boolean severePressure = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
                || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
                || level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE;
        if (severePressure) {
            mMainHandler.removeCallbacks(mBackgroundTrimRunnable);
            if (appBackgrounded) {
                mBackgroundTrimmed = true;
            }
            performBackgroundMemoryTrim("onTrimMemory_" + level, true);
        } else if (uiHidden && appBackgrounded) {
            mMainHandler.removeCallbacks(mBackgroundTrimRunnable);
            if (!mBackgroundTrimmed) {
                mBackgroundTrimmed = true;
                performBackgroundMemoryTrim("onTrimMemory_" + level, false);
            }
        }
    }

    private void performBackgroundMemoryTrim(String reason, boolean severePressure) {
        final boolean appBackgrounded = mStartedActivityCount <= 0;
        final boolean bgAudioPlaying = appBackgrounded && isBackgroundPlaybackActive();
        long now = SystemClock.elapsedRealtime();
        long sinceLast = mLastBackgroundTrimElapsedMs >= 0L ? (now - mLastBackgroundTrimElapsedMs) : -1L;
        if (BluetoothAudioStabilityPolicy.shouldSkipBackgroundTrimForActiveAudio(
                bgAudioPlaying, severePressure, sinceLast)) {
            return;
        }
        mLastBackgroundTrimElapsedMs = now;
        try {
            // Keep main-thread work strictly minimal (Glide cache trim only) so ExoPlayer's main
            // Looper, AudioFocus, and MediaSession never stall during Bluetooth audio playback.
            if (severePressure) {
                Glide.get(this).clearMemory();
            } else {
                Glide.get(this).trimMemory(ComponentCallbacks2.TRIM_MEMORY_MODERATE);
            }
        } catch (Throwable ignored) {
        }
        if (severePressure && appBackgrounded && !bgAudioPlaying && !mPoTokenReleasedThisBgStay) {
            mPoTokenReleasedThisBgStay = true;
            // Release hidden WebPoToken Chromium WebView only under genuine memory pressure (not
            // every normal app switch) to avoid WebViewUtil.destroyBotGuard's global clearCache(true)
            // causing slow cold BotGuard regeneration on return.
            releaseIdlePoTokenWebView();
        }
        final int arenaCap = severePressure ? 128 * 1024 : 256 * 1024;
        final int avatarCap = severePressure ? 250 : 500;
        // Run off-heap Rust compaction, map trims, and idle socket eviction off the main thread.
        sRecoveryExecutor.execute(() -> {
            try {
                SectionMemoryCache.compactAllActiveToOffHeap();
                ChannelAvatarLoader.trimMemory();
                MobileCommentComposer.trimMemory();
                MobileLiveChatSender.trimMemory();
                if (appBackgrounded) {
                    TubeTubeRustBridge.settingsIndexClear();
                }
                if (appBackgrounded && !bgAudioPlaying) {
                    evictIdleSocketsSync("bg_trim");
                }
                TubeTubeRustBridge.sectionArenaTrim(arenaCap);
                MobileCardAvatarPrefs.trimMemory(this, avatarCap);
                long[] arena = TubeTubeRustBridge.sectionArenaStats();
                long[] avatars = TubeTubeRustBridge.avatarStats();
                android.util.Log.i("TubeTubeMemory", "trim(" + reason
                        + ") bgAudio=" + bgAudioPlaying
                        + " rustArena=[entries=" + arena[0] + ", compB=" + arena[1] + ", rawB=" + arena[2]
                        + "] rustAvatars=[entries=" + avatars[0] + ", bytes=" + avatars[1] + "]");
            } catch (Throwable ignored) {
            }
        });
        if (appBackgrounded && BluetoothAudioStabilityPolicy.shouldInvokeExplicitGcInBackground(bgAudioPlaying)) {
            mMainHandler.removeCallbacks(mBackgroundGcRunnable);
            mMainHandler.postDelayed(mBackgroundGcRunnable, BACKGROUND_GC_DELAY_MS);
        }
    }

    /** True while ExoPlayer is alive and actively playing in the background (not paused/idle). */
    private boolean isBackgroundPlaybackActive() {
        try {
            com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter p =
                    com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter.instance(this);
            return p != null && p.isEngineInitialized() && p.isPlaying();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Calls MediaServiceCore's WebPoTokenProvider.releaseInBackground() safely without modifying upstream. */
    private static void releaseIdlePoTokenWebView() {
        try {
            Class<?> cls = Class.forName("com.liskovsoft.youtubeapi.app.potokennp2.WebPoTokenProvider");
            Object instance = cls.getField("INSTANCE").get(null);
            cls.getMethod("releaseInBackground").invoke(instance);
        } catch (Throwable ignored) {
            // Optional best-effort cleanup (not present on JVM host tests).
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        SectionMemoryCache.compactAllActiveToOffHeap();
        ChannelAvatarLoader.trimMemory();
        TubeTubeRustBridge.sectionArenaTrim(256 * 1024);
        MobileCardAvatarPrefs.trimMemory(this, 200);
        try {
            Glide.get(this).clearMemory();
        } catch (Throwable ignored) {
        }
    }

    /**
     * Self-heals any persisted {@link FormatItem#NO_VIDEO} or {@link FormatItem#VIDEO_AUTO}
     * preference (which upstream {@code ExoFormatItem.from(spec)} deserializes as video-disabled,
     * causing pitch-black video with audio only across every video). Runs on every cold launch and
     * profile switch so affected installs recover automatically without clearing app data.
     */
    /** Enables 1-tap "Add to Watch Later" in video card overflow menus once by default on phone. */
    private void enableWatchLaterMenuDefaultOnce() {
        try {
            android.content.SharedPreferences sp = getSharedPreferences("mobile_defaults_prefs", MODE_PRIVATE);
            if (sp.getBoolean("wl_menu_default_v1", false)) {
                return;
            }
            com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData.instance(this)
                    .setMenuItemEnabled(com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData.MENU_ITEM_ADD_TO_WATCH_LATER);
            sp.edit().putBoolean("wl_menu_default_v1", true).apply();
        } catch (Throwable ignored) {
        }
    }

    private void healCorruptedVideoFormat() {
        try {
            PlayerData playerData = PlayerData.instance(this);
            FormatItem saved = playerData.getFormat(FormatItem.TYPE_VIDEO);
            FormatItem temp = playerData.getTempVideoFormat();
            boolean healed = false;
            if (VideoQualitySelector.isVideoDisabledOrCorrupted(saved)) {
                playerData.setFormat(MobilePlayerStylePrefs.resolveSafeAutoVideoFormat(this));
                MobilePlayerStylePrefs.setAutoVideoQuality(this, true);
                healed = true;
            }
            if (temp != null && VideoQualitySelector.isVideoDisabledOrCorrupted(temp)) {
                playerData.setTempVideoFormat(null);
                healed = true;
            }
            if (healed) {
                playerData.persistNow();
                android.util.Log.w("TubeTubePlayback", "Healed disabled/corrupted video format back to safe Auto 1080p");
            }
        } catch (Throwable ignored) {
            // Best-effort startup guard.
        }
    }

    /**
     * Phone UX fix: upstream SmartTube (TV) enables Fullscreen mode by default, which hides the
     * phone's system navigation bar and status bar across every screen. Turn that TV flag off so
     * Android's system bars stay visible on browse/search/channel/settings/portrait screens; the
     * video player still hides bars automatically in landscape / upright fullscreen.
     */
    private void keepSystemBarsVisibleOnPhone() {
        GeneralData general = GeneralData.instance(this);
        if (general.isFullscreenModeEnabled()) {
            general.setFullscreenModeEnabled(false);
        }
    }

    /**
     * Smooth phone drag/pinch animations: SurfaceView punches a separate SurfaceFlinger layer that
     * lags and tears during translation/scale/alpha transitions. Enabling TextureView once on phones
     * composites the live video inside Android's GPU RenderThread (like YouTube) for buttery 60/120fps
     * drag-to-minimize and pinch-to-zoom. Done once so users who prefer SurfaceView can still toggle it.
     */
    private void enableTextureViewForSmoothMotionOnce() {
        SharedPreferences prefs = getSharedPreferences("mobile_player_prefs", MODE_PRIVATE);
        if (!prefs.getBoolean("texture_view_defaulted", false)) {
            PlayerTweaksData.instance(this).setTextureViewEnabled(true);
            prefs.edit().putBoolean("texture_view_defaulted", true).apply();
        }
    }

    /**
     * Default phones to background audio playback per profile. Upstream defaults each profile's
     * {@code PlayerData.mBackgroundMode} to {@code BACKGROUND_MODE_DEFAULT} (which destroys the
     * player whenever leaving the app or turning off the screen). Tracking the one-shot marker in
     * {@link AppPrefs#getProfileData} and persisting synchronously ensures both fresh installs AND
     * newly signed-in Google profiles get seamless background audio once, while respecting users
     * who explicitly change it back to "None" or "PiP" in Settings afterwards.
     */
    private void defaultBackgroundPlaybackOnce() {
        AppPrefs appPrefs = AppPrefs.instance(this);
        if (!"1".equals(appPrefs.getProfileData("tubetube_bg_sound_defaulted_v2"))) {
            PlayerData playerData = PlayerData.instance(this);
            if (playerData.getBackgroundMode() == PlayerConstants.BACKGROUND_MODE_DEFAULT) {
                playerData.setBackgroundMode(PlayerConstants.BACKGROUND_MODE_SOUND);
                playerData.persistNow();
            }
            appPrefs.setProfileData("tubetube_bg_sound_defaulted_v2", "1");
        }
        // Keep legacy flag populated so choosePlayerStyleOnce() keeps recognizing existing installs.
        SharedPreferences prefs = getSharedPreferences("mobile_player_prefs", MODE_PRIVATE);
        if (!prefs.getBoolean("background_sound_defaulted", false)) {
            prefs.edit().putBoolean("background_sound_defaulted", true).apply();
        }
    }

    /**
     * Enable remembering playback position for videos shorter than 6 minutes once per profile.
     * Upstream TV defaults this to {@code false} (wiping saved progress for every video under 6 min),
     * which breaks resume on mobile for 1–6 minute videos. {@link WatchProgressPolicy} still skips
     * Shorts and ultra-short clips (&lt; 30s) cleanly.
     */
    private void defaultRememberShortVideoPositionOnce() {
        AppPrefs appPrefs = AppPrefs.instance(this);
        if (!"1".equals(appPrefs.getProfileData("tubetube_remember_short_pos_v1"))) {
            PlayerTweaksData tweaks = PlayerTweaksData.instance(this);
            if (!tweaks.isRememberPositionOfShortVideosEnabled()) {
                tweaks.setRememberPositionOfShortVideosEnabled(true);
                tweaks.persistNow();
            }
            appPrefs.setProfileData("tubetube_remember_short_pos_v1", "1");
        }
    }

    /**
     * Hide the Screen Dimming player button on phones. It blacks the screen for audio-only /
     * battery saving with a TV remote, but on a phone it reads as a broken control (it just turns
     * the screen black) — and you can simply lock the phone instead. Done once so a user who
     * deliberately re-enables it in player settings keeps it. stmobile-only; shared common code
     * (the button is added by the TV {@code VideoPlayerGlue}) is untouched, keeping the fork
     * upstream-mergeable.
     */
    private void hideScreenDimmingButtonOnce() {
        SharedPreferences prefs = getSharedPreferences("mobile_player_prefs", MODE_PRIVATE);
        if (!prefs.getBoolean("screen_dimming_hidden", false)) {
            PlayerTweaksData.instance(this).setPlayerButtonDisabled(PlayerTweaksData.PLAYER_BUTTON_SCREEN_DIMMING);
            prefs.edit().putBoolean("screen_dimming_hidden", true).apply();
        }
    }

    /**
     * Pick the default phone player style once (#46). Fresh installs get the Modern style (phone-style
     * controls familiar to phone users); existing users keep the Classic SmartTube-style controls
     * they already know. An existing install is recognised by the one-time flags earlier versions
     * wrote to "mobile_player_prefs". The choice is stored, so later launches never change it.
     */
    private void choosePlayerStyleOnce() {
        if (MobilePlayerStylePrefs.isSet(this)) {
            return;
        }
        SharedPreferences prefs = getSharedPreferences("mobile_player_prefs", MODE_PRIVATE);
        boolean existingInstall = prefs.contains("background_sound_defaulted")
                || prefs.contains("screen_dimming_hidden");
        MobilePlayerStylePrefs.setDefaultStyle(this, existingInstall
                ? MobilePlayerStylePrefs.Style.CLASSIC
                : MobilePlayerStylePrefs.Style.MODERN);
    }

    /**
     * Stop the player shrinking behind settings dialogs (#29). Upstream's "resize video to fit
     * dialog" zooms the video to ~63% and pins it to the left so a TV side-panel dialog doesn't
     * cover it; phone dialogs are bottom sheets or full screen, so in landscape it just leaves a
     * small video in the corner (#29), and in the portrait player opening Comments shrank the video
     * to the top-left with black space around it (#115). Turning on "Don't resize video to fit
     * dialog" skips it. Re-applied on every launch: the old one-shot flag left the zoom on for
     * anyone whose tweaks were reset/restored afterwards. stmobile-only; shared common code is
     * untouched, keeping the fork upstream-mergeable.
     */
    private void keepVideoSizeUnderDialogsOnce() {
        PlayerTweaksData tweaks = PlayerTweaksData.instance(this);
        if (!tweaks.isDontResizeVideoToFitDialogEnabled()) {
            tweaks.setDontResizeVideoToFitDialogEnabled(true);
        }
        getSharedPreferences("mobile_player_prefs", MODE_PRIVATE).edit()
                .putBoolean("dialog_resize_disabled", true).apply();
    }

    @Override
    protected void setupViewManager() {
        ViewManager viewManager = ViewManager.instance(this);

        viewManager.setRoot(MobileBrowseActivity.class);
        viewManager.register(SplashView.class, SplashActivity.class); // root activity, no parent
        viewManager.register(BrowseView.class, MobileBrowseActivity.class); // phone Home
        viewManager.register(PlaybackView.class, MobilePlaybackActivity.class, MobileBrowseActivity.class);
        viewManager.register(AppDialogView.class, MobileAppDialogActivity.class, MobilePlaybackActivity.class);
        viewManager.register(SearchView.class, MobileSearchActivity.class, MobileBrowseActivity.class);
        viewManager.register(SignInView.class, MobileSignInActivity.class, MobileBrowseActivity.class);
        viewManager.register(AddDeviceView.class, AddDeviceActivity.class, MobileBrowseActivity.class);
        viewManager.register(ChannelView.class, MobileChannelActivity.class, MobileBrowseActivity.class);
        viewManager.register(ChannelUploadsView.class, MobileChannelUploadsActivity.class, MobileBrowseActivity.class);
        viewManager.register(WebBrowserView.class, WebBrowserActivity.class, MobileBrowseActivity.class);
    }

    /** Lifecycle callbacks with empty defaults, so callers override only what they need. */
    private abstract static class ActivityStartedCallback implements Application.ActivityLifecycleCallbacks {
        @Override public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}
        @Override public void onActivityResumed(Activity activity) {}
        @Override public void onActivityPaused(Activity activity) {}
        @Override public void onActivityStopped(Activity activity) {}
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
        @Override public void onActivityDestroyed(Activity activity) {}
    }
}
