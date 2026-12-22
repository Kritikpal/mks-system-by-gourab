package com.dam.account;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Every SQL statement about app_user. */
@Repository
public class AccountRepository {

    public record Credentials(long id, String passwordHash) {}

    private static final String ACCOUNT =
            "SELECT id, name, email, phone, is_active AS active FROM app_user WHERE role = :role";

    private final JdbcClient db;

    AccountRepository(JdbcClient db) {
        this.db = db;
    }

    public Optional<Credentials> findCredentials(String username) {
        return db.sql("""
                        SELECT id, password_hash FROM app_user
                        WHERE is_active AND (lower(email) = lower(:username) OR phone = :username)""")
                .param("username", username).query(Credentials.class).optional();
    }

    public Optional<UserProfile> findActiveProfile(long id) {
        return db.sql("SELECT id, name, email, phone, role FROM app_user WHERE id = :id AND is_active")
                .param("id", id).query(UserProfile.class).optional();
    }

    /** The roles of an active user (empty when unknown or deactivated); read on every request. */
    public List<String> rolesOf(long id) {
        return db.sql("SELECT role FROM app_user WHERE id = :id AND is_active").param("id", id)
                .query(String.class).list();
    }

    public void insertAdminIfMissing(String email, String passwordHash) {
        db.sql("""
                INSERT INTO app_user (name, email, password_hash, role)
                VALUES ('Admin', :email, :hash, 'ADMIN')
                ON CONFLICT (email) DO NOTHING""")
                .param("email", email).param("hash", passwordHash).update();
    }

    public String nameOf(long id) {
        return db.sql("SELECT name FROM app_user WHERE id = :id").param("id", id).query(String.class).single();
    }

    List<AccountSummary> list(String role) {
        return db.sql("""
                        SELECT u.id, u.name, u.email, u.phone, u.is_active AS active,
                               (SELECT count(*) FROM user_project up WHERE up.user_id = u.id) AS projects,
                               CASE WHEN u.role = 'VENDOR'
                                    THEN (SELECT count(*) FROM progress_update p WHERE p.user_id = u.id AND p.status = 'PENDING')
                                    ELSE (SELECT count(*) FROM progress_update p JOIN task t ON t.id = p.task_id
                                          JOIN user_project up ON up.project_id = t.project_id AND up.user_id = u.id
                                          WHERE p.status = 'PENDING') END AS pending,
                               CASE WHEN u.role = 'VENDOR' THEN (
                                   SELECT round(100 * avg(CASE WHEN (p.received_at AT TIME ZONE 'Asia/Kolkata')::date
                                                               <= p.due_date::date THEN 1 ELSE 0 END))::int
                                   FROM progress_update p
                                   WHERE p.user_id = u.id AND p.due_date IS NOT NULL
                                     AND p.received_at > now() - INTERVAL '30 days') END AS "onTimePercent"
                        FROM app_user u WHERE u.role = :role ORDER BY u.name, u.id""")
                .param("role", role).query(AccountSummary.class).list();
    }

    Optional<Account> find(String role, long id) {
        return db.sql(ACCOUNT + " AND id = :id").param("role", role).param("id", id).query(Account.class).optional();
    }

    List<AssignedProject> projectsOf(long userId) {
        return db.sql("""
                        SELECT p.id, p.title FROM user_project up JOIN project p ON p.id = up.project_id
                        WHERE up.user_id = :id ORDER BY p.id""")
                .param("id", userId).query(AssignedProject.class).list();
    }

    long insert(String name, String email, String phone, String passwordHash, String role) {
        return db.sql("""
                        INSERT INTO app_user (name, email, phone, password_hash, role)
                        VALUES (:name, :email, :phone, :hash, :role) RETURNING id""")
                .param("name", name).param("email", email).param("phone", phone).param("hash", passwordHash)
                .param("role", role).query(Long.class).single();
    }

    int update(long id, String role, String name, String email, String phone, String passwordHash, Boolean active) {
        return db.sql("""
                        UPDATE app_user SET name = :name, email = :email, phone = :phone,
                               password_hash = coalesce(:hash, password_hash),
                               is_active = coalesce(:active::boolean, is_active)
                        WHERE id = :id AND role = :role""")
                .param("name", name).param("email", email).param("phone", phone).param("hash", passwordHash)
                .param("active", active).param("role", role).param("id", id).update();
    }

    /** How many of the ids are accounts with the given role. */
    public long countWithRole(Collection<Long> ids, String role) {
        return db.sql("SELECT count(*) FROM app_user WHERE id IN (:ids) AND role = :role")
                .param("ids", ids).param("role", role).query(Long.class).single();
    }
}
