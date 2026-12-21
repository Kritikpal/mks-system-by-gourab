package com.dam;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

/**
 * Sends notification emails: an HTML email rendered from a Thymeleaf template (templates/email) with a plain-text
 * copy for mail apps that do not show HTML. An email never fails the request that caused it: it goes out after the
 * database transaction commits, on its own thread, and a failure is only logged. Off unless app.mail.enabled=true.
 */
@Component
public class EmailNotifier {

    private static final Logger log = LoggerFactory.getLogger(EmailNotifier.class);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm z", Locale.ENGLISH);

    /** What the email says about one progress report. remark and the quantities may be null or zero. */
    record Report(long id, long projectId, String project, String vendor, String wbs, String task,
            BigDecimal qty, String unit, BigDecimal doneQty, BigDecimal percent, String remark,
            OffsetDateTime recordedAt) {}

    private final JdbcTemplate db;
    private final ObjectProvider<JavaMailSender> mail;
    private final TemplateEngine templates;
    private final boolean enabled;
    private final String from;
    private final String appName;
    // ponytail: in-memory queue, so a restart loses unsent emails; add an outbox table if that ever matters.
    private final ExecutorService sender = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "email-notifier");
        thread.setDaemon(true);
        return thread;
    });

    EmailNotifier(JdbcTemplate db, ObjectProvider<JavaMailSender> mail, TemplateEngine templates,
            @Value("${app.mail.enabled:false}") boolean enabled,
            @Value("${app.mail.from:no-reply@localhost}") String from,
            @Value("${app.name:Prabaha}") String appName) {
        this.db = db;
        this.mail = mail;
        this.templates = templates;
        this.enabled = enabled;
        this.from = from;
        this.appName = appName;
    }

    /** Tells the engineers of the task's project that a vendor reported progress waiting for review. */
    public void progressReported(long progressUpdateId) {
        if (!enabled) {
            return;
        }
        afterCommit(() -> sendProgressReported(progressUpdateId));
    }

    /** Tells the vendor who reported the update that an engineer approved it. */
    public void progressApproved(long progressUpdateId) {
        if (!enabled) {
            return;
        }
        afterCommit(() -> sendProgressApproved(progressUpdateId));
    }

    private void afterCommit(Runnable job) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    sender.execute(job);
                }
            });
        } else {
            sender.execute(job);
        }
    }

    void sendProgressApproved(long progressUpdateId) {
        try {
            JavaMailSender mailSender = mail.getIfAvailable();
            if (mailSender == null) {
                log.warn("Email is enabled but no mail server is set (spring.mail.host); nothing sent");
                return;
            }
            Report report = report(progressUpdateId);
            List<String> vendor = db.queryForList("""
                    SELECT u.email FROM progress_update p JOIN app_user u ON u.id = p.user_id
                    WHERE p.id = ? AND u.email IS NOT NULL""", String.class, progressUpdateId);
            if (report == null || vendor.isEmpty()) {
                log.info("No vendor email for progress update {}; approval not announced", progressUpdateId);
                return;
            }
            // queryForList keeps a NULL remark as a null element, which findFirst() would reject.
            String remark = db.queryForList("SELECT review_remark FROM progress_update WHERE id = ?", String.class,
                    progressUpdateId).get(0);
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(from);
            helper.setTo(vendor.get(0));
            helper.setSubject(oneLine("Progress approved: " + report.project() + " - " + report.wbs() + " "
                    + report.task()));
            helper.setText(approvedText(report, remark));
            mailSender.send(message);
        } catch (MessagingException | RuntimeException e) {
            log.warn("Could not email the vendor about approved progress update {}", progressUpdateId, e);
        }
    }

    // ponytail: plain text only, add an HTML template like progress-reported if vendors want branding.
    static String approvedText(Report r, String remark) {
        StringBuilder body = new StringBuilder("Hello ").append(r.vendor()).append(",\n\n")
                .append("Your progress log has been approved by the engineer.\n\n")
                .append("Project: ").append(r.project()).append('\n')
                .append("Task: ").append(r.wbs()).append(' ').append(r.task()).append('\n');
        if (hasQuantity(r)) {
            body.append("Reported: ").append(number(r.doneQty())).append(" of ").append(number(r.qty())).append(' ')
                    .append(r.unit()).append(" (").append(number(r.percent())).append("%)\n");
        }
        if (remark != null && !remark.isBlank()) {
            body.append("Engineer's remark: ").append(remark.strip()).append('\n');
        }
        return body.toString();
    }

    void sendProgressReported(long progressUpdateId) {
        try {
            JavaMailSender mailSender = mail.getIfAvailable();
            if (mailSender == null) {
                log.warn("Email is enabled but no mail server is set (spring.mail.host); nothing sent");
                return;
            }
            Report report = report(progressUpdateId);
            if (report == null) {
                return;
            }
            List<Recipient> engineers = engineerRecipients(report.projectId());
            if (engineers.isEmpty()) {
                log.info("No engineer with an email is mapped to project '{}'; progress update {} not announced",
                        report.project(), progressUpdateId);
            }
            int remindersSent = taskNotifyCountForUpdate(progressUpdateId);
            for (Recipient to : engineers) {
                try {
                    mailSender.send(message(mailSender, to, report, remindersSent));
                } catch (MailException | MessagingException e) {
                    log.warn("Could not email {} about progress update {}", to.email(), progressUpdateId, e);
                }
            }
        } catch (RuntimeException e) {
            log.error("Could not send the notification for progress update {}", progressUpdateId, e);
        }
    }

    record Recipient(String name, String email) {}

    /** Active engineers with an email who are mapped to the project. */
    List<Recipient> engineerRecipients(long projectId) {
        return db.query("""
                SELECT DISTINCT a.name, a.email FROM app_user a JOIN user_project up ON up.user_id = a.id
                WHERE up.project_id = ? AND a.role = 'ENGINEER' AND a.is_active AND a.email IS NOT NULL
                ORDER BY a.email""", (r, i) -> new Recipient(r.getString(1), r.getString(2)), projectId);
    }

    /** Active vendors and engineers with an email who are mapped to the project. */
    List<Recipient> projectMemberRecipients(long projectId) {
        return db.query("""
                SELECT DISTINCT a.name, a.email FROM app_user a JOIN user_project up ON up.user_id = a.id
                WHERE up.project_id = ? AND a.role IN ('VENDOR', 'ENGINEER') AND a.is_active AND a.email IS NOT NULL
                ORDER BY a.email""", (r, i) -> new Recipient(r.getString(1), r.getString(2)), projectId);
    }

    private record DelayedTaskInfo(long id, String project, String wbs, String task, LocalDateTime finish,
            BigDecimal percent) {}

    private record DelayedTaskView(String wbs, String task, String plannedFinish, String delayDays, String percent) {}

    /**
     * Admin delay alert: emails every active vendor and engineer mapped to the project about one or more delayed
     * tasks in a single email, returning how many recipients were reached.
     */
    public int notifyDelayedTasks(long projectId, List<Long> taskIds, String adminName, String note) {
        JavaMailSender mailSender = enabled ? mail.getIfAvailable() : null;
        if (mailSender == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email is not set up on the server");
        }
        if (taskIds == null || taskIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one task must be selected");
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(taskIds.size(), "?"));
        Object[] args = new Object[taskIds.size() + 1];
        args[0] = projectId;
        for (int i = 0; i < taskIds.size(); i++) {
            args[i + 1] = taskIds.get(i);
        }
        List<DelayedTaskInfo> tasks = db.query("""
                SELECT t.id, pr.title, t.wbs, t.name, t.finish, t.percent_complete
                FROM task t JOIN project pr ON pr.id = t.project_id
                WHERE t.project_id = ? AND t.removed_in_import_id IS NULL AND t.id IN (""" + placeholders + ") ORDER BY t.finish ASC, t.mpp_id ASC",
                (r, i) -> new DelayedTaskInfo(r.getLong(1), r.getString(2), r.getString(3), r.getString(4),
                        r.getObject(5, LocalDateTime.class), r.getBigDecimal(6)),
                args);
        if (tasks.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tasks not found");
        }
        List<Recipient> recipients = projectMemberRecipients(projectId);
        if (recipients.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No vendor or engineer with an email is mapped to this project");
        }
        String projectTitle = tasks.get(0).project();
        String subject = oneLine(tasks.size() == 1
                ? "Delayed task alert: " + projectTitle + " - " + tasks.get(0).wbs() + " " + tasks.get(0).task()
                : "Delayed tasks alert (" + tasks.size() + "): " + projectTitle);
        int sent = 0;
        for (Recipient to : recipients) {
            try {
                String html = delayHtml(to.name(), projectTitle, tasks, adminName, note, subject);
                String text = delayText(to.name(), projectTitle, tasks, adminName, note);
                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
                helper.setFrom(from);
                helper.setTo(to.email());
                helper.setSubject(subject);
                helper.setText(text, html);
                mailSender.send(message);
                sent++;
            } catch (MailException | MessagingException e) {
                log.warn("Could not email {} a delay alert for project {}", to.email(), projectId, e);
            }
        }
        if (sent == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The email could not be sent");
        }
        return sent;
    }

    public int notifyDelayedTask(long projectId, long taskId, String adminName, String note) {
        return notifyDelayedTasks(projectId, List.of(taskId), adminName, note);
    }

    private String delayHtml(String recipientName, String projectTitle, List<DelayedTaskInfo> tasks, String admin,
            String note, String subject) {
        LocalDate today = LocalDate.now();
        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
        List<DelayedTaskView> views = tasks.stream().map(info -> {
            long days = info.finish() == null ? 0 : Math.max(0, ChronoUnit.DAYS.between(info.finish().toLocalDate(), today));
            BigDecimal pct = info.percent() == null ? BigDecimal.ZERO : info.percent();
            return new DelayedTaskView(
                    info.wbs(),
                    info.task(),
                    info.finish() == null ? "-" : dateFmt.format(info.finish()),
                    days + (days == 1 ? " day" : " days"),
                    number(pct));
        }).toList();
        Map<String, Object> values = new HashMap<>();
        values.put("subject", subject);
        values.put("appName", appName);
        values.put("recipientName", recipientName);
        values.put("admin", admin);
        values.put("note", note == null || note.isBlank() ? null : note.strip());
        values.put("project", projectTitle);
        values.put("taskCount", views.size());
        values.put("tasks", views);
        Context context = new Context(Locale.ENGLISH);
        context.setVariables(values);
        return templates.process("email/delay-notification", context);
    }

    private static String delayText(String recipientName, String projectTitle, List<DelayedTaskInfo> tasks,
            String admin, String note) {
        LocalDate today = LocalDate.now();
        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
        StringBuilder body = new StringBuilder()
                .append("Dear ").append(recipientName).append(",\n\n")
                .append(admin).append(" sent a delay alert for ").append(tasks.size())
                .append(tasks.size() == 1 ? " task" : " tasks").append(" on the project ")
                .append(projectTitle).append(".\n\n");
        for (DelayedTaskInfo info : tasks) {
            long days = info.finish() == null ? 0 : Math.max(0, ChronoUnit.DAYS.between(info.finish().toLocalDate(), today));
            body.append("- ").append(info.wbs()).append(' ').append(info.task());
            if (info.finish() != null) {
                body.append(" | Planned: ").append(dateFmt.format(info.finish()))
                        .append(" | Delay: ").append(days).append(days == 1 ? " day" : " days");
            }
            body.append(" | Progress: ").append(number(info.percent())).append("%\n");
        }
        if (note != null && !note.isBlank()) {
            body.append("\nNote from ").append(admin).append(": ").append(note.strip()).append('\n');
        }
        body.append("\nPlease open the app to review or update these tasks.");
        return body.toString();
    }

    private int taskNotifyCountForUpdate(long progressUpdateId) {
        Integer count = db.queryForObject(
                "SELECT t.notify_count FROM progress_update p JOIN task t ON t.id = p.task_id WHERE p.id = ?",
                Integer.class, progressUpdateId);
        return count == null ? 0 : count;
    }

    private Report report(long progressUpdateId) {
        return db.query("""
                SELECT p.id, t.project_id, pr.title, u.name, t.wbs, t.name, t.qty, t.unit, p.done_qty,
                       p.percent_complete, p.remark, p.recorded_at
                FROM progress_update p JOIN task t ON t.id = p.task_id JOIN project pr ON pr.id = t.project_id
                     JOIN app_user u ON u.id = p.user_id
                WHERE p.id = ?""",
                (r, i) -> new Report(r.getLong(1), r.getLong(2), r.getString(3), r.getString(4), r.getString(5),
                        r.getString(6), r.getBigDecimal(7), r.getString(8), r.getBigDecimal(9),
                        r.getBigDecimal(10), r.getString(11), r.getObject(12, OffsetDateTime.class)),
                progressUpdateId).stream().findFirst().orElse(null);
    }

    /**
     * Admin nudge: emails every active engineer of the report's project right now (not queued, so the admin sees
     * the outcome) and returns how many were reached. Throws 404, 503 (email off), 409 (no engineer to tell) or
     * 502 (every send failed).
     */
    public int remind(long progressUpdateId, String adminName, String note) {
        JavaMailSender mailSender = enabled ? mail.getIfAvailable() : null;
        if (mailSender == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email is not set up on the server");
        }
        Report report = report(progressUpdateId);
        if (report == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Progress update not found");
        }
        List<Recipient> engineers = engineerRecipients(report.projectId());
        if (engineers.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No engineer with an email is mapped to this project");
        }
        int remindersSent = taskNotifyCountForUpdate(progressUpdateId) + 1;
        int sent = 0;
        for (Recipient to : engineers) {
            try {
                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
                helper.setFrom(from);
                helper.setTo(to.email());
                helper.setSubject(oneLine("Reminder: progress waiting for your review: " + report.project() + " - "
                        + report.wbs() + " " + report.task()));
                helper.setText(reminderText(to.name(), report, adminName, note, remindersSent),
                        reminderHtml(to.name(), report, adminName, note, remindersSent));
                mailSender.send(message);
                sent++;
            } catch (MailException | MessagingException e) {
                log.warn("Could not email {} a reminder about progress update {}", to.email(), progressUpdateId, e);
            }
        }
        if (sent == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The email could not be sent");
        }
        return sent;
    }

    String reminderHtml(String recipientName, Report r, String admin, String note, int remindersSent) {
        boolean hasQty = hasQuantity(r);
        Map<String, Object> values = new HashMap<>();
        values.put("subject", "Reminder: progress waiting for your review");
        values.put("appName", appName);
        values.put("recipientName", recipientName);
        values.put("admin", admin);
        values.put("note", note == null || note.isBlank() ? null : note.strip());
        values.put("project", r.project());
        values.put("vendor", r.vendor());
        values.put("wbs", r.wbs());
        values.put("task", r.task());
        values.put("hasQty", hasQty);
        values.put("done", number(r.doneQty()));
        values.put("total", number(r.qty()));
        values.put("unit", r.unit());
        values.put("percent", number(r.percent()));
        values.put("percentInt", hasQty ? Math.min(100, Math.max(0, r.percent().intValue())) : 0);
        values.put("waiting", waiting(r.recordedAt(), OffsetDateTime.now()));
        values.put("pendingSince", when(r.recordedAt()));
        values.put("remindersSent", remindersSent);
        Context context = new Context(Locale.ENGLISH);
        context.setVariables(values);
        return templates.process("email/progress-reminder", context);
    }

    static String reminderText(String recipientName, Report r, String admin, String note, int remindersSent) {
        StringBuilder body = new StringBuilder()
                .append("Dear ").append(recipientName).append(",\n\n")
                .append(admin).append(" is asking you to review a progress update by ")
                .append(r.vendor()).append(" on the project ").append(r.project()).append(".\n\n")
                .append("Task: ").append(r.wbs()).append(' ').append(r.task()).append('\n');
        if (hasQuantity(r)) {
            body.append("Reported: ").append(number(r.doneQty())).append(" of ").append(number(r.qty())).append(' ')
                    .append(r.unit()).append(" (").append(number(r.percent())).append("%)\n");
        }
        body.append("Pending since: ").append(when(r.recordedAt())).append(" (").append(waiting(r.recordedAt(), OffsetDateTime.now())).append(")\n");
        body.append("Reminders sent: ").append(remindersSent).append('\n');
        if (note != null && !note.isBlank()) {
            body.append("Note from ").append(admin).append(": ").append(note.strip()).append('\n');
        }
        body.append("\nPlease open ").append(appNamePlaceholder()).append(" to approve or reject this update.");
        return body.toString();
    }

    private static String appNamePlaceholder() {
        return "the app";
    }

    /** "less than an hour", "5 hours", "3 days": how long a report has been waiting. */
    static String waiting(OffsetDateTime since, OffsetDateTime now) {
        if (since == null) {
            return "a while";
        }
        long hours = Duration.between(since, now).toHours();
        if (hours < 1) {
            return "less than an hour";
        }
        if (hours < 24) {
            return hours + (hours == 1 ? " hour" : " hours");
        }
        long days = hours / 24;
        return days + (days == 1 ? " day" : " days");
    }

    MimeMessage message(JavaMailSender mailSender, Recipient to, Report report, int remindersSent) throws MessagingException {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom(from);
        helper.setTo(to.email());
        helper.setSubject(subject(report));
        helper.setText(plainText(to.name(), report, remindersSent), html(to.name(), report, remindersSent));
        return message;
    }

    /** Line breaks are removed so nothing a vendor typed can add mail headers. */
    static String subject(Report r) {
        return oneLine("Progress waiting for review: " + r.project() + " - " + r.wbs() + " " + r.task());
    }

    /** The values the template shows. Thymeleaf escapes every one of them, so a vendor's text cannot become markup. */
    String html(String recipientName, Report r, int remindersSent) {
        boolean hasQty = hasQuantity(r);
        Map<String, Object> values = new HashMap<>();
        values.put("subject", subject(r));
        values.put("appName", appName);
        values.put("recipientName", recipientName);
        values.put("project", r.project());
        values.put("vendor", r.vendor());
        values.put("wbs", r.wbs());
        values.put("task", r.task());
        values.put("hasQty", hasQty);
        values.put("done", number(r.doneQty()));
        values.put("total", number(r.qty()));
        values.put("unit", r.unit());
        values.put("percent", number(r.percent()));
        values.put("percentInt", hasQty ? Math.min(100, Math.max(0, r.percent().intValue())) : 0);
        values.put("remark", r.remark() == null || r.remark().isBlank() ? null : r.remark().strip());
        values.put("pendingSince", when(r.recordedAt()));
        values.put("remindersSent", remindersSent);
        Context context = new Context(Locale.ENGLISH);
        context.setVariables(values);
        return templates.process("email/progress-reported", context);
    }

    static String plainText(String recipientName, Report r, int remindersSent) {
        StringBuilder body = new StringBuilder()
                .append("Dear ").append(recipientName).append(",\n\n")
                .append(r.vendor()).append(" reported progress on the project ").append(r.project()).append(".\n\n")
                .append("Task: ").append(r.wbs()).append(' ').append(r.task()).append('\n');
        if (hasQuantity(r)) {
            body.append("Reported: ").append(number(r.doneQty())).append(" of ").append(number(r.qty())).append(' ')
                    .append(r.unit()).append(" (").append(number(r.percent())).append("%)\n");
        }
        body.append("Pending since: ").append(when(r.recordedAt())).append('\n');
        body.append("Reminders sent: ").append(remindersSent).append('\n');
        if (r.remark() != null && !r.remark().isBlank()) {
            body.append("Remark: ").append(r.remark().strip()).append('\n');
        }
        body.append("\nPlease open the app to approve or reject this update.");
        return body.toString();
    }

    private static boolean hasQuantity(Report r) {
        return r.qty() != null && r.qty().signum() > 0;
    }

    /** 1601.000 -> 1,601 and 24.98 -> 24.98. */
    private static String number(BigDecimal value) {
        DecimalFormat format = new DecimalFormat("#,##0.###", DecimalFormatSymbols.getInstance(Locale.ENGLISH));
        return format.format(value == null ? BigDecimal.ZERO : value);
    }

    private static String when(OffsetDateTime time) {
        return time == null ? "" : WHEN.format(time.atZoneSameInstant(ZoneId.systemDefault()));
    }

    private static String oneLine(String text) {
        return text.replaceAll("\\s+", " ").strip();
    }
}
