package com.fabiankevin.app.web.util;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Optional;
import java.util.UUID;

/**
 * Utility for extracting common claims from JWT authentication tokens.
 */
public final class JwtTokenUtil {

    private JwtTokenUtil() {
        // utility class
    }

    /**
     * JWT claim name for the user device identifier.
     */
    public static final String USER_DEVICE_CLAIM = "userDeviceId";

    /**
     * Extracts the user ID from the JWT subject claim.
     */
    public static UUID getUserId(JwtAuthenticationToken token) {
        return Optional.ofNullable(token.getToken().getSubject())
                .map(UUID::fromString)
                .orElseThrow(() -> new IllegalStateException("JWT subject is missing"));
    }

    /**
     * Extracts the user device identifier from the JWT custom claim.
     */
    public static String getUserDevice(JwtAuthenticationToken token) {
        return token.getToken().getClaimAsString(USER_DEVICE_CLAIM);
    }
}