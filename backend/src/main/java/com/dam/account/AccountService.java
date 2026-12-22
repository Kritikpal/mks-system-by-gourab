package com.dam.account;

import com.dam.common.ApiException;
import java.util.function.Supplier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Vendor and engineer accounts. The role arrives as the URL word ("vendors" or "engineers"). */
@Service
public class AccountService {

    static final String PHONE = "\\+?[0-9]{7,15}";

    private final AccountRepository accounts;
    private final PasswordEncoder passwords;

    AccountService(AccountRepository accounts, PasswordEncoder passwords) {
        this.accounts = accounts;
        this.passwords = passwords;
    }

    AccountDetail create(String role, NewAccount request) {
        String email = storedEmail(request.email(), request.phone());
        long id = unique(() -> accounts.insert(request.name().trim(), email, request.phone(),
                passwords.encode(request.password()), dbRole(role)));
        return get(role, id);
    }

    java.util.List<AccountSummary> list(String role) {
        return accounts.list(dbRole(role));
    }

    AccountDetail get(String role, long id) {
        Account account = accounts.find(dbRole(role), id).orElseThrow(() -> ApiException.notFound("Account not found"));
        return new AccountDetail(account.id(), account.name(), account.email(), account.phone(), account.active(),
                accounts.projectsOf(id));
    }

    AccountDetail update(String role, long id, AccountUpdate request) {
        String email = storedEmail(request.email(), request.phone());
        String hash = request.password() == null ? null : passwords.encode(request.password());
        int changed = unique(() -> accounts.update(id, dbRole(role), request.name().trim(), email, request.phone(),
                hash, request.active()));
        if (changed == 0) {
            throw ApiException.notFound("Account not found");
        }
        return get(role, id);
    }

    private static String dbRole(String role) {
        return role.equals("vendors") ? "VENDOR" : "ENGINEER";
    }

    /** Returns the email in stored form, and requires an email or a phone to log in with. */
    private static String storedEmail(String email, String phone) {
        String stored = email == null || email.isBlank() ? null : email.toLowerCase();
        if (stored == null && phone == null) {
            throw ApiException.badRequest("Email or phone is required");
        }
        return stored;
    }

    private static <T> T unique(Supplier<T> write) {
        try {
            return write.get();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("Email or phone is already in use", e);
        }
    }
}
