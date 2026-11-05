package com.cie.hr.domain.port;

/** Historique des postes occupes par chaque employe. */
public interface JobHistoryPort {

    /**
     * Aligne l'historique sur les postes tels qu'ils sont occupes maintenant :
     * ferme les periodes terminees, ouvre les nouvelles.
     */
    void sync();
}
