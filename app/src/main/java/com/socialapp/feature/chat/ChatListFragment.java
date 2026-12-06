package com.socialapp.feature.chat;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.socialapp.MyApplication;
import com.socialapp.R;
import com.socialapp.core.di.AppContainer;
import com.socialapp.core.navigation.Navigator;
import com.socialapp.core.network.ApiResult;
import com.socialapp.core.network.dto.ConversationResource;
import com.socialapp.core.network.dto.UserResource;
import com.socialapp.core.session.SessionManager;
import com.socialapp.databinding.FragmentChatListBinding;

import java.util.Collections;
import java.util.List;

public class ChatListFragment extends Fragment {

    private FragmentChatListBinding binding;
    private ChatListViewModel viewModel;
    private SessionManager sessionManager;
    private ConversationAdapter adapter;
    private boolean lastLoggedInState = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentChatListBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        AppContainer container = MyApplication.getAppContainer(requireContext());
        sessionManager = container.getSessionManager();
        ChatRepository chatRepository = container.getChatRepository();

        viewModel = new ViewModelProvider(this, new ViewModelProvider.Factory() {
            @NonNull
            @Override
            @SuppressWarnings("unchecked")
            public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
                return (T) new ChatListViewModel(chatRepository);
            }
        }).get(ChatListViewModel.class);

        setupToolbar();
        setupRecycler();
        setupActions();
        observeViewModel();

        lastLoggedInState = sessionManager.isLoggedIn();
        updateAuthVisibility(lastLoggedInState);
        if (lastLoggedInState) {
            viewModel.refresh();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (viewModel != null && viewModel.isLoggedIn()) {
            viewModel.refresh();
        }
    }

    private void setupToolbar() {
        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_chat_search) {
                Navigator.navigateTo(requireContext(), Navigator.ROUTE_SEARCH);
                return true;
            }
            return false;
        });
    }

    private void setupRecycler() {
        adapter = new ConversationAdapter(conv -> {
            UserResource peer = conv.user;
            if (peer == null || peer.id <= 0) {
                return;
            }
            Navigator.navigateToChatRoom(
                    requireContext(),
                    peer.id,
                    peer.name != null ? peer.name : getString(R.string.chat_room_default_title),
                    peer.getAvatarUrl()
            );
        });
        adapter.setCurrentUserId(viewModel.getCurrentUserId());

        LinearLayoutManager lm = new LinearLayoutManager(requireContext());
        binding.recyclerConversations.setLayoutManager(lm);
        binding.recyclerConversations.addItemDecoration(
                new DividerItemDecoration(requireContext(), DividerItemDecoration.VERTICAL)
        );
        binding.recyclerConversations.setAdapter(adapter);
        binding.recyclerConversations.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy <= 0) {
                    return;
                }
                int total = lm.getItemCount();
                int lastVisible = lm.findLastVisibleItemPosition();
                if (total > 0 && lastVisible >= total - 3) {
                    viewModel.loadNextPage();
                }
            }
        });
    }

    private void setupActions() {
        binding.swipeRefresh.setOnRefreshListener(() -> {
            if (viewModel.isLoggedIn()) {
                viewModel.refresh();
            } else {
                binding.swipeRefresh.setRefreshing(false);
            }
        });

        binding.btnChatLogin.setOnClickListener(v ->
                Navigator.navigateTo(requireContext(), Navigator.ROUTE_LOGIN));

        binding.errorState.setOnRetryClickListener(v -> viewModel.refresh());

        binding.btnResendVerifyEmail.setOnClickListener(v -> {
            binding.btnResendVerifyEmail.setEnabled(false);
            viewModel.resendVerificationEmail().observe(getViewLifecycleOwner(), result -> {
                if (result == null || result.isLoading()) {
                    return;
                }
                binding.btnResendVerifyEmail.setEnabled(true);
                if (result.isSuccess()) {
                    Toast.makeText(requireContext(), R.string.chat_verify_email_sent, Toast.LENGTH_LONG).show();
                } else if (result.error != null) {
                    Toast.makeText(requireContext(), result.error.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void observeViewModel() {
        sessionManager.getSessionLiveData().observe(getViewLifecycleOwner(), state -> {
            boolean loggedIn = state != null && state.isLoggedIn;
            adapter.setCurrentUserId(state != null && state.user != null ? state.user.id : -1);
            updateAuthVisibility(loggedIn);
            if (loggedIn && !lastLoggedInState) {
                viewModel.refresh();
            }
            lastLoggedInState = loggedIn;
        });

        viewModel.getConversations().observe(getViewLifecycleOwner(), items -> {
            List<ConversationResource> list = items != null ? items : Collections.emptyList();
            adapter.submitList(list);
            updateEmptyOrListState(list);
        });

        viewModel.getOnlineUserIds().observe(getViewLifecycleOwner(), onlineIds -> {
            if (onlineIds != null) {
                adapter.setOnlineUserIds(onlineIds);
            }
        });

        viewModel.getEmailUnverified().observe(getViewLifecycleOwner(), unverified -> {
            if (binding == null) {
                return;
            }
            boolean show = Boolean.TRUE.equals(unverified) && viewModel.isLoggedIn();
            binding.layoutEmailUnverified.setVisibility(show ? View.VISIBLE : View.GONE);
        });

        viewModel.getConversationsState().observe(getViewLifecycleOwner(), result -> {
            if (binding == null || result == null) {
                return;
            }
            viewModel.onStateUpdated(result);
            boolean hasItems = adapter.getItemCount() > 0;

            if (result.isLoading()) {
                if (!hasItems && !binding.swipeRefresh.isRefreshing()) {
                    binding.loadingSkeleton.setVisibility(View.VISIBLE);
                    binding.errorState.setVisibility(View.GONE);
                    binding.emptyState.setVisibility(View.GONE);
                }
                return;
            }

            binding.swipeRefresh.setRefreshing(false);
            binding.loadingSkeleton.setVisibility(View.GONE);

            if (result.isError()) {
                String msg = result.error != null ? result.error.getMessage() : getString(R.string.error_generic);
                boolean isUnverified = result.error != null && result.error.getStatusCode() == 403;
                if (isUnverified) {
                    binding.tvEmailUnverifiedMsg.setText(msg);
                    binding.layoutEmailUnverified.setVisibility(View.VISIBLE);
                    binding.errorState.setVisibility(View.GONE);
                } else if (!hasItems) {
                    binding.swipeRefresh.setVisibility(View.GONE);
                    binding.emptyState.setVisibility(View.GONE);
                    binding.errorState.setErrorMessage(msg);
                    binding.errorState.setVisibility(View.VISIBLE);
                } else {
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
                }
            } else if (result.isSuccess()) {
                binding.errorState.setVisibility(View.GONE);
                List<ConversationResource> current = viewModel.getConversations().getValue();
                updateEmptyOrListState(current != null ? current : Collections.emptyList());
            }
        });
    }

    private void updateAuthVisibility(boolean loggedIn) {
        if (binding == null) {
            return;
        }
        binding.layoutLoggedOut.setVisibility(loggedIn ? View.GONE : View.VISIBLE);
        if (!loggedIn) {
            binding.swipeRefresh.setVisibility(View.GONE);
            binding.loadingSkeleton.setVisibility(View.GONE);
            binding.emptyState.setVisibility(View.GONE);
            binding.errorState.setVisibility(View.GONE);
            binding.layoutEmailUnverified.setVisibility(View.GONE);
        } else {
            binding.swipeRefresh.setVisibility(View.VISIBLE);
        }
    }

    private void updateEmptyOrListState(@NonNull List<ConversationResource> items) {
        if (binding == null || !viewModel.isLoggedIn()) {
            return;
        }
        if (binding.errorState.getVisibility() == View.VISIBLE
                || binding.loadingSkeleton.getVisibility() == View.VISIBLE) {
            return;
        }
        if (items.isEmpty()) {
            ApiResult<?> state = viewModel.getConversationsState().getValue();
            if (state != null && state.isSuccess()) {
                binding.swipeRefresh.setVisibility(View.GONE);
                binding.emptyState.setEmptyMessage(getString(R.string.chat_empty_conversations));
                binding.emptyState.setVisibility(View.VISIBLE);
            }
        } else {
            binding.emptyState.setVisibility(View.GONE);
            binding.swipeRefresh.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
