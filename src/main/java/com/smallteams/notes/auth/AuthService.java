package com.smallteams.notes.auth;

import com.smallteams.notes.common.exception.ConflictException;
import com.smallteams.notes.common.exception.UnauthorizedException;
import com.smallteams.notes.team.Team;
import com.smallteams.notes.team.TeamService;
import com.smallteams.notes.user.AuthProvider;
import com.smallteams.notes.user.User;
import com.smallteams.notes.user.UserRepository;
import com.smallteams.notes.user.UserResponse;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final TeamService teamService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TransactionTemplate requiresNewTx;

    public AuthService(
            UserRepository userRepository,
            TeamService teamService,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.teamService = teamService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("An account with this email already exists");
        }

        Team team = (request.teamName() != null && !request.teamName().isBlank())
                ? teamService.findOrCreateByName(request.teamName())
                : null;

        String passwordHash = passwordEncoder.encode(request.password());
        try {
            return requiresNewTx.execute(status -> {
                User saved = userRepository.saveAndFlush(
                        User.createLocal(normalizedEmail, passwordHash, request.displayName().trim(), team));
                String token = jwtService.generateToken(saved);
                return AuthResponse.bearer(token, jwtService.getExpirationSeconds(), UserResponse.from(saved));
            });
        } catch (DataIntegrityViolationException ex) {
            if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
                throw new ConflictException("An account with this email already exists");
            }
            throw ex;
        }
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
