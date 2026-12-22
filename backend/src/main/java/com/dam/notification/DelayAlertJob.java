package com.dam.notification;

import com.dam.notification.EmailNotifier.Recipient;
import com.dam.notification.NotificationRepository.DueTask;
import com.dam.settings.Settings;
import com.dam.settings.SettingsRepository;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** The automatic delay alerts: once a day, each person gets one email per project listing the late tasks they act on. */
@Component
class DelayAlertJob {

    private static final Logger log = LoggerFactory.getLogger(DelayAlertJob.class);
    private static final String SENDER = "Automatic alert";

    private final SettingsRepository settings;
    private final NotificationRepository data;
    private final EmailNotifier notifier;
    private final TransactionTemplate transaction;

    private record Plan(Settings rules, List<DueTask> due) {}

    DelayAlertJob(SettingsRepository settings, NotificationRepository data, EmailNotifier notifier,
            TransactionTemplate transaction) {
        this.settings = settings;
        this.data = data;
        this.notifier = notifier;
        this.transaction = transaction;
    }

    /** Does nothing unless the day's alerts are due at this moment (India Standard Time). */
    void run(LocalDateTime now) {
        if (!notifier.isSetUp()) {
            return;
        }
        // One transaction: if reading the tasks fails, the day is not used up and the next minute tries again.
        Plan plan = transaction.execute(status -> {
            if (!settings.claimDailyRun(now)) {
                return null;
            }
            Settings rules = settings.get();
            return new Plan(rules, data.dueForAlert(rules, now.toLocalDate()));
        });
        if (plan == null) {
            return;
        }
        plan.due().stream().collect(Collectors.groupingBy(DueTask::projectId)).forEach((project, due) -> {
            try {
                alertProject(project, due, plan.rules());
            } catch (RuntimeException e) {
                // The other projects still get theirs; what was not recorded is due again tomorrow.
                log.error("Could not send all delay alerts of project {}", project, e);
            }
        });
    }

    private void alertProject(long projectId, List<DueTask> due, Settings rules) {
        Map<Long, Integer> reached = new HashMap<>();
        try {
            sendToEveryone(projectId, due, rules, reached);
        } finally {
            // Even after a failure: whoever was emailed must not be emailed again tomorrow.
            reached.forEach((task, people) -> data.recordAutomatic(task, SENDER, people));
        }
        log.info("Delay alerts for project {}: {} of {} late tasks announced", projectId, reached.size(), due.size());
    }

    private void sendToEveryone(long projectId, List<DueTask> due, Settings rules, Map<Long, Integer> reached) {
        if (rules.notifyVendor()) {
            due.stream().filter(t -> t.vendorId() != null).collect(Collectors.groupingBy(DueTask::vendorId))
                    .forEach((vendor, own) -> data.memberRecipient(projectId, vendor)
                            .ifPresent(to -> send(projectId, to, own, reached)));
        }
        if (rules.notifyEngineers()) {
            data.engineerRecipients(projectId).forEach(to -> send(projectId, to, due, reached));
        }
        if (rules.notifyAdmins()) {
            data.adminRecipients().forEach(to -> send(projectId, to, due, reached));
        }
    }

    private void send(long projectId, Recipient to, List<DueTask> tasks, Map<Long, Integer> reached) {
        List<Long> ids = tasks.stream().map(DueTask::id).toList();
        if (notifier.sendDelayAlert(projectId, ids, to)) {
            ids.forEach(id -> reached.merge(id, 1, Integer::sum));
        }
    }
}
