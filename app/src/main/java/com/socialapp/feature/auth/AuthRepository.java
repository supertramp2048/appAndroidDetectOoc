package com.socialapp.feature.auth;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.socialapp.core.network.ApiErrorParser;
import com.socialapp.core.network.ApiResult;
import com.socialapp.core.network.AppError;
import com.socialapp.core.network.SocialAppApiService;
import com.socialapp.core.network.dto.AuthResponse;
import com.socialapp.core.network.dto.LoginRequest;
import com.socialapp.core.network.dto.RegisterRequest;
import com.socialapp.core.network.dto.UserResource;
import com.socialapp.core.network.dto.VerifyTwoFactorRequest;
import com.socialapp.core.session.SessionManager;

import java.util.HashMap;
import java.util.Map;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class AuthRepository {

    private final SocialAppApiService apiService;
    private final SessionManager sessionManager;

    public AuthRepository(@NonNull SocialAppApiService apiService, @NonNull SessionManager sessionManager) {
        this.apiService = apiService;
        this.sessionManager = sessionManager;
    }

    public LiveData<ApiResult<LoginOutcome>> login(@NonNull String email, @NonNull String password, @Nullable Boolean remember) {
        MutableLiveData<ApiResult<LoginOutcome>> resultLiveData = new MutableLiveData<>(ApiResult.loading());

        apiService.login(new LoginRequest(email, password, remember)).enqueue(new Callback<AuthResponse>() {
            @Override
            public void onResponse(@NonNull Call<AuthResponse> call, @NonNull Response<AuthResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    AuthResponse authResponse = response.body();
                    if (authResponse.twoFactorRequired
                            && authResponse.challengeToken != null
                            && !authResponse.challengeToken.trim().isEmpty()) {
                        int expiresIn = authResponse.expiresIn != null && authResponse.expiresIn > 0
                                ? authResponse.expiresIn
                                : 300;
                        resultLiveData.setValue(ApiResult.success(
                                LoginOutcome.challengeRequired(email, authResponse.challengeToken, expiresIn, authResponse.message)
                        ));
                        return;
                    }

                    completeAuthenticatedLogin(authResponse, email, resultLiveData);
                } else {
                    resultLiveData.setValue(ApiResult.error(ApiErrorParser.parse(response)));
                }
            }

            @Override
            public void onFailure(@NonNull Call<AuthResponse> call, @NonNull Throwable t) {
                resultLiveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
            }
        });

        return resultLiveData;
    }

    public LiveData<ApiResult<LoginOutcome>> verifyTwoFactorLogin(
            @NonNull String email,
            @NonNull String challengeToken,
            @NonNull String code
    ) {
        MutableLiveData<ApiResult<LoginOutcome>> resultLiveData = new MutableLiveData<>(ApiResult.loading());

        apiService.verifyTwoFactorLogin(new VerifyTwoFactorRequest(challengeToken, code))
                .enqueue(new Callback<AuthResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<AuthResponse> call, @NonNull Response<AuthResponse> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            completeAuthenticatedLogin(response.body(), email, resultLiveData);
                        } else {
                            resultLiveData.setValue(ApiResult.error(ApiErrorParser.parse(response)));
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<AuthResponse> call, @NonNull Throwable t) {
                        resultLiveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
                    }
                });

        return resultLiveData;
    }

    private void completeAuthenticatedLogin(
            @Nullable AuthResponse authResponse,
            @NonNull String email,
            @NonNull MutableLiveData<ApiResult<LoginOutcome>> resultLiveData
    ) {
        String accessToken = authResponse != null ? authResponse.getEffectiveAccessToken() : null;
        if (accessToken == null || accessToken.trim().isEmpty()) {
            resultLiveData.setValue(ApiResult.error(AppError.unknown(200, "Phản hồi đăng nhập không hợp lệ.")));
            return;
        }

        UserResource user = authResponse.user != null ? authResponse.user : new UserResource();
        if (user.email == null || user.email.trim().isEmpty()) {
            user.email = email;
        }

        boolean usedRecoveryCode = Boolean.TRUE.equals(authResponse.usedRecoveryCode);
        Integer recoveryRemaining = authResponse.recoveryCodesRemaining;

        sessionManager.saveSession(accessToken, authResponse.refreshToken, user, authResponse.signingKey);

        // Fetch full user details from /api/user in background
        apiService.getCurrentUser().enqueue(new Callback<UserResource>() {
            @Override
            public void onResponse(@NonNull Call<UserResource> callUser, @NonNull Response<UserResource> responseUser) {
                if (responseUser.isSuccessful() && responseUser.body() != null) {
                    UserResource fullUser = responseUser.body();
                    if (fullUser.email == null || fullUser.email.trim().isEmpty()) {
                        fullUser.email = email;
                    }
                    sessionManager.updateUser(fullUser);
                    resultLiveData.setValue(ApiResult.success(
                            LoginOutcome.authenticated(fullUser, usedRecoveryCode, recoveryRemaining)
                    ));
                } else {
                    resultLiveData.setValue(ApiResult.success(
                            LoginOutcome.authenticated(user, usedRecoveryCode, recoveryRemaining)
                    ));
                }
            }

            @Override
            public void onFailure(@NonNull Call<UserResource> callUser, @NonNull Throwable t) {
                resultLiveData.setValue(ApiResult.success(
                        LoginOutcome.authenticated(user, usedRecoveryCode, recoveryRemaining)
                ));
            }
        });
    }

    public LiveData<ApiResult<UserResource>> register(@NonNull String name, @NonNull String email,
                                                      @NonNull String password, @NonNull String passwordConfirmation) {
        MutableLiveData<ApiResult<UserResource>> resultLiveData = new MutableLiveData<>(ApiResult.loading());

        apiService.register(new RegisterRequest(name, email, password, passwordConfirmation))
                .enqueue(new Callback<AuthResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<AuthResponse> call, @NonNull Response<AuthResponse> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            AuthResponse authResponse = response.body();
                            String accessToken = authResponse.getEffectiveAccessToken();
                            if (accessToken == null || accessToken.trim().isEmpty()) {
                                resultLiveData.setValue(ApiResult.error(AppError.unknown(200, "Phản hồi đăng ký không hợp lệ.")));
                                return;
                            }
                            UserResource user = authResponse.user != null ? authResponse.user : new UserResource();
                            if (user.email == null || user.email.trim().isEmpty()) {
                                user.email = email;
                            }

                            sessionManager.saveSession(accessToken, authResponse.refreshToken, user, authResponse.signingKey);
                            resultLiveData.setValue(ApiResult.success(user));
                        } else {
                            resultLiveData.setValue(ApiResult.error(ApiErrorParser.parse(response)));
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<AuthResponse> call, @NonNull Throwable t) {
                        resultLiveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
                    }
                });

        return resultLiveData;
    }

    public LiveData<ApiResult<String>> forgotPassword(@NonNull String email) {
        MutableLiveData<ApiResult<String>> resultLiveData = new MutableLiveData<>(ApiResult.loading());

        Map<String, String> body = new HashMap<>();
        body.put("email", email);

        apiService.forgotPassword(body).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    resultLiveData.setValue(ApiResult.success("Nếu địa chỉ email tồn tại và hợp lệ, chúng tôi đã gửi hướng dẫn đặt lại mật khẩu."));
                } else {
                    resultLiveData.setValue(ApiResult.error(ApiErrorParser.parse(response)));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                resultLiveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
            }
        });

        return resultLiveData;
    }

    public LiveData<ApiResult<String>> resetPassword(@NonNull String token, @NonNull String email,
                                                     @NonNull String password, @NonNull String passwordConfirmation) {
        MutableLiveData<ApiResult<String>> resultLiveData = new MutableLiveData<>(ApiResult.loading());

        Map<String, String> body = new HashMap<>();
        body.put("token", token);
        body.put("email", email);
        body.put("password", password);
        body.put("password_confirmation", passwordConfirmation);

        apiService.resetPassword(body).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    resultLiveData.setValue(ApiResult.success("Đặt lại mật khẩu thành công. Bạn có thể đăng nhập ngay."));
                } else {
                    resultLiveData.setValue(ApiResult.error(ApiErrorParser.parse(response)));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                resultLiveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
            }
        });

        return resultLiveData;
    }

    public LiveData<ApiResult<String>> sendEmailVerification() {
        MutableLiveData<ApiResult<String>> resultLiveData = new MutableLiveData<>(ApiResult.loading());

        apiService.sendEmailOtp().enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    resultLiveData.setValue(ApiResult.success("Đã gửi mã OTP (hiệu lực 4 phút) đến email của bạn."));
                } else {
                    resultLiveData.setValue(ApiResult.error(ApiErrorParser.parse(response)));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                resultLiveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
            }
        });

        return resultLiveData;
    }

    public LiveData<ApiResult<UserResource>> verifyEmailOtp(@NonNull String otp) {
        MutableLiveData<ApiResult<UserResource>> resultLiveData = new MutableLiveData<>(ApiResult.loading());

        Map<String, String> body = new HashMap<>();
        body.put("otp", otp.trim());

        apiService.verifyEmailOtp(body).enqueue(new Callback<AuthResponse>() {
            @Override
            public void onResponse(@NonNull Call<AuthResponse> call, @NonNull Response<AuthResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    UserResource user = response.body().user;
                    if (user != null) {
                        sessionManager.updateUser(user);
                        resultLiveData.setValue(ApiResult.success(user));
                    } else {
                        apiService.getCurrentUser().enqueue(new Callback<UserResource>() {
                            @Override
                            public void onResponse(@NonNull Call<UserResource> c, @NonNull Response<UserResource> r) {
                                if (r.isSuccessful() && r.body() != null) {
                                    sessionManager.updateUser(r.body());
                                    resultLiveData.setValue(ApiResult.success(r.body()));
                                } else {
                                    resultLiveData.setValue(ApiResult.error(ApiErrorParser.parse(r)));
                                }
                            }

                            @Override
                            public void onFailure(@NonNull Call<UserResource> c, @NonNull Throwable t) {
                                resultLiveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
                            }
                        });
                    }
                } else {
                    resultLiveData.setValue(ApiResult.error(ApiErrorParser.parse(response)));
                }
            }

            @Override
            public void onFailure(@NonNull Call<AuthResponse> call, @NonNull Throwable t) {
                resultLiveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
            }
        });

        return resultLiveData;
    }

    public LiveData<ApiResult<UserResource>> refreshUser() {
        MutableLiveData<ApiResult<UserResource>> resultLiveData = new MutableLiveData<>(ApiResult.loading());

        apiService.getCurrentUser().enqueue(new Callback<UserResource>() {
            @Override
            public void onResponse(@NonNull Call<UserResource> call, @NonNull Response<UserResource> response) {
                if (response.isSuccessful() && response.body() != null) {
                    UserResource user = response.body();
                    sessionManager.updateUser(user);
                    resultLiveData.setValue(ApiResult.success(user));
                } else {
                    resultLiveData.setValue(ApiResult.error(ApiErrorParser.parse(response)));
                }
            }

            @Override
            public void onFailure(@NonNull Call<UserResource> call, @NonNull Throwable t) {
                resultLiveData.setValue(ApiResult.error(ApiErrorParser.parseThrowable(t)));
            }
        });

        return resultLiveData;
    }
}
