package com.dam.task;

/** Who works on a task: a vendor and an engineer of the project's team. Null clears either one. */
public record TaskAssign(Long vendorId, Long engineerId) {}
