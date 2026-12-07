package com.socialapp.feature.auth;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.socialapp.core.network.dto.UserResource;

public final class LoginOutcome {

    public final boolean twoFactorRequired;
    @Nullable
    public final UserResource user;
    @Nullable
    public final String email;
    @Nullable
    public final String challengeToken;
    public final int expiresInSeconds;
    public final boolean usedRecoveryCode;
    @Nullable
    public final Integer recoveryCodesRemaining;
    @Nullable
    public final String message;

    private LoginOutcome(
            boolean twoFactorRequired,
            @Nullable UserResource user,
            @Nullable String email,
            @Nullable String challengeToken,
            int expiresInSeconds,
            boolean usedRecoveryCode,
            @Nullable Integer recoveryCodesRemaining,
            @Nullable String message
    ) {
        this.twoFactorRequired = twoFactorRequired;
        this.user = user;
        this.email = email;
        this.challengeToken = challengeToken;
        this.expiresInSeconds = expiresInSeconds;
        this.usedRecoveryCode = usedRecoveryCode;
        this.recoveryCodesRemaining = recoveryCodesRemaining;
        this.message = message;
    }

    @NonNull
    public static LoginOutcome authenticated(
            @NonNull UserResource user,
            boolean usedRecoveryCode,
            @Nullable Integer recoveryCodesRemaining
    ) {
        return new LoginOutcome(false, user, user.email, null, 0, usedRecoveryCode, recoveryCodesRemaining, null);
    }

    @NonNull
    public static LoginOutcome challengeRequired(
            @Nullable String email,
            @NonNull String challengeToken,
            int expiresInSeconds,
            @Nullable String message
    ) {
        return new LoginOutcome(true, null, email, challengeToken, expiresInSeconds, false, null, message);
    }
}
