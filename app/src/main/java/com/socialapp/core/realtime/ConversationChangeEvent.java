package com.socialapp.core.realtime;

import androidx.annotation.Nullable;

public final class ConversationChangeEvent {
    public final int conversationId;
    public final int senderId;
    @Nullable
    public final String senderName;
    @Nullable
    public final String senderAvatar;
    public final int receiverId;
    @Nullable
    public final Integer lastMessageId;
    @Nullable
    public final String lastMessageContent;
    @Nullable
    public final Integer lastReadId;

    public ConversationChangeEvent(
            int conversationId,
            int senderId,
            @Nullable String senderName,
            @Nullable String senderAvatar,
            int receiverId,
            @Nullable Integer lastMessageId,
            @Nullable String lastMessageContent,
            @Nullable Integer lastReadId
    ) {
        this.conversationId = conversationId;
        this.senderId = senderId;
        this.senderName = senderName;
        this.senderAvatar = senderAvatar;
        this.receiverId = receiverId;
        this.lastMessageId = lastMessageId;
        this.lastMessageContent = lastMessageContent;
        this.lastReadId = lastReadId;
    }
}
