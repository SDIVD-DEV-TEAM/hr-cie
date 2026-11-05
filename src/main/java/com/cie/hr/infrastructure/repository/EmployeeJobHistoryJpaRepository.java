package com.cie.hr.infrastructure.repository;

import com.cie.hr.infrastructure.entity.EmployeeJobHistoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface EmployeeJobHistoryJpaRepository extends JpaRepository<EmployeeJobHistoryEntity, UUID> {

    List<EmployeeJobHistoryEntity> findAllByEndedAtIsNull();

    List<EmployeeJobHistoryEntity> findAllByEmployeeId(UUID employeeId);
}
