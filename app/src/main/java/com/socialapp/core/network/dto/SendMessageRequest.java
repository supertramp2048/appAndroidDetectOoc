package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

public class SendMessageRequest {
    @SerializedName("receiver_id")
    public final int receiverId;

    @SerializedName("content")
    @Nullable
    public final String content;

    @SerializedName("image_url")
    @Nullable
    public final String imageUrl;

    public SendMessageRequest(int receiverId, @Nullable String content, @Nullable String imageUrl) {
        this.receiverId = receiverId;
        this.content = content;
        this.imageUrl = imageUrl;
    }
}
