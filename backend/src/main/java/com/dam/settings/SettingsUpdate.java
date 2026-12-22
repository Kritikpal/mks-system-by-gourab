package com.dam.settings;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalTime;

/** Replaces every setting. sendTime is India Standard Time, for example "09:00". */
public record SettingsUpdate(@NotNull Boolean emailEnabled, @NotNull @Min(0) @Max(365) Integer delayAfterDays,
        @NotNull Boolean notifyVendor, @NotNull Boolean notifyEngineers, @NotNull Boolean notifyAdmins,
        @NotNull @Min(1) @Max(365) Integer repeatEveryDays, @NotNull @Min(1) @Max(100) Integer maxAlertsPerTask,
        @NotNull LocalTime sendTime) {}
