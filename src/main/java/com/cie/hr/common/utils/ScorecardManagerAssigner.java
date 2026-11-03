package com.cie.hr.common.utils;

import java.util.List;
import java.util.UUID;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.cie.hr.infrastructure.entity.CampaignEntity;
import com.cie.hr.infrastructure.entity.EmployeeEntity;
import com.cie.hr.infrastructure.entity.JobEntity;
import com.cie.hr.infrastructure.entity.ScorecardEntity;
import com.cie.hr.infrastructure.repository.JobJpaRepository;
import com.cie.hr.infrastructure.repository.ScorecardJpaRepository;

/**
 * Attribue un evaluateur aux fiches qui n'en ont pas.
 *
 * <p>Une fiche nait sans evaluateur : `createScorecard` pose `manager(null)`.
 * L'attribution etait confiee a la seule tache de 2h du matin, si bien qu'une
 * campagne ouverte dans la journee restait inexploitable jusqu'au lendemain :
 * les courriels de lancement partaient, et personne ne voyait la moindre fiche
 * a noter.</p>
 *
 * <p>Ce composant existe pour que l'ouverture d'une campagne et la tache de
 * nuit appliquent exactement la meme regle. Il etait auparavant enferme dans
 * le planificateur, hors de portee de `startCampaign`.</p>
 */
@Component
public class ScorecardManagerAssigner {

    private final ScorecardJpaRepository scorecardJpaRepository;
    private final JobJpaRepository jobJpaRepository;
    private final Logger LOGGER = LoggerFactory.getLogger(getClass());

    private final SuperiorJobResolver superiorJobResolver;

    public ScorecardManagerAssigner(ScorecardJpaRepository scorecardJpaRepository,
                                    JobJpaRepository jobJpaRepository,
                                    SuperiorJobResolver superiorJobResolver) {
        this.scorecardJpaRepository = scorecardJpaRepository;
        this.jobJpaRepository = jobJpaRepository;
        this.superiorJobResolver = superiorJobResolver;
    }

    /**
     * Renseigne l'evaluateur des fiches de cette campagne qui n'en ont pas.
     *
     * @return le nombre de fiches effectivement attribuees
     */
    public int assignMissingManagers(CampaignEntity campaign) {
        List<ScorecardEntity> withoutManager = scorecardJpaRepository
                .findByDeletedFalseAndCampaignId(campaign.getId())
                .stream()
                .filter(scorecard -> scorecard.getManager() == null)
                .toList();

        if (withoutManager.isEmpty()) {
            LOGGER.info("Campagne « {} » : toutes les fiches ont deja un evaluateur", campaign.getName());
            return 0;
        }

        LOGGER.info("Campagne « {} » : {} fiche(s) sans evaluateur", campaign.getName(), withoutManager.size());
        int assigned = 0;

        for (ScorecardEntity scorecard : withoutManager) {
            try {
                if (scorecard.getAssessed() == null) {
                    continue;
                }

                Optional<JobEntity> employeeJob = jobJpaRepository
                        .findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(scorecard.getAssessed().getId());

                if (employeeJob.isEmpty()) {
                    LOGGER.warn("Aucun poste pour l'agent {}", scorecard.getAssessed().getEmployeeNumber());
                    continue;
                }

                EmployeeEntity manager = findManagerFor(employeeJob.get());

                if (manager == null) {
                    LOGGER.info("Aucun evaluateur trouve dans l'organigramme pour l'agent {}",
                            scorecard.getAssessed().getEmployeeNumber());
                    continue;
                }

                scorecard.setManager(manager);
                scorecardJpaRepository.save(scorecard);
                assigned++;

                LOGGER.info("Fiche de {} attribuee a {}",
                        scorecard.getAssessed().getEmployeeNumber(), manager.getEmployeeNumber());

            } catch (Exception e) {
                LOGGER.error("Attribution impossible pour la fiche {} : {}", scorecard.getId(), e.getMessage(), e);
            }
        }

        LOGGER.info("Campagne « {} » : {} fiche(s) attribuee(s)", campaign.getName(), assigned);
        return assigned;
    }

    /**
     * L'evaluateur d'un agent : le titulaire de son poste superieur.
     *
     * <p>On suit d'abord le lien « poste superieur » de l'organigramme des
     * postes, en sautant les postes vacants. C'est la seule source fiable :
     * le poste du chef d'une direction est souvent range dans l'organisation
     * du dessus, et plusieurs grades partagent le meme rang (Sous-Directeur,
     * Directeur Regional, Assistant). Choisir « le poste le plus gradé de
     * l'organisation » designait alors un COLLEGUE — un directeur regional
     * evalue par un sous-directeur de la meme equipe, ou par un autre
     * directeur regional.</p>
     *
     * <p>A defaut de poste superieur enregistre, on remonte les
     * organisations comme auparavant.</p>
     */
    public EmployeeEntity findManagerFor(JobEntity job) {
        JobEntity superior = job.getParent();
        int guard = 0;
        while (superior != null && guard++ < 20) {
            if (!superior.isDeleted() && superior.getEmployee() != null
                    && !superior.getId().equals(job.getId())) {
                LOGGER.info("Evaluateur trouve pour {} : {} (poste superieur {})",
                        job.getTitle(), superior.getEmployee().getFullName(), superior.getTitle());
                return superior.getEmployee();
            }
            superior = superior.getParent();
        }

        // Sans poste superieur enregistre : celui que propose la regle du N+1
        // (grade juste au-dessus, en remontant les organisations), puis son
        // titulaire ou, s'il est vacant, le premier poste pourvu au-dessus.
        if (job.getOrganization() != null && job.getGrade() != null) {
            UUID proposedId = superiorJobResolver
                    .suggest(job.getOrganization().getId(), job.getGrade().getId(), job.getId())
                    .suggestedId();
            JobEntity proposed = proposedId == null ? null : jobJpaRepository.findById(proposedId).orElse(null);
            int depth = 0;
            while (proposed != null && depth++ < 20) {
                if (!proposed.isDeleted() && proposed.getEmployee() != null
                        && !proposed.getId().equals(job.getId())) {
                    return proposed.getEmployee();
                }
                proposed = proposed.getParent();
            }
        }
        return null;
    }

}
