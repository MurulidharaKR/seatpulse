package com.seatpulse.auth;

import com.seatpulse.user.Role;

public record AuthResponse(
        String accessToken,
        String tokenType,
        Long userId,
        String email,
        Role role
) {}