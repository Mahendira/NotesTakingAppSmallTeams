package com.smallteams.notes.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.smallteams.notes.common.exception.ConflictException;
import com.smallteams.notes.common.exception.UnauthorizedException;
import com.smallteams.notes.config.JwtProperties;
import com.smallteams.notes.team.Team;
import com.smallteams.notes.team.TeamRepository;
import com.smallteams.notes.team.TeamService;
import com.smallteams.notes.user.User;
import com.smallteams.notes.user.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
class AuthServiceUnitTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private TeamRepository teamRepository;

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        jwtService = new JwtService(
                new JwtProperties("unit-test-secret-key-with-at-least-32-bytes-1234", "iss", "aud", 1800));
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
        TeamService teamService = new TeamService(teamRepository, txManager);
        authService = new AuthService(userRepository, teamService, passwordEncoder, jwtService, txManager);
    }

    @Test
    void registersNewUserWithHashedPasswordAndTeam() {
        when(userRepository.existsByEmailIgnoreCase("alice@team.dev")).thenReturn(false);
        when(teamRepository.findByNormalizedName("core")).thenReturn(Optional.empty());
        when(teamRepository.saveAndFlush(any(Team.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse response = authService.register(
                new RegisterRequest("Alice@Team.dev", "StrongPass!2026", "Alice", "Core"));

        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.accessToken()).isNotBlank();
        assertThat(response.user().email()).isEqualTo("alice@team.dev");
        assertThat(response.user().teamName()).isEqualTo("Core");
    }

    @Test
    void rejectsDuplicateEmailOnRegister() {
        when(userRepository.existsByEmailIgnoreCase("alice@team.dev")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(
                        new RegisterRequest("alice@team.dev", "StrongPass!2026", "Alice", null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void translatesConcurrentDuplicateEmailConstraintViolationToConflictException() {
        when(userRepository.existsByEmailIgnoreCase("race@team.dev")).thenReturn(false, true);
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        assertThatThrownBy(() -> authService.register(
                        new RegisterRequest("race@team.dev", "StrongPass!2026", "Race", null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void recoversWinningTeamOnConcurrentTeamInsertRace() {
        Team winner = new Team("Core");
        when(userRepository.existsByEmailIgnoreCase("bob@team.dev")).thenReturn(false);
        when(teamRepository.findByNormalizedName("core")).thenReturn(Optional.empty(), Optional.of(winner));
        when(teamRepository.saveAndFlush(any(Team.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate team"));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse response = authService.register(
                new RegisterRequest("bob@team.dev", "StrongPass!2026", "Bob", "CORE"));

        assertThat(response.user().teamId()).isEqualTo(winner.getId());
        assertThat(response.user().teamName()).isEqualTo("Core");
    }

    @Test
    void logsInValidLocalUserAndRejectsWrongPassword() {
        String encoded = passwordEncoder.encode("StrongPass!2026");
        User user = User.createLocal("alice@team.dev", encoded, "Alice", null);
        when(userRepository.findByEmailIgnoreCase("alice@team.dev")).thenReturn(Optional.of(user));

        AuthResponse response = authService.login(new LoginRequest("alice@team.dev", "StrongPass!2026"));
        assertThat(response.accessToken()).isNotBlank();

        assertThatThrownBy(() -> authService.login(new LoginRequest("alice@team.dev", "WrongPassword")))
                .isInstanceOf(UnauthorizedException.class);
    }
}
