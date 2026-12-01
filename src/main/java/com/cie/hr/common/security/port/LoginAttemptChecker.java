package com.cie.hr.common.security.port;

/**
 * @author Alexis TAMBIE
 * @created 05/05/2023
 * @project hr-cie
 */
public interface LoginAttemptChecker {
    void evictUserFromLoginAttemptCache(String username);

    void addUserToLoginAttemptCache(String username);

    boolean hasExceededMaxAttempts(String username);

    boolean isBlocked(String username);

    /**
     * Essais encore possibles avant le blocage, le dernier echec compris.
     *
     * <p>Sert a prevenir l'agent avant qu'il ne soit enferme dehors : sans ce
     * decompte, il decouvrait le blocage en le declenchant.</p>
     *
     * @return 0 des que le compte est bloque
     */
    int remainingAttempts(String username);
}
