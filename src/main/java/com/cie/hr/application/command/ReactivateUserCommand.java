package com.cie.hr.application.command;

import com.cie.hr.domain.usecase.EmployeeUseCases;

import java.util.UUID;

/**
 * @author Alexis TAMBIE
 * @created 13/02/2025
 * @project hr-cie
 */
public record ReactivateUserCommand(
        UUID employeeId,
        /** Rendre a un employe desactive le poste laisse a son depart, s'il est libre. */
        boolean restoreJob
) implements Command<EmployeeUseCases, Boolean> {

    @Override
    public Boolean execute(EmployeeUseCases useCase) {
        return useCase.reactivateEmployee(this);
    }
}
