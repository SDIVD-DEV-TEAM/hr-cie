package com.cie.hr.infrastructure.adapter;

import com.cie.hr.domain.port.JobHistoryPort;
import com.cie.hr.infrastructure.entity.EmployeeJobHistoryEntity;
import com.cie.hr.infrastructure.entity.JobEntity;
import com.cie.hr.infrastructure.repository.EmployeeJobHistoryJpaRepository;
import com.cie.hr.infrastructure.repository.JobJpaRepository;
import com.fasterxml.uuid.Generators;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tient l'historique des postes en comparant l'etat actuel des postes aux
 * periodes ouvertes. Appele apres chaque mouvement de poste, et toutes les
 * dix minutes pour les chemins qui n'appellent pas (import, base modifiee).
 */
@Component
public class JobHistoryAdapter implements JobHistoryPort {

    private static final Logger LOGGER = LoggerFactory.getLogger(JobHistoryAdapter.class);

    private final EmployeeJobHistoryJpaRepository historyRepository;
    private final JobJpaRepository jobJpaRepository;

    public JobHistoryAdapter(EmployeeJobHistoryJpaRepository historyRepository, JobJpaRepository jobJpaRepository) {
        this.historyRepository = historyRepository;
        this.jobJpaRepository = jobJpaRepository;
    }

    private static String key(Object employeeId, Object jobId) {
        return employeeId + "|" + jobId;
    }

    @Override
    @Transactional
    public synchronized void sync() {
        // Premiere fois : les titulaires actuels sont notes sans date de debut,
        // celle-ci n'ayant jamais ete enregistree.
        boolean firstRun = historyRepository.count() == 0;
        Instant now = Instant.now();

        Set<String> occupied = new HashSet<>();
        List<JobEntity> jobs = jobJpaRepository.findAllByDeletedFalseAndEmployeeIdIsNotNull();
        jobs.forEach(job -> occupied.add(key(job.getEmployee().getId(), job.getId())));

        Set<String> stillOpen = new HashSet<>();
        for (EmployeeJobHistoryEntity period : historyRepository.findAllByEndedAtIsNull()) {
            String k = key(period.getEmployeeId(), period.getJobId());
            if (occupied.contains(k)) {
                stillOpen.add(k);
            } else {
                period.setEndedAt(now);
                historyRepository.save(period);
                LOGGER.info("Historique des postes : fin de periode {}", k);
            }
        }

        for (JobEntity job : jobs) {
            String k = key(job.getEmployee().getId(), job.getId());
            if (stillOpen.contains(k)) {
                continue;
            }
            EmployeeJobHistoryEntity period = new EmployeeJobHistoryEntity();
            period.setId(Generators.timeBasedEpochGenerator().generate());
            period.setEmployeeId(job.getEmployee().getId());
            period.setJobId(job.getId());
            period.setStartedAt(firstRun ? null : now);
            historyRepository.save(period);
            if (!firstRun) {
                LOGGER.info("Historique des postes : debut de periode {}", k);
            }
        }
    }
}
