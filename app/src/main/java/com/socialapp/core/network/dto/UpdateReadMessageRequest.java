package com.socialapp.core.network.dto;

import com.google.gson.annotations.SerializedName;

public class UpdateReadMessageRequest {
    @SerializedName("senderId")
    public final int senderId;

    @SerializedName("lastMessageId")
    public final int lastMessageId;

    public UpdateReadMessageRequest(int senderId, int lastMessageId) {
        this.senderId = senderId;
        this.lastMessageId = lastMessageId;
    }
}
