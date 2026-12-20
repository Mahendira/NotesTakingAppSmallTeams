package com.smallteams.notes.auth;

import java.security.Principal;
import java.util.UUID;

public record UserPrincipal(UUID userId, String email) implements Principal {
    @Override
    public String getName() {
        return userId.toString();
    }
}
