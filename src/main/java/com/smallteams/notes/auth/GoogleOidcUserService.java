package com.smallteams.notes.auth;

import com.smallteams.notes.user.User;
import com.smallteams.notes.user.UserRepository;
import java.util.Optional;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoogleOidcUserService extends OidcUserService {

    private final UserRepository userRepository;

    public GoogleOidcUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional
    public OidcUser loadUser(OidcUserRequest userRequest) throws OAuth2AuthenticationException {
        OidcUser oidcUser = super.loadUser(userRequest);
        String issuer = oidcUser.getIssuer() != null ? oidcUser.getIssuer().toString() : null;
        String subject = oidcUser.getSubject();
        String email = oidcUser.getEmail();
        Boolean emailVerified = oidcUser.getEmailVerified();
        String displayName = oidcUser.getFullName();

        resolveOrProvisionGoogleUser(issuer, subject, email, emailVerified, displayName);
        return oidcUser;
    }

    @Transactional
    public User resolveOrProvisionGoogleUser(
            String issuer, String subject, String email, Boolean emailVerified, String displayName) {
        if (issuer == null || issuer.isBlank() || subject == null || subject.isBlank()) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("invalid_id_token", "Google identity token is missing issuer or subject", null));
        }
        if (email == null || email.isBlank() || !Boolean.TRUE.equals(emailVerified)) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error(
                            "unverified_email",
                            "Google account email must be verified before granting access",
                            null));
        }

        Optional<User> existingByIdentity =
                userRepository.findByProviderIssuerAndProviderSubject(issuer, subject);
        if (existingByIdentity.isPresent()) {
            return existingByIdentity.get();
        }

        String normalizedEmail = email.trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error(
                            "account_linking_required",
                            "An account with this email already exists under another authentication method. Automatic email-based merging is disabled for security.",
                            null));
        }

        String safeName = (displayName != null && !displayName.isBlank()) ? displayName.trim() : normalizedEmail;
        return userRepository.save(User.createGoogle(normalizedEmail, safeName, issuer, subject, true));
    }
}
