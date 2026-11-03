package com.cie.hr.domain.entity;

import com.fasterxml.uuid.Generators;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

/**
 * @author Koty BLEU
 * @created 11/05/2023
 * @project hr
 */
@Getter
public class Delegation {
    private final UUID id;
    private final EmployeeDomain employee;
    private final EmployeeDomain giver;
    private final EmployeeDomain receiver;
    private final Campaign campaign;
    @Setter
    private Boolean deleted;
    private final String reason;
    // Renseignes au moment ou la delegation est levee, pas a sa creation.
    @Setter
    private String removalReason;
    @Setter
    private EmployeeDomain removedBy;
    // Evaluateur de la fiche avant la delegation. C'est a lui que la fiche
    // revient quand la delegation est levee : le donneur n'est pas toujours
    // l'evaluateur (le RH delegue au nom de celui-ci).
    private final EmployeeDomain previousManager;


    private Delegation(Builder builder) {
        id = builder.id == null ? Generators.timeBasedEpochGenerator().generate() : builder.id;
        employee = builder.employee;
        receiver = builder.receiver;
        giver = builder.giver;
        campaign = builder.campaign;
        deleted = builder.deleted;
        reason = builder.reason;
        removalReason = builder.removalReason;
        removedBy = builder.removedBy;
        previousManager = builder.previousManager;
    }

    public static class Builder {
        private UUID id;
        private EmployeeDomain employee;
        private EmployeeDomain giver;
        private EmployeeDomain receiver;
        private Campaign campaign;
        private Boolean deleted;
        private String reason;
        private String removalReason;
        private EmployeeDomain removedBy;
        private EmployeeDomain previousManager;
        public Builder id(UUID val) {
            id = val;
            return this;
        }

        public Builder employee(EmployeeDomain val) {
            employee = val;
            return this;
        }

        public Builder giver(EmployeeDomain val) {
            giver = val;
            return this;
        }

        public Builder receiver(EmployeeDomain val) {
            receiver = val;
            return this;
        }

        public Builder campaign(Campaign val) {
            campaign = val;
            return this;
        }

        public Builder deleted(Boolean val) {
            deleted = val;
            return this;
        }

        public Builder reason(String val) {
            reason = val;
            return this;
        }

        public Builder removalReason(String val) {
            removalReason = val;
            return this;
        }

        public Builder removedBy(EmployeeDomain val) {
            removedBy = val;
            return this;
        }

        public Builder previousManager(EmployeeDomain val) {
            previousManager = val;
            return this;
        }
        public Delegation build() {
            return new Delegation(this);
        }
    }

    public static Builder builder() {
        return new Builder();
    }

}
