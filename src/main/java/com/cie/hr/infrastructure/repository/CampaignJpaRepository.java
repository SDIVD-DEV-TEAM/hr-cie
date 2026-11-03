package com.cie.hr.infrastructure.repository;

import com.cie.hr.infrastructure.entity.CampaignEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * @author Koty BLEU
 * @created 02/05/2023
 * @project hr
 */
@Repository
public interface CampaignJpaRepository extends JpaRepository<CampaignEntity, UUID> {
    /**
     * Existe-t-il une campagne VIVANTE qui chevauche la periode donnee ?
     *
     * Deux periodes se chevauchent quand chacune commence avant que l'autre ne
     * finisse. L'ancienne requete, `existsByEndDateGreaterThan`, ne testait que
     * la premiere moitie : elle refusait toute campagne commencant avant la fin
     * de la plus tardive, ou qu'elle soit dans le calendrier. Inserer une
     * campagne AVANT une campagne future etait donc impossible.
     *
     * Elle ne filtrait pas non plus sur `deleted` : une campagne supprimee
     * continuait de bloquer, sans que rien ne l'explique a l'ecran.
     */
    boolean existsByDeletedFalseAndStartDateLessThanAndEndDateGreaterThan(Date endDate, Date startDate);

    boolean existsByDeletedFalseAndNameIgnoreCase(String name);

    boolean existsByDeletedFalseAndNameIgnoreCaseAndIdNot(String name, UUID id);

    /** Idem, en ignorant une campagne : celle que l'on est en train de modifier. */
    boolean existsByDeletedFalseAndIdNotAndStartDateLessThanAndEndDateGreaterThan(UUID id, Date endDate, Date startDate);

    Optional<CampaignEntity> findFirstByDeletedFalseAndStartDateLessThanEqualAndStatusCodeOrderByStartDateDesc(Date today, String code);

    Optional<CampaignEntity> findFirstByDeletedFalseAndEndDateLessThanEqualAndStatusCodeNot(Date today, String code);

    List<CampaignEntity> findByDeletedFalseAndEndDateLessThanEqualAndStatusCode(Date today, String code);

    Optional<CampaignEntity> findFirstByStatusCodeAndDeletedFalse(String code);

    Optional<CampaignEntity> findFirstByStatusCode(String code);

    List<CampaignEntity> findByDeletedFalseOrderByCreatedDesc();

    List<CampaignEntity> findByStatusCodeIn(List<String> codes);

    List<CampaignEntity> findAllByStatusCodeOrderByStartDateDesc(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM CampaignEntity e WHERE e.id = :id")
    Optional<CampaignEntity> findByIdForWrite(@Param("id") UUID id);

    Optional<CampaignEntity> findFirstByStatusCodeAndDeletedFalseOrderByEndDateDesc(String code);
}
