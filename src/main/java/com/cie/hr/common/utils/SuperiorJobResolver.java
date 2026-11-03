package com.cie.hr.common.utils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.cie.hr.common.exception.ApplicationException;
import com.cie.hr.infrastructure.entity.GradeEntity;
import com.cie.hr.infrastructure.entity.JobEntity;
import com.cie.hr.infrastructure.entity.OrganizationEntity;
import com.cie.hr.infrastructure.repository.GradeJpaRepository;
import com.cie.hr.infrastructure.repository.JobJpaRepository;
import com.cie.hr.infrastructure.repository.OrganizationJpaRepository;
import com.cie.hr.infrastructure.service.viewmodel.SuperiorOptionsVm;

/**
 * Le poste superieur d'un poste : celui dont le titulaire l'evalue.
 *
 * <p>Il etait devine a partir de l'organisation — « le poste le plus gradé de
 * l'organisation du dessus » — puis recalcule de force a chaque nomination.
 * Cette regle designait un collegue des que deux chefs possibles avaient le
 * meme rang, ignorait le chef range dans la meme organisation, et ecrasait
 * des liens justes ailleurs dans l'organigramme.</p>
 *
 * <p>Desormais la RH choisit le poste superieur. Ce composant lui propose une
 * valeur, signale les cas ou deux postes sont a egalite, et refuse les choix
 * incoherents : un poste superieur doit etre plus gradé, et ne peut pas etre
 * le poste lui-meme ni l'un de ses subordonnes.</p>
 */
@Component
public class SuperiorJobResolver {

    /** Grade des Conseillers & Experts : ils n'evaluent personne. */
    private static final String EXPERT_GRADE = "CE";

    private final JobJpaRepository jobJpaRepository;
    private final OrganizationJpaRepository organizationJpaRepository;
    private final GradeJpaRepository gradeJpaRepository;

    public SuperiorJobResolver(JobJpaRepository jobJpaRepository,
                               OrganizationJpaRepository organizationJpaRepository,
                               GradeJpaRepository gradeJpaRepository) {
        this.jobJpaRepository = jobJpaRepository;
        this.organizationJpaRepository = organizationJpaRepository;
        this.gradeJpaRepository = gradeJpaRepository;
    }

    /**
     * Resultat d'une proposition.
     *
     * @param suggestedId le poste propose, ou {@code null} faute de candidat
     * @param tiedIds     les postes a egalite au niveau le plus proche, quand
     *                    il y en avait plusieurs : la proposition est alors le
     *                    niveau unique au-dessus, a verifier
     * @param peer        aucun superieur : la proposition est un poste du meme
     *                    niveau, a verifier
     */
    public record Suggestion(UUID suggestedId, List<UUID> tiedIds, boolean peer) {
        public Suggestion(UUID suggestedId, List<UUID> tiedIds) {
            this(suggestedId, tiedIds, false);
        }

        /** Plusieurs candidats et aucun choix possible : la RH doit trancher. */
        public boolean ambiguous() {
            return suggestedId == null && tiedIds.size() > 1;
        }

        /** Proposition a faire verifier par la RH (egalite ou collegue). */
        public boolean needsReview() {
            return peer || tiedIds.size() > 1;
        }
    }

    /**
     * Propose un poste superieur (le N+1).
     *
     * <ol>
     *   <li>Dans l'organisation du poste, le grade JUSTE au-dessus du sien.</li>
     *   <li>A defaut, la meme recherche dans l'organisation du dessus, et
     *       ainsi de suite.</li>
     *   <li>A defaut de tout superieur, un poste du meme niveau, signale.</li>
     * </ol>
     *
     * <p>Les Conseillers &amp; Experts ne sont jamais proposes : leur grade est
     * classe au-dessus du DGA, mais ils n'evaluent personne.</p>
     *
     * <p>Plusieurs postes au grade juste au-dessus signalent une anomalie des
     * donnees (chaque direction a un seul chef) : on ne tire pas au sort, on
     * propose le premier niveau unique au-dessus et on le signale.</p>
     */
    @Transactional(readOnly = true)
    public Suggestion suggest(UUID organizationId, UUID gradeId, UUID excludeJobId) {
        int rank = rankOf(gradeId);
        Set<UUID> forbidden = excludeJobId == null ? Set.of() : selfAndDescendants(excludeJobId);

        OrganizationEntity start = organizationJpaRepository.findById(organizationId).orElse(null);
        OrganizationEntity organization = start;
        int guard = 0;
        while (organization != null && guard++ < 30) {
            List<JobEntity> above = candidatesIn(organization, forbidden).stream()
                    .filter(job -> job.getGrade().getRank() < rank)
                    .toList();

            if (!above.isEmpty()) {
                // Rangs presents au-dessus, du plus proche au plus eleve.
                List<Integer> ranks = above.stream().map(job -> job.getGrade().getRank())
                        .distinct().sorted(Comparator.reverseOrder()).toList();
                List<UUID> tiedAtNearest = idsAtRank(above, ranks.get(0));
                if (tiedAtNearest.size() == 1) {
                    return new Suggestion(tiedAtNearest.get(0), List.of());
                }
                for (int i = 1; i < ranks.size(); i++) {
                    List<UUID> atRank = idsAtRank(above, ranks.get(i));
                    if (atRank.size() == 1) {
                        return new Suggestion(atRank.get(0), tiedAtNearest);
                    }
                }
                return new Suggestion(null, tiedAtNearest);
            }
            organization = organization.getParent();
        }

        // Aucun superieur nulle part : un collegue du meme niveau, a verifier.
        organization = start;
        guard = 0;
        while (organization != null && guard++ < 30) {
            List<JobEntity> peers = candidatesIn(organization, forbidden).stream()
                    .filter(job -> job.getGrade().getRank() == rank)
                    .sorted(Comparator.comparing(job -> job.getTitle() == null ? "" : job.getTitle()))
                    .toList();
            if (!peers.isEmpty()) {
                return new Suggestion(peers.get(0).getId(), List.of(), true);
            }
            organization = organization.getParent();
        }
        return new Suggestion(null, List.of());
    }

    /** Postes d'une organisation pouvant etre superieurs : ni supprimes, ni conseillers, ni exclus. */
    private List<JobEntity> candidatesIn(OrganizationEntity organization, Set<UUID> forbidden) {
        return jobJpaRepository.findAllByDeletedFalseAndOrganizationId(organization.getId()).stream()
                .filter(job -> job.getGrade() != null && job.getGrade().getRank() != null)
                .filter(job -> !EXPERT_GRADE.equals(job.getGrade().getCode()))
                .filter(job -> !forbidden.contains(job.getId()))
                .toList();
    }

    private static List<UUID> idsAtRank(List<JobEntity> jobs, int rank) {
        return jobs.stream().filter(job -> job.getGrade().getRank() == rank)
                .map(JobEntity::getId).toList();
    }

    /** Options affichees dans le formulaire de poste. */
    @Transactional(readOnly = true)
    public SuperiorOptionsVm options(UUID organizationId, UUID gradeId, UUID jobId) {
        int rank = rankOf(gradeId);
        Set<UUID> forbidden = jobId == null ? Set.of() : selfAndDescendants(jobId);

        List<SuperiorOptionsVm.Candidate> candidates = jobJpaRepository.findByDeletedFalseOrderByCreatedDesc()
                .stream()
                .filter(job -> job.getGrade() != null && job.getGrade().getRank() != null)
                .filter(job -> job.getGrade().getRank() < rank)
                .filter(job -> !EXPERT_GRADE.equals(job.getGrade().getCode()))
                .filter(job -> !forbidden.contains(job.getId()))
                .sorted(Comparator.<JobEntity>comparingInt(job -> job.getGrade().getRank())
                        .thenComparing(job -> job.getTitle() == null ? "" : job.getTitle()))
                .map(job -> new SuperiorOptionsVm.Candidate(
                        job.getId(),
                        job.getTitle(),
                        job.getCode(),
                        job.getGrade().getName(),
                        job.getOrganization() == null ? null : job.getOrganization().getName(),
                        job.getEmployee() == null ? null : job.getEmployee().getFullName()))
                .toList();

        UUID currentId = null;
        if (jobId != null) {
            currentId = jobJpaRepository.findById(jobId)
                    .map(JobEntity::getParent)
                    .map(JobEntity::getId)
                    .orElse(null);
        }

        Suggestion suggestion = organizationId == null
                ? new Suggestion(null, List.of())
                : suggest(organizationId, gradeId, jobId);

        return new SuperiorOptionsVm(currentId, suggestion.suggestedId(), suggestion.tiedIds(), candidates);
    }

    /**
     * Verifie un poste superieur choisi. Aucun poste superieur n'est admis
     * pour le grade le plus eleve (le DG).
     */
    @Transactional(readOnly = true)
    public void validate(UUID jobId, UUID parentId, UUID gradeId) {
        if (parentId == null) {
            return;
        }
        int rank = rankOf(gradeId);
        if (jobId != null && jobId.equals(parentId)) {
            throw new ApplicationException("Un poste ne peut pas etre son propre poste superieur");
        }
        JobEntity parent = jobJpaRepository.findById(parentId)
                .filter(job -> !job.isDeleted())
                .orElseThrow(() -> new ApplicationException("Le poste superieur choisi n'existe pas"));
        if (parent.getGrade() == null || parent.getGrade().getRank() == null
                || parent.getGrade().getRank() >= rank) {
            throw new ApplicationException("Le poste superieur doit avoir un grade plus eleve que ce poste");
        }
        if (jobId != null && selfAndDescendants(jobId).contains(parentId)) {
            throw new ApplicationException("Le poste superieur ne peut pas etre un subordonne de ce poste");
        }
    }

    private int rankOf(UUID gradeId) {
        GradeEntity grade = gradeJpaRepository.findById(gradeId)
                .orElseThrow(() -> new ApplicationException("Ce grade n'existe pas"));
        return grade.getRank() == null ? Integer.MAX_VALUE : grade.getRank();
    }

    /** Le poste et tous ses subordonnes, directs ou non. */
    private Set<UUID> selfAndDescendants(UUID jobId) {
        Map<UUID, List<UUID>> children = new HashMap<>();
        for (JobEntity job : jobJpaRepository.findByDeletedFalseOrderByCreatedDesc()) {
            if (job.getParent() != null) {
                children.computeIfAbsent(job.getParent().getId(), key -> new ArrayList<>()).add(job.getId());
            }
        }
        Set<UUID> result = new HashSet<>();
        List<UUID> queue = new ArrayList<>(List.of(jobId));
        while (!queue.isEmpty()) {
            UUID current = queue.remove(queue.size() - 1);
            if (result.add(current)) {
                queue.addAll(children.getOrDefault(current, List.of()));
            }
        }
        return result;
    }
}
