package com.dam.settings;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalTime;
import java.time.OffsetDateTime;

/** The email and delay alert rules, which apply to every project. updatedBy and updatedAt are null until first saved. */
public record Settings(boolean emailEnabled, int delayAfterDays, boolean notifyVendor, boolean notifyEngineers,
        boolean notifyAdmins, int repeatEveryDays, int maxAlertsPerTask,
        @JsonFormat(pattern = "HH:mm") LocalTime sendTime, String updatedBy, OffsetDateTime updatedAt) {}
