package com.cie.hr.infrastructure.service.query;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.cie.hr.common.exception.ApplicationException;
import com.cie.hr.common.exception.InfrastructureException;
import com.cie.hr.common.security.port.CustomAuthenticationManager;
import com.cie.hr.infrastructure.entity.CampaignEntity;
import com.cie.hr.infrastructure.entity.DelegationEntity;
import com.cie.hr.infrastructure.entity.DerogationEntity;
import com.cie.hr.infrastructure.entity.EmployeeEntity;
import com.cie.hr.infrastructure.entity.JobEntity;
import com.cie.hr.infrastructure.entity.OrganizationEntity;
import com.cie.hr.infrastructure.entity.ScoreRangeEntity;
import com.cie.hr.infrastructure.entity.ScorecardEntity;
import com.cie.hr.infrastructure.mapper.DisputesMapper;
import com.cie.hr.infrastructure.repository.CampaignJpaRepository;
import com.cie.hr.infrastructure.repository.DelegationJpaRepository;
import com.cie.hr.infrastructure.repository.EmployeeDepartureJpaRepository;
import com.cie.hr.infrastructure.repository.EmployeeJobHistoryJpaRepository;
import com.cie.hr.infrastructure.repository.DerogationJpaRepository;
import com.cie.hr.infrastructure.repository.DisputesJpaRepository;
import com.cie.hr.infrastructure.repository.EmployeeJpaRepository;
import com.cie.hr.infrastructure.repository.JobJpaRepository;
import com.cie.hr.infrastructure.repository.ScoreRangeJpaRepository;
import com.cie.hr.infrastructure.repository.ScorecardJpaRepository;
import com.cie.hr.infrastructure.service.viewmodel.DashboardStat;
import com.cie.hr.infrastructure.service.viewmodel.DeactivatedEmployeeVm;
import com.cie.hr.infrastructure.service.viewmodel.DelegationHistoryVm;
import com.cie.hr.infrastructure.service.viewmodel.DisputeOnlyVm;
import com.cie.hr.infrastructure.service.viewmodel.EmployeeListVm;
import com.cie.hr.infrastructure.service.viewmodel.EmployeePerformanceVm;
import com.cie.hr.infrastructure.service.viewmodel.EmployeeVm;
import com.cie.hr.infrastructure.service.viewmodel.EvaluationVm;
import com.cie.hr.infrastructure.service.viewmodel.JobForEmployeeVm;
import com.cie.hr.infrastructure.service.viewmodel.PoleVm;
import com.cie.hr.infrastructure.service.viewmodel.ProfileVm;
import com.cie.hr.infrastructure.service.viewmodel.StatsTemplate;
import com.cie.hr.infrastructure.valueobject.EvaluationScorecardExpert;
import com.cie.hr.infrastructure.valueobject.EvaluationScorecardManager;
import com.cie.hr.infrastructure.valueobject.FormSpecialLine;
import com.cie.hr.infrastructure.valueobject.FormSpecialSection;
import com.cie.hr.infrastructure.valueobject.ScorecardForExpert;
import com.cie.hr.infrastructure.valueobject.ScorecardForManagerForm;

/**
 * @author Koty BLEU
 * @created 01/05/2023
 * @project hr
 */
@Service
public class EmployeeQuery {

    private final EmployeeJpaRepository employeeJpaRepository;

    private final ScorecardJpaRepository scorecardJpaRepository;

    private final CustomAuthenticationManager customAuthenticationManager;

    private final CampaignJpaRepository campaignJpaRepository;

    private final DelegationJpaRepository delegationJpaRepository;
    private final EmployeeDepartureJpaRepository employeeDepartureJpaRepository;
    private final EmployeeJobHistoryJpaRepository employeeJobHistoryJpaRepository;

    private final JobJpaRepository jobJpaRepository;

    private final ScoreRangeJpaRepository scoreRangeJpaRepository;

    private final DisputesJpaRepository disputesJpaRepository;

    private final DerogationJpaRepository derogationJpaRepository;
    

    private final Logger LOGGER = LoggerFactory.getLogger(getClass());

    public EmployeeQuery(EmployeeJpaRepository employeeJpaRepository,
                         ScorecardJpaRepository scorecardJpaRepository,
                         CustomAuthenticationManager customAuthenticationManager,
                         CampaignJpaRepository campaignJpaRepository,
                         DelegationJpaRepository delegationJpaRepository,
                         JobJpaRepository jobJpaRepository,
                         ScoreRangeJpaRepository scoreRangeJpaRepository,
                         DisputesJpaRepository disputesJpaRepository,
                         DerogationJpaRepository derogationJpaRepository,
                         EmployeeDepartureJpaRepository employeeDepartureJpaRepository,
                         EmployeeJobHistoryJpaRepository employeeJobHistoryJpaRepository) {
        this.employeeJpaRepository = employeeJpaRepository;
        this.scorecardJpaRepository = scorecardJpaRepository;
        this.customAuthenticationManager = customAuthenticationManager;
        this.campaignJpaRepository = campaignJpaRepository;
        this.delegationJpaRepository = delegationJpaRepository;
        this.jobJpaRepository = jobJpaRepository;
        this.scoreRangeJpaRepository = scoreRangeJpaRepository;
        this.disputesJpaRepository = disputesJpaRepository;
        this.derogationJpaRepository = derogationJpaRepository;
        this.employeeDepartureJpaRepository = employeeDepartureJpaRepository;
        this.employeeJobHistoryJpaRepository = employeeJobHistoryJpaRepository;
    }

    public Optional<EmployeeVm> employeeDetail(UUID id) {
        return this.employeeJpaRepository.findById(id).map(employee -> {
            var job = jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(id);
            OrganizationEntity organization = job.map(JobEntity::getOrganization).orElse(null);

            if (organization != null) {
                organization = findChiefOrganization(organization);
            }
            return createEmployeeVm(employee, job.orElse(null), organization);
        });
    }

    /**
     * Les comptes que la DRH doit rouvrir : les desactives (depart, poste
     * libere) et les bloques apres cinq mots de passe faux.
     *
     * <p>Un compte bloque n'est pas un depart : il garde son poste et ses
     * fiches. Il figure ici parce que c'est l'ecran ou la DRH traite les
     * comptes fermes, mais {@code locked} le distingue et l'action attendue
     * est un deblocage, pas une reactivation.</p>
     */
    public List<DeactivatedEmployeeVm> deactivatedEmployees() {
        var desactives = employeeJpaRepository.findAllByDeletedTrueOrderByLastnameAscFirstnameAsc()
                .stream()
                .map(employee -> toDeactivatedVm(employee, false));
        var bloques = employeeJpaRepository.findLockedUsers().stream()
                .map(employee -> toDeactivatedVm(employee, true));
        return Stream.concat(desactives, bloques)
                .sorted(Comparator.comparing(DeactivatedEmployeeVm::lastname,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(DeactivatedEmployeeVm::firstname,
                                Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    private DeactivatedEmployeeVm toDeactivatedVm(EmployeeEntity employee, boolean locked) {
        // Pour un compte bloque, le poste qui compte est celui qu'il occupe
        // encore ; pour un depart, celui qu'il a laisse.
        var previousJob = employeeDepartureJpaRepository
                .findFirstByEmployeeIdOrderByCreatedDesc(employee.getId())
                .flatMap(departure -> jobJpaRepository.findById(departure.getJobId()));
        boolean available = !locked && previousJob
                .map(job -> !job.isDeleted() && job.getEmployee() == null)
                .orElse(false);
        String currentJob = locked
                ? jobJpaRepository.findByEmployeeId(employee.getId())
                        .map(JobEntity::getTitle).orElse(null)
                : null;
        return new DeactivatedEmployeeVm(
                employee.getId(),
                employee.getLastname(),
                employee.getFirstname(),
                employee.getEmployeeNumber(),
                employee.getEmail(),
                new ProfileVm(employee.getProfile().getId(), employee.getProfile().getName()),
                locked ? null : previousJob.map(JobEntity::getTitle).orElse(null),
                available,
                locked,
                currentJob);
    }

    /** Fiche de l'agent connecte : l'en-tete y relit son nom, que le jeton fige a la connexion. */
    public Optional<EmployeeVm> currentEmployee() {
        var currentUser = customAuthenticationManager.getCurrentUser();
        if (currentUser == null || currentUser.isEmpty()) {
            throw new InfrastructureException("Cet utilisateur n'existe pas");
        }
        return employeeJpaRepository.findByEmailAndDeletedFalse(currentUser)
                .flatMap(employee -> employeeDetail(employee.getId()));
    }

    private OrganizationEntity findChiefOrganization(OrganizationEntity organization) {
        if (!organization.getType().getCode().equals("1")) {
            var chiefJob = organization.getParent();
            while (chiefJob != null) {
                if (chiefJob.getType().getCode().equals("1")) {
                    return chiefJob;
                }
                chiefJob = chiefJob.getParent();
            }
        }
        return organization;
    }

    private EmployeeVm createEmployeeVm(EmployeeEntity employee, JobEntity jobEntity, OrganizationEntity organization) {
        return new EmployeeVm(
                employee.getId(),
                employee.getLastname(),
                employee.getFirstname(),
                employee.getEmployeeNumber(),
                employee.getEmail(),
                employee.getProfile().getName(),
                jobEntity == null ? null : jobEntity.getTitle(),
                jobEntity == null ? null : jobEntity.getGrade().getName(),
                new ProfileVm(employee.getProfile().getId(), employee.getProfile().getName()),
                employee.getAccessLevel() == null ? null : "Niveau d'accès" + employee.getAccessLevel(),
                jobEntity == null ? null : new JobForEmployeeVm(
                        jobEntity.getId(),
                        jobEntity.getTitle(),
                        new PoleVm(
                                organization == null ? null : organization.getId(),
                                organization == null ? null : organization.getName()
                        )
                ),
                !employee.getIsNotLocked()
        );
    }

    public List<EmployeeVm> allEmployees() {
        var employees = employeeJpaRepository.findAllEmployeeJobs();
        if (employees.isEmpty()) {
            return new ArrayList<>();
        } else {
            return employees.stream().map(this::employeeToVm).toList();
        }
    }

    public List<EmployeeVm> employeesWithoutJobs() {
        var employees = employeeJpaRepository.findAllEmployeeWithoutJobs();
        if (employees.isEmpty()) {
            return new ArrayList<>();
        } else {
            return employees.stream().map(this::employeeToVm).toList();
        }
    }

    private EmployeeVm employeeToVm(EmployeeEntity e) {
        OrganizationEntity organization = e.getJob() == null ? null : e.getJob().getOrganization();
        if (organization != null) {
            organization = findChiefOrganization(organization);
        }
        return createEmployeeVm(e, e.getJob(), organization);
    }

    public Optional<List<EmployeePerformanceVm>> getPerformanceScorecards(String userType) {
        var currentUser = customAuthenticationManager.getCurrentUser();
        if (currentUser == null || currentUser.isEmpty()) {
            throw new InfrastructureException("Cet utilisateur n'existe pas");
        } else {
            var findEmployee = employeeJpaRepository.findByEmailAndDeletedFalse(currentUser);
            if (findEmployee.isPresent()) {
                List<EmployeePerformanceVm> employeeListVms = new ArrayList<>();
                EmployeeEntity currentEmployee = findEmployee.get();

                CampaignEntity lastClosedCampaign = findLastClosedCampaign();
                if (lastClosedCampaign != null) {
                    LOGGER.info("La dernière campagne fermée est: {}", lastClosedCampaign.getName());
                    List<DerogationEntity> derogationList = derogationJpaRepository.findByEmployeeIdAndCampaignId(currentEmployee.getId(), lastClosedCampaign.getId());
                    derogationList.forEach(e -> {
                        Optional<ScorecardEntity> scorecard = getScorecard(e.getCampaign().getId(), currentEmployee.getId());
                        LOGGER.info("Scorecard: {}", scorecard);
                        scorecard.ifPresent(value -> employeeListVms.add(getEmployeePerformanceVm(value)));
                    });
                } else {
                    LOGGER.info("Aucune campagne n'est fermée");
                }

                var findCampaign = campaignJpaRepository.findFirstByStatusCodeAndDeletedFalse("1");
                if (findCampaign.isPresent()) {
                    CampaignEntity campaign = findCampaign.get();
                    // Check profile
                    boolean isRh = false;
                    if (currentEmployee.getProfile().getCode().equals("RHU")) {
                        if (userType.equals("RH")) {
                            isRh = true;
                        }
                    } else if (currentEmployee.getProfile().getCode().equals("RH")) {
                        isRh = true;
                    }
                    LOGGER.info("Le code de l'employé est : {}", currentEmployee.getProfile().getCode());
                    if (isRh) {
                        Integer accessLevel = currentEmployee.getAccessLevel();
                        int level = Objects.requireNonNullElse(accessLevel, 0);
                        try {
                            // Le niveau d'acces d'un gestionnaire RH designe
                            // jusqu'ou il remonte la hierarchie. On le traduit
                            // en un RANG MINIMAL plutot qu'en une liste de
                            // codes de grade : la liste oubliait « AS », au
                            // meme rang 6 que « SD » et « DR », et aurait
                            // oublie de meme tout grade cree par la suite.
                            //
                            //   rang 0 Directeur General ... rang 6 SD, DR, AS
                            //
                            // Un rang plus grand designe une fonction plus
                            // subalterne : « rang >= 6 » est donc le bas de la
                            // hierarchie, et chaque niveau elargit vers le haut.
                            Integer minimumRank = minimumGradeRankFor(level);

                            var findScorecards = minimumRank == null
                                    ? scorecardJpaRepository.findByDeletedFalseAndCampaignId(campaign.getId())
                                    : scorecardJpaRepository.findAllScorecardWithCampaignAndMinGradeRank(minimumRank, campaign.getId());
                            LOGGER.info("Scorecards visibles au niveau {} : {}", level, findScorecards.size());
                            // Le RH consulte l'historique des delegations de
                            // toutes les fiches qu'il gere.
                            findScorecards.forEach(scorecard -> employeeListVms.add(getEmployeePerformanceVm(scorecard, true)));
                            return Optional.of(deduplicateByEmployee(employeeListVms));
                        } catch (InfrastructureException ex) {
                            throw new InfrastructureException("Vous n'êtes pas autorisé à effectué cette action");
                        }
                    } else {
                        var findScorecards = scorecardJpaRepository.findAllByDeletedFalseAndAssessedIdAndCampaignStatusNameNot(currentEmployee.getId(), "notStarted");
                        if (!findScorecards.isEmpty()) {
                            findScorecards.forEach(scorecard -> employeeListVms.add(getEmployeePerformanceVm(scorecard)));
                        }
                    }
                } else {
                    // Aucune campagne en cours : l'agent doit quand meme
                    // retrouver ses fiches des campagnes passees. La lecture
                    // ci-dessus (toutes ses fiches hors campagnes non
                    // demarrees) n'etait faite QUE pendant une campagne en
                    // cours ; entre deux campagnes, « Mes performances »
                    // restait vide. La vue RH, elle, ne change pas : ses
                    // campagnes closes se consultent dans « Campagnes
                    // precedentes ».
                    String profileCode = currentEmployee.getProfile().getCode();
                    boolean isRhView = profileCode.equals("RH")
                            || (profileCode.equals("RHU") && userType.equals("RH"));
                    if (!isRhView) {
                        scorecardJpaRepository
                                .findAllByDeletedFalseAndAssessedIdAndCampaignStatusNameNot(currentEmployee.getId(), "notStarted")
                                .forEach(scorecard -> employeeListVms.add(getEmployeePerformanceVm(scorecard)));
                    }
                }

                // Une fiche n'apparait qu'une fois.
                //
                // La liste s'assemble en deux temps : les fiches sous derogation,
                // puis toutes les fiches de l'agent — qui incluent les memes. Une
                // derogation accordee faisait donc apparaitre une seconde carte
                // identique. On garde la premiere occurrence de chaque fiche.
                // (Pas `deduplicateByEmployee` : il ne garderait qu'UNE fiche par
                // agent, toutes campagnes confondues.)
                java.util.Set<UUID> seenScorecards = new java.util.HashSet<>();
                employeeListVms.removeIf(vm -> !seenScorecards.add(vm.scorecardId()));

                // De la campagne la plus recente a la plus ancienne.
                //
                // Aucun ordre n'etait impose : la base rendait les lignes comme
                // elle les trouvait, et deux agents voyaient donc leurs cartes
                // dans un ordre different, sans qu'aucun des deux ne soit « le
                // bon ». S'y ajoutaient les fiches sous derogation, inserees en
                // tete quelle que soit leur date.
                employeeListVms.sort(
                        Comparator.comparing(EmployeePerformanceVm::start_campaign,
                                Comparator.nullsLast(Comparator.reverseOrder())));

                return Optional.of(employeeListVms);
            }
            return Optional.empty();
        }
    }

    public Optional<List<EmployeePerformanceVm>> getLastYearPerformanceScorecards(String userType, UUID campaignId) {
        try {
            var currentUser = customAuthenticationManager.getCurrentUser();
            if (currentUser == null || currentUser.isEmpty()) {
                throw new InfrastructureException("Cet utilisateur n'existe pas");
            } else {
                var findEmployee = employeeJpaRepository.findByEmailAndDeletedFalse(currentUser);
                if (findEmployee.isPresent()) {
                    var findCampaign = campaignJpaRepository.findById(campaignId);
                    if (findCampaign.isPresent()) {
                        if (!findCampaign.get().getStatus().getCode().equals("2")) {
                            throw new InfrastructureException("La campagne n'est pas encore terminée");
                        }
                        List<EmployeePerformanceVm> employeeListVms;
                        // Check profile
                        EmployeeEntity currentEmployee = findEmployee.get();
                        boolean isRh = false;
                        if (currentEmployee.getProfile().getCode().equals("RHU")) {
                            if (userType.equals("RH")) {
                                isRh = true;
                            }
                        } else if (currentEmployee.getProfile().getCode().equals("RH")) {
                            isRh = true;
                        }
                        List<ScorecardEntity> findScorecards;
                        if (isRh) {
                            int accessLevel = currentEmployee.getAccessLevel() == null ? 0 : currentEmployee.getAccessLevel();
                            try {
                                Integer minimumRank = minimumGradeRankFor(accessLevel);
                                findScorecards = minimumRank == null
                                        ? scorecardJpaRepository.findByDeletedFalseAndCampaignId(findCampaign.get().getId())
                                        : scorecardJpaRepository.findAllScorecardWithCampaignAndMinGradeRank(minimumRank, findCampaign.get().getId());
                            } catch (InfrastructureException ex) {
                                throw new InfrastructureException("Vous n'êtes pas autorisé à effectué cette action");
                            }
                        } else {
                            findScorecards = scorecardJpaRepository.findAllByDeletedFalseAndAssessedIdAndCampaignStatusNameNot(currentEmployee.getId(), "notStarted");
                        }
                        final boolean withDelegationHistory = isRh;
                        employeeListVms = findScorecards.stream().map(scorecard -> getEmployeePerformanceVm(scorecard, withDelegationHistory)).collect(Collectors.toList());
                        return Optional.of(deduplicateByEmployee(employeeListVms));
                    }
                }
                return Optional.empty();
            }
        } catch (Exception e) {
            LOGGER.error("Error while getting last year performance scorecards", e);
            throw new ApplicationException("Erreur lors de la récupération des évaluations de l'année dernière");
        }
    }

    /**
     * Rang minimal des fiches qu'un niveau d'acces RH laisse consulter, ou
     * `null` quand le niveau ne pose aucune condition de grade.
     *
     * <p>Un rang plus grand designe une fonction plus subalterne — rang 0 pour
     * le Directeur General, rang 6 pour les Sous-Directeurs, Directeurs
     * Regionaux et Assistants. Chaque niveau elargit donc vers le haut de la
     * hierarchie.</p>
     *
     * <p>Les niveaux etaient auparavant traduits en listes de codes de grade
     * ecrites a la main. Elles oubliaient « AS », au meme rang que « SD » et
     * « DR » : l'unique Assistant de l'entreprise n'apparaissait sur aucune
     * campagne precedente, pas meme au niveau 4. Partir du rang supprime la
     * liste a tenir, et tout grade cree ensuite y tombe de lui-meme.</p>
     */
    private static Integer minimumGradeRankFor(int level) {
        return switch (level) {
            case 1 -> 6;    // Sous-Directeurs, Directeurs Regionaux, Assistants
            case 2 -> 4;    // ... et Directeurs, Directeurs Adjoints
            case 3 -> 3;    // ... et Directeurs Centraux
            case 4 -> null; // toute la campagne, sans condition de grade
            default -> throw new InfrastructureException("Vous n'êtes pas autorisé à effectué cette action");
        };
    }

    /**
     * Les fiches que cet employe doit noter, pour une campagne.
     *
     * La liste etait auparavant deduite de l'arbre des POSTES : on prenait les
     * postes dont le parent etait celui de l'employe. Deux defauts, mesures sur
     * la campagne en cours :
     *
     *   - un poste enfant VACANT coupe la chaine, et les employes situes en
     *     dessous n'etaient jamais atteints ;
     *   - l'arbre des postes n'a jamais ete aligne sur `scorecards.manager_id`,
     *     si bien que 41 fiches sur 50 designaient un evaluateur different de
     *     celui que l'ecran affichait.
     *
     * Resultat : 8 evaluateurs sur 10 ne voyaient aucune fiche, dont le
     * Directeur General, a qui 9 fiches etaient pourtant attribuees.
     *
     * On lit donc directement `manager_id`, qui porte la reponse et que le
     * serveur recalcule lui-meme chaque nuit. Les fiches DELEGUEES sont
     * ajoutees par-dessus, comme avant ; les DEROGATIONS restent traitees en
     * amont, dans getEvaluationScorecards.
     */
    private List<EmployeeListVm> getEmployeeListVms(UUID campaignId, UUID employeeId, UUID currentUserId) {
        List<UUID> assessedIds = new ArrayList<>();

        scorecardJpaRepository
                .findAllByDeletedFalseAndManagerIdAndCampaignId(employeeId, campaignId)
                .forEach(scorecard -> {
                    if (scorecard.getAssessed() != null) {
                        assessedIds.add(scorecard.getAssessed().getId());
                    }
                });

        // Fiches confiees a l'appelant par delegation. Le doublon est possible
        // quand une delegation porte sur une fiche deja designee : on ne
        // l'ajoute qu'une fois, sans quoi elle s'afficherait deux fois.
        getUUIDToRemoveList(campaignId, employeeId).forEach(delegatedId -> {
            if (!assessedIds.contains(delegatedId)) {
                assessedIds.add(delegatedId);
            }
        });

        // Fiches que l'appelant a DELEGUEES a quelqu'un d'autre. Deleguer
        // deplace `manager_id` vers le relais : la fiche quittait donc la liste
        // de celui qui l'avait confiee, qui ne pouvait plus ni la consulter ni
        // annuler sa delegation. Elle lui reste visible, marquee « Déléguée »,
        // la notation revenant au seul relais.
        currentEmployeeDelegationIds(campaignId, employeeId).forEach(delegatedId -> {
            if (!assessedIds.contains(delegatedId)) {
                assessedIds.add(delegatedId);
            }
        });

        LOGGER.info("Scorecards to evaluate: {}", assessedIds.size());
        if (assessedIds.isEmpty()) {
            return new ArrayList<>();
        }

        return assessedIds.stream().map(assessedId -> {
            JobEntity job = jobJpaRepository
                    .findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(assessedId)
                    .orElse(null);
            if (job == null) {
                return null;
            }
            Optional<ScorecardEntity> scorecard = getScorecard(campaignId, assessedId);
            return scorecard.map(value -> getEmployee(value, job, currentUserId)).orElse(null);
        }).filter(Objects::nonNull).toList();
    }


    private List<EmployeeListVm> getDerogatedEmployeeList(UUID employeeId) {
        List<DerogationEntity> delegationList = derogationJpaRepository.findAllByMangerIdAndDeletedFalse(employeeId);

        return delegationList.stream().map(delegation -> {
            JobEntity job = jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(delegation.getEmployee().getId()).orElse(null);
            if (job == null) {
                return null;
            }

            Optional<ScorecardEntity> scorecard = getScorecard(delegation.getCampaign().getId(), job.getEmployee().getId());
            return scorecard
                    .map(value -> getEmployee(value, job, employeeId).asDerogation(delegation.getExpiredAt()))
                    .orElse(null);
        }).filter(Objects::nonNull).toList();
    }

    public List<EmployeeListVm> getEvaluationScorecards() {
        var currentUser = customAuthenticationManager.getCurrentUser();
        List<EmployeeListVm> employeeListVmList = new ArrayList<>();
        //Set<EmployeeListVm> employeeListVmSet = new HashSet<>();
        if (currentUser == null || currentUser.isEmpty()) {
            throw new InfrastructureException("Cet utilisateur n'existe pas");
        } else {
            var findEmployee = employeeJpaRepository.findByEmailAndDeletedFalse(currentUser);
            if (findEmployee.isPresent()) {
                employeeListVmList.addAll(getDerogatedEmployeeList(findEmployee.get().getId()));
                LOGGER.info("Employee list size : {}", employeeListVmList);
                var findCampaign = campaignJpaRepository.findFirstByStatusCodeAndDeletedFalse("1");
                findCampaign.ifPresent(campaignEntity -> employeeListVmList.addAll(getEmployeeListVms(campaignEntity.getId(), findEmployee.get().getId(), findEmployee.get().getId())));
                LOGGER.info("Employee list : {}", employeeListVmList);
            }
            return employeeListVmList;
            //return new ArrayList<>(employeeListVmSet);
        }
    }

    public Object getEvaluationScorecardDetails(UUID scorecardId) {
        var scorecard = scorecardJpaRepository.findById(scorecardId).orElse(null);
        if (scorecard == null) {
            return null;
        }
        JobEntity findEmployeeJob = jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(scorecard.getAssessed().getId()).orElse(null);
        if (findEmployeeJob == null) {
            return null;
        }
        
        // Retrieve job template for dynamic objective injection
        JobEntity job = jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(scorecard.getAssessed().getId()).orElse(null);
        FormSpecialSection jobTemplate = (job != null) ? job.getJobTemplate() : null;
        
        if (findEmployeeJob.getGrade().getCode().equals("CE")) {
            // Expert scorecard - inject job template into Section B
            EvaluationScorecardExpert expertTemplate = scorecard.getExpertTemplate();
            if (expertTemplate != null && jobTemplate != null && expertTemplate.forms() != null) {
                // Merge saved sectionB with job template (preserve achieved, note values from saved data)
                FormSpecialSection savedSectionB = expertTemplate.forms().sectionB();
                List<FormSpecialLine> mergedLines = mergeSpecialLines(jobTemplate.lines(), savedSectionB != null ? savedSectionB.lines() : null);
                
                ScorecardForExpert updatedForms = new ScorecardForExpert(
                    expertTemplate.forms().sectionA(),
                    new FormSpecialSection(
                        jobTemplate.title(),
                        savedSectionB != null ? savedSectionB.note() : jobTemplate.note(),
                        jobTemplate.type(),
                        mergedLines,
                        jobTemplate.coefficient(),
                        savedSectionB != null ? savedSectionB.completed() : jobTemplate.completed()
                    ),
                    expertTemplate.forms().sectionC(),
                    expertTemplate.forms().sectionD()
                );
                // Return full EvaluationScorecardExpert with updated forms
                return new EvaluationScorecardExpert(
                    expertTemplate.campaignId(),
                    expertTemplate.note(),
                    expertTemplate.status(),
                    updatedForms
                );
            }
            return expertTemplate;
        } else {
            // Manager scorecard - inject job template into Section D
            EvaluationScorecardManager managerTemplate = scorecard.getManagerTemplate();
            if (managerTemplate != null && jobTemplate != null && managerTemplate.forms() != null) {
                // Merge saved sectionD with job template (preserve achieved, note values from saved data)
                FormSpecialSection savedSectionD = managerTemplate.forms().sectionD();
                List<FormSpecialLine> mergedLines = mergeSpecialLines(jobTemplate.lines(), savedSectionD != null ? savedSectionD.lines() : null);
                
                ScorecardForManagerForm updatedForms = new ScorecardForManagerForm(
                    managerTemplate.forms().sectionA(),
                    managerTemplate.forms().sectionB(),
                    managerTemplate.forms().sectionC(),
                    new FormSpecialSection(
                        jobTemplate.title(),
                        savedSectionD != null ? savedSectionD.note() : jobTemplate.note(),
                        jobTemplate.type(),
                        mergedLines,
                        jobTemplate.coefficient(),
                        savedSectionD != null ? savedSectionD.completed() : jobTemplate.completed()
                    ),
                    managerTemplate.forms().sectionE(),
                    managerTemplate.forms().sectionF()
                );
                // Return full EvaluationScorecardManager with updated forms
                return new EvaluationScorecardManager(
                    managerTemplate.campaignId(),
                    managerTemplate.note(),
                    managerTemplate.status(),
                    updatedForms
                );
            }
            return managerTemplate;
        }
    }
    
    /**
     * Merge job template lines with saved lines, preserving achieved and note values from saved data
     */
    private List<FormSpecialLine> mergeSpecialLines(List<FormSpecialLine> templateLines, List<FormSpecialLine> savedLines) {
        if (templateLines == null) {
            return savedLines;
        }
        if (savedLines == null || savedLines.isEmpty()) {
            return templateLines;
        }
        
        // Create a map of saved lines by title for quick lookup
        Map<String, FormSpecialLine> savedLinesMap = savedLines.stream()
            .collect(Collectors.toMap(FormSpecialLine::title, line -> line, (a, b) -> b));
        
        // Merge: use template structure but preserve achieved/note from saved data
        return templateLines.stream()
            .map(templateLine -> {
                FormSpecialLine savedLine = savedLinesMap.get(templateLine.title());
                if (savedLine != null) {
                    // Preserve achieved, note from saved data
                    return new FormSpecialLine(
                        templateLine.title(),
                        templateLine.coefficient(),
                        savedLine.note(),
                        templateLine.objective(),
                        savedLine.achieved(),
                        templateLine.unit(),
                        templateLine.noteId()
                    );
                }
                return templateLine;
            })
            .collect(Collectors.toList());
    }

    /**
     * Historique des delegations d'une fiche, la plus recente d'abord.
     *
     * <p>Les delegations levees sont conservees : `state` dit ce qu'elle est
     * devenue — en cours, annulee par l'evaluateur ou rejetee par le relais —
     * et `removal_reason` dit pourquoi. C'est l'auteur de la levee qui
     * distingue l'annulation du rejet, inutile donc de stocker le geste.</p>
     *
     * <p>Y ont acces les parties prenantes — celui qui a confie la fiche et
     * celui qui l'a recue — et les gestionnaires RH, qui supervisent toutes
     * les delegations. L'evalue, lui, n'y a pas acces.</p>
     */
    public List<DelegationHistoryVm> delegationHistory(UUID employeeId, UUID campaignId) {
        var currentUser = customAuthenticationManager.getCurrentUser();
        if (currentUser == null || currentUser.isEmpty()) {
            throw new InfrastructureException("Cet utilisateur n'existe pas");
        }

        var findEmployee = employeeJpaRepository.findByEmailAndDeletedFalse(currentUser);
        if (findEmployee.isEmpty()) {
            throw new InfrastructureException("Cet utilisateur n'existe pas");
        }

        UUID callerId = findEmployee.get().getId();
        List<DelegationEntity> delegations = delegationJpaRepository
                .findByEmployeeIdAndCampaignIdOrderByCreatedDesc(employeeId, campaignId);

        String callerProfile = findEmployee.get().getProfile() == null ? "" : findEmployee.get().getProfile().getCode();
        boolean isHumanResources = "RH".equals(callerProfile) || "RHU".equals(callerProfile);

        if (!isHumanResources && delegations.stream().noneMatch(delegation -> isPartyTo(delegation, callerId))) {
            throw new InfrastructureException("Vous n'êtes pas concerné par les délégations de cette fiche");
        }

        return delegations.stream().map(this::toDelegationHistoryVm).toList();
    }

    /** L'appelant a-t-il confie ou recu cette delegation ? */
    private boolean isPartyTo(DelegationEntity delegation, UUID callerId) {
        boolean isGiver = delegation.getGiver() != null && delegation.getGiver().getId().equals(callerId);
        boolean isReceiver = delegation.getReceiver() != null && delegation.getReceiver().getId().equals(callerId);
        return isGiver || isReceiver;
    }

    /**
     * L'appelant a-t-il accorde ou recu une delegation sur cette fiche ?
     *
     * <p>Les delegations LEVEES comptent : c'est justement apres coup qu'on
     * veut relire pourquoi une fiche a change de mains. `is_delegate`, lui, ne
     * vaut que pour une delegation en cours.</p>
     */
    private boolean hasDelegationHistory(UUID campaignId, UUID assessedId, UUID callerId) {
        return delegationJpaRepository
                .findByEmployeeIdAndCampaignIdOrderByCreatedDesc(assessedId, campaignId)
                .stream()
                .anyMatch(delegation -> isPartyTo(delegation, callerId));
    }

    private DelegationHistoryVm toDelegationHistoryVm(DelegationEntity delegation) {
        EmployeeEntity assessed = delegation.getEmployee();
        EmployeeEntity giver = delegation.getGiver();
        EmployeeEntity receiver = delegation.getReceiver();
        EmployeeEntity removedBy = delegation.getRemovedBy();

        // La fiche de l'evalue, pour savoir si le relais a fait son office.
        ScorecardEntity scorecard = delegation.getCampaign() == null || assessed == null
                ? null
                : getScorecard(delegation.getCampaign().getId(), assessed.getId()).orElse(null);
        LocalDateTime evaluatedAt = scorecard == null ? null : scorecard.getEvaluated_at();

        String state;
        if (!delegation.isDeleted()) {
            // Une delegation active dont la fiche est notee a rempli son
            // office : l'annoncer « en cours » laissait croire qu'il restait
            // quelque chose a faire, a cote d'une note deja attribuee.
            state = evaluatedAt == null ? "active" : "honoured";
        } else if (removedBy == null) {
            // Delegations levees avant que le motif ne soit enregistre.
            state = "removed";
        } else if (giver != null && removedBy.getId().equals(giver.getId())) {
            state = "cancelled";
        } else if (receiver != null && removedBy.getId().equals(receiver.getId())) {
            state = "rejected";
        } else {
            state = "removed";
        }

        JobEntity job = assessed == null ? null : jobJpaRepository
                .findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(assessed.getId())
                .orElse(null);

        return new DelegationHistoryVm(
                delegation.getId(),
                fullName(assessed),
                assessed == null ? null : assessed.getEmployeeNumber(),
                job == null ? null : job.getTitle(),
                fullName(giver),
                fullName(receiver),
                delegation.getReason(),
                state,
                delegation.getRemovalReason(),
                fullName(removedBy),
                delegation.getCreated(),
                delegation.isDeleted() ? delegation.getLastModified() : null,
                evaluatedAt
        );
    }

    private String fullName(EmployeeEntity employee) {
        if (employee == null) {
            return null;
        }
        return (employee.getLastname() + " " + employee.getFirstname()).trim();
    }

    public List<EmployeeVm> retrieveAllEmployeeWithHighGrade(UUID employeeId) {
        var employee = employeeJpaRepository.findById(employeeId);
        if (employee.isPresent()) {
            JobEntity findEmployeeJob = jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(employeeId).orElse(null);
            if (findEmployeeJob == null) {
                return new ArrayList<>();
            } else {
                var grade = findEmployeeJob.getGrade();
                if (grade == null || grade.getRank() == null) {
                    return new ArrayList<EmployeeVm>();
                }
                // L'evaluateur actuel de la fiche (campagne en cours) n'est pas
                // un relais possible : il la note deja.
                UUID currentManagerId = campaignJpaRepository.findFirstByStatusCodeAndDeletedFalse("1")
                        .flatMap(campaign -> scorecardJpaRepository
                                .findFirstByDeletedFalseAndAssessedIdAndCampaignId(employeeId, campaign.getId()))
                        .map(scorecard -> scorecard.getManager() == null ? null : scorecard.getManager().getId())
                        .orElse(null);
                return this.jobJpaRepository.findByJobGradeRankLessThan(grade.getRank(), employeeId).stream()
                        .filter(e -> currentManagerId == null || e.getEmployee() == null
                                || !currentManagerId.equals(e.getEmployee().getId()))
                        .map(e -> {
                    OrganizationEntity organization = e.getOrganization();

                    if (organization != null) {
                        organization = findChiefOrganization(organization);
                    }
                    return createEmployeeVm(e.getEmployee(), e, organization);

                }).toList();
            }

        }
        return new ArrayList<>();
    }

    /**
     * Les fiches de l'agent connecte, ou il est l'evalue, en lecture seule.
     *
     * Sert aussi aux comptes desactives : leurs fiches ont ete archivees au
     * depart, elles sont donc reprises ici. Une seule fiche par campagne — la
     * fiche active s'il y en a une, sinon la derniere archivee.
     */
    public List<EmployeePerformanceVm> myScorecards() {
        var currentUser = customAuthenticationManager.getCurrentUser();
        if (currentUser == null || currentUser.isEmpty()) {
            throw new InfrastructureException("Cet utilisateur n'existe pas");
        }
        var employee = employeeJpaRepository.findByEmailAndDeletedFalse(currentUser)
                .or(() -> employeeJpaRepository.findFirstByEmailAndDeletedTrueOrderByCreatedDesc(currentUser));
        if (employee.isEmpty()) {
            return new ArrayList<>();
        }
        // Sans poste (compte desactive, ou reactive sans poste), l'agent ne voit
        // pas les campagnes ouvertes apres son depart : sa fiche n'y sera pas
        // notee. Elle reparait quand il reintegre un poste, dans « Evaluation ».
        boolean withoutJob = employee.get().isDeleted()
                || jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(employee.get().getId()).isEmpty();
        java.util.Date departedAt = withoutJob
                ? employeeDepartureJpaRepository.findFirstByEmployeeIdOrderByCreatedDesc(employee.get().getId())
                        .map(departure -> java.util.Date.from(departure.getCreated()))
                        .orElse(null)
                : null;
        // Periodes ou il occupait un poste. Vide si l'historique ne connait pas
        // cet agent (mouvements anterieurs a sa mise en place) : on s'en tient
        // alors aux regles ci-dessous.
        var periods = withoutJob
                ? employeeJobHistoryJpaRepository.findAllByEmployeeId(employee.get().getId())
                : List.<com.cie.hr.infrastructure.entity.EmployeeJobHistoryEntity>of();
        // Debut de ce que l'historique sait de lui. Une periode sans date de
        // debut veut dire « en poste avant l'historique » : tout est connu.
        // Sinon, ce qui precede sa premiere periode est inconnu, et une
        // campagne terminee avant n'est pas cachee faute de preuve.
        java.time.Instant trackedSince = periods.isEmpty() || periods.stream().anyMatch(p -> p.getStartedAt() == null)
                ? null
                : periods.stream().map(com.cie.hr.infrastructure.entity.EmployeeJobHistoryEntity::getStartedAt)
                        .min(java.time.Instant::compareTo).orElse(null);
        Map<UUID, ScorecardEntity> byCampaign = new LinkedHashMap<>();
        for (ScorecardEntity scorecard : scorecardJpaRepository.findAllByAssessedIdOrderByCreatedDesc(employee.get().getId())) {
            var campaign = scorecard.getCampaign();
            if (campaign == null || campaign.isDeleted()) {
                continue;
            }
            // Campagne pas encore demarree : l'agent ne connait pas les campagnes prevues.
            if (campaign.getStatus() == null || "0".equals(campaign.getStatus().getCode())) {
                continue;
            }
            if (departedAt != null && campaign.getStartDate() != null && campaign.getStartDate().after(departedAt)) {
                continue;
            }
            // Sans poste, pas de fiche dans la campagne en cours : il ne garde
            // que celles du temps ou il avait un poste. Exception : le compte
            // desactive voit la campagne en cours si elle a commence avant son
            // depart — il l'a commencee en poste — avec le statut de sa fiche.
            boolean startedBeforeDeparture = employee.get().isDeleted() && departedAt != null
                    && campaign.getStartDate() != null && !campaign.getStartDate().after(departedAt);
            if (withoutJob && "1".equals(campaign.getStatus().getCode()) && !startedBeforeDeparture) {
                continue;
            }
            // Seulement les campagnes tenues pendant qu'il avait un poste, pour
            // la partie que l'historique connait.
            boolean beforeTracking = trackedSince != null && campaign.getEndDate() != null
                    && !campaign.getEndDate().toInstant().isAfter(trackedSince);
            if (!periods.isEmpty() && !beforeTracking && periods.stream().noneMatch(period ->
                    (period.getStartedAt() == null || campaign.getEndDate() == null
                            || period.getStartedAt().isBefore(campaign.getEndDate().toInstant()))
                    && (period.getEndedAt() == null || campaign.getStartDate() == null
                            || period.getEndedAt().isAfter(campaign.getStartDate().toInstant())))) {
                continue;
            }
            UUID campaignId = scorecard.getCampaign().getId();
            ScorecardEntity kept = byCampaign.get(campaignId);
            if (kept == null || (kept.isDeleted() && !scorecard.isDeleted())) {
                byCampaign.put(campaignId, scorecard);
            }
        }
        return byCampaign.values().stream()
                .sorted(Comparator.comparing((ScorecardEntity s) -> s.getCampaign().getEndDate(),
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .map(scorecard -> getEmployeePerformanceVm(scorecard, false, false,
                        historicalJobTitle(employee.get().getId(), scorecard.getCampaign())))
                .toList();
    }

    /**
     * Les fiches que l'agent connecte a notees, en lecture seule.
     *
     * Sert aux comptes qui n'ont plus la page Evaluation — desactives, ou
     * reactives sans poste : un evaluateur garde la trace de ce qu'il a note.
     * Une fiche notee garde son evaluateur (la mise a jour nocturne ne touche
     * que les fiches non commencees) : `manager_id` suffit, fiches archivees
     * comprises. Une seule fiche par evalue et par campagne.
     */
    public List<EmployeePerformanceVm> myEvaluatedScorecards() {
        var currentUser = customAuthenticationManager.getCurrentUser();
        if (currentUser == null || currentUser.isEmpty()) {
            throw new InfrastructureException("Cet utilisateur n'existe pas");
        }
        var employee = employeeJpaRepository.findByEmailAndDeletedFalse(currentUser)
                .or(() -> employeeJpaRepository.findFirstByEmailAndDeletedTrueOrderByCreatedDesc(currentUser));
        if (employee.isEmpty()) {
            return new ArrayList<>();
        }
        Map<String, ScorecardEntity> byAssessedAndCampaign = new LinkedHashMap<>();
        for (ScorecardEntity scorecard : scorecardJpaRepository.findAllByManagerId(employee.get().getId())) {
            var campaign = scorecard.getCampaign();
            if (scorecard.getAssessed() == null || scorecard.getEvaluated_at() == null
                    || campaign == null || campaign.isDeleted()
                    || campaign.getStatus() == null || "0".equals(campaign.getStatus().getCode())) {
                continue;
            }
            String key = scorecard.getAssessed().getId() + "/" + campaign.getId();
            ScorecardEntity kept = byAssessedAndCampaign.get(key);
            if (kept == null || (kept.isDeleted() && !scorecard.isDeleted())) {
                byAssessedAndCampaign.put(key, scorecard);
            }
        }
        return byAssessedAndCampaign.values().stream()
                .sorted(Comparator.comparing((ScorecardEntity s) -> s.getCampaign().getEndDate(),
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .map(scorecard -> getEmployeePerformanceVm(scorecard, false, false,
                        historicalJobTitle(scorecard.getAssessed().getId(), scorecard.getCampaign())))
                .toList();
    }

    /**
     * Le contenu d'une fiche de l'agent connecte, en lecture seule. Refuse
     * toute fiche dont il n'est ni l'evalue ni l'evaluateur ; ne depend pas
     * de son poste.
     */
    public Object myScorecardDetails(UUID scorecardId) {
        var currentUser = customAuthenticationManager.getCurrentUser();
        var employee = employeeJpaRepository.findByEmailAndDeletedFalse(currentUser)
                .or(() -> employeeJpaRepository.findFirstByEmailAndDeletedTrueOrderByCreatedDesc(currentUser))
                .orElseThrow(() -> new InfrastructureException("Cet utilisateur n'existe pas"));
        var scorecard = scorecardJpaRepository.findById(scorecardId)
                .filter(s -> (s.getAssessed() != null && s.getAssessed().getId().equals(employee.getId()))
                        || (s.getManager() != null && s.getManager().getId().equals(employee.getId())))
                .orElseThrow(() -> new InfrastructureException("Cette fiche n'est pas la vôtre"));
        return scorecard.getManagerTemplate() != null ? scorecard.getManagerTemplate() : scorecard.getExpertTemplate();
    }

    public List<EvaluationVm> lastYearEvaluationStatistics(UUID id) {
        var currentUser = customAuthenticationManager.getCurrentUser();
        if (currentUser == null || currentUser.isEmpty()) {
            throw new InfrastructureException("Cet utilisateur n'existe pas");
        }
        int currentYear = LocalDate.now().getYear();
        Optional<EmployeeEntity> findEmployee = employeeJpaRepository.findById(id);
        if (findEmployee.isPresent()) {
            List<EvaluationVm> evaluationVmList = new ArrayList<>();
            var lastScorecards = scorecardJpaRepository.findFirst3ByDeletedFalseAndAssessedIdOrderByCampaignEndDateDesc(id);
            if (!lastScorecards.isEmpty()) {
                lastScorecards.forEach(scorecard -> {
                    Calendar cal = Calendar.getInstance();
                    cal.setTime(scorecard.getCampaign().getEndDate());

                    double note = (scorecard.getManagerTemplate() != null) ? scorecard.getManagerTemplate().note() : scorecard.getExpertTemplate().note();

                    Optional<ScoreRangeEntity> scoreRange = scoreRangeJpaRepository.findFirstByMinRangeLessThanEqualAndMaxRangeGreaterThanEqual(note, note);
                    String label = scoreRange.map(ScoreRangeEntity::getLabel).orElse("");

                    evaluationVmList.add(new EvaluationVm(label, note, cal.get(Calendar.YEAR)));

                });
            } else {
                evaluationVmList.add(new EvaluationVm("", 0d, currentYear));
                evaluationVmList.add(new EvaluationVm("", 0d, currentYear - 1));
                evaluationVmList.add(new EvaluationVm("", 0d, currentYear - 2));
            }
            return evaluationVmList;
        } else {
            return new ArrayList<>() {{
                add(new EvaluationVm("", 0d, currentYear));
                add(new EvaluationVm("", 0d, currentYear - 1));
                add(new EvaluationVm("", 0d, currentYear - 2));
            }};
        }
    }

    /**
     * Les collaborateurs de l'utilisateur connecte, pour une campagne.
     *
     * Cette methode comportait deux chemins, et les deux etaient faux.
     *
     * Quand le poste de l'appelant n'avait PAS de parent, elle renvoyait toute
     * la campagne. Dix postes occupes sont dans ce cas en base, dont celui du
     * Directeur General : ces dix personnes recevaient les 50 fiches.
     *
     * Quand il en avait un, elle descendait l'arbre des POSTES — qui n'est pas
     * aligne sur les evaluateurs reellement designes — et tentait un second
     * niveau en passant un identifiant d'EMPLOYE la ou un identifiant de POSTE
     * etait attendu, ce qui ne pouvait rien ramener.
     *
     * Les deux chemins construisaient en plus le meme objet avec l'organisation
     * et son type INVERSES l'un par rapport a l'autre : selon la branche, la
     * colonne « direction » affichait le pole, et inversement.
     *
     * Un seul chemin desormais, et une seule source : les fiches dont
     * l'appelant est l'evaluateur designe. Celles qu'il a deleguees y figurent
     * toujours, marquees comme telles — c'est son equipe, qu'il la note
     * lui-meme ou non.
     */
    public Optional<List<EmployeeListVm>> collaboratorsEvaluationScorecards(UUID campaignId) {
        var currentUser = customAuthenticationManager.getCurrentUser();
        if (currentUser == null || currentUser.isEmpty()) {
            throw new InfrastructureException("Cet utilisateur n'existe pas");
        }

        var findEmployee = employeeJpaRepository.findByEmailAndDeletedFalse(currentUser);
        if (findEmployee.isEmpty()) {
            return Optional.empty();
        }

        var findCampaign = campaignJpaRepository.findById(campaignId);
        if (findCampaign.isEmpty()) {
            return Optional.empty();
        }

        UUID callerId = findEmployee.get().getId();

        // Fiches que l'appelant a deleguees a quelqu'un d'autre : elles restent
        // dans sa liste, signalees par `is_delegate`. Deleguer deplace
        // `manager_id` vers le relais, si bien que la requete par evaluateur ne
        // les remonte plus : il faut les rechercher par la delegation.
        List<DelegationEntity> givenDelegations = delegationJpaRepository
                .findByCampaignIdAndGiverIdAndDeletedFalse(findCampaign.get().getId(), callerId);
        List<UUID> delegatedAssessedIds = givenDelegations.stream()
                .map(delegation -> delegation.getEmployee().getId())
                .toList();

        List<ScorecardEntity> scorecards = new ArrayList<>(scorecardJpaRepository
                .findAllByDeletedFalseAndManagerIdAndCampaignId(callerId, campaignId));

        List<UUID> alreadyListed = scorecards.stream()
                .filter(scorecard -> scorecard.getAssessed() != null)
                .map(scorecard -> scorecard.getAssessed().getId())
                .collect(Collectors.toList());

        delegatedAssessedIds.stream()
                .filter(assessedId -> !alreadyListed.contains(assessedId))
                .forEach(assessedId -> getScorecard(campaignId, assessedId).ifPresent(scorecards::add));

        LOGGER.info("Collaborators found: {}", scorecards.size());

        List<EmployeeListVm> employeeListVms = scorecards.stream()
                .filter(scorecard -> scorecard.getAssessed() != null)
                .map(scorecard -> {
                    boolean isDelegated = delegatedAssessedIds.contains(scorecard.getAssessed().getId());
                    return new EmployeeListVm(
                            scorecard.getId(),
                            scorecard.getAssessed().getLastname(),
                            scorecard.getAssessed().getFirstname(),
                            scorecard.getAssessed().getEmployeeNumber(),
                            scorecard.getAssessed().getId(),
                            scorecard.getAssessed().getEmail(),
                            scorecard.getJob() == null ? null : scorecard.getJob().getTitle(),
                            scorecard.getStatus().getId(),
                            scorecard.getStatus().getName(),
                            scorecard.getExpertTemplate() == null,
                            scorecard.getEvaluated_at(),
                            scorecard.getJob() == null ? null : scorecard.getJob().getOrganization(),
                            scorecard.getJob() == null ? null : scorecard.getJob().getOrganization_type(),
                            scorecard.getJob() == null ? null : scorecard.getJob().getGrade(),
                            isDelegated,
                            disputesJpaRepository.findFirstByScorecardId(scorecard.getId()).stream()
                                    .map(DisputesMapper::toDisputeOnlyVm).collect(Collectors.toList()),
                            isDelegated ? callerId : null,
                            scorecard.getExpertTemplate() == null
                                    ? scorecard.getManagerTemplate().note()
                                    : scorecard.getExpertTemplate().note(),
                            scorecard.getCampaign().getName(),
                            hasDelegationHistory(campaignId, scorecard.getAssessed().getId(), callerId),
                            false,
                            null
                    );
                })
                .collect(Collectors.toList());

        return Optional.of(employeeListVms);
    }

    public DashboardStat dashboardStat(UUID campaignId, String userType) {
        if (userType.equals("RH") || userType.equals("RHU")) {
            LOGGER.info("Je suis dans le bloc RH");
            var collaborators = getPerformanceScorecards(userType);
            LOGGER.info("Collaborators: {}", collaborators);
            StatsTemplate my_teams_stats;
            if (collaborators.isEmpty()) {
                my_teams_stats = new StatsTemplate(0, 0);
            } else {
                var collaboratorsList = collaborators.get();
                var collaboratorsCount = collaboratorsList.size();
                var collaboratorsWithEvaluationCount = collaboratorsList.stream().filter(e -> e.evaluated_at() != null).count();
                my_teams_stats = new StatsTemplate(collaboratorsCount, (int) collaboratorsWithEvaluationCount);
            }
            return new DashboardStat(
                    my_teams_stats,
                    new StatsTemplate(0, 0)
            );
        }
        var collaborators = collaboratorsEvaluationScorecards(campaignId);
        var myScorecards = getEvaluationScorecards();
        StatsTemplate my_teams_stats;
        if (collaborators.isEmpty()) {
            my_teams_stats = new StatsTemplate(0, 0);
        } else {
            var collaboratorsList = collaborators.get();
            var collaboratorsCount = collaboratorsList.size();
            var collaboratorsWithEvaluationCount = collaboratorsList.stream().filter(e -> e.evaluated_at() != null).count();
            my_teams_stats = new StatsTemplate(collaboratorsCount, (int) collaboratorsWithEvaluationCount);
        }

        StatsTemplate my_stats;
        if (myScorecards.isEmpty()) {
            my_stats = new StatsTemplate(0, 0);
        } else {
            var myScorecardsWithEvaluationCount = myScorecards.stream().filter(e -> e.evaluated_at() != null).count();
            my_stats = new StatsTemplate(myScorecards.size(), (int) myScorecardsWithEvaluationCount);
        }

        return new DashboardStat(
                my_stats,
                my_teams_stats
        );
    }

    private boolean checkIfLastClosedCampaign(UUID campaignId) {
        if (campaignId == null) {
            throw new IllegalArgumentException("Campaign ID must not be null");
        }
        CampaignEntity campaign = findLastClosedCampaign();
        return campaign != null && campaign.getId().equals(campaignId);
    }

    private CampaignEntity findLastClosedCampaign() {
        return campaignJpaRepository.findFirstByStatusCodeAndDeletedFalseOrderByEndDateDesc("2").orElse(null);
    }

    private boolean checkIfDerogationExist(UUID campaignId, UUID employeeId) {
        if (campaignId == null || employeeId == null) {
            throw new IllegalArgumentException("Campaign ID or Employee must not be null");
        }
        List<DerogationEntity> derogation = derogationJpaRepository.findByEmployeeIdAndCampaignId(employeeId, campaignId);
        return !derogation.isEmpty() && derogation.stream().anyMatch(e -> !e.isDeleted());
    }

    private boolean checkIfEmployeeCanBeEvaluated(UUID campaignId, UUID employeeId) {
        if (campaignId == null || employeeId == null) {
            throw new IllegalArgumentException("Campaign ID or Employee must not be null");
        }
        return checkIfLastClosedCampaign(campaignId) && checkIfDerogationExist(campaignId, employeeId);
    }

    private boolean checkIfScorecardCanBeDerogate(UUID campaignId, UUID employeeId) {
        if (campaignId == null || employeeId == null) {
            throw new IllegalArgumentException("Campaign ID or Employee must not be null");
        }
        return checkIfLastClosedCampaign(campaignId) && !checkIfDerogationExist(campaignId, employeeId);
    }

    private EmployeePerformanceVm getEmployeePerformanceVm(ScorecardEntity scorecard) {
        return getEmployeePerformanceVm(scorecard, false);
    }

    private EmployeePerformanceVm getEmployeePerformanceVm(ScorecardEntity scorecard, boolean withDelegationHistory) {
        return getEmployeePerformanceVm(scorecard, withDelegationHistory, true, null);
    }

    /**
     * Intitule du poste occupe pendant une campagne, d'apres l'historique des
     * postes. Vide si l'historique ne couvre pas cette periode.
     */
    private String historicalJobTitle(UUID employeeId, CampaignEntity campaign) {
        return employeeJobHistoryJpaRepository.findAllByEmployeeId(employeeId).stream()
                .filter(period -> period.getStartedAt() != null || period.getEndedAt() != null)
                .filter(period -> (period.getStartedAt() == null || campaign.getEndDate() == null
                        || period.getStartedAt().isBefore(campaign.getEndDate().toInstant()))
                        && (period.getEndedAt() == null || campaign.getStartDate() == null
                        || period.getEndedAt().isAfter(campaign.getStartDate().toInstant())))
                .findFirst()
                .flatMap(period -> jobJpaRepository.findById(period.getJobId()))
                .map(JobEntity::getTitle)
                .orElse(null);
    }

    /**
     * @param useCurrentJob    sans poste enregistre sur la fiche, reprendre le
     *                         poste actuel de l'agent (listes de la campagne) ;
     *                         sinon, s'en tenir a `historicalJob`
     * @param historicalJob    poste occupe pendant la campagne, s'il est connu
     */
    private EmployeePerformanceVm getEmployeePerformanceVm(ScorecardEntity scorecard, boolean withDelegationHistory,
                                                           boolean useCurrentJob, String historicalJob) {
        JobEntity findEmployeeJob = jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(scorecard.getAssessed().getId()).orElse(null);
        // La delegation en cours : le menu de la fiche ne doit pas proposer de
        // deleguer une fiche deja confiee, ce que le serveur refuserait.
        DelegationEntity activeDelegation = delegationJpaRepository
                .findByEmployeeIdAndCampaignIdAndDeletedFalse(scorecard.getAssessed().getId(), scorecard.getCampaign().getId())
                .orElse(null);
        return new EmployeePerformanceVm(
                scorecard.getId(),
                scorecard.getCampaign().getName(),
                scorecard.getCampaign().getId(),
                scorecard.getManager() == null ? null :
                        scorecard.getManager().getFirstname(),
                scorecard.getAssessed().getLastname(),
                scorecard.getAssessed().getFirstname(),
                scorecard.getAssessed().getEmployeeNumber(),
                scorecard.getAssessed().getId(),
                scorecard.getAssessed().getEmail(),
                scorecard.getJob() != null && scorecard.getJob().getTitle() != null
                        ? scorecard.getJob().getTitle()
                        : !useCurrentJob ? historicalJob
                        : findEmployeeJob == null ? null : findEmployeeJob.getTitle(),
                scorecard.getStatus().getId(),
                scorecard.getStatus().getName(),
                scorecard.getExpertTemplate() == null ? scorecard.getManagerTemplate().note() :
                        scorecard.getExpertTemplate().note(),
                scorecard.getEvaluated_at(),
                scorecard.getCampaign().getStartDate(),
                scorecard.getCampaign().getEndDate(),
                scorecard.getJob() == null ?
                        findEmployeeJob == null ? null :
                                findEmployeeJob.getOrganization().getType().getName() :
                        scorecard.getJob().getOrganization_type(),
                scorecard.getJob() == null ?
                        findEmployeeJob == null ? null :
                                findEmployeeJob.getOrganization().getName() :
                        scorecard.getJob().getOrganization(),
                scorecard.getJob() == null ? findEmployeeJob == null ? null :
                        findEmployeeJob.getGrade().getName() :
                        scorecard.getJob().getGrade(),
                checkIfEmployeeCanBeEvaluated(scorecard.getCampaign().getId(), scorecard.getAssessed().getId()),
                checkIfScorecardCanBeDerogate(scorecard.getCampaign().getId(), scorecard.getAssessed().getId()),
                activeDerogationUntil(scorecard) != null,
                activeDerogationUntil(scorecard),
                withDelegationHistory && !delegationJpaRepository
                        .findByEmployeeIdAndCampaignIdOrderByCreatedDesc(
                                scorecard.getAssessed().getId(), scorecard.getCampaign().getId())
                        .isEmpty(),
                activeDelegation != null,
                activeDelegation == null || activeDelegation.getGiver() == null ? null : activeDelegation.getGiver().getId()
        );
    }

    /**
     * Date de fin de la derogation encore active sur cette fiche, ou null.
     * Affichee a la RH a cote de la fiche, comme chez l'evaluateur.
     */
    private java.time.LocalDate activeDerogationUntil(ScorecardEntity scorecard) {
        if (scorecard.getCampaign() == null || scorecard.getAssessed() == null) {
            return null;
        }
        return derogationJpaRepository
                .findByEmployeeIdAndCampaignId(scorecard.getAssessed().getId(), scorecard.getCampaign().getId())
                .stream()
                .filter(derogation -> !derogation.isDeleted())
                .map(DerogationEntity::getExpiredAt)
                .filter(java.util.Objects::nonNull)
                .max(java.util.Comparator.naturalOrder())
                .orElse(null);
    }

    private List<DisputeOnlyVm> getDisputes(UUID scorecardId) {
        return disputesJpaRepository.findFirstByScorecardId(scorecardId).stream().map(DisputesMapper::toDisputeOnlyVm).toList();
    }

    private UUID getDelegateBy(UUID campaignId, UUID employeeId, UUID currentUser) {
        List<UUID> toRemoveList = getUUIDToRemoveList(campaignId, currentUser);
        List<DelegationEntity> delegationEntityList = getDelegationList(campaignId, currentUser);
        List<DelegationEntity> delegationGiveByCurrentUser = getDelegationGiveByCurrentUser(campaignId, currentUser);
        LOGGER.info("Delegate by Remove list: {}", toRemoveList);
        return toRemoveList.contains(employeeId) ?
                delegationEntityList.stream()
                        .filter(x -> x.getEmployee().getId().equals(employeeId))
                        .findFirst()
                        .map(elt -> elt.getGiver().getId()).orElse(null) :
                // Deleguee par l'agent ou en son nom : elle compte comme la
                // sienne (il peut la consulter et l'annuler).
                delegationGiveByCurrentUser.stream()
                        .filter(x -> x.getEmployee().getId().equals(employeeId))
                        .findFirst()
                        .map(elt -> currentUser).orElse(null);
    }

    private List<DelegationEntity> getDelegationList(UUID campaignId, UUID employeeId) {
        return delegationJpaRepository.findByCampaignIdAndReceiverIdAndDeletedFalse(campaignId, employeeId);
    }

    /**
     * Delegations dont l'agent est a l'origine : celles qu'il a accordees, et
     * celles que le RH a accordees en son nom sur ses fiches. Sans ces
     * dernieres, une fiche deleguee par le RH disparaissait de la liste de
     * son evaluateur.
     */
    private List<DelegationEntity> getDelegationGiveByCurrentUser(UUID campaignId, UUID employeeId) {
        List<DelegationEntity> given = new ArrayList<>(
                delegationJpaRepository.findByCampaignIdAndGiverIdAndDeletedFalse(campaignId, employeeId));
        delegationJpaRepository.findByCampaignIdAndPreviousManagerIdAndDeletedFalse(campaignId, employeeId)
                .forEach(delegation -> {
                    if (given.stream().noneMatch(e -> e.getId().equals(delegation.getId()))) {
                        given.add(delegation);
                    }
                });
        return given;
    }

    private List<UUID> getUUIDToRemoveList(UUID campaignId, UUID employeeId) {
        return getDelegationList(campaignId, employeeId).stream().map(e -> e.getEmployee().getId()).toList();
    }

    private List<UUID> currentEmployeeDelegationIds(UUID campaignId, UUID employeeId) {
        return getDelegationGiveByCurrentUser(campaignId, employeeId).stream().map(e -> e.getEmployee().getId()).toList();
    }

    private List<JobEntity> getJobEntitiesList(UUID campaignId, UUID employeeId) {
        var delegationList = getDelegationList(campaignId, employeeId);
        JobEntity job = findEmployeeJob(employeeId);
        if (job == null) {
            return new ArrayList<>();
        }
        if (!delegationList.isEmpty()) {
            List<UUID> toRemoveList = getUUIDToRemoveList(campaignId, employeeId);
            LOGGER.info("To remove list: {}", toRemoveList);
            return jobJpaRepository.findByParentIdOrEmployeeIdIn(job.getId(), toRemoveList);
        } else {
            LOGGER.info("Delegation list is empty");
            return jobJpaRepository.findByParentId(job.getId());
        }
    }

    private JobEntity findEmployeeJob(UUID employeeId) {
        return jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(employeeId).orElse(null);
    }

    private Optional<ScorecardEntity> getScorecard(UUID campaignId, UUID employeeId) {
        return scorecardJpaRepository.findFirstByDeletedFalseAndAssessedIdAndCampaignId(employeeId, campaignId);
    }

    private boolean isDelegate(UUID campaignId, UUID employeeId, UUID currentUser) {
        List<UUID> toRemoveList = getUUIDToRemoveList(campaignId, currentUser);
        List<UUID> myDelegationIds = currentEmployeeDelegationIds(campaignId, currentUser);
        LOGGER.info("Remove list: {}", toRemoveList);
        LOGGER.info("My delegation list: {}", myDelegationIds);
        LOGGER.info("My Employee Id {}", employeeId);
        return toRemoveList.contains(employeeId) || myDelegationIds.contains(employeeId);
    }

    private EmployeeListVm getEmployee(ScorecardEntity scorecard, JobEntity job, UUID currentUser) {
        EmployeeEntity employee = job.getEmployee();
        return new EmployeeListVm(
                scorecard.getId(),
                employee.getLastname(),
                employee.getFirstname(),
                employee.getEmployeeNumber(),
                employee.getId(),
                employee.getEmail(),
                scorecard.getJob() == null ? job.getTitle() : scorecard.getJob().getTitle(),
                scorecard.getStatus().getId(),
                scorecard.getStatus().getName(),
                scorecard.getExpertTemplate() == null,
                scorecard.getEvaluated_at(),
                scorecard.getJob() == null ? job.getOrganization().getName() : scorecard.getJob().getOrganization(),
                scorecard.getJob() == null ? job.getOrganization().getType().getName() : scorecard.getJob().getOrganization_type(),
                scorecard.getJob() == null ? job.getGrade().getName() : scorecard.getJob().getGrade(),
                isDelegate(scorecard.getCampaign().getId(), employee.getId(), currentUser),
                getDisputes(scorecard.getId()),
                getDelegateBy(scorecard.getCampaign().getId(), employee.getId(), currentUser),
                scorecard.getExpertTemplate() == null ? scorecard.getManagerTemplate().note() : scorecard.getExpertTemplate().note(),
                scorecard.getCampaign().getName(),
                hasDelegationHistory(scorecard.getCampaign().getId(), employee.getId(), currentUser),
                false,
                null
        );
    }

    /**
     * Remove duplicate scorecards for the same employee, keeping only the most recent one.
     * Since UUIDs are v7 (time-ordered), we compare them lexicographically to get the latest.
     */
    private List<EmployeePerformanceVm> deduplicateByEmployee(List<EmployeePerformanceVm> scorecards) {
        Map<UUID, EmployeePerformanceVm> deduplicatedMap = new java.util.HashMap<>();
        
        for (EmployeePerformanceVm scorecard : scorecards) {
            UUID employeeId = scorecard.employeeId();
            
            if (!deduplicatedMap.containsKey(employeeId)) {
                deduplicatedMap.put(employeeId, scorecard);
            } else {
                // Keep the scorecard with the higher (more recent) scorecardId (UUID v7 is time-ordered)
                EmployeePerformanceVm existing = deduplicatedMap.get(employeeId);
                if (scorecard.scorecardId().compareTo(existing.scorecardId()) > 0) {
                    deduplicatedMap.put(employeeId, scorecard);
                }
            }
        }
        
        return new ArrayList<>(deduplicatedMap.values());
    }
}

