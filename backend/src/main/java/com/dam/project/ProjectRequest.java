package com.dam.project;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * The finish date is not typed: it is the latest task finish. A null status keeps the current one (PLANNING for a new project).
 * Contract fields are optional: agreementNo as written on the agreement, and the two amounts in crore. startDate is the start of the work, which is also the date of commencement.
 */
public record ProjectRequest(@NotBlank @Size(max = 200) String title, LocalDateTime startDate,
        @Pattern(regexp = "PLANNING|ACTIVE|ON_HOLD|COMPLETED") String status,
        @Size(max = 200) String agreementNo,
        @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal agreementAmountCr,
        @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal executedAmountCr) {}
