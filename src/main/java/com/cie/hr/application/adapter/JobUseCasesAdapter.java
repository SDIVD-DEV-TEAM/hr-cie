package com.cie.hr.application.adapter;

import com.cie.hr.domain.port.JobHistoryPort;
import com.cie.hr.domain.port.DelegationRepositoryPort;
import com.cie.hr.common.utils.SuperiorJobResolver;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.cie.hr.application.command.AssignJobToEmployeeCommand;
import com.cie.hr.application.command.CreateJobCommand;
import com.cie.hr.application.command.DeleteJobCommand;
import com.cie.hr.application.command.UpdateJobCommand;
import com.cie.hr.application.command.UpdateJobScorecard;
import com.cie.hr.common.exception.ApplicationException;
import com.cie.hr.common.utils.CheckRHEmployee;
import com.cie.hr.domain.entity.Campaign;
import com.cie.hr.domain.entity.EmployeeDomain;
import com.cie.hr.domain.entity.Grade;
import com.cie.hr.domain.entity.Job;
import com.cie.hr.domain.valueobject.JobEmbedded;
import com.cie.hr.domain.entity.NoteDistribution;
import com.cie.hr.domain.entity.Organization;
import com.cie.hr.domain.entity.ScorecardDomain;
import com.cie.hr.domain.port.CampaignRepositoryPort;
import com.cie.hr.domain.port.EmployeeRepositoryPort;
import com.cie.hr.domain.port.GradeRepositoryPort;
import com.cie.hr.domain.port.JobRepositoryPort;
import com.cie.hr.domain.port.NoteDistributionRepositoryPort;
import com.cie.hr.domain.port.OrganizationRepositoryPort;
import com.cie.hr.domain.port.ScoreCardRepositoryPort;
import com.cie.hr.domain.port.ScorecardExpertTemplateRepositoryPort;
import com.cie.hr.domain.port.ScorecardManagerTemplateRepositoryPort;
import com.cie.hr.domain.port.StatusRepositoryPort;
import com.cie.hr.domain.usecase.JobUseCases;
import com.cie.hr.infrastructure.service.viewmodel.ScorecardTemplateImportVm;
import com.cie.hr.infrastructure.valueobject.EvaluationScorecardExpert;
import com.cie.hr.infrastructure.valueobject.EvaluationScorecardManager;
import com.cie.hr.infrastructure.valueobject.FormSpecialLine;
import com.cie.hr.infrastructure.valueobject.FormSpecialSection;
import com.fasterxml.uuid.Generators;

/**
 * @author Koty BLEU
 * @created 08/05/2023
 * @project hr
 */

@Component
public class JobUseCasesAdapter implements JobUseCases {

    private final OrganizationRepositoryPort organizationRepositoryPort;

    private final JobRepositoryPort jobRepositoryPort;

    private final EmployeeRepositoryPort employeeRepository;

    private final GradeRepositoryPort gradeRepositoryPort;

    private final CheckRHEmployee checkRHEmployee;

    private final ScoreCardRepositoryPort scoreCardRepositoryPort;

    private final CampaignRepositoryPort campaignRepositoryPort;

    private final ScorecardExpertTemplateRepositoryPort scorecardExpertTemplateRepositoryPort;

    private final ScorecardManagerTemplateRepositoryPort scorecardManagerTemplateRepositoryPort;

    private final StatusRepositoryPort statusRepositoryPort;

    private final Logger LOGGER = LoggerFactory.getLogger(getClass());

    private final NoteDistributionRepositoryPort noteDistributionRepositoryPort;

    private final SuperiorJobResolver superiorJobResolver;

    private final DelegationRepositoryPort delegationRepositoryPort;

    private final JobHistoryPort jobHistoryPort;

    public JobUseCasesAdapter(OrganizationRepositoryPort organizationRepositoryPort, JobRepositoryPort jobRepositoryPort,
                              EmployeeRepositoryPort employeeRepository, GradeRepositoryPort gradeRepositoryPort,
                              CheckRHEmployee checkRHEmployee, ScoreCardRepositoryPort scoreCardRepositoryPort,
                              CampaignRepositoryPort campaignRepositoryPort,
                              ScorecardExpertTemplateRepositoryPort scorecardExpertTemplateRepositoryPort,
                              ScorecardManagerTemplateRepositoryPort scorecardManagerTemplateRepositoryPort,
                              StatusRepositoryPort statusRepositoryPort,
                              NoteDistributionRepositoryPort noteDistributionRepositoryPort,
                              SuperiorJobResolver superiorJobResolver,
                              DelegationRepositoryPort delegationRepositoryPort,
                              JobHistoryPort jobHistoryPort) {
        this.jobHistoryPort = jobHistoryPort;
        this.superiorJobResolver = superiorJobResolver;
        this.delegationRepositoryPort = delegationRepositoryPort;
        this.organizationRepositoryPort = organizationRepositoryPort;
        this.jobRepositoryPort = jobRepositoryPort;
        this.employeeRepository = employeeRepository;
        this.gradeRepositoryPort = gradeRepositoryPort;
        this.checkRHEmployee = checkRHEmployee;
        this.scoreCardRepositoryPort = scoreCardRepositoryPort;
        this.campaignRepositoryPort = campaignRepositoryPort;
        this.scorecardExpertTemplateRepositoryPort = scorecardExpertTemplateRepositoryPort;
        this.scorecardManagerTemplateRepositoryPort = scorecardManagerTemplateRepositoryPort;
        this.statusRepositoryPort = statusRepositoryPort;
        this.noteDistributionRepositoryPort = noteDistributionRepositoryPort;
    }

    @Override
    public UUID createJob(CreateJobCommand command) {
        command.checkValidity();

        // Check rights
        if (checkRHEmployee.employeeIsNotRH()) {
            throw new ApplicationException("Vous n'êtes pas autorisé à effectuer cette action");
        }

        LOGGER.info("Command : {}", command);

        EmployeeDomain employeeDomain;
        // Find employee
        if (command.employeeId() != null) {
            var employee = employeeRepository.findById(command.employeeId());

            if (employee.isEmpty())
                throw new ApplicationException("Cette employée n'existe pas");

            employeeDomain = employee.get();
        } else {
            employeeDomain = null;
        }

        // Find grade
        var grade = gradeRepositoryPort.findById(command.gradeId());

        if (grade.isEmpty())
            throw new ApplicationException("Ce grade n'existe pas");

        // Find Organization
        Optional<Organization> organization = organizationRepositoryPort.findById(command.organisationId());


        if (organization.isEmpty())
            throw new ApplicationException("Cette organisation n'existe pas");

        // Poste superieur : celui choisi par la RH, sinon la proposition. Une
        // egalite entre deux chefs possibles n'est jamais tranchee au hasard.
        UUID parentId = resolveParentId(null, command.parentId(), command.gradeId(), organization.get().getId());

        String finalGrade = grade.get().getCode();

        var newJob = Job.newBuilder()
                .title(command.title())
                .code(command.code())
                .grade(grade.get())
                .organizationId(organization.get())
                .employeeId(employeeDomain)
                .parentId(parentId).build();

        newJob.checkBusinessRules(jobRepositoryPort, employeeRepository);

        List<String> codes = new ArrayList<>() {{
            add("0");
            add("1");
        }};
        var checkCampaign = campaignRepositoryPort.findByStatusCodeIn(codes);

        if (employeeDomain != null && !checkCampaign.isEmpty()) {
            checkCampaign.forEach(campaign -> {
                // Find if scorecard already exist
                var findScorecard = scoreCardRepositoryPort.findByAssessed_IdAndCampaignId(employeeDomain.id(), campaign.getId());

                // Une fiche deja entamee garde ses notes. Du meme modele, elle
                // reste la fiche active ; d'un autre modele, elle est archivee
                // et une fiche du bon modele est creee a cote.
                if (findScorecard.isPresent() && !isNotStarted(findScorecard.get())) {
                    // Une fiche cloturee n'est plus jamais modifiee.
                    if (isClosed(findScorecard.get()) || matchesGrade(findScorecard.get(), finalGrade)) {
                        return;
                    }
                    scoreCardRepositoryPort.archive(findScorecard.get());
                } else {
                    findScorecard.ifPresent(scoreCardRepositoryPort::delete);
                }

                if (finalGrade.equals("CE")) {
                    var scorecardForExpert = scorecardExpertTemplateRepositoryPort.findFirstByTypeAndActiveTrue(2);
                    // Création de la fiche de l'employé
                    if (scorecardForExpert.isPresent()) {
                        var startStatus = statusRepositoryPort.findByCode("0");
                        if (startStatus.isEmpty()) {
                            throw new ApplicationException("Ce statut n'existe pas");
                        }
                        EvaluationScorecardExpert evaluationScorecardExpert = new EvaluationScorecardExpert(campaign.getId(), 0d, startStatus.get().getName(), scorecardForExpert.get());
                        ScorecardDomain scorecard = ScorecardDomain.newBuilder()
                                .id(Generators.timeBasedEpochGenerator().generate())
                                .campaign(campaign)
                                .status(startStatus.get())
                                .assessed(newJob.getEmployeeId())
                                .job(jobSnapshot(newJob))
                                .scorecardForManagerForm(null)
                                .scorecardForExpert(evaluationScorecardExpert)
                                .manager(null)
                                .build();
                        this.scoreCardRepositoryPort.save(scorecard);
                    } else {
                        LOGGER.info("Le fiche d'évaluation est introuvable pour cet expert");
                    }
                } else {
                    var scorecardTemplate = scorecardManagerTemplateRepositoryPort.findFirstByTypeAndActiveTrue(1);
                    // Création de la fiche de l'employé
                    if (scorecardTemplate.isPresent()) {
                        var startStatus = statusRepositoryPort.findByCode("0");
                        if (startStatus.isEmpty()) {
                            throw new ApplicationException("Ce statut n'existe pas");
                        }
                        EvaluationScorecardManager evaluationScorecardManager = new EvaluationScorecardManager(campaign.getId(), 0d, startStatus.get().getName(), scorecardTemplate.get());
                        ScorecardDomain scorecard = ScorecardDomain.newBuilder()
                                .id(Generators.timeBasedEpochGenerator().generate())
                                .campaign(campaign)
                                .status(startStatus.get())
                                .assessed(newJob.getEmployeeId())
                                .job(jobSnapshot(newJob))
                                .scorecardForExpert(null)
                                .scorecardForManagerForm(evaluationScorecardManager)
                                .manager(null)
                                .build();
                        this.scoreCardRepositoryPort.save(scorecard);
                    } else {
                        LOGGER.info("Le fiche d'évaluation est introuvable pour ce manager");
                    }
                }
            });
        }

        jobRepositoryPort.save(newJob);

        // L'evaluateur de la fiche creee ci-dessus : le titulaire du poste superieur.
        if (employeeDomain != null) {
            updateScorecardManager(employeeDomain, newJob);
        }

        recordJobHistory();
        return newJob.getId();
    }

    @Override
    public UUID updateJob(UpdateJobCommand command) {
        command.checkValidity();

        // Check rights
        if (checkRHEmployee.employeeIsNotRH()) {
            throw new ApplicationException("Vous n'êtes pas autorisé à effectuer cette action");
        }

        // Find employee
        EmployeeDomain employeeDomain = null;

        CreateJobCommand job = command.job();

        // Trigger CI rebuild
        // Find employee
        if (job.employeeId() != null) {
            var employee = employeeRepository.findById(job.employeeId());

            if (employee.isEmpty())
                throw new ApplicationException("Cette employée n'existe pas");

            employeeDomain = employee.get();
        }

        Optional<Organization> currentOrganization = organizationRepositoryPort.findById(job.organisationId());
        Grade currentGrade = gradeRepositoryPort.findById(job.gradeId()).orElse(null);

        if (currentOrganization.isEmpty())
            throw new ApplicationException("Cette organisation n'existe pas");

        // Poste superieur : celui choisi par la RH ; sans choix, on garde le
        // lien existant au lieu de le recalculer.
        UUID existingParentId = jobRepositoryPort.findById(command.jobId()).map(Job::getParentId).orElse(null);
        UUID parentId = job.parentId() != null
                ? resolveParentId(command.jobId(), job.parentId(), job.gradeId(), currentOrganization.get().getId())
                : existingParentId != null
                        ? existingParentId
                        : resolveParentId(command.jobId(), null, job.gradeId(), currentOrganization.get().getId());

        LOGGER.info("Before start creating JobUpate");
        var jobUpdates = Job.newBuilder()
                .id(command.jobId())
                .title(job.title())
                .code(job.code())
                .organizationId(currentOrganization.get())
                .parentId(parentId)
                .grade(currentGrade)
                .employeeId(employeeDomain)
                .build();

        LOGGER.info("Before start checking business rules");
        jobUpdates.checkBusinessRulesOnUpdate(jobRepositoryPort, employeeRepository);

        LOGGER.info("Before start updating job {}",jobUpdates);
        var jobRefreshed = jobRepositoryPort.findById(command.jobId()).map(e -> {
            e.setTitle(jobUpdates.getTitle());
            e.setCode(jobUpdates.getCode());
            e.setOrganizationId(jobUpdates.getOrganizationId());
            e.setParentId(jobUpdates.getParentId());
            e.setGrade(jobUpdates.getGrade());
            e.setEmployeeId(jobUpdates.getEmployeeId());
            return e;
        }).orElse(null);

        if (jobRefreshed == null) {
            LOGGER.info("Job not found {}", command.jobId());
            return null;
        } else {
            this.jobRepositoryPort.updateAndSave(jobRefreshed);
            
            // Mettre à jour le manager dans les scorecards de l'employé si le job a changé
            if (jobRefreshed.getEmployeeId() != null) {
                updateScorecardManager(jobRefreshed.getEmployeeId(), jobRefreshed);
            }
            
            // Les subordonnes de ce poste suivent son titulaire. Les liens
            // « poste superieur » des autres postes ne sont plus touches.
            refreshSubordinateManagers(jobRefreshed);

            // Ensure scorecard exists for the employee if added/modified during an active campaign
            if (jobRefreshed.getEmployeeId() != null) {
                replaceScorecardsForNewJob(jobRefreshed.getEmployeeId().id(), jobRefreshed.getGrade().getCode());
                createScorecardForEmployee(jobRefreshed.getEmployeeId(), jobRefreshed.getGrade().getCode(), jobRefreshed);
                // La fiche qui vient d'etre creee recoit elle aussi son evaluateur.
                updateScorecardManager(jobRefreshed.getEmployeeId(), jobRefreshed);
            }

            recordJobHistory();
            return jobRefreshed.getId();
        }
    }

    @Override
    public Boolean deleteJob(DeleteJobCommand command) {

        // Check rights
        if (checkRHEmployee.employeeIsNotRH()) {
            throw new ApplicationException("Vous n'êtes pas autorisé à effectuer cette action");
        }

        var jobToDeleted = Job.newBuilder().id(command.id()).build();
        jobToDeleted.checkBusinessRulesOnDelete(jobRepositoryPort);

        var jobFromDb = jobRepositoryPort.findById(jobToDeleted.getId());
        if (jobFromDb.isPresent()) {
            jobFromDb.get().setDeleted(true);
            jobRepositoryPort.updateAndSave(jobFromDb.get());
            recordJobHistory();
            return true;
        }
        return false;
    }

    /** Note le mouvement de poste ; un echec ici ne doit pas annuler le mouvement. */
    private void recordJobHistory() {
        try {
            jobHistoryPort.sync();
        } catch (Exception e) {
            LOGGER.error("Historique des postes non mis a jour", e);
        }
    }

    @Override
    public Boolean assignJobToEmployee(AssignJobToEmployeeCommand command) {
        command.checkValidity();

        // Check rights
        if (checkRHEmployee.employeeIsNotRH()) {
            throw new ApplicationException("Vous n'êtes pas autorisé à effectuer cette action");
        }

        // Find job
        var job = jobRepositoryPort.findById(command.jobId());

        if (job.isEmpty()) {
            throw new ApplicationException("Ce poste n'existe pas");
        }

        Job jobDomain = job.get();
        EmployeeDomain currentEmployee = jobDomain.getEmployeeId();

        if (command.employeeId() == null) {
            if (currentEmployee == null) {
                throw new ApplicationException("Veuillez sélectionner un employée si vous souhaitez affecter ce poste");
            } else {
                jobDomain.setEmployeeId(null);
                // Retrait du poste : l'employe garde ses fiches et ses notes.
                jobRepositoryPort.updateAndSave(jobDomain);
                // Poste devenu vacant : ses subordonnes remontent au poste pourvu suivant.
                refreshSubordinateManagers(jobDomain);
                recordJobHistory();
                return true;
            }
        } else {
            if (jobDomain.getEmployeeId() != null) {
                throw new ApplicationException("Ce poste est déjà occupé par " + jobDomain.getEmployeeId().firstname() + " " + jobDomain.getEmployeeId().lastname());
            }
            // Find employee
            var employee = employeeRepository.findById(command.employeeId());

            if (employee.isEmpty()) {
                throw new ApplicationException("Cet employée n'existe pas");
            }

            // Find employee Job
            Job findEmployeeJob = jobRepositoryPort.findByEmployeeId(employee.get().id()).orElse(null);
            if (findEmployeeJob != null) {
                // Libérer l'ancien poste
                findEmployeeJob.setEmployeeId(null);
                jobRepositoryPort.updateAndSave(findEmployeeJob);
                
                refreshSubordinateManagers(findEmployeeJob);
            }

            // Affecter au nouveau poste (toujours exécuté)
            jobDomain.setEmployeeId(employee.get());
            jobRepositoryPort.updateAndSave(jobDomain);
            // Nouveau poste : une fiche pas encore commencee est refaite pour lui.
            // Une fiche entamee garde ses notes ; si le poste change de modele
            // (Conseiller & Expert / manager), elle est archivee et une fiche du
            // bon modele est creee. Vaut aussi pour la fiche gardee apres un
            // retrait de poste.
            replaceScorecardsForNewJob(employee.get().id(), jobDomain.getGrade().getCode());
            createScorecardForEmployee(employee.get(), jobDomain.getGrade().getCode(), jobDomain);
            
            // Mettre à jour le manager dans les scorecards actives de l'employé
            updateScorecardManager(employee.get(), jobDomain);
            
            // Les subordonnes de ce poste ont desormais ce titulaire pour
            // evaluateur. Le reste de l'organigramme n'est pas modifie.
            refreshSubordinateManagers(jobDomain);

            recordJobHistory();
            return true;
        }
    }

    @Override
    public UUID updateJobScorecard(UpdateJobScorecard command) {
        try {
            command.checkValidity();

            // Check rights
            if (checkRHEmployee.employeeIsNotRH()) {
                throw new ApplicationException("Vous n'êtes pas autorisé à effectuer cette action");
            }

            // Find job
            Job job = jobRepositoryPort.findById(command.jobId()).orElse(null);

            if (job == null) {
                throw new ApplicationException("Ce poste n'existe pas");
            }

            boolean isExpert = job.getGrade().getCode().equals("CE");
            String title = isExpert ? "B- Objectifs opérationnels" : "D- Objectifs opérationnels";
            List<ScorecardTemplateImportVm> scorecardTemplateImportVms = getScorecardTemplate(command.file(), isExpert);

            FormSpecialSection formSpecialSection = getScorecardToSave(scorecardTemplateImportVms, title, isExpert);

            job.setJobTemplate(formSpecialSection);

            jobRepositoryPort.updateAndSave(job);

            return job.getId();
        } catch (Exception ex) {
            LOGGER.error("Erreur lors de la mise à jour de la fiche de notation", ex);
            throw new ApplicationException("Erreur lors de la mise à jour de la fiche de notation");
        }
    }

    private List<ScorecardTemplateImportVm> getScorecardTemplate(MultipartFile file, boolean isExpert) {
        String firstLetter = isExpert ? "B" : "D";
        List<ScorecardTemplateImportVm> scorecardTemplateImportVms = new ArrayList<>();

        try (Workbook workbook = new XSSFWorkbook(file.getInputStream())) {
            Sheet sheet = workbook.getSheet("Contrat Objectifs");

            if (sheet == null) {
                throw new ApplicationException("Feuille 'Contrat Objectifs' non trouvée dans le fichier Excel");
            }

            int count = 1;
            // `<=` : getLastRowNum() est l'index de la DERNIERE ligne ; avec `<`,
            // le dernier objectif du contrat n'etait jamais importe.
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null) {
                    continue;
                }

                String indicator = getCellValueAsString(row.getCell(0));
                Double weight = getCellValueAsDouble(row.getCell(1));
                String unit = getCellValueAsString(row.getCell(2));
                Double targetValue = getCellValueAsDouble(row.getCell(3));
                String formulas = getCellValueAsString(row.getCell(4));

                if (indicator == null || unit == null || targetValue == null || weight == null || formulas == null) {
                    continue;
                }

                if (indicator.isEmpty() || unit.isEmpty() || formulas.isEmpty()) {
                    continue;
                }

                ScorecardTemplateImportVm scorecardTemplateImportVm = new ScorecardTemplateImportVm(
                        "%s%s- %s".formatted(firstLetter, count, indicator),
                        weight,
                        unit,
                        targetValue,
                        getCellValueAsString(row.getCell(4)),
                        getUnitFromName(formulas)
                );
                scorecardTemplateImportVms.add(scorecardTemplateImportVm);
                count++;
            }
            return scorecardTemplateImportVms;
        } catch (IOException | ApplicationException e) {
            throw new ApplicationException("Erreur lors de la lecture du fichier");
        }
    }

    // Méthodes utilitaires pour lire les valeurs des cellules
    private String getCellValueAsString(Cell cell) {
        if (cell == null) {
            return null;
        }
        if (cell.getCellType() == CellType.STRING) {
            return cell.getStringCellValue();
        } else if (cell.getCellType() == CellType.NUMERIC) {
            return String.valueOf(cell.getNumericCellValue());
        }
        return null;
    }

    private Double getCellValueAsDouble(Cell cell) {
        if (cell == null || cell.getCellType() != CellType.NUMERIC) {
            return null;
        }
        return cell.getNumericCellValue();
    }

    private FormSpecialSection getScorecardToSave(List<ScorecardTemplateImportVm> scorecardList, String title, boolean isExpert) {
        List<FormSpecialLine> formSpecialLines = scorecardList.stream().map(scorecard -> new FormSpecialLine(scorecard.indicator(), scorecard.weight(), 0d, scorecard.target(), 0d, scorecard.unit(), scorecard.unitId())).toList();
        return new FormSpecialSection(title, 0d, "normal", formSpecialLines, isExpert ? 0.85d : 0.5d, false);
    }

    private UUID getUnitFromName(String name) {
        return noteDistributionRepositoryPort.findByCode(name).map(NoteDistribution::getId).orElse(null);
    }

    private List<Campaign> getNotStartedAndRunningCampaign() {
        List<String> codes = new ArrayList<>() {{
            add("0");
            add("1");
        }};
        return campaignRepositoryPort.findByStatusCodeIn(codes);
    }

    private static boolean isNotStarted(ScorecardDomain scorecard) {
        return scorecard.status() == null || "0".equals(scorecard.status().getCode());
    }

    private static boolean isClosed(ScorecardDomain scorecard) {
        return scorecard.status() != null && "2".equals(scorecard.status().getCode());
    }

    /**
     * La copie du poste gardee dans la fiche (intitule, code, direction, grade),
     * comme au lancement d'une campagne : sans elle, la liste des fiches
     * affiche « — » a la place du poste.
     */
    private static JobEmbedded jobSnapshot(Job job) {
        if (job == null) {
            return null;
        }
        var organization = job.getOrganizationId();
        return new JobEmbedded(
                job.getTitle(),
                job.getCode(),
                organization == null ? null : organization.getName(),
                job.getGrade() == null ? null : job.getGrade().getName(),
                organization == null || organization.getType() == null ? null : organization.getType().getName()
        );
    }

    /** La fiche suit le modele qu'appelle ce grade : expert pour CE, manager sinon. */
    private static boolean matchesGrade(ScorecardDomain scorecard, String gradeCode) {
        boolean expertGrade = "CE".equals(gradeCode);
        return expertGrade == (scorecard.scorecardForExpert() != null);
    }

    private void replaceScorecardsForNewJob(UUID employeeId, String gradeCode) {
        getNotStartedAndRunningCampaign().forEach(campaign ->
                scoreCardRepositoryPort.findByAssessed_IdAndCampaignId(employeeId, campaign.getId())
                        .ifPresent(scorecard -> {
                            if (isClosed(scorecard)) {
                                // Une fiche cloturee n'est plus jamais modifiee.
                                return;
                            }
                            if (isNotStarted(scorecard)) {
                                scoreCardRepositoryPort.delete(scorecard);
                            } else if (!matchesGrade(scorecard, gradeCode)) {
                                scoreCardRepositoryPort.archive(scorecard);
                            }
                        }));
    }

    private void createScorecardForEmployee(EmployeeDomain employee, String grade, Job job) {
        var campaigns = getNotStartedAndRunningCampaign();
        campaigns.forEach(campaign -> {
            
            // Check if scorecard already exists to avoid duplicates
            var existingScorecard = scoreCardRepositoryPort.findByAssessed_IdAndCampaignId(employee.id(), campaign.getId());
            if (existingScorecard.isPresent()) {
                LOGGER.info("Scorecard already exists for employee {} in campaign {}", employee.email(), campaign.getName());
                return;
            }

            if (grade.equals("CE")) {
                var scorecardForExpert = scorecardExpertTemplateRepositoryPort.findFirstByTypeAndActiveTrue(2);
                // Création de la fiche de l'employé
                if (scorecardForExpert.isPresent()) {
                    var startStatus = statusRepositoryPort.findByCode("0");
                    if (startStatus.isEmpty()) {
                        throw new ApplicationException("Ce statut n'existe pas");
                    }
                    EvaluationScorecardExpert evaluationScorecardExpert = new EvaluationScorecardExpert(campaign.getId(), 0d, startStatus.get().getName(), scorecardForExpert.get());
                    ScorecardDomain scorecard = ScorecardDomain.newBuilder()
                            .id(Generators.timeBasedEpochGenerator().generate())
                            .campaign(campaign)
                            .status(startStatus.get())
                            .assessed(employee)
                            .job(jobSnapshot(job))
                            .scorecardForManagerForm(null)
                            .scorecardForExpert(evaluationScorecardExpert)
                            .manager(null)
                            .build();
                    this.scoreCardRepositoryPort.save(scorecard);
                }
            } else {
                var scorecardTemplate = scorecardManagerTemplateRepositoryPort.findFirstByTypeAndActiveTrue(1);
                // Création de la fiche de l'employé
                if (scorecardTemplate.isPresent()) {
                    var startStatus = statusRepositoryPort.findByCode("0");
                    if (startStatus.isEmpty()) {
                        throw new ApplicationException("Ce statut n'existe pas");
                    }
                    EvaluationScorecardManager evaluationScorecardManager = new EvaluationScorecardManager(campaign.getId(), 0d, startStatus.get().getName(), scorecardTemplate.get());
                    ScorecardDomain scorecard = ScorecardDomain.newBuilder()
                            .id(Generators.timeBasedEpochGenerator().generate())
                            .campaign(campaign)
                            .status(startStatus.get())
                            .assessed(employee)
                            .job(jobSnapshot(job))
                            .scorecardForExpert(null)
                            .scorecardForManagerForm(evaluationScorecardManager)
                            .manager(null)
                            .build();
                    this.scoreCardRepositoryPort.save(scorecard);
                }
            }
        });
    }

    /**
     * Met à jour le manager des scorecards pour l'employé donné.
     * Le manager est déterminé en cherchant le chef de l'organisation parente.
     * 
     * @param employee L'employé dont les scorecards doivent être mises à jour
     * @param job Le poste de l'employé
     */
    private void updateScorecardManager(EmployeeDomain employee, Job job) {
        var campaigns = getNotStartedAndRunningCampaign();
        
        for (Campaign campaign : campaigns) {
            var scorecardOpt = scoreCardRepositoryPort.findByAssessed_IdAndCampaignId(employee.id(), campaign.getId());
            
            if (scorecardOpt.isPresent()) {
                ScorecardDomain scorecard = scorecardOpt.get();
                
                // L'evaluateur est le titulaire du poste superieur (postes
                // vacants sautes). Sans poste superieur pourvu, l'evaluateur
                // en place est conserve : l'ancienne regle « chef de
                // l'organisation parente » designait un collegue en cas
                // d'egalite de rang.
                Job managerJob = findOccupiedSuperior(job);
                
                // Une fiche deleguee garde l'evaluateur choisi par delegation.
                if (delegationRepositoryPort.findByEmployeeIdAndCampaignId(employee.id(), campaign.getId()).isPresent()) {
                    LOGGER.info("Fiche de {} deleguee : evaluateur inchange", employee.email());
                    continue;
                }

                // Protection : Ne mettre à jour que si le statut est "0" (Not Started)
                // Les évaluations commencées (1) ou terminées (2, 3) conservent leur manager
                if (scorecard.status() != null && "0".equals(scorecard.status().getCode())) {
                    if (managerJob != null && managerJob.getEmployeeId() != null) {
                        scorecard.setManager(managerJob.getEmployeeId());
                        scoreCardRepositoryPort.updateAndSave(scorecard);
                        LOGGER.info("Manager mis à jour pour le scorecard de {} : {}", 
                            employee.email(), managerJob.getEmployeeId().email());
                    }
                } else {
                    String statusCode = scorecard.status() != null ? scorecard.status().getCode() : "NULL";
                    LOGGER.info("Scorecard {} statut {}, modification manager ignorée", scorecard.id(), statusCode);
                }
            }
        }
    }

    /**
     * Poste superieur d'un poste : le choix de la RH s'il y en a un, verifie ;
     * sinon la proposition calculee. Une egalite entre plusieurs chefs
     * possibles est refusee : la RH doit choisir.
     */
    private UUID resolveParentId(UUID jobId, UUID chosenParentId, UUID gradeId, UUID organizationId) {
        if (chosenParentId != null) {
            superiorJobResolver.validate(jobId, chosenParentId, gradeId);
            return chosenParentId;
        }
        SuperiorJobResolver.Suggestion suggestion = superiorJobResolver.suggest(organizationId, gradeId, jobId);
        if (suggestion.ambiguous()) {
            throw new ApplicationException("Plusieurs postes peuvent etre le poste superieur de ce poste : "
                    + "veuillez choisir le poste superieur");
        }
        return suggestion.suggestedId();
    }

    /**
     * Les subordonnes d'un poste dont le titulaire change : leurs fiches non
     * commencees passent au nouveau titulaire, ou, si le poste est vacant, au
     * poste pourvu suivant. On traverse les postes subordonnes vacants, dont
     * les propres subordonnes etaient evalues par-dessus eux.
     */
    private void refreshSubordinateManagers(Job job) {
        refreshSubordinateManagers(job, 0);
    }

    private void refreshSubordinateManagers(Job job, int depth) {
        if (depth > 20) {
            return;
        }
        for (Job child : jobRepositoryPort.findByParentId(job.getId())) {
            if (child.getId().equals(job.getId())) {
                continue;
            }
            if (child.getEmployeeId() != null) {
                updateScorecardManager(child.getEmployeeId(), child);
            } else {
                refreshSubordinateManagers(child, depth + 1);
            }
        }
    }

    /** Premier poste superieur pourvu, en remontant l'organigramme des postes. */
    private Job findOccupiedSuperior(Job job) {
        UUID parentId = job.getParentId();
        int guard = 0;
        while (parentId != null && guard++ < 20) {
            Job parent = jobRepositoryPort.findById(parentId).orElse(null);
            if (parent == null) {
                return null;
            }
            if (parent.getEmployeeId() != null && !parent.getId().equals(job.getId())) {
                return parent;
            }
            parentId = parent.getParentId();
        }
        return null;
    }
}
