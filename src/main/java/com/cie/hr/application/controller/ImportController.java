package com.cie.hr.application.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.cie.hr.common.adapter.BaseResponseEntity;
import com.cie.hr.common.adapter.HandleRequestResponse;
import com.cie.hr.common.scheduler.ScheduledTasks;
import com.cie.hr.infrastructure.service.ImportService;
import com.cie.hr.infrastructure.service.viewmodel.ImportReportVm;

import io.swagger.v3.oas.annotations.Operation;

/**
 * Import des organisations, des employes et des postes.
 *
 * <p>{@code type} vaut {@code organizations}, {@code employees} ou
 * {@code jobs}. Sans {@code apply}, le fichier est seulement analyse.</p>
 */
@RestController
@RequestMapping("/api/import")
public class ImportController {

    private final ImportService importService;
    private final ScheduledTasks scheduledTasks;
    private final HandleRequestResponse handleRequestResponse;
    private final Logger LOGGER = LoggerFactory.getLogger(getClass());

    public ImportController(ImportService importService, ScheduledTasks scheduledTasks,
                            HandleRequestResponse handleRequestResponse) {
        this.importService = importService;
        this.scheduledTasks = scheduledTasks;
        this.handleRequestResponse = handleRequestResponse;
    }

    @GetMapping("/{type}/template")
    @Operation(description = "Modele Excel a remplir pour un import")
    public ResponseEntity<byte[]> template(@PathVariable("type") String type) {
        byte[] data = importService.template(type);
        HttpHeaders headers = new HttpHeaders();
        headers.add("Content-Disposition", "attachment; filename=modele_import_" + type + ".xlsx");
        return ResponseEntity.ok().headers(headers).contentType(MediaType.APPLICATION_OCTET_STREAM).body(data);
    }

    @PostMapping("/{type}")
    @Operation(description = "Analyse (apply=false) ou importe (apply=true) un fichier Excel")
    public ResponseEntity<BaseResponseEntity<Object>> run(
            @PathVariable("type") String type,
            @RequestParam("file") MultipartFile file,
            @RequestParam(name = "apply", defaultValue = "false") boolean apply,
            @RequestParam(name = "deactivateMissing", defaultValue = "true") boolean deactivateMissing) {
        return handleRequestResponse.handleRequest(() -> {
            ImportReportVm report = importService.run(type, file, apply, deactivateMissing);
            // Apres un import de postes : les fiches manquantes de la campagne
            // en cours sont creees tout de suite, sans attendre la nuit.
            if (report.applied() && ImportService.JOBS.equals(type)) {
                try {
                    scheduledTasks.scheduleTaskForMissingScorecards();
                } catch (Exception e) {
                    LOGGER.error("Création des fiches manquantes impossible après l'import", e);
                }
            }
            return report;
        });
    }
}
