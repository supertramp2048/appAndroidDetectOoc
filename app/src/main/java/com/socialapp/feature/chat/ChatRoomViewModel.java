package com.socialapp.feature.chat;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.Transformations;
import androidx.lifecycle.ViewModel;

import com.socialapp.core.network.ApiResult;
import com.socialapp.core.network.dto.MessageListResponse;
import com.socialapp.core.network.dto.MessageResource;
import com.socialapp.core.realtime.TypingEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ChatRoomViewModel extends ViewModel {

    private static final int PER_PAGE = 25;
    private static final long TYPING_EXPIRE_MS = 5000L;

    private final int peerUserId;
    private final ChatRepository chatRepository;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final MutableLiveData<List<MessageResource>> messagesLiveData =
            new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Boolean> initialLoadingLiveData = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> loadingOlderLiveData = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> sendingLiveData = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> peerTypingLiveData = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> emailUnverifiedLiveData = new MutableLiveData<>(false);
    private final MutableLiveData<String> errorLiveData = new MutableLiveData<>();
    private final MutableLiveData<String> toastErrorLiveData = new MutableLiveData<>();
    private final MutableLiveData<Boolean> messageSentEventLiveData = new MutableLiveData<>();
    private final LiveData<Boolean> peerOnlineLiveData;

    private final List<MessageResource> currentMessages = new ArrayList<>();
    private final Set<Integer> seenMessageIds = new HashSet<>();
    private int currentPage = 1;
    private boolean hasMoreHistory = false;
    private boolean isFetchingOlder = false;
    private boolean roomActive = false;

    private final Runnable clearTypingRunnable = () -> peerTypingLiveData.setValue(false);

    private final Observer<MessageResource> incomingObserver;
    private final Observer<TypingEvent> typingObserver;

    public ChatRoomViewModel(int peerUserId, @NonNull ChatRepository chatRepository) {
        this.peerUserId = peerUserId;
        this.chatRepository = chatRepository;
        this.peerOnlineLiveData = Transformations.map(
                chatRepository.getOnlineUserIdsLiveData(),
                onlineIds -> onlineIds != null && onlineIds.contains(peerUserId)
        );

        this.incomingObserver = message -> {
            if (message == null || !belongsToRoom(message)) {
                return;
            }
            appendOrReplaceMessage(message);
            if (message.senderId == peerUserId) {
                mainHandler.removeCallbacks(clearTypingRunnable);
                peerTypingLiveData.setValue(false);
                if (roomActive) {
                    chatRepository.markRead(peerUserId, message.id);
                }
            }
        };

        this.typingObserver = event -> {
            if (event == null || event.senderId != peerUserId) {
                return;
            }
            mainHandler.removeCallbacks(clearTypingRunnable);
            peerTypingLiveData.setValue(event.typing);
            if (event.typing) {
                mainHandler.postDelayed(clearTypingRunnable, TYPING_EXPIRE_MS);
            }
        };

        chatRepository.getIncomingMessageLiveData().observeForever(incomingObserver);
        chatRepository.getTypingEventLiveData().observeForever(typingObserver);
        loadInitialMessages();
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        mainHandler.removeCallbacks(clearTypingRunnable);
        chatRepository.getIncomingMessageLiveData().removeObserver(incomingObserver);
        chatRepository.getTypingEventLiveData().removeObserver(typingObserver);
        chatRepository.sendTyping(peerUserId, false);
    }

    @NonNull
    public LiveData<List<MessageResource>> getMessages() {
        return messagesLiveData;
    }

    @NonNull
    public LiveData<Boolean> getInitialLoading() {
        return initialLoadingLiveData;
    }

    @NonNull
    public LiveData<Boolean> getLoadingOlder() {
        return loadingOlderLiveData;
    }

    @NonNull
    public LiveData<Boolean> getSending() {
        return sendingLiveData;
    }

    @NonNull
    public LiveData<Boolean> getPeerTyping() {
        return peerTypingLiveData;
    }

    @NonNull
    public LiveData<Boolean> getPeerOnline() {
        return peerOnlineLiveData;
    }

    @NonNull
    public LiveData<Boolean> getEmailUnverified() {
        return emailUnverifiedLiveData;
    }

    @NonNull
    public LiveData<String> getError() {
        return errorLiveData;
    }

    @NonNull
    public LiveData<String> getToastError() {
        return toastErrorLiveData;
    }

    @NonNull
    public LiveData<Boolean> getMessageSentEvent() {
        return messageSentEventLiveData;
    }

    public int getCurrentUserId() {
        return chatRepository.getCurrentUserId();
    }

    public void setRoomActive(boolean active) {
        this.roomActive = active;
        if (active && !currentMessages.isEmpty()) {
            MessageResource last = currentMessages.get(currentMessages.size() - 1);
            if (last.senderId == peerUserId) {
                chatRepository.markRead(peerUserId, last.id);
            }
        }
    }

    public void loadInitialMessages() {
        currentPage = 1;
        hasMoreHistory = false;
        isFetchingOlder = false;
        errorLiveData.setValue(null);
        initialLoadingLiveData.setValue(true);

        observeOnce(chatRepository.fetchMessages(peerUserId, 1, PER_PAGE), result -> {
            initialLoadingLiveData.setValue(false);
            if (result.isSuccess() && result.data != null) {
                emailUnverifiedLiveData.setValue(false);
                MessageListResponse page = result.data;
                currentPage = page.meta != null ? Math.max(1, page.meta.currentPage) : 1;
                hasMoreHistory = page.meta != null && page.meta.hasMore;

                currentMessages.clear();
                seenMessageIds.clear();
                if (page.data != null) {
                    for (MessageResource m : page.data) {
                        if (seenMessageIds.add(m.id)) {
                            currentMessages.add(m);
                        }
                    }
                }
                messagesLiveData.setValue(new ArrayList<>(currentMessages));
            } else if (result.error != null) {
                if (result.error.getStatusCode() == 403) {
                    emailUnverifiedLiveData.setValue(true);
                }
                errorLiveData.setValue(result.error.getMessage());
            }
        });
    }

    public void loadOlderMessages() {
        if (isFetchingOlder || !hasMoreHistory || Boolean.TRUE.equals(initialLoadingLiveData.getValue())) {
            return;
        }
        isFetchingOlder = true;
        loadingOlderLiveData.setValue(true);
        int nextPage = currentPage + 1;

        observeOnce(chatRepository.fetchMessages(peerUserId, nextPage, PER_PAGE), result -> {
            isFetchingOlder = false;
            loadingOlderLiveData.setValue(false);
            if (result.isSuccess() && result.data != null) {
                MessageListResponse page = result.data;
                currentPage = page.meta != null ? Math.max(nextPage, page.meta.currentPage) : nextPage;
                hasMoreHistory = page.meta != null && page.meta.hasMore;

                if (page.data != null && !page.data.isEmpty()) {
                    List<MessageResource> toPrepend = new ArrayList<>();
                    for (MessageResource m : page.data) {
                        if (seenMessageIds.add(m.id)) {
                            toPrepend.add(m);
                        }
                    }
                    if (!toPrepend.isEmpty()) {
                        currentMessages.addAll(0, toPrepend);
                        messagesLiveData.setValue(new ArrayList<>(currentMessages));
                    }
                }
            } else if (result.error != null) {
                toastErrorLiveData.setValue(result.error.getMessage());
            }
        });
    }

    public void sendMessage(@NonNull Context context, @Nullable String rawText, @Nullable Uri imageUri) {
        if (Boolean.TRUE.equals(sendingLiveData.getValue())) {
            return;
        }
        String text = rawText != null ? rawText.trim() : "";
        if (text.isEmpty() && imageUri == null) {
            return;
        }

        sendingLiveData.setValue(true);
        chatRepository.sendTyping(peerUserId, false);

        if (imageUri != null) {
            observeOnce(chatRepository.uploadChatImage(context, imageUri), uploadResult -> {
                if (uploadResult.isSuccess() && uploadResult.data != null) {
                    dispatchSendMessage(text.isEmpty() ? null : text, uploadResult.data);
                } else {
                    sendingLiveData.setValue(false);
                    String msg = uploadResult.error != null
                            ? uploadResult.error.getMessage()
                            : "Không thể tải ảnh lên.";
                    toastErrorLiveData.setValue(msg);
                }
            });
        } else {
            dispatchSendMessage(text, null);
        }
    }

    private void dispatchSendMessage(@Nullable String content, @Nullable String imageUrl) {
        observeOnce(chatRepository.sendMessage(peerUserId, content, imageUrl), sendResult -> {
            sendingLiveData.setValue(false);
            if (sendResult.isSuccess() && sendResult.data != null) {
                emailUnverifiedLiveData.setValue(false);
                appendOrReplaceMessage(sendResult.data);
                messageSentEventLiveData.setValue(true);
            } else if (sendResult.error != null) {
                if (sendResult.error.getStatusCode() == 403) {
                    emailUnverifiedLiveData.setValue(true);
                }
                toastErrorLiveData.setValue(sendResult.error.getMessage());
            }
        });
    }

    public void onInputTextChanged(@NonNull String text) {
        boolean typing = !text.trim().isEmpty();
        chatRepository.sendTyping(peerUserId, typing);
    }

    public void notifyStopTyping() {
        chatRepository.sendTyping(peerUserId, false);
    }

    @NonNull
    public LiveData<ApiResult<Void>> resendVerificationEmail() {
        return chatRepository.resendVerificationEmail();
    }

    private boolean belongsToRoom(@NonNull MessageResource msg) {
        int myId = getCurrentUserId();
        if (myId <= 0) {
            return false;
        }
        return (msg.senderId == myId && msg.receiverId == peerUserId)
                || (msg.senderId == peerUserId && msg.receiverId == myId);
    }

    private void appendOrReplaceMessage(@NonNull MessageResource message) {
        if (seenMessageIds.add(message.id)) {
            currentMessages.add(message);
            messagesLiveData.setValue(new ArrayList<>(currentMessages));
        }
    }

    private <T> void observeOnce(
            @NonNull LiveData<ApiResult<T>> source,
            @NonNull ResultCallback<T> callback
    ) {
        source.observeForever(new Observer<ApiResult<T>>() {
            @Override
            public void onChanged(ApiResult<T> result) {
                if (result == null || result.isLoading()) {
                    return;
                }
                source.removeObserver(this);
                callback.onComplete(result);
            }
        });
    }

    private interface ResultCallback<T> {
        void onComplete(@NonNull ApiResult<T> result);
    }
}
