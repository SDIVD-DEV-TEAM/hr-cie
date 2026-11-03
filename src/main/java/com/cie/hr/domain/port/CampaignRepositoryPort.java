package com.cie.hr.domain.port;

import com.cie.hr.domain.entity.Campaign;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CampaignRepositoryPort extends AbstractRepository<Campaign, UUID> {

    /** Une campagne vivante occupe-t-elle deja tout ou partie de cette periode ? */
    boolean overlapsExistingCampaign(Date startDate, Date endDate);

    /** Chevauchement, en ignorant la campagne que l'on modifie. */
    boolean overlapsExistingCampaign(Date startDate, Date endDate, UUID excludedId);

    /** Une autre campagne (non supprimee) porte deja ce nom, sans tenir compte de la casse. */
    boolean existsCampaignNamed(String name, UUID excludedId);

    Optional<Campaign> findFirstByStatusCode(String code);

    List<Campaign> findByStatusCodeIn(List<String> code);

    Optional<Campaign> findFirstByStatusCodeAndDeletedFalseOrderByEndDateDesc(String code);
}
