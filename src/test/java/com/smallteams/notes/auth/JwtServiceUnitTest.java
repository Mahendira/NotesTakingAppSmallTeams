package com.smallteams.notes.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.smallteams.notes.config.JwtProperties;
import com.smallteams.notes.user.User;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

class JwtServiceUnitTest {

    private static final String SECRET = "unit-test-secret-key-with-at-least-32-bytes-1234";

    @Test
    void generatesAndValidatesToken() {
        JwtService jwtService = new JwtService(new JwtProperties(SECRET, "test-iss", "test-aud", 300));
        User user = User.createLocal("alice@example.com", "hash", "Alice", null);

        String token = jwtService.generateToken(user);
        UserPrincipal principal = jwtService.parseAndValidate(token);

        assertThat(principal.userId()).isEqualTo(user.getId());
        assertThat(principal.email()).isEqualTo("alice@example.com");
    }

    @Test
    void rejectsExpiredToken() {
        JwtService expiredIssuer = new JwtService(new JwtProperties(SECRET, "test-iss", "test-aud", -10));
        User user = User.createLocal("alice@example.com", "hash", "Alice", null);

        String token = expiredIssuer.generateToken(user);

        assertThatThrownBy(() -> expiredIssuer.parseAndValidate(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsWrongIssuerOrAudienceOrSignature() {
        JwtService issuerA = new JwtService(new JwtProperties(SECRET, "iss-a", "aud-a", 300));
        JwtService issuerB = new JwtService(new JwtProperties(SECRET, "iss-b", "aud-a", 300));
        JwtService audB = new JwtService(new JwtProperties(SECRET, "iss-a", "aud-b", 300));
        JwtService otherSecret = new JwtService(
                new JwtProperties("different-secret-key-with-at-least-32-bytes-99", "iss-a", "aud-a", 300));
        User user = User.createLocal("alice@example.com", "hash", "Alice", null);

        String token = issuerA.generateToken(user);

        assertThatThrownBy(() -> issuerB.parseAndValidate(token)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> audB.parseAndValidate(token)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> otherSecret.parseAndValidate(token)).isInstanceOf(JwtException.class);
    }
}
