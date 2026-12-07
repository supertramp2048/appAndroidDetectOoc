package com.socialapp.core.network.dto;

import androidx.annotation.NonNull;

import com.google.gson.annotations.SerializedName;

public class VerifyTwoFactorRequest {
    @SerializedName("challenge_token")
    @NonNull
    public final String challengeToken;

    @SerializedName("code")
    @NonNull
    public final String code;

    public VerifyTwoFactorRequest(@NonNull String challengeToken, @NonNull String code) {
        this.challengeToken = challengeToken;
        this.code = code;
    }
}
