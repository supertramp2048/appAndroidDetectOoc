package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public class ConversationListResponse {
    @SerializedName("data")
    @Nullable
    public List<ConversationResource> data;

    @SerializedName("meta")
    @Nullable
    public ChatPageMeta meta;
}
