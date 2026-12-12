package com.socialapp.feature.settings;

import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.socialapp.MyApplication;
import com.socialapp.R;
import com.socialapp.core.navigation.Navigator;
import com.socialapp.core.network.AppError;
import com.socialapp.core.network.dto.UserResource;
import com.socialapp.core.security.exif.ImageSanitizer;
import com.socialapp.core.security.exif.SanitizeConfig;
import com.socialapp.core.security.exif.SanitizedImageResult;
import com.socialapp.core.session.SessionManager;
import com.socialapp.core.ui.ConfirmDialog;
import com.socialapp.databinding.ActivitySettingsBinding;
import com.socialapp.feature.auth.AuthViewModel;

import java.io.File;

public class SettingsActivity extends AppCompatActivity {

    private ActivitySettingsBinding binding;
    private SettingsViewModel viewModel;
    private SessionManager sessionManager;
    private ImageSanitizer imageSanitizer;

    private boolean isAvatarPick = true;

    private final ActivityResultLauncher<String> imagePickerLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri != null) {
                    processPickedImage(uri);
                }
            }
    );

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = MyApplication.getAppContainer(this).getSessionManager();
        imageSanitizer = MyApplication.getAppContainer(this).getImageSanitizer();
        SettingsRepository repository = new SettingsRepository(
                MyApplication.getAppContainer(this).getSocialAppApiService(),
                sessionManager
        );
        viewModel = new ViewModelProvider(this, new SettingsViewModelFactory(repository)).get(SettingsViewModel.class);

        setupUI();
        observeSession();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sessionManager != null && sessionManager.isLoggedIn()) {
            viewModel.getTwoFactorStatus().observe(this, result -> {
                if (result != null && result.isSuccess() && result.data != null) {
                    updateTwoFactorBadge(result.data.enabled);
                }
            });
        }
    }

    private void setupUI() {
        binding.settingsToolbar.setNavigationOnClickListener(v -> finish());

        binding.itemEditName.setOnClickListener(v -> showEditNameDialog());

        binding.itemEditAvatar.setOnClickListener(v -> {
            isAvatarPick = true;
            imagePickerLauncher.launch("image/*");
        });

        binding.itemEditCover.setOnClickListener(v -> {
            isAvatarPick = false;
            imagePickerLauncher.launch("image/*");
        });

        binding.itemChangePassword.setOnClickListener(v -> showChangePasswordDialog());

        binding.itemTwoFactorAuth.setOnClickListener(v -> Navigator.navigateTo(this, Navigator.ROUTE_TWO_FACTOR));

        binding.itemAboutApp.setOnClickListener(v -> Navigator.navigateTo(this, Navigator.ROUTE_ABOUT));

        binding.btnSettingsLogout.setOnClickListener(v -> {
            ConfirmDialog dialog = new ConfirmDialog(
                    this,
                    "Đăng xuất",
                    "Bạn có chắc chắn muốn đăng xuất khỏi tài khoản?",
                    () -> {
                        binding.btnSettingsLogout.setEnabled(false);
                        viewModel.logout().observe(this, result -> {
                            if (result == null || result.isLoading()) {
                                return;
                            }
                            Toast.makeText(this, "Đã đăng xuất", Toast.LENGTH_SHORT).show();
                            finish();
                        });
                    }
            );
            dialog.show();
        });

        binding.btnSettingsDeleteAccount.setOnClickListener(v -> showDeleteAccountDialog());
    }

    private void observeSession() {
        sessionManager.getSessionLiveData().observe(this, state -> {
            if (state != null && state.isLoggedIn && state.user != null) {
                UserResource user = state.user;
                binding.settingsUserNameText.setText(user.name != null ? user.name : "Thành viên");

                if (binding.settingsUserAvatar != null && user.getAvatarUrl() != null) {
                    binding.settingsUserAvatar.loadAvatar(user.getAvatarUrl());
                }
                if (binding.settingsUserEmailText != null && user.email != null) {
                    binding.settingsUserEmailText.setText(user.email);
                }
                if (binding.settingsUserRoleChip != null && user.role != null) {
                    binding.settingsUserRoleChip.setText(user.role.toUpperCase());
                }

                updateTwoFactorBadge(user.isTwoFactorEnabled());

                if (user.role != null && ("admin".equalsIgnoreCase(user.role)
                        || "moderator".equalsIgnoreCase(user.role)
                        || "superadmin".equalsIgnoreCase(user.role))) {
                    binding.dividerAdmin.setVisibility(View.VISIBLE);
                    binding.itemAdminPanel.setVisibility(View.VISIBLE);
                    binding.itemAdminPanel.setOnClickListener(v -> Navigator.navigateTo(this, Navigator.ROUTE_ADMIN));
                } else {
                    binding.dividerAdmin.setVisibility(View.GONE);
                    binding.itemAdminPanel.setVisibility(View.GONE);
                }
            } else {
                finish();
            }
        });
    }

    private void updateTwoFactorBadge(boolean enabled) {
        if (binding == null) return;
        if (enabled) {
            binding.settings2faStatusBadge.setText("Đang bật");
            binding.settings2faStatusBadge.setBackgroundResource(R.drawable.bg_chip_success);
            binding.settings2faStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.app_success));
        } else {
            binding.settings2faStatusBadge.setText("Chưa bật");
            binding.settings2faStatusBadge.setBackgroundResource(R.drawable.bg_chip_neutral);
            binding.settings2faStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.app_text_primary));
        }
    }

    private void showEditNameDialog() {
        UserResource user = sessionManager.getCurrentUser();
        String currentName = user != null && user.name != null ? user.name : "";

        EditText input = new EditText(this);
        input.setHint("Tên hiển thị (tối đa 50 ký tự)");
        input.setText(currentName);
        input.setSelection(currentName.length());

        new AlertDialog.Builder(this)
                .setTitle("Đổi tên hiển thị")
                .setView(input)
                .setPositiveButton("Lưu", (dialog, which) -> {
                    String newName = input.getText().toString().trim();
                    if (newName.isEmpty()) {
                        Toast.makeText(this, "Tên không được để trống", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (newName.length() > 50) {
                        Toast.makeText(this, "Tên không được vượt quá 50 ký tự", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    Toast.makeText(this, "Đang cập nhật tên...", Toast.LENGTH_SHORT).show();

                    viewModel.updateName(newName).observe(this, result -> {
                        if (result != null && result.isSuccess()) {
                            Toast.makeText(this, "Đổi tên thành công", Toast.LENGTH_SHORT).show();
                        } else if (result != null && result.isError()) {
                            Toast.makeText(this, result.error != null ? result.error.getMessage() : "Đổi tên thất bại", Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void showChangePasswordDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 20, 40, 10);

        EditText inputCurrent = new EditText(this);
        inputCurrent.setHint("Mật khẩu hiện tại");
        inputCurrent.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        EditText inputNew = new EditText(this);
        inputNew.setHint("Mật khẩu mới (>= 8 ký tự: hoa, thường, số, đặc biệt)");
        inputNew.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        EditText inputConfirm = new EditText(this);
        inputConfirm.setHint("Xác nhận mật khẩu mới");
        inputConfirm.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        layout.addView(inputCurrent);
        layout.addView(inputNew);
        layout.addView(inputConfirm);

        new AlertDialog.Builder(this)
                .setTitle("Đổi mật khẩu")
                .setView(layout)
                .setPositiveButton("Lưu", (dialog, which) -> {
                    String currentPw = inputCurrent.getText().toString().trim();
                    String newPw = inputNew.getText().toString().trim();
                    String confirmPw = inputConfirm.getText().toString().trim();

                    if (currentPw.isEmpty()) {
                        Toast.makeText(this, "Vui lòng nhập mật khẩu hiện tại", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String pwErr = AuthViewModel.validateStrongPassword(newPw);
                    if (pwErr != null) {
                        Toast.makeText(this, pwErr, Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (!newPw.equals(confirmPw)) {
                        Toast.makeText(this, "Xác nhận mật khẩu mới không khớp", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    Toast.makeText(this, "Đang đổi mật khẩu...", Toast.LENGTH_SHORT).show();

                    viewModel.updatePassword(currentPw, newPw, confirmPw).observe(this, result -> {
                        if (result != null && result.isSuccess()) {
                            Toast.makeText(this, result.data != null ? result.data : "Đổi mật khẩu thành công", Toast.LENGTH_SHORT).show();
                        } else if (result != null && result.isError()) {
                            AppError err = result.error;
                            String currentPwErr = err != null ? err.getFirstFieldError("current_password") : null;
                            if (currentPwErr != null) {
                                Toast.makeText(this, "Mật khẩu hiện tại không đúng: " + currentPwErr, Toast.LENGTH_LONG).show();
                            } else {
                                Toast.makeText(this, err != null ? err.getMessage() : "Đổi mật khẩu thất bại", Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void showDeleteAccountDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 20, 40, 10);

        EditText inputPassword = new EditText(this);
        inputPassword.setHint("Nhập mật khẩu tài khoản");
        inputPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        EditText inputConfirmText = new EditText(this);
        inputConfirmText.setHint("Gõ lại chữ XOA để xác nhận");

        layout.addView(inputPassword);
        layout.addView(inputConfirmText);

        new AlertDialog.Builder(this)
                .setTitle("Xóa tài khoản vĩnh viễn")
                .setMessage("Hành động này sẽ xóa vĩnh viễn tài khoản và toàn bộ dữ liệu của bạn.")
                .setView(layout)
                .setPositiveButton("Xóa vĩnh viễn", (dialog, which) -> {
                    String password = inputPassword.getText().toString().trim();
                    String confirmText = inputConfirmText.getText().toString().trim();

                    if (password.isEmpty()) {
                        Toast.makeText(this, "Vui lòng nhập mật khẩu", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!"XOA".equalsIgnoreCase(confirmText)) {
                        Toast.makeText(this, "Bạn cần gõ đúng chữ XOA để xác nhận xóa", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    Toast.makeText(this, "Đang thực thi xóa tài khoản...", Toast.LENGTH_SHORT).show();

                    viewModel.deleteAccount(password).observe(this, result -> {
                        if (result != null && result.isSuccess()) {
                            Toast.makeText(this, "Tài khoản của bạn đã được xóa thành công", Toast.LENGTH_LONG).show();
                            finish();
                        } else if (result != null && result.isError()) {
                            Toast.makeText(this, result.error != null ? result.error.getMessage() : "Xóa tài khoản thất bại", Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void processPickedImage(@NonNull Uri uri) {
        final boolean avatarPick = isAvatarPick;
        SanitizeConfig config = avatarPick ? SanitizeConfig.forAvatar() : SanitizeConfig.forCoverPhoto();

        Toast.makeText(
                this,
                avatarPick ? "Đang xóa EXIF và tải avatar mới..." : "Đang xóa EXIF và tải ảnh bìa mới...",
                Toast.LENGTH_SHORT
        ).show();

        imageSanitizer.sanitizeAsync(this, uri, config, new ImageSanitizer.SanitizeCallback() {
            @Override
            public void onSuccess(@NonNull SanitizedImageResult sanitized) {
                if (isFinishing() || isDestroyed()) {
                    imageSanitizer.deleteTempFile(sanitized.cleanFile);
                    return;
                }
                final File cleanFile = sanitized.cleanFile;
                if (avatarPick) {
                    viewModel.updateAvatar(cleanFile).observe(SettingsActivity.this, result -> {
                        if (result == null || result.isLoading()) {
                            return;
                        }
                        imageSanitizer.deleteTempFile(cleanFile);
                        if (result.isSuccess()) {
                            Toast.makeText(SettingsActivity.this, "Cập nhật Avatar an toàn (đã xóa EXIF) thành công!", Toast.LENGTH_SHORT).show();
                        } else if (result.isError()) {
                            Toast.makeText(SettingsActivity.this, result.error != null ? result.error.getMessage() : "Tải avatar thất bại", Toast.LENGTH_SHORT).show();
                        }
                    });
                } else {
                    viewModel.updateCoverPhoto(cleanFile).observe(SettingsActivity.this, result -> {
                        if (result == null || result.isLoading()) {
                            return;
                        }
                        imageSanitizer.deleteTempFile(cleanFile);
                        if (result.isSuccess()) {
                            Toast.makeText(SettingsActivity.this, "Cập nhật Ảnh bìa an toàn (đã xóa EXIF) thành công!", Toast.LENGTH_SHORT).show();
                        } else if (result.isError()) {
                            Toast.makeText(SettingsActivity.this, result.error != null ? result.error.getMessage() : "Tải ảnh bìa thất bại", Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }

            @Override
            public void onError(@NonNull String errorMessage) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                Toast.makeText(SettingsActivity.this, errorMessage, Toast.LENGTH_LONG).show();
            }
        });
    }
}
