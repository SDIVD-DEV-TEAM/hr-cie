package com.cie.hr.infrastructure.service.viewmodel;

import java.util.UUID;

/**
 * Compte qui ne peut plus servir, pour l'une de deux raisons :
 *
 * <ul>
 *   <li><b>desactive</b> — un depart. Son poste a ete libere, ses fiches
 *       archivees ; la DRH choisit a la reactivation s'il reprend son poste ;</li>
 *   <li><b>bloque</b> — cinq mots de passe faux. Rien d'autre n'a bouge : il
 *       garde son poste et ses fiches, seule la connexion lui est fermee. La
 *       DRH le debloque, elle n'a pas a le reactiver.</li>
 * </ul>
 *
 * Les deux figurent dans le meme ecran, parce que la DRH les traite au meme
 * endroit, mais l'action differe et {@code locked} les distingue.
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
        boolean previous_job_available,
        /** Bloque apres cinq mots de passe faux, et non desactive. */
        boolean locked,
        /** Poste occupe actuellement ; renseigne pour un compte bloque. */
        String current_job
) {
}
