package com.socialapp.core.network.dto;

import com.google.gson.annotations.SerializedName;

public class TypingRequest {
    @SerializedName("receiver_id")
    public final int receiverId;

    @SerializedName("typing")
    public final boolean typing;

    public TypingRequest(int receiverId, boolean typing) {
        this.receiverId = receiverId;
        this.typing = typing;
    }
}
