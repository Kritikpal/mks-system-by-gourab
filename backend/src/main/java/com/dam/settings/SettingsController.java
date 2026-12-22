package com.dam.settings;

import com.dam.common.CurrentUser;
import com.dam.common.IndiaTime;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Email and delay alert rules. ADMIN only, enforced by SecurityConfig. */
@RestController
@RequestMapping("/api/admin/settings")
public class SettingsController {

    private final SettingsRepository settings;

    SettingsController(SettingsRepository settings) {
        this.settings = settings;
    }

    @GetMapping
    Settings get() {
        return settings.get();
    }

    @PutMapping
    Settings save(@AuthenticationPrincipal Jwt token, @Valid @RequestBody SettingsUpdate request) {
        settings.save(request, CurrentUser.id(token), IndiaTime.now());
        return settings.get();
    }
}
