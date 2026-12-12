package com.socialapp.core.security;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Lưu trữ độ lệch thời gian (giây) giữa đồng hồ thiết bị và đồng hồ UTC chuẩn của Server.
 */
public class HmacClockSync {

    private final AtomicLong offsetSeconds = new AtomicLong(0L);

    public long currentUnixSeconds() {
        return (System.currentTimeMillis() / 1000L) + offsetSeconds.get();
    }

    public void updateFromServerTime(long serverEpochSeconds) {
        if (serverEpochSeconds <= 0L) {
            return;
        }
        long deviceSeconds = System.currentTimeMillis() / 1000L;
        offsetSeconds.set(serverEpochSeconds - deviceSeconds);
    }

    public long getOffsetSeconds() {
        return offsetSeconds.get();
    }
}
