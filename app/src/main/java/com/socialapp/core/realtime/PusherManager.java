package com.socialapp.core.realtime;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.Observer;

import com.pusher.client.Pusher;
import com.pusher.client.PusherOptions;
import com.pusher.client.channel.PresenceChannelEventListener;
import com.pusher.client.channel.PrivateChannelEventListener;
import com.pusher.client.channel.PusherEvent;
import com.pusher.client.channel.User;
import com.pusher.client.connection.ConnectionEventListener;
import com.pusher.client.connection.ConnectionState;
import com.pusher.client.connection.ConnectionStateChange;
import com.socialapp.core.network.dto.MessageResource;
import com.socialapp.core.session.SessionManager;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

import okhttp3.OkHttpClient;

/**
 * Quản lý kết nối Pusher cho 3 kênh của Backend:
 * 1) private-App.Models.User.{userId} (MessageSent, typing)
 * 2) private-conversation.change.{userId} (ConversationChange)
 * 3) presence-online (trạng thái online realtime)
 */
public final class PusherManager {

    private static final String TAG = "PusherManager";
    private static final long BACKGROUND_DISCONNECT_DELAY_MS = 30_000L;

    private final String appKey;
    private final String cluster;
    private final String baseUrl;
    private final SessionManager sessionManager;
    private final OkHttpClient okHttpClient;

    private final CopyOnWriteArraySet<RealtimeEventListener> listeners = new CopyOnWriteArraySet<>();
    private final Set<Integer> onlineUserIds = Collections.synchronizedSet(new HashSet<>());
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable delayedDisconnectRunnable = this::disconnectInternal;

    @Nullable
    private Pusher pusher;
    private int subscribedUserId = -1;
    private boolean appInForeground = false;

    private final Observer<SessionManager.SessionState> sessionObserver = state -> {
        if (state != null && state.isLoggedIn && state.user != null && state.user.id > 0) {
            if (appInForeground) {
                connectForUser(state.user.id);
            }
        } else {
            disconnectInternal();
        }
    };

    public PusherManager(
            @Nullable String appKey,
            @Nullable String cluster,
            @NonNull String baseUrl,
            @NonNull SessionManager sessionManager,
            @NonNull OkHttpClient okHttpClient
    ) {
        this.appKey = appKey != null ? appKey.trim() : "";
        this.cluster = (cluster != null && !cluster.trim().isEmpty()) ? cluster.trim() : "ap1";
        this.baseUrl = baseUrl;
        this.sessionManager = sessionManager;
        this.okHttpClient = okHttpClient;

        mainHandler.post(() -> this.sessionManager.getSessionLiveData().observeForever(sessionObserver));
    }

    public boolean isConfigured() {
        return !appKey.isEmpty();
    }

    public void addListener(@NonNull RealtimeEventListener listener) {
        listeners.add(listener);
        synchronized (onlineUserIds) {
            if (!onlineUserIds.isEmpty()) {
                listener.onOnlineUsersUpdated(new HashSet<>(onlineUserIds));
            }
        }
    }

    public void removeListener(@NonNull RealtimeEventListener listener) {
        listeners.remove(listener);
    }

    public synchronized void onAppForeground() {
        appInForeground = true;
        mainHandler.removeCallbacks(delayedDisconnectRunnable);
        SessionManager.SessionState state = sessionManager.getSessionLiveData().getValue();
        if (state != null && state.isLoggedIn && state.user != null && state.user.id > 0) {
            connectForUser(state.user.id);
        }
    }

    public synchronized void onAppBackground() {
        appInForeground = false;
        mainHandler.removeCallbacks(delayedDisconnectRunnable);
        mainHandler.postDelayed(delayedDisconnectRunnable, BACKGROUND_DISCONNECT_DELAY_MS);
    }

    private synchronized void connectForUser(int userId) {
        if (!isConfigured() || userId <= 0) {
            return;
        }
        if (pusher != null && subscribedUserId == userId) {
            if (pusher.getConnection().getState() == ConnectionState.DISCONNECTED
                    || pusher.getConnection().getState() == ConnectionState.DISCONNECTING) {
                pusher.connect();
            }
            return;
        }

        disconnectInternal();

        PusherOptions options = new PusherOptions()
                .setCluster(cluster)
                .setUseTLS(true)
                .setAuthorizer(new SanctumHttpAuthorizer(baseUrl, sessionManager, okHttpClient));

        pusher = new Pusher(appKey, options);
        subscribedUserId = userId;

        pusher.connect(new ConnectionEventListener() {
            @Override
            public void onConnectionStateChange(ConnectionStateChange change) {
                Log.d(TAG, "Pusher state: " + change.getPreviousState() + " -> " + change.getCurrentState());
            }

            @Override
            public void onError(String message, String code, Exception e) {
                Log.w(TAG, "Pusher connection error [" + code + "]: " + message, e);
            }
        }, ConnectionState.ALL);

        subscribeUserChannel(pusher, userId);
        subscribeConversationChannel(pusher, userId);
        subscribePresenceChannel(pusher);
    }

    private void subscribeUserChannel(@NonNull Pusher client, int userId) {
        String channelName = "private-App.Models.User." + userId;
        client.subscribePrivate(channelName, new PrivateChannelEventListener() {
            @Override
            public void onAuthenticationFailure(String message, Exception e) {
                Log.w(TAG, "Auth failed for " + channelName + ": " + message, e);
            }

            @Override
            public void onSubscriptionSucceeded(String name) {
                Log.d(TAG, "Subscribed: " + name);
            }

            @Override
            public void onEvent(PusherEvent event) {
                String eventName = event.getEventName();
                if ("MessageSent".equals(eventName)) {
                    MessageResource msg = RealtimePayloadParser.parseMessageSent(event.getData());
                    if (msg != null) {
                        for (RealtimeEventListener listener : listeners) {
                            listener.onMessageReceived(msg);
                        }
                    }
                } else if ("typing".equals(eventName)) {
                    TypingEvent typing = RealtimePayloadParser.parseTyping(event.getData());
                    if (typing != null) {
                        for (RealtimeEventListener listener : listeners) {
                            listener.onTypingChanged(typing);
                        }
                    }
                }
            }
        }, "MessageSent", "typing");
    }

    private void subscribeConversationChannel(@NonNull Pusher client, int userId) {
        String channelName = "private-conversation.change." + userId;
        client.subscribePrivate(channelName, new PrivateChannelEventListener() {
            @Override
            public void onAuthenticationFailure(String message, Exception e) {
                Log.w(TAG, "Auth failed for " + channelName + ": " + message, e);
            }

            @Override
            public void onSubscriptionSucceeded(String name) {
                Log.d(TAG, "Subscribed: " + name);
            }

            @Override
            public void onEvent(PusherEvent event) {
                if ("ConversationChange".equals(event.getEventName())) {
                    ConversationChangeEvent change = RealtimePayloadParser.parseConversationChange(event.getData());
                    if (change != null) {
                        for (RealtimeEventListener listener : listeners) {
                            listener.onConversationChanged(change);
                        }
                    }
                }
            }
        }, "ConversationChange");
    }

    private void subscribePresenceChannel(@NonNull Pusher client) {
        String channelName = "presence-online";
        client.subscribePresence(channelName, new PresenceChannelEventListener() {
            @Override
            public void onUsersInformationReceived(String channelName, Set<User> users) {
                synchronized (onlineUserIds) {
                    onlineUserIds.clear();
                    if (users != null) {
                        for (User u : users) {
                            int id = RealtimePayloadParser.parsePresenceUserId(u.getId(), u.getInfo());
                            if (id > 0) {
                                onlineUserIds.add(id);
                            }
                        }
                    }
                }
                notifyOnlineUsers();
            }

            @Override
            public void userSubscribed(String channelName, User user) {
                if (user == null) {
                    return;
                }
                int id = RealtimePayloadParser.parsePresenceUserId(user.getId(), user.getInfo());
                if (id > 0) {
                    onlineUserIds.add(id);
                    notifyOnlineUsers();
                }
            }

            @Override
            public void userUnsubscribed(String channelName, User user) {
                if (user == null) {
                    return;
                }
                int id = RealtimePayloadParser.parsePresenceUserId(user.getId(), user.getInfo());
                if (id > 0) {
                    onlineUserIds.remove(id);
                    notifyOnlineUsers();
                }
            }

            @Override
            public void onAuthenticationFailure(String message, Exception e) {
                Log.w(TAG, "Auth failed for " + channelName + ": " + message, e);
            }

            @Override
            public void onSubscriptionSucceeded(String channelName) {
                Log.d(TAG, "Subscribed presence: " + channelName);
            }

            @Override
            public void onEvent(PusherEvent event) {
                // Presence updates arrive via PresenceChannelEventListener callbacks.
            }
        });
    }

    private void notifyOnlineUsers() {
        Set<Integer> snapshot;
        synchronized (onlineUserIds) {
            snapshot = new HashSet<>(onlineUserIds);
        }
        for (RealtimeEventListener listener : listeners) {
            listener.onOnlineUsersUpdated(snapshot);
        }
    }

    private synchronized void disconnectInternal() {
        mainHandler.removeCallbacks(delayedDisconnectRunnable);
        if (pusher != null) {
            try {
                pusher.disconnect();
            } catch (Throwable ignored) {
            }
            pusher = null;
        }
        subscribedUserId = -1;
        onlineUserIds.clear();
        notifyOnlineUsers();
    }
}
