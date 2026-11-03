package com.cie.hr.domain.port;

import java.util.Optional;
import java.util.UUID;

/**
 * Memoire des departs : le poste qu'occupait un employe au moment ou il a ete
 * desactive, pour le lui rendre s'il est reactive et que le poste est vacant.
 */
public interface EmployeeDeparturePort {

    void record(UUID employeeId, UUID jobId);

    /** Le poste occupe lors du dernier depart, s'il y en a un. */
    Optional<UUID> lastJobOf(UUID employeeId);
}
