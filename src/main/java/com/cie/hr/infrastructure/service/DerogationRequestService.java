package com.cie.hr.infrastructure.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.cie.hr.application.command.GiveDerogationCommand;
import com.cie.hr.common.exception.ApplicationException;
import com.cie.hr.common.security.port.CustomAuthenticationManager;
import com.cie.hr.domain.usecase.EmployeeUseCases;
import com.cie.hr.infrastructure.entity.CampaignEntity;
import com.cie.hr.infrastructure.entity.DerogationRequestEntity;
import com.cie.hr.infrastructure.entity.EmployeeEntity;
import com.cie.hr.infrastructure.entity.JobEntity;
import com.cie.hr.infrastructure.entity.ScorecardEntity;
import com.cie.hr.infrastructure.repository.CampaignJpaRepository;
import com.cie.hr.infrastructure.repository.DerogationRequestJpaRepository;
import com.cie.hr.infrastructure.repository.EmployeeJpaRepository;
import com.cie.hr.infrastructure.repository.JobJpaRepository;
import com.cie.hr.infrastructure.repository.ScorecardJpaRepository;
import com.cie.hr.infrastructure.service.viewmodel.DerogationRequestVm;
import com.fasterxml.uuid.Generators;

/**
 * Demandes de derogation : l'agent forme, la DRH instruit.
 *
 * <p>Une derogation rouvre la notation d'une fiche apres la cloture de sa
 * campagne, et seule la DRH peut l'octroyer. Un agent que personne n'avait
 * note n'avait donc aucun moyen de le signaler depuis l'application : sa fiche
 * restait a 0/20 et la campagne se fermait dessus.</p>
 *
 * <p>Il peut desormais former une demande, que la DRH accorde — la derogation
 * est alors posee par le chemin habituel — ou refuse, avec un motif dans les
 * deux cas.</p>
 */
@Service
public class DerogationRequestService {

    private static final String RH = "RH";
    private static final String RHU = "RHU";

    private final DerogationRequestJpaRepository derogationRequestJpaRepository;
    private final EmployeeJpaRepository employeeJpaRepository;
    private final CampaignJpaRepository campaignJpaRepository;
    private final ScorecardJpaRepository scorecardJpaRepository;
    private final JobJpaRepository jobJpaRepository;
    private final CustomAuthenticationManager customAuthenticationManager;
    private final EmployeeUseCases employeeUseCases;
    private final Logger LOGGER = LoggerFactory.getLogger(getClass());

    public DerogationRequestService(DerogationRequestJpaRepository derogationRequestJpaRepository,
                                    EmployeeJpaRepository employeeJpaRepository,
                                    CampaignJpaRepository campaignJpaRepository,
                                    ScorecardJpaRepository scorecardJpaRepository,
                                    JobJpaRepository jobJpaRepository,
                                    CustomAuthenticationManager customAuthenticationManager,
                                    EmployeeUseCases employeeUseCases) {
        this.derogationRequestJpaRepository = derogationRequestJpaRepository;
        this.employeeJpaRepository = employeeJpaRepository;
        this.campaignJpaRepository = campaignJpaRepository;
        this.scorecardJpaRepository = scorecardJpaRepository;
        this.jobJpaRepository = jobJpaRepository;
        this.customAuthenticationManager = customAuthenticationManager;
        this.employeeUseCases = employeeUseCases;
    }

    // ------------------------------------------------------------- l'agent

    /** Forme une demande sur sa propre fiche restee sans note. */
    public UUID create(UUID campaignId, String reason) {
        EmployeeEntity caller = currentEmployee();

        String motive = reason == null ? "" : reason.trim();
        if (motive.isEmpty()) {
            throw new ApplicationException("Veuillez indiquer le motif de votre demande");
        }

        CampaignEntity campaign = campaignJpaRepository.findById(campaignId)
                .orElseThrow(() -> new ApplicationException("Cette campagne n'existe pas"));

        if (campaign.getStatus() == null || !"2".equals(campaign.getStatus().getCode())) {
            throw new ApplicationException("Une derogation ne se demande que sur une campagne terminee");
        }

        // La derogation n'est octroyable que sur la DERNIERE campagne close :
        // `giveDerogation` refuse toute autre. Accepter ici une demande sur une
        // campagne plus ancienne, c'est enregistrer une demande que la DRH ne
        // pourra jamais accorder.
        boolean isLastClosed = campaignJpaRepository
                .findFirstByStatusCodeAndDeletedFalseOrderByEndDateDesc("2")
                .map(last -> last.getId().equals(campaign.getId()))
                .orElse(false);
        if (!isLastClosed) {
            throw new ApplicationException("Une derogation ne se demande que sur la derniere campagne terminee");
        }

        ScorecardEntity scorecard = scorecardJpaRepository
                .findByDeletedFalseAndAssessedIdAndCampaignId(caller.getId(), campaignId)
                .orElseThrow(() -> new ApplicationException("Vous n'avez pas de fiche sur cette campagne"));

        if (scorecard.getEvaluated_at() != null) {
            throw new ApplicationException("Votre fiche a ete notee : une derogation n'a pas lieu d'etre");
        }

        derogationRequestJpaRepository
                .findFirstByDeletedFalseAndEmployeeIdAndCampaignIdAndStatus(
                        caller.getId(), campaignId, DerogationRequestEntity.PENDING)
                .ifPresent(existing -> {
                    throw new ApplicationException("Votre demande est deja enregistree et en attente de traitement");
                });

        DerogationRequestEntity request = DerogationRequestEntity.builder()
                .employee(caller)
                .campaign(campaign)
                .reason(motive)
                .status(DerogationRequestEntity.PENDING)
                .build();
        request.setId(Generators.timeBasedEpochGenerator().generate());

        derogationRequestJpaRepository.save(request);
        LOGGER.info("Demande de derogation formee par {} sur la campagne {}",
                caller.getEmployeeNumber(), campaign.getName());
        return request.getId();
    }

    /** Les demandes de l'appelant, pour que son ecran sache ou elles en sont. */
    public List<DerogationRequestVm> mine() {
        return derogationRequestJpaRepository
                .findByDeletedFalseAndEmployeeIdOrderByCreatedDesc(currentEmployee().getId())
                .stream().map(this::toVm).toList();
    }

    // ---------------------------------------------------------------- la DRH

    /** Les demandes d'une campagne, pour instruction. */
    public List<DerogationRequestVm> ofCampaign(UUID campaignId) {
        requireHumanResources();
        return derogationRequestJpaRepository
                .findByDeletedFalseAndCampaignIdOrderByCreatedDesc(campaignId)
                .stream().map(this::toVm).toList();
    }

    /**
     * Accorde ou refuse une demande.
     *
     * <p>L'accord pose la derogation par le chemin habituel — memes controles,
     * meme objet : la demande ne cree pas une seconde facon de deroger.</p>
     */
    public UUID handle(UUID requestId, boolean accepted, String reason, LocalDate expiredAt) {
        EmployeeEntity caller = requireHumanResources();

        DerogationRequestEntity request = derogationRequestJpaRepository.findById(requestId)
                .orElseThrow(() -> new ApplicationException("Cette demande n'existe pas"));

        if (!DerogationRequestEntity.PENDING.equals(request.getStatus())) {
            throw new ApplicationException("Cette demande a deja ete traitee");
        }

        String motive = reason == null ? "" : reason.trim();
        if (motive.isEmpty()) {
            throw new ApplicationException(accepted
                    ? "Veuillez indiquer le motif de l'accord"
                    : "Veuillez indiquer le motif du refus");
        }

        if (accepted) {
            if (expiredAt == null) {
                throw new ApplicationException("Veuillez indiquer la date jusqu'a laquelle la derogation reste ouverte");
            }
            employeeUseCases.giveDerogation(new GiveDerogationCommand(
                    request.getEmployee().getId(), request.getCampaign().getId(), expiredAt));
        }

        request.setStatus(accepted ? DerogationRequestEntity.ACCEPTED : DerogationRequestEntity.REFUSED);
        request.setHandledBy(caller);
        request.setHandledAt(Instant.now());
        request.setHandledReason(motive);
        derogationRequestJpaRepository.save(request);

        return request.getId();
    }

    // -------------------------------------------------------------- interne

    private EmployeeEntity currentEmployee() {
        String currentUser = customAuthenticationManager.getCurrentUser();
        if (currentUser == null || currentUser.isEmpty()) {
            throw new ApplicationException("Vous devez etre connecte pour effectuer cette action");
        }
        return employeeJpaRepository.findByEmailAndDeletedFalse(currentUser)
                .orElseThrow(() -> new ApplicationException("Cet utilisateur n'existe pas"));
    }

    private EmployeeEntity requireHumanResources() {
        EmployeeEntity caller = currentEmployee();
        String code = caller.getProfile() == null ? "" : caller.getProfile().getCode();
        if (!RH.equals(code) && !RHU.equals(code)) {
            throw new ApplicationException("Vous n'avez pas le droit pour effectuer cette action");
        }
        return caller;
    }

    private DerogationRequestVm toVm(DerogationRequestEntity request) {
        EmployeeEntity employee = request.getEmployee();
        Optional<JobEntity> job = employee == null
                ? Optional.empty()
                : jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(employee.getId());

        return new DerogationRequestVm(
                request.getId(),
                employee == null ? null : employee.getId(),
                employee == null ? null : (employee.getLastname() + " " + employee.getFirstname()).trim(),
                employee == null ? null : employee.getEmployeeNumber(),
                job.map(JobEntity::getTitle).orElse(null),
                request.getCampaign() == null ? null : request.getCampaign().getName(),
                request.getCampaign() == null ? null : request.getCampaign().getId(),
                request.getReason(),
                request.getStatus(),
                request.getHandledBy() == null ? null
                        : (request.getHandledBy().getLastname() + " " + request.getHandledBy().getFirstname()).trim(),
                request.getHandledAt(),
                request.getHandledReason(),
                request.getCreated());
    }
}
