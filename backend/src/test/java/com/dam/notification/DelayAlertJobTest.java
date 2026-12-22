package com.dam.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dam.common.ApiException;
import com.dam.common.IndiaTime;
import com.dam.task.TaskRepository;
import jakarta.mail.Message.RecipientType;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** Runs against the configured database; every change is rolled back. No real email is sent. */
@SpringBootTest(properties = "app.mail.enabled=true")
@Transactional
class DelayAlertJobTest {

    private static final LocalDate TODAY = IndiaTime.today();

    @Autowired DelayAlertJob job;
    @Autowired EmailNotifier notifier;
    @Autowired TaskRepository tasks;
    @Autowired JdbcTemplate db;
    @MockitoBean JavaMailSender mail;

    private long project;
    private long vendor;
    private long late;

    @BeforeEach
    void oneProjectWithALateTask() {
        when(mail.createMimeMessage()).thenAnswer(call -> new MimeMessage((Session) null));
        db.update("UPDATE project SET status = 'COMPLETED'"); // rolled back; keeps existing data out of the run
        db.update("UPDATE app_user SET is_active = false WHERE role = 'ADMIN'");
        settings("notify_vendor = true, notify_engineers = false, notify_admins = false");
        project = insert("INSERT INTO project (title, status) VALUES ('Tapti', 'ACTIVE')");
        vendor = member("vendor@alerts.example", "VENDOR");
        member("engineer@alerts.example", "ENGINEER");
        insert("INSERT INTO app_user (name, email, password_hash, role) VALUES ('A', 'admin@alerts.example', 'x', 'ADMIN')");
        late = task("late", TODAY.minusDays(1), vendor);
    }

    private long insert(String sql, Object... args) {
        return db.queryForObject(sql + " RETURNING id", Long.class, args);
    }

    private long member(String email, String role) {
        long id = insert("INSERT INTO app_user (name, email, password_hash, role) VALUES (?, ?, 'x', ?)", email, email, role);
        db.update("INSERT INTO user_project (user_id, project_id) VALUES (?, ?)", id, project);
        return id;
    }

    private long task(String name, LocalDate finish, Long assignee) {
        return insert("INSERT INTO task (project_id, wbs, name, finish, assignee_id, qty) VALUES (?, '1', ?, ?, ?, 10)",
                project, name, finish.atStartOfDay(), assignee);
    }

    /** Known rules, saved by an admin, not yet run; then the given changes. */
    private void settings(String changes) {
        db.update("""
                UPDATE notification_settings SET email_enabled = true, delay_after_days = 1, repeat_every_days = 3,
                       max_alerts_per_task = 5, send_time = '09:00', updated_at = now(), last_alert_run = NULL""");
        db.update("UPDATE notification_settings SET " + changes);
    }

    /** Runs the job and returns who was emailed. */
    private List<String> runAt(LocalDate day, int hour) throws Exception {
        clearInvocations(mail);
        job.run(day.atTime(hour, 0));
        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mail, atLeast(0)).send(sent.capture());
        List<String> to = new ArrayList<>();
        for (MimeMessage message : sent.getAllValues()) {
            to.add(message.getRecipients(RecipientType.TO)[0].toString());
        }
        return to.stream().sorted().toList();
    }

    @Test
    void sendsOnceADayAfterTheSendingTimeAndRecordsIt() throws Exception {
        assertEquals(List.of(), runAt(TODAY, 8));
        assertEquals(List.of("vendor@alerts.example"), runAt(TODAY, 9));
        task("late too", TODAY.minusDays(5), vendor);
        assertEquals(List.of(), runAt(TODAY, 10), "one run a day, even with a new late task");
        var row = db.queryForMap("SELECT * FROM task_notification WHERE task_id = ?", late);
        assertEquals(true, row.get("automatic"));
        assertEquals(vendor, row.get("vendor_id"));
        assertEquals(1, row.get("recipient_count"));
    }

    @Test
    void repeatsByTheRulesUntilTheLimitAndStartsOverWhenTheDateMoves() throws Exception {
        settings("max_alerts_per_task = 2");
        assertEquals(1, runAt(TODAY, 9).size());
        assertEquals(0, runAt(TODAY.plusDays(2), 9).size());
        assertEquals(1, runAt(TODAY.plusDays(3), 9).size());
        assertEquals(0, runAt(TODAY.plusDays(9), 9).size(), "limit reached");
        db.update("UPDATE task SET finish = ? WHERE id = ?", TODAY.plusDays(9).atStartOfDay(), late);
        assertEquals(1, runAt(TODAY.plusDays(10), 9).size(), "a new finish date counts afresh");
    }

    @Test
    void emailsOnlyTheChosenGroups() throws Exception {
        settings("notify_vendor = false, notify_engineers = true, notify_admins = true");
        assertEquals(List.of("admin@alerts.example", "engineer@alerts.example"), runAt(TODAY, 9));
    }

    @Test
    void aVendorHearsOnlyAboutTheirOwnTasks() throws Exception {
        member("other@alerts.example", "VENDOR");
        assertEquals(List.of("vendor@alerts.example"), runAt(TODAY, 9));
    }

    @Test
    void sameRuleDecidesWhatIsDelayedEverywhere() throws Exception {
        assertEquals(1, tasks.delayed(project, TODAY, 1).size());
        assertEquals(0, tasks.delayed(project, TODAY, 2).size());
        settings("delay_after_days = 2");
        assertEquals(List.of(), runAt(TODAY, 9));
        settings("delay_after_days = 1");
        db.update("UPDATE task SET status = 'COMPLETED', qty = 0 WHERE id = ?", late); // like a finished milestone
        assertEquals(0, tasks.delayed(project, TODAY, 1).size());
        assertEquals(List.of(), runAt(TODAY, 9));
    }

    @Test
    void staysSilentWhenPausedNeverSavedOrTheProjectIsOnHold() throws Exception {
        settings("updated_at = NULL");
        assertEquals(List.of(), runAt(TODAY, 9));
        settings("email_enabled = false");
        assertEquals(List.of(), runAt(TODAY, 9));
        assertThrows(ApiException.class, () -> notifier.notifyDelayedTask(project, late, "A", null));
        settings("email_enabled = true");
        db.update("UPDATE project SET status = 'ON_HOLD'");
        assertEquals(List.of(), runAt(TODAY, 9));
    }

    @Test
    void aFailedEmailIsNotRecordedAndIsTriedTheNextDay() throws Exception {
        doThrow(new MailSendException("down")).when(mail).send(any(MimeMessage.class));
        job.run(TODAY.atTime(9, 0));
        assertEquals(0, db.queryForObject("SELECT count(*) FROM task_notification WHERE task_id = ?", Integer.class, late));
        org.mockito.Mockito.doNothing().when(mail).send(any(MimeMessage.class));
        assertTrue(runAt(TODAY.plusDays(1), 9).contains("vendor@alerts.example"));
    }

    @Test
    void whatWasSentIsRecordedEvenIfALaterEmailBreaks() throws Exception {
        settings("notify_engineers = true");
        when(mail.createMimeMessage()).thenReturn(new MimeMessage((Session) null))
                .thenThrow(new IllegalStateException("broken"));
        job.run(TODAY.atTime(9, 0));
        assertEquals(1, db.queryForObject("SELECT recipient_count FROM task_notification WHERE task_id = ?",
                Integer.class, late));
    }
}
