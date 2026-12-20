package com.smallteams.notes.team;

import java.util.Locale;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class TeamService {

    private final TeamRepository teamRepository;
    private final TransactionTemplate requiresNewTx;
    private final TransactionTemplate requiresNewReadTx;

    public TeamService(TeamRepository teamRepository, PlatformTransactionManager transactionManager) {
        this.teamRepository = teamRepository;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.requiresNewReadTx = new TransactionTemplate(transactionManager);
        this.requiresNewReadTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.requiresNewReadTx.setReadOnly(true);
    }

    public Team findOrCreateByName(String rawTeamName) {
        String trimmedTeam = rawTeamName.trim();
        String normalizedTeam = trimmedTeam.toLowerCase(Locale.ROOT);

        Optional<Team> existing = teamRepository.findByNormalizedName(normalizedTeam);
        if (existing.isPresent()) {
            return existing.get();
        }

        try {
            return requiresNewTx.execute(status -> teamRepository.saveAndFlush(new Team(trimmedTeam)));
        } catch (DataIntegrityViolationException ex) {
            return requiresNewReadTx
                    .execute(status -> teamRepository.findByNormalizedName(normalizedTeam))
                    .orElseThrow(() -> ex);
        }
    }
}
