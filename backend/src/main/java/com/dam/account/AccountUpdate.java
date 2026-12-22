package com.dam.account;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Replaces name, email and phone. A null password or active keeps the current value. */
public record AccountUpdate(@NotBlank @Size(max = 100) String name, @Email @Size(max = 254) String email,
        @Pattern(regexp = AccountService.PHONE) String phone, @Size(min = 8, max = 72) String password,
        Boolean active) {}
