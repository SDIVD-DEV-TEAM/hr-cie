package com.cie.hr.infrastructure.entity;

import com.cie.hr.common.adapter.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Une periode pendant laquelle un employe a occupe un poste.
 *
 * `startedAt` vide : poste deja occupe quand l'historique a commence a etre
 * tenu, date de debut inconnue. `endedAt` vide : poste toujours occupe.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "employee_job_history")
public class EmployeeJobHistoryEntity extends AbstractEntity {

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "job_id", nullable = false)
    private UUID jobId;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;
}
