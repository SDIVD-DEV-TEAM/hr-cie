package com.cie.hr.infrastructure.service.viewmodel;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.UUID;

/**
 * @author Alexis TAMBIE
 * @created 24/05/2023
 * @project hr-cie
 */
public record EmployeePerformanceVm(
        UUID scorecardId,
        String campaignTitle,
        /** Necessaire pour former une demande de derogation sur cette campagne. */
        UUID campaignId,
        String manager,
        String lastname,
        String firstname,
        String employee_number,
        UUID employeeId,
        String email,
        String job,
        UUID status_id,
        String status_name,
        Double note,
        LocalDateTime evaluated_at,
        Date start_campaign,
        Date end_campaign,
        String employee_pole,
        String organization_name,
        String employee_grade,
        boolean canBeEvaluated,
        boolean canBeDerogated,
        /** Fiche rouverte par une derogation encore active. */
        boolean is_derogation,
        /** Dernier jour ou la derogation laisse la notation ouverte. */
        java.time.LocalDate derogation_until,
        /** La fiche a connu au moins une delegation (liste du RH seulement). */
        boolean has_delegation_history,
        /** Une delegation est en cours sur cette fiche. */
        boolean is_delegate,
        /** Auteur de la delegation en cours, s'il y en a une. */
        UUID delegate_by
) {
}
