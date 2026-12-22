package com.dam.account;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Vendor and engineer accounts, same API under both paths. ADMIN only, enforced by SecurityConfig. */
@RestController
@RequestMapping("/api/admin/{role:vendors|engineers}")
public class AccountController {

    private final AccountService accounts;

    AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AccountDetail create(@PathVariable String role, @Valid @RequestBody NewAccount request) {
        return accounts.create(role, request);
    }

    @GetMapping
    List<AccountSummary> list(@PathVariable String role) {
        return accounts.list(role);
    }

    @GetMapping("/{id}")
    AccountDetail get(@PathVariable String role, @PathVariable long id) {
        return accounts.get(role, id);
    }

    @PutMapping("/{id}")
    AccountDetail update(@PathVariable String role, @PathVariable long id, @Valid @RequestBody AccountUpdate request) {
        return accounts.update(role, id, request);
    }
}
