package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

public class TwoFactorDisableResponse {
    @SerializedName("enabled")
    public boolean enabled;

    @SerializedName("message")
    @Nullable
    public String message;
}
