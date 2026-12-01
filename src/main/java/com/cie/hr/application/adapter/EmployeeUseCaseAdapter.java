package com.cie.hr.application.adapter;

import com.cie.hr.application.command.*;
import com.cie.hr.common.event.CreateEmployeeEvent;
import com.cie.hr.common.event.OnResetPasswordEvent;
import com.cie.hr.common.event.publish.CreateEmployeeRequestMessagePublisher;
import com.cie.hr.common.event.publish.OnResetPasswordRequestMessagePublisher;
import com.cie.hr.common.exception.ApplicationException;
import com.cie.hr.common.security.port.CustomAuthenticationManager;
import com.cie.hr.common.security.service.LoginAttemptService;
import com.cie.hr.common.security.service.PasswordResetRequestLimiter;
import com.cie.hr.common.utils.CheckRHEmployee;
import com.cie.hr.common.utils.PasswordValidator;
import com.cie.hr.common.utils.ScorecardUtils;
import com.cie.hr.domain.entity.*;
import com.cie.hr.domain.port.*;
import com.cie.hr.domain.usecase.EmployeeUseCases;
import com.cie.hr.domain.usecase.JobUseCases;
import com.cie.hr.domain.valueobject.EmployeeId;
import com.fasterxml.uuid.Generators;
import jakarta.mail.MessagingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import static com.cie.hr.common.constant.Constant.EMAIL_ALREADY_EXISTS;
import static com.cie.hr.common.constant.Constant.NO_USER_FOUND_BY_EMAIL;

/**
 * @author Koty BLEU
 * @created 02/05/2023
 * @project hr
 */
@Component
public class EmployeeUseCaseAdapter implements EmployeeUseCases {

    private final EmployeeRepositoryPort employeeRepository;

    private final DelegationRepositoryPort delegationRepositoryPort;

    private final ProfileRepositoryPort profileRepositoryPort;

    private final JobRepositoryPort jobRepositoryPort;

    private final CustomAuthenticationManager authenticatePort;

    private final DerogationRepositoryPort derogationRepositoryPort;

    private final CampaignRepositoryPort campaignRepositoryPort;

    private final ScoreCardRepositoryPort scoreCardRepositoryPort;

    private final StatusRepositoryPort statusRepositoryPort;

    private final CheckRHEmployee checkRHEmployee;

    private final Logger LOGGER = LoggerFactory.getLogger(getClass());

    private final OnResetPasswordRequestMessagePublisher onResetPasswordRequestMessagePublisher;

    private final CreateEmployeeRequestMessagePublisher createEmployeeRequestMessagePublisher;

    private final ScorecardUtils scorecardUtils;

    private final LoginAttemptService loginAttemptService;

    private final PasswordResetRequestLimiter passwordResetRequestLimiter;

    private final JobUseCases jobUseCases;

    private final EmployeeDeparturePort employeeDeparturePort;

    private final JobHistoryPort jobHistoryPort;

    public EmployeeUseCaseAdapter(EmployeeRepositoryPort employeeRepository, DelegationRepositoryPort delegationRepositoryPort,
                                  ProfileRepositoryPort profileRepositoryPort, JobRepositoryPort jobRepositoryPort,
                                  CustomAuthenticationManager authenticatePort, DerogationRepositoryPort derogationRepositoryPort,
                                  CampaignRepositoryPort campaignRepositoryPort, ScoreCardRepositoryPort scoreCardRepositoryPort,
                                  StatusRepositoryPort statusRepositoryPort, CheckRHEmployee checkRHEmployee,
                                  OnResetPasswordRequestMessagePublisher onResetPasswordRequestMessagePublisher,
                                  CreateEmployeeRequestMessagePublisher createEmployeeRequestMessagePublisher,
                                  ScorecardUtils scorecardUtils, LoginAttemptService loginAttemptService,
                                  PasswordResetRequestLimiter passwordResetRequestLimiter,
                                  JobUseCases jobUseCases,
                                  EmployeeDeparturePort employeeDeparturePort,
                                  JobHistoryPort jobHistoryPort) {
        this.employeeRepository = employeeRepository;
        this.delegationRepositoryPort = delegationRepositoryPort;
        this.profileRepositoryPort = profileRepositoryPort;
        this.jobRepositoryPort = jobRepositoryPort;
        this.authenticatePort = authenticatePort;
        this.derogationRepositoryPort = derogationRepositoryPort;
        this.campaignRepositoryPort = campaignRepositoryPort;
        this.scoreCardRepositoryPort = scoreCardRepositoryPort;
        this.statusRepositoryPort = statusRepositoryPort;
        this.checkRHEmployee = checkRHEmployee;
        this.onResetPasswordRequestMessagePublisher = onResetPasswordRequestMessagePublisher;
        this.createEmployeeRequestMessagePublisher = createEmployeeRequestMessagePublisher;
        this.scorecardUtils = scorecardUtils;
        this.loginAttemptService = loginAttemptService;
        this.passwordResetRequestLimiter = passwordResetRequestLimiter;
        this.jobUseCases = jobUseCases;
        this.employeeDeparturePort = employeeDeparturePort;
        this.jobHistoryPort = jobHistoryPort;
    }

    @Override
    public UUID createEmployee(CreateEmployeeCommand command) throws MessagingException, IOException {
        command.checkValidity();
        var currentUser = authenticatePort.getCurrentUser();

        var createdBy = employeeRepository.findByEmail(currentUser);
        Integer access;
        if (createdBy.isEmpty()) {
            throw new ApplicationException("Vous n'avez pas le droit pour effectuer cette action");
        } else {
            if (checkRHEmployee.employeeIsNotRH()) {
                throw new ApplicationException("Vous n'avez pas le droit pour effectuer cette action");
            }
        }

        // Get User Profile
        var profile = profileRepositoryPort.findById(command.profileId());

        if (profile.isEmpty()) {
            throw new ApplicationException("Ce profil n'existe pas");
        }

        var employeeNumber = command.employeeNumber();

        if (!employeeNumber.isBlank() && employeeNumber.length() > 7) {
            throw new ApplicationException("Le matricule ne doit pas excéder sept(07) caractères.");
        }

        if (!employeeNumber.isBlank()) {
            var checkUniqueNumber = employeeRepository.findByEmployeeNumber(command.employeeNumber());
            if (checkUniqueNumber.isPresent()) {
                throw new ApplicationException("Ce matricule existe déjà");
            }
        }

        var checkEmail = employeeRepository.findByEmail(command.email().strip().toLowerCase());
        if (checkEmail.isPresent()) {
            throw new ApplicationException(EMAIL_ALREADY_EXISTS);
        }

        Job job = null;
        if (command.jobId() != null) {
            var findJob = jobRepositoryPort.findById(command.jobId());
            if (findJob.isEmpty()) {
                throw new ApplicationException("Ce poste n'existe pas");
            }

            job = findJob.get();

            if (job.getEmployeeId() != null) {
                throw new ApplicationException("Un employé est déjà affecté à ce poste");
            }
        }

        var employeeId = new EmployeeId(Generators.timeBasedEpochGenerator().generate());

        try {
            access = command.accessLevel() == null ? null : Integer.valueOf(command.accessLevel());
        } catch (ApplicationException ex) {
            throw new ApplicationException("Le niveau d'accès doit être compris entre 0 et 4");
        }

        // Check if it's active campaign
        var checkCampaign = campaignRepositoryPort.findFirstByStatusCode("1");
        var status = statusRepositoryPort.findByCode("1");
        if (status.isEmpty()) {
            throw new ApplicationException("Ce statut n'existe pas");
        }

        var employee = EmployeeDomain.newBuilder()
                .employeeId(employeeId)
                .profile(profile.get())
                .email(command.email().strip().toLowerCase())
                .firstname(command.firstname())
                .lastname(command.lastname())
                .employeeNumber(employeeNumber.toUpperCase())
                .accessLevel(access)
                .active(true)
                .isNotLocked(true)
                .isFirstConnect(true)
                .isDeleted(false)
                .sendAccountIdEmail(checkCampaign.isPresent())
                .build();

        this.employeeRepository.save(employee);

        if (job != null) {
            job.setEmployeeId(employee);
            jobRepositoryPort.updateAndSave(job);
            try {
                jobHistoryPort.sync();
            } catch (Exception e) {
                LOGGER.error("Historique des postes non mis a jour", e);
            }
        }


        if (job != null && checkCampaign.isPresent()) {
            var grade = job.getGrade().getCode();
            var statusNotStarted = statusRepositoryPort.findByCode("0");

            if (statusNotStarted.isEmpty()) {
                throw new ApplicationException("Ce statut n'existe pas");
            }

            // Find if scorecard already exist
            var findScorecard = scoreCardRepositoryPort.findByAssessed_IdAndCampaignId(employee.getId().getValue(), checkCampaign.get().getId());

            findScorecard.ifPresent(scoreCardRepositoryPort::delete);

            boolean isManager = !grade.equals("CE");
            ScorecardDomain scorecard = isManager ? scorecardUtils.createScorecardForManager(job, checkCampaign.get(), employee, statusNotStarted.get()) : scorecardUtils.createScorecardForExpert(job, checkCampaign.get(), employee, statusNotStarted.get());
            this.scoreCardRepositoryPort.save(scorecard);
        }

        if (employee.sendAccountIdEmail()) {
            var event = new CreateEmployeeEvent(employee, ZonedDateTime.now(ZoneId.of("UTC")));
            createEmployeeRequestMessagePublisher.publish(event);
        }
        return employee.getId().getValue();
    }

    @Override
    public EmployeeDomain updateEmployee(UpdateEmployeeCommand command) {
        command.checkValidity();
        var currentUser = authenticatePort.getCurrentUser();

        var modifiedBy = employeeRepository.findByEmail(currentUser);

        if (modifiedBy.isEmpty()) {
            throw new ApplicationException("Vous n'avez pas le droit pour effectuer cette action");
        } else {
            if (checkRHEmployee.employeeIsNotRH()) {
                throw new ApplicationException("Vous n'avez pas le droit pour effectuer cette action");
            }
        }

        // Get User Profile
        var profile = profileRepositoryPort.findById(command.profileId());

        var employeeToUpdate = employeeRepository.findById(command.employeeId());

        if (employeeToUpdate.isEmpty()) {
            throw new ApplicationException("Employée introuvable");
        }

        if (profile.isEmpty()) {
            throw new ApplicationException("Ce profil n'existe pas");
        }

        var employeeNumber = command.employeeNumber();

        if (!employeeNumber.isBlank() && employeeNumber.length() > 7) {
            throw new ApplicationException("Le matricule ne doit pas excéder sept(07) caractères.");
        }

        var checkEmail = employeeRepository.findByEmail(command.email().strip().toLowerCase());
        if (checkEmail.isPresent() && !employeeToUpdate.get().id().equals(checkEmail.get().id())) {
            throw new ApplicationException(EMAIL_ALREADY_EXISTS);
        }

        if (!employeeNumber.isBlank()) {
            var checkUniqueNumber = employeeRepository.findByEmployeeNumber(command.employeeNumber());
            if (checkUniqueNumber.isPresent() && !employeeToUpdate.get().id().equals(checkUniqueNumber.get().id())) {
                throw new ApplicationException("Ce matricule existe déjà");
            }
        }

        var firstName = command.firstname().strip();
        if (Objects.equals(firstName, "")) {
            firstName = employeeToUpdate.get().firstname();
        }

        var lastName = command.lastname().strip();
        if (Objects.equals(lastName, "")) {
            lastName = employeeToUpdate.get().lastname();
        }

        Integer accessLevel = command.accessLevel() == null ? null : Integer.valueOf(command.accessLevel());

        // L'employe est RECONSTRUIT a partir de l'existant, et non a partir de
        // rien.
        //
        // Le formulaire ne porte que six champs. L'objet etait pourtant bati
        // avec ces six-la seulement, les autres prenant les valeurs par defaut
        // du constructeur — `false` pour les booleens, `null` pour le mot de
        // passe. Le mappeur recopiant tout ce qui differe de l'entite, chaque
        // enregistrement desactivait le compte, le verrouillait et EFFACAIT le
        // mot de passe de l'agent, qui ne pouvait plus se connecter.
        EmployeeDomain existing = employeeToUpdate.get();

        var employeeBuilder = EmployeeDomain.newBuilder()
                // Ce que le formulaire modifie.
                .profile(profile.get())
                .email(command.email().strip().toLowerCase())
                .firstname(firstName)
                .lastname(lastName)
                .employeeNumber(employeeNumber.toUpperCase())
                .accessLevel(accessLevel)
                // Ce qu'il ne touche pas, et qui doit survivre tel quel.
                .password(existing.password())
                .active(existing.isActive())
                .isNotLocked(existing.isNotLocked())
                .isFirstConnect(existing.isFirstConnect())
                .isDeleted(existing.isDeleted())
                .sendAccountIdEmail(existing.sendAccountIdEmail())
                .token(existing.token());

        // Ces deux-la ne se chainent pas : leurs methodes ne rendent pas le
        // constructeur. L'historique des mots de passe part d'une liste VIDE,
        // que le mappeur recopierait par-dessus celui de l'agent.
        employeeBuilder.changeExpiredDate(existing.changeExpiredDate());
        employeeBuilder.passwordStores(existing.passwordStores());

        var employee = employeeBuilder.build();
        employee.setId(new EmployeeId(existing.id()));
        this.employeeRepository.updateAndSave(employee);

        return employee;
    }

    @Override
    public EmployeeDomain authentication(AuthenticationCommand command) {
        command.checkValidity();
        var email = command.email().strip().toLowerCase();
        var password = command.password();

        Boolean authenticate = this.authenticatePort.authenticate(email, password);
        if (authenticate) {
            // Compte actif d'abord ; a defaut, compte desactive (consultation seule).
            return this.employeeRepository.findByEmail(email)
                    .or(() -> this.employeeRepository.findDeactivatedByEmail(email))
                    .orElseThrow(() -> new ApplicationException(NO_USER_FOUND_BY_EMAIL + email));
        } else {
            LOGGER.info("User is not authenticate");
            return null;
        }
    }

    @Override
    public UUID initChangePassword(ForgotPasswordCommand command) throws MessagingException, UnsupportedEncodingException {
        command.checkValidity();
        var email = command.email().strip().toLowerCase();
        Optional<EmployeeDomain> employee = this.employeeRepository.findByEmail(email);
        if (employee.isEmpty()) {
            throw new ApplicationException("Cet e-mail n'existe pas");
        }

        // La premiere connexion envoie aussi un code (choix du mot de passe) :
        // elle ne compte pas dans la limite du « mot de passe oublie ».
        if (!employee.get().isFirstConnect() && !passwordResetRequestLimiter.tryConsume(email)) {
            throw new ApplicationException("Vous avez atteint la limite de "
                    + PasswordResetRequestLimiter.MAXIMUM_REQUESTS_PER_DAY
                    + " demandes de code pour aujourd'hui. Réessayez demain ou contactez la DRH.");
        }

        var event = new OnResetPasswordEvent(employee.get(), ZonedDateTime.now(ZoneId.of("UTC")));
        onResetPasswordRequestMessagePublisher.publish(event);

        return employee.get().id();
    }

    @Override
    public Boolean delegateNotation(DelegateNotationCommand command) {
        command.checkValidity();

        var currentUser = authenticatePort.getCurrentUser();

        var giver = employeeRepository.findByEmail(currentUser);
        if (giver.isEmpty()) {
            throw new ApplicationException("Vous n'êtes pas autorisé à effectuer cette action");
        }
        EmployeeDomain giverEmployee = giver.get();

        ScorecardDomain findScorecard = scoreCardRepositoryPort.findByAssessed_IdAndCampaignId(command.employeeId(), command.campaignId()).orElse(null);
        if (findScorecard == null) {
            throw new ApplicationException("Cette employée n'a pas de fiche d'évaluation");
        }

        EmployeeDomain employee = findScorecard.assessed();
        Campaign campaign = findScorecard.campaign();

        Status status = campaign.getStatus();
        if (!status.getCode().equals("1")) {
            throw new ApplicationException("La délégation n'est possible que lors d'une campagne active");
        }

        EmployeeDomain receiver = employeeRepository.findById(command.receiverId()).orElse(null);

        if (receiver == null) {
            throw new ApplicationException("Le collaborateur relais choisi n'existe pas");
        }

        if (receiver.id().equals(employee.id())) {
            throw new ApplicationException("Un agent ne peut pas être désigné pour noter sa propre fiche");
        }

        if (receiver.id().equals(giverEmployee.id())) {
            throw new ApplicationException("Vous êtes déjà l'évaluateur de cette fiche");
        }

        // Le RH delegue au nom de l'evaluateur : le controle ci-dessus ne
        // suffit pas. Confier la fiche a celui qui la note deja ne changeait
        // rien, mais enregistrait une delegation fictive.
        EmployeeDomain currentManager = findScorecard.manager();
        if (currentManager != null && receiver.id().equals(currentManager.id())) {
            throw new ApplicationException(receiver.lastname() + " " + receiver.firstname()
                    + " est déjà l'évaluateur de cette fiche");
        }

        // Find employee job
        Job employeeJob = jobRepositoryPort.findByEmployeeId(command.employeeId()).orElse(null);

        if (employeeJob == null) {
            throw new ApplicationException("Cet employée n'a pas de poste");
        }

        // Find receive job
        Job receiverJob = jobRepositoryPort.findByEmployeeId(command.receiverId()).orElse(null);

        if (receiverJob == null) {
            throw new ApplicationException("Le destinataire n'a pas de poste");
        }

        // Le sommet de la hierarchie, c'est le rang 0 — et non le rang 1, qui
        // designe les conseillers et experts. La comparaison n'a de sens que si
        // les deux grades portent effectivement un rang.
        Integer assessedRank = employeeJob.getGrade() == null ? null : employeeJob.getGrade().getRank();
        Integer receiverRank = receiverJob.getGrade() == null ? null : receiverJob.getGrade().getRank();

        if (assessedRank == null || receiverRank == null) {
            throw new ApplicationException("Le grade de l'évalué ou celui du relais n'est pas renseigné");
        }

        if (assessedRank != 0 && receiverRank >= assessedRank) {
            throw new ApplicationException("Un agent ne peut être noté que par un autre d'un grade supérieur au sien");
        }

        // Find if delegation is another delegation
        var checkDelegation = delegationRepositoryPort.findByEmployeeIdAndCampaignId(employee.id(), campaign.getId());

        if (checkDelegation.isPresent() && !Boolean.TRUE.equals(checkDelegation.get().getDeleted())) {
            throw new ApplicationException("Il n'est pas possible de déléguer une délégation");
        }

        // Autorisation : l'evaluateur d'une fiche est celui que la fiche
        // designe (`scorecards.manager_id`), pas le titulaire du poste parent
        // dans l'organigramme. Les deux divergent pour la grande majorite des
        // fiches — l'arbre des postes est incomplet — et s'y fier interdisait
        // la delegation a presque tout le monde, voire levait une erreur
        // technique quand le poste n'avait aucun parent.
        String giverProfile = giverEmployee.profile() == null ? "" : giverEmployee.profile().getCode();
        boolean isHumanResources = "RH".equals(giverProfile) || "RHU".equals(giverProfile);

        if (!isHumanResources) {
            EmployeeDomain scorecardManager = findScorecard.manager();
            if (scorecardManager == null || !scorecardManager.id().equals(giverEmployee.id())) {
                throw new ApplicationException("Vous n'êtes pas l'évaluateur de cette fiche");
            }
        }

        var delegation = Delegation.builder()
                .giver(giverEmployee)
                .receiver(receiver)
                .employee(employee)
                .campaign(campaign)
                .reason(command.reason())
                .previousManager(findScorecard.manager())
                .deleted(false).build();

        this.delegationRepositoryPort.save(delegation);
        findScorecard.setManager(receiver);
        scoreCardRepositoryPort.updateAndSave(findScorecard);
        return true;
    }

    @Override
    public UUID giveDerogation(GiveDerogationCommand command) {
        command.checkValidity();

        // Check if employee is RH
        if (checkRHEmployee.employeeIsNotRH()) {
            throw new ApplicationException("Vous n'avez pas le droit pour effectuer cette action");
        }

        // Check if campaign is closed
        Optional<Campaign> campaign = campaignRepositoryPort.findFirstByStatusCodeAndDeletedFalseOrderByEndDateDesc("2");
        if (campaign.isEmpty()) {
            throw new ApplicationException("Aucune campagne n'est fermée");
        }

        Optional<Campaign> checkCampaign = campaignRepositoryPort.findById(command.campaignId());
        if (checkCampaign.isEmpty()) {
            throw new ApplicationException("Cette campagne n'existe pas");
        }

        if (!Objects.equals(campaign.get().getId(), command.campaignId())) {
            throw new ApplicationException("Impossible d'effectué une dérogation sur cette campagne");
        }

        // Check if employee exist
        Optional<EmployeeDomain> employee = employeeRepository.findById(command.employeeId());

        if (employee.isEmpty()) {
            throw new ApplicationException("Cet employée n'existe pas");
        }

        // Check if employee is already in derogation
        List<Derogation> checkDerogation = derogationRepositoryPort.findByEmployeeIdAndCampaignId(command.employeeId(), command.campaignId());
        if (checkDerogation.stream().anyMatch(e -> !e.getDeleted())) {
            throw new ApplicationException("Cette dérogation existe déjà");
        }

        // Check employee manager by job
        Job employeeJob = jobRepositoryPort.findByEmployeeId(employee.get().id()).orElse(null);
        if (employeeJob == null) {
            throw new ApplicationException("Cet employée n'a pas de poste");
        }

        // L'evaluateur qui pourra noter au titre de la derogation.
        //
        // Il etait deduit de l'arbre des postes : le titulaire du poste parent.
        // Cet arbre est incomplet — des postes n'ont pas de parent, d'autres un
        // parent vacant — et `findById(null)` levait alors « The given id must
        // not be null », traduit a l'ecran par une erreur generique. La source
        // fiable est la fiche elle-meme : `scorecards.manager_id` designe
        // l'evaluateur de l'agent pour cette campagne, celui que toutes les
        // listes utilisent deja. L'arbre ne sert plus que de repli.
        EmployeeDomain derogationManager = scoreCardRepositoryPort
                .findByAssessed_IdAndCampaignId(employee.get().id(), checkCampaign.get().getId())
                .map(ScorecardDomain::manager)
                .orElse(null);

        if (derogationManager == null && employeeJob.getParentId() != null) {
            derogationManager = jobRepositoryPort.findById(employeeJob.getParentId())
                    .map(Job::getEmployeeId)
                    .orElse(null);
        }

        if (derogationManager == null) {
            throw new ApplicationException("Aucun évaluateur n'est désigné pour cet agent : impossible de lui accorder une dérogation");
        }

        // Une derogation vise une fiche restee sans note. Sur une fiche deja
        // notee, elle ne servirait a rien : le serveur refuse de modifier une
        // fiche evaluee ou cloturee. On le dit d'emblee plutot que de laisser
        // l'evaluateur s'y heurter plus tard.
        ScorecardDomain derogatedScorecard = scoreCardRepositoryPort
                .findByAssessed_IdAndCampaignId(employee.get().id(), checkCampaign.get().getId())
                .orElseThrow(() -> new ApplicationException("Cet agent n'a pas de fiche sur cette campagne"));
        if (derogatedScorecard.evaluatedAt() != null) {
            throw new ApplicationException("Cette fiche a deja ete notee : une derogation n'a pas lieu d'etre");
        }

        try {
            var derogation = Derogation.builder()
                    .id(Generators.timeBasedEpochGenerator().generate())
                    .employee(employee.get())
                    .manager(derogationManager)
                    .campaign(checkCampaign.get())
                    .expiredAt(command.expiredAt())
                    .build();
            derogationRepositoryPort.save(derogation);

            // La derogation ROUVRE la fiche. A la cloture de la campagne, toutes
            // ses fiches sont closes — y compris celles qu'on n'a jamais notees.
            // Or le serveur refuse de noter une fiche close : sans cette
            // reouverture, la derogation accordee restait lettre morte.
            statusRepositoryPort.findByCode("0").ifPresent(notStarted -> {
                derogatedScorecard.setStatus(notStarted);
                derogatedScorecard.setAutomaticClosed(false);
                scoreCardRepositoryPort.updateAndSave(derogatedScorecard);
            });

            return derogation.getId();
        } catch (Exception ex) {
            LOGGER.error("Error while giving derogation", ex);
            throw new ApplicationException("Impossible de donner une dérogation");
        }

    }

    @Override
    public Boolean removeDelegation(RemoveDelegationCommand command) {
        command.checkValidity();

        var currentUser = authenticatePort.getCurrentUser();

        var giver = employeeRepository.findByEmail(currentUser);
        if (giver.isEmpty()) {
            throw new ApplicationException("Vous n'êtes pas autorisé à effectuer cette action");
        }
        EmployeeDomain giverEmployee = giver.get();
        Optional<Delegation> delegation = delegationRepositoryPort.findByEmployeeIdAndCampaignId(command.employeeId(), command.campaignId());

        Optional<ScorecardDomain> findScorecard = scoreCardRepositoryPort.findByAssessed_IdAndCampaignId(command.employeeId(), command.campaignId());

        if (findScorecard.isEmpty()) {
            throw new ApplicationException("Aucune fiche de notation pour cet employé");
        }

        ScorecardDomain scorecardDomain = findScorecard.get();
        Status status = scorecardDomain.status();

        if (delegation.isEmpty()) {
            throw new ApplicationException("Cette délégation n'existe pas");
        }

        Delegation currentDelegation = delegation.get();
        if (Boolean.TRUE.equals(currentDelegation.getDeleted())) {
            throw new ApplicationException("Cette délégation n'existe pas");
        }

        EmployeeDomain delegationGiver = currentDelegation.getGiver();
        EmployeeDomain delegationReceiver = currentDelegation.getReceiver();

        if (delegationGiver == null) {
            throw new ApplicationException("Cette délégation n'a pas d'émetteur : elle ne peut pas être levée");
        }

        if (!"0".equals(status.getCode())) {
            throw new ApplicationException("La délégation ne peut être levée que sur une fiche non commencée");
        }

        // L'evaluateur d'origine compte comme donneur : le RH a pu deleguer
        // en son nom, il doit pouvoir reprendre sa fiche.
        EmployeeDomain originalManager = currentDelegation.getPreviousManager();
        boolean isGiver = delegationGiver.id().equals(giverEmployee.id())
                || (originalManager != null && originalManager.id().equals(giverEmployee.id()));
        boolean isReceiver = delegationReceiver != null && delegationReceiver.id().equals(giverEmployee.id());

        // Confier une fiche demande un motif ; la reprendre aussi. Sans cela
        // l'historique ne garde qu'une delegation archivee, sans dire pourquoi
        // ni par qui elle a ete levee.
        String removalReason = command.reason() == null ? "" : command.reason().trim();
        if (removalReason.isEmpty()) {
            throw new ApplicationException(command.remove()
                    ? "Veuillez indiquer le motif de l'annulation de la délégation"
                    : "Veuillez indiquer le motif du rejet de la délégation");
        }

        if (command.remove()) {
            // L'evaluateur annule la delegation qu'il a accordee.
            if (!isGiver && !isReceiver) {
                throw new ApplicationException("Vous n'êtes pas autorisé à effectuer cette action");
            }
        } else {
            // Le relais refuse la delegation qu'on lui a confiee.
            if (!isReceiver) {
                throw new ApplicationException("Seul le collaborateur relais peut rejeter cette délégation");
            }
        }

        // Lever une delegation, qu'elle soit annulee par l'evaluateur ou
        // rejetee par le relais, doit RENDRE la fiche a son evaluateur
        // d'origine. L'annulation laissait la fiche au relais, et le rejet
        // mettait l'evaluateur a `null` : dans les deux cas la fiche ne
        // revenait jamais, et plus personne ne la voyait dans « Mes
        // evaluations ». La delegation est desormais archivee plutot que
        // detruite, pour garder la trace de l'operation.
        currentDelegation.setDeleted(true);
        currentDelegation.setRemovalReason(removalReason);
        currentDelegation.setRemovedBy(giverEmployee);
        delegationRepositoryPort.updateAndSave(currentDelegation);

        // La fiche revient a son evaluateur d'avant la delegation. Les
        // delegations plus anciennes ne l'ont pas enregistre : a defaut, le
        // donneur (qui etait l'evaluateur, sauf quand le RH a delegue).
        EmployeeDomain previousManager = currentDelegation.getPreviousManager();
        scorecardDomain.setManager(previousManager != null ? previousManager : delegationGiver);
        scoreCardRepositoryPort.updateAndSave(scorecardDomain);

        return true;
    }

    @Override
    public Boolean removeDerogation(RemoveDerogationCommand command) {
        command.checkValidity();

        if (checkRHEmployee.employeeIsNotRH()) {
            throw new ApplicationException("Vous n'avez pas le droit pour effectuer cette action");
        }

        List<Derogation> derogation = derogationRepositoryPort.findByEmployeeIdAndCampaignId(command.employeeId(), command.campaignId());
        if (derogation.isEmpty()) {
            throw new ApplicationException("Cette dérogation n'existe pas");
        }

        try {
            Derogation currentDerogation = derogation.stream().filter(e -> !e.getDeleted()).findFirst().orElse(null);
            if (currentDerogation == null) {
                throw new ApplicationException("Cette dérogation n'existe pas");
            }
            currentDerogation.setDeleted(true);
            derogationRepositoryPort.updateAndSave(currentDerogation);

            // Sans derogation, la fiche d'une campagne terminee redevient close —
            // a moins qu'elle n'ait ete notee entre-temps, auquel cas elle suit
            // son cours normal.
            scoreCardRepositoryPort
                    .findByAssessed_IdAndCampaignId(command.employeeId(), command.campaignId())
                    .filter(scorecard -> scorecard.evaluatedAt() == null)
                    .ifPresent(scorecard -> statusRepositoryPort.findByCode("2").ifPresent(closed -> {
                        scorecard.setStatus(closed);
                        scorecard.setAutomaticClosed(true);
                        scoreCardRepositoryPort.updateAndSave(scorecard);
                    }));
            return true;
        } catch (ApplicationException ex) {
            throw new ApplicationException(ex.getMessage());
        } catch (Exception ex) {
            LOGGER.error("Error while removing derogation", ex);
            throw new ApplicationException("Impossible de supprimer la dérogation");
        }
    }

    @Override
    public UUID resetPassword(ResetPasswordCommand command) {
        command.checkValidity();
        var password = command.newPassword();
        var token = command.token().toUpperCase();
        var email = command.email().strip().toLowerCase();

        boolean checkStrongPassword = PasswordValidator.isStrongPassword(password);
        if (!checkStrongPassword) {
            throw new ApplicationException("Le mot de passe n'est pas conforme aux règle de sécurité");
        }
        var checkEmployee = this.employeeRepository.findByEmail(email);
        if (checkEmployee.isEmpty()) {
            throw new ApplicationException("Cet employée n'existe pas");
        }

        if (checkEmployee.get().token() == null || !checkEmployee.get().token().equals(token)) {
            throw new ApplicationException("Code de confirmation incorrect");
        }

        // Le code n'est valable que 2 minutes apres son envoi.
        LocalDateTime expiresAt = checkEmployee.get().changeExpiredDate();
        if (expiresAt == null || LocalDateTime.now().isAfter(expiresAt)) {
            throw new ApplicationException("Ce code a expiré. Demandez un nouveau code.");
        }

        EmployeeDomain employeeDomain = checkEmployee.get();
        String newPasswordEncode = this.authenticatePort.encodePassword(password);
        employeeDomain.setPassword(newPasswordEncode);

        var optionalPassword = employeeDomain.passwordStores().stream().
                filter(passwordStore -> authenticatePort.matches(password, passwordStore.getLastPassword())).findFirst();

        if (optionalPassword.isPresent()) {
            throw new ApplicationException("Ce mot de passe est déjà utiliser");
        }

        employeeDomain.addNewPasswordToAStore(newPasswordEncode);

        employeeDomain.saveToken(null);
        employeeDomain.destroyExpireDate();
        employeeDomain.setFirstConnect(false);
        employeeRepository.updateAndSave(employeeDomain);

        return employeeDomain.id();
    }

    @Override
    public Boolean deleteEmployee(DeleteEmployeeCommand command) {
        command.checkValidity();
        var currentUser = authenticatePort.getCurrentUser();

        var currentEmployee = employeeRepository.findByEmail(currentUser);
        if (currentEmployee.isEmpty()) {
            throw new ApplicationException("Vous n'êtes pas autorisé à effectuer cette action");
        }

        if (checkRHEmployee.employeeIsNotRH()) {
            throw new ApplicationException("Vous n'avez pas le droit pour effectuer cette action");
        }

        if (currentEmployee.get().id().equals(command.id())) {
            throw new ApplicationException("Vous ne pouvez pas désactiver votre propre compte");
        }

        var employeeToDelete = employeeRepository.findById(command.id());
        if (employeeToDelete.isPresent()) {
            EmployeeDomain employeeDomain = employeeToDelete.get();

            // Depart : son poste est libere, comme un retrait de poste. Ses
            // collaborateurs passent au responsable suivant.
            // Le poste est note : il lui sera rendu s'il revient et qu'il est vacant.
            jobRepositoryPort.findByEmployeeId(employeeDomain.id()).ifPresent(job -> {
                employeeDeparturePort.record(employeeDomain.id(), job.getId());
                jobUseCases.assignJobToEmployee(new AssignJobToEmployeeCommand(job.getId(), null));
            });

            employeeDomain.setIsDeleted(true);
            employeeRepository.updateAndSave(employeeDomain);

            // Depart (demission, retraite...) : les fiches des campagnes en cours
            // ou a venir sont archivees avec leurs notes, plus jamais effacees.
            // Une fiche cloturee n'est pas modifiee.
            campaignRepositoryPort.findByStatusCodeIn(List.of("0", "1")).forEach(campaign ->
                    scoreCardRepositoryPort.findByAssessed_IdAndCampaignId(employeeDomain.id(), campaign.getId())
                            .filter(scorecard -> scorecard.status() == null
                                    || !"2".equals(scorecard.status().getCode()))
                            .ifPresent(scoreCardRepositoryPort::archive));
            return true;
        }
        return false;
    }

    /**
     * Rend a un employe reactive le poste qu'il occupait a son depart, si ce
     * poste existe encore et qu'il est vacant. Sinon, la RH lui en choisit un.
     */
    static final String PREVIOUS_JOB_NOT_AVAILABLE =
            "Son ancien poste n'est plus libre : il vient d'être attribué à quelqu'un d'autre ou supprimé.";

    private void restorePreviousJob(EmployeeDomain employee) {
        if (jobRepositoryPort.findByEmployeeId(employee.id()).isPresent()) {
            return;
        }
        employeeDeparturePort.lastJobOf(employee.id())
                .flatMap(jobRepositoryPort::findById)
                .filter(job -> !job.isDeleted() && job.getEmployeeId() == null)
                .ifPresentOrElse(job -> {
                    try {
                        jobUseCases.assignJobToEmployee(new AssignJobToEmployeeCommand(job.getId(), employee.id()));
                        LOGGER.info("Poste {} rendu a {}", job.getId(), employee.email());
                    } catch (Exception e) {
                        LOGGER.error("Poste non rendu a {}", employee.email(), e);
                    }
                }, () -> LOGGER.info("Ancien poste de {} indisponible : a reattribuer", employee.email()));
    }

    @Override
    public Boolean reactivateEmployee(ReactivateUserCommand command) {
        // Reprise du poste demandee : le poste est verifie AVANT toute
        // modification. La liste affichee a la RH peut dater ; si le poste a
        // ete attribue entre-temps, on refuse avec un message clair au lieu de
        // reactiver sans poste en annoncant le contraire. Hors du `try`, qui
        // reduirait toute erreur a un simple `false`.
        if (command.restoreJob() && !checkRHEmployee.employeeIsNotRH()) {
            var toReactivate = employeeRepository.findById(command.employeeId());
            if (toReactivate.isPresent() && toReactivate.get().isDeleted()) {
                var previousJobId = employeeDeparturePort.lastJobOf(toReactivate.get().id());
                if (previousJobId.isPresent() && jobRepositoryPort.findById(previousJobId.get())
                        .filter(job -> !job.isDeleted() && job.getEmployeeId() == null)
                        .isEmpty()) {
                    throw new ApplicationException(PREVIOUS_JOB_NOT_AVAILABLE);
                }
            }
        }
        try {
            command.checkValidity();
            var currentUser = authenticatePort.getCurrentUser();

            var currentEmployee = employeeRepository.findByEmail(currentUser);
            if (currentEmployee.isEmpty()) {
                throw new ApplicationException("Vous n'êtes pas autorisé à effectuer cette action");
            }

            if (checkRHEmployee.employeeIsNotRH()) {
                throw new ApplicationException("Vous n'avez pas le droit pour effectuer cette action");
            }

            var employeeToReactivate = employeeRepository.findById(command.employeeId());
            if (employeeToReactivate.isPresent()) {
                EmployeeDomain employeeDomain = employeeToReactivate.get();

                LOGGER.info("Employee {} is before reactivating", employeeDomain);
                boolean wasDeleted = employeeDomain.isDeleted();
                if (!wasDeleted && employeeDomain.isNotLocked()) {
                    LOGGER.info("Employee {} is already active", employeeDomain.isNotLocked());
                    throw new ApplicationException("Cet employé est déjà actif");
                }

                employeeDomain.setIsDeleted(false);
                employeeDomain.setLocked(true);
                employeeRepository.updateAndSave(employeeDomain);

                // Retour d'un employe supprime : ses fiches archivees au depart
                // reviennent, notes comprises. Toutes les campagnes : une campagne
                // cloturee pendant son absence garde sa fiche, qu'il doit retrouver.
                // Une fiche n'est rendue que s'il n'en a pas d'active pour la campagne.
                if (wasDeleted) {
                    campaignRepositoryPort.findByStatusCodeIn(List.of("0", "1", "2")).forEach(campaign ->
                            scoreCardRepositoryPort.restoreLastArchived(employeeDomain.id(), campaign.getId()));
                    // La RH a choisi a la reactivation s'il reprend son poste.
                    if (command.restoreJob()) {
                        restorePreviousJob(employeeDomain);
                    }
                }
                LOGGER.info("Employee {} is reactivated", employeeDomain);
                loginAttemptService.evictUserFromLoginAttemptCache(employeeDomain.email());
                return true;
            }
        } catch (Exception ex) {
            LOGGER.error("Error while reactivating employee", ex);
        }
        return false;
    }

    /**
     * Rouvre la connexion d'un compte bloque apres cinq mots de passe faux.
     *
     * <p>Rien d'autre n'est touche : le compte n'est pas parti, il garde son
     * poste et ses fiches. C'est ce qui distingue ce deblocage d'une
     * reactivation, laquelle rend un poste et restaure des fiches archivees.</p>
     *
     * <p>Les deux etages du verrou sont leves ensemble : le drapeau en base,
     * que Spring relit a chaque connexion, et le compteur en memoire, sans quoi
     * les cinq echecs deja enregistres rebloqueraient le compte au premier
     * essai suivant.</p>
     *
     * <p>Hors du {@code try} de la reactivation : une erreur doit remonter avec
     * son message, pas etre reduite a un {@code false} muet.</p>
     */
    @Override
    public Boolean unlockEmployee(UnlockUserCommand command) {
        command.checkValidity();

        if (checkRHEmployee.employeeIsNotRH()) {
            throw new ApplicationException("Vous n'avez pas le droit pour effectuer cette action");
        }

        var employee = employeeRepository.findById(command.employeeId())
                .orElseThrow(() -> new ApplicationException("Cet employé n'existe pas"));

        if (employee.isNotLocked()) {
            throw new ApplicationException("Ce compte n'est pas bloqué");
        }

        employee.setLocked(true);
        employeeRepository.updateAndSave(employee);
        loginAttemptService.evictUserFromLoginAttemptCache(employee.email());

        LOGGER.info("Compte {} debloque par la DRH", employee.email());
        return true;
    }
}
