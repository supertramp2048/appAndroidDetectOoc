package com.socialapp.feature.chat;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.socialapp.core.network.ApiErrorParser;
import com.socialapp.core.network.ApiResult;
import com.socialapp.core.network.AppError;
import com.socialapp.core.network.SocialAppApiService;
import com.socialapp.core.network.dto.ConversationListResponse;
import com.socialapp.core.network.dto.ConversationResource;
import com.socialapp.core.network.dto.MessageListResponse;
import com.socialapp.core.network.dto.MessageResource;
import com.socialapp.core.network.dto.SendMessageRequest;
import com.socialapp.core.network.dto.TypingRequest;
import com.socialapp.core.network.dto.UpdateReadMessageRequest;
import com.socialapp.core.network.dto.UpdateReadResponse;
import com.socialapp.core.network.dto.UserResource;
import com.socialapp.core.realtime.ConversationChangeEvent;
import com.socialapp.core.realtime.PusherManager;
import com.socialapp.core.realtime.RealtimeEventListener;
import com.socialapp.core.realtime.TypingEvent;
import com.socialapp.core.session.SessionManager;
import com.socialapp.core.utils.ImageUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Quản lý dữ liệu hội thoại, tin nhắn, upload ảnh chat, trạng thái đã đọc và đồng bộ Pusher realtime.
 */
public final class ChatRepository implements RealtimeEventListener {

    private static final long TYPING_THROTTLE_MS = 1800L;

    private final SocialAppApiService apiService;
    private final SessionManager sessionManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    private final MutableLiveData<ApiResult<ConversationListResponse>> conversationsStateLiveData =
            new MutableLiveData<>();
    private final MutableLiveData<List<ConversationResource>> conversationsLiveData =
            new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Integer> unreadCountLiveData = new MutableLiveData<>(0);
    private final MutableLiveData<Set<Integer>> onlineUserIdsLiveData =
            new MutableLiveData<>(Collections.emptySet());
    private final MutableLiveData<MessageResource> incomingMessageLiveData = new MutableLiveData<>();
    private final MutableLiveData<TypingEvent> typingEventLiveData = new MutableLiveData<>();
    private final MutableLiveData<Boolean> emailUnverifiedLiveData = new MutableLiveData<>(false);

    private final List<ConversationResource> cachedConversations = new ArrayList<>();
    private long lastTypingSentMs = 0L;
    private int lastTypingReceiverId = -1;
    private boolean lastTypingState = false;

    public ChatRepository(
            @NonNull SocialAppApiService apiService,
            @NonNull SessionManager sessionManager,
            @NonNull PusherManager pusherManager
    ) {
        this.apiService = apiService;
        this.sessionManager = sessionManager;
        pusherManager.addListener(this);

        mainHandler.post(() -> this.sessionManager.getSessionLiveData().observeForever(state -> {
            if (state == null || !state.isLoggedIn) {
                clearState();
            }
        }));
    }

    @NonNull
    public LiveData<ApiResult<ConversationListResponse>> getConversationsStateLiveData() {
        return conversationsStateLiveData;
    }

    @NonNull
    public LiveData<List<ConversationResource>> getConversationsLiveData() {
        return conversationsLiveData;
    }

    @NonNull
    public LiveData<Integer> getUnreadCountLiveData() {
        return unreadCountLiveData;
    }

    @NonNull
    public LiveData<Set<Integer>> getOnlineUserIdsLiveData() {
        return onlineUserIdsLiveData;
    }

    @NonNull
    public LiveData<MessageResource> getIncomingMessageLiveData() {
        return incomingMessageLiveData;
    }

    @NonNull
    public LiveData<TypingEvent> getTypingEventLiveData() {
        return typingEventLiveData;
    }

    @NonNull
    public LiveData<Boolean> getEmailUnverifiedLiveData() {
        return emailUnverifiedLiveData;
    }

    public int getCurrentUserId() {
        UserResource user = sessionManager.getCurrentUser();
        return user != null ? user.id : -1;
    }

    public boolean isLoggedIn() {
        return sessionManager.isLoggedIn();
    }

    public void fetchConversations(int page, int perPage) {
        if (!sessionManager.isLoggedIn()) {
            return;
        }
        if (page == 1) {
            conversationsStateLiveData.setValue(ApiResult.loading());
        }

        apiService.getConversations(page, perPage).enqueue(new Callback<ConversationListResponse>() {
            @Override
            public void onResponse(@NonNull Call<ConversationListResponse> call,
                                   @NonNull Response<ConversationListResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    emailUnverifiedLiveData.setValue(false);
                    ConversationListResponse body = response.body();
                    List<ConversationResource> items = body.data != null ? body.data : Collections.emptyList();
                    mergeConversationsPage(page, items);
                    conversationsStateLiveData.setValue(ApiResult.success(body));
                } else {
                    AppError error = ApiErrorParser.parse(response);
                    if (error.getStatusCode() == 403) {
                        emailUnverifiedLiveData.setValue(true);
                    }
                    conversationsStateLiveData.setValue(ApiResult.error(error));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ConversationListResponse> call, @NonNull Throwable t) {
                conversationsStateLiveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
            }
        });
    }

    @NonNull
    public LiveData<ApiResult<MessageListResponse>> fetchMessages(int receiverId, int page, int perPage) {
        MutableLiveData<ApiResult<MessageListResponse>> liveData = new MutableLiveData<>(ApiResult.loading());
        apiService.getMessages(receiverId, page, perPage).enqueue(new Callback<MessageListResponse>() {
            @Override
            public void onResponse(@NonNull Call<MessageListResponse> call,
                                   @NonNull Response<MessageListResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    emailUnverifiedLiveData.setValue(false);
                    MessageListResponse body = response.body();
                    if (page == 1 && body.data != null && !body.data.isEmpty()) {
                        MessageResource last = body.data.get(body.data.size() - 1);
                        updateLocalConversationRead(receiverId, last.id);
                    }
                    liveData.setValue(ApiResult.success(body));
                } else {
                    AppError error = ApiErrorParser.parse(response);
                    if (error.getStatusCode() == 403) {
                        emailUnverifiedLiveData.setValue(true);
                    }
                    liveData.setValue(ApiResult.error(error));
                }
            }

            @Override
            public void onFailure(@NonNull Call<MessageListResponse> call, @NonNull Throwable t) {
                liveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
            }
        });
        return liveData;
    }

    @NonNull
    public LiveData<ApiResult<MessageResource>> sendMessage(
            int receiverId,
            @Nullable String content,
            @Nullable String imageUrl
    ) {
        MutableLiveData<ApiResult<MessageResource>> liveData = new MutableLiveData<>(ApiResult.loading());
        apiService.sendMessage(new SendMessageRequest(receiverId, content, imageUrl))
                .enqueue(new Callback<MessageResource>() {
                    @Override
                    public void onResponse(@NonNull Call<MessageResource> call,
                                           @NonNull Response<MessageResource> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            emailUnverifiedLiveData.setValue(false);
                            MessageResource sent = response.body();
                            upsertConversationFromMessage(receiverId, sent, true);
                            liveData.setValue(ApiResult.success(sent));
                        } else {
                            AppError error = ApiErrorParser.parse(response);
                            if (error.getStatusCode() == 403) {
                                emailUnverifiedLiveData.setValue(true);
                            }
                            liveData.setValue(ApiResult.error(error));
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<MessageResource> call, @NonNull Throwable t) {
                        liveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
                    }
                });
        return liveData;
    }

    @NonNull
    public LiveData<ApiResult<String>> uploadChatImage(@NonNull Context context, @NonNull Uri uri) {
        MutableLiveData<ApiResult<String>> liveData = new MutableLiveData<>(ApiResult.loading());
        Context appContext = context.getApplicationContext();

        ioExecutor.execute(() -> {
            File rawTemp = new File(appContext.getCacheDir(), "chat_raw_" + System.currentTimeMillis() + ".jpg");
            File compressedTemp = new File(appContext.getCacheDir(), "chat_upload_" + System.currentTimeMillis() + ".jpg");
            File uploadFile = null;

            try {
                File copied = ImageUtils.copyUriToFile(appContext, uri, rawTemp);
                if (copied == null) {
                    liveData.postValue(ApiResult.error(AppError.unknown(0, "Không thể đọc ảnh đã chọn.")));
                    return;
                }
                File compressed = ImageUtils.compressImageFile(copied, compressedTemp, 1280, 82);
                uploadFile = compressed != null ? compressed : copied;

                RequestBody requestFile = RequestBody.create(MediaType.parse("image/*"), uploadFile);
                MultipartBody.Part part = MultipartBody.Part.createFormData("file", uploadFile.getName(), requestFile);

                Response<Map<String, String>> response = apiService.uploadImage(part).execute();
                if (response.isSuccessful() && response.body() != null) {
                    Map<String, String> body = response.body();
                    String url = firstNonEmpty(body.get("location"), body.get("url"), body.get("image_url"));
                    if (url != null) {
                        liveData.postValue(ApiResult.success(url));
                    } else {
                        liveData.postValue(ApiResult.error(AppError.unknown(0, "Máy chủ không trả về đường dẫn ảnh.")));
                    }
                } else {
                    liveData.postValue(ApiResult.error(ApiErrorParser.parse(response)));
                }
            } catch (Exception e) {
                liveData.postValue(ApiResult.error(ApiErrorParser.parseThrowable(e)));
            } finally {
                deleteQuietly(rawTemp);
                deleteQuietly(compressedTemp);
            }
        });
        return liveData;
    }

    public void markRead(int peerUserId, int lastMessageId) {
        if (peerUserId <= 0 || lastMessageId <= 0 || !sessionManager.isLoggedIn()) {
            return;
        }
        updateLocalConversationRead(peerUserId, lastMessageId);
        apiService.updateReadMessage(new UpdateReadMessageRequest(peerUserId, lastMessageId))
                .enqueue(new Callback<UpdateReadResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<UpdateReadResponse> call,
                                           @NonNull Response<UpdateReadResponse> response) {
                        // Local unread count already updated optimistically.
                    }

                    @Override
                    public void onFailure(@NonNull Call<UpdateReadResponse> call, @NonNull Throwable t) {
                        // Ignore transient read-receipt errors.
                    }
                });
    }

    public void sendTyping(int receiverId, boolean typing) {
        if (receiverId <= 0 || !sessionManager.isLoggedIn()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (typing && lastTypingState && lastTypingReceiverId == receiverId
                && (now - lastTypingSentMs) < TYPING_THROTTLE_MS) {
            return;
        }
        if (!typing && !lastTypingState && lastTypingReceiverId == receiverId) {
            return;
        }
        lastTypingReceiverId = receiverId;
        lastTypingState = typing;
        lastTypingSentMs = now;

        apiService.sendTyping(new TypingRequest(receiverId, typing)).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
            }
        });
    }

    @NonNull
    public LiveData<ApiResult<Void>> resendVerificationEmail() {
        MutableLiveData<ApiResult<Void>> liveData = new MutableLiveData<>(ApiResult.loading());
        apiService.sendEmailVerification().enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    liveData.setValue(ApiResult.success(null));
                } else {
                    liveData.setValue(ApiResult.error(ApiErrorParser.parse(response)));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                liveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
            }
        });
        return liveData;
    }

    @Override
    public void onMessageReceived(@NonNull MessageResource message) {
        mainHandler.post(() -> {
            incomingMessageLiveData.setValue(message);
            int myId = getCurrentUserId();
            if (myId > 0) {
                int peerId = message.senderId == myId ? message.receiverId : message.senderId;
                upsertConversationFromMessage(peerId, message, message.senderId == myId);
            }
        });
    }

    @Override
    public void onConversationChanged(@NonNull ConversationChangeEvent event) {
        mainHandler.post(() -> {
            int myId = getCurrentUserId();
            if (myId <= 0) {
                return;
            }
            int peerId = event.senderId == myId ? event.receiverId : event.senderId;
            boolean found = applyConversationChangeLocally(event, peerId, myId);
            if (!found) {
                fetchConversations(1, 20);
            }
        });
    }

    @Override
    public void onTypingChanged(@NonNull TypingEvent event) {
        typingEventLiveData.postValue(event);
    }

    @Override
    public void onOnlineUsersUpdated(@NonNull Set<Integer> onlineUserIds) {
        onlineUserIdsLiveData.postValue(new HashSet<>(onlineUserIds));
    }

    private void mergeConversationsPage(int page, @NonNull List<ConversationResource> incoming) {
        if (page == 1) {
            cachedConversations.clear();
            cachedConversations.addAll(incoming);
        } else {
            Set<Integer> seenIds = new HashSet<>();
            for (ConversationResource c : cachedConversations) {
                seenIds.add(c.conversationId);
            }
            for (ConversationResource c : incoming) {
                if (seenIds.add(c.conversationId)) {
                    cachedConversations.add(c);
                }
            }
        }
        publishConversations();
    }

    private void upsertConversationFromMessage(int peerId, @NonNull MessageResource msg, boolean markRead) {
        int index = findConversationIndexByPeer(peerId);
        if (index < 0) {
            fetchConversations(1, 20);
            return;
        }
        ConversationResource existing = cachedConversations.get(index);
        if (existing.lastMessage == null || msg.id >= existing.lastMessage.id) {
            existing.lastMessage = msg;
        }
        if (markRead) {
            existing.lastReadMessageId = Math.max(
                    existing.lastReadMessageId != null ? existing.lastReadMessageId : 0,
                    msg.id
            );
        }
        cachedConversations.remove(index);
        cachedConversations.add(0, existing);
        publishConversations();
    }

    private boolean applyConversationChangeLocally(
            @NonNull ConversationChangeEvent event,
            int peerId,
            int myId
    ) {
        int index = findConversationIndexByPeer(peerId);
        if (index < 0) {
            return false;
        }
        ConversationResource existing = cachedConversations.get(index);
        if (existing.user != null && event.senderId != myId) {
            if (event.senderName != null && !event.senderName.trim().isEmpty()) {
                existing.user.name = event.senderName;
            }
            if (event.senderAvatar != null && !event.senderAvatar.trim().isEmpty()) {
                existing.user.avatar = event.senderAvatar;
                existing.user.avatarUrl = event.senderAvatar;
            }
        }
        if (event.lastMessageId != null && (existing.lastMessage == null || event.lastMessageId >= existing.lastMessage.id)) {
            existing.lastMessage = new MessageResource(
                    event.lastMessageId,
                    event.senderId,
                    event.receiverId,
                    event.lastMessageContent,
                    existing.lastMessage != null && existing.lastMessage.id == event.lastMessageId
                            ? existing.lastMessage.imageUrl
                            : null,
                    existing.lastMessage != null ? existing.lastMessage.createdAt : null
            );
        }
        if (event.lastReadId != null) {
            existing.lastReadMessageId = event.lastReadId;
        }
        cachedConversations.remove(index);
        cachedConversations.add(0, existing);
        publishConversations();
        return true;
    }

    private void updateLocalConversationRead(int peerId, int lastReadId) {
        int index = findConversationIndexByPeer(peerId);
        if (index < 0) {
            return;
        }
        ConversationResource conv = cachedConversations.get(index);
        int current = conv.lastReadMessageId != null ? conv.lastReadMessageId : 0;
        if (lastReadId > current) {
            conv.lastReadMessageId = lastReadId;
            publishConversations();
        }
    }

    private int findConversationIndexByPeer(int peerId) {
        for (int i = 0; i < cachedConversations.size(); i++) {
            ConversationResource conv = cachedConversations.get(i);
            if (conv.user != null && conv.user.id == peerId) {
                return i;
            }
        }
        return -1;
    }

    private void publishConversations() {
        List<ConversationResource> snapshot = new ArrayList<>(cachedConversations.size());
        int myId = getCurrentUserId();
        int unread = 0;
        for (ConversationResource c : cachedConversations) {
            ConversationResource copy = copyConversation(c);
            snapshot.add(copy);
            if (isUnread(copy, myId)) {
                unread++;
            }
        }
        conversationsLiveData.setValue(snapshot);
        unreadCountLiveData.setValue(unread);
    }

    public static boolean isUnread(@NonNull ConversationResource conv, int currentUserId) {
        if (conv.lastMessage == null || currentUserId <= 0) {
            return false;
        }
        if (conv.lastMessage.senderId == currentUserId) {
            return false;
        }
        return conv.lastReadMessageId == null || conv.lastMessage.id > conv.lastReadMessageId;
    }

    @NonNull
    private static ConversationResource copyConversation(@NonNull ConversationResource src) {
        ConversationResource copy = new ConversationResource();
        copy.conversationId = src.conversationId;
        copy.lastReadMessageId = src.lastReadMessageId;
        if (src.user != null) {
            UserResource u = new UserResource();
            u.id = src.user.id;
            u.name = src.user.name;
            u.avatar = src.user.avatar;
            u.avatarUrl = src.user.avatarUrl;
            copy.user = u;
        }
        if (src.lastMessage != null) {
            copy.lastMessage = new MessageResource(
                    src.lastMessage.id,
                    src.lastMessage.senderId,
                    src.lastMessage.receiverId,
                    src.lastMessage.content,
                    src.lastMessage.imageUrl,
                    src.lastMessage.createdAt
            );
        }
        return copy;
    }

    private void clearState() {
        cachedConversations.clear();
        conversationsLiveData.setValue(Collections.emptyList());
        unreadCountLiveData.setValue(0);
        emailUnverifiedLiveData.setValue(false);
        conversationsStateLiveData.setValue(null);
        lastTypingState = false;
        lastTypingReceiverId = -1;
    }

    @Nullable
    private static String firstNonEmpty(@Nullable String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) {
                return v;
            }
        }
        return null;
    }

    private static void deleteQuietly(@NonNull File file) {
        if (file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}
