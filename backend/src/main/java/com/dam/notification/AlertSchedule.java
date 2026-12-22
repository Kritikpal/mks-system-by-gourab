package com.dam.notification;

import com.dam.common.IndiaTime;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Checks every minute whether the day's alerts are due; the sending time is a setting, so it cannot be a fixed cron. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.alerts.enabled", matchIfMissing = true)
class AlertSchedule {

    private final DelayAlertJob job;

    AlertSchedule(DelayAlertJob job) {
        this.job = job;
    }

    @Scheduled(cron = "0 * * * * *")
    void everyMinute() {
        job.run(IndiaTime.now());
    }
}
