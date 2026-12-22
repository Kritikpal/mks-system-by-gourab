package com.dam.common;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Dates and the alert sending time are India Standard Time, whatever time zone the server runs in. */
public final class IndiaTime {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private IndiaTime() {}

    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    public static LocalDateTime now() {
        return LocalDateTime.now(ZONE);
    }
}
