package com.socialapp.core.session;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.gson.Gson;
import com.socialapp.core.navigation.Navigator;
import com.socialapp.core.network.dto.UserResource;
import com.socialapp.core.security.KeystoreHelper;

public class SessionManager {

    private static final String TAG = "SessionManager";
    private static final String PREF_NAME = "SocialAppSession";
    private static final String KEY_TOKEN = "encrypted_token";
    private static final String KEY_REFRESH_TOKEN = "encrypted_refresh_token";
    private static final String KEY_USER = "encrypted_user";
    private static final String KEY_SIGNING_KEY = "encrypted_signing_key";

    public static class SessionState {
        public final boolean isLoggedIn;
        @Nullable
        public final UserResource user;
        @Nullable
        public final String token;

        public SessionState(boolean isLoggedIn, @Nullable UserResource user, @Nullable String token) {
            this.isLoggedIn = isLoggedIn;
            this.user = user;
            this.token = token;
        }
    }

    private final SharedPreferences prefs;
    private final KeystoreHelper keystoreHelper;
    private final Gson gson;
    private final MutableLiveData<SessionState> sessionLiveData = new MutableLiveData<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private String cachedToken;
    private String cachedRefreshToken;
    private UserResource cachedUser;
    @Nullable
    private String cachedSigningKey;

    public SessionManager(@NonNull Context context, @NonNull KeystoreHelper keystoreHelper) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        this.keystoreHelper = keystoreHelper;
        this.gson = new Gson();
        loadSession();
    }

    private synchronized void loadSession() {
        String encryptedToken = prefs.getString(KEY_TOKEN, null);
        String encryptedRefresh = prefs.getString(KEY_REFRESH_TOKEN, null);
        String encryptedUser = prefs.getString(KEY_USER, null);
        String encryptedSigningKey = prefs.getString(KEY_SIGNING_KEY, null);

        this.cachedToken = keystoreHelper.decrypt(encryptedToken);
        if (encryptedToken != null && this.cachedToken == null) {
            Log.w(TAG, "Failed to decrypt persisted session token; clearing stale entry.");
            prefs.edit().remove(KEY_TOKEN).remove(KEY_REFRESH_TOKEN).remove(KEY_USER).remove(KEY_SIGNING_KEY).apply();
            this.cachedRefreshToken = null;
            this.cachedUser = null;
            this.cachedSigningKey = null;
            notifySessionChange();
            return;
        }

        this.cachedRefreshToken = keystoreHelper.decrypt(encryptedRefresh);

        String decryptedSigningKey = keystoreHelper.decrypt(encryptedSigningKey);
        if (encryptedSigningKey != null && decryptedSigningKey == null) {
            Log.w(TAG, "Failed to decrypt persisted HMAC signing key; clearing stale key.");
            prefs.edit().remove(KEY_SIGNING_KEY).apply();
            this.cachedSigningKey = null;
        } else {
            this.cachedSigningKey = (decryptedSigningKey != null && !decryptedSigningKey.trim().isEmpty())
                    ? decryptedSigningKey.trim()
                    : null;
        }

        String userJson = keystoreHelper.decrypt(encryptedUser);

        if (userJson != null && !userJson.trim().isEmpty()) {
            try {
                this.cachedUser = gson.fromJson(userJson, UserResource.class);
            } catch (Exception e) {
                this.cachedUser = null;
            }
        } else {
            this.cachedUser = null;
        }

        notifySessionChange();
    }

    public synchronized void saveSession(@NonNull String token, @NonNull UserResource user) {
        saveSession(token, null, user, null);
    }

    public synchronized void saveSession(@NonNull String accessToken, @Nullable String refreshToken, @NonNull UserResource user) {
        saveSession(accessToken, refreshToken, user, null);
    }

    public synchronized void saveSession(
            @NonNull String token,
            @NonNull UserResource user,
            @Nullable String signingKey
    ) {
        saveSession(token, null, user, signingKey);
    }

    public synchronized void saveSession(
            @NonNull String accessToken,
            @Nullable String refreshToken,
            @NonNull UserResource user,
            @Nullable String signingKey
    ) {
        String normalizedSigningKey = (signingKey != null && !signingKey.trim().isEmpty())
                ? signingKey.trim()
                : null;

        this.cachedToken = accessToken;
        this.cachedRefreshToken = refreshToken;
        this.cachedUser = user;
        this.cachedSigningKey = normalizedSigningKey;

        String encryptedToken = keystoreHelper.encrypt(accessToken);
        String encryptedRefresh = (refreshToken != null && !refreshToken.trim().isEmpty())
                ? keystoreHelper.encrypt(refreshToken)
                : null;
        String encryptedUser = keystoreHelper.encrypt(gson.toJson(user));
        String encryptedSigningKey = normalizedSigningKey != null ? keystoreHelper.encrypt(normalizedSigningKey) : null;

        if (encryptedToken != null) {
            SharedPreferences.Editor editor = prefs.edit().putString(KEY_TOKEN, encryptedToken);
            if (encryptedRefresh != null) {
                editor.putString(KEY_REFRESH_TOKEN, encryptedRefresh);
            } else {
                editor.remove(KEY_REFRESH_TOKEN);
            }
            if (encryptedUser != null) {
                editor.putString(KEY_USER, encryptedUser);
            } else {
                editor.remove(KEY_USER);
            }
            if (encryptedSigningKey != null) {
                editor.putString(KEY_SIGNING_KEY, encryptedSigningKey);
            } else {
                editor.remove(KEY_SIGNING_KEY);
                if (normalizedSigningKey != null) {
                    Log.w(TAG, "Keystore encryption failed for signing key; keeping in memory only.");
                }
            }
            editor.apply();
        } else {
            Log.w(TAG, "Keystore encryption failed; keeping session in memory only (not written to disk).");
            prefs.edit().remove(KEY_TOKEN).remove(KEY_REFRESH_TOKEN).remove(KEY_USER).remove(KEY_SIGNING_KEY).apply();
        }

        notifySessionChange();
    }

    public synchronized void updateTokens(@NonNull String accessToken, @Nullable String refreshToken) {
        updateTokens(accessToken, refreshToken, null);
    }

    public synchronized void updateTokens(
            @NonNull String accessToken,
            @Nullable String refreshToken,
            @Nullable String signingKey
    ) {
        this.cachedToken = accessToken;
        if (refreshToken != null && !refreshToken.trim().isEmpty()) {
            this.cachedRefreshToken = refreshToken;
        }
        String normalizedSigningKey = (signingKey != null && !signingKey.trim().isEmpty())
                ? signingKey.trim()
                : null;
        if (normalizedSigningKey != null) {
            this.cachedSigningKey = normalizedSigningKey;
        }

        String encryptedToken = keystoreHelper.encrypt(accessToken);
        if (encryptedToken != null) {
            SharedPreferences.Editor editor = prefs.edit().putString(KEY_TOKEN, encryptedToken);
            if (this.cachedRefreshToken != null && !this.cachedRefreshToken.trim().isEmpty()) {
                String encryptedRefresh = keystoreHelper.encrypt(this.cachedRefreshToken);
                if (encryptedRefresh != null) {
                    editor.putString(KEY_REFRESH_TOKEN, encryptedRefresh);
                }
            }
            if (normalizedSigningKey != null) {
                String encryptedSigningKey = keystoreHelper.encrypt(normalizedSigningKey);
                if (encryptedSigningKey != null) {
                    editor.putString(KEY_SIGNING_KEY, encryptedSigningKey);
                }
            }
            editor.apply();
        }
        notifySessionChange();
    }

    public synchronized void updateUser(@NonNull UserResource user) {
        this.cachedUser = user;
        String encryptedUser = keystoreHelper.encrypt(gson.toJson(user));
        if (encryptedUser != null) {
            prefs.edit().putString(KEY_USER, encryptedUser).apply();
        }
        notifySessionChange();
    }

    public synchronized void logout() {
        this.cachedToken = null;
        this.cachedRefreshToken = null;
        this.cachedUser = null;
        this.cachedSigningKey = null;

        prefs.edit()
                .remove(KEY_TOKEN)
                .remove(KEY_REFRESH_TOKEN)
                .remove(KEY_USER)
                .remove(KEY_SIGNING_KEY)
                .apply();

        notifySessionChange();
    }

    public void requireLogin(@NonNull Runnable action, @NonNull Context context) {
        if (isLoggedIn()) {
            action.run();
        } else {
            Navigator.navigateTo(context, Navigator.ROUTE_LOGIN);
        }
    }

    public void handleGlobalUnauthorized() {
        mainHandler.post(this::logout);
    }

    private void notifySessionChange() {
        boolean loggedIn = cachedToken != null && !cachedToken.trim().isEmpty();
        SessionState state = new SessionState(loggedIn, cachedUser, cachedToken);
        if (Looper.myLooper() == Looper.getMainLooper()) {
            sessionLiveData.setValue(state);
        } else {
            sessionLiveData.postValue(state);
        }
    }

    @NonNull
    public LiveData<SessionState> getSessionLiveData() {
        return sessionLiveData;
    }

    public synchronized boolean isLoggedIn() {
        return cachedToken != null && !cachedToken.trim().isEmpty();
    }

    @Nullable
    public synchronized String getAuthToken() {
        return cachedToken;
    }

    @Nullable
    public synchronized String getSigningKey() {
        return cachedSigningKey;
    }

    @Nullable
    public synchronized String getRefreshToken() {
        return cachedRefreshToken;
    }

    @Nullable
    public synchronized UserResource getCurrentUser() {
        return cachedUser;
    }
}
