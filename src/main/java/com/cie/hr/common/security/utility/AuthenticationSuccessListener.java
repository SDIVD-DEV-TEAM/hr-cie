package com.cie.hr.common.security.utility;

import com.cie.hr.common.security.service.LoginAttemptService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationListener;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;

/**
 * Remet le compteur de tentatives a zero des qu'une connexion aboutit.
 *
 * <p>Le pendant de {@link AuthenticationFailureListener}, qui l'incremente.
 * Sans cet ecouteur, le compteur ne s'effacait que tout seul, quatre heures
 * apres le dernier echec : trois mots de passe faux le matin, une connexion
 * reussie, puis deux faux l'apres-midi suffisaient a bloquer le compte. Cinq
 * echecs cumules, alors que l'agent avait prouve entre-temps qu'il connaissait
 * son mot de passe.</p>
 *
 * <p>L'evenement n'est publie que par un vrai appel a
 * {@code authenticationManager.authenticate(...)}, c'est-a-dire la connexion.
 * Le filtre JWT, lui, pose l'authentification directement dans le contexte :
 * les requetes ordinaires ne declenchent rien ici.</p>
 */
@Component
public class AuthenticationSuccessListener implements ApplicationListener<AuthenticationSuccessEvent> {
    private static final Logger LOGGER = LoggerFactory.getLogger(AuthenticationSuccessListener.class);

    private final LoginAttemptService loginAttemptService;

    public AuthenticationSuccessListener(LoginAttemptService loginAttemptService) {
        this.loginAttemptService = loginAttemptService;
    }

    @Override
    public void onApplicationEvent(@NonNull AuthenticationSuccessEvent event) {
        String username = event.getAuthentication().getName();
        if (username == null || username.isBlank()) {
            return;
        }
        loginAttemptService.evictUserFromLoginAttemptCache(username);
        LOGGER.info("Connexion reussie : compteur de tentatives remis a zero pour {}", username);
    }
}
