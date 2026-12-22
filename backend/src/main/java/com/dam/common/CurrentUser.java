package com.dam.common;

import org.springframework.security.oauth2.jwt.Jwt;

/** The signed-in user, read from the token the security layer already verified. */
public final class CurrentUser {

    private CurrentUser() {}

    public static long id(Jwt token) {
        return Long.parseLong(token.getSubject());
    }
}
