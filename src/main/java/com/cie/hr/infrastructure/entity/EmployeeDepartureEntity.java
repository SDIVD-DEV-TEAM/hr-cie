package com.cie.hr.infrastructure.entity;

import com.cie.hr.common.adapter.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/** Un depart d'employe : le poste qu'il occupait quand il a ete desactive. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "employee_departures")
public class EmployeeDepartureEntity extends AbstractEntity {

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "job_id", nullable = false)
    private UUID jobId;
}
