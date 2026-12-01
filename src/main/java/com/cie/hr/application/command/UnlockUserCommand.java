package com.cie.hr.application.command;

import com.cie.hr.domain.usecase.EmployeeUseCases;

import java.util.UUID;

/**
 * Rouvre la connexion d'un compte bloque apres cinq mots de passe faux.
 *
 * <p>A ne pas confondre avec {@link ReactivateUserCommand} : un compte bloque
 * n'est pas parti, il a seulement rate sa connexion. Son poste et ses fiches
 * n'ont pas bouge, il n'y a donc rien a lui rendre.</p>
 */
public record UnlockUserCommand(UUID employeeId) implements Command<EmployeeUseCases, Boolean> {

    @Override
    public Boolean execute(EmployeeUseCases useCase) {
        return useCase.unlockEmployee(this);
    }
}
