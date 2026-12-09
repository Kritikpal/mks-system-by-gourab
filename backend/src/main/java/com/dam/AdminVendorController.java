package com.dam;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Vendor and engineer accounts, same API under both paths. Projects are assigned in AdminProjectController. ADMIN only, enforced by SecurityConfig. */
@RestController
@RequestMapping("/api/admin/{role:vendors|engineers}")
public class AdminVendorController {

    private static final String PHONE = "\\+?[0-9]{7,15}";

    record NewVendor(@NotBlank @Size(max = 100) String name, @Email @Size(max = 254) String email,
            @Pattern(regexp = PHONE) String phone, @NotBlank @Size(min = 8, max = 72) String password) {}

    /** Replaces name, email and phone. A null password or active keeps the current value. */
    record VendorUpdate(@NotBlank @Size(max = 100) String name, @Email @Size(max = 254) String email,
            @Pattern(regexp = PHONE) String phone, @Size(min = 8, max = 72) String password, Boolean active) {}

    record Vendor(long id, String name, String email, String phone, boolean active) {}

    record AssignedProject(long id, String title) {}

    record VendorDetail(long id, String name, String email, String phone, boolean active,
            List<AssignedProject> projects) {}

    private static final String ACCOUNT =
            "SELECT id, name, email, phone, is_active AS active FROM app_user WHERE role = :role";

    private final JdbcClient db;
    private final PasswordEncoder passwords;

    AdminVendorController(JdbcClient db, PasswordEncoder passwords) {
        this.db = db;
        this.passwords = passwords;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    VendorDetail create(@PathVariable String role, @Valid @RequestBody NewVendor request) {
        String email = email(request.email(), request.phone());
        long id = unique(() -> db.sql("""
                        INSERT INTO app_user (name, email, phone, password_hash, role)
                        VALUES (:name, :email, :phone, :hash, :role) RETURNING id""")
                .param("name", request.name().trim())
                .param("email", email)
                .param("phone", request.phone())
                .param("hash", passwords.encode(request.password()))
                .param("role", dbRole(role))
                .query(Long.class)
                .single());
        return get(role, id);
    }

    @GetMapping
    List<Vendor> list(@PathVariable String role) {
        return db.sql(ACCOUNT + " ORDER BY name, id").param("role", dbRole(role)).query(Vendor.class).list();
    }

    @GetMapping("/{id}")
    VendorDetail get(@PathVariable String role, @PathVariable long id) {
        Vendor v = db.sql(ACCOUNT + " AND id = :id").param("role", dbRole(role)).param("id", id).query(Vendor.class)
                .optional().orElseThrow(() -> notFound("Account"));
        List<AssignedProject> projects = db.sql("""
                        SELECT p.id, p.title FROM user_project up JOIN project p ON p.id = up.project_id
                        WHERE up.user_id = :id ORDER BY p.id""")
                .param("id", id)
                .query(AssignedProject.class)
                .list();
        return new VendorDetail(v.id(), v.name(), v.email(), v.phone(), v.active(), projects);
    }

    @PutMapping("/{id}")
    VendorDetail update(@PathVariable String role, @PathVariable long id, @Valid @RequestBody VendorUpdate request) {
        String email = email(request.email(), request.phone());
        String hash = request.password() == null ? null : passwords.encode(request.password());
        int changed = unique(() -> db.sql("""
                        UPDATE app_user SET name = :name, email = :email, phone = :phone,
                               password_hash = coalesce(:hash, password_hash),
                               is_active = coalesce(:active::boolean, is_active)
                        WHERE id = :id AND role = :role""")
                .param("name", request.name().trim())
                .param("email", email)
                .param("phone", request.phone())
                .param("hash", hash)
                .param("active", request.active())
                .param("role", dbRole(role))
                .param("id", id)
                .update());
        if (changed == 0) {
            throw notFound("Account");
        }
        return get(role, id);
    }

    private static String dbRole(String role) {
        return role.equals("vendors") ? "VENDOR" : "ENGINEER";
    }

    /** Returns the email in stored form, and requires that the vendor has an email or a phone to log in with. */
    private static String email(String email, String phone) {
        String stored = email == null || email.isBlank() ? null : email.toLowerCase();
        if (stored == null && phone == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email or phone is required");
        }
        return stored;
    }

    private static <T> T unique(java.util.function.Supplier<T> write) {
        try {
            return write.get();
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email or phone is already in use", e);
        }
    }

    private static ResponseStatusException notFound(String what) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, what + " not found");
    }
}
