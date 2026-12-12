package com.socialapp.core.network;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.socialapp.core.security.DeviceIdProvider;
import com.socialapp.core.security.InvisibleCaptchaBottomSheet;
import com.socialapp.core.session.SessionManager;

import java.io.IOException;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

public class AuthInterceptor implements Interceptor {

    private final SessionManager sessionManager;
    @Nullable
    private final DeviceIdProvider deviceIdProvider;

    public AuthInterceptor(SessionManager sessionManager) {
        this(sessionManager, null);
    }

    public AuthInterceptor(SessionManager sessionManager, @Nullable DeviceIdProvider deviceIdProvider) {
        this.sessionManager = sessionManager;
        this.deviceIdProvider = deviceIdProvider;
    }

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        Request original = chain.request();
        Request.Builder builder = original.newBuilder()
                .header("Accept", "application/json");

        if (deviceIdProvider != null) {
            builder.header("X-Device-Id", deviceIdProvider.getDeviceId());
            builder.header("X-Device-Name", deviceIdProvider.getDeviceName());
        }

        String captchaToken = InvisibleCaptchaBottomSheet.consumePendingToken();
        if (captchaToken != null && !captchaToken.trim().isEmpty()) {
            builder.header("X-Captcha-Token", captchaToken.trim());
        }

        String token = sessionManager != null ? sessionManager.getAuthToken() : null;
        if (token != null && !token.trim().isEmpty()) {
            builder.header("Authorization", "Bearer " + token);
        }

        Response response = chain.proceed(builder.build());

        if (response.code() == 403 && sessionManager != null) {
            try {
                String peek = response.peekBody(2048).string();
                if (peek.contains("\"DEVICE_BANNED\"")) {
                    sessionManager.handleGlobalUnauthorized();
                }
            } catch (Exception ignored) {
            }
        }

        return response;
    }
}
