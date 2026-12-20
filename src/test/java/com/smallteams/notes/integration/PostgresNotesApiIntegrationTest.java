package com.smallteams.notes.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.smallteams.notes.auth.JwtService;
import com.smallteams.notes.config.JwtProperties;
import com.smallteams.notes.user.User;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PostgresNotesApiIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("notesdb_test")
            .withUsername("notes_test")
            .withPassword("notes_test");

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("app.ai.provider", () -> "stub");
        registry.add("app.jwt.secret", () -> "pg-integration-test-jwt-secret-key-at-least-32-bytes");
        registry.add("app.jwt.issuer", () -> "notes-taking-api-it");
        registry.add("app.jwt.audience", () -> "notes-taking-clients-it");
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void healthEndpointIsAccessibleWithoutAuth() {
        ResponseEntity<JsonNode> response = restTemplate.getForEntity("/actuator/health", JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().path("status").asText()).isEqualTo("UP");
    }

    @Test
    void anonymousAndInvalidOrExpiredJwtRequestsAreRejectedWith401() {
        ResponseEntity<JsonNode> anonMe = restTemplate.getForEntity("/api/users/me", JsonNode.class);
        assertThat(anonMe.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<JsonNode> anonNotes = restTemplate.getForEntity("/api/notes", JsonNode.class);
        assertThat(anonNotes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        HttpHeaders invalidHeaders = bearerHeaders("not.a.valid.jwt");
        ResponseEntity<JsonNode> invalidResp = restTemplate.exchange(
                "/api/notes", HttpMethod.GET, new HttpEntity<>(invalidHeaders), JsonNode.class);
        assertThat(invalidResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        JwtService expiredJwtService = new JwtService(new JwtProperties(
                "pg-integration-test-jwt-secret-key-at-least-32-bytes",
                "notes-taking-api-it",
                "notes-taking-clients-it",
                -60));
        String expiredToken = expiredJwtService.generateToken(
                User.createLocal("expired@team.dev", "hash", "Expired", null));
        ResponseEntity<JsonNode> expiredResp = restTemplate.exchange(
                "/api/notes", HttpMethod.GET, new HttpEntity<>(bearerHeaders(expiredToken)), JsonNode.class);
        assertThat(expiredResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void fullCrudPaginationAndTwoUserOwnershipIsolationOnPostgreSql() {
        // Register two independent users in the SAME team to verify team membership does NOT grant note access
        JsonNode aliceAuth = register("alice.pg@team.dev", "StrongPass!2026", "Alice", "AlphaTeam");
        String aliceToken = aliceAuth.path("accessToken").asText();
        String aliceId = aliceAuth.path("user").path("id").asText();

        JsonNode bobAuth = register("bob.pg@team.dev", "StrongPass!2026", "Bob", "AlphaTeam");
        String bobToken = bobAuth.path("accessToken").asText();
        String bobId = bobAuth.path("user").path("id").asText();

        // Login check
        ResponseEntity<JsonNode> loginResp = restTemplate.postForEntity(
                "/api/auth/login",
                Map.of("email", "alice.pg@team.dev", "password", "StrongPass!2026"),
                JsonNode.class);
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(loginResp.getBody().path("accessToken").asText()).isNotBlank();

        // /api/users/me
        ResponseEntity<JsonNode> meResp = restTemplate.exchange(
                "/api/users/me", HttpMethod.GET, new HttpEntity<>(bearerHeaders(aliceToken)), JsonNode.class);
        assertThat(meResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(meResp.getBody().path("email").asText()).isEqualTo("alice.pg@team.dev");
        assertThat(meResp.getBody().path("teamName").asText()).isEqualTo("AlphaTeam");

        // Forged ownerId in payload must be ignored — server assigns Alice's ID
        Map<String, Object> forgedPayload = Map.of(
                "title", "Alice Secret Note",
                "content", "Confidential architecture roadmap for Q1.",
                "ownerId", bobId);
        ResponseEntity<JsonNode> createResp = restTemplate.exchange(
                "/api/notes",
                HttpMethod.POST,
                new HttpEntity<>(forgedPayload, bearerHeaders(aliceToken)),
                JsonNode.class);
        assertThat(createResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String noteId = createResp.getBody().path("id").asText();
        assertThat(createResp.getBody().path("ownerId").asText()).isEqualTo(aliceId);

        // Alice can retrieve, update, list, and summarize her note
        ResponseEntity<JsonNode> getOwn = restTemplate.exchange(
                "/api/notes/" + noteId, HttpMethod.GET, new HttpEntity<>(bearerHeaders(aliceToken)), JsonNode.class);
        assertThat(getOwn.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(getOwn.getBody().path("title").asText()).isEqualTo("Alice Secret Note");

        ResponseEntity<JsonNode> updateOwn = restTemplate.exchange(
                "/api/notes/" + noteId,
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("title", "Alice Updated", "content", "Updated private content."), bearerHeaders(aliceToken)),
                JsonNode.class);
        assertThat(updateOwn.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updateOwn.getBody().path("title").asText()).isEqualTo("Alice Updated");

        ResponseEntity<JsonNode> summarizeOwn = restTemplate.exchange(
                "/api/notes/" + noteId + "/summarize",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(aliceToken)),
                JsonNode.class);
        assertThat(summarizeOwn.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(summarizeOwn.getBody().path("summary").asText()).contains("Alice Updated");

        // Bob (even on the same team) CANNOT read, update, summarize, or delete Alice's note (404 IDOR protection)
        ResponseEntity<JsonNode> bobGet = restTemplate.exchange(
                "/api/notes/" + noteId, HttpMethod.GET, new HttpEntity<>(bearerHeaders(bobToken)), JsonNode.class);
        assertThat(bobGet.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<JsonNode> bobPut = restTemplate.exchange(
                "/api/notes/" + noteId,
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("title", "Hijacked", "content", "Hijacked"), bearerHeaders(bobToken)),
                JsonNode.class);
        assertThat(bobPut.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<JsonNode> bobSummarize = restTemplate.exchange(
                "/api/notes/" + noteId + "/summarize",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(bobToken)),
                JsonNode.class);
        assertThat(bobSummarize.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<JsonNode> bobDelete = restTemplate.exchange(
                "/api/notes/" + noteId, HttpMethod.DELETE, new HttpEntity<>(bearerHeaders(bobToken)), JsonNode.class);
        assertThat(bobDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // Bob's list must be empty
        ResponseEntity<JsonNode> bobList = restTemplate.exchange(
                "/api/notes?page=0&size=10", HttpMethod.GET, new HttpEntity<>(bearerHeaders(bobToken)), JsonNode.class);
        assertThat(bobList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bobList.getBody().path("totalElements").asInt()).isZero();

        // Alice deletes her own note
        ResponseEntity<Void> aliceDelete = restTemplate.exchange(
                "/api/notes/" + noteId, HttpMethod.DELETE, new HttpEntity<>(bearerHeaders(aliceToken)), Void.class);
        assertThat(aliceDelete.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<JsonNode> afterDelete = restTemplate.exchange(
                "/api/notes/" + noteId, HttpMethod.GET, new HttpEntity<>(bearerHeaders(aliceToken)), JsonNode.class);
        assertThat(afterDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private JsonNode register(String email, String password, String displayName, String teamName) {
        ResponseEntity<JsonNode> response = restTemplate.postForEntity(
                "/api/auth/register",
                Map.of(
                        "email", email,
                        "password", password,
                        "displayName", displayName,
                        "teamName", teamName),
                JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(UUID.fromString(response.getBody().path("user").path("id").asText())).isNotNull();
        return response.getBody();
    }

    private HttpHeaders bearerHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return headers;
    }
}
