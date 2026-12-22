package com.dam.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.mail.Message.RecipientType;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.thymeleaf.TemplateEngine;

/** Runs against the configured database; every change is rolled back. No real email is sent. */
@SpringBootTest
@Transactional
class EmailNotifierTest {

    @Autowired JdbcTemplate db;
    @Autowired TemplateEngine templates;
    @Autowired com.dam.settings.SettingsRepository settings;

    private long insert(String sql, Object... args) {
        return db.queryForObject(sql + " RETURNING id", Long.class, args);
    }

    private long user(String name, String role, String email, boolean active) {
        return insert("INSERT INTO app_user (name, email, password_hash, role, is_active) VALUES (?, ?, 'x', ?, ?)",
                name, email, role, active);
    }

    private EmailNotifier notifier(JavaMailSender sender, boolean enabled) {
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        return new EmailNotifier(new NotificationRepository(org.springframework.jdbc.core.simple.JdbcClient.create(db)), provider, templates, settings, enabled, "dam@example.com", "Prabaha");
    }

    private static JavaMailSender mailSender() throws MessagingException {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenAnswer(call -> new MimeMessage((Session) null));
        return sender;
    }

    private static String to(MimeMessage message) {
        try {
            return message.getRecipients(RecipientType.TO)[0].toString();
        } catch (MessagingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The text of each part of the email, by content type: "text/plain" and "text/html". */
    private static Map<String, String> parts(Part part) throws Exception {
        Map<String, String> found = new HashMap<>();
        Object content = part.getContent();
        if (content instanceof Multipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                found.putAll(parts(multipart.getBodyPart(i)));
            }
        } else {
            // A message that was never sent has no headers yet, so the type is read from the data handler.
            String type = part.getDataHandler().getContentType().toLowerCase();
            found.put(type.startsWith("text/html") ? "text/html" : "text/plain", (String) content);
        }
        return found;
    }

    /** A project with a vendor, a mapped engineer, a second mapped engineer, an inactive one and an outsider. */
    private long seededReport(String remark) {
        long project = insert("INSERT INTO project (title) VALUES ('Daya')");
        long vendor = user("Vendor Vik", "VENDOR", "vendor@example.com", true);
        for (long mapped : List.of(vendor, user("E1", "ENGINEER", "e1@example.com", true),
                user("E2", "ENGINEER", "e2@example.com", true),
                user("Gone", "ENGINEER", "gone@example.com", false))) {
            db.update("INSERT INTO user_project VALUES (?, ?)", mapped, project);
        }
        user("Outsider", "ENGINEER", "outsider@example.com", true);
        long task = insert("""
                INSERT INTO task (project_id, wbs, outline_level, name, qty, unit)
                VALUES (?, '2.1.1', 3, 'Sheet pile', 1601, 'Sqmts')""", project);
        return insert("""
                INSERT INTO progress_update (user_id, task_id, done_qty, percent_complete, remark, recorded_at)
                VALUES ((SELECT id FROM app_user WHERE email = 'vendor@example.com'), ?, 400, 24.98, ?, now())""",
                task, remark);
    }

    private static EmailNotifier.Report report(BigDecimal qty, BigDecimal done, BigDecimal percent, String remark) {
        return new EmailNotifier.Report(7, 1, "Proj", "Vik", "1.1", "Survey", qty, "Cum", done, percent, remark,
                OffsetDateTime.now());
    }

    @Test
    void emailsEveryActiveEngineerOfTheProjectWithHtmlAndPlainText() throws Exception {
        JavaMailSender sender = mailSender();
        long update = seededReport("Piling done on the left bay");

        notifier(sender, true).sendProgressReported(update);

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender, times(2)).send(sent.capture());
        assertEquals(List.of("e1@example.com", "e2@example.com"), sent.getAllValues().stream().map(EmailNotifierTest::to).toList());
        MimeMessage first = sent.getAllValues().get(0);
        assertEquals("dam@example.com", first.getFrom()[0].toString());
        assertEquals("Progress waiting for review: Daya - 2.1.1 Sheet pile", first.getSubject());

        Map<String, String> body = parts(first);
        String text = body.get("text/plain");
        assertTrue(text.contains("Vendor Vik reported progress on the project Daya."), text);
        assertTrue(text.contains("Reported: 400 of 1,601 Sqmts (24.98%)"), text);
        assertTrue(text.contains("Remark: Piling done on the left bay"), text);

        String html = body.get("text/html");
        assertTrue(html.contains("Vendor Vik"), html);
        assertTrue(html.contains("Sheet pile"), html);
        assertTrue(html.contains("24.98%"), html);
        assertTrue(html.contains("400") && html.contains("1,601 Sqmts"), html);
        assertTrue(html.contains("Piling done on the left bay"), html);
        assertTrue(html.contains("width=\"24%\"") && html.contains("width=\"76%\""), "progress bar widths");
    }

    @Test
    void approvalEmailGoesToTheVendorEvenWithoutAReviewRemark() throws Exception {
        JavaMailSender sender = mailSender();
        long update = seededReport(null); // review_remark is NULL: the engineer approved without a remark

        notifier(sender, true).sendProgressApproved(update);

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(sent.capture());
        assertEquals("vendor@example.com", to(sent.getValue()));
        assertEquals("Progress approved: Daya - 2.1.1 Sheet pile", sent.getValue().getSubject());
        assertTrue(((String) sent.getValue().getContent()).contains("approved"));
    }

    @Test
    void oneBadAddressDoesNotStopTheOthers() throws Exception {
        JavaMailSender sender = mailSender();
        doThrow(new MailSendException("rejected")).when(sender)
                .send(ArgumentMatchers.<MimeMessage>argThat(m -> to(m).equals("e1@example.com")));
        long update = seededReport(null);

        notifier(sender, true).sendProgressReported(update);

        verify(sender, times(2)).send(any(MimeMessage.class));
    }

    @Test
    void doesNothingWhenOffOrWithoutAMailServer() throws Exception {
        JavaMailSender sender = mailSender();
        long update = seededReport(null);

        notifier(sender, false).progressReported(update);
        notifier(null, true).sendProgressReported(update);

        verifyNoInteractions(sender);
    }

    @Test
    void htmlEscapesWhatAVendorTypedAndShowsNoQuantityLineWhenThereIsNone() {
        EmailNotifier.Report noQty = report(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                "<script>alert(1)</script> & more");

        String html = notifier(null, true).html("Er. Test", noQty, 0);

        assertFalse(html.contains("<script>"), html);
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt; &amp; more"), html);
        assertTrue(html.contains("This task has no quantity in the schedule."), html);
        assertFalse(html.contains("width=\"0%\""), html);
        assertFalse(EmailNotifier.plainText("Er. Test", noQty, 0).contains("Done:"));
    }

    @Test
    void progressBarIsFullAtOneHundredPercentAndSubjectStaysOnOneLine() {
        EmailNotifier.Report full = new EmailNotifier.Report(7, 1, "Proj", "Vik", "1.1", "Survey\r\nBcc: x@evil.com",
                BigDecimal.TEN, "Cum", BigDecimal.TEN, new BigDecimal("100.00"), null, OffsetDateTime.now());

        String html = notifier(null, true).html("Er. Test", full, 0);

        assertTrue(html.contains("width=\"100%\""), html);
        assertFalse(html.contains("This task has no quantity"), html);
        assertFalse(EmailNotifier.subject(full).contains("\n") || EmailNotifier.subject(full).contains("\r"));
    }

    @Test
    void reminderGoesToEveryActiveEngineerAndSaysWhoAskedAndWhy() throws Exception {
        JavaMailSender sender = mailSender();
        long update = seededReport("Piling done on the left bay");

        int sent = notifier(sender, true).remind(update, "Admin Asha", "Please look at this today");

        assertEquals(2, sent);
        ArgumentCaptor<MimeMessage> mails = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender, times(2)).send(mails.capture());
        assertEquals(List.of("e1@example.com", "e2@example.com"),
                mails.getAllValues().stream().map(EmailNotifierTest::to).toList());
        MimeMessage first = mails.getAllValues().get(0);
        assertEquals("Reminder: progress waiting for your review: Daya - 2.1.1 Sheet pile", first.getSubject());
        Map<String, String> body = parts(first);
        String html = body.get("text/html");
        assertTrue(html.contains("Admin Asha"), html);
        assertTrue(html.contains("Please look at this today"), html);
        assertTrue(html.contains("Sheet pile") && html.contains("Vendor Vik"), html);
        assertTrue(html.contains("24.98%"), html);
        String text = body.get("text/plain");
        assertTrue(text.contains("Admin Asha"), text);
        assertTrue(text.contains("Please look at this today"), text);
        assertTrue(text.contains("Sheet pile"), text);
    }

    @Test
    void reminderSaysClearlyWhyNothingWasSent() throws Exception {
        long update = seededReport(null);

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
                assertThrows(com.dam.common.ApiException.class, () -> notifier(mailSender(), false).remind(update, "A", null))
                        .status());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
                assertThrows(com.dam.common.ApiException.class, () -> notifier(null, true).remind(update, "A", null))
                        .status());

        JavaMailSender failing = mailSender();
        doThrow(new MailSendException("rejected")).when(failing).send(any(MimeMessage.class));
        assertEquals(HttpStatus.BAD_GATEWAY,
                assertThrows(com.dam.common.ApiException.class, () -> notifier(failing, true).remind(update, "A", null))
                        .status());

        db.update("DELETE FROM user_project WHERE user_id IN (SELECT id FROM app_user WHERE role = 'ENGINEER')");
        assertEquals(HttpStatus.CONFLICT,
                assertThrows(com.dam.common.ApiException.class, () -> notifier(mailSender(), true).remind(update, "A", null))
                        .status());
    }

    @Test
    void reminderEscapesTheAdminNoteAndWaitingTimeReadsNaturally() {
        EmailNotifier.Report r = report(BigDecimal.TEN, BigDecimal.ONE, BigDecimal.TEN, null);

        String html = notifier(null, true).reminderHtml("Er. Test", r, "A<b>", "<script>x</script>", 0);

        assertFalse(html.contains("<script>") || html.contains("<b>"), html);
        assertTrue(html.contains("&lt;script&gt;x&lt;/script&gt;"), html);
        OffsetDateTime now = OffsetDateTime.now();
        assertEquals("less than an hour", EmailNotifier.waiting(now.minusMinutes(20), now));
        assertEquals("1 hour", EmailNotifier.waiting(now.minusMinutes(70), now));
        assertEquals("5 hours", EmailNotifier.waiting(now.minusHours(5), now));
        assertEquals("3 days", EmailNotifier.waiting(now.minusDays(3), now));
        assertEquals("1 day", EmailNotifier.waiting(now.minusHours(30), now));
    }
}
