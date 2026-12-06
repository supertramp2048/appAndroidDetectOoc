package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

public class UpdateReadResponse {
    @SerializedName("message")
    @Nullable
    public String message;

    @SerializedName("conversation_id")
    @Nullable
    public Integer conversationId;

    @SerializedName("last_read_message_id")
    @Nullable
    public Integer lastReadMessageId;
}
