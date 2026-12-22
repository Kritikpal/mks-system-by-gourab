package com.dam.progress;

/** An uploaded attachment as stored. */
public record StoredFile(String fileName, byte[] bytes) {}
