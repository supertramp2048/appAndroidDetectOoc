package com.socialapp.feature.auth;

import android.content.Context;
import android.content.ContextWrapper;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LifecycleOwner;

import com.socialapp.MyApplication;
import com.socialapp.R;
import com.socialapp.core.session.SessionManager;

public class EmailVerificationBannerView extends LinearLayout {

    private Button btnResendEmail;
    private Button btnCheckVerification;

    private SessionManager sessionManager;
    private AuthViewModel viewModel;

    public EmailVerificationBannerView(@NonNull Context context) {
        super(context);
        init(context);
    }

    public EmailVerificationBannerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public EmailVerificationBannerView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(@NonNull Context context) {
        LayoutInflater.from(context).inflate(R.layout.view_email_verification_banner, this, true);
        btnResendEmail = findViewById(R.id.btn_resend_email);
        btnCheckVerification = findViewById(R.id.btn_check_verification);
        setVisibility(GONE);

        if (!isInEditMode()) {
            sessionManager = MyApplication.getAppContainer(context).getSessionManager();
            AuthRepository repository = new AuthRepository(
                    MyApplication.getAppContainer(context).getSocialAppApiService(),
                    sessionManager
            );
            viewModel = new AuthViewModel(repository);

            btnResendEmail.setOnClickListener(v -> resendEmail());
            btnCheckVerification.setOnClickListener(v -> checkVerification());
        }
    }

    public void setupObserver(@NonNull LifecycleOwner lifecycleOwner) {
        if (sessionManager == null) {
            setVisibility(GONE);
            return;
        }
        sessionManager.getSessionLiveData().observe(lifecycleOwner, state -> {
            if (state != null && state.isLoggedIn && state.user != null && !state.user.isEmailVerified()) {
                setVisibility(VISIBLE);
            } else {
                setVisibility(GONE);
            }
        });
    }

    @Nullable
    private LifecycleOwner findLifecycleOwner(@Nullable Context context) {
        if (context instanceof LifecycleOwner) {
            return (LifecycleOwner) context;
        } else if (context instanceof ContextWrapper) {
            return findLifecycleOwner(((ContextWrapper) context).getBaseContext());
        }
        return null;
    }

    private void resendEmail() {
        if (viewModel == null) return;
        LifecycleOwner owner = findLifecycleOwner(getContext());
        if (owner == null) return;

        viewModel.sendEmailVerification().observe(owner, result -> {
            if (result != null && result.isSuccess()) {
                Toast.makeText(getContext(), result.data != null ? result.data : "Đã gửi mã OTP!", Toast.LENGTH_SHORT).show();
                showOtpInputDialog(owner);
            } else if (result != null && result.isError()) {
                Toast.makeText(getContext(), result.error != null ? result.error.getMessage() : "Gửi OTP thất bại", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showOtpInputDialog(@NonNull LifecycleOwner owner) {
        android.widget.EditText otpInput = new android.widget.EditText(getContext());
        otpInput.setHint("Nhập mã OTP 6 chữ số");
        otpInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        otpInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout container = new android.widget.FrameLayout(getContext());
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(otpInput);

        new androidx.appcompat.app.AlertDialog.Builder(getContext())
                .setTitle("Xác thực Email bằng OTP")
                .setMessage("Nhập mã OTP 6 chữ số đã gửi về email (hiệu lực 4 phút):")
                .setView(container)
                .setPositiveButton("Xác nhận", (d, w) -> {
                    String otp = otpInput.getText() != null ? otpInput.getText().toString().trim() : "";
                    if (otp.length() != 6) {
                        Toast.makeText(getContext(), "Vui lòng nhập đủ 6 chữ số OTP.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    viewModel.verifyEmailOtp(otp).observe(owner, verifyResult -> {
                        if (verifyResult != null && verifyResult.isSuccess()) {
                            Toast.makeText(getContext(), "Xác thực email thành công!", Toast.LENGTH_SHORT).show();
                            setVisibility(GONE);
                        } else if (verifyResult != null && verifyResult.isError()) {
                            Toast.makeText(getContext(),
                                    verifyResult.error != null ? verifyResult.error.getMessage() : "Mã OTP không hợp lệ hoặc đã hết hạn.",
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void checkVerification() {
        if (viewModel == null) return;
        LifecycleOwner owner = findLifecycleOwner(getContext());
        if (owner == null) return;

        viewModel.refreshUser().observe(owner, result -> {
            if (result != null && result.isSuccess() && result.data != null) {
                if (result.data.isEmailVerified()) {
                    Toast.makeText(getContext(), "Email của bạn đã được xác thực!", Toast.LENGTH_SHORT).show();
                    setVisibility(GONE);
                } else {
                    Toast.makeText(getContext(), "Email chưa được xác thực. Vui lòng kiểm tra lại hòm thư.", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }
}
