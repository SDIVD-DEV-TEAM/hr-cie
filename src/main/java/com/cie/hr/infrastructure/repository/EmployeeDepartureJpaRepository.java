package com.cie.hr.infrastructure.repository;

import com.cie.hr.infrastructure.entity.EmployeeDepartureEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface EmployeeDepartureJpaRepository extends JpaRepository<EmployeeDepartureEntity, UUID> {

    Optional<EmployeeDepartureEntity> findFirstByEmployeeIdOrderByCreatedDesc(UUID employeeId);
}
