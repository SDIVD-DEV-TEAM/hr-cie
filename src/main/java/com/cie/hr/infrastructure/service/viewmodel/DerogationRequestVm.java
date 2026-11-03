package com.cie.hr.infrastructure.service.viewmodel;

import java.time.Instant;
import java.util.UUID;

/**
 * Une demande de derogation telle que les ecrans la lisent.
 *
 * <p>`state` vaut « pending », « accepted » ou « refused ». Les deux derniers
 * portent `handled_by`, `handled_at` et `handled_reason` : qui a tranche, quand,
 * et pourquoi.</p>
 */
public record DerogationRequestVm(
        UUID id,
        UUID employee_id,
        String employee,
        String employee_number,
        String job,
        String campaign,
        UUID campaign_id,
        String reason,
        String state,
        String handled_by,
        Instant handled_at,
        String handled_reason,
        Instant created_at
) {
}
