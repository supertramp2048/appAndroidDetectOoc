package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

public class TwoFactorStatusResponse {
    @SerializedName("enabled")
    public boolean enabled;

    @SerializedName("confirmed_at")
    @Nullable
    public String confirmedAt;

    @SerializedName("recovery_codes_remaining")
    public int recoveryCodesRemaining;
}
