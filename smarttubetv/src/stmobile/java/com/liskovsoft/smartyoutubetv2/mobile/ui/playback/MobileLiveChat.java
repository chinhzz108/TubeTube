package com.liskovsoft.smartyoutubetv2.mobile.ui.playback;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.liskovsoft.mediaserviceinterfaces.data.ChatItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.ChatReceiver;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.KakashiMotion;
import com.liskovsoft.smartyoutubetv2.mobile.ui.dialogs.MobileCommentComposer;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Read-only live chat for the phone player. Portrait shows it as a panel under the video (inside
 * the below-video panel); landscape / full-screen shows it as a translucent side overlay. Both
 * lists share one bounded message buffer + adapter; each has its own scroll policy (follow new
 * messages until the user scrolls away, then a "jump to latest" pill).
 *
 * The engine side is the shared ChatController: it hands us a {@link ChatReceiver} through
 * MobilePlaybackFragment.setChatReceiver and drops it (null) when chat is turned off or the player
 * is released. Nothing here posts messages. All buffer/adapter work happens on the UI thread.
 */
final class MobileLiveChat {
    /** Messages kept in memory; older ones are dropped. */
    static final int MAX_MESSAGES = 150;

    private static final String TAG = "LiveChat";

    private final LiveChatBatchCounter mBatches = new LiveChatBatchCounter(1_000);
    private final LiveChatBuffer mBuffer = new LiveChatBuffer(MAX_MESSAGES);
    private final ChatAdapter mAdapter = new ChatAdapter();
    private final ChatList mPortrait = new ChatList();
    private final ChatList mOverlay = new ChatList();

    private ChatReceiver mReceiver;
    private String mVideoId;
    private boolean mSending;
    private boolean mSuspended;
    private boolean mBound;
    private boolean mPortraitPanel;
    private boolean mOverlayPanel;

    /** Resolve the views from the playback activity. Safe to call repeatedly. */
    void bind(Activity activity) {
        if (mBound || activity == null) {
            return;
        }
        View portrait = activity.findViewById(R.id.mobile_live_chat_portrait);
        View overlay = activity.findViewById(R.id.mobile_live_chat_landscape);
        if (portrait == null || overlay == null) {
            return;
        }
        mPortrait.attach(portrait, true);
        mOverlay.attach(overlay, false);
        mBound = true;
        applyVisibility();
    }

    /** Associates the active livestream videoId for sending chat messages. */
    void setVideoId(String videoId) {
        mVideoId = videoId;
    }

    /** Whether a chat session is currently attached. */
    boolean isActive() {
        return mReceiver != null;
    }

    /** ChatController hands over a new receiver, or null when the chat was closed. */
    void setReceiver(ChatReceiver receiver) {
        Log.d(TAG, "setReceiver " + (receiver != null ? "new" : "null") + " (was "
                + (mReceiver != null ? "set" : "null") + ")");
        detach();
        clearMessages();
        mBatches.reset();
        mReceiver = receiver;
        attach();
        applyVisibility();
        refresh();
    }

    /**
     * Where the chat may be shown right now. {@code portraitPanel}: the below-video panel is on
     * screen; {@code overlay}: landscape / full-screen; {@code suspended}: the player is minimised
     * or in PIP, so stop collecting messages and drop the buffer until it is back.
     */
    void layout(boolean portraitPanel, boolean overlay, boolean suspended) {
        mPortraitPanel = portraitPanel;
        mOverlayPanel = overlay;
        if (suspended != mSuspended) {
            mSuspended = suspended;
            Log.d(TAG, "suspended=" + suspended);
            if (suspended) {
                detach();
                clearMessages();
            } else {
                attach();
            }
        }
        applyVisibility();
        refresh();
    }

    /** Leaving the player: stop listening and free the messages and view references. */
    void release() {
        Log.d(TAG, "release");
        detach();
        mReceiver = null;
        clearMessages();
        mPortrait.detach();
        mOverlay.detach();
        mBound = false;
    }

    private void clearMessages() {
        mBuffer.clear();
        mAdapter.notifyDataSetChanged();
        mPortrait.policy.reset();
        mOverlay.policy.reset();
    }

    private void attach() {
        if (mReceiver != null && !mSuspended) {
            final ChatReceiver receiver = mReceiver;
            receiver.setCallback(item -> {
                // Runs on the engine's polling thread: an exception here would make the engine
                // stop (NPE) or restart the poll from the first page, so never let one escape.
                try {
                    int finished = mBatches.onItem(SystemClock.elapsedRealtime());
                    if (finished > 0) {
                        Log.d(TAG, "poll batch size=" + finished);
                    }
                    post(receiver, item);
                } catch (RuntimeException e) {
                    Log.e(TAG, "chat item failed", e);
                }
            });
        }
    }

    private void detach() {
        if (mReceiver != null) {
            mReceiver.setCallback(null);
        }
    }

    /** Engine thread -> UI thread. */
    private void post(ChatReceiver source, ChatItem item) {
        View host = mPortrait.root != null ? mPortrait.root : mOverlay.root;
        if (host == null || item == null) {
            return;
        }
        final LiveChatMessage message = new LiveChatMessage(
                item.getId(), item.getAuthorName(), item.getMessage(), item.getAuthorPhoto());
        host.post(() -> {
            // Dropped (chat closed, replaced, or minimised) between the engine thread and now.
            if (source != mReceiver || mSuspended) {
                Log.d(TAG, "dropped item: receiver replaced=" + (source != mReceiver)
                        + " suspended=" + mSuspended);
                return;
            }
            int dropped = mBuffer.add(message);
            if (dropped == LiveChatBuffer.IGNORED) {
                return;
            }
            if (dropped > 0) {
                mAdapter.notifyItemRemoved(0);
            }
            mAdapter.notifyItemInserted(mBuffer.size() - 1);
            mPortrait.onAdded();
            mOverlay.onAdded();
            refresh();
        });
    }

    private void applyVisibility() {
        boolean on = mReceiver != null;
        mPortrait.setShown(on && mPortraitPanel);
        mOverlay.setShown(on && mOverlayPanel && !mPortraitPanel);
    }

    private void refresh() {
        boolean empty = mBuffer.size() == 0;
        mPortrait.refresh(empty);
        mOverlay.refresh(empty);
    }

    /** One RecyclerView + its scroll state. */
    private final class ChatList {
        final LiveChatScrollPolicy policy = new LiveChatScrollPolicy();
        View root;
        RecyclerView list;
        TextView empty;
        TextView jump;
        View composer;
        EditText input;
        ImageButton sendBtn;
        ProgressBar sendingProgress;
        LinearLayoutManager layoutManager;
        RecyclerView.OnScrollListener scrollListener;
        boolean dragging;

        void attach(View container, boolean enableComposer) {
            root = container;
            list = container.findViewById(R.id.live_chat_list);
            empty = container.findViewById(R.id.live_chat_empty);
            jump = container.findViewById(R.id.live_chat_jump);
            composer = container.findViewById(R.id.live_chat_composer);
            input = container.findViewById(R.id.live_chat_input);
            sendBtn = container.findViewById(R.id.live_chat_send);
            sendingProgress = container.findViewById(R.id.live_chat_sending_progress);
            if (composer != null) {
                composer.setVisibility(enableComposer ? View.VISIBLE : View.GONE);
            }
            if (enableComposer && sendBtn != null) {
                sendBtn.setOnClickListener(v -> submitLiveChatMessage(this));
            }
            if (enableComposer && input != null) {
                input.setOnEditorActionListener((v, actionId, event) -> {
                    if (actionId == EditorInfo.IME_ACTION_SEND) {
                        submitLiveChatMessage(this);
                        return true;
                    }
                    return false;
                });
            }
            layoutManager = new LinearLayoutManager(container.getContext());
            list.setLayoutManager(layoutManager);
            list.setItemAnimator(null);
            // Adapter is attached lazily only while this ChatList is VISIBLE in setShown(),
            // preventing a GONE RecyclerView from accumulating queued adapter updates forever.
            if (scrollListener != null) {
                list.removeOnScrollListener(scrollListener);
            }
            scrollListener = new RecyclerView.OnScrollListener() {
                @Override
                public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                    dragging = newState == RecyclerView.SCROLL_STATE_DRAGGING;
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        policy.onScrolled(isAtBottom(), false);
                        refreshJump();
                    }
                }

                @Override
                public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                    policy.onScrolled(isAtBottom(), dragging);
                    refreshJump();
                }
            };
            list.addOnScrollListener(scrollListener);
            jump.setOnClickListener(v -> {
                policy.onJumpToLatest();
                scrollToEnd();
                refreshJump();
            });
        }

        void setShown(boolean shown) {
            if (list != null) {
                if (shown) {
                    if (list.getAdapter() != mAdapter) {
                        list.setAdapter(mAdapter);
                        scrollToEnd();
                    }
                } else if (list.getAdapter() != null) {
                    list.setAdapter(null);
                }
            }
            if (root != null) {
                root.setVisibility(shown ? View.VISIBLE : View.GONE);
            }
        }

        void detach() {
            if (list != null) {
                if (scrollListener != null) {
                    list.removeOnScrollListener(scrollListener);
                    scrollListener = null;
                }
                list.setAdapter(null);
            }
            if (root != null) {
                root.setVisibility(View.GONE);
            }
            root = null;
            list = null;
            empty = null;
            jump = null;
            composer = null;
            input = null;
            sendBtn = null;
            sendingProgress = null;
            layoutManager = null;
        }

        void onAdded() {
            if (list != null && list.getAdapter() == mAdapter && policy.onMessageAdded()) {
                scrollToEnd();
            }
        }

        void refresh(boolean noMessages) {
            if (empty != null) {
                empty.setVisibility(noMessages ? View.VISIBLE : View.GONE);
            }
            refreshJump();
        }

        void refreshJump() {
            if (jump == null) {
                return;
            }
            if (policy.isPaused()) {
                int n = policy.pendingCount();
                jump.setText(n > 0
                        ? jump.getContext().getString(R.string.mobile_live_chat_jump_count, n)
                        : jump.getContext().getString(R.string.mobile_live_chat_jump));
                jump.setVisibility(View.VISIBLE);
            } else {
                jump.setVisibility(View.GONE);
            }
        }

        boolean isAtBottom() {
            int count = mAdapter.getItemCount();
            return count == 0 || layoutManager == null || layoutManager.findLastVisibleItemPosition() >= count - 1;
        }

        void scrollToEnd() {
            int count = mAdapter.getItemCount();
            if (count > 0 && list != null) {
                list.scrollToPosition(count - 1);
            }
        }
    }

    private void submitLiveChatMessage(ChatList chatList) {
        if (mSending || chatList.input == null || chatList.root == null) {
            return;
        }
        final Context viewCtx = chatList.root.getContext();
        final Context appCtx = viewCtx.getApplicationContext();
        if (!MobileCommentComposer.isSignedIn()) {
            Toast.makeText(appCtx, R.string.mobile_live_chat_signin_required, Toast.LENGTH_SHORT).show();
            SignInPresenter.instance(viewCtx).start();
            return;
        }
        String text = chatList.input.getText() != null ? chatList.input.getText().toString().trim() : "";
        final String targetVideoId = mVideoId;
        if (TextUtils.isEmpty(text) || TextUtils.isEmpty(targetVideoId)) {
            return;
        }
        mSending = true;
        if (chatList.sendBtn != null) chatList.sendBtn.setVisibility(View.INVISIBLE);
        if (chatList.sendingProgress != null) chatList.sendingProgress.setVisibility(View.VISIBLE);
        chatList.input.setEnabled(false);
        KakashiMotion.hapticTick(chatList.sendBtn);

        MobileLiveChatSender.send(targetVideoId, text, new MobileLiveChatSender.Callback() {
            @Override
            public void onSent(@NonNull LiveChatMessage optimistic) {
                mSending = false;
                if (chatList.sendBtn != null) chatList.sendBtn.setVisibility(View.VISIBLE);
                if (chatList.sendingProgress != null) chatList.sendingProgress.setVisibility(View.GONE);
                if (chatList.input != null) {
                    chatList.input.setEnabled(true);
                    chatList.input.setText("");
                    InputMethodManager imm = (InputMethodManager) appCtx.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null && chatList.input.getWindowToken() != null) {
                        imm.hideSoftInputFromWindow(chatList.input.getWindowToken(), 0);
                    }
                }
                if (!mBound || mReceiver == null || !TextUtils.equals(targetVideoId, mVideoId)) {
                    return;
                }
                int dropped = mBuffer.add(optimistic);
                if (dropped != LiveChatBuffer.IGNORED) {
                    if (dropped > 0) mAdapter.notifyItemRemoved(0);
                    mAdapter.notifyItemInserted(mBuffer.size() - 1);
                    mPortrait.policy.onJumpToLatest();
                    mPortrait.scrollToEnd();
                    mOverlay.onAdded();
                    refresh();
                }
            }

            @Override
            public void onError(@NonNull String message, boolean needSignIn) {
                mSending = false;
                if (chatList.sendBtn != null) chatList.sendBtn.setVisibility(View.VISIBLE);
                if (chatList.sendingProgress != null) chatList.sendingProgress.setVisibility(View.GONE);
                if (chatList.input != null) chatList.input.setEnabled(true);
                Toast.makeText(appCtx, message, Toast.LENGTH_SHORT).show();
                if (needSignIn && mBound && chatList.root != null) {
                    SignInPresenter.instance(chatList.root.getContext()).start();
                }
            }
        });
    }

    private final class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.Holder> {
        @Override
        public int getItemCount() {
            return mBuffer.size();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.mobile_live_chat_item, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            LiveChatMessage m = mBuffer.get(position);
            SpannableStringBuilder sb = new SpannableStringBuilder(m.author);
            sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(": ").append(m.text);
            holder.text.setText(sb);
            if (m.photoUrl != null && !m.photoUrl.isEmpty() && isContextAlive(holder.avatar.getContext())) {
                int px = Math.round(24f * holder.avatar.getResources().getDisplayMetrics().density);
                Glide.with(holder.avatar.getContext()).load(m.photoUrl)
                        .override(px, px).dontAnimate().circleCrop().into(holder.avatar);
            } else {
                holder.avatar.setImageDrawable(null);
            }
        }

        @Override
        public void onViewRecycled(@NonNull Holder holder) {
            android.content.Context ctx = holder.avatar.getContext();
            if (isContextAlive(ctx)) {
                Glide.with(ctx).clear(holder.avatar);
            } else {
                holder.avatar.setImageDrawable(null);
            }
        }

        private boolean isContextAlive(android.content.Context context) {
            android.content.Context c = context;
            while (c instanceof android.content.ContextWrapper) {
                if (c instanceof android.app.Activity) {
                    android.app.Activity a = (android.app.Activity) c;
                    if (a.isFinishing()) {
                        return false;
                    }
                    return android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.JELLY_BEAN_MR1
                            || !a.isDestroyed();
                }
                c = ((android.content.ContextWrapper) c).getBaseContext();
            }
            return c != null;
        }

        final class Holder extends RecyclerView.ViewHolder {
            final ImageView avatar;
            final TextView text;

            Holder(View v) {
                super(v);
                avatar = v.findViewById(R.id.live_chat_avatar);
                text = v.findViewById(R.id.live_chat_text);
            }
        }
    }
}
