package com.socialapp.core.network.dto;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

public class ConversationResource {
    @SerializedName("conversation_id")
    public int conversationId;

    @SerializedName("user")
    @Nullable
    public UserResource user;

    @SerializedName("last_message")
    @Nullable
    public MessageResource lastMessage;

    @SerializedName("last_read_message_id")
    @Nullable
    public Integer lastReadMessageId;
}
