package com.socialapp.feature.chat;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.socialapp.core.network.ApiResult;
import com.socialapp.core.network.dto.ConversationListResponse;
import com.socialapp.core.network.dto.ConversationResource;

import java.util.List;
import java.util.Set;

public final class ChatListViewModel extends ViewModel {

    private static final int PER_PAGE = 20;

    private final ChatRepository repository;
    private final MutableLiveData<Boolean> loadingMoreLiveData = new MutableLiveData<>(false);

    private int currentPage = 1;
    private boolean hasMore = false;
    private boolean isFetching = false;

    public ChatListViewModel(@NonNull ChatRepository repository) {
        this.repository = repository;
    }

    @NonNull
    public LiveData<List<ConversationResource>> getConversations() {
        return repository.getConversationsLiveData();
    }

    @NonNull
    public LiveData<ApiResult<ConversationListResponse>> getConversationsState() {
        return repository.getConversationsStateLiveData();
    }

    @NonNull
    public LiveData<Set<Integer>> getOnlineUserIds() {
        return repository.getOnlineUserIdsLiveData();
    }

    @NonNull
    public LiveData<Boolean> getEmailUnverified() {
        return repository.getEmailUnverifiedLiveData();
    }

    @NonNull
    public LiveData<Boolean> getLoadingMore() {
        return loadingMoreLiveData;
    }

    public boolean isLoggedIn() {
        return repository.isLoggedIn();
    }

    public int getCurrentUserId() {
        return repository.getCurrentUserId();
    }

    public void refresh() {
        if (!repository.isLoggedIn() || isFetching) {
            return;
        }
        currentPage = 1;
        hasMore = false;
        isFetching = true;
        repository.fetchConversations(1, PER_PAGE);
    }

    public void loadNextPage() {
        if (!repository.isLoggedIn() || isFetching || !hasMore) {
            return;
        }
        isFetching = true;
        loadingMoreLiveData.setValue(true);
        repository.fetchConversations(currentPage + 1, PER_PAGE);
    }

    public void onStateUpdated(@NonNull ApiResult<ConversationListResponse> result) {
        if (result.isLoading()) {
            return;
        }
        isFetching = false;
        loadingMoreLiveData.setValue(false);
        if (result.isSuccess() && result.data != null && result.data.meta != null) {
            currentPage = Math.max(1, result.data.meta.currentPage);
            hasMore = result.data.meta.hasMore;
        }
    }

    @NonNull
    public LiveData<ApiResult<Void>> resendVerificationEmail() {
        return repository.resendVerificationEmail();
    }
}
