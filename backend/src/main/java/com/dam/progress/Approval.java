package com.dam.progress;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** approvedQty is the quantity to approve out of the reported one; null approves all of it. */
public record Approval(@DecimalMin("0") @Digits(integer = 11, fraction = 3) BigDecimal approvedQty,
        @Size(max = 1000) String remark) {}
