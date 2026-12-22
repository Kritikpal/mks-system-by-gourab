package com.dam.account;

/** The signed-in user as shown to the app. */
public record UserProfile(long id, String name, String email, String phone, String role) {}
