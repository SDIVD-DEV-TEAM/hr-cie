package com.cie.hr.infrastructure.entity;

import com.cie.hr.common.adapter.AbstractEntity;
import jakarta.persistence.*;
import lombok.*;

/**
 * @author Koty BLEU
 * @created 11/05/2023
 * @project hr
 */
@Entity
@Getter
@Setter
@Table(name = "delegations")
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DelegationEntity extends AbstractEntity {

    @ManyToOne
    @JoinColumn(name = "campaign_id")
    private CampaignEntity campaign;

    @ManyToOne
    @JoinColumn(name = "receiver_id")
    private EmployeeEntity receiver;

    @ManyToOne
    @JoinColumn(name = "giver_id")
    private EmployeeEntity giver;

    @ManyToOne
    @JoinColumn(name = "employee_id")
    private EmployeeEntity employee;

    @Column(columnDefinition = "TEXT")
    private String reason;

    /**
     * Motif de la levee de la delegation : annulation par l'evaluateur ou rejet
     * par le relais. L'auteur distingue les deux cas, le motif les explique.
     */
    @Column(name = "removal_reason", columnDefinition = "TEXT")
    private String removalReason;

    @ManyToOne
    @JoinColumn(name = "removed_by_id")
    private EmployeeEntity removedBy;

    /** Evaluateur de la fiche avant la delegation, a qui elle revient a la levee. */
    @ManyToOne
    @JoinColumn(name = "previous_manager_id")
    private EmployeeEntity previousManager;
}
