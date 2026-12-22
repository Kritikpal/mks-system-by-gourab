package com.dam.security;

import com.dam.account.AccountRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Creates the first admin at startup if its email does not exist yet. */
@Component
public class AdminSeeder implements ApplicationRunner {

    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final String email;
    private final String password;

    AdminSeeder(AccountRepository accounts, PasswordEncoder passwords,
            @Value("${app.admin.email}") String email, @Value("${app.admin.password}") String password) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.email = email.toLowerCase();
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        accounts.insertAdminIfMissing(email, passwords.encode(password));
    }
}
