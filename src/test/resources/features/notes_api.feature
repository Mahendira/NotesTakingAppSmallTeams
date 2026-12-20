Feature: Small Teams Private Notes API
  As a member of a small team
  I want to authenticate, manage my private notes, and optionally summarize them
  So that my notes stay secure and isolated from other users

  Scenario: Successful registration and login
    When a user registers with email "bdd.alice@team.dev", password "Password!123", name "Alice", and team "Platform"
    Then the response status should be 201
    When the user logs in with email "bdd.alice@team.dev" and password "Password!123"
    Then the response status should be 200
    And the user profile endpoint returns email "bdd.alice@team.dev"

  Scenario: Creating, retrieving, updating, and deleting a private note
    Given an authenticated user "bdd.owner@team.dev" on team "Platform"
    When the user creates a note titled "Architecture Draft" with content "Use a layered modular monolith."
    Then the response status should be 201
    When the user retrieves the created note
    Then the response status should be 200
    And the returned note title should be "Architecture Draft"
    When the user updates the created note to title "Architecture Final" and content "Confirmed modular monolith."
    Then the response status should be 200
    And the returned note title should be "Architecture Final"
    When the user deletes the created note
    Then the response status should be 204
    When the user retrieves the created note
    Then the response status should be 404

  Scenario: Cross-user unauthorized access is prevented even within the same team
    Given an authenticated user "bdd.usera@team.dev" on team "SharedTeam"
    And the user creates a note titled "Private Retro" with content "Sensitive personal feedback."
    Given another authenticated user "bdd.userb@team.dev" on team "SharedTeam"
    When the second user attempts to retrieve the first user's note
    Then the response status should be 404
    When the second user attempts to update the first user's note
    Then the response status should be 404
    When the second user attempts to summarize the first user's note
    Then the response status should be 404
    When the second user attempts to delete the first user's note
    Then the response status should be 404

  Scenario: AI summarization succeeds when AI provider is available
    Given the AI summarization provider is configured to succeed
    And an authenticated user "bdd.ai.ok@team.dev" on team "Platform"
    And the user creates a note titled "Weekly Sync" with content "Discussed Flyway migrations and Swagger UI."
    When the user summarizes the created note
    Then the response status should be 200
    And the summary response should contain "Weekly Sync"

  Scenario: AI summarization failure returns 503 without corrupting note data
    Given the AI summarization provider is configured to fail as unavailable
    And an authenticated user "bdd.ai.fail@team.dev" on team "Platform"
    And the user creates a note titled "Incident Notes" with content "Database stayed healthy during AI outage."
    When the user summarizes the created note
    Then the response status should be 503
    When the user retrieves the created note
    Then the response status should be 200
    And the returned note title should be "Incident Notes"

  Scenario: Owner shares a private note with the entire team and revokes team visibility
    Given an authenticated user "bdd.team.owner@team.dev" on team "CollabTeam"
    And the user creates a note titled "Team Roadmap" with content "Q2 deliverables."
    Given another authenticated user "bdd.team.mate@team.dev" on team "CollabTeam"
    When the second user attempts to retrieve the first user's note
    Then the response status should be 404
    When the user updates the note visibility to "TEAM" with permission "READ"
    Then the response status should be 200
    When the second user attempts to retrieve the first user's note
    Then the response status should be 200
    When the second user attempts to update the first user's note
    Then the response status should be 403
    When the user updates the note visibility to "TEAM" with permission "EDIT"
    Then the response status should be 200
    When the second user attempts to update the first user's note
    Then the response status should be 200
    When the second user attempts to delete the first user's note
    Then the response status should be 403
    When the user updates the note visibility to "PRIVATE"
    Then the response status should be 200
    When the second user attempts to retrieve the first user's note
    Then the response status should be 404

  Scenario: Owner shares a private note with a specific user and revokes access
    Given an authenticated user "bdd.share.owner@team.dev" on team "TeamOne"
    And the user creates a note titled "Design Review" with content "Review API contracts."
    Given another authenticated user "bdd.share.guest@team.dev" on team "TeamTwo"
    When the second user attempts to retrieve the first user's note
    Then the response status should be 404
    When the user shares the note with "bdd.share.guest@team.dev" with permission "READ"
    Then the response status should be 200
    When the second user attempts to retrieve the first user's note
    Then the response status should be 200
    When the second user attempts to update the first user's note
    Then the response status should be 403
    When the user shares the note with "bdd.share.guest@team.dev" with permission "EDIT"
    Then the response status should be 200
    When the second user attempts to update the first user's note
    Then the response status should be 200
    When the user revokes the note share for the second user
    Then the response status should be 204
    When the second user attempts to retrieve the first user's note
    Then the response status should be 404
