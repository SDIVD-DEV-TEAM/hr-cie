package com.cie.hr.common.security.service;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.TimeUnit;

/**
 * Limite les demandes de code de reinitialisation du mot de passe a
 * {@value #MAXIMUM_REQUESTS_PER_DAY} par adresse et par jour calendaire.
 * Le compteur vit en memoire : un redemarrage du serveur le remet a zero.
 */
@Service
public class PasswordResetRequestLimiter {
    public static final int MAXIMUM_REQUESTS_PER_DAY = 10;
    private static final ZoneId ZONE = ZoneId.of("UTC");

    // Cle « e-mail|jour » : le compteur repart de zero chaque jour.
    private final Cache<String, Integer> requestCache = CacheBuilder.newBuilder()
            .expireAfterWrite(1, TimeUnit.DAYS)
            .build();

    /** Compte une demande ; renvoie false si la limite du jour est deja atteinte. */
    public synchronized boolean tryConsume(String email) {
        String key = email + "|" + LocalDate.now(ZONE);
        Integer count = requestCache.getIfPresent(key);
        int current = count == null ? 0 : count;
        if (current >= MAXIMUM_REQUESTS_PER_DAY) {
            return false;
        }
        requestCache.put(key, current + 1);
        return true;
    }
}
