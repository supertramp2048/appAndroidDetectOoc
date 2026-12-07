package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public class TwoFactorConfirmResponse {
    @SerializedName("enabled")
    public boolean enabled;

    @SerializedName("recovery_codes")
    @Nullable
    public List<String> recoveryCodes;

    @SerializedName("message")
    @Nullable
    public String message;
}
