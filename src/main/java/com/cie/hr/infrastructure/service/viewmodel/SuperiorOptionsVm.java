package com.cie.hr.infrastructure.service.viewmodel;

import java.util.List;
import java.util.UUID;

/**
 * Choix du poste superieur dans le formulaire de poste.
 *
 * @param currentId   le poste superieur actuel (modification d'un poste)
 * @param suggestedId la proposition, absente quand plusieurs postes sont a egalite
 * @param tiedIds     les postes a egalite, que la RH doit departager
 * @param candidates  tous les postes plus gradés, du plus haut au plus bas
 */
public record SuperiorOptionsVm(
        UUID currentId,
        UUID suggestedId,
        List<UUID> tiedIds,
        List<Candidate> candidates
) {
    public record Candidate(
            UUID id,
            String title,
            String code,
            String grade,
            String organization,
            String occupant
    ) {
    }
}
