package com.smallteams.notes.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.smallteams.notes.auth.GoogleOidcUserService;
import com.smallteams.notes.auth.JwtService;
import com.smallteams.notes.config.JwtProperties;
import com.smallteams.notes.user.User;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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

    @Autowired
    private GoogleOidcUserService googleOidcUserService;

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

    @Test
    void concurrentRegistrationWithSameEmailReturnsOne201AndRemaining409OnPostgreSql() throws Exception {
        int threads = 6;
        String sharedEmail = "concurrent.email." + UUID.randomUUID() + "@team.dev";
        CountDownLatch startGate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<ResponseEntity<JsonNode>>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                int idx = i;
                futures.add(pool.submit(() -> {
                    startGate.await();
                    return restTemplate.postForEntity(
                            "/api/auth/register",
                            Map.of(
                                    "email", sharedEmail,
                                    "password", "StrongPass!2026",
                                    "displayName", "User " + idx),
                            JsonNode.class);
                }));
            }
            startGate.countDown();

            List<HttpStatus> statuses = new ArrayList<>();
            for (Future<ResponseEntity<JsonNode>> future : futures) {
                statuses.add(HttpStatus.valueOf(future.get().getStatusCode().value()));
            }
            assertThat(statuses.stream().filter(s -> s == HttpStatus.CREATED).count()).isEqualTo(1);
            assertThat(statuses.stream().filter(s -> s == HttpStatus.CONFLICT).count()).isEqualTo(threads - 1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentRegistrationForSameNewTeamWithDifferentCasesAllSucceedAndShareTeamOnPostgreSql() throws Exception {
        String baseTeam = "RaceTeam-" + UUID.randomUUID().toString().substring(0, 8);
        List<String> variants = List.of(
                baseTeam,
                baseTeam.toLowerCase(),
                baseTeam.toUpperCase(),
                "  " + baseTeam + "  ",
                baseTeam.toLowerCase(),
                baseTeam.toUpperCase());
        CountDownLatch startGate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(variants.size());
        try {
            List<Future<ResponseEntity<JsonNode>>> futures = new ArrayList<>();
            for (int i = 0; i < variants.size(); i++) {
                int idx = i;
                String teamVariant = variants.get(i);
                futures.add(pool.submit(() -> {
                    startGate.await();
                    return restTemplate.postForEntity(
                            "/api/auth/register",
                            Map.of(
                                    "email", "team.race." + idx + "." + UUID.randomUUID() + "@team.dev",
                                    "password", "StrongPass!2026",
                                    "displayName", "Member " + idx,
                                    "teamName", teamVariant),
                            JsonNode.class);
                }));
            }
            startGate.countDown();

            Set<String> teamIds = new java.util.HashSet<>();
            for (Future<ResponseEntity<JsonNode>> future : futures) {
                ResponseEntity<JsonNode> resp = future.get();
                assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                teamIds.add(resp.getBody().path("user").path("teamId").asText());
            }
            assertThat(teamIds).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentGoogleProvisioningForSameIdentityRecoversExistingUserOnPostgreSql() throws Exception {
        int threads = 6;
        String issuer = "https://accounts.google.com";
        String subject = "google-sub-" + UUID.randomUUID();
        String email = "google.race." + UUID.randomUUID() + "@gmail.com";
        CountDownLatch startGate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<User>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    startGate.await();
                    return googleOidcUserService.resolveOrProvisionGoogleUser(
                            issuer, subject, email, true, "Google Racer");
                }));
            }
            startGate.countDown();

            Set<UUID> userIds = new java.util.HashSet<>();
            for (Future<User> future : futures) {
                userIds.add(future.get().getId());
            }
            assertThat(userIds).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void teamVisibilityAndPerUserSharingWorkEndToEndOnPostgreSql() {
        String teamAlpha = "ShareAlpha-" + UUID.randomUUID().toString().substring(0, 8);
        String teamBeta = "ShareBeta-" + UUID.randomUUID().toString().substring(0, 8);

        JsonNode ownerAuth = register("owner." + UUID.randomUUID() + "@team.dev", "StrongPass!2026", "Owner", teamAlpha);
        String ownerToken = ownerAuth.path("accessToken").asText();

        JsonNode teammateAuth = register("mate." + UUID.randomUUID() + "@team.dev", "StrongPass!2026", "Teammate", teamAlpha);
        String teammateToken = teammateAuth.path("accessToken").asText();

        String outsiderEmail = "outsider." + UUID.randomUUID() + "@team.dev";
        JsonNode outsiderAuth = register(outsiderEmail, "StrongPass!2026", "Outsider", teamBeta);
        String outsiderToken = outsiderAuth.path("accessToken").asText();
        String outsiderId = outsiderAuth.path("user").path("id").asText();

        // 1. Default note is PRIVATE — invisible to both teammate and outsider
        ResponseEntity<JsonNode> createResp = restTemplate.exchange(
                "/api/notes",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("title", "Architecture RFC", "content", "Initial private draft"), bearerHeaders(ownerToken)),
                JsonNode.class);
        assertThat(createResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String noteId = createResp.getBody().path("id").asText();
        assertThat(createResp.getBody().path("visibility").asText()).isEqualTo("PRIVATE");
        assertThat(createResp.getBody().path("accessLevel").asText()).isEqualTo("OWNER");

        assertThat(restTemplate.exchange("/api/notes/" + noteId, HttpMethod.GET, new HttpEntity<>(bearerHeaders(teammateToken)), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(restTemplate.exchange("/api/notes/" + noteId, HttpMethod.GET, new HttpEntity<>(bearerHeaders(outsiderToken)), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // 2. Owner switches note to TEAM visibility (default READ)
        ResponseEntity<JsonNode> teamReadResp = restTemplate.exchange(
                "/api/notes/" + noteId + "/visibility",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("visibility", "TEAM", "teamPermission", "READ"), bearerHeaders(ownerToken)),
                JsonNode.class);
        assertThat(teamReadResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(teamReadResp.getBody().path("visibility").asText()).isEqualTo("TEAM");
        assertThat(teamReadResp.getBody().path("teamPermission").asText()).isEqualTo("READ");

        // Teammate can read & see in scope=shared, cannot edit (403) or delete (403); outsider still gets 404
        ResponseEntity<JsonNode> mateRead = restTemplate.exchange(
                "/api/notes/" + noteId, HttpMethod.GET, new HttpEntity<>(bearerHeaders(teammateToken)), JsonNode.class);
        assertThat(mateRead.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(mateRead.getBody().path("accessLevel").asText()).isEqualTo("READ");

        ResponseEntity<JsonNode> mateSharedList = restTemplate.exchange(
                "/api/notes?scope=shared", HttpMethod.GET, new HttpEntity<>(bearerHeaders(teammateToken)), JsonNode.class);
        assertThat(mateSharedList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(mateSharedList.getBody().path("totalElements").asInt()).isEqualTo(1);

        assertThat(restTemplate.exchange(
                "/api/notes/" + noteId,
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("title", "Blocked", "content", "Blocked"), bearerHeaders(teammateToken)),
                JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(restTemplate.exchange(
                "/api/notes/" + noteId, HttpMethod.DELETE, new HttpEntity<>(bearerHeaders(teammateToken)), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(restTemplate.exchange(
                "/api/notes/" + noteId, HttpMethod.GET, new HttpEntity<>(bearerHeaders(outsiderToken)), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // 3. Owner upgrades TEAM permission to EDIT — teammate can now edit, still cannot delete
        ResponseEntity<JsonNode> teamEditResp = restTemplate.exchange(
                "/api/notes/" + noteId + "/visibility",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("visibility", "TEAM", "teamPermission", "EDIT"), bearerHeaders(ownerToken)),
                JsonNode.class);
        assertThat(teamEditResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> mateEdit = restTemplate.exchange(
                "/api/notes/" + noteId,
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("title", "Architecture RFC v2", "content", "Updated by teammate"), bearerHeaders(teammateToken)),
                JsonNode.class);
        assertThat(mateEdit.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(mateEdit.getBody().path("title").asText()).isEqualTo("Architecture RFC v2");
        assertThat(mateEdit.getBody().path("accessLevel").asText()).isEqualTo("EDIT");

        // 4. Owner shares explicitly with outsider by email (READ -> EDIT -> revoke)
        ResponseEntity<JsonNode> shareRead = restTemplate.exchange(
                "/api/notes/" + noteId + "/shares",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", outsiderEmail, "permission", "READ"), bearerHeaders(ownerToken)),
                JsonNode.class);
        assertThat(shareRead.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(shareRead.getBody().path("permission").asText()).isEqualTo("READ");

        ResponseEntity<JsonNode> outsiderRead = restTemplate.exchange(
                "/api/notes/" + noteId, HttpMethod.GET, new HttpEntity<>(bearerHeaders(outsiderToken)), JsonNode.class);
        assertThat(outsiderRead.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(outsiderRead.getBody().path("accessLevel").asText()).isEqualTo("READ");

        assertThat(restTemplate.exchange(
                "/api/notes/" + noteId,
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("title", "Blocked", "content", "Blocked"), bearerHeaders(outsiderToken)),
                JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Upgrade outsider share to EDIT
        ResponseEntity<JsonNode> shareEdit = restTemplate.exchange(
                "/api/notes/" + noteId + "/shares",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", outsiderEmail, "permission", "EDIT"), bearerHeaders(ownerToken)),
                JsonNode.class);
        assertThat(shareEdit.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(shareEdit.getBody().path("permission").asText()).isEqualTo("EDIT");

        ResponseEntity<JsonNode> outsiderEdit = restTemplate.exchange(
                "/api/notes/" + noteId,
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("title", "Architecture RFC v3", "content", "Updated by outsider"), bearerHeaders(outsiderToken)),
                JsonNode.class);
        assertThat(outsiderEdit.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(outsiderEdit.getBody().path("title").asText()).isEqualTo("Architecture RFC v3");

        // Owner lists shares
        ResponseEntity<JsonNode> sharesList = restTemplate.exchange(
                "/api/notes/" + noteId + "/shares", HttpMethod.GET, new HttpEntity<>(bearerHeaders(ownerToken)), JsonNode.class);
        assertThat(sharesList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(sharesList.getBody()).hasSize(1);

        // Revoke outsider share and revert visibility to PRIVATE
        assertThat(restTemplate.exchange(
                "/api/notes/" + noteId + "/shares/" + outsiderId,
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(ownerToken)),
                Void.class).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(restTemplate.exchange(
                "/api/notes/" + noteId + "/visibility",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("visibility", "PRIVATE"), bearerHeaders(ownerToken)),
                JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Neither teammate nor outsider can access it anymore
        assertThat(restTemplate.exchange("/api/notes/" + noteId, HttpMethod.GET, new HttpEntity<>(bearerHeaders(teammateToken)), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(restTemplate.exchange("/api/notes/" + noteId, HttpMethod.GET, new HttpEntity<>(bearerHeaders(outsiderToken)), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void concurrentNoteShareCreationRecoversWithoutServerError() throws Exception {
        JsonNode ownerAuth = register("share.race.owner." + UUID.randomUUID() + "@team.dev", "StrongPass!2026", "Owner", "ShareRace");
        String ownerToken = ownerAuth.path("accessToken").asText();
        String targetEmail = "share.race.target." + UUID.randomUUID() + "@team.dev";
        register(targetEmail, "StrongPass!2026", "Target", "ShareRaceOther");

        ResponseEntity<JsonNode> createResp = restTemplate.exchange(
                "/api/notes",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("title", "Race Note", "content", "Concurrent share test"), bearerHeaders(ownerToken)),
                JsonNode.class);
        assertThat(createResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String noteId = createResp.getBody().path("id").asText();

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<ResponseEntity<JsonNode>>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    startGate.await(5, TimeUnit.SECONDS);
                    return restTemplate.exchange(
                            "/api/notes/" + noteId + "/shares",
                            HttpMethod.POST,
                            new HttpEntity<>(Map.of("email", targetEmail, "permission", "EDIT"), bearerHeaders(ownerToken)),
                            JsonNode.class);
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            startGate.countDown();

            for (Future<ResponseEntity<JsonNode>> future : futures) {
                ResponseEntity<JsonNode> resp = future.get(15, TimeUnit.SECONDS);
                assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(resp.getBody().path("permission").asText()).isEqualTo("EDIT");
            }

            ResponseEntity<JsonNode> sharesList = restTemplate.exchange(
                    "/api/notes/" + noteId + "/shares",
                    HttpMethod.GET,
                    new HttpEntity<>(bearerHeaders(ownerToken)),
                    JsonNode.class);
            assertThat(sharesList.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(sharesList.getBody()).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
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
