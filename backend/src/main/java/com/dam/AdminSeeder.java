package com.dam;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class AdminSeeder implements ApplicationRunner {

    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final String email;
    private final String password;

    AdminSeeder(JdbcClient db, PasswordEncoder passwords,
            @Value("${app.admin.email}") String email, @Value("${app.admin.password}") String password) {
        this.db = db;
        this.passwords = passwords;
        this.email = email.toLowerCase();
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        db.sql("""
                INSERT INTO app_user (name, email, password_hash, role)
                VALUES ('Admin', :email, :hash, 'ADMIN')
                ON CONFLICT (email) DO NOTHING""")
                .param("email", email)
                .param("hash", passwords.encode(password))
                .update();
    }
}
