package com.cie.hr.infrastructure.adapter;

import com.cie.hr.common.adapter.response.HttpResponse;
import com.cie.hr.common.exception.ApplicationException;
import com.cie.hr.common.security.model.CustomUser;
import com.cie.hr.common.security.port.LoginAttemptChecker;
import com.cie.hr.domain.entity.Employee;
import com.cie.hr.domain.entity.EmployeeDomain;
import com.cie.hr.domain.port.EmployeeRepositoryPort;
import com.cie.hr.infrastructure.entity.EmployeeEntity;
import com.cie.hr.infrastructure.mapper.EmployeeMapper;
import com.cie.hr.infrastructure.repository.EmployeeJpaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.cie.hr.common.constant.Constant.FOUND_USER_BY_USERNAME;
import static com.cie.hr.common.constant.Constant.NO_USER_FOUND_BY_USERNAME;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

/**
 * @author Koty BLEU
 * @created 01/05/2023
 * @project hr
 */
@Transactional
@Service
@Qualifier("userDetailsService")
public class EmployeeRepositoryAdapter implements EmployeeRepositoryPort, UserDetailsService {

    private final Logger LOGGER = LoggerFactory.getLogger(getClass());

    private final EmployeeJpaRepository employeeJpaRepository;

    private final HttpServletResponse response;

    private final LoginAttemptChecker loginAttemptPort;

    public EmployeeRepositoryAdapter(EmployeeJpaRepository employeeJpaRepository, HttpServletResponse response, LoginAttemptChecker loginAttemptPort) {
        this.employeeJpaRepository = employeeJpaRepository;
        this.response = response;
        this.loginAttemptPort = loginAttemptPort;
    }

    @Override
    public void save(EmployeeDomain employeeDomain) {
        EmployeeEntity employeeEntity = EmployeeMapper.toEmployeeEntity(employeeDomain);
        this.employeeJpaRepository.save(employeeEntity);
    }

    @Override
    public Optional<EmployeeDomain> findById(UUID employeeId) {
        var employeeEntity = this.employeeJpaRepository.findById(employeeId);
        return employeeEntity.map(EmployeeMapper::toEmployeeDomain);
    }

    @Override
    public void updateAndSave(EmployeeDomain domain) {
        int retries = 3;
        while (retries > 0) {
            try {
                EmployeeEntity employeeEntity = employeeJpaRepository.findByIdForWrite(domain.id()).orElseThrow(() -> new ApplicationException("Cet employé n'existe pas"));
                EmployeeMapper.updateAndSave(domain, employeeEntity);
                employeeJpaRepository.save(employeeEntity);
                break;
            } catch (CannotAcquireLockException e) {
                retries--;
                if (retries == 0) {
                    LOGGER.error("Cannot update employee after 3 retries", e);
                    throw e;
                }
            } catch (Exception e) {
                LOGGER.error("Error while updating employee", e);
                throw e;
            }
        }
    }

    @Override
    public void saveAll(List<EmployeeDomain> entities) {
        List<EmployeeEntity> employeeEntities;
        employeeEntities = entities.stream().map(EmployeeMapper::toEmployeeEntity).toList();
        this.employeeJpaRepository.saveAll(employeeEntities);
    }

    @Override
    public Optional<EmployeeDomain> findByEmail(String email) {
        var employeeEntity = this.employeeJpaRepository.findByEmailAndDeletedFalse(email);
        return employeeEntity.map(EmployeeMapper::toEmployeeDomain);
    }

    @Override
    public Optional<EmployeeDomain> findDeactivatedByEmail(String email) {
        return this.employeeJpaRepository.findFirstByEmailAndDeletedTrueOrderByCreatedDesc(email)
                .map(EmployeeMapper::toEmployeeDomain);
    }

    @Override
    public Optional<Boolean> existsById(UUID id) {
        return Optional.of(employeeJpaRepository.existsById(id));
    }

    @Override
    public Optional<EmployeeDomain> findByEmployeeNumber(String employeeNumber) {
        return this.employeeJpaRepository.findFirstByEmployeeNumber(employeeNumber).map(EmployeeMapper::toEmployeeDomain);
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        var employeeEntity = this.employeeJpaRepository.findByEmailAndDeletedFalse(username);
        // Un compte desactive peut encore se connecter, en consultation seule :
        // le jeton qu'il recoit ne lui ouvre que ses propres fiches.
        if (employeeEntity.isEmpty()) {
            employeeEntity = this.employeeJpaRepository.findFirstByEmailAndDeletedTrueOrderByCreatedDesc(username);
        }
        if (employeeEntity.isEmpty()) {
            LOGGER.error(NO_USER_FOUND_BY_USERNAME + "{}", username);
            throw new UsernameNotFoundException(NO_USER_FOUND_BY_USERNAME + username);
        } else {
            // Le compteur en memoire ne dit que les echecs recents : il s'efface
            // au bout de quatre heures, et le redemarrage du serveur le perd.
            // Le drapeau en base, lui, tient jusqu'au deblocage par la DRH. Sans
            // le lire ici, un compte verrouille depuis la veille recevait
            // « Login ou mot de passe incorrect » : l'agent cherchait une faute
            // de frappe au lieu d'appeler la DRH.
            boolean verrouilleEnBase = Boolean.FALSE.equals(employeeEntity.get().getIsNotLocked());
            if (loginAttemptPort.isBlocked(username) || verrouilleEnBase) {
                HttpResponse httpResponse = new HttpResponse(UNAUTHORIZED.value(), UNAUTHORIZED, UNAUTHORIZED.getReasonPhrase().toUpperCase(), "Votre compte est bloqué. Contactez les Ressources Humaines pour le faire rouvrir.");
                response.setContentType(APPLICATION_JSON_VALUE);
                response.setStatus(UNAUTHORIZED.value());
                OutputStream outputStream;
                try {
                    outputStream = response.getOutputStream();
                    ObjectMapper mapper = new ObjectMapper();
                    mapper.writeValue(outputStream, httpResponse);
                    outputStream.flush();
                } catch (IOException e) {
                    throw new ApplicationException(e.getMessage());
                }
            }

            Employee employee = EmployeeMapper.toEmployeeDomain(employeeEntity.get());
            CustomUser customPrincipal = new CustomUser(employee);
            validateLoginAttempt(employeeEntity.get());
            employeeJpaRepository.save(employeeEntity.get());

            LOGGER.info(FOUND_USER_BY_USERNAME + "{}", username);
            return customPrincipal;
        }

    }

    private void validateLoginAttempt(EmployeeEntity employeeEntity) {
        if (Boolean.TRUE.equals(employeeEntity.getIsNotLocked())) {
            employeeEntity.setIsNotLocked(!loginAttemptPort.hasExceededMaxAttempts(employeeEntity.getEmail()));
        } else {
            loginAttemptPort.evictUserFromLoginAttemptCache(employeeEntity.getEmail());
        }
    }
}
