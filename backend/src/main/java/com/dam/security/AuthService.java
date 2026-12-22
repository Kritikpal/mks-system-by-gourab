package com.dam.security;

import com.dam.account.AccountRepository;
import com.dam.account.UserProfile;
import com.dam.common.ApiException;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/** Checks a login and issues the token the rest of the API trusts. */
@Service
class AuthService {

    record Token(String value, Instant expiresAt) {}

    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final JwtEncoder jwt;
    private final Duration ttl;

    AuthService(AccountRepository accounts, PasswordEncoder passwords, JwtEncoder jwt,
            @Value("${app.jwt.ttl}") Duration ttl) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.jwt = jwt;
        this.ttl = ttl;
    }

    Token login(String username, String password) {
        var user = accounts.findCredentials(username.trim())
                .filter(c -> passwords.matches(password, c.passwordHash()))
                .orElseThrow(() -> ApiException.unauthorized("Invalid credentials"));
        Instant now = Instant.now();
        Instant expiresAt = now.plus(ttl);
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(Long.toString(user.id())).issuedAt(now)
                .expiresAt(expiresAt).build();
        String value = jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new Token(value, expiresAt);
    }

    UserProfile profile(long userId) {
        return accounts.findActiveProfile(userId).orElseThrow(() -> ApiException.unauthorized("Unknown user"));
    }
}
