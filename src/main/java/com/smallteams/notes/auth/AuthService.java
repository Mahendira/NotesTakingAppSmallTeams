package com.smallteams.notes.auth;

import com.smallteams.notes.common.exception.ConflictException;
import com.smallteams.notes.common.exception.UnauthorizedException;
import com.smallteams.notes.team.Team;
import com.smallteams.notes.team.TeamRepository;
import com.smallteams.notes.user.AuthProvider;
import com.smallteams.notes.user.User;
import com.smallteams.notes.user.UserRepository;
import com.smallteams.notes.user.UserResponse;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final TeamRepository teamRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            TeamRepository teamRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("An account with this email already exists");
        }

        Team team = null;
        if (request.teamName() != null && !request.teamName().isBlank()) {
            String trimmedTeam = request.teamName().trim();
            String normalizedTeam = trimmedTeam.toLowerCase(Locale.ROOT);
            team = teamRepository
                    .findByNormalizedName(normalizedTeam)
                    .orElseGet(() -> {
                        try {
                            return teamRepository.saveAndFlush(new Team(trimmedTeam));
                        } catch (DataIntegrityViolationException ex) {
                            return teamRepository
                                    .findByNormalizedName(normalizedTeam)
                                    .orElseThrow(() -> ex);
                        }
                    });
        }

        String passwordHash = passwordEncoder.encode(request.password());
        User saved = userRepository.save(
                User.createLocal(normalizedEmail, passwordHash, request.displayName().trim(), team));
        String token = jwtService.generateToken(saved);
        return AuthResponse.bearer(token, jwtService.getExpirationSeconds(), UserResponse.from(saved));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        User user = userRepository
                .findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password"));

        if (user.getAuthProvider() != AuthProvider.LOCAL || user.getPasswordHash() == null) {
            throw new UnauthorizedException("Invalid email or password");
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("Invalid email or password");
        }

        String token = jwtService.generateToken(user);
        return AuthResponse.bearer(token, jwtService.getExpirationSeconds(), UserResponse.from(user));
    }
}
