package com.socialapp.feature.auth;

import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.InputFilter;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.socialapp.MyApplication;
import com.socialapp.core.network.AppError;
import com.socialapp.databinding.FragmentVerifyTwoFactorBinding;

import java.util.Locale;

public class VerifyTwoFactorFragment extends Fragment {

    private static final String ARG_EMAIL = "ARG_EMAIL";
    private static final String ARG_CHALLENGE_TOKEN = "ARG_CHALLENGE_TOKEN";
    private static final String ARG_EXPIRES_IN = "ARG_EXPIRES_IN";

    private FragmentVerifyTwoFactorBinding binding;
    private AuthViewModel viewModel;
    private CountDownTimer challengeTimer;

    private String email = "";
    private String challengeToken = "";
    private int expiresInSeconds = 300;
    private boolean recoveryMode = false;
    private boolean challengeLockedOrExpired = false;

    public static VerifyTwoFactorFragment newInstance(
            @Nullable String email,
            @NonNull String challengeToken,
            int expiresInSeconds
    ) {
        VerifyTwoFactorFragment fragment = new VerifyTwoFactorFragment();
        Bundle args = new Bundle();
        args.putString(ARG_EMAIL, email != null ? email : "");
        args.putString(ARG_CHALLENGE_TOKEN, challengeToken);
        args.putInt(ARG_EXPIRES_IN, expiresInSeconds > 0 ? expiresInSeconds : 300);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentVerifyTwoFactorBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        AuthRepository repository = new AuthRepository(
                MyApplication.getAppContainer(requireContext()).getSocialAppApiService(),
                MyApplication.getAppContainer(requireContext()).getSessionManager()
        );
        viewModel = new AuthViewModel(repository);

        if (getArguments() != null) {
            email = getArguments().getString(ARG_EMAIL, "");
            challengeToken = getArguments().getString(ARG_CHALLENGE_TOKEN, "");
            expiresInSeconds = getArguments().getInt(ARG_EXPIRES_IN, 300);
        }

        binding.verify2faEmailText.setText(
                email.isEmpty()
                        ? "Nhập mã xác thực 6 chữ số từ ứng dụng Authenticator để hoàn tất đăng nhập."
                        : "Tài khoản: " + email + "\nNhập mã từ ứng dụng Authenticator để tiếp tục."
        );

        applyInputMode();
        startCountdownTimer();

        binding.btnToggleRecoveryMode.setOnClickListener(v -> {
            recoveryMode = !recoveryMode;
            applyInputMode();
        });

        binding.btnVerify2faSubmit.setOnClickListener(v -> submitVerification());

        binding.btnVerify2faBack.setOnClickListener(v -> {
            if (getActivity() instanceof AuthActivity) {
                ((AuthActivity) getActivity()).openFragment(new LoginFragment());
            }
        });
    }

    private void applyInputMode() {
        binding.layoutVerify2faCode.setError(null);
        binding.verify2faErrorText.setVisibility(View.GONE);
        binding.inputVerify2faCode.setText("");

        if (recoveryMode) {
            binding.layoutVerify2faCode.setHint("Mã khôi phục (XXXX-XXXX-XXXX)");
            binding.inputVerify2faCode.setInputType(
                    InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                            | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            );
            binding.inputVerify2faCode.setLetterSpacing(0.08f);
            binding.inputVerify2faCode.setFilters(new InputFilter[]{
                    new InputFilter.AllCaps(),
                    new InputFilter.LengthFilter(14)
            });
            binding.btnToggleRecoveryMode.setText("Quay lại nhập mã OTP 6 số");
        } else {
            binding.layoutVerify2faCode.setHint("Mã OTP 6 số từ ứng dụng Authenticator");
            binding.inputVerify2faCode.setInputType(InputType.TYPE_CLASS_NUMBER);
            binding.inputVerify2faCode.setLetterSpacing(0.18f);
            binding.inputVerify2faCode.setFilters(new InputFilter[]{
                    new InputFilter.LengthFilter(6)
            });
            binding.btnToggleRecoveryMode.setText("Mất điện thoại? Dùng mã khôi phục");
        }
    }

    private void startCountdownTimer() {
        if (challengeTimer != null) {
            challengeTimer.cancel();
        }
        challengeTimer = new CountDownTimer(expiresInSeconds * 1000L, 1000L) {
            @Override
            public void onTick(long millisUntilFinished) {
                if (binding == null) return;
                long totalSeconds = millisUntilFinished / 1000L;
                long mins = totalSeconds / 60L;
                long secs = totalSeconds % 60L;
                binding.verify2faCountdownText.setText(
                        String.format(Locale.US, "Mã phiên còn hiệu lực: %02d:%02d", mins, secs)
                );
            }

            @Override
            public void onFinish() {
                if (binding == null) return;
                challengeLockedOrExpired = true;
                binding.verify2faCountdownText.setText("Phiên xác thực đã hết hạn");
                binding.btnVerify2faSubmit.setEnabled(false);
                binding.verify2faErrorText.setText("Phiên xác thực 2 bước đã hết hạn. Vui lòng quay lại đăng nhập.");
                binding.verify2faErrorText.setVisibility(View.VISIBLE);
            }
        }.start();
    }

    private void submitVerification() {
        if (challengeLockedOrExpired) {
            return;
        }
        binding.layoutVerify2faCode.setError(null);
        binding.verify2faErrorText.setVisibility(View.GONE);

        String code = binding.inputVerify2faCode.getText() != null
                ? binding.inputVerify2faCode.getText().toString().trim()
                : "";

        if (recoveryMode) {
            String normalized = code.replace("-", "").replace(" ", "");
            if (normalized.length() != 12) {
                binding.layoutVerify2faCode.setError("Vui lòng nhập đủ 12 ký tự mã khôi phục.");
                return;
            }
        } else {
            if (!code.matches("^\\d{6}$")) {
                binding.layoutVerify2faCode.setError("Vui lòng nhập đủ 6 chữ số OTP.");
                return;
            }
        }

        binding.btnVerify2faSubmit.setEnabled(false);

        viewModel.verifyTwoFactorLogin(email, challengeToken, code)
                .observe(getViewLifecycleOwner(), result -> {
                    if (result == null || binding == null) return;

                    if (result.isLoading()) {
                        binding.btnVerify2faSubmit.setEnabled(false);
                    } else if (result.isSuccess()) {
                        binding.btnVerify2faSubmit.setEnabled(true);
                        LoginOutcome outcome = result.data;
                        if (outcome != null && outcome.usedRecoveryCode
                                && outcome.recoveryCodesRemaining != null
                                && outcome.recoveryCodesRemaining <= 2) {
                            Toast.makeText(
                                    requireContext(),
                                    "Đăng nhập thành công! Chỉ còn " + outcome.recoveryCodesRemaining + " mã khôi phục — hãy tạo lại trong Cài đặt.",
                                    Toast.LENGTH_LONG
                            ).show();
                        } else {
                            Toast.makeText(requireContext(), "Xác thực 2 bước thành công!", Toast.LENGTH_SHORT).show();
                        }
                        if (getActivity() != null) {
                            getActivity().finish();
                        }
                    } else if (result.isError()) {
                        handleError(result.error);
                    }
                });
    }

    private void handleError(@Nullable AppError error) {
        if (binding == null) return;
        if (error == null) {
            binding.btnVerify2faSubmit.setEnabled(true);
            return;
        }

        if (error.getType() == AppError.ErrorType.TOO_MANY_REQUESTS) {
            challengeLockedOrExpired = true;
            binding.btnVerify2faSubmit.setEnabled(false);
            binding.verify2faErrorText.setText(error.getMessage());
            binding.verify2faErrorText.setVisibility(View.VISIBLE);
            return;
        }

        binding.btnVerify2faSubmit.setEnabled(!challengeLockedOrExpired);

        if (error.getType() == AppError.ErrorType.VALIDATION_ERROR) {
            String codeErr = error.getFirstFieldError("code");
            String tokenErr = error.getFirstFieldError("challenge_token");
            String emailErr = error.getFirstFieldError("email");

            if (codeErr != null) {
                binding.layoutVerify2faCode.setError(codeErr);
                return;
            }
            if (tokenErr != null) {
                challengeLockedOrExpired = true;
                binding.btnVerify2faSubmit.setEnabled(false);
                binding.verify2faErrorText.setText(tokenErr);
                binding.verify2faErrorText.setVisibility(View.VISIBLE);
                return;
            }
            if (emailErr != null) {
                binding.verify2faErrorText.setText(emailErr);
                binding.verify2faErrorText.setVisibility(View.VISIBLE);
                return;
            }
        }

        binding.verify2faErrorText.setText(error.getMessage());
        binding.verify2faErrorText.setVisibility(View.VISIBLE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (challengeTimer != null) {
            challengeTimer.cancel();
            challengeTimer = null;
        }
        binding = null;
    }
}
