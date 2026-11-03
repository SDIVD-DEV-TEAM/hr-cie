package com.cie.hr.infrastructure.adapter;

import com.cie.hr.domain.port.EmployeeDeparturePort;
import com.cie.hr.infrastructure.entity.EmployeeDepartureEntity;
import com.cie.hr.infrastructure.repository.EmployeeDepartureJpaRepository;
import com.fasterxml.uuid.Generators;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
public class EmployeeDepartureAdapter implements EmployeeDeparturePort {

    private final EmployeeDepartureJpaRepository employeeDepartureJpaRepository;

    public EmployeeDepartureAdapter(EmployeeDepartureJpaRepository employeeDepartureJpaRepository) {
        this.employeeDepartureJpaRepository = employeeDepartureJpaRepository;
    }

    @Override
    public void record(UUID employeeId, UUID jobId) {
        EmployeeDepartureEntity departure = new EmployeeDepartureEntity();
        departure.setId(Generators.timeBasedEpochGenerator().generate());
        departure.setEmployeeId(employeeId);
        departure.setJobId(jobId);
        employeeDepartureJpaRepository.save(departure);
    }

    @Override
    public Optional<UUID> lastJobOf(UUID employeeId) {
        return employeeDepartureJpaRepository.findFirstByEmployeeIdOrderByCreatedDesc(employeeId)
                .map(EmployeeDepartureEntity::getJobId);
    }
}
