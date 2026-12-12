package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

import java.util.List;
import java.util.Map;

public class ErrorResponse {
    @SerializedName("code")
    @Nullable
    public String code;

    @SerializedName("message")
    @Nullable
    public String message;

    @SerializedName("error")
    @Nullable
    public String error;

    @SerializedName("errors")
    @Nullable
    public Map<String, List<String>> errors;

    @SerializedName("retry_after")
    @Nullable
    public Integer retryAfter;

    @SerializedName("banned_until")
    @Nullable
    public String bannedUntil;

    @SerializedName("provider")
    @Nullable
    public String provider;

    @SerializedName("site_key")
    @Nullable
    public String siteKey;
}
