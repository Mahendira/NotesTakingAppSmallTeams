package com.smallteams.notes.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.smallteams.notes.user.AuthProvider;
import com.smallteams.notes.user.User;
import com.smallteams.notes.user.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
class GoogleOidcUserServiceUnitTest {

    @Mock
    private UserRepository userRepository;

    private GoogleOidcUserService service;

    @BeforeEach
    void setUp() {
        PlatformTransactionManager txManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {}

            @Override
            public void rollback(TransactionStatus status) {}
        };
        service = new GoogleOidcUserService(userRepository, txManager);
    }

    @Test
    void provisionsNewGoogleUserWhenEmailVerifiedAndUnique() {
        when(userRepository.findByProviderIssuerAndProviderSubject("https://accounts.google.com", "sub-123"))
                .thenReturn(Optional.empty());
        when(userRepository.existsByEmailIgnoreCase("bob@gmail.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User user = service.resolveOrProvisionGoogleUser(
                "https://accounts.google.com", "sub-123", "bob@gmail.com", true, "Bob");

        assertThat(user.getAuthProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(user.getProviderSubject()).isEqualTo("sub-123");
        assertThat(user.isEmailVerified()).isTrue();
    }

    @Test
    void rejectsUnverifiedGoogleEmail() {
        assertThatThrownBy(() -> service.resolveOrProvisionGoogleUser(
                        "https://accounts.google.com", "sub-123", "bob@gmail.com", false, "Bob"))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("verified");
    }

    @Test
    void refusesAutomaticAccountMergeWithExistingLocalEmail() {
        when(userRepository.findByProviderIssuerAndProviderSubject("https://accounts.google.com", "sub-999"))
                .thenReturn(Optional.empty());
        when(userRepository.existsByEmailIgnoreCase("existing@team.dev")).thenReturn(true);

        assertThatThrownBy(() -> service.resolveOrProvisionGoogleUser(
                        "https://accounts.google.com", "sub-999", "existing@team.dev", true, "Existing"))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("Automatic email-based merging is disabled");
    }

    @Test
    void recoversExistingIdentityOnConcurrentGoogleProvisioningRace() {
        User winner = User.createGoogle("bob@gmail.com", "Bob", "https://accounts.google.com", "sub-race", true);
        when(userRepository.findByProviderIssuerAndProviderSubject("https://accounts.google.com", "sub-race"))
                .thenReturn(Optional.empty(), Optional.of(winner));
        when(userRepository.existsByEmailIgnoreCase("bob@gmail.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate provider identity"));

        User resolved = service.resolveOrProvisionGoogleUser(
                "https://accounts.google.com", "sub-race", "bob@gmail.com", true, "Bob");

        assertThat(resolved.getId()).isEqualTo(winner.getId());
    }

    @Test
    void translatesConcurrentEmailConflictDuringGoogleProvisioningToAccountLinkingError() {
        when(userRepository.findByProviderIssuerAndProviderSubject("https://accounts.google.com", "sub-email-race"))
                .thenReturn(Optional.empty(), Optional.empty());
        when(userRepository.existsByEmailIgnoreCase("conflict@team.dev")).thenReturn(false, true);
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate email"));

        assertThatThrownBy(() -> service.resolveOrProvisionGoogleUser(
                        "https://accounts.google.com", "sub-email-race", "conflict@team.dev", true, "Conflict"))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("Automatic email-based merging is disabled");
    }
}
