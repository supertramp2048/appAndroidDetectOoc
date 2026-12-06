package com.socialapp.core.realtime;

import androidx.annotation.NonNull;

import com.pusher.client.AuthorizationFailureException;
import com.pusher.client.Authorizer;
import com.socialapp.core.session.SessionManager;

import java.io.IOException;

import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Authorizer gửi Sanctum Bearer token tới /broadcasting/auth của Laravel Backend.
 */
public final class SanctumHttpAuthorizer implements Authorizer {

    private final String authEndpoint;
    private final SessionManager sessionManager;
    private final OkHttpClient okHttpClient;

    public SanctumHttpAuthorizer(
            @NonNull String baseUrl,
            @NonNull SessionManager sessionManager,
            @NonNull OkHttpClient okHttpClient
    ) {
        String normalized = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.authEndpoint = normalized + "/broadcasting/auth";
        this.sessionManager = sessionManager;
        this.okHttpClient = okHttpClient;
    }

    @Override
    public String authorize(String channelName, String socketId) throws AuthorizationFailureException {
        String token = sessionManager.getAuthToken();
        if (token == null || token.trim().isEmpty()) {
            throw new AuthorizationFailureException("Missing auth token for channel " + channelName);
        }

        RequestBody body = new FormBody.Builder()
                .add("channel_name", channelName)
                .add("socket_id", socketId)
                .build();

        Request request = new Request.Builder()
                .url(authEndpoint)
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + token)
                .post(body)
                .build();

        try (Response response = okHttpClient.newCall(request).execute()) {
            ResponseBody responseBody = response.body();
            if (!response.isSuccessful() || responseBody == null) {
                throw new AuthorizationFailureException("Broadcast auth HTTP " + response.code());
            }
            return responseBody.string();
        } catch (IOException e) {
            throw new AuthorizationFailureException("Broadcast auth failed: " + e.getMessage());
        }
    }
}
