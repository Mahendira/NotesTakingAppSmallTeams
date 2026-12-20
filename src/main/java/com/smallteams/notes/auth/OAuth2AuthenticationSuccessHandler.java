package com.smallteams.notes.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smallteams.notes.user.User;
import com.smallteams.notes.user.UserRepository;
import com.smallteams.notes.user.UserResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

@Component
public class OAuth2AuthenticationSuccessHandler implements AuthenticationSuccessHandler {

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;
    private final String successRedirectUri;

    public OAuth2AuthenticationSuccessHandler(
            UserRepository userRepository,
            JwtService jwtService,
            ObjectMapper objectMapper,
            @Value("${app.oauth2.success-redirect-uri:}") String successRedirectUri) {
        this.userRepository = userRepository;
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
        this.successRedirectUri = successRedirectUri;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        OidcUser oidcUser = (OidcUser) authentication.getPrincipal();
        String issuer = oidcUser.getIssuer().toString();
        String subject = oidcUser.getSubject();

        User user = userRepository
                .findByProviderIssuerAndProviderSubject(issuer, subject)
                .orElseThrow(() -> new IllegalStateException("Authenticated Google user not found in database"));

        String token = jwtService.generateToken(user);

        if (successRedirectUri != null && !successRedirectUri.isBlank()) {
            String encodedToken = URLEncoder.encode(token, StandardCharsets.UTF_8);
            response.sendRedirect(successRedirectUri + "#access_token=" + encodedToken + "&token_type=Bearer");
            return;
        }

        response.setStatus(HttpServletResponse.SC_OK);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        AuthResponse payload = AuthResponse.bearer(token, jwtService.getExpirationSeconds(), UserResponse.from(user));
        objectMapper.writeValue(response.getWriter(), payload);
    }
}
