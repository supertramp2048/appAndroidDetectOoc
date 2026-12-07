package com.socialapp.core.network.dto;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

public class TwoFactorDisableRequest {
    @SerializedName("current_password")
    @Nullable
    public final String currentPassword;

    @SerializedName("code")
    @NonNull
    public final String code;

    public TwoFactorDisableRequest(@Nullable String currentPassword, @NonNull String code) {
        this.currentPassword = currentPassword;
        this.code = code;
    }
}
