package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

public class MessageResource {
    @SerializedName("id")
    public int id;

    @SerializedName("sender_id")
    public int senderId;

    @SerializedName("receiver_id")
    public int receiverId;

    @SerializedName("content")
    @Nullable
    public String content;

    @SerializedName("image_url")
    @Nullable
    public String imageUrl;

    @SerializedName("created_at")
    @Nullable
    public String createdAt;

    public MessageResource() {
    }

    public MessageResource(int id, int senderId, int receiverId,
                           @Nullable String content, @Nullable String imageUrl,
                           @Nullable String createdAt) {
        this.id = id;
        this.senderId = senderId;
        this.receiverId = receiverId;
        this.content = content;
        this.imageUrl = imageUrl;
        this.createdAt = createdAt;
    }
}
