package com.smallteams.notes.auth;

import com.smallteams.notes.user.User;
import com.smallteams.notes.user.UserRepository;
import java.util.Locale;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class GoogleOidcUserService extends OidcUserService {

    private final UserRepository userRepository;
    private final TransactionTemplate requiresNewTx;

    public GoogleOidcUserService(
            UserRepository userRepository, PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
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

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            return userRepository
                    .findByProviderIssuerAndProviderSubject(issuer, subject)
                    .orElseThrow(this::accountLinkingRequiredException);
        }

        String safeName = (displayName != null && !displayName.isBlank()) ? displayName.trim() : normalizedEmail;
        try {
            return requiresNewTx.execute(status -> userRepository.saveAndFlush(
                    User.createGoogle(normalizedEmail, safeName, issuer, subject, true)));
        } catch (DataIntegrityViolationException ex) {
            Optional<User> recovered =
                    userRepository.findByProviderIssuerAndProviderSubject(issuer, subject);
            if (recovered.isPresent()) {
                return recovered.get();
            }
            if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
                throw accountLinkingRequiredException();
            }
            throw ex;
        }
    }

    private OAuth2AuthenticationException accountLinkingRequiredException() {
        return new OAuth2AuthenticationException(
                new OAuth2Error(
                        "account_linking_required",
                        "An account with this email already exists under another authentication method. Automatic email-based merging is disabled for security.",
                        null));
    }
}
