package com.example.checkout.auth;

public record AuthResponse(UserView user, String accessToken, String tokenType, long expiresInSeconds) {
}
