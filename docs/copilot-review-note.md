# Copilot review note

## Medium: Concurrent account creation returns 500 instead of conflict

`AuthService.register` performs an existence check and then inserts without handling a database uniqueness violation. Two concurrent registrations for the same email can both pass the check, and one fails at transaction commit with a unique-constraint violation. The exception is not translated to `ConflictException`, so the request returns 500 instead of 409.

Relevant code:

- `src/main/java/com/smallteams/notes/auth/AuthService.java:61`
- `src/main/resources/db/migration/V1__init_schema.sql:10`

Suggested fix: translate uniqueness violations at the transaction boundary to `ConflictException` for duplicate-email registration.

## Medium: Concurrent Google provisioning can fail with 500

Google identity provisioning uses a check-then-insert sequence without handling concurrent inserts. Two callbacks for the same Google subject can both pass the lookup, and one fails on the unique `(provider_issuer, provider_subject)` constraint. The exception is not translated, so OAuth login fails with an unexpected 500.

Relevant code:

- `src/main/java/com/smallteams/notes/auth/GoogleOidcUserService.java:68`
- `src/main/resources/db/migration/V1__init_schema.sql:21`

Suggested fix: atomically handle provider identity insertion conflicts, recover the existing provider identity on a concurrent duplicate, and translate email uniqueness conflicts to the existing account-linking response.

## Medium: Team creation race recovery queries the aborted PostgreSQL transaction

Concurrent registrations for the same team both attempt to insert it. When the losing insert raises a uniqueness violation, the catch block immediately queries `teamRepository` in the same transaction. PostgreSQL marks that transaction aborted after the constraint violation, so the recovery query cannot execute and registration fails with 500 instead of reusing the winning team.

Relevant code:

- `src/main/java/com/smallteams/notes/auth/AuthService.java:51`
- `src/main/resources/db/migration/V1__init_schema.sql:4`

Suggested fix: recover the winning team in a separate transaction, or replace the check/insert sequence with an atomic database upsert that returns the existing team row.
