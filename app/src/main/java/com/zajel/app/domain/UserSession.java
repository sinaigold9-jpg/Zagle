package com.zajel.app.domain;

public final class UserSession {
    public final String accessToken;
    public final String refreshToken;
    public final String userId;
    public final String email;

    public UserSession(
            String accessToken,
            String userId,
            String email) {
        this(accessToken, "", userId, email);
    }

    public UserSession(
            String accessToken,
            String refreshToken,
            String userId,
            String email) {
        this.accessToken = accessToken == null ? "" : accessToken;
        this.refreshToken = refreshToken == null ? "" : refreshToken;
        this.userId = userId == null ? "" : userId;
        this.email = email == null ? "" : email;
    }
}
