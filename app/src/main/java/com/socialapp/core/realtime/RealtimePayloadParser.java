package com.socialapp.core.realtime;

import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.socialapp.core.network.dto.MessageResource;

public final class RealtimePayloadParser {

    private RealtimePayloadParser() {
    }

    @Nullable
    public static MessageResource parseMessageSent(@Nullable String json) {
        JsonObject obj = parseObject(json);
        if (obj == null) {
            return null;
        }
        int id = getInt(obj, "MessageId", getInt(obj, "id", 0));
        int senderId = getInt(obj, "SenderId", getInt(obj, "sender_id", 0));
        int receiverId = getInt(obj, "RecieverId",
                getInt(obj, "ReceiverId", getInt(obj, "receiver_id", 0)));
        if (id <= 0 || senderId <= 0 || receiverId <= 0) {
            return null;
        }
        String content = getString(obj, "MessageText", getString(obj, "content", null));
        String imageUrl = getString(obj, "imageUrl", getString(obj, "image_url", null));
        String createdAt = getString(obj, "createAt", getString(obj, "created_at", null));
        return new MessageResource(id, senderId, receiverId, content, imageUrl, createdAt);
    }

    @Nullable
    public static ConversationChangeEvent parseConversationChange(@Nullable String json) {
        JsonObject obj = parseObject(json);
        if (obj == null) {
            return null;
        }
        int conversationId = getInt(obj, "conversationId", getInt(obj, "conversation_id", 0));
        int senderId = getInt(obj, "senderId", getInt(obj, "sender_id", 0));
        if (conversationId <= 0 || senderId <= 0) {
            return null;
        }
        String senderName = getString(obj, "SenderName", getString(obj, "senderName", null));
        String senderAvatar = getString(obj, "SenderAvatar", getString(obj, "senderAvatar", null));
        int receiverId = getInt(obj, "receiverId", getInt(obj, "receiver_id", 0));
        Integer lastMessageId = getNullableInt(obj, "lastMessageId", "last_message_id");
        String lastMessageContent = getString(obj, "lastMessageContent", getString(obj, "last_message_content", null));
        Integer lastReadId = getNullableInt(obj, "lastReadId", "last_read_id");
        return new ConversationChangeEvent(
                conversationId,
                senderId,
                senderName,
                senderAvatar,
                receiverId,
                lastMessageId,
                lastMessageContent,
                lastReadId
        );
    }

    @Nullable
    public static TypingEvent parseTyping(@Nullable String json) {
        JsonObject obj = parseObject(json);
        if (obj == null) {
            return null;
        }
        int senderId = getInt(obj, "sender_id", getInt(obj, "senderId", 0));
        if (senderId <= 0) {
            return null;
        }
        String name = getString(obj, "name", getString(obj, "senderName", null));
        boolean typing = getBoolean(obj, "typing", false);
        return new TypingEvent(senderId, name, typing);
    }

    public static int parsePresenceUserId(@Nullable String userIdStr, @Nullable String userInfoJson) {
        JsonObject obj = parseObject(userInfoJson);
        if (obj != null) {
            int idFromInfo = getInt(obj, "id", 0);
            if (idFromInfo > 0) {
                return idFromInfo;
            }
        }
        if (userIdStr != null && !userIdStr.trim().isEmpty()) {
            try {
                return Integer.parseInt(userIdStr.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return 0;
    }

    @Nullable
    private static JsonObject parseObject(@Nullable String json) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            JsonElement element = JsonParser.parseString(json);
            return element.isJsonObject() ? element.getAsJsonObject() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int getInt(JsonObject obj, String key, int fallback) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) {
            return fallback;
        }
        try {
            return el.getAsInt();
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    @Nullable
    private static Integer getNullableInt(JsonObject obj, String primaryKey, String secondaryKey) {
        JsonElement el = obj.get(primaryKey);
        if (el == null || el.isJsonNull()) {
            el = obj.get(secondaryKey);
        }
        if (el == null || el.isJsonNull()) {
            return null;
        }
        try {
            return el.getAsInt();
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static String getString(JsonObject obj, String key, @Nullable String fallback) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) {
            return fallback;
        }
        try {
            return el.getAsString();
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static boolean getBoolean(JsonObject obj, String key, boolean fallback) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) {
            return fallback;
        }
        try {
            return el.getAsBoolean();
        } catch (Throwable ignored) {
            return fallback;
        }
    }
}
