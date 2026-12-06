package com.socialapp.feature.chat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.socialapp.core.network.dto.MessageResource;

public final class ChatPreviewFormatter {

    private ChatPreviewFormatter() {
    }

    @NonNull
    public static String formatLastMessage(@Nullable MessageResource message, int currentUserId) {
        if (message == null) {
            return "Bắt đầu cuộc trò chuyện";
        }
        String text = message.content != null ? message.content.trim() : "";
        String body;
        if (!text.isEmpty()) {
            body = text;
        } else if (message.imageUrl != null && !message.imageUrl.trim().isEmpty()) {
            body = "[Hình ảnh]";
        } else {
            body = "";
        }
        if (body.isEmpty()) {
            return "Bắt đầu cuộc trò chuyện";
        }
        if (currentUserId > 0 && message.senderId == currentUserId) {
            return "Bạn: " + body;
        }
        return body;
    }
}
