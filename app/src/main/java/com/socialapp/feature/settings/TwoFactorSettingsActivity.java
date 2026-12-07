package com.socialapp.feature.settings;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.socialapp.MyApplication;
import com.socialapp.R;
import com.socialapp.core.network.AppError;
import com.socialapp.core.network.dto.TwoFactorConfirmResponse;
import com.socialapp.core.network.dto.TwoFactorSetupResponse;
import com.socialapp.core.network.dto.TwoFactorStatusResponse;
import com.socialapp.core.security.QrCodeHelper;
import com.socialapp.core.session.SessionManager;
import com.socialapp.databinding.ActivityTwoFactorSettingsBinding;

import java.util.List;

public class TwoFactorSettingsActivity extends AppCompatActivity {

    private ActivityTwoFactorSettingsBinding binding;
    private SettingsViewModel viewModel;
    private SessionManager sessionManager;

    @Nullable
    private String pendingSecret;
    @Nullable
    private String pendingOtpAuthUri;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityTwoFactorSettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = MyApplication.getAppContainer(this).getSessionManager();
        if (!sessionManager.isLoggedIn()) {
            finish();
            return;
        }

        SettingsRepository repository = new SettingsRepository(
                MyApplication.getAppContainer(this).getSocialAppApiService(),
                sessionManager
        );
        viewModel = new ViewModelProvider(this, new SettingsViewModelFactory(repository)).get(SettingsViewModel.class);

        setupActions();
        loadStatus();
    }

    private void setupActions() {
        binding.twoFactorToolbar.setNavigationOnClickListener(v -> finish());

        binding.btnStart2faSetup.setOnClickListener(v -> promptPasswordForAction(
                "Xác nhận mật khẩu",
                "Nhập mật khẩu tài khoản hiện tại để khởi tạo khóa 2FA.",
                this::executeSetup
        ));

        binding.btnCopySetupSecret.setOnClickListener(v -> {
            if (pendingSecret == null || pendingSecret.isEmpty()) return;
            copyToClipboard("2FA Secret", pendingSecret);
            Toast.makeText(this, "Đã sao chép khóa bí mật!", Toast.LENGTH_SHORT).show();
        });

        binding.btnOpenAuthenticator.setOnClickListener(v -> {
            if (pendingOtpAuthUri == null || pendingOtpAuthUri.isEmpty()) return;
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(pendingOtpAuthUri));
            try {
                startActivity(intent);
            } catch (ActivityNotFoundException e) {
                Toast.makeText(
                        this,
                        "Chưa có ứng dụng hỗ trợ liên kết otpauth:// — hãy sao chép khóa bí mật và thêm thủ công vào Google Authenticator.",
                        Toast.LENGTH_LONG
                ).show();
            }
        });

        binding.btnConfirm2fa.setOnClickListener(v -> executeConfirm());

        binding.btnRegenerateRecoveryCodes.setOnClickListener(v -> promptPasswordForAction(
                "Tạo lại bộ mã khôi phục",
                "Toàn bộ mã khôi phục cũ sẽ bị vô hiệu hóa ngay lập tức. Nhập mật khẩu để xác nhận.",
                this::executeRegenerateRecoveryCodes
        ));

        binding.btnDisable2fa.setOnClickListener(v -> showDisableTwoFactorDialog());
    }

    private void loadStatus() {
        setLoading(true);
        viewModel.getTwoFactorStatus().observe(this, result -> {
            if (result == null) return;
            if (result.isLoading()) {
                setLoading(true);
            } else if (result.isSuccess() && result.data != null) {
                setLoading(false);
                renderStatus(result.data);
            } else if (result.isError()) {
                setLoading(false);
                Toast.makeText(
                        this,
                        result.error != null ? result.error.getMessage() : "Không thể tải trạng thái 2FA.",
                        Toast.LENGTH_SHORT
                ).show();
            }
        });
    }

    private void renderStatus(@NonNull TwoFactorStatusResponse status) {
        if (status.enabled) {
            pendingSecret = null;
            pendingOtpAuthUri = null;
            binding.cardTwoFactorSetup.setVisibility(View.GONE);
            binding.sectionTwoFactorDisabled.setVisibility(View.GONE);
            binding.sectionTwoFactorEnabled.setVisibility(View.VISIBLE);

            binding.twoFactorStatusBadge.setText("Đã kích hoạt");
            binding.twoFactorStatusBadge.setBackgroundResource(R.drawable.bg_chip_success);
            binding.twoFactorStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.app_success));

            String confirmedNote = status.confirmedAt != null && !status.confirmedAt.isEmpty()
                    ? "Xác thực 2 yếu tố đang bảo vệ tài khoản khi đăng nhập.\nKích hoạt lúc: " + status.confirmedAt
                    : "Xác thực 2 yếu tố đang được bật.";
            binding.twoFactorStatusSubtitle.setText(confirmedNote);

            binding.twoFactorRecoveryRemainingText.setVisibility(View.VISIBLE);
            binding.twoFactorRecoveryRemainingText.setText(
                    "Số mã khôi phục còn lại: " + status.recoveryCodesRemaining + " / 8"
            );
            binding.twoFactorRecoveryRemainingText.setTextColor(ContextCompat.getColor(
                    this,
                    status.recoveryCodesRemaining <= 2 ? R.color.app_danger : R.color.app_primary
            ));
        } else {
            binding.sectionTwoFactorEnabled.setVisibility(View.GONE);
            binding.sectionTwoFactorDisabled.setVisibility(View.VISIBLE);
            binding.twoFactorRecoveryRemainingText.setVisibility(View.GONE);

            binding.twoFactorStatusBadge.setText("Chưa kích hoạt");
            binding.twoFactorStatusBadge.setBackgroundResource(R.drawable.bg_chip_neutral);
            binding.twoFactorStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.app_text_primary));
            binding.twoFactorStatusSubtitle.setText(
                    "Tài khoản hiện chỉ dùng mật khẩu. Hãy bật 2FA qua Google Authenticator để chống chiếm quyền ngay cả khi lộ mật khẩu."
            );
        }
    }

    private void executeSetup(@NonNull String currentPassword) {
        setLoading(true);
        binding.textSetupError.setVisibility(View.GONE);

        viewModel.setupTwoFactor(currentPassword).observe(this, result -> {
            if (result == null) return;
            if (result.isLoading()) {
                setLoading(true);
            } else if (result.isSuccess() && result.data != null) {
                setLoading(false);
                TwoFactorSetupResponse setup = result.data;
                pendingSecret = setup.secret;
                pendingOtpAuthUri = setup.otpauthUri;

                if (pendingOtpAuthUri != null && !pendingOtpAuthUri.isEmpty()) {
                    Bitmap qrBitmap = QrCodeHelper.generateQrBitmap(pendingOtpAuthUri, 560);
                    if (qrBitmap != null) {
                        binding.imgSetupQrCode.setImageBitmap(qrBitmap);
                    }
                }
                binding.textSetupSecret.setText(pendingSecret != null ? pendingSecret : "");
                binding.inputConfirm2faOtp.setText("");
                binding.layoutConfirm2faOtp.setError(null);
                binding.cardTwoFactorSetup.setVisibility(View.VISIBLE);
                Toast.makeText(this, "Đã khởi tạo khóa 2FA. Hãy lưu vào Authenticator và nhập OTP.", Toast.LENGTH_SHORT).show();
            } else if (result.isError()) {
                setLoading(false);
                showApiError(result.error, "Không thể khởi tạo 2FA.");
            }
        });
    }

    private void executeConfirm() {
        binding.layoutConfirm2faOtp.setError(null);
        binding.textSetupError.setVisibility(View.GONE);

        String code = binding.inputConfirm2faOtp.getText() != null
                ? binding.inputConfirm2faOtp.getText().toString().trim()
                : "";
        if (!code.matches("^\\d{6}$")) {
            binding.layoutConfirm2faOtp.setError("Vui lòng nhập đủ 6 chữ số OTP từ ứng dụng Authenticator.");
            return;
        }

        setLoading(true);
        binding.btnConfirm2fa.setEnabled(false);

        viewModel.confirmTwoFactor(code).observe(this, result -> {
            if (result == null) return;
            if (result.isLoading()) {
                setLoading(true);
            } else if (result.isSuccess() && result.data != null) {
                setLoading(false);
                binding.btnConfirm2fa.setEnabled(true);
                TwoFactorConfirmResponse confirm = result.data;

                pendingSecret = null;
                pendingOtpAuthUri = null;
                binding.cardTwoFactorSetup.setVisibility(View.GONE);

                if (confirm.recoveryCodes != null && !confirm.recoveryCodes.isEmpty()) {
                    showRecoveryCodesDialog(confirm.recoveryCodes);
                } else {
                    Toast.makeText(this, "Đã kích hoạt 2FA thành công!", Toast.LENGTH_SHORT).show();
                }
                loadStatus();
            } else if (result.isError()) {
                setLoading(false);
                binding.btnConfirm2fa.setEnabled(true);
                String codeErr = result.error != null ? result.error.getFirstFieldError("code") : null;
                if (codeErr != null) {
                    binding.layoutConfirm2faOtp.setError(codeErr);
                } else {
                    binding.textSetupError.setText(result.error != null ? result.error.getMessage() : "Mã OTP không hợp lệ.");
                    binding.textSetupError.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    private void executeRegenerateRecoveryCodes(@NonNull String currentPassword) {
        setLoading(true);
        viewModel.regenerateRecoveryCodes(currentPassword).observe(this, result -> {
            if (result == null) return;
            if (result.isLoading()) {
                setLoading(true);
            } else if (result.isSuccess() && result.data != null) {
                setLoading(false);
                if (result.data.recoveryCodes != null && !result.data.recoveryCodes.isEmpty()) {
                    showRecoveryCodesDialog(result.data.recoveryCodes);
                }
                loadStatus();
            } else if (result.isError()) {
                setLoading(false);
                showApiError(result.error, "Không thể tạo lại mã khôi phục.");
            }
        });
    }

    private void showDisableTwoFactorDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 8);

        EditText inputPassword = new EditText(this);
        inputPassword.setHint("Mật khẩu hiện tại");
        inputPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        EditText inputCode = new EditText(this);
        inputCode.setHint("Mã OTP 6 số hoặc Mã khôi phục");
        inputCode.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);

        layout.addView(inputPassword);
        layout.addView(inputCode);

        new AlertDialog.Builder(this)
                .setTitle("Tắt xác thực 2 yếu tố")
                .setMessage("Tài khoản sẽ kém an toàn hơn khi tắt 2FA. Nhập mật khẩu và mã OTP (hoặc mã khôi phục) để xác nhận.")
                .setView(layout)
                .setPositiveButton("Tắt 2FA", (dialog, which) -> {
                    String password = inputPassword.getText().toString().trim();
                    String code = inputCode.getText().toString().trim();
                    if (password.isEmpty() || code.isEmpty()) {
                        Toast.makeText(this, "Vui lòng nhập đầy đủ mật khẩu và mã xác thực.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    setLoading(true);
                    viewModel.disableTwoFactor(password, code).observe(this, result -> {
                        if (result == null) return;
                        if (result.isLoading()) {
                            setLoading(true);
                        } else if (result.isSuccess()) {
                            setLoading(false);
                            Toast.makeText(this, "Đã tắt xác thực 2 yếu tố.", Toast.LENGTH_SHORT).show();
                            loadStatus();
                        } else if (result.isError()) {
                            setLoading(false);
                            showApiError(result.error, "Không thể tắt 2FA.");
                        }
                    });
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void promptPasswordForAction(
            @NonNull String title,
            @NonNull String message,
            @NonNull PasswordCallback callback
    ) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 20, 48, 8);

        EditText inputPassword = new EditText(this);
        inputPassword.setHint("Mật khẩu hiện tại");
        inputPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        layout.addView(inputPassword);

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setView(layout)
                .setPositiveButton("Tiếp tục", (dialog, which) -> {
                    String password = inputPassword.getText().toString().trim();
                    if (password.isEmpty()) {
                        Toast.makeText(this, "Vui lòng nhập mật khẩu hiện tại.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    callback.onPasswordEntered(password);
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void showRecoveryCodesDialog(@NonNull List<String> codes) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < codes.size(); i++) {
            sb.append(i + 1).append(". ").append(codes.get(i));
            if (i < codes.size() - 1) {
                sb.append('\n');
            }
        }
        String joinedCodes = String.join("\n", codes);

        TextView codesView = new TextView(this);
        codesView.setText(sb.toString());
        codesView.setTypeface(Typeface.MONOSPACE);
        codesView.setTextSize(15f);
        codesView.setTextColor(ContextCompat.getColor(this, R.color.app_text_primary));
        codesView.setPadding(48, 24, 48, 12);
        codesView.setTextIsSelectable(true);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("8 Mã khôi phục dự phòng (Chỉ hiện 1 lần)")
                .setMessage("Hãy lưu giữ các mã này ở nơi an toàn. Nếu mất điện thoại, bạn chỉ có thể dùng từng mã một lần để đăng nhập.")
                .setView(codesView)
                .setCancelable(false)
                .setNeutralButton("Sao chép tất cả", null)
                .setPositiveButton("Tôi đã lưu lại", (d, which) -> d.dismiss())
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            copyToClipboard("SocialApp Recovery Codes", joinedCodes);
            Toast.makeText(this, "Đã sao chép toàn bộ 8 mã khôi phục!", Toast.LENGTH_SHORT).show();
        }));

        dialog.show();
    }

    private void showApiError(@Nullable AppError error, @NonNull String fallback) {
        if (error == null) {
            Toast.makeText(this, fallback, Toast.LENGTH_SHORT).show();
            return;
        }
        String fieldErr = error.getFirstFieldError("current_password");
        if (fieldErr == null) {
            fieldErr = error.getFirstFieldError("code");
        }
        Toast.makeText(
                this,
                fieldErr != null ? fieldErr : error.getMessage(),
                Toast.LENGTH_LONG
        ).show();
    }

    private void copyToClipboard(@NonNull String label, @NonNull String text) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text));
        }
    }

    private void setLoading(boolean loading) {
        if (binding == null) return;
        binding.twoFactorProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    private interface PasswordCallback {
        void onPasswordEntered(@NonNull String password);
    }
}
