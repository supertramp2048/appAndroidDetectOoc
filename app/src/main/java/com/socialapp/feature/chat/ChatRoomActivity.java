package com.socialapp.feature.chat;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.socialapp.MyApplication;
import com.socialapp.R;
import com.socialapp.core.di.AppContainer;
import com.socialapp.core.navigation.Navigator;
import com.socialapp.core.network.dto.MessageResource;
import com.socialapp.databinding.ActivityChatRoomBinding;

import java.util.Collections;
import java.util.List;

public class ChatRoomActivity extends AppCompatActivity {

    public static final String EXTRA_PEER_USER_ID = "extra_peer_user_id";
    public static final String EXTRA_PEER_NAME = "extra_peer_name";
    public static final String EXTRA_PEER_AVATAR = "extra_peer_avatar";

    private ActivityChatRoomBinding binding;
    private ChatRoomViewModel viewModel;
    private MessageAdapter adapter;
    private LinearLayoutManager layoutManager;

    private int peerUserId;
    private String peerName;
    @Nullable
    private String peerAvatarUrl;
    @Nullable
    private Uri pendingImageUri;

    private int previousCount = 0;
    private int previousFirstId = -1;
    private int previousLastId = -1;
    private boolean pendingScrollToBottom = true;

    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri == null) {
                    return;
                }
                pendingImageUri = uri;
                binding.layoutPendingImage.setVisibility(View.VISIBLE);
                Glide.with(this)
                        .load(uri)
                        .centerCrop()
                        .into(binding.ivPendingImage);
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityChatRoomBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        peerUserId = getIntent().getIntExtra(EXTRA_PEER_USER_ID, -1);
        peerName = getIntent().getStringExtra(EXTRA_PEER_NAME);
        peerAvatarUrl = getIntent().getStringExtra(EXTRA_PEER_AVATAR);
        if (peerUserId <= 0) {
            finish();
            return;
        }
        if (peerName == null || peerName.trim().isEmpty()) {
            peerName = getString(R.string.chat_room_default_title);
        }

        AppContainer container = MyApplication.getAppContainer(this);
        if (!container.getSessionManager().isLoggedIn()) {
            Navigator.navigateTo(this, Navigator.ROUTE_LOGIN);
            finish();
            return;
        }

        ChatRepository chatRepository = container.getChatRepository();
        viewModel = new ViewModelProvider(this, new ViewModelProvider.Factory() {
            @NonNull
            @Override
            @SuppressWarnings("unchecked")
            public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
                return (T) new ChatRoomViewModel(peerUserId, chatRepository);
            }
        }).get(ChatRoomViewModel.class);

        setupHeader();
        setupRecycler();
        setupComposer();
        observeViewModel();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (viewModel != null) {
            viewModel.setRoomActive(true);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (viewModel != null) {
            viewModel.setRoomActive(false);
            viewModel.notifyStopTyping();
        }
    }

    private void setupHeader() {
        binding.btnBack.setOnClickListener(v -> finish());
        binding.tvPeerName.setText(peerName);
        binding.ivPeerAvatar.loadAvatar(peerAvatarUrl);
        binding.layoutPeerInfo.setOnClickListener(v ->
                Navigator.navigateToUserProfile(this, peerUserId));
    }

    private void setupRecycler() {
        adapter = new MessageAdapter(viewModel.getCurrentUserId(), this::showFullScreenImage);
        layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(true);
        binding.recyclerMessages.setLayoutManager(layoutManager);
        binding.recyclerMessages.setAdapter(adapter);
        binding.recyclerMessages.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy < 0 && layoutManager.findFirstVisibleItemPosition() <= 2) {
                    viewModel.loadOlderMessages();
                }
            }
        });
    }

    private void setupComposer() {
        binding.btnAttachImage.setOnClickListener(v -> pickImageLauncher.launch("image/*"));

        binding.btnRemovePendingImage.setOnClickListener(v -> clearPendingImage());

        binding.btnSend.setOnClickListener(v -> submitCurrentMessage());

        binding.etMessage.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitCurrentMessage();
                return true;
            }
            return false;
        });

        binding.etMessage.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                viewModel.onInputTextChanged(s != null ? s.toString() : "");
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        binding.errorMessages.setOnRetryClickListener(v -> viewModel.loadInitialMessages());

        binding.btnRoomResendVerify.setOnClickListener(v -> {
            binding.btnRoomResendVerify.setEnabled(false);
            viewModel.resendVerificationEmail().observe(this, result -> {
                if (result == null || result.isLoading()) {
                    return;
                }
                binding.btnRoomResendVerify.setEnabled(true);
                if (result.isSuccess()) {
                    Toast.makeText(this, R.string.chat_verify_email_sent, Toast.LENGTH_LONG).show();
                } else if (result.error != null) {
                    Toast.makeText(this, result.error.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void submitCurrentMessage() {
        String text = binding.etMessage.getText() != null
                ? binding.etMessage.getText().toString()
                : "";
        if (text.trim().isEmpty() && pendingImageUri == null) {
            return;
        }
        pendingScrollToBottom = true;
        viewModel.sendMessage(this, text, pendingImageUri);
    }

    private void clearPendingImage() {
        pendingImageUri = null;
        binding.ivPendingImage.setImageDrawable(null);
        binding.layoutPendingImage.setVisibility(View.GONE);
    }

    private void observeViewModel() {
        viewModel.getMessages().observe(this, items -> {
            List<MessageResource> list = items != null ? items : Collections.emptyList();
            int firstId = list.isEmpty() ? -1 : list.get(0).id;
            int lastId = list.isEmpty() ? -1 : list.get(list.size() - 1).id;

            boolean prependedHistory = previousCount > 0 && list.size() > previousCount
                    && firstId != previousFirstId && lastId == previousLastId;
            boolean appendedNew = list.size() > previousCount && lastId != previousLastId;
            boolean nearBottom = previousCount == 0
                    || layoutManager.findLastVisibleItemPosition() >= Math.max(0, previousCount - 3);

            int savedAnchorPosition = layoutManager.findFirstVisibleItemPosition();
            View topChild = binding.recyclerMessages.getChildAt(0);
            int savedOffset = topChild != null ? topChild.getTop() : 0;
            int addedCount = Math.max(0, list.size() - previousCount);

            adapter.submitList(list, () -> {
                if (prependedHistory && savedAnchorPosition >= 0) {
                    layoutManager.scrollToPositionWithOffset(savedAnchorPosition + addedCount, savedOffset);
                } else if ((appendedNew || pendingScrollToBottom) && nearBottom && !list.isEmpty()) {
                    pendingScrollToBottom = false;
                    binding.recyclerMessages.scrollToPosition(list.size() - 1);
                }
            });

            previousCount = list.size();
            previousFirstId = firstId;
            previousLastId = lastId;
            updateMessageStateViews(list);
        });

        viewModel.getInitialLoading().observe(this, loading -> {
            boolean isLoading = Boolean.TRUE.equals(loading);
            binding.progressInitial.setVisibility(isLoading && adapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
            if (isLoading) {
                binding.errorMessages.setVisibility(View.GONE);
                binding.emptyMessages.setVisibility(View.GONE);
            }
        });

        viewModel.getLoadingOlder().observe(this, loadingOlder ->
                binding.progressLoadingOlder.setVisibility(Boolean.TRUE.equals(loadingOlder) ? View.VISIBLE : View.GONE));

        viewModel.getSending().observe(this, sending -> {
            boolean isSending = Boolean.TRUE.equals(sending);
            binding.btnSend.setVisibility(isSending ? View.INVISIBLE : View.VISIBLE);
            binding.progressSending.setVisibility(isSending ? View.VISIBLE : View.GONE);
            binding.btnSend.setEnabled(!isSending);
            binding.btnAttachImage.setEnabled(!isSending);
        });

        viewModel.getMessageSentEvent().observe(this, sent -> {
            if (Boolean.TRUE.equals(sent)) {
                binding.etMessage.setText("");
                clearPendingImage();
            }
        });

        viewModel.getPeerOnline().observe(this, online -> updatePeerSubtitle(
                Boolean.TRUE.equals(online),
                Boolean.TRUE.equals(viewModel.getPeerTyping().getValue())
        ));

        viewModel.getPeerTyping().observe(this, typing -> {
            boolean isTyping = Boolean.TRUE.equals(typing);
            binding.tvTypingIndicator.setText(getString(R.string.chat_typing_indicator, peerName));
            binding.tvTypingIndicator.setVisibility(isTyping ? View.VISIBLE : View.GONE);
            updatePeerSubtitle(Boolean.TRUE.equals(viewModel.getPeerOnline().getValue()), isTyping);
        });

        viewModel.getEmailUnverified().observe(this, unverified ->
                binding.layoutRoomVerifyWarning.setVisibility(Boolean.TRUE.equals(unverified) ? View.VISIBLE : View.GONE));

        viewModel.getError().observe(this, errorMsg -> {
            if (errorMsg != null && adapter.getItemCount() == 0) {
                binding.recyclerMessages.setVisibility(View.GONE);
                binding.emptyMessages.setVisibility(View.GONE);
                binding.errorMessages.setErrorMessage(errorMsg);
                binding.errorMessages.setVisibility(View.VISIBLE);
            }
        });

        viewModel.getToastError().observe(this, msg -> {
            if (msg != null && !msg.trim().isEmpty()) {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updatePeerSubtitle(boolean isOnline, boolean isTyping) {
        binding.viewPeerOnline.setVisibility(isOnline ? View.VISIBLE : View.GONE);
        if (isTyping) {
            binding.tvPeerStatus.setText(R.string.chat_typing_short);
            binding.tvPeerStatus.setVisibility(View.VISIBLE);
        } else if (isOnline) {
            binding.tvPeerStatus.setText(R.string.chat_online_status);
            binding.tvPeerStatus.setVisibility(View.VISIBLE);
        } else {
            binding.tvPeerStatus.setVisibility(View.GONE);
        }
    }

    private void updateMessageStateViews(@NonNull List<MessageResource> list) {
        boolean isLoading = Boolean.TRUE.equals(viewModel.getInitialLoading().getValue());
        boolean hasError = viewModel.getError().getValue() != null;
        if (!list.isEmpty()) {
            binding.emptyMessages.setVisibility(View.GONE);
            binding.errorMessages.setVisibility(View.GONE);
            binding.recyclerMessages.setVisibility(View.VISIBLE);
        } else if (!isLoading && !hasError) {
            binding.recyclerMessages.setVisibility(View.GONE);
            binding.emptyMessages.setEmptyMessage(getString(R.string.chat_empty_messages));
            binding.emptyMessages.setVisibility(View.VISIBLE);
        }
    }

    private void showFullScreenImage(@NonNull String imageUrl) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        }

        ImageView imageView = new ImageView(this);
        imageView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        imageView.setOnClickListener(v -> dialog.dismiss());

        Glide.with(this)
                .load(imageUrl)
                .into(imageView);

        dialog.setContentView(imageView);
        dialog.show();
    }
}
