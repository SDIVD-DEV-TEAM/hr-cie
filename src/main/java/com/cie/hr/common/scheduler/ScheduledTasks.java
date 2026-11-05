package com.cie.hr.common.scheduler;

import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.cie.hr.common.event.ScorecardEvent;
import com.cie.hr.common.event.StartCampaignEvent;
import com.cie.hr.common.event.listeners.ScorecardEventListener;
import com.cie.hr.common.event.listeners.SendCloseCampaignEmailEventListener;
import com.cie.hr.common.security.service.LoginAttemptService;
import com.cie.hr.common.utils.ScorecardManagerAssigner;
import com.cie.hr.domain.entity.EmployeeDomain;
import com.cie.hr.domain.entity.ScorecardDomain;
import com.cie.hr.infrastructure.entity.CampaignEntity;
import com.cie.hr.infrastructure.entity.DerogationEntity;
import com.cie.hr.infrastructure.entity.EmployeeEntity;
import com.cie.hr.infrastructure.entity.JobEmbeddedEntity;
import com.cie.hr.infrastructure.entity.JobEntity;
import com.cie.hr.infrastructure.entity.OrganizationEntity;
import com.cie.hr.infrastructure.entity.ScorecardEntity;
import com.cie.hr.infrastructure.entity.ScorecardExpertTemplateEntity;
import com.cie.hr.infrastructure.entity.ScorecardManagerTemplateEntity;
import com.cie.hr.infrastructure.entity.StatusEntity;
import com.cie.hr.infrastructure.mapper.EmployeeMapper;
import com.cie.hr.infrastructure.mapper.ScorecardMapper;
import com.cie.hr.infrastructure.repository.CampaignJpaRepository;
import com.cie.hr.infrastructure.repository.DerogationJpaRepository;
import com.cie.hr.infrastructure.repository.EmployeeJpaRepository;
import com.cie.hr.infrastructure.repository.JobJpaRepository;
import com.cie.hr.infrastructure.repository.ScorecardExpertTemplateJpaRepository;
import com.cie.hr.infrastructure.repository.ScorecardJpaRepository;
import com.cie.hr.infrastructure.repository.ScorecardManagerTemplateJpaRepository;
import com.cie.hr.infrastructure.repository.StatusJpaRepository;
import com.cie.hr.infrastructure.service.AsyncEmailBatchService;
import com.cie.hr.infrastructure.service.query.CampaignQuery;
import com.cie.hr.infrastructure.valueobject.EvaluationScorecardExpert;
import com.cie.hr.infrastructure.valueobject.EvaluationScorecardManager;
import com.cie.hr.infrastructure.valueobject.FormSpecialLine;
import com.cie.hr.infrastructure.valueobject.FormSpecialSection;
import com.cie.hr.infrastructure.valueobject.ScorecardForExpert;
import com.cie.hr.infrastructure.valueobject.ScorecardForManagerForm;

import jakarta.mail.MessagingException;

/**
 * @author Koty BLEU
 * @created 10/05/2023
 * @project hr
 */

@Configuration
@EnableScheduling
public class ScheduledTasks {

    private final CampaignJpaRepository campaignJpaRepository;
    private final ScorecardJpaRepository scorecardJpaRepository;
    private final StatusJpaRepository statusJpaRepository;
    private final EmployeeJpaRepository employeeJpaRepository;
    private final JobJpaRepository jobJpaRepository;
    private final Logger LOGGER = LoggerFactory.getLogger(getClass());
    private final SendCloseCampaignEmailEventListener sendCloseCampaignEmailEventListener;
    private final ScorecardEventListener scorecardEventListener;
    private final DerogationJpaRepository derogationJpaRepository;
    private final CampaignQuery campaignQuery;
    private final AsyncEmailBatchService asyncEmailBatchService;
    private final LoginAttemptService loginAttemptService;
    private final ScorecardManagerTemplateJpaRepository scorecardManagerTemplateJpaRepository;
    private final ScorecardExpertTemplateJpaRepository scorecardExpertTemplateJpaRepository;
    private final ScorecardManagerAssigner scorecardManagerAssigner;
    private final com.cie.hr.domain.port.JobHistoryPort jobHistoryPort;

    public ScheduledTasks(CampaignJpaRepository campaignJpaRepository,
                          ScorecardJpaRepository scorecardJpaRepository,
                          StatusJpaRepository statusJpaRepository,
                          EmployeeJpaRepository employeeJpaRepository,
                          JobJpaRepository jobJpaRepository,
                          DerogationJpaRepository derogationJpaRepository,
                          SendCloseCampaignEmailEventListener sendCloseCampaignEmailEventListener,
                          ScorecardEventListener scorecardEventListener, CampaignQuery campaignQuery,
                          AsyncEmailBatchService asyncEmailBatchService,
                          LoginAttemptService loginAttemptService,
                          ScorecardManagerTemplateJpaRepository scorecardManagerTemplateJpaRepository,
                          ScorecardExpertTemplateJpaRepository scorecardExpertTemplateJpaRepository,
                          ScorecardManagerAssigner scorecardManagerAssigner,
                          com.cie.hr.domain.port.JobHistoryPort jobHistoryPort) {
        this.campaignJpaRepository = campaignJpaRepository;
        this.scorecardJpaRepository = scorecardJpaRepository;
        this.statusJpaRepository = statusJpaRepository;
        this.employeeJpaRepository = employeeJpaRepository;
        this.jobJpaRepository = jobJpaRepository;
        this.sendCloseCampaignEmailEventListener = sendCloseCampaignEmailEventListener;
        this.scorecardEventListener = scorecardEventListener;
        this.derogationJpaRepository = derogationJpaRepository;
        this.campaignQuery = campaignQuery;
        this.asyncEmailBatchService = asyncEmailBatchService;
        this.loginAttemptService = loginAttemptService;
        this.scorecardManagerTemplateJpaRepository = scorecardManagerTemplateJpaRepository;
        this.scorecardExpertTemplateJpaRepository = scorecardExpertTemplateJpaRepository;
        this.scorecardManagerAssigner = scorecardManagerAssigner;
        this.jobHistoryPort = jobHistoryPort;
    }

    /**
     * Historique des postes, toutes les dix minutes et au demarrage : rattrape
     * les mouvements faits hors des ecrans (import, base modifiee a la main).
     */
    @Scheduled(cron = "0 */10 * * * ?")
    public void scheduleTaskForJobHistory() {
        try {
            jobHistoryPort.sync();
        } catch (Exception e) {
            LOGGER.error("Historique des postes non mis a jour", e);
        }
    }

    /**
     * Expiration des derogations, toutes les trois heures et au demarrage.
     *
     * <p>Elle ne passait qu'a minuit, sans rattrapage : un serveur arrete ou
     * en veille a cette heure-la laissait les derogations expirees ouvertes,
     * leurs fiches modifiables et comptees dans le tableau de bord. Repasser
     * dessus est sans effet : une derogation deja expiree n'est pas
     * retraitee.</p>
     */
    @Scheduled(cron = "0 0 0,3,6,9,12,15,18,21 * * ?")
    public void scheduleTaskForDerogationStatusChanges() {
        LOGGER.info("Start scheduler Derogation");
        // All derogation with endDate >= Today
        List<DerogationEntity> derogations = derogationJpaRepository.findAllByExpiredAtBefore(LocalDate.now())
                .stream().filter(derogation -> !derogation.isDeleted()).toList();
        if (!derogations.isEmpty()) {
            Optional<StatusEntity> closed = statusJpaRepository.findByCode("2");
            derogations.forEach(derogation -> {
                boolean wasActive = !derogation.isDeleted();
                derogation.setDeleted(true);
                derogationJpaRepository.save(derogation);

                // La derogation avait rouvert la fiche ; son expiration la referme.
                // La campagne est terminee : la fiche ne doit plus attendre ni
                // note ni validation, qu'elle ait ete notee entre-temps ou non.
                if (wasActive && closed.isPresent()
                        && derogation.getEmployee() != null && derogation.getCampaign() != null) {
                    scorecardJpaRepository
                            .findByDeletedFalseAndAssessedIdAndCampaignId(
                                    derogation.getEmployee().getId(), derogation.getCampaign().getId())
                            .filter(scorecard -> scorecard.getStatus() == null
                                    || !"2".equals(scorecard.getStatus().getCode()))
                            .ifPresent(scorecard -> {
                                scorecard.setStatus(closed.get());
                                scorecard.setAutomaticClosed(true);
                                scorecardJpaRepository.save(scorecard);
                            });
                }
            });
        }
    }

    /**
     * Ouverture et cloture automatiques des campagnes, toutes les trois heures :
     * 0h, 3h, 6h, 9h, 12h, 15h, 18h et 21h.
     *
     * <p>Cette tache ne passait qu'une fois par jour, a 7h30. Le serveur
     * indisponible a cette minute precise — redemarrage, coupure, mise en
     * production — perdait la transition pour vingt-quatre heures, rien ne la
     * rattrapant. Huit passages par jour ramenent ce retard a trois heures au
     * plus.</p>
     *
     * <p>Repasser dessus ne produit aucun doublon : chaque etape est
     * conditionnee par le statut. L'ouverture ne vise que les campagnes « 0 »,
     * qui passent en « 1 » et ne sont donc plus candidates ; la cloture ne vise
     * que les « 1 ». Les courriels de demarrage ne partent qu'une fois.</p>
     */
    /** E-mail de fin de campagne a chaque agent qui avait une fiche. */
    private void sendCloseCampaignEmails(CampaignEntity campaign) {
        List<StartCampaignEvent> startCampaignEvents = new ArrayList<>();
        List<ScorecardEntity> scorecardEntityList = scorecardJpaRepository.findByDeletedFalseAndCampaignId(campaign.getId());
        scorecardEntityList.forEach(scorecard -> startCampaignEvents.add(new StartCampaignEvent(EmployeeMapper.toEmployeeDomain(scorecard.getAssessed()), ZonedDateTime.now(ZoneId.of("UTC")))));
        if (!startCampaignEvents.isEmpty()) {
            LOGGER.info("Send email closeCampaignEvents");
            try {
                sendCloseCampaignEmailEventListener.publishListWithParam(campaign.getStartDate(), startCampaignEvents);
            } catch (MessagingException | UnsupportedEncodingException e) {
                LOGGER.error("Error when sending email to", e);
            }
        }
    }

    @Scheduled(cron = "0 0 0,3,6,9,12,15,18,21 * * ?")
    public void scheduleTaskForCampaignStatusChanges() {
        LOGGER.info("Start scheduler");
        // All campaign with endDate >= Today
        Optional<CampaignEntity> campaignNotStartedEntity = campaignJpaRepository.findFirstByDeletedFalseAndEndDateLessThanEqualAndStatusCodeNot(new Date(), "2");
        if (campaignNotStartedEntity.isPresent()) {
            LOGGER.info("Find Campaign to close");
            boolean wasRunning = campaignNotStartedEntity.get().getStatus() != null
                    && "1".equals(campaignNotStartedEntity.get().getStatus().getCode());
            var statusNotStartedEntity = statusJpaRepository.findByCode("2");
            if (statusNotStartedEntity.isPresent()) {
                LOGGER.info("Find Closed Status");
                campaignNotStartedEntity.get().setStatus(statusNotStartedEntity.get());
                campaignJpaRepository.save(campaignNotStartedEntity.get());
                closeScorecardsOf(campaignNotStartedEntity.get(), statusNotStartedEntity.get());
                // Cette etape attrape d'abord toute campagne arrivee a echeance :
                // l'etape suivante ne trouvait donc plus rien, et l'e-mail de fin
                // ne partait jamais. Il part ici, pour une campagne qui etait en cours.
                if (wasRunning) {
                    sendCloseCampaignEmails(campaignNotStartedEntity.get());
                }
            }
        }

        // close all campaign with endDate < Today
        var statusCloseEntity = statusJpaRepository.findByCode("2");
        if (statusCloseEntity.isPresent()) {
            LOGGER.info("Find Closed Status");
            var today = new Date();
            LOGGER.info("Date {}", today.toInstant().toString());
            var campaignToClose = campaignJpaRepository.findByDeletedFalseAndEndDateLessThanEqualAndStatusCode(today, "1").stream().peek(e -> e.setStatus(statusCloseEntity.get())).toList();
            // if campaignToClose > 0 ==> send an email
            if (!campaignToClose.isEmpty()) {
                campaignJpaRepository.saveAll(campaignToClose);
            } else {
                LOGGER.info("No campaign to close");
            }

            campaignToClose.forEach(campaign -> closeScorecardsOf(campaign, statusCloseEntity.get()));

            campaignToClose.forEach(this::sendCloseCampaignEmails);
        }

        // Ouvrir, une fois seulement les clotures faites.
        //
        // L'ouverture s'intercalait entre les deux etapes de cloture et ne
        // regardait jamais s'il restait une campagne en cours : une campagne
        // dont la fin avait ete repoussee par-dela le debut de la suivante
        // laissait donc deux campagnes ouvertes. L'entreprise n'en mene qu'une
        // a la fois ; la regle est desormais ecrite plutot que supposee de
        // l'ordre des lignes.
        Optional<CampaignEntity> stillRunning = campaignJpaRepository.findFirstByStatusCodeAndDeletedFalse("1");
        if (stillRunning.isPresent()) {
            LOGGER.info("Ouverture differee : la campagne « {} » est encore en cours jusqu'au {}",
                    stillRunning.get().getName(), stillRunning.get().getEndDate());
            return;
        }

        Optional<CampaignEntity> campaignToOpen = campaignJpaRepository.findFirstByDeletedFalseAndStartDateLessThanEqualAndStatusCodeOrderByStartDateDesc(new Date(), "0");
        campaignToOpen.ifPresent(campaign -> campaignQuery.startCampaign(campaign.getId()));
    }

    @Scheduled(cron = "0 30 7 * * ?")
    public void scheduleTaskForScorecardStatusChanges() {
        // all validate scorecard
        var scorecards = scorecardJpaRepository.findByStatusNameAndEndDateDaysBefore("evaluated");
        scorecards.forEach(scorecard -> {
            Optional<EmployeeEntity> employee = employeeJpaRepository.findById(scorecard.getAssessed().getId());
            if (employee.isPresent()) {
                Optional<StatusEntity> status = statusJpaRepository.findByCode("2");
                if (status.isPresent()) {
                    scorecard.setStatus(status.get());
                    scorecard.setAutomaticClosed(true);
                    scorecardJpaRepository.save(scorecard);
                    ScorecardDomain scorecardDomain = ScorecardMapper.toDomain(scorecard);
                    var event = new ScorecardEvent(scorecardDomain.assessed(), ZonedDateTime.now());
                    try {
                        scorecardEventListener.publishOnClose(event);
                    } catch (MessagingException | UnsupportedEncodingException e) {
                        LOGGER.error(e.getMessage());
                    }
                }
            }
        });
    }

    @Scheduled(cron = "0 30 9 * * ?")
    public void scheduleTaskForScorecardNotEvaluated() {
        List<String> status = List.of("inProgress", "notStarted", "dispute");
        var campaign = campaignJpaRepository.findFirstByStatusCodeAndDeletedFalse("1");
        if (campaign.isPresent()) {
            Date endDate = campaign.get().getEndDate();
            Date today = new Date();
            long daysDifference = ChronoUnit.DAYS.between(today.toInstant(), endDate.toInstant());
            if (daysDifference <= 7) {
                var scorecards = scorecardJpaRepository.findAllByDeletedFalseAndCampaignIdAndStatusNameIn(campaign.get().getId(), status);
                List<String> managerEmail = new ArrayList<>();
                scorecards.forEach(scorecard -> {
                    ScorecardDomain scorecardDomain = ScorecardMapper.toDomain(scorecard);
                    ScorecardEvent event;
                    if (scorecardDomain.getManager() == null) {
                        JobEntity findEmployeeJob = jobJpaRepository.findByEmployeeId(scorecard.getAssessed().getId()).orElse(null);
                        if (findEmployeeJob != null) {
                            EmployeeEntity manager = findEmployeeJob.getParent() == null ? null : findEmployeeJob.getParent().getEmployee();
                            if (manager != null) {
                                if (managerEmail.isEmpty()) {
                                    EmployeeDomain employeeDomain = EmployeeMapper.toEmployeeDomain(manager);
                                    managerEmail.add(manager.getEmail());
                                    event = new ScorecardEvent(employeeDomain, ZonedDateTime.now());
                                } else if (managerEmail.stream().filter(e -> e.equals(manager.getEmail())).toList().isEmpty()) {
                                    EmployeeDomain employeeDomain = EmployeeMapper.toEmployeeDomain(manager);
                                    event = new ScorecardEvent(employeeDomain, ZonedDateTime.now());
                                    managerEmail.add(manager.getEmail());
                                } else event = null;
                            } else event = null;
                        } else event = null;
                    } else {
                        if (managerEmail.stream().filter(e -> e.equals(scorecardDomain.getManager().email())).toList().isEmpty()) {
                            managerEmail.add(scorecardDomain.getManager().email());
                            event = new ScorecardEvent(scorecardDomain.getManager(), ZonedDateTime.now());
                        } else event = null;
                    }
                    if (event != null) {
                        LOGGER.info("Send email notEvaluated");
                        try {
                            scorecardEventListener.publishOnNotEvaluated(event, Long.toString(daysDifference));
                        } catch (MessagingException | UnsupportedEncodingException e) {
                            LOGGER.error("Error when sending email");
                            LOGGER.error(e.getMessage());
                        }
                    }
                });
            }
        }
    }

    /**
     * Attribution des evaluateurs manquants, chaque nuit a 2h.
     *
     * <p>Le travail lui-meme vit dans {@link ScorecardManagerAssigner} : il est
     * partage avec l'ouverture d'une campagne, qui l'applique immediatement au
     * lieu d'attendre la nuit suivante.</p>
     */
    @Scheduled(cron = "0 0 2 * * ?")
    public void scheduleTaskForScorecardManagerUpdate() {
        LOGGER.info("Starting scheduled task: Scorecard Manager Update");

        Optional<CampaignEntity> activeCampaign = campaignJpaRepository.findFirstByStatusCodeAndDeletedFalse("1");

        if (activeCampaign.isEmpty()) {
            LOGGER.info("No active campaign found, skipping manager update");
            return;
        }

        scorecardManagerAssigner.assignMissingManagers(activeCampaign.get());
    }

    /**
     * Scheduled task to manage user accounts:
     * 1. Send credentials emails to users who haven't received them yet
     * 2. Unlock blocked users
     * Runs every 10 minutes
     */
    @Scheduled(cron = "0 */10 * * * ?")
    public void scheduleTaskForUserAccountManagement() {
        LOGGER.info("Start scheduler: User Account Management");
        
        // Part 1: Send credentials emails to users who haven't received them
        List<EmployeeEntity> usersWithoutEmails = employeeJpaRepository.findActiveUsersWithoutCredentialsEmail();
        
        if (!usersWithoutEmails.isEmpty()) {
            LOGGER.info("Found {} active users without credentials email", usersWithoutEmails.size());
            
            try {
                asyncEmailBatchService.sendCredentialsEmailsAsync(usersWithoutEmails)
                    .thenAccept(result -> {
                        LOGGER.info("Credentials email batch completed: {} sent, {} failed ({}% success rate)",
                            result.successCount(),
                            result.failureCount(),
                            String.format("%.2f", result.successRate()));
                        
                        if (result.hasFailures()) {
                            LOGGER.warn("Failed to send credentials email to: {}", 
                                String.join(", ", result.failedEmployees()));
                        }
                    })
                    .exceptionally(ex -> {
                        LOGGER.error("Error during credentials email batch: {}", ex.getMessage(), ex);
                        return null;
                    });
                    
            } catch (Exception e) {
                LOGGER.error("Error initiating credentials email batch: {}", e.getMessage(), e);
            }
        } else {
            LOGGER.info("No users without credentials email found");
        }
        
        // Part 2: Unlock blocked users
        List<EmployeeEntity> lockedUsers = employeeJpaRepository.findLockedUsers();
        
        if (!lockedUsers.isEmpty()) {
            LOGGER.info("Found {} locked users to unlock", lockedUsers.size());
            int unlockedCount = 0;
            
            for (EmployeeEntity user : lockedUsers) {
                try {
                    // Clear the login attempt cache
                    loginAttemptService.evictUserFromLoginAttemptCache(user.getEmail());
                    
                    // Unlock the user
                    user.setIsNotLocked(true);
                    user.setFailedAttempts(0);
                    user.setLastFailedAttempt(null);
                    employeeJpaRepository.save(user);
                    
                    unlockedCount++;
                    LOGGER.info("Unlocked user: {} - {} ({})", 
                        user.getEmployeeNumber(), 
                        user.getFullName(), 
                        user.getEmail());
                        
                } catch (Exception e) {
                    LOGGER.error("Error unlocking user {}: {}", 
                        user.getEmail(), e.getMessage(), e);
                }
            }
            
            LOGGER.info("User unlock completed: {} users unlocked", unlockedCount);
        } else {
            LOGGER.info("No locked users found");
        }
        
        LOGGER.info("User Account Management scheduler completed");
    }

    /**
     * Remonte la hiérarchie organisationnelle pour trouver un manager.
     * Cherche le chef de l'organisation parente qui a un employé assigné.
     * 
     * @param job Le poste de l'employé
     * @return L'employé manager ou null si aucun trouvé
     */
    /**
     * Cloture les fiches d'une campagne qui vient de se terminer.
     *
     * <p>La cloture d'une campagne ne touchait que la campagne. Les fiches, elles,
     * gardaient leur etat : une fiche notee restait « evaluee » tant que son
     * titulaire ne l'avait pas validee, et attendait donc une validation que
     * la fin de la campagne rendait impossible. La seule cloture automatique
     * existante — sept jours apres la notation — ignorait la campagne et
     * pouvait tomber bien apres sa fin.</p>
     *
     * <p>`automaticClosed` distingue ces fiches de celles que leur titulaire a
     * validees lui-meme. Et `evaluated_at`, qui reste nul, distingue celles qui
     * n'ont jamais ete notees : la cloture ne pretend pas qu'une evaluation a
     * eu lieu, elle constate que la campagne est finie.</p>
     */
    private void closeScorecardsOf(CampaignEntity campaign, StatusEntity closedStatus) {
        // Les fiches archivees (depart, changement de modele) sont cloturees
        // aussi : sinon elles gardaient leur ancien statut apres la campagne.
        List<ScorecardEntity> toClose = scorecardJpaRepository
                .findAllByCampaignId(campaign.getId())
                .stream()
                .filter(scorecard -> scorecard.getStatus() == null
                        || !"2".equals(scorecard.getStatus().getCode()))
                .peek(scorecard -> {
                    scorecard.setStatus(closedStatus);
                    scorecard.setAutomaticClosed(true);
                })
                .toList();

        if (toClose.isEmpty()) {
            LOGGER.info("Campagne « {} » : toutes les fiches etaient deja cloturees", campaign.getName());
            return;
        }

        scorecardJpaRepository.saveAll(toClose);
        LOGGER.info("Campagne « {} » : {} fiche(s) cloturee(s) avec elle", campaign.getName(), toClose.size());
    }

    /**
     * Exécuter la synchronisation des scorecards manquants au démarrage de l'application.
     *
     * <p>L'ouverture et la clôture des campagnes passent en premier : elles
     * décident quelle campagne est active, et les tâches suivantes la
     * cherchent. Les lancer après garantit qu'elles travaillent sur la bonne.</p>
     *
     * <p>Ce rattrapage existe parce qu'un passage manqué n'était jamais repris.
     * Le serveur arrêté, redémarré ou indisponible à l'heure dite — mise en
     * production, coupure, poste en veille — perdait la transition jusqu'au
     * passage suivant. Reprendre la tâche au démarrage ne produit aucun
     * doublon : chaque étape est conditionnée par le statut, et une campagne
     * déjà ouverte n'est plus candidate à l'ouverture.</p>
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        LOGGER.info("Application démarrée - Lancement des tâches initiales");
        scheduleTaskForJobHistory();
        try {
            scheduleTaskForCampaignStatusChanges();
        } catch (Exception e) {
            // Un échec ici ne doit pas empêcher le reste du démarrage.
            LOGGER.error("Rattrapage du statut des campagnes impossible au démarrage", e);
        }
        try {
            // Rattrapage des derogations expirees pendant un arret du serveur.
            scheduleTaskForDerogationStatusChanges();
        } catch (Exception e) {
            LOGGER.error("Expiration des dérogations impossible au démarrage", e);
        }
        cleanupInvalidScorecards();
        forceEnrollSpecificEmployees();
        scheduleTaskForMissingScorecards();
        try {
            // Meme raison que pour le statut des campagnes : une attribution
            // manquee a 2h du matin laissait toutes les fiches sans evaluateur
            // pendant vingt-quatre heures, et les listes d'evaluation vides.
            scheduleTaskForScorecardManagerUpdate();
        } catch (Exception e) {
            LOGGER.error("Attribution des evaluateurs impossible au démarrage", e);
        }
    }

    /**
     * Force enrollment for specific employees requested by support.
     * Runs once on startup.
     */
    private void forceEnrollSpecificEmployees() {
        LOGGER.info("Starting Forced Enrollment for specific employees...");
        List<String> specificEmails = List.of("adaka@cie.ci", "deliaka@cie.ci");
        
        try {
            Optional<CampaignEntity> activeCampaign = campaignJpaRepository.findFirstByStatusCodeAndDeletedFalse("1");
            if (activeCampaign.isEmpty()) {
                LOGGER.warn("Forced Enrollment Skipped: No active campaign found.");
                return;
            }
            
            Optional<StatusEntity> notStartedStatus = statusJpaRepository.findByCode("0");
            if (notStartedStatus.isEmpty()) {
                LOGGER.error("Forced Enrollment Failed: Status 'notStarted' not found.");
                return;
            }

            for (String email : specificEmails) {
                LOGGER.info("Processing forced enrollment for: {}", email);
                Optional<EmployeeEntity> employeeOpt = employeeJpaRepository.findByEmailAndDeletedFalse(email);
                
                if (employeeOpt.isEmpty()) {
                    LOGGER.warn("Employee not found: {}", email);
                    continue;
                }
                
                EmployeeEntity employee = employeeOpt.get();
                // Find active job (most recent)
                Optional<JobEntity> jobOpt = jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(employee.getId());
                
                if (jobOpt.isEmpty()) {
                    LOGGER.warn("No active job found for employee: {}", email);
                    continue;
                }
                
                boolean created = processMissingScorecardForJob(jobOpt.get(), activeCampaign.get(), notStartedStatus.get());
                if (created) {
                    LOGGER.info("SUCCESS: Forced enrollment complete for {}", email);
                } else {
                    LOGGER.warn("SKIPPED/FAILED: Forced enrollment for {} (Already exists or Missing Manager/Template/DG Exclusion)", email);
                }
            }
        } catch (Exception e) {
            LOGGER.error("Error during forced enrollment", e);
        }
    }


    /**
     * Nettoyer les scorecards invalides (sans templates) créés par erreur.
     */
    public void cleanupInvalidScorecards() {
        LOGGER.info("Start cleanup: Invalid Scorecards (missing templates)");
        try {
            List<ScorecardEntity> invalidScorecards = scorecardJpaRepository.findInvalidScorecards();
            
            if (!invalidScorecards.isEmpty()) {
                LOGGER.info("Found {} invalid scorecards to delete", invalidScorecards.size());
                scorecardJpaRepository.deleteAllInBatch(invalidScorecards);
                LOGGER.info("Cleanup completed: {} scorecards deleted", invalidScorecards.size());
            } else {
                LOGGER.info("No invalid scorecards found");
            }
        } catch (Exception e) {
            LOGGER.error("Error during invalid scorecards cleanup", e);
        }
    }

    /**
     * Tâche planifiée pour détecter et créer les scorecards manquants.
     * S'exécute chaque jour à 03:00 AM.
     * Détecte les employés avec un poste actif mais sans scorecard dans la campagne active.
     */
    @Scheduled(cron = "0 0 3 * * ?")
    public void scheduleTaskForMissingScorecards() {
        LOGGER.info("Start scheduler: Missing Scorecards Detection");
        
        try {
            Optional<CampaignEntity> activeCampaign = campaignJpaRepository.findFirstByStatusCodeAndDeletedFalse("1");
            
            if (activeCampaign.isEmpty()) {
                LOGGER.info("No active campaign found, skipping missing scorecards detection");
                return;
            }
            
            // Récupérer tous les jobs actifs avec un employé assigné
            List<JobEntity> jobsWithEmployees = jobJpaRepository.findAllByDeletedFalseAndEmployeeIdIsNotNull();
            
            if (jobsWithEmployees.isEmpty()) {
                LOGGER.info("No active jobs with employees found");
                return;
            }
            
            Optional<StatusEntity> notStartedStatus = statusJpaRepository.findByCode("0");
            if (notStartedStatus.isEmpty()) {
                LOGGER.error("Status 'notStarted' not found");
                return;
            }
            
            int createdCount = 0;
            CampaignEntity campaign = activeCampaign.get();
            
            
            for (JobEntity job : jobsWithEmployees) {
                if (processMissingScorecardForJob(job, campaign, notStartedStatus.get())) {
                    createdCount++;
                }
            }
            
            LOGGER.info("Missing Scorecards Detection completed: {} scorecards created", createdCount);
            
        } catch (Exception e) {
            LOGGER.error("Error during missing scorecards detection", e);
        }
    }

    private boolean processMissingScorecardForJob(JobEntity job, CampaignEntity campaign, StatusEntity notStartedStatus) {
        EmployeeEntity employee = job.getEmployee();
        if (employee == null || employee.isDeleted()) {
            return false;
        }

        // Vérifier si un scorecard existe déjà
        Optional<ScorecardEntity> existingScorecard = scorecardJpaRepository
                .findByDeletedFalseAndAssessedIdAndCampaignId(employee.getId(), campaign.getId());

        if (existingScorecard.isPresent()) {
            return false;
        }

        // Check if DG
        if (job.getGrade() != null && ("DG".equalsIgnoreCase(job.getGrade().getCode()) || job.getGrade().getRank() != null && job.getGrade().getRank() == 0)) {
            LOGGER.info("Skipping DG: Scorecard creation for: {}", employee.getEmail());
            return false;
        }

        // Assigner le manager via la hiérarchie organisationnelle
        EmployeeEntity manager = scorecardManagerAssigner.findManagerFor(job);
        if (manager == null) {
            LOGGER.warn("SKIPPING: No manager found for employee {} ({}) - Cannot create scorecard",
                    employee.getFullName(), employee.getEmail());
            return false;
        }

        // Créer le scorecard manquant
        boolean isExpert = job.getGrade() != null && "CE".equals(job.getGrade().getCode());

        ScorecardEntity newScorecard = ScorecardEntity.builder()
                .campaign(campaign)
                .assessed(employee)
                .status(notStartedStatus)
                .automaticClosed(false)
                .build();
        newScorecard.setManager(manager);

        // Copier les infos du job
        if (job.getOrganization() != null && job.getGrade() != null) {
            JobEmbeddedEntity jobEmbedded = new JobEmbeddedEntity(
                    job.getTitle(),
                    job.getCode(),
                    job.getOrganization().getName(),
                    job.getGrade().getName(),
                    job.getOrganization().getType() != null
                            ? job.getOrganization().getType().getName() : null
            );
            newScorecard.setJob(jobEmbedded);
        }

        // Créer le template approprié (manager ou expert)
        if (isExpert) {
            Optional<ScorecardExpertTemplateEntity> expertTemplate = scorecardExpertTemplateJpaRepository.findFirstByTypeAndActiveTrue(2);
            if (expertTemplate.isPresent()) {
                ScorecardForExpert expertForm = getScorecardForExpert(job, expertTemplate.get());
                EvaluationScorecardExpert evaluationScorecardExpert = new EvaluationScorecardExpert(campaign.getId(), 0d, notStartedStatus.getName(), expertForm);
                newScorecard.setExpertTemplate(evaluationScorecardExpert);
                LOGGER.info("Creating expert scorecard for employee {} ({})",
                        employee.getFullName(), employee.getEmail());
            } else {
                LOGGER.error("No active expert template found for employee {}", employee.getEmail());
                return false; // Skip if no template found
            }
        } else {
            Optional<ScorecardManagerTemplateEntity> managerTemplate = scorecardManagerTemplateJpaRepository.findFirstByTypeAndActiveTrue(1);
            if (managerTemplate.isPresent()) {
                ScorecardForManagerForm managerForm = getScorecardForManagerForm(job, managerTemplate.get());
                EvaluationScorecardManager evaluationScorecardManager = new EvaluationScorecardManager(campaign.getId(), 0d, notStartedStatus.getName(), managerForm);
                newScorecard.setManagerTemplate(evaluationScorecardManager);
                LOGGER.info("Creating manager scorecard for employee {} ({})",
                        employee.getFullName(), employee.getEmail());
            } else {
                LOGGER.error("No active manager template found for employee {}", employee.getEmail());
                return false; // Skip if no template found
            }
        }

        newScorecard.setId(com.fasterxml.uuid.Generators.timeBasedEpochGenerator().generate());
        scorecardJpaRepository.save(newScorecard);
        return true;
    }

    private ScorecardForExpert getScorecardForExpert(JobEntity job, ScorecardExpertTemplateEntity scorecardForExpert) {
        ScorecardForExpert expertForm = scorecardForExpert.getValues();
        FormSpecialSection specialSection = expertForm.sectionB();

        if (job.getJobTemplate() != null) {
            List<FormSpecialLine> jobLines = job.getJobTemplate().lines();
            FormSpecialSection section = new FormSpecialSection(specialSection.title(), specialSection.note(), specialSection.type(), jobLines, specialSection.coefficient(), false);
            expertForm = new ScorecardForExpert(expertForm.sectionA(), section, expertForm.sectionC(), expertForm.sectionD());
        }
        return expertForm;
    }

    private ScorecardForManagerForm getScorecardForManagerForm(JobEntity job, ScorecardManagerTemplateEntity scorecardTemplate) {
        ScorecardForManagerForm formManager = scorecardTemplate.getValues();
        FormSpecialSection specialSection = formManager.sectionD();

        if (job.getJobTemplate() != null) {
            List<FormSpecialLine> jobLines = job.getJobTemplate().lines();
            FormSpecialSection section = new FormSpecialSection(specialSection.title(), specialSection.note(), specialSection.type(), jobLines, specialSection.coefficient(), false);
            formManager = new ScorecardForManagerForm(formManager.sectionA(), formManager.sectionB(), formManager.sectionC(), section, formManager.sectionE(), formManager.sectionF());
        }
        return formManager;
    }
}

