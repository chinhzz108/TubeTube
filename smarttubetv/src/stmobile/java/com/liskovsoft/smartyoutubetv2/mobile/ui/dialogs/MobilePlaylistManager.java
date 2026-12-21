package com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs;

import android.content.Context;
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

    public static void promptCreatePlaylist(@NonNull Context context,
                                            @Nullable String initialVideoId,
                                            @Nullable Runnable onSuccess) {
        if (!YouTubeSignInService.instance().isSigned()) {
            Toast.makeText(context, R.string.mobile_playlist_signin_required, Toast.LENGTH_SHORT).show();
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
                            err -> Toast.makeText(context, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show(),
                            () -> {
                                Toast.makeText(context,
                                        context.getString(R.string.mobile_playlist_created, name),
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
        if (!YouTubeSignInService.instance().isSigned()) {
            Toast.makeText(context, R.string.mobile_playlist_signin_required, Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> ids = new ArrayList<>();
        for (Video v : queueVideos) {
            if (v != null && !TextUtils.isEmpty(v.videoId) && !ids.contains(v.videoId)) {
                ids.add(v.videoId);
            }
        }
        if (ids.isEmpty()) {
            Toast.makeText(context, R.string.mobile_queue_empty, Toast.LENGTH_SHORT).show();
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
                    RxHelper.execute(
                            svc.createPlaylistObserve(name, firstId)
                                    .concatWith(Observable.defer(() -> {
                                        if (ids.size() <= 1) {
                                            return Observable.empty();
                                        }
                                        return svc.getPlaylistsInfoObserve(firstId)
                                                .flatMap(infos -> {
                                                    String targetId = findPlaylistIdByName(infos, name);
                                                    if (TextUtils.isEmpty(targetId)) {
                                                        return Observable.empty();
                                                    }
                                                    List<Observable<Void>> adds = new ArrayList<>();
                                                    for (int i = 1; i < ids.size(); i++) {
                                                        adds.add(svc.addToPlaylistObserve(targetId, ids.get(i))
                                                                .onErrorResumeNext(Observable.empty()));
                                                    }
                                                    return Observable.concat(adds);
                                                });
                                    })),
                            err -> Toast.makeText(context, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show(),
                            () -> Toast.makeText(context,
                                    context.getString(R.string.mobile_playlist_saved_queue, ids.size(), name),
                                    Toast.LENGTH_LONG).show());
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Opens a phone-native manager for user playlists (Create / Rename / Delete). */
    public static void showManagePlaylistsDialog(@NonNull Context context,
                                                 @Nullable String sampleVideoId,
                                                 @Nullable Runnable onChanged) {
        if (!YouTubeSignInService.instance().isSigned()) {
            Toast.makeText(context, R.string.mobile_playlist_signin_required, Toast.LENGTH_SHORT).show();
            return;
        }
        MediaItemService svc = YouTubeServiceManager.instance().getMediaItemService();
        if (svc == null) return;
        String probeId = !TextUtils.isEmpty(sampleVideoId) ? sampleVideoId : "dQw4w9WgXcQ";
        RxHelper.execute(
                svc.getPlaylistsInfoObserve(probeId),
                infos -> {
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
                    rows[0] = "+  " + context.getString(R.string.mobile_playlist_create);
                    for (int i = 0; i < editable.size(); i++) {
                        String t = editable.get(i).getTitle();
                        rows[i + 1] = !TextUtils.isEmpty(t) ? t : editable.get(i).getPlaylistId();
                    }
                    OfflineDialogs.builder(context)
                            .setTitle(R.string.mobile_playlist_manage_title)
                            .setItems(rows, (d, which) -> {
                                if (which == 0) {
                                    promptCreatePlaylist(context, sampleVideoId, onChanged);
                                    return;
                                }
                                PlaylistInfo picked = editable.get(which - 1);
                                showSinglePlaylistActions(context, picked, onChanged);
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                },
                err -> Toast.makeText(context, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show());
    }

    private static void showSinglePlaylistActions(@NonNull Context context,
                                                  @NonNull PlaylistInfo playlist,
                                                  @Nullable Runnable onChanged) {
        String title = playlist.getTitle() != null ? playlist.getTitle() : "";
        CharSequence[] actions = new CharSequence[] {
                context.getString(R.string.mobile_playlist_rename),
                context.getString(R.string.mobile_playlist_delete)
        };
        OfflineDialogs.builder(context)
                .setTitle(title)
                .setItems(actions, (d, which) -> {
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
                            err -> Toast.makeText(context, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show(),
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
        OfflineDialogs.builder(context)
                .setTitle(R.string.mobile_playlist_delete)
                .setMessage(context.getString(R.string.mobile_playlist_delete_confirm,
                        title != null ? title : playlistId))
                .setPositiveButton(R.string.mobile_playlist_delete, (d, w) -> {
                    MediaItemService svc = YouTubeServiceManager.instance().getMediaItemService();
                    if (svc == null) return;
                    RxHelper.execute(
                            svc.removePlaylistObserve(playlistId),
                            err -> Toast.makeText(context, R.string.mobile_playlist_action_failed, Toast.LENGTH_SHORT).show(),
                            () -> {
                                if (onSuccess != null) onSuccess.run();
                            });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Nullable
    private static String findPlaylistIdByName(@Nullable List<PlaylistInfo> infos, String name) {
        if (infos == null) return null;
        for (PlaylistInfo info : infos) {
            if (info != null && name.equalsIgnoreCase(info.getTitle()) && !TextUtils.isEmpty(info.getPlaylistId())) {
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
