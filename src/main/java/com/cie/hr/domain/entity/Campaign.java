package com.cie.hr.domain.entity;

import com.cie.hr.common.exception.DomainException;
import com.cie.hr.domain.port.CampaignRepositoryPort;
import lombok.Getter;
import lombok.Setter;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.UUID;


@Getter
@Setter
public class Campaign {
    private UUID id;
    private String name;
    private Date startDate;
    private Date endDate;
    private boolean deleted;

    private Status status;


    public Campaign(UUID id, String name, Date startDate, Date endDate, Status status, boolean deleted) {
        this.id = id;
        this.name = name;
        this.startDate = startDate;
        this.endDate = endDate;
        this.status = status;
        this.deleted = deleted;
    }

    /** Les messages de cette classe sont lus tels quels par l'utilisateur. */
    private static String formatDate(Date date) {
        return new SimpleDateFormat("dd/MM/yyyy").format(date);
    }

    /** Deux campagnes ne peuvent pas porter le meme nom (casse ignoree). */
    private void checkNameIsFree(CampaignRepositoryPort campaignRepositoryPort, UUID excludedId) {
        if (campaignRepositoryPort.existsCampaignNamed(this.name, excludedId)) {
            throw new DomainException("Une campagne porte déjà le nom « " + this.name.trim() + " ».");
        }
    }

    public void checkBusinessRules(CampaignRepositoryPort campaignRepositoryPort) {
        checkNameIsFree(campaignRepositoryPort, null);

        if (this.startDate.before(new Date())) {
            throw new DomainException("La date de début ne peut pas être dans le passé.");
        }

        // L'ordre compte : on verifie que la periode tient debout avant de la
        // comparer aux autres.
        if (this.startDate.after(endDate)) {
            throw new DomainException("La date de début doit précéder la date de fin.");
        }

        if (campaignRepositoryPort.overlapsExistingCampaign(this.startDate, this.endDate)) {
            throw new DomainException(
                    "La période du " + formatDate(this.startDate)
                            + " au " + formatDate(this.endDate)
                            + " chevauche une campagne existante.");
        }
    }

    /**
     * Regles applicables a la MODIFICATION d'une campagne.
     *
     * <p>Elles different de celles de la creation sur deux points, et c'est
     * pourquoi elles ne peuvent pas etre les memes : une campagne en cours a
     * forcement commence dans le passe, et elle se chevauche elle-meme. On
     * verifie donc que la periode tient debout, et qu'elle n'empiete sur
     * aucune AUTRE campagne.</p>
     *
     * <p>La modification ne verifiait rien du tout : prolonger une campagne
     * par-dessus le demarrage de la suivante passait sans un mot, et donnait
     * deux campagnes ouvertes en meme temps.</p>
     */
    public void checkUpdateRules(CampaignRepositoryPort campaignRepositoryPort) {
        checkNameIsFree(campaignRepositoryPort, this.id);

        if (this.startDate.after(this.endDate)) {
            throw new DomainException("La date de début doit précéder la date de fin.");
        }

        if (campaignRepositoryPort.overlapsExistingCampaign(this.startDate, this.endDate, this.id)) {
            throw new DomainException(
                    "La période du " + formatDate(this.startDate)
                            + " au " + formatDate(this.endDate)
                            + " chevauche une campagne existante.");
        }
    }

}
