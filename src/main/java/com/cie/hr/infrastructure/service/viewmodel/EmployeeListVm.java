package com.cie.hr.infrastructure.service.viewmodel;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * @author Koty BLEU
 * @created 01/05/2023
 * @project hr
 */
public record EmployeeListVm(
        UUID id,
        String lastname,
        String firstname,
        String employee_number,
        UUID employeeId,
        String email,
        String job,
        UUID status_id,
        String status_name,
        boolean is_manager,
        LocalDateTime evaluated_at,
        String organization_name,
        String employee_pole,
        String employee_grade,
        boolean is_delegate,
        List<DisputeOnlyVm> disputes,
        UUID delegate_by,
        double note,
        String campaignName,
        /** L'appelant a accorde ou recu une delegation sur cette fiche, meme levee. */
        boolean has_delegation_history,
        /**
         * Fiche d'une campagne terminee, rouverte par une derogation. Sans ce
         * drapeau, elle se presentait comme une fiche ordinaire, a cote de celle
         * de la campagne en cours : le meme agent apparaissait deux fois sans
         * qu'on sache pourquoi.
         */
        boolean is_derogation,
        /** Dernier jour ou la notation reste ouverte au titre de la derogation. */
        LocalDate derogation_until
) {

    /** Cette meme fiche, marquee comme ouverte par derogation. */
    public EmployeeListVm asDerogation(LocalDate until) {
        return new EmployeeListVm(id, lastname, firstname, employee_number, employeeId, email, job,
                status_id, status_name, is_manager, evaluated_at, organization_name, employee_pole,
                employee_grade, is_delegate, disputes, delegate_by, note, campaignName,
                has_delegation_history, true, until);
    }
}
