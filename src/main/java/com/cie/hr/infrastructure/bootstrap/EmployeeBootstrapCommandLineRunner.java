package com.cie.hr.infrastructure.bootstrap;

import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.cie.hr.common.event.CreateEmployeeEvent;
import com.cie.hr.common.event.publish.CreateEmployeeRequestMessagePublisher;
import com.cie.hr.infrastructure.entity.EmployeeEntity;
import com.cie.hr.infrastructure.entity.JobEntity;
import com.cie.hr.infrastructure.mapper.EmployeeMapper;
import com.cie.hr.infrastructure.repository.EmployeeJpaRepository;
import com.cie.hr.infrastructure.repository.JobJpaRepository;
import com.cie.hr.infrastructure.repository.ProfileJpaRepository;
import com.fasterxml.uuid.Generators;

@Order(8)
@Component
public class EmployeeBootstrapCommandLineRunner implements CommandLineRunner {

    private final EmployeeJpaRepository employeeJpaRepository;
    private final ProfileJpaRepository profileJpaRepository;
    private final JobJpaRepository jobJpaRepository;
    private final CreateEmployeeRequestMessagePublisher createEmployeeRequestMessagePublisher;

    public EmployeeBootstrapCommandLineRunner(EmployeeJpaRepository employeeJpaRepository, ProfileJpaRepository profileJpaRepository, JobJpaRepository jobJpaRepository, CreateEmployeeRequestMessagePublisher createEmployeeRequestMessagePublisher) {
        this.employeeJpaRepository = employeeJpaRepository;
        this.profileJpaRepository = profileJpaRepository;
        this.jobJpaRepository = jobJpaRepository;
        this.createEmployeeRequestMessagePublisher = createEmployeeRequestMessagePublisher;
    }

    @Override
    public void run(String... args) throws Exception {
        // Création des employés RH
        var profileRH = profileJpaRepository.findFirstByCode("RH");
        if (profileRH.isPresent()) {
            // Employé RH 1: Raymond Ano
            //
            // Le compte est reconnu a son ADRESSE, et non plus a son matricule.
            //
            // L'amorcage cherchait le matricule « 0000 ». Un gestionnaire RH
            // ayant renomme ce matricule — le formulaire des employes en exige
            // sept —, le compte est devenu invisible a ses propres yeux : au
            // redemarrage suivant, l'amorcage n'a plus rien trouve et a cree un
            // SECOND compte portant la meme adresse. L'authentification, qui
            // identifie par l'adresse, a cesse de fonctionner pour les deux :
            // « Query did not return a unique result: 2 results were returned ».
            //
            // L'adresse est l'identite reelle d'un compte ici : c'est par elle
            // qu'on se connecte, et c'est elle que le code refuse de voir en
            // double. L'amorcage s'y fie desormais, et le matricule redevient
            // une donnee comme une autre, librement modifiable.
            var checkEmployeeRH1 = employeeJpaRepository
                    .findByEmailAndDeletedFalse("staffdctd@gmail.com");
            if (checkEmployeeRH1.isEmpty()) {
                var employee1 = EmployeeEntity.builder()
                        .profile(profileRH.get())
                        .email("staffdctd@gmail.com")
                        .firstname("Raymond")
                        .lastname("Ano")
                        .employeeNumber("0000")
                        .accessLevel(1)
                        .active(true)
                        .isNotLocked(true)
                        .isFirstConnect(true).build();
                employee1.setId(Generators.timeBasedEpochGenerator().generate());

                System.out.println("------ BOOTSTRAP Employee RH: Raymond Ano");
                employeeJpaRepository.save(employee1);
                var event1 = new CreateEmployeeEvent(EmployeeMapper.toEmployeeDomain(employee1), ZonedDateTime.now(ZoneId.of("UTC")));
                createEmployeeRequestMessagePublisher.publish(event1);
            } else {
                System.out.println("------ L'employé RH Raymond Ano existe déjà");
            }

            // Employé RH 2: AGOUA JEAN ABEL (désactivé)
            // var checkEmployeeRH2 = employeeJpaRepository.findFirstByEmployeeNumber("022742V");
            // if (checkEmployeeRH2.isEmpty()) {
            //     var employee2 = EmployeeEntity.builder()
            //             .profile(profileRH.get())
            //             .email("jagoua@cie.ci")
            //             .firstname("JEAN ABEL")
            //             .lastname("AGOUA")
            //             .employeeNumber("022742V")
            //             .accessLevel(1)
            //             .active(true)
            //             .isNotLocked(true)
            //             .isFirstConnect(true).build();
            //     employee2.setId(Generators.timeBasedEpochGenerator().generate());

            //     System.out.println("------ BOOTSTRAP Employee RH: AGOUA JEAN ABEL");
            //     employeeJpaRepository.save(employee2);
            //     var event2 = new CreateEmployeeEvent(EmployeeMapper.toEmployeeDomain(employee2), ZonedDateTime.now(ZoneId.of("UTC")));
            //     createEmployeeRequestMessagePublisher.publish(event2);
            // } else {
            //     System.out.println("------ L'employé RH AGOUA JEAN ABEL existe déjà");
            // }

            // Employé RH 3: ADOUAKOUA KROU ESTELLE (désactivé)
            // var checkEmployeeRH3 = employeeJpaRepository.findFirstByEmployeeNumber("020201H");
            // if (checkEmployeeRH3.isEmpty()) {
            //     var employee3 = EmployeeEntity.builder()
            //             .profile(profileRH.get())
            //             .email("eadouakoua@cie.ci")
            //             .firstname("KROU ESTELLE")
            //             .lastname("ADOUAKOUA")
            //             .employeeNumber("020201H")
            //             .accessLevel(1)
            //             .active(true)
            //             .isNotLocked(true)
            //             .isFirstConnect(true).build();
            //     employee3.setId(Generators.timeBasedEpochGenerator().generate());

            //     System.out.println("------ BOOTSTRAP Employee RH: ADOUAKOUA KROU ESTELLE");
            //     employeeJpaRepository.save(employee3);
            //     var event3 = new CreateEmployeeEvent(EmployeeMapper.toEmployeeDomain(employee3), ZonedDateTime.now(ZoneId.of("UTC")));
            //     createEmployeeRequestMessagePublisher.publish(event3);
            // } else {
            //     System.out.println("------ L'employé RH ADOUAKOUA KROU ESTELLE existe déjà");
            // }
        }

        var checkEmployeeDG = jobJpaRepository.findByCode("DG");
        if (checkEmployeeDG.isPresent()) {
            JobEntity jobDG = checkEmployeeDG.get();
            if (jobDG.getEmployee() == null) {
                // Vérifier si l'employé DG existe déjà — par son ADRESSE.
                //
                // Le repère était ici aussi le matricule, « 0001 ». Le même
                // piège s'y tend : renommer ce matricule depuis le formulaire
                // des employés rendrait le Directeur Général invisible à
                // l'amorçage, qui en créerait un second portant la même
                // adresse — et plus personne ne pourrait se connecter avec.
                var existingDG = employeeJpaRepository
                        .findByEmailAndDeletedFalse("info@dctd-cie.com");
                if (existingDG.isPresent()) {
                    // Vérifier si cet employé n'est pas déjà affecté à un autre poste
                    var existingJob = jobJpaRepository.findByEmployeeId(existingDG.get().getId());
                    if (existingJob.isPresent()) {
                        System.out.println("------ L'employé DG (0001) est déjà affecté au poste " + existingJob.get().getCode());
                    } else {
                        // Affecter l'employé existant au poste DG
                        jobDG.setEmployee(existingDG.get());
                        jobJpaRepository.save(jobDG);
                        System.out.println("------ Employé DG existant affecté au poste DG");
                    }
                } else {
                    var profile = profileJpaRepository.findFirstByCode("USR");
                    if (profile.isPresent()) {
                        var employeeDG = EmployeeEntity.builder()
                                .profile(profile.get())
                                .email("info@dctd-cie.com")
                                .firstname("Jean-Christian")
                                .lastname("Turkson")
                                .employeeNumber("0001")
                                .accessLevel(null)
                                .active(true)
                                .isNotLocked(true)
                                .isFirstConnect(true).build();
                        employeeDG.setId(Generators.timeBasedEpochGenerator().generate());

                        System.out.println("------ BOOTSTRAP Employee DG");
                        employeeJpaRepository.save(employeeDG);

                        jobDG.setEmployee(employeeDG);
                        jobJpaRepository.save(jobDG);

                        var event = new CreateEmployeeEvent(EmployeeMapper.toEmployeeDomain(employeeDG), ZonedDateTime.now(ZoneId.of("UTC")));
                        createEmployeeRequestMessagePublisher.publish(event);
                    }
                }
            } else {
                System.out.println("------ Le poste de DG est déjà occupé par un employée");
            }

        } else {
            System.out.println("------ Il existe déjà un employée DG");
        }
    }
}
