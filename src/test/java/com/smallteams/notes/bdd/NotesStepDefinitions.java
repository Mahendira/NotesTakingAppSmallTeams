package com.smallteams.notes.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.cucumber.java.Before;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

public class NotesStepDefinitions {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private CucumberSpringConfig.SwitchableBddSummarizationService summarizationService;

    private String primaryToken;
    private String secondaryToken;
    private String secondaryUserId;
    private String lastNoteId;
    private ResponseEntity<JsonNode> lastResponse;

    @Before
    public void resetScenarioState() {
        summarizationService.setFailUnavailable(false);
        primaryToken = null;
        secondaryToken = null;
        secondaryUserId = null;
        lastNoteId = null;
        lastResponse = null;
    }

    @Given("the AI summarization provider is configured to succeed")
    public void aiProviderSucceeds() {
        summarizationService.setFailUnavailable(false);
    }

    @Given("the AI summarization provider is configured to fail as unavailable")
    public void aiProviderFails() {
        summarizationService.setFailUnavailable(true);
    }

    @When("a user registers with email {string}, password {string}, name {string}, and team {string}")
    public void registerUser(String email, String password, String name, String team) {
        lastResponse = restTemplate.postForEntity(
                "/api/auth/register",
                Map.of("email", email, "password", password, "displayName", name, "teamName", team),
                JsonNode.class);
        if (lastResponse.getStatusCode().is2xxSuccessful() && lastResponse.getBody() != null) {
            primaryToken = lastResponse.getBody().path("accessToken").asText();
        }
    }

    @When("the user logs in with email {string} and password {string}")
    public void loginUser(String email, String password) {
        lastResponse = restTemplate.postForEntity(
                "/api/auth/login", Map.of("email", email, "password", password), JsonNode.class);
        if (lastResponse.getStatusCode().is2xxSuccessful() && lastResponse.getBody() != null) {
            primaryToken = lastResponse.getBody().path("accessToken").asText();
        }
    }

    @And("the user profile endpoint returns email {string}")
    public void profileReturnsEmail(String expectedEmail) {
        ResponseEntity<JsonNode> meResp = restTemplate.exchange(
                "/api/users/me", HttpMethod.GET, new HttpEntity<>(bearer(primaryToken)), JsonNode.class);
        assertThat(meResp.getStatusCode().value()).isEqualTo(200);
        assertThat(meResp.getBody().path("email").asText()).isEqualTo(expectedEmail);
    }

    @Given("an authenticated user {string} on team {string}")
    public void authenticatedUser(String email, String team) {
        registerUser(email, "Password!123", "Primary User", team);
        assertThat(lastResponse.getStatusCode().value()).isEqualTo(201);
    }

    @Given("another authenticated user {string} on team {string}")
    public void anotherAuthenticatedUser(String email, String team) {
        ResponseEntity<JsonNode> resp = restTemplate.postForEntity(
                "/api/auth/register",
                Map.of("email", email, "password", "Password!123", "displayName", "Second User", "teamName", team),
                JsonNode.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(201);
        secondaryToken = resp.getBody().path("accessToken").asText();
        secondaryUserId = resp.getBody().path("user").path("id").asText();
    }

    @When("the user creates a note titled {string} with content {string}")
    public void createNote(String title, String content) {
        lastResponse = restTemplate.exchange(
                "/api/notes",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("title", title, "content", content), bearer(primaryToken)),
                JsonNode.class);
        if (lastResponse.getStatusCode().is2xxSuccessful() && lastResponse.getBody() != null) {
            lastNoteId = lastResponse.getBody().path("id").asText();
        }
    }

    @When("the user retrieves the created note")
    public void retrieveNote() {
        lastResponse = restTemplate.exchange(
                "/api/notes/" + lastNoteId, HttpMethod.GET, new HttpEntity<>(bearer(primaryToken)), JsonNode.class);
    }

    @When("the user updates the created note to title {string} and content {string}")
    public void updateNote(String title, String content) {
        lastResponse = restTemplate.exchange(
                "/api/notes/" + lastNoteId,
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("title", title, "content", content), bearer(primaryToken)),
                JsonNode.class);
    }

    @When("the user deletes the created note")
    public void deleteNote() {
        lastResponse = restTemplate.exchange(
                "/api/notes/" + lastNoteId, HttpMethod.DELETE, new HttpEntity<>(bearer(primaryToken)), JsonNode.class);
    }

    @When("the user summarizes the created note")
    public void summarizeNote() {
        lastResponse = restTemplate.exchange(
                "/api/notes/" + lastNoteId + "/summarize",
                HttpMethod.POST,
                new HttpEntity<>(bearer(primaryToken)),
                JsonNode.class);
    }

    @When("the second user attempts to retrieve the first user's note")
    public void secondUserRetrievesNote() {
        lastResponse = restTemplate.exchange(
                "/api/notes/" + lastNoteId, HttpMethod.GET, new HttpEntity<>(bearer(secondaryToken)), JsonNode.class);
    }

    @When("the second user attempts to update the first user's note")
    public void secondUserUpdatesNote() {
        lastResponse = restTemplate.exchange(
                "/api/notes/" + lastNoteId,
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("title", "Hack", "content", "Hack"), bearer(secondaryToken)),
                JsonNode.class);
    }

    @When("the second user attempts to summarize the first user's note")
    public void secondUserSummarizesNote() {
        lastResponse = restTemplate.exchange(
                "/api/notes/" + lastNoteId + "/summarize",
                HttpMethod.POST,
                new HttpEntity<>(bearer(secondaryToken)),
                JsonNode.class);
    }

    @When("the second user attempts to delete the first user's note")
    public void secondUserDeletesNote() {
        lastResponse = restTemplate.exchange(
                "/api/notes/" + lastNoteId, HttpMethod.DELETE, new HttpEntity<>(bearer(secondaryToken)), JsonNode.class);
    }

    @When("the user updates the note visibility to {string} with permission {string}")
    public void updateNoteVisibilityWithPermission(String visibility, String permission) {
        lastResponse = restTemplate.exchange(
                "/api/notes/" + lastNoteId + "/visibility",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("visibility", visibility, "teamPermission", permission), bearer(primaryToken)),
                JsonNode.class);
    }

    @When("the user updates the note visibility to {string}")
    public void updateNoteVisibility(String visibility) {
        lastResponse = restTemplate.exchange(
                "/api/notes/" + lastNoteId + "/visibility",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("visibility", visibility), bearer(primaryToken)),
                JsonNode.class);
    }

    @When("the user shares the note with {string} with permission {string}")
    public void shareNoteWithUser(String email, String permission) {
        lastResponse = restTemplate.exchange(
                "/api/notes/" + lastNoteId + "/shares",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "permission", permission), bearer(primaryToken)),
                JsonNode.class);
    }

    @When("the user revokes the note share for the second user")
    public void revokeShareForSecondUser() {
        lastResponse = restTemplate.exchange(
                "/api/notes/" + lastNoteId + "/shares/" + secondaryUserId,
                HttpMethod.DELETE,
                new HttpEntity<>(bearer(primaryToken)),
                JsonNode.class);
    }

    @Then("the response status should be {int}")
    public void assertStatus(int status) {
        assertThat(lastResponse.getStatusCode().value()).isEqualTo(status);
    }

    @And("the returned note title should be {string}")
    public void assertNoteTitle(String title) {
        assertThat(lastResponse.getBody().path("title").asText()).isEqualTo(title);
    }

    @And("the summary response should contain {string}")
    public void assertSummaryContains(String text) {
        assertThat(lastResponse.getBody().path("summary").asText()).contains(text);
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return headers;
    }
}
