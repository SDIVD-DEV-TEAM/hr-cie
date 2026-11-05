package com.cie.hr.infrastructure.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.cie.hr.infrastructure.entity.ScorecardEntity;

import jakarta.persistence.LockModeType;

/**
 * @author Koty BLEU
 * @created 02/05/2023
 * @project hr
 */
@Repository
public interface ScorecardJpaRepository extends JpaRepository<ScorecardEntity, UUID> {

    List<ScorecardEntity> findAllByDeletedFalseAndAssessedIdAndCampaignStatusNameNot(UUID assessedId, String status);

    Optional<ScorecardEntity> findFirstByDeletedFalseAndAssessedIdAndCampaignId(UUID assessedId, UUID campaignId);

    List<ScorecardEntity> findAllByManagerId(UUID assessedId);

    /**
     * Les fiches dont cet employe est l'evaluateur DESIGNE, pour une campagne.
     *
     * `manager_id` est la seule source fiable de cette information : elle est
     * recalculee chaque nuit a 9h30 par ScheduledTasks, en remontant l'arbre
     * des organisations et en sautant les postes vacants. L'arbre des POSTES,
     * lui, n'a jamais ete aligne dessus.
     */
    List<ScorecardEntity> findAllByDeletedFalseAndManagerIdAndCampaignId(UUID managerId, UUID campaignId);

    /**
     * Fiches d'une campagne dont le grade est au rang `minRank` ou plus bas.
     *
     * <p>Un rang eleve designe une fonction subalterne : le Directeur General
     * est au rang 0, les Sous-Directeurs, Directeurs Regionaux et Assistants
     * au rang 6. « rang >= 6 » designe donc le bas de la hierarchie, « rang >=
     * 3 » tout ce qui se trouve sous les Directeurs Centraux, inclus.</p>
     *
     * <p>Remplace l'enumeration des codes de grade : celle-ci oubliait « AS »,
     * pourtant au meme rang que « SD » et « DR », et aurait oublie de meme
     * tout grade cree par la suite. Un grade sans rang reste visible a tous
     * les niveaux : mieux vaut un agent affiche en trop qu'un agent
     * silencieusement absent.</p>
     */
    @Query(value = """
            SELECT DISTINCT s.*
            FROM scorecards s
            INNER JOIN employees e on e.id = s.assessed_id
            INNER JOIN jobs j on j.employee_id = e.id
            INNER JOIN grades g on g.id = j.grade_id
            WHERE COALESCE(g.rank, 99) >= :min_rank
            AND s.campaign_id = :campaign_id
            AND j.deleted = false
            AND s.deleted = false
            AND e.deleted = false""", nativeQuery = true)
    List<ScorecardEntity> findAllScorecardWithCampaignAndMinGradeRank(@Param("min_rank") int min_rank, @Param("campaign_id") UUID campaign_id);

    @Query(value = """
            SELECT DISTINCT s.*
            FROM scorecards s
            INNER JOIN employees e on e.id = s.assessed_id
            INNER JOIN jobs j on j.employee_id = e.id
            INNER JOIN status st on st.id = s.status_id
            WHERE j.organization_id = :organization
            AND st.code = '2'
            AND j.deleted = false
            AND s.deleted = false
            AND e.deleted = false
            """, nativeQuery = true)
    List<ScorecardEntity> findAllOrganizationScorecard(@Param("organization") UUID campaign_id);

    List<ScorecardEntity> findByDeletedFalseAndCampaignId(UUID campaignId);

    Optional<ScorecardEntity> findByDeletedFalseAndAssessedIdAndCampaignId(UUID id, UUID campaignId);

    @Query(value = """
            SELECT s.* FROM scorecards s
            INNER JOIN status st on st.id = s.status_id
            WHERE st.name = :name AND s.evaluated_at <= NOW() - INTERVAL '7 days'
            """, nativeQuery = true)
    List<ScorecardEntity> findByStatusNameAndEndDateDaysBefore(@Param("name") String name);

    List<ScorecardEntity> findAllByDeletedFalseAndCampaignIdAndStatusNameIn(UUID campaignId, List<String> names);

    List<ScorecardEntity> findFirst3ByDeletedFalseAndAssessedIdOrderByCampaignEndDateDesc(UUID id);

    /** Toutes les fiches d'une campagne, archivees comprises. */
    List<ScorecardEntity> findAllByCampaignId(UUID campaignId);

    /** Toutes les fiches d'un employe, archivees comprises, les plus recentes d'abord. */
    List<ScorecardEntity> findAllByAssessedIdOrderByCreatedDesc(UUID assessedId);

    /** La derniere fiche archivee d'un employe pour une campagne. */
    Optional<ScorecardEntity> findFirstByDeletedTrueAndAssessedIdAndCampaignIdOrderByCreatedDesc(UUID assessedId, UUID campaignId);

    List<ScorecardEntity> findByDeletedFalseAndAssessedIdInAndCampaignId(List<UUID> ids, UUID campaignId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM ScorecardEntity e WHERE e.id = :id")
    Optional<ScorecardEntity> findByIdForWrite(@Param("id") UUID id);

    @Query("SELECT s FROM ScorecardEntity s WHERE s.managerTemplate IS NULL AND s.expertTemplate IS NULL AND s.deleted = false")
    List<ScorecardEntity> findInvalidScorecards();
}
