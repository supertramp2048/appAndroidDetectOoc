package com.socialapp.core.realtime;

import androidx.annotation.Nullable;

public final class TypingEvent {
    public final int senderId;
    @Nullable
    public final String senderName;
    public final boolean typing;

    public TypingEvent(int senderId, @Nullable String senderName, boolean typing) {
        this.senderId = senderId;
        this.senderName = senderName;
        this.typing = typing;
    }
}
