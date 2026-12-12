package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

public class AuthResponse {
    @SerializedName("token")
    @Nullable
    public String token;

    @SerializedName("signing_key")
    @Nullable
    public String signingKey;

    @SerializedName("access_token")
    @Nullable
    public String accessToken;

    @SerializedName("refresh_token")
    @Nullable
    public String refreshToken;

    @SerializedName("token_type")
    @Nullable
    public String tokenType;

    @SerializedName("user")
    @Nullable
    public UserResource user;

    @Nullable
    public String getEffectiveAccessToken() {
        if (accessToken != null && !accessToken.trim().isEmpty()) {
            return accessToken;
        }
        return token;
    }

    @SerializedName("two_factor_required")
    public boolean twoFactorRequired;

    @SerializedName("challenge_token")
    @Nullable
    public String challengeToken;

    @SerializedName("expires_in")
    @Nullable
    public Integer expiresIn;

    @SerializedName("used_recovery_code")
    @Nullable
    public Boolean usedRecoveryCode;

    @SerializedName("recovery_codes_remaining")
    @Nullable
    public Integer recoveryCodesRemaining;

    @SerializedName("message")
    @Nullable
    public String message;
}
