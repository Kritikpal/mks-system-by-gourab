package com.dam;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
        Runnable job = () -> sendProgressReported(progressUpdateId);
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
            List<String> engineers = engineerEmails(report.projectId());
            if (engineers.isEmpty()) {
                log.info("No engineer with an email is mapped to project '{}'; progress update {} not announced",
                        report.project(), progressUpdateId);
            }
            for (String to : engineers) {
                try {
                    mailSender.send(message(mailSender, to, report));
                } catch (MailException | MessagingException e) {
                    log.warn("Could not email {} about progress update {}", to, progressUpdateId, e);
                }
            }
        } catch (RuntimeException e) {
            log.error("Could not send the notification for progress update {}", progressUpdateId, e);
        }
    }

    /** Active engineers with an email who are mapped to the project. */
    List<String> engineerEmails(long projectId) {
        return db.queryForList("""
                SELECT DISTINCT a.email FROM app_user a JOIN user_project up ON up.user_id = a.id
                WHERE up.project_id = ? AND a.role = 'ENGINEER' AND a.is_active AND a.email IS NOT NULL
                ORDER BY a.email""", String.class, projectId);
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

    MimeMessage message(JavaMailSender mailSender, String to, Report report) throws MessagingException {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom(from);
        helper.setTo(to);
        helper.setSubject(subject(report));
        helper.setText(plainText(report), html(report));
        return message;
    }

    /** Line breaks are removed so nothing a vendor typed can add mail headers. */
    static String subject(Report r) {
        return oneLine("Progress waiting for review: " + r.project() + " - " + r.wbs() + " " + r.task());
    }

    /** The values the template shows. Thymeleaf escapes every one of them, so a vendor's text cannot become markup. */
    String html(Report r) {
        boolean hasQty = hasQuantity(r);
        Map<String, Object> values = new HashMap<>();
        values.put("subject", subject(r));
        values.put("appName", appName);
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
        values.put("updateId", r.id());
        values.put("reportedAt", when(r.recordedAt()));
        Context context = new Context(Locale.ENGLISH);
        context.setVariables(values);
        return templates.process("email/progress-reported", context);
    }

    static String plainText(Report r) {
        StringBuilder body = new StringBuilder()
                .append(r.vendor()).append(" reported progress on the project ").append(r.project()).append(".\n\n")
                .append("Task: ").append(r.wbs()).append(' ').append(r.task()).append('\n');
        if (hasQuantity(r)) {
            body.append("Done: ").append(number(r.doneQty())).append(" of ").append(number(r.qty())).append(' ')
                    .append(r.unit()).append(" (").append(number(r.percent())).append("%)\n");
        }
        if (r.remark() != null && !r.remark().isBlank()) {
            body.append("Remark: ").append(r.remark().strip()).append('\n');
        }
        body.append("\nPlease open the app to approve or reject progress update ").append(r.id()).append('.');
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
