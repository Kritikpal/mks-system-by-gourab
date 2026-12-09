package com.dam;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    /** username is the user's email or phone. */
    record LoginRequest(@NotBlank String username, @NotBlank @Size(max = 72) String password) {}

    record LoginResponse(String token, Instant expiresAt) {}

    record UserView(long id, String name, String email, String phone, String role) {}

    private record Credentials(long id, String passwordHash) {}

    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final JwtEncoder jwt;
    private final Duration ttl;

    AuthController(JdbcClient db, PasswordEncoder passwords, JwtEncoder jwt, @Value("${app.jwt.ttl}") Duration ttl) {
        this.db = db;
        this.passwords = passwords;
        this.jwt = jwt;
        this.ttl = ttl;
    }

    // ponytail: no login rate limit; add one before exposing this beyond a trusted network.
    @SecurityRequirements // no token needed
    @PostMapping("/login")
    LoginResponse login(@Valid @RequestBody LoginRequest request) {
        Credentials user = db.sql("""
                        SELECT id, password_hash FROM app_user
                        WHERE is_active AND (lower(email) = lower(:username) OR phone = :username)""")
                .param("username", request.username().trim())
                .query(Credentials.class)
                .optional()
                .filter(c -> passwords.matches(request.password(), c.passwordHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));

        Instant now = Instant.now();
        Instant expiresAt = now.plus(ttl);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(Long.toString(user.id()))
                .issuedAt(now)
                .expiresAt(expiresAt)
                .build();
        String token = jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new LoginResponse(token, expiresAt);
    }

    @GetMapping("/me")
    UserView me(@AuthenticationPrincipal Jwt token) {
        return db.sql("SELECT id, name, email, phone, role FROM app_user WHERE id = :id AND is_active")
                .param("id", Long.parseLong(token.getSubject()))
                .query(UserView.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
}
