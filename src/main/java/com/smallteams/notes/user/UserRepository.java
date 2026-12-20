package com.smallteams.notes.user;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, UUID> {

    @EntityGraph(attributePaths = "team")
    Optional<User> findWithTeamById(UUID id);

    @EntityGraph(attributePaths = "team")
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    @EntityGraph(attributePaths = "team")
    Optional<User> findByProviderIssuerAndProviderSubject(String providerIssuer, String providerSubject);
}
