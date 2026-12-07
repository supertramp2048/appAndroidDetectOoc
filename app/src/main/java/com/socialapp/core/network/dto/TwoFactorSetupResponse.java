package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

public class TwoFactorSetupResponse {
    @SerializedName("secret")
    @Nullable
    public String secret;

    @SerializedName("otpauth_uri")
    @Nullable
    public String otpauthUri;

    @SerializedName("message")
    @Nullable
    public String message;
}
