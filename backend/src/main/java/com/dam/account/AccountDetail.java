package com.dam.account;

import java.util.List;

public record AccountDetail(long id, String name, String email, String phone, boolean active,
        List<AssignedProject> projects) {}
