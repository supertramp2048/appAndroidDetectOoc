package com.socialapp.core.network.dto;

import androidx.annotation.NonNull;

import com.google.gson.annotations.SerializedName;

public class TwoFactorCodeRequest {
    @SerializedName("code")
    @NonNull
    public final String code;

    public TwoFactorCodeRequest(@NonNull String code) {
        this.code = code;
    }
}
