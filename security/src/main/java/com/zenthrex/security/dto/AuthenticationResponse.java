package com.zenthrex.security.dto;


import com.zenthrex.core.entites.user.Account;

public record AuthenticationResponse(String accessToken, String refreshToken, Account account) {}
