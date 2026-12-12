package com.socialapp.feature.home;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.google.android.material.badge.BadgeDrawable;
import com.socialapp.MyApplication;
import com.socialapp.R;
import com.socialapp.core.di.AppContainer;
import com.socialapp.core.navigation.Navigator;
import com.socialapp.core.network.dto.UserResource;
import com.socialapp.core.session.SessionManager;
import com.socialapp.feature.auth.AuthRepository;
import com.socialapp.core.ui.RequireLoginBottomSheet;
import com.socialapp.core.ui.blocks.adapter.HighRefreshRateHelper;
import com.socialapp.databinding.ActivityHomeBinding;
import com.socialapp.feature.chat.ChatRepository;
import com.socialapp.feature.factcheck.AiChatBottomSheet;
import com.socialapp.feature.feed.FeedAdapter;
import com.socialapp.feature.feed.FeedFragment;
import com.socialapp.feature.feed.FeedViewModel.FeedTab;

public class HomeActivity extends AppCompatActivity {

    public static final String EXTRA_NAV_DESTINATION = "EXTRA_NAV_DESTINATION";
    public static final String EXTRA_FEED_TAB = "EXTRA_FEED_TAB";
    private static final String STATE_PENDING_FEED_TAB = "pending_feed_tab";

    private ActivityHomeBinding binding;
    private NavHostFragment navHostFragment;
    private NavController navController;
    private SessionManager sessionManager;
    private ChatRepository chatRepository;
    private FeedTab pendingFeedTab;

    private final NavController.OnDestinationChangedListener destinationChangedListener =
            (controller, destination, arguments) -> {
                boolean isChatTab = destination.getId() == R.id.nav_chat;
                int fabVisibility = isChatTab ? View.GONE : View.VISIBLE;
                binding.fabCreatePost.setVisibility(fabVisibility);
                binding.fabAiAssistant.setVisibility(fabVisibility);
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        FeedTab launchTab = savedInstanceState == null ? readFeedTab(getIntent()) : null;
        pendingFeedTab = savedInstanceState == null ? launchTab
                : FeedTab.fromRouteValue(savedInstanceState.getString(STATE_PENDING_FEED_TAB));
        super.onCreate(savedInstanceState);
        HighRefreshRateHelper.requestHighRefreshRate(this);
        binding = ActivityHomeBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        AppContainer container = MyApplication.getAppContainer(this);
        sessionManager = container.getSessionManager();
        chatRepository = container.getChatRepository();

        navHostFragment = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment);
        if (navHostFragment != null) {
            navController = navHostFragment.getNavController();
            NavigationUI.setupWithNavController(binding.bottomNavigation, navController);
            binding.bottomNavigation.setOnItemSelectedListener(item ->
                    NavigationUI.onNavDestinationSelected(item, navController));
            navController.addOnDestinationChangedListener(destinationChangedListener);
        }

        if (savedInstanceState == null) {
            handleNavigationIntent(getIntent(), launchTab != null);
        }

        binding.fabCreatePost.setOnClickListener(v -> {
            if (sessionManager.isLoggedIn()) {
                UserResource currentUser = sessionManager.getCurrentUser();
                if (currentUser != null && !currentUser.isEmailVerified()) {
                    showEmailVerificationRequiredDialog();
                } else {
                    Navigator.navigateToCreatePost(this, null, null, null);
                }
            } else {
                RequireLoginBottomSheet bottomSheet = RequireLoginBottomSheet.newInstance();
                bottomSheet.setOnLoginClickListener(() -> Navigator.navigateTo(this, Navigator.ROUTE_LOGIN));
                bottomSheet.show(getSupportFragmentManager(), "RequireLogin");
            }
        });

        binding.fabAiAssistant.setOnClickListener(v -> {
            AiChatBottomSheet bottomSheet = AiChatBottomSheet.newInstanceForSearch();
            bottomSheet.show(getSupportFragmentManager(), "AiChatBottomSheet");
        });

        observeChatBadgeAndSession();

        // L3 ViewHolder pool warmup only — keep Reading Path strictly 0-WebView.
        container.getBlockWarmupEngine().scheduleL3PoolWarmup(
                binding.getRoot(),
                () -> {
                    FeedAdapter.preallocatePostHolders(this, container.getUnifiedBlockViewPool(), 4);
                    FeedAdapter.preallocateAdHolders(this, container.getUnifiedBlockViewPool(), 2);
                }
        );
    }

    private void showEmailVerificationRequiredDialog() {
        AuthRepository authRepository = new AuthRepository(
                MyApplication.getAppContainer(this).getSocialAppApiService(),
                sessionManager
        );
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Cần xác thực Email")
                .setMessage("Vui lòng xác thực địa chỉ email bằng mã OTP (hiệu lực 4 phút) trước khi đăng bài hoặc nhắn tin.")
                .setPositiveButton("Gửi mã OTP", (d, w) -> authRepository.sendEmailVerification().observe(this, res -> {
                    if (res != null && res.isSuccess()) {
                        android.widget.Toast.makeText(this, res.data != null ? res.data : "Đã gửi mã OTP.", android.widget.Toast.LENGTH_SHORT).show();
                        showEnterOtpDialog(authRepository);
                    } else if (res != null && res.isError() && res.error != null) {
                        android.widget.Toast.makeText(this, res.error.getMessage(), android.widget.Toast.LENGTH_SHORT).show();
                    }
                }))
                .setNeutralButton("Nhập OTP", (d, w) -> showEnterOtpDialog(authRepository))
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void showEnterOtpDialog(@NonNull AuthRepository authRepository) {
        android.widget.EditText otpInput = new android.widget.EditText(this);
        otpInput.setHint("Nhập mã OTP 6 chữ số");
        otpInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        otpInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(otpInput);

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Nhập mã OTP")
                .setMessage("Nhập mã OTP 6 chữ số từ email của bạn (hiệu lực 4 phút):")
                .setView(container)
                .setPositiveButton("Xác nhận", (d, w) -> {
                    String otp = otpInput.getText() != null ? otpInput.getText().toString().trim() : "";
                    if (otp.length() != 6) {
                        android.widget.Toast.makeText(this, "Vui lòng nhập đủ 6 chữ số OTP.", android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    authRepository.verifyEmailOtp(otp).observe(this, res -> {
                        if (res != null && res.isSuccess()) {
                            android.widget.Toast.makeText(this, "Email đã được xác thực!", android.widget.Toast.LENGTH_SHORT).show();
                            Navigator.navigateToCreatePost(this, null, null, null);
                        } else if (res != null && res.isError() && res.error != null) {
                            android.widget.Toast.makeText(this, res.error.getMessage(), android.widget.Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (sessionManager != null && sessionManager.isLoggedIn()) {
            chatRepository.fetchConversations(1, 20);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        pendingFeedTab = readFeedTab(intent);
        handleNavigationIntent(intent, pendingFeedTab != null);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingFeedTab != null) {
            outState.putString(STATE_PENDING_FEED_TAB, pendingFeedTab.getRouteValue());
        }
    }

    @Override
    protected void onDestroy() {
        if (navController != null) {
            navController.removeOnDestinationChangedListener(destinationChangedListener);
        }
        super.onDestroy();
    }

    @Nullable
    public FeedTab consumeFeedTabRequest() {
        FeedTab tab = pendingFeedTab;
        pendingFeedTab = null;
        return tab;
    }

    @Nullable
    private FeedTab readFeedTab(@Nullable Intent intent) {
        if (intent == null || intent.getIntExtra(EXTRA_NAV_DESTINATION, -1) != R.id.nav_home) {
            return null;
        }
        return FeedTab.fromRouteValue(intent.getStringExtra(EXTRA_FEED_TAB));
    }

    private void handleNavigationIntent(Intent intent, boolean hasFeedTabRequest) {
        if (intent != null && intent.hasExtra(EXTRA_NAV_DESTINATION) && navController != null) {
            int destId = intent.getIntExtra(EXTRA_NAV_DESTINATION, -1);
            if (hasFeedTabRequest && navController.getCurrentDestination() != null
                    && navController.getCurrentDestination().getId() == R.id.nav_home) {
                Fragment current = navHostFragment.getChildFragmentManager().getPrimaryNavigationFragment();
                if (current instanceof FeedFragment
                        && current.getView() != null
                        && current.getViewLifecycleOwner().getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)
                        && pendingFeedTab != null) {
                    ((FeedFragment) current).applyRequestedTab(consumeFeedTabRequest());
                }
                return;
            }
            if (destId != -1) {
                try {
                    navController.navigate(destId);
                } catch (Exception ignored) {
                    pendingFeedTab = null;
                }
            }
        }
    }

    private void observeChatBadgeAndSession() {
        sessionManager.getSessionLiveData().observe(this, state -> {
            if (state != null && state.isLoggedIn) {
                chatRepository.fetchConversations(1, 20);
            } else {
                updateChatBadge(0);
            }
        });

        chatRepository.getUnreadCountLiveData().observe(this, count ->
                updateChatBadge(count != null ? count : 0));
    }

    private void updateChatBadge(int unreadCount) {
        if (binding == null) {
            return;
        }
        if (unreadCount > 0) {
            BadgeDrawable badge = binding.bottomNavigation.getOrCreateBadge(R.id.nav_chat);
            badge.setVisible(true);
            badge.setNumber(unreadCount);
        } else {
            binding.bottomNavigation.removeBadge(R.id.nav_chat);
        }
    }
}
