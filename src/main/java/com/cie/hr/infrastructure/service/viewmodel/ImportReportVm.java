package com.cie.hr.infrastructure.service.viewmodel;

import java.util.List;

/**
 * Compte rendu d'un import (organisations, employes ou postes).
 *
 * <p>Le meme compte rendu sert a l'analyse, avant tout enregistrement, et a
 * l'import lui-meme : {@code applied} dit lequel des deux. Un fichier qui
 * contient la moindre erreur n'est jamais enregistre.</p>
 *
 * @param type        organisations, employes ou postes
 * @param applied     vrai si les donnees ont ete enregistrees
 * @param totalRows   lignes lues dans le fichier
 * @param created     elements qui seront (ou ont ete) crees
 * @param updated     elements existants modifies
 * @param unchanged   elements existants identiques au fichier
 * @param deactivated agents desactives car absents du fichier
 * @param errors      lignes bloquantes : rien n'est enregistre tant qu'il en reste
 * @param warnings    points a verifier, qui n'empechent pas l'import
 * @param details     liste lisible des changements (creations, desactivations…)
 */
public record ImportReportVm(
        String type,
        boolean applied,
        int totalRows,
        int created,
        int updated,
        int unchanged,
        int deactivated,
        List<Line> errors,
        List<Line> warnings,
        List<String> details
) {
    /** Un message rattache a une ligne du fichier (0 : le fichier entier). */
    public record Line(int row, String message) {
    }
}
