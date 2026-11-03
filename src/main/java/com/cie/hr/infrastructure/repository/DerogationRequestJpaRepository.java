package com.cie.hr.infrastructure.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.cie.hr.infrastructure.entity.DerogationRequestEntity;

@Repository
public interface DerogationRequestJpaRepository extends JpaRepository<DerogationRequestEntity, UUID> {

    /** La demande en cours d'un agent sur une campagne : il ne peut y en avoir qu'une. */
    Optional<DerogationRequestEntity> findFirstByDeletedFalseAndEmployeeIdAndCampaignIdAndStatus(
            UUID employeeId, UUID campaignId, String status);

    /** Toutes les demandes d'une campagne, la plus recente d'abord. */
    List<DerogationRequestEntity> findByDeletedFalseAndCampaignIdOrderByCreatedDesc(UUID campaignId);

    /** Les demandes d'un agent, toutes campagnes confondues. */
    List<DerogationRequestEntity> findByDeletedFalseAndEmployeeIdOrderByCreatedDesc(UUID employeeId);
}
