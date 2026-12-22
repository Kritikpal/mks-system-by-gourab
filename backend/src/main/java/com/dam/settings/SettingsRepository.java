package com.dam.settings;

import java.time.LocalDateTime;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Every SQL statement about the single notification_settings row, which the migration creates. */
@Repository
public class SettingsRepository {

    private final JdbcClient db;

    SettingsRepository(JdbcClient db) {
        this.db = db;
    }

    public Settings get() {
        return db.sql("""
                        SELECT s.email_enabled AS "emailEnabled", s.delay_after_days AS "delayAfterDays",
                               s.notify_vendor AS "notifyVendor", s.notify_engineers AS "notifyEngineers",
                               s.notify_admins AS "notifyAdmins", s.repeat_every_days AS "repeatEveryDays",
                               s.max_alerts_per_task AS "maxAlertsPerTask", s.send_time AS "sendTime",
                               u.name AS "updatedBy", s.updated_at AS "updatedAt"
                        FROM notification_settings s LEFT JOIN app_user u ON u.id = s.updated_by""")
                .query(Settings.class).single();
    }

    /** When today's sending time has already passed, the next alerts go out tomorrow, not the moment this is saved. */
    void save(SettingsUpdate s, long adminId, LocalDateTime now) {
        db.sql("""
                        UPDATE notification_settings SET email_enabled = :email, delay_after_days = :after,
                               notify_vendor = :vendor, notify_engineers = :engineers, notify_admins = :admins,
                               repeat_every_days = :repeat, max_alerts_per_task = :max, send_time = :time,
                               updated_by = :admin, updated_at = now(),
                               last_alert_run = CASE WHEN :time <= :clock THEN :today ELSE last_alert_run END""")
                .param("email", s.emailEnabled()).param("after", s.delayAfterDays()).param("vendor", s.notifyVendor())
                .param("engineers", s.notifyEngineers()).param("admins", s.notifyAdmins())
                .param("repeat", s.repeatEveryDays()).param("max", s.maxAlertsPerTask()).param("time", s.sendTime())
                .param("admin", adminId).param("clock", now.toLocalTime()).param("today", now.toLocalDate()).update();
    }

    /**
     * True for the first caller of the day once the sending time has come. Never while email is paused, nor before
     * an admin has saved the settings once, so a new installation does not start emailing people by itself.
     */
    public boolean claimDailyRun(LocalDateTime now) {
        return db.sql("""
                        UPDATE notification_settings SET last_alert_run = :today
                        WHERE email_enabled AND updated_at IS NOT NULL AND send_time <= :clock
                          AND (last_alert_run IS NULL OR last_alert_run < :today)""")
                .param("today", now.toLocalDate()).param("clock", now.toLocalTime()).update() > 0;
    }
}
