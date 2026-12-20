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
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

@ExtendWith(MockitoExtension.class)
class GoogleOidcUserServiceUnitTest {

    @Mock
    private UserRepository userRepository;

    private GoogleOidcUserService service;

    @BeforeEach
    void setUp() {
        service = new GoogleOidcUserService(userRepository);
    }

    @Test
    void provisionsNewGoogleUserWhenEmailVerifiedAndUnique() {
        when(userRepository.findByProviderIssuerAndProviderSubject("https://accounts.google.com", "sub-123"))
                .thenReturn(Optional.empty());
        when(userRepository.existsByEmailIgnoreCase("bob@gmail.com")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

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
}
