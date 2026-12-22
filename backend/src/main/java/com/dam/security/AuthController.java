package com.dam.security;

import com.dam.account.UserProfile;
import com.dam.common.CurrentUser;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    /** username is the user's email or phone. */
    record LoginRequest(@NotBlank String username, @NotBlank @Size(max = 72) String password) {}

    record LoginResponse(String token, Instant expiresAt) {}

    private final AuthService auth;

    AuthController(AuthService auth) {
        this.auth = auth;
    }

    // ponytail: no login rate limit; add one before exposing this beyond a trusted network.
    @SecurityRequirements // no token needed
    @PostMapping("/login")
    LoginResponse login(@Valid @RequestBody LoginRequest request) {
        AuthService.Token token = auth.login(request.username(), request.password());
        return new LoginResponse(token.value(), token.expiresAt());
    }

    @GetMapping("/me")
    UserProfile me(@AuthenticationPrincipal Jwt token) {
        return auth.profile(CurrentUser.id(token));
    }
}
