package com.socialapp.core.realtime;

import androidx.annotation.NonNull;

import com.socialapp.core.network.dto.MessageResource;

import java.util.Set;

public interface RealtimeEventListener {

    default void onMessageReceived(@NonNull MessageResource message) {
    }

    default void onConversationChanged(@NonNull ConversationChangeEvent event) {
    }

    default void onTypingChanged(@NonNull TypingEvent event) {
    }

    default void onOnlineUsersUpdated(@NonNull Set<Integer> onlineUserIds) {
    }
}
