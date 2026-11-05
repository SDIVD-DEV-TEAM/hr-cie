package com.cie.hr.infrastructure.service.viewmodel;

import java.util.UUID;

/**
 * Employe desactive, avec le poste qu'il occupait a son depart : la RH choisit
 * a la reactivation s'il le reprend.
 */
public record DeactivatedEmployeeVm(
        UUID id,
        String lastname,
        String firstname,
        String employee_number,
        String email,
        ProfileVm profileObj,
        /** Intitule du poste laisse au depart ; vide s'il n'est pas connu. */
        String previous_job,
        /** Ce poste existe encore et personne ne l'occupe. */
        boolean previous_job_available
) {
}
