package com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.mediaserviceinterfaces.data.PlaylistInfo;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineDialogs;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;
import com.liskovsoft.youtubeapi.service.YouTubeSignInService;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.Observable;

/**
 * Phone-native Playlist management (Create, Rename, Delete, and Save Queue as Playlist) powered
 * by {@link MediaItemService}.
 */
public final class MobilePlaylistManager {
    private MobilePlaylistManager() {}

    private static boolean isContextAlive(@Nullable Context context) {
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

    /** Saves a video straight into Watch Later ("WL") in place with immediate feedback. */
    public static void addToWatchLater(@NonNull Context context, @NonNull Video video) {
        if (TextUtils.isEmpty(video.videoId)) return;
        final Context appCtx = context.getApplicationContext();
        if (!YouTubeSignInService.instance().isSigned()) {
            Toast.makeText(appCtx, R.string.mobile_playlist_signin_required, Toast.LENGTH_SHORT).show();
            SignInPresenter.instance(context).start();
            return;
        }
        MediaItemService svc = YouTubeServiceManager.instance().getMediaItemService();
        if (svc == null) return;
        RxHelper.execute(
                svc.addToPlaylistObserve("WL", video.videoId),
                err -> Toast.makeText(appCtx, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show(),
                () -> Toast.makeText(appCtx, R.string.mobile_saved_watch_later, Toast.LENGTH_SHORT).show());
    }

    /**
     * Opens an in-place multi-choice playlist picker directly over the current screen (never
     * launches a separate full-screen dialog Activity) so users can add/remove a video across
     * playlists or create a new one without losing their feed scroll position.
     */
    public static void showAddVideoToPlaylistDialog(@NonNull Context context, @NonNull Video video) {
        if (!isContextAlive(context) || TextUtils.isEmpty(video.videoId)) return;
        final Context appCtx = context.getApplicationContext();
        final java.lang.ref.WeakReference<Context> ctxRef = new java.lang.ref.WeakReference<>(context);
        if (!YouTubeSignInService.instance().isSigned()) {
            Toast.makeText(appCtx, R.string.mobile_playlist_signin_required, Toast.LENGTH_SHORT).show();
            SignInPresenter.instance(context).start();
            return;
        }
        MediaItemService svc = YouTubeServiceManager.instance().getMediaItemService();
        if (svc == null) return;
        final String videoId = video.videoId;
        RxHelper.execute(
                svc.getPlaylistsInfoObserve(videoId),
                infos -> {
                    Context uiCtx = ctxRef.get();
                    if (!isContextAlive(uiCtx)) return;
                    List<PlaylistInfo> list = new ArrayList<>();
                    if (infos != null) {
                        for (PlaylistInfo info : infos) {
                            if (info != null && !TextUtils.isEmpty(info.getPlaylistId())) {
                                list.add(info);
                            }
                        }
                    }
                    if (list.isEmpty()) {
                        promptCreatePlaylist(uiCtx, videoId, null);
                        return;
                    }
                    CharSequence[] names = new CharSequence[list.size()];
                    boolean[] checked = new boolean[list.size()];
                    for (int i = 0; i < list.size(); i++) {
                        PlaylistInfo p = list.get(i);
                        names[i] = !TextUtils.isEmpty(p.getTitle()) ? p.getTitle() : p.getPlaylistId();
                        checked[i] = p.isSelected();
                    }
                    OfflineDialogs.builder(uiCtx)
                            .setTitle(R.string.mobile_action_save_playlist)
                            .setMultiChoiceItems(names, checked, (dialog, which, isChecked) -> {
                                if (which < 0 || which >= list.size()) return;
                                PlaylistInfo target = list.get(which);
                                String pid = target.getPlaylistId();
                                String pName = String.valueOf(names[which]);
                                RxHelper.execute(
                                        isChecked
                                                ? svc.addToPlaylistObserve(pid, videoId)
                                                : svc.removeFromPlaylistObserve(pid, videoId),
                                        err -> Toast.makeText(appCtx, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show(),
                                        () -> Toast.makeText(appCtx,
                                                appCtx.getString(isChecked
                                                        ? R.string.mobile_playlist_video_added
                                                        : R.string.mobile_playlist_video_removed, pName),
                                                Toast.LENGTH_SHORT).show());
                            })
                            .setNeutralButton(R.string.mobile_playlist_create,
                                    (d, w) -> promptCreatePlaylist(uiCtx, videoId, null))
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                },
                err -> Toast.makeText(appCtx, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show());
    }

    public static void promptCreatePlaylist(@NonNull Context context,
                                            @Nullable String initialVideoId,
                                            @Nullable Runnable onSuccess) {
        if (!isContextAlive(context)) return;
        final Context appCtx = context.getApplicationContext();
        if (!YouTubeSignInService.instance().isSigned()) {
            Toast.makeText(appCtx, R.string.mobile_playlist_signin_required, Toast.LENGTH_SHORT).show();
            return;
        }
        EditText input = createNameInput(context, null);
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_playlist_create)
                .setView(wrapInput(context, input))
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String name = input.getText() != null ? input.getText().toString().trim() : "";
                    if (TextUtils.isEmpty(name)) return;
                    MediaItemService svc = YouTubeServiceManager.instance().getMediaItemService();
                    if (svc == null) return;
                    RxHelper.execute(
                            svc.createPlaylistObserve(name, initialVideoId),
                            err -> Toast.makeText(appCtx, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show(),
                            () -> {
                                Toast.makeText(appCtx,
                                        appCtx.getString(R.string.mobile_playlist_created, name),
                                        Toast.LENGTH_SHORT).show();
                                if (onSuccess != null) onSuccess.run();
                            });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Creates a new YouTube playlist and populates it with every video currently in the Queue. */
    public static void promptSaveQueueAsPlaylist(@NonNull Context context,
                                                 @NonNull List<Video> queueVideos) {
        if (!isContextAlive(context)) return;
        final Context appCtx = context.getApplicationContext();
        if (!YouTubeSignInService.instance().isSigned()) {
            Toast.makeText(appCtx, R.string.mobile_playlist_signin_required, Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> ids = new ArrayList<>();
        for (Video v : queueVideos) {
            if (v != null && !TextUtils.isEmpty(v.videoId) && !ids.contains(v.videoId)) {
                ids.add(v.videoId);
            }
        }
        if (ids.isEmpty()) {
            Toast.makeText(appCtx, R.string.mobile_queue_empty, Toast.LENGTH_SHORT).show();
            return;
        }

        EditText input = createNameInput(context, null);
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_queue_save_playlist)
                .setView(wrapInput(context, input))
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String name = input.getText() != null ? input.getText().toString().trim() : "";
                    if (TextUtils.isEmpty(name)) return;
                    MediaItemService svc = YouTubeServiceManager.instance().getMediaItemService();
                    if (svc == null) return;

                    final String firstId = ids.get(0);
                    final java.util.Set<String> existingIds = new java.util.HashSet<>();
                    final java.util.concurrent.atomic.AtomicInteger savedCount = new java.util.concurrent.atomic.AtomicInteger(1);
                    final java.util.concurrent.atomic.AtomicBoolean failedRemaining = new java.util.concurrent.atomic.AtomicBoolean(false);
                    RxHelper.execute(
                            svc.getPlaylistsInfoObserve(firstId)
                                    .onErrorReturnItem(new ArrayList<>())
                                    .doOnNext(before -> {
                                        if (before != null) {
                                            for (PlaylistInfo info : before) {
                                                if (info != null && !TextUtils.isEmpty(info.getPlaylistId())) {
                                                    existingIds.add(info.getPlaylistId());
                                                }
                                            }
                                        }
                                    })
                                    .flatMap(before -> svc.createPlaylistObserve(name, firstId)
                                            .concatWith(Observable.defer(() -> {
                                                if (ids.size() <= 1) {
                                                    return Observable.empty();
                                                }
                                                return svc.getPlaylistsInfoObserve(firstId)
                                                        .flatMap(after -> {
                                                            String targetId = findNewPlaylistId(after, existingIds, name);
                                                            if (TextUtils.isEmpty(targetId)) {
                                                                failedRemaining.set(true);
                                                                return Observable.empty();
                                                            }
                                                            List<Observable<Void>> adds = new ArrayList<>();
                                                            for (int i = 1; i < ids.size(); i++) {
                                                                adds.add(svc.addToPlaylistObserve(targetId, ids.get(i))
                                                                        .doOnComplete(savedCount::incrementAndGet)
                                                                        .onErrorResumeNext(err -> {
                                                                            failedRemaining.set(true);
                                                                            return Observable.empty();
                                                                        }));
                                                            }
                                                            return Observable.concat(adds);
                                                        });
                                            }))),
                            err -> Toast.makeText(appCtx, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show(),
                            () -> {
                                int saved = savedCount.get();
                                if (failedRemaining.get() && saved < ids.size()) {
                                    Toast.makeText(appCtx,
                                            appCtx.getString(R.string.mobile_playlist_saved_queue, saved, name)
                                                    + " (" + (ids.size() - saved) + " failed)",
                                            Toast.LENGTH_LONG).show();
                                } else {
                                    Toast.makeText(appCtx,
                                            appCtx.getString(R.string.mobile_playlist_saved_queue, saved, name),
                                            Toast.LENGTH_LONG).show();
                                }
                            });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Opens a phone-native manager for user playlists (Create / Rename / Delete). */
    public static void showManagePlaylistsDialog(@NonNull Context context,
                                                 @Nullable String sampleVideoId,
                                                 @Nullable Runnable onChanged) {
        if (!isContextAlive(context)) return;
        final Context appCtx = context.getApplicationContext();
        final java.lang.ref.WeakReference<Context> ctxRef = new java.lang.ref.WeakReference<>(context);
        if (!YouTubeSignInService.instance().isSigned()) {
            Toast.makeText(appCtx, R.string.mobile_playlist_signin_required, Toast.LENGTH_SHORT).show();
            return;
        }
        MediaItemService svc = YouTubeServiceManager.instance().getMediaItemService();
        if (svc == null) return;
        String probeId = !TextUtils.isEmpty(sampleVideoId) ? sampleVideoId : "dQw4w9WgXcQ";
        RxHelper.execute(
                svc.getPlaylistsInfoObserve(probeId),
                infos -> {
                    Context uiCtx = ctxRef.get();
                    if (!isContextAlive(uiCtx)) return;
                    List<PlaylistInfo> editable = new ArrayList<>();
                    if (infos != null) {
                        for (PlaylistInfo info : infos) {
                            if (info != null && !TextUtils.isEmpty(info.getPlaylistId())
                                    && !"WL".equals(info.getPlaylistId())
                                    && !"LL".equals(info.getPlaylistId())) {
                                editable.add(info);
                            }
                        }
                    }
                    CharSequence[] rows = new CharSequence[editable.size() + 1];
                    rows[0] = "+  " + uiCtx.getString(R.string.mobile_playlist_create);
                    for (int i = 0; i < editable.size(); i++) {
                        String t = editable.get(i).getTitle();
                        rows[i + 1] = !TextUtils.isEmpty(t) ? t : editable.get(i).getPlaylistId();
                    }
                    OfflineDialogs.builder(uiCtx)
                            .setTitle(R.string.mobile_playlist_manage_title)
                            .setItems(rows, (d, which) -> {
                                if (!isContextAlive(uiCtx)) return;
                                if (which == 0) {
                                    promptCreatePlaylist(uiCtx, sampleVideoId, onChanged);
                                    return;
                                }
                                PlaylistInfo picked = editable.get(which - 1);
                                showSinglePlaylistActions(uiCtx, picked, onChanged);
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                },
                err -> Toast.makeText(appCtx, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show());
    }

    private static void showSinglePlaylistActions(@NonNull Context context,
                                                  @NonNull PlaylistInfo playlist,
                                                  @Nullable Runnable onChanged) {
        if (!isContextAlive(context)) return;
        String title = playlist.getTitle() != null ? playlist.getTitle() : "";
        CharSequence[] actions = new CharSequence[] {
                context.getString(R.string.mobile_playlist_rename),
                context.getString(R.string.mobile_playlist_delete)
        };
        OfflineDialogs.builder(context)
                .setTitle(title)
                .setItems(actions, (d, which) -> {
                    if (!isContextAlive(context)) return;
                    if (which == 0) {
                        promptRenamePlaylist(context, playlist.getPlaylistId(), title, onChanged);
                    } else {
                        confirmDeletePlaylist(context, playlist.getPlaylistId(), title, onChanged);
                    }
                })
                .show();
    }

    public static void promptRenamePlaylist(@NonNull Context context,
                                            @NonNull String playlistId,
                                            @Nullable String currentName,
                                            @Nullable Runnable onSuccess) {
        if (!isContextAlive(context)) return;
        final Context appCtx = context.getApplicationContext();
        EditText input = createNameInput(context, currentName);
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_playlist_rename)
                .setView(wrapInput(context, input))
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String newName = input.getText() != null ? input.getText().toString().trim() : "";
                    if (TextUtils.isEmpty(newName)) return;
                    MediaItemService svc = YouTubeServiceManager.instance().getMediaItemService();
                    if (svc == null) return;
                    RxHelper.execute(
                            svc.renamePlaylistObserve(playlistId, newName),
                            err -> Toast.makeText(appCtx, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show(),
                            () -> {
                                if (onSuccess != null) onSuccess.run();
                            });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    public static void confirmDeletePlaylist(@NonNull Context context,
                                             @NonNull String playlistId,
                                             @Nullable String title,
                                             @Nullable Runnable onSuccess) {
        if (!isContextAlive(context)) return;
        final Context appCtx = context.getApplicationContext();
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_playlist_delete)
                .setMessage(context.getString(R.string.mobile_playlist_delete_confirm,
                        title != null ? title : playlistId))
                .setPositiveButton(R.string.mobile_playlist_delete, (d, w) -> {
                    MediaItemService svc = YouTubeServiceManager.instance().getMediaItemService();
                    if (svc == null) return;
                    RxHelper.execute(
                            svc.removePlaylistObserve(playlistId),
                            err -> Toast.makeText(appCtx, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show(),
                            () -> {
                                if (onSuccess != null) onSuccess.run();
                            });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Nullable
    private static String findNewPlaylistId(@Nullable List<PlaylistInfo> after,
                                            @NonNull java.util.Set<String> existingIds,
                                            String name) {
        if (after == null) return null;
        // Prefer the brand-new playlist ID that did not exist prior to createPlaylistObserve().
        for (PlaylistInfo info : after) {
            if (info != null && !TextUtils.isEmpty(info.getPlaylistId())
                    && !existingIds.contains(info.getPlaylistId())
                    && name.equalsIgnoreCase(info.getTitle())) {
                return info.getPlaylistId();
            }
        }
        for (PlaylistInfo info : after) {
            if (info != null && !TextUtils.isEmpty(info.getPlaylistId())
                    && !existingIds.contains(info.getPlaylistId())
                    && !"WL".equals(info.getPlaylistId())
                    && !"LL".equals(info.getPlaylistId())) {
                return info.getPlaylistId();
            }
        }
        return null;
    }

    private static EditText createNameInput(Context context, @Nullable String prefill) {
        EditText et = new EditText(context);
        et.setHint(R.string.mobile_playlist_create_hint);
        et.setSingleLine(true);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        if (!TextUtils.isEmpty(prefill)) {
            et.setText(prefill);
            et.setSelection(prefill.length());
        }
        return et;
    }

    private static LinearLayout wrapInput(Context context, EditText et) {
        float d = context.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Math.round(20 * d), Math.round(10 * d), Math.round(20 * d), Math.round(4 * d));
        box.addView(et);
        return box;
    }
}
