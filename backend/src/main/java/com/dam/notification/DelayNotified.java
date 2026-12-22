package com.dam.notification;

import java.time.OffsetDateTime;

public record DelayNotified(int sent, OffsetDateTime notifiedAt) {}
