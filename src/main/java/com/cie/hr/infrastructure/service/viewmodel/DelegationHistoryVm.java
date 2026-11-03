package com.cie.hr.infrastructure.service.viewmodel;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Une ligne de l'historique des delegations d'une campagne.
 *
 * <p>`state` dit ce qu'elle est devenue : en attente, exercee — le relais a
 * note la fiche —, annulee par l'evaluateur ou rejetee par le relais. Les
 * delegations levees sont conservees, et `removal_reason` dit pourquoi.</p>
 */
public record DelegationHistoryVm(
        UUID id,
        String assessed,
        String assessed_number,
        String job,
        String giver,
        String receiver,
        String reason,
        String state,
        String removal_reason,
        String removed_by,
        Instant created_at,
        Instant removed_at,
        /** Date de notation de la fiche, nulle tant qu'elle n'est pas notee. */
        LocalDateTime evaluated_at
) {
}
