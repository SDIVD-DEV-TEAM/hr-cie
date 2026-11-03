package com.cie.hr.infrastructure.entity;

import java.time.Instant;

import com.cie.hr.common.adapter.AbstractEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Demande de derogation formee par un agent resté sans note.
 *
 * <p>Une derogation rouvre la notation d'une fiche apres la cloture de sa
 * campagne. Elle est OCTROYEE par la DRH : l'agent ne se l'accorde pas. Cette
 * table porte donc sa demande, que la DRH instruit ensuite — accord ou refus,
 * avec un motif dans les deux cas.</p>
 *
 * <p>Sans elle, un agent que personne n'a note n'avait aucun moyen de le
 * signaler depuis l'application : sa fiche restait a 0/20, et la campagne se
 * fermait dessus.</p>
 */
@Entity
@Table(name = "derogation_requests")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DerogationRequestEntity extends AbstractEntity {

    /** En attente d'instruction. */
    public static final String PENDING = "pending";
    /** Accordee : la derogation a ete posee. */
    public static final String ACCEPTED = "accepted";
    /** Refusee par la DRH. */
    public static final String REFUSED = "refused";

    @ManyToOne
    @JoinColumn(name = "employee_id")
    private EmployeeEntity employee;

    @ManyToOne
    @JoinColumn(name = "campaign_id")
    private CampaignEntity campaign;

    /** Ce que l'agent expose à l'appui de sa demande. */
    @Column(columnDefinition = "TEXT")
    private String reason;

    @Column(name = "status", length = 20)
    private String status;

    /** Le gestionnaire RH qui a instruit la demande. */
    @ManyToOne
    @JoinColumn(name = "handled_by_id")
    private EmployeeEntity handledBy;

    @Column(name = "handled_at")
    private Instant handledAt;

    /** Motif de l'accord ou du refus. */
    @Column(name = "handled_reason", columnDefinition = "TEXT")
    private String handledReason;
}
