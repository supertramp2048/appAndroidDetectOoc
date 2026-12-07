package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

public class TwoFactorPasswordRequest {
    @SerializedName("current_password")
    @Nullable
    public final String currentPassword;

    public TwoFactorPasswordRequest(@Nullable String currentPassword) {
        this.currentPassword = currentPassword;
    }
}
