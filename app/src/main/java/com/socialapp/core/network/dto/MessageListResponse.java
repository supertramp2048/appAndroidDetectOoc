package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public class MessageListResponse {
    @SerializedName("data")
    @Nullable
    public List<MessageResource> data;

    @SerializedName("meta")
    @Nullable
    public ChatPageMeta meta;
}
