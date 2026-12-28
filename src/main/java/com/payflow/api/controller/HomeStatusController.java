package com.payflow.api.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@Tag(name = "Status", description = "Informações gerais e verificação de disponibilidade da API")
public class HomeStatusController {

    @GetMapping({"/", "/api/v1"})
    @SecurityRequirements
    @Operation(summary = "Retorna informações e versão ativa da API PayFlow")
    public ResponseEntity<Map<String, Object>> apiStatus() {
        return ResponseEntity.ok(Map.of(
                "application", "PayFlow API",
                "version", "2.0.0",
                "status", "UP",
                "features", List.of("jwt-auth", "key-lookup", "atomic-refund", "idempotency", "outbox-rabbitmq"),
                "swaggerUi", "/swagger-ui.html",
                "timestamp", Instant.now()
        ));
    }
}
