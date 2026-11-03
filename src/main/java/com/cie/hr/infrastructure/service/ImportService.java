package com.cie.hr.infrastructure.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.cie.hr.common.exception.ApplicationException;
import com.cie.hr.common.security.port.CustomAuthenticationManager;
import com.cie.hr.common.utils.CheckRHEmployee;
import com.cie.hr.common.utils.ScorecardManagerAssigner;
import com.cie.hr.common.utils.SuperiorJobResolver;
import com.cie.hr.infrastructure.entity.CampaignEntity;
import com.cie.hr.infrastructure.entity.NoteDistributionEntity;
import com.cie.hr.infrastructure.entity.UnitsEntity;
import com.cie.hr.infrastructure.entity.EmployeeEntity;
import com.cie.hr.infrastructure.entity.GradeEntity;
import com.cie.hr.infrastructure.entity.JobEntity;
import com.cie.hr.infrastructure.entity.OrganizationEntity;
import com.cie.hr.infrastructure.entity.OrganizationTypeEntity;
import com.cie.hr.infrastructure.entity.ProfileEntity;
import com.cie.hr.infrastructure.entity.ScorecardEntity;
import com.cie.hr.infrastructure.repository.CampaignJpaRepository;
import com.cie.hr.infrastructure.repository.DelegationJpaRepository;
import com.cie.hr.infrastructure.repository.EmployeeJpaRepository;
import com.cie.hr.infrastructure.repository.GradeJpaRepository;
import com.cie.hr.infrastructure.repository.JobJpaRepository;
import com.cie.hr.infrastructure.repository.NoteDistributionJpaRepository;
import com.cie.hr.infrastructure.repository.UnitsJpaRepository;
import com.cie.hr.infrastructure.repository.OrganizationJpaRepository;
import com.cie.hr.infrastructure.repository.OrganizationTypeJpaRepository;
import com.cie.hr.infrastructure.repository.ProfileJpaRepository;
import com.cie.hr.infrastructure.repository.ScorecardJpaRepository;
import com.cie.hr.infrastructure.service.viewmodel.ImportReportVm;
import com.cie.hr.infrastructure.service.viewmodel.ImportReportVm.Line;
import com.cie.hr.infrastructure.valueobject.FormSpecialLine;
import com.cie.hr.infrastructure.valueobject.FormSpecialSection;
import com.fasterxml.uuid.Generators;

/**
 * Import des organisations, des employes et des postes depuis un fichier Excel.
 *
 * <p>Chaque import se fait en deux temps : une ANALYSE, qui ne modifie rien et
 * renvoie le compte rendu (creations, modifications, erreurs, points a
 * verifier), puis l'IMPORT lui-meme, refuse tant que le fichier contient une
 * erreur. L'import est tout ou rien : une erreur en cours de route annule
 * l'ensemble.</p>
 *
 * <p>Chaque ligne est reconnue par son code (organisation, poste) ou son
 * matricule (employe) : reimporter un fichier corrige ou mis a jour ne cree
 * pas de doublon. L'ordre d'import est : organisations, employes, postes —
 * chaque fichier s'appuie sur le precedent.</p>
 */
@Service
public class ImportService {

    public static final String ORGANIZATIONS = "organizations";
    public static final String EMPLOYEES = "employees";
    public static final String JOBS = "jobs";
    /** Contrats d'objectifs de plusieurs postes, en un seul fichier. */
    public static final String OBJECTIVES = "objectives";

    private static final String DEFAULT_PROFILE = "USR";
    private static final String EXPERT_GRADE = "CE";
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final OrganizationJpaRepository organizationJpaRepository;
    private final OrganizationTypeJpaRepository organizationTypeJpaRepository;
    private final EmployeeJpaRepository employeeJpaRepository;
    private final ProfileJpaRepository profileJpaRepository;
    private final JobJpaRepository jobJpaRepository;
    private final GradeJpaRepository gradeJpaRepository;
    private final CampaignJpaRepository campaignJpaRepository;
    private final ScorecardJpaRepository scorecardJpaRepository;
    private final DelegationJpaRepository delegationJpaRepository;
    private final SuperiorJobResolver superiorJobResolver;
    private final ScorecardManagerAssigner scorecardManagerAssigner;
    private final UnitsJpaRepository unitsJpaRepository;
    private final NoteDistributionJpaRepository noteDistributionJpaRepository;
    private final CheckRHEmployee checkRHEmployee;
    private final CustomAuthenticationManager customAuthenticationManager;
    private final Logger LOGGER = LoggerFactory.getLogger(getClass());

    public ImportService(OrganizationJpaRepository organizationJpaRepository,
                         OrganizationTypeJpaRepository organizationTypeJpaRepository,
                         EmployeeJpaRepository employeeJpaRepository,
                         ProfileJpaRepository profileJpaRepository,
                         JobJpaRepository jobJpaRepository,
                         GradeJpaRepository gradeJpaRepository,
                         CampaignJpaRepository campaignJpaRepository,
                         ScorecardJpaRepository scorecardJpaRepository,
                         DelegationJpaRepository delegationJpaRepository,
                         SuperiorJobResolver superiorJobResolver,
                         ScorecardManagerAssigner scorecardManagerAssigner,
                         UnitsJpaRepository unitsJpaRepository,
                         NoteDistributionJpaRepository noteDistributionJpaRepository,
                         CheckRHEmployee checkRHEmployee,
                         CustomAuthenticationManager customAuthenticationManager) {
        this.organizationJpaRepository = organizationJpaRepository;
        this.organizationTypeJpaRepository = organizationTypeJpaRepository;
        this.employeeJpaRepository = employeeJpaRepository;
        this.profileJpaRepository = profileJpaRepository;
        this.jobJpaRepository = jobJpaRepository;
        this.gradeJpaRepository = gradeJpaRepository;
        this.campaignJpaRepository = campaignJpaRepository;
        this.scorecardJpaRepository = scorecardJpaRepository;
        this.delegationJpaRepository = delegationJpaRepository;
        this.superiorJobResolver = superiorJobResolver;
        this.scorecardManagerAssigner = scorecardManagerAssigner;
        this.unitsJpaRepository = unitsJpaRepository;
        this.noteDistributionJpaRepository = noteDistributionJpaRepository;
        this.checkRHEmployee = checkRHEmployee;
        this.customAuthenticationManager = customAuthenticationManager;
    }

    // =====================================================================
    // Point d'entree
    // =====================================================================

    /**
     * Analyse ({@code apply = false}) ou importe ({@code apply = true}) un fichier.
     *
     * @param deactivateMissing employes seulement : desactiver les agents
     *                          actifs absents du fichier
     */
    @Transactional
    public ImportReportVm run(String type, MultipartFile file, boolean apply, boolean deactivateMissing) {
        if (checkRHEmployee.employeeIsNotRH()) {
            throw new ApplicationException("Vous n'êtes pas autorisé à effectuer cette action");
        }
        if (file == null || file.isEmpty()) {
            throw new ApplicationException("Veuillez choisir un fichier Excel (.xlsx)");
        }

        List<Map<String, String>> rows = readRows(file);
        return switch (type) {
            case ORGANIZATIONS -> importOrganizations(rows, apply);
            case EMPLOYEES -> importEmployees(rows, apply, deactivateMissing);
            case JOBS -> importJobs(rows, apply);
            case OBJECTIVES -> importObjectives(rows, apply);
            default -> throw new ApplicationException("Type d'import inconnu : " + type);
        };
    }

    // =====================================================================
    // Organisations
    // =====================================================================

    private ImportReportVm importOrganizations(List<Map<String, String>> rows, boolean apply) {
        Report report = new Report(ORGANIZATIONS, rows.size());

        Map<String, OrganizationTypeEntity> types = new HashMap<>();
        for (OrganizationTypeEntity type : organizationTypeJpaRepository.findAll()) {
            types.put(normalize(type.getName()), type);
            types.put(normalize(type.getCode()), type);
        }
        Map<String, OrganizationEntity> existing = new HashMap<>();
        for (OrganizationEntity organization : organizationJpaRepository.findAll()) {
            if (organization.getCode() != null) {
                existing.put(key(organization.getCode()), organization);
            }
        }

        record OrgRow(int row, String code, String name, OrganizationTypeEntity type, String parentKey,
                      String costCenter, String shortCode) {
        }
        Map<String, OrgRow> inFile = new LinkedHashMap<>();

        for (Map<String, String> row : rows) {
            int line = Integer.parseInt(row.get("#"));
            String code = row.get("code");
            String name = row.get("nom");
            String typeLabel = row.get("type");
            String parentCode = row.get("codeorganisationparente");

            if (code.isEmpty() || name.isEmpty() || typeLabel.isEmpty()) {
                report.error(line, "Code, nom et type sont obligatoires");
                continue;
            }
            OrganizationTypeEntity type = types.get(normalize(typeLabel));
            if (type == null) {
                report.error(line, "Type « " + typeLabel + " » inconnu (voir l'onglet Aide)");
                continue;
            }
            if (inFile.containsKey(key(code))) {
                report.error(line, "Le code « " + code + " » apparaît plusieurs fois dans le fichier");
                continue;
            }
            String parentKey = parentCode.isEmpty() ? null : key(parentCode);
            if (key(code).equals(parentKey)) {
                report.error(line, "Une organisation ne peut pas être sa propre organisation parente");
                continue;
            }
            inFile.put(key(code), new OrgRow(line, code, name, type, parentKey,
                    emptyToNull(row.get("centredecout")), emptyToNull(row.get("codecourt"))));
        }

        // Parents : dans le fichier ou deja en base.
        for (OrgRow row : inFile.values()) {
            if (row.parentKey() != null && !inFile.containsKey(row.parentKey())
                    && !isLive(existing.get(row.parentKey()))) {
                report.error(row.row(), "Organisation parente introuvable : « " + row.parentKey() + " »");
            }
        }

        // Boucles : A parente de B et B parente de A.
        Map<String, String> parentOf = new HashMap<>();
        existing.forEach((code, organization) -> {
            if (isLive(organization) && organization.getParent() != null && organization.getParent().getCode() != null) {
                parentOf.put(code, key(organization.getParent().getCode()));
            }
        });
        inFile.forEach((code, row) -> {
            if (row.parentKey() == null) {
                parentOf.remove(code);
            } else {
                parentOf.put(code, row.parentKey());
            }
        });
        for (OrgRow row : inFile.values()) {
            if (createsLoop(key(row.code()), parentOf)) {
                report.error(row.row(), "Le rattachement de « " + row.code() + " » crée une boucle dans l'organigramme");
            }
        }

        // Ce qui change.
        for (OrgRow row : inFile.values()) {
            OrganizationEntity current = existing.get(key(row.code()));
            if (current == null) {
                report.created("Nouvelle organisation : " + row.name() + " (" + row.code() + ")");
            } else {
                String currentParent = current.getParent() == null ? null : key(current.getParent().getCode());
                boolean same = !current.isDeleted()
                        && Objects.equals(current.getName(), row.name())
                        && current.getType() != null && current.getType().getId().equals(row.type().getId())
                        && Objects.equals(currentParent, row.parentKey())
                        && Objects.equals(current.getCostCenter(), row.costCenter())
                        && Objects.equals(current.getShortCode(), row.shortCode());
                if (same) {
                    report.unchanged();
                } else {
                    report.updated((current.isDeleted() ? "Organisation restaurée : " : "Organisation modifiée : ")
                            + row.name() + " (" + row.code() + ")");
                }
            }
        }
        long absent = existing.entrySet().stream()
                .filter(entry -> isLive(entry.getValue()) && !inFile.containsKey(entry.getKey()))
                .count();
        if (absent > 0) {
            report.warning(0, absent + " organisation(s) existante(s) absente(s) du fichier : elles ne sont pas modifiées");
        }

        if (!apply || report.hasErrors()) {
            return report.build(false);
        }

        // Enregistrement : d'abord les organisations, puis leurs rattachements.
        Map<String, OrganizationEntity> saved = new HashMap<>(existing);
        for (OrgRow row : inFile.values()) {
            OrganizationEntity organization = existing.get(key(row.code()));
            if (organization == null) {
                organization = OrganizationEntity.builder().code(row.code()).build();
                organization.setId(Generators.timeBasedEpochGenerator().generate());
            }
            organization.setDeleted(false);
            organization.setName(row.name());
            organization.setType(row.type());
            organization.setCostCenter(row.costCenter());
            organization.setShortCode(row.shortCode());
            saved.put(key(row.code()), organizationJpaRepository.save(organization));
        }
        for (OrgRow row : inFile.values()) {
            OrganizationEntity organization = saved.get(key(row.code()));
            organization.setParent(row.parentKey() == null ? null : saved.get(row.parentKey()));
            organizationJpaRepository.save(organization);
        }
        organizationJpaRepository.flush();
        LOGGER.info("Import des organisations : {} créées, {} modifiées", report.created, report.updated);
        return report.build(true);
    }

    // =====================================================================
    // Employes
    // =====================================================================

    private ImportReportVm importEmployees(List<Map<String, String>> rows, boolean apply, boolean deactivateMissing) {
        Report report = new Report(EMPLOYEES, rows.size());

        Map<String, ProfileEntity> profiles = new HashMap<>();
        for (ProfileEntity profile : profileJpaRepository.findAll()) {
            profiles.put(normalize(profile.getCode()), profile);
            profiles.put(normalize(profile.getName()), profile);
        }
        Map<String, EmployeeEntity> byNumber = new HashMap<>();
        Map<String, EmployeeEntity> byEmail = new HashMap<>();
        for (EmployeeEntity employee : employeeJpaRepository.findAll()) {
            if (employee.getEmployeeNumber() != null) {
                byNumber.put(key(employee.getEmployeeNumber()), employee);
            }
            if (!employee.isDeleted() && employee.getEmail() != null) {
                byEmail.put(employee.getEmail().trim().toLowerCase(Locale.ROOT), employee);
            }
        }

        record EmpRow(int row, String number, String lastname, String firstname, String email, ProfileEntity profile) {
        }
        Map<String, EmpRow> inFile = new LinkedHashMap<>();
        Set<String> emailsInFile = new HashSet<>();

        for (Map<String, String> row : rows) {
            int line = Integer.parseInt(row.get("#"));
            String number = row.get("matricule");
            String lastname = row.get("nom");
            String firstname = row.get("prenoms");
            String email = row.get("email").toLowerCase(Locale.ROOT);
            String profileLabel = row.get("profil");

            if (number.isEmpty() || lastname.isEmpty() || firstname.isEmpty() || email.isEmpty()) {
                report.error(line, "Matricule, nom, prénoms et e-mail sont obligatoires");
                continue;
            }
            if (!EMAIL.matcher(email).matches()) {
                report.error(line, "Adresse e-mail invalide : « " + email + " »");
                continue;
            }
            ProfileEntity profile = profiles.get(normalize(profileLabel.isEmpty() ? DEFAULT_PROFILE : profileLabel));
            if (profile == null) {
                report.error(line, "Profil « " + profileLabel + " » inconnu (USR, RH ou RHU)");
                continue;
            }
            if (inFile.containsKey(key(number))) {
                report.error(line, "Le matricule « " + number + " » apparaît plusieurs fois dans le fichier");
                continue;
            }
            if (!emailsInFile.add(email)) {
                report.error(line, "L'adresse « " + email + " » apparaît plusieurs fois dans le fichier");
                continue;
            }
            EmployeeEntity owner = byEmail.get(email);
            if (owner != null && !key(number).equals(key(owner.getEmployeeNumber()))) {
                report.error(line, "L'adresse « " + email + " » appartient déjà à " + fullName(owner)
                        + " (matricule " + owner.getEmployeeNumber() + ")");
                continue;
            }
            if (number.length() != 7) {
                report.warning(line, "Le matricule « " + number + " » ne fait pas 7 caractères");
            }
            inFile.put(key(number), new EmpRow(line, number, lastname, firstname, email, profile));
        }

        for (EmpRow row : inFile.values()) {
            EmployeeEntity current = byNumber.get(key(row.number()));
            String label = row.lastname() + " " + row.firstname() + " (" + row.number() + ")";
            if (current == null) {
                report.created("Nouvel agent : " + label);
            } else {
                boolean same = !current.isDeleted()
                        && !Boolean.FALSE.equals(current.getActive())
                        && Objects.equals(current.getLastname(), row.lastname())
                        && Objects.equals(current.getFirstname(), row.firstname())
                        && current.getEmail() != null && current.getEmail().equalsIgnoreCase(row.email())
                        && current.getProfile() != null && current.getProfile().getId().equals(row.profile().getId());
                if (same) {
                    report.unchanged();
                } else if (current.isDeleted() || Boolean.FALSE.equals(current.getActive())) {
                    report.updated("Agent réactivé : " + label);
                } else {
                    report.updated("Agent modifié : " + label);
                }
            }
        }

        // Agents absents du fichier : desactives et signales.
        String currentUser = customAuthenticationManager.getCurrentUser();
        List<EmployeeEntity> toDeactivate = new ArrayList<>();
        if (deactivateMissing) {
            for (EmployeeEntity employee : byNumber.values()) {
                boolean live = !employee.isDeleted() && !Boolean.FALSE.equals(employee.getActive());
                boolean self = currentUser != null && currentUser.equalsIgnoreCase(employee.getEmail());
                if (live && !self && !inFile.containsKey(key(employee.getEmployeeNumber()))) {
                    toDeactivate.add(employee);
                    report.deactivated("Agent désactivé (absent du fichier) : " + fullName(employee)
                            + " (" + employee.getEmployeeNumber() + ")");
                    jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(employee.getId())
                            .ifPresent(job -> report.warning(0, fullName(employee) + " est désactivé mais occupe encore le poste « "
                                    + job.getTitle() + " » : retirez-le du fichier des postes"));
                }
            }
        }

        if (!apply || report.hasErrors()) {
            return report.build(false);
        }

        for (EmpRow row : inFile.values()) {
            EmployeeEntity employee = byNumber.get(key(row.number()));
            if (employee == null) {
                // Meme etat initial qu'un compte cree par l'application : les
                // identifiants partent par la tache automatique (toutes les
                // 10 minutes), une seule fois.
                employee = EmployeeEntity.builder()
                        .employeeNumber(row.number())
                        .isNotLocked(true)
                        .isFirstConnect(true)
                        .sendAccountIdEmail(false)
                        .build();
                employee.setId(Generators.timeBasedEpochGenerator().generate());
            }
            employee.setDeleted(false);
            employee.setActive(true);
            employee.setLastname(row.lastname());
            employee.setFirstname(row.firstname());
            employee.setEmail(row.email());
            employee.setProfile(row.profile());
            employeeJpaRepository.save(employee);
        }
        for (EmployeeEntity employee : toDeactivate) {
            employee.setActive(false);
            employeeJpaRepository.save(employee);
        }
        employeeJpaRepository.flush();
        LOGGER.info("Import des employés : {} créés, {} modifiés, {} désactivés",
                report.created, report.updated, report.deactivated);
        return report.build(true);
    }

    // =====================================================================
    // Postes
    // =====================================================================

    private ImportReportVm importJobs(List<Map<String, String>> rows, boolean apply) {
        Report report = new Report(JOBS, rows.size());

        Map<String, GradeEntity> grades = new HashMap<>();
        for (GradeEntity grade : gradeJpaRepository.findAll()) {
            grades.put(normalize(grade.getCode()), grade);
            grades.put(normalize(grade.getName()), grade);
        }
        Map<String, OrganizationEntity> organizations = new HashMap<>();
        for (OrganizationEntity organization : organizationJpaRepository.findAll()) {
            if (isLive(organization) && organization.getCode() != null) {
                organizations.put(key(organization.getCode()), organization);
            }
        }
        Map<String, EmployeeEntity> employees = new HashMap<>();
        for (EmployeeEntity employee : employeeJpaRepository.findAll()) {
            if (!employee.isDeleted() && employee.getEmployeeNumber() != null) {
                employees.put(key(employee.getEmployeeNumber()), employee);
            }
        }
        Map<String, JobEntity> existing = new HashMap<>();
        for (JobEntity job : jobJpaRepository.findAll()) {
            if (job.getCode() != null) {
                existing.put(key(job.getCode()), job);
            }
        }

        record JobRow(int row, String code, String title, GradeEntity grade, OrganizationEntity organization,
                      String parentKey, EmployeeEntity holder) {
        }
        Map<String, JobRow> inFile = new LinkedHashMap<>();
        Map<String, String> holderSeen = new HashMap<>();

        for (Map<String, String> row : rows) {
            int line = Integer.parseInt(row.get("#"));
            String code = row.get("code");
            String title = row.get("intitule");
            String gradeLabel = row.get("grade");
            String organizationCode = row.get("codeorganisation");
            String parentCode = row.get("codepostesuperieur");
            String holderNumber = row.get("matriculetitulaire");

            if (code.isEmpty() || title.isEmpty() || gradeLabel.isEmpty() || organizationCode.isEmpty()) {
                report.error(line, "Code, intitulé, grade et code organisation sont obligatoires");
                continue;
            }
            GradeEntity grade = grades.get(normalize(gradeLabel));
            if (grade == null) {
                report.error(line, "Grade « " + gradeLabel + " » inconnu (voir l'onglet Aide)");
                continue;
            }
            OrganizationEntity organization = organizations.get(key(organizationCode));
            if (organization == null) {
                report.error(line, "Organisation introuvable : « " + organizationCode
                        + " » (importez d'abord les organisations)");
                continue;
            }
            if (inFile.containsKey(key(code))) {
                report.error(line, "Le code « " + code + " » apparaît plusieurs fois dans le fichier");
                continue;
            }
            EmployeeEntity holder = null;
            if (!holderNumber.isEmpty()) {
                holder = employees.get(key(holderNumber));
                if (holder == null) {
                    report.error(line, "Aucun agent avec le matricule « " + holderNumber
                            + " » (importez d'abord les employés)");
                    continue;
                }
                String other = holderSeen.put(key(holderNumber), code);
                if (other != null) {
                    report.error(line, "L'agent " + holderNumber + " est titulaire de deux postes : « "
                            + other + " » et « " + code + " »");
                    continue;
                }
                if (Boolean.FALSE.equals(holder.getActive())) {
                    report.warning(line, fullName(holder) + " est désactivé mais nommé sur ce poste");
                }
            }
            String parentKey = parentCode.isEmpty() ? null : key(parentCode);
            if (key(code).equals(parentKey)) {
                report.error(line, "Un poste ne peut pas être son propre poste supérieur");
                continue;
            }
            inFile.put(key(code), new JobRow(line, code, title, grade, organization, parentKey, holder));
        }

        // Postes superieurs indiques : existants, et plus grades.
        for (JobRow row : inFile.values()) {
            if (row.parentKey() == null) {
                continue;
            }
            Integer parentRank;
            String parentGrade;
            if (inFile.containsKey(row.parentKey())) {
                parentRank = inFile.get(row.parentKey()).grade().getRank();
                parentGrade = inFile.get(row.parentKey()).grade().getCode();
            } else if (isLive(existing.get(row.parentKey()))) {
                JobEntity parent = existing.get(row.parentKey());
                parentRank = parent.getGrade() == null ? null : parent.getGrade().getRank();
                parentGrade = parent.getGrade() == null ? null : parent.getGrade().getCode();
            } else {
                report.error(row.row(), "Poste supérieur introuvable : « " + row.parentKey() + " »");
                continue;
            }
            if (parentRank == null || row.grade().getRank() == null || parentRank >= row.grade().getRank()) {
                report.error(row.row(), "Le poste supérieur « " + row.parentKey()
                        + " » doit avoir un grade plus élevé que ce poste");
            } else if (EXPERT_GRADE.equals(parentGrade)) {
                report.warning(row.row(), "Le poste supérieur est un poste de Conseiller & Expert");
            }
        }

        // Boucles dans les postes superieurs indiques.
        Map<String, String> parentOf = new HashMap<>();
        existing.forEach((code, job) -> {
            if (isLive(job) && job.getParent() != null && job.getParent().getCode() != null) {
                parentOf.put(code, key(job.getParent().getCode()));
            }
        });
        inFile.forEach((code, row) -> {
            if (row.parentKey() != null) {
                parentOf.put(code, row.parentKey());
            }
        });
        for (JobRow row : inFile.values()) {
            if (createsLoop(key(row.code()), parentOf)) {
                report.error(row.row(), "Le poste supérieur de « " + row.code() + " » crée une boucle");
            }
        }

        // Ce qui change.
        int withoutSuperior = 0;
        for (JobRow row : inFile.values()) {
            JobEntity current = existing.get(key(row.code()));
            String label = row.title() + " (" + row.code() + ")";
            if (current == null) {
                report.created("Nouveau poste : " + label
                        + (row.holder() == null ? " — vacant" : " — " + fullName(row.holder())));
                if (row.parentKey() == null) {
                    withoutSuperior++;
                }
                continue;
            }
            String currentParent = current.getParent() == null ? null : key(current.getParent().getCode());
            UUID currentHolder = current.getEmployee() == null ? null : current.getEmployee().getId();
            UUID wantedHolder = row.holder() == null ? null : row.holder().getId();
            boolean same = !current.isDeleted()
                    && Objects.equals(current.getTitle(), row.title())
                    && current.getGrade() != null && current.getGrade().getId().equals(row.grade().getId())
                    && current.getOrganization() != null && current.getOrganization().getId().equals(row.organization().getId())
                    && (row.parentKey() == null || Objects.equals(currentParent, row.parentKey()))
                    && Objects.equals(currentHolder, wantedHolder);
            if (same) {
                report.unchanged();
            } else {
                report.updated("Poste modifié : " + label);
            }
            if (currentHolder != null && !Objects.equals(currentHolder, wantedHolder)) {
                report.detail("Poste « " + row.title() + " » : " + fullName(current.getEmployee())
                        + (wantedHolder == null ? " quitte le poste, qui devient vacant" : " est remplacé par " + fullName(row.holder())));
            }
            if (row.parentKey() == null && current.getParent() == null) {
                withoutSuperior++;
            }
        }
        // Un titulaire nomme ailleurs libere son ancien poste.
        for (JobRow row : inFile.values()) {
            if (row.holder() == null) {
                continue;
            }
            jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(row.holder().getId())
                    .filter(job -> !key(job.getCode()).equals(key(row.code())) && !inFile.containsKey(key(job.getCode())))
                    .ifPresent(job -> report.detail(fullName(row.holder()) + " quitte le poste « " + job.getTitle()
                            + " », qui devient vacant"));
        }
        if (withoutSuperior > 0) {
            report.warning(0, withoutSuperior + " poste(s) sans poste supérieur indiqué : il sera calculé "
                    + "automatiquement (grade juste au-dessus, dans l'organisation puis au-dessus)");
        }

        if (!apply || report.hasErrors()) {
            return report.build(false);
        }

        // 1. Postes : creation ou mise a jour, sans titulaire ni superieur.
        Map<String, JobEntity> saved = new HashMap<>(existing);
        Set<UUID> leaving = new HashSet<>();
        for (JobRow row : inFile.values()) {
            JobEntity job = existing.get(key(row.code()));
            if (job == null) {
                job = JobEntity.builder().code(row.code()).build();
                job.setId(Generators.timeBasedEpochGenerator().generate());
            } else if (job.getEmployee() != null) {
                leaving.add(job.getEmployee().getId());
            }
            job.setDeleted(false);
            job.setTitle(row.title());
            job.setGrade(row.grade());
            job.setOrganization(row.organization());
            job.setEmployee(null);
            saved.put(key(row.code()), jobJpaRepository.save(job));
        }
        // Les titulaires nommes ailleurs liberent leur ancien poste. La base
        // interdit qu'un agent occupe deux postes, meme un instant.
        for (JobRow row : inFile.values()) {
            if (row.holder() != null) {
                jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(row.holder().getId())
                        .filter(job -> !inFile.containsKey(key(job.getCode())))
                        .ifPresent(job -> {
                            job.setEmployee(null);
                            jobJpaRepository.save(job);
                        });
            }
        }
        jobJpaRepository.flush();

        // 2. Titulaires et postes superieurs indiques.
        Set<UUID> holders = new HashSet<>();
        for (JobRow row : inFile.values()) {
            JobEntity job = saved.get(key(row.code()));
            job.setEmployee(row.holder());
            if (row.holder() != null) {
                holders.add(row.holder().getId());
            }
            if (row.parentKey() != null) {
                job.setParent(saved.get(row.parentKey()));
            }
            jobJpaRepository.save(job);
        }
        jobJpaRepository.flush();

        // 3. Postes superieurs non indiques : la regle du N+1. Un lien deja
        //    enregistre n'est pas recalcule.
        for (JobRow row : inFile.values()) {
            JobEntity job = saved.get(key(row.code()));
            if (row.parentKey() != null || job.getParent() != null) {
                continue;
            }
            SuperiorJobResolver.Suggestion suggestion = superiorJobResolver.suggest(
                    row.organization().getId(), row.grade().getId(), job.getId());
            if (suggestion.suggestedId() != null) {
                JobEntity superior = jobJpaRepository.findById(suggestion.suggestedId()).orElse(null);
                job.setParent(superior);
                jobJpaRepository.save(job);
                if (superior != null && suggestion.needsReview()) {
                    report.warning(row.row(), "Poste supérieur de « " + row.code() + " » à vérifier : « "
                            + superior.getTitle() + " »" + (suggestion.peer()
                            ? " (aucun supérieur trouvé, poste du même niveau)"
                            : " (plusieurs chefs possibles au même grade)"));
                }
            } else if (row.grade().getRank() != null && row.grade().getRank() > 0) {
                report.warning(row.row(), "Aucun poste supérieur trouvé pour « " + row.code()
                        + " » : indiquez-le dans le fichier ou dans le formulaire du poste");
            }
        }
        jobJpaRepository.flush();

        // 4. Fiches des campagnes en cours ou a venir.
        refreshScorecards(report, leaving, holders);

        LOGGER.info("Import des postes : {} créés, {} modifiés", report.created, report.updated);
        return report.build(true);
    }

    /**
     * Fiches non commencees : retirees aux agents qui n'ont plus de poste, et
     * rattachees a l'evaluateur que designe l'organigramme. Les fiches
     * commencees et les fiches deleguees ne sont pas touchees. Les fiches
     * manquantes sont creees ensuite par la tache de rattrapage.
     */
    private void refreshScorecards(Report report, Set<UUID> leaving, Set<UUID> holders) {
        List<CampaignEntity> campaigns = campaignJpaRepository.findByStatusCodeIn(List.of("0", "1")).stream()
                .filter(campaign -> !campaign.isDeleted())
                .toList();
        if (campaigns.isEmpty()) {
            return;
        }

        Set<UUID> withoutJob = new HashSet<>(leaving);
        withoutJob.removeAll(holders);
        for (UUID employeeId : withoutJob) {
            if (jobJpaRepository.findFirstByEmployeeIdAndDeletedFalseOrderByCreatedDesc(employeeId).isPresent()) {
                continue;
            }
            for (CampaignEntity campaign : campaigns) {
                scorecardJpaRepository.findByDeletedFalseAndAssessedIdAndCampaignId(employeeId, campaign.getId())
                        .ifPresent(scorecard -> {
                            if (isNotStarted(scorecard)) {
                                scorecard.setDeleted(true);
                                scorecardJpaRepository.save(scorecard);
                            } else {
                                report.warning(0, "La fiche de " + fullName(scorecard.getAssessed())
                                        + " (campagne « " + campaign.getName() + " ») est commencée : elle est conservée");
                            }
                        });
            }
        }

        int reassigned = 0;
        for (JobEntity job : jobJpaRepository.findAllByDeletedFalseAndEmployeeIdIsNotNull()) {
            for (CampaignEntity campaign : campaigns) {
                Optional<ScorecardEntity> found = scorecardJpaRepository
                        .findByDeletedFalseAndAssessedIdAndCampaignId(job.getEmployee().getId(), campaign.getId());
                if (found.isEmpty() || !isNotStarted(found.get())) {
                    continue;
                }
                if (delegationJpaRepository.findByEmployeeIdAndCampaignIdAndDeletedFalse(
                        job.getEmployee().getId(), campaign.getId()).isPresent()) {
                    continue;
                }
                EmployeeEntity manager = scorecardManagerAssigner.findManagerFor(job);
                ScorecardEntity scorecard = found.get();
                UUID currentManager = scorecard.getManager() == null ? null : scorecard.getManager().getId();
                if (manager != null && !manager.getId().equals(currentManager)) {
                    scorecard.setManager(manager);
                    scorecardJpaRepository.save(scorecard);
                    reassigned++;
                }
            }
        }
        if (reassigned > 0) {
            report.detail(reassigned + " fiche(s) non commencée(s) ont changé d'évaluateur");
        }
    }

    private static boolean isNotStarted(ScorecardEntity scorecard) {
        return scorecard.getStatus() != null && "0".equals(scorecard.getStatus().getCode());
    }

    // =====================================================================
    // Contrats d'objectifs
    // =====================================================================

    /**
     * Contrats d'objectifs de plusieurs postes : une ligne par objectif,
     * rattachee a son poste par le code du poste. Le contrat d'un poste
     * present dans le fichier est REMPLACE par ses lignes ; les postes absents
     * ne sont pas modifies. Les objectifs vont en section D (managers) ou B
     * (Conseillers & Experts), comme par l'import poste par poste.
     */
    private ImportReportVm importObjectives(List<Map<String, String>> rows, boolean apply) {
        Report report = new Report(OBJECTIVES, rows.size());

        Map<String, JobEntity> jobs = new HashMap<>();
        for (JobEntity job : jobJpaRepository.findByDeletedFalseOrderByCreatedDesc()) {
            if (job.getCode() != null) {
                jobs.put(key(job.getCode()), job);
            }
        }
        Map<String, String> units = new HashMap<>();
        for (UnitsEntity unit : unitsJpaRepository.findAll()) {
            if (unit.getName() != null) {
                units.put(normalize(unit.getName()), unit.getName());
            }
        }
        Map<String, NoteDistributionEntity> formulas = new HashMap<>();
        for (NoteDistributionEntity formula : noteDistributionJpaRepository.findAll()) {
            if (formula.getCode() != null) {
                formulas.put(normalize(formula.getCode()), formula);
            }
        }

        record ObjectiveRow(String indicator, double coefficient, String unit, double objective, UUID formulaId) {
        }
        Map<String, List<ObjectiveRow>> byJob = new LinkedHashMap<>();

        for (Map<String, String> row : rows) {
            int line = Integer.parseInt(row.get("#"));
            String jobCode = row.get("codeposte");
            String indicator = row.get("indicateur");
            String unitLabel = row.get("unite");
            String formulaCode = row.get("formuledecalcul");

            if (jobCode.isEmpty() || indicator.isEmpty() || unitLabel.isEmpty() || formulaCode.isEmpty()
                    || row.get("coefficientdeponderation").isEmpty() || row.get("objectif").isEmpty()) {
                report.error(line, "Code poste, indicateur, coefficient, unité, objectif et formule sont obligatoires");
                continue;
            }
            JobEntity job = jobs.get(key(jobCode));
            if (job == null) {
                report.error(line, "Poste introuvable : « " + jobCode + " » (importez d'abord les postes)");
                continue;
            }
            Double coefficient = parseNumber(row.get("coefficientdeponderation"));
            if (coefficient == null || coefficient <= 0) {
                report.error(line, "Coefficient invalide : « " + row.get("coefficientdeponderation") + " » (nombre positif attendu)");
                continue;
            }
            Double objective = parseNumber(row.get("objectif"));
            if (objective == null) {
                report.error(line, "Objectif invalide : « " + row.get("objectif") + " » (nombre attendu)");
                continue;
            }
            String unit = units.get(normalize(unitLabel));
            if (unit == null) {
                report.error(line, "Unité « " + unitLabel + " » inconnue (voir l'onglet Unités)");
                continue;
            }
            NoteDistributionEntity formula = formulas.get(normalize(formulaCode));
            if (formula == null) {
                report.error(line, "Formule « " + formulaCode + " » inconnue (voir l'onglet Formules de calcul)");
                continue;
            }
            byJob.computeIfAbsent(key(jobCode), k -> new ArrayList<>())
                    .add(new ObjectiveRow(indicator, coefficient, unit, objective, formula.getId()));
        }

        for (Map.Entry<String, List<ObjectiveRow>> entry : byJob.entrySet()) {
            JobEntity job = jobs.get(entry.getKey());
            String label = job.getTitle() + " (" + job.getCode() + ") : " + entry.getValue().size() + " objectif(s)";
            if (job.getJobTemplate() == null || job.getJobTemplate().lines() == null
                    || job.getJobTemplate().lines().isEmpty()) {
                report.created("Contrat ajouté — " + label);
            } else {
                report.updated("Contrat remplacé — " + label);
            }
        }
        long withoutContract = jobs.values().stream()
                .filter(job -> !byJob.containsKey(key(job.getCode())))
                .filter(job -> job.getJobTemplate() == null || job.getJobTemplate().lines() == null
                        || job.getJobTemplate().lines().isEmpty())
                .count();
        if (withoutContract > 0) {
            report.warning(0, withoutContract + " poste(s) n'ont toujours pas de contrat d'objectifs : "
                    + "leur section « Objectifs opérationnels » restera vide");
        }

        if (!apply || report.hasErrors()) {
            return report.build(false);
        }

        for (Map.Entry<String, List<ObjectiveRow>> entry : byJob.entrySet()) {
            JobEntity job = jobs.get(entry.getKey());
            boolean expert = job.getGrade() != null && EXPERT_GRADE.equals(job.getGrade().getCode());
            String letter = expert ? "B" : "D";
            List<FormSpecialLine> lines = new ArrayList<>();
            int index = 1;
            for (ObjectiveRow objective : entry.getValue()) {
                lines.add(new FormSpecialLine("%s%d- %s".formatted(letter, index++, objective.indicator()),
                        objective.coefficient(), 0d, objective.objective(), 0d, objective.unit(), objective.formulaId()));
            }
            job.setJobTemplate(new FormSpecialSection(letter + "- Objectifs opérationnels", 0d, "normal",
                    lines, expert ? 0.85d : 0.5d, false));
            jobJpaRepository.save(job);
        }
        jobJpaRepository.flush();
        LOGGER.info("Import des contrats d'objectifs : {} ajoutés, {} remplacés", report.created, report.updated);
        return report.build(true);
    }

    /** Nombre saisi a la francaise ou non : « 0,5 », « 1 250 », « 95 % ». */
    private static Double parseNumber(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.replace("%", "").replace("\u00a0", "").replace("\u202f", "")
                .replace(" ", "").replace(",", ".").trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        try {
            return Double.parseDouble(cleaned);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // =====================================================================
    // Modeles a remplir
    // =====================================================================

    /** Modele Excel d'un import : onglet « Données » a remplir, onglet « Aide ». */
    public byte[] template(String type) {
        List<String[]> columns = switch (type) {
            case ORGANIZATIONS -> List.of(
                    new String[]{"Code *", "Code unique de l'organisation. Sert à la reconnaître lors d'un nouvel import."},
                    new String[]{"Nom *", "Nom complet de l'organisation."},
                    new String[]{"Type *", "Pôle, Direction centrale, Direction, Direction Adjointe, Sous Direction, Direction Régionale."},
                    new String[]{"Code organisation parente", "Code de l'organisation à laquelle elle est rattachée. Vide pour la Direction Générale seulement."},
                    new String[]{"Centre de coût", "Facultatif."},
                    new String[]{"Code court", "Facultatif (sigle)."});
            case EMPLOYEES -> List.of(
                    new String[]{"Matricule *", "Matricule de l'agent (7 caractères). Sert à le reconnaître lors d'un nouvel import."},
                    new String[]{"Nom *", "Nom de famille."},
                    new String[]{"Prénoms *", "Prénoms."},
                    new String[]{"E-mail *", "Adresse unique : elle sert d'identifiant de connexion et reçoit les identifiants."},
                    new String[]{"Profil", "USR (agent), RH ou RHU (RH et agent). Vide = USR."});
            case JOBS -> List.of(
                    new String[]{"Code *", "Code unique du poste. Sert à le reconnaître lors d'un nouvel import."},
                    new String[]{"Intitulé *", "Intitulé du poste."},
                    new String[]{"Grade *", "DG, DGA, DC, D, DA, SD, DR, AS ou CE."},
                    new String[]{"Code organisation *", "Code de l'organisation du poste. Le poste du chef d'une organisation se range DANS cette organisation."},
                    new String[]{"Code poste supérieur", "Code du poste N+1, dont le titulaire évalue ce poste. Vide : calculé automatiquement (grade juste au-dessus)."},
                    new String[]{"Matricule titulaire", "Matricule de l'agent qui occupe le poste. Vide : poste vacant."});
            case OBJECTIVES -> List.of(
                    new String[]{"Code poste *", "Code du poste concerné. Plusieurs lignes par poste : une ligne par objectif."},
                    new String[]{"Indicateur *", "Ce que l'on mesure (ex. Taux de recouvrement des factures)."},
                    new String[]{"Coefficient de pondération *", "Poids de l'objectif parmi ceux du poste (ex. 0,5 ou 2)."},
                    new String[]{"Unité *", "Une unité de l'onglet « Unités » (%, GWh, KM…)."},
                    new String[]{"Objectif *", "Valeur cible, en nombre simple (ex. 95)."},
                    new String[]{"Formule de calcul *", "Un code de l'onglet « Formules de calcul » : il transforme le réalisé en note de 1 à 5."});
            default -> throw new ApplicationException("Type d'import inconnu : " + type);
        };

        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle header = workbook.createCellStyle();
            Font bold = workbook.createFont();
            bold.setBold(true);
            bold.setColor(IndexedColors.WHITE.getIndex());
            header.setFont(bold);
            header.setFillForegroundColor(IndexedColors.ORANGE.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            Sheet data = workbook.createSheet("Données");
            Row headerRow = data.createRow(0);
            for (int i = 0; i < columns.size(); i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(columns.get(i)[0]);
                cell.setCellStyle(header);
                data.setColumnWidth(i, 28 * 256);
            }
            data.createFreezePane(0, 1);

            Sheet help = workbook.createSheet("Aide");
            CellStyle boldStyle = workbook.createCellStyle();
            Font helpBold = workbook.createFont();
            helpBold.setBold(true);
            boldStyle.setFont(helpBold);
            int r = 0;
            help.createRow(r++).createCell(0).setCellValue("Remplissez l'onglet « Données », une ligne par élément. Les colonnes marquées * sont obligatoires.");
            help.createRow(r++).createCell(0).setCellValue("Ordre d'import : 1. Organisations   2. Employés   3. Postes.");
            help.createRow(r++).createCell(0).setCellValue("Un nouvel import du même fichier, corrigé ou mis à jour, ne crée pas de doublon.");
            r++;
            Row titles = help.createRow(r++);
            titles.createCell(0).setCellValue("Colonne");
            titles.createCell(1).setCellValue("Explication");
            titles.getCell(0).setCellStyle(boldStyle);
            titles.getCell(1).setCellStyle(boldStyle);
            for (String[] column : columns) {
                Row row = help.createRow(r++);
                row.createCell(0).setCellValue(column[0]);
                row.createCell(1).setCellValue(column[1]);
            }
            help.setColumnWidth(0, 28 * 256);
            help.setColumnWidth(1, 110 * 256);

            if (OBJECTIVES.equals(type)) {
                help.createRow(r++);
                help.createRow(r++).createCell(0).setCellValue(
                        "Le contrat d'un poste présent dans le fichier remplace l'ancien ; les postes absents ne changent pas.");

                Sheet unitsSheet = workbook.createSheet("Unités");
                unitsSheet.createRow(0).createCell(0).setCellValue("Unité");
                int u = 1;
                for (UnitsEntity unit : unitsJpaRepository.findAll()) {
                    unitsSheet.createRow(u++).createCell(0).setCellValue(unit.getName());
                }
                unitsSheet.setColumnWidth(0, 20 * 256);

                Sheet formulasSheet = workbook.createSheet("Formules de calcul");
                Row formulaHeader = formulasSheet.createRow(0);
                formulaHeader.createCell(0).setCellValue("Code");
                formulaHeader.createCell(1).setCellValue("Description");
                int f = 1;
                for (NoteDistributionEntity formula : noteDistributionJpaRepository.findAll()) {
                    Row row = formulasSheet.createRow(f++);
                    row.createCell(0).setCellValue(formula.getCode());
                    row.createCell(1).setCellValue(formula.getDescription() == null ? "" : formula.getDescription());
                }
                formulasSheet.setColumnWidth(0, 16 * 256);
                formulasSheet.setColumnWidth(1, 90 * 256);

                // Listes deroulantes pour l'unite et la formule.
                DataValidationHelper helper = data.getDataValidationHelper();
                if (u > 1) {
                    DataValidation unitList = helper.createValidation(
                            helper.createFormulaListConstraint("'Unités'!$A$2:$A$" + u),
                            new CellRangeAddressList(1, 1000, 3, 3));
                    unitList.setShowErrorBox(true);
                    data.addValidationData(unitList);
                }
                if (f > 1) {
                    DataValidation formulaList = helper.createValidation(
                            helper.createFormulaListConstraint("'Formules de calcul'!$A$2:$A$" + f),
                            new CellRangeAddressList(1, 1000, 5, 5));
                    formulaList.setShowErrorBox(true);
                    data.addValidationData(formulaList);
                }
            }

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new ApplicationException("Impossible de générer le modèle");
        }
    }

    // =====================================================================
    // Lecture du fichier
    // =====================================================================

    /**
     * Lit le premier onglet : une ligne d'en-tetes, puis une ligne par element.
     * Les en-tetes sont reconnus sans tenir compte des accents, des majuscules
     * ni des asterisques : l'ordre des colonnes est libre.
     */
    private List<Map<String, String>> readRows(MultipartFile file) {
        DataFormatter formatter = new DataFormatter(Locale.FRANCE);
        try (InputStream input = file.getInputStream(); Workbook workbook = new XSSFWorkbook(input)) {
            Sheet sheet = workbook.getSheetAt(0);
            Row headerRow = sheet.getRow(sheet.getFirstRowNum());
            if (headerRow == null) {
                throw new ApplicationException("Le fichier est vide");
            }
            Map<Integer, String> headers = new HashMap<>();
            for (Cell cell : headerRow) {
                String name = normalize(formatter.formatCellValue(cell)).replaceAll("[^a-z0-9]", "");
                headers.put(cell.getColumnIndex(), switch (name) {
                    case "prenom" -> "prenoms";
                    case "mail", "adressemail", "adresseemail" -> "email";
                    default -> name;
                });
            }
            List<Map<String, String>> rows = new ArrayList<>();
            for (int i = headerRow.getRowNum() + 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null) {
                    continue;
                }
                Map<String, String> values = new HashMap<>() {
                    @Override
                    public String get(Object key) {
                        return getOrDefault(key, "");
                    }
                };
                boolean empty = true;
                for (Map.Entry<Integer, String> header : headers.entrySet()) {
                    String value = formatter.formatCellValue(row.getCell(header.getKey())).trim();
                    values.put(header.getValue(), value);
                    empty &= value.isEmpty();
                }
                if (!empty) {
                    values.put("#", String.valueOf(i + 1));
                    rows.add(values);
                }
            }
            if (rows.isEmpty()) {
                throw new ApplicationException("Le fichier ne contient aucune ligne à importer");
            }
            return rows;
        } catch (IOException | RuntimeException e) {
            if (e instanceof ApplicationException applicationException) {
                throw applicationException;
            }
            throw new ApplicationException("Fichier illisible : utilisez le modèle Excel (.xlsx) fourni");
        }
    }

    // =====================================================================
    // Outils
    // =====================================================================

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    /** Cle de rapprochement d'un code ou d'un matricule. */
    private static String key(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    private static String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static boolean isLive(OrganizationEntity organization) {
        return organization != null && !organization.isDeleted();
    }

    private static boolean isLive(JobEntity job) {
        return job != null && !job.isDeleted();
    }

    private static String fullName(EmployeeEntity employee) {
        return employee == null ? "" : (employee.getLastname() + " " + employee.getFirstname()).trim();
    }

    private static boolean createsLoop(String start, Map<String, String> parentOf) {
        String current = parentOf.get(start);
        int guard = 0;
        while (current != null && guard++ < 200) {
            if (current.equals(start)) {
                return true;
            }
            current = parentOf.get(current);
        }
        return false;
    }

    /** Compte rendu en cours de construction. */
    private static final class Report {
        private final String type;
        private final int totalRows;
        private int created;
        private int updated;
        private int unchanged;
        private int deactivated;
        private final List<Line> errors = new ArrayList<>();
        private final List<Line> warnings = new ArrayList<>();
        private final List<String> details = new ArrayList<>();

        Report(String type, int totalRows) {
            this.type = type;
            this.totalRows = totalRows;
        }

        void error(int row, String message) {
            errors.add(new Line(row, message));
        }

        void warning(int row, String message) {
            warnings.add(new Line(row, message));
        }

        void created(String detail) {
            created++;
            details.add(detail);
        }

        void updated(String detail) {
            updated++;
            details.add(detail);
        }

        void unchanged() {
            unchanged++;
        }

        void deactivated(String detail) {
            deactivated++;
            details.add(detail);
        }

        void detail(String detail) {
            details.add(detail);
        }

        boolean hasErrors() {
            return !errors.isEmpty();
        }

        ImportReportVm build(boolean applied) {
            return new ImportReportVm(type, applied, totalRows, created, updated, unchanged, deactivated,
                    errors, warnings, details);
        }
    }
}
