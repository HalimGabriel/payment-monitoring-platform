package com.gabrielhalim.paymonitor.payment.controller;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.gabrielhalim.paymonitor.common.dto.PageResponse;
import com.gabrielhalim.paymonitor.common.exception.InvalidRequestException;
import com.gabrielhalim.paymonitor.payment.dto.PaymentResponse;
import com.gabrielhalim.paymonitor.payment.dto.PaymentStatsResponse;
import com.gabrielhalim.paymonitor.payment.dto.RegisterPaymentRequest;
import com.gabrielhalim.paymonitor.payment.dto.UpdatePaymentStatusRequest;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.service.PaymentQueryService;
import com.gabrielhalim.paymonitor.payment.service.PaymentService;
import com.gabrielhalim.paymonitor.payment.service.RegistrationResult;

import jakarta.validation.Valid;

/** HTTP adapter for payments. Contains no business rules: it translates HTTP to service calls. */
@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 100;

    private final PaymentService paymentService;
    private final PaymentQueryService queryService;

    public PaymentController(PaymentService paymentService, PaymentQueryService queryService) {
        this.paymentService = paymentService;
        this.queryService = queryService;
    }

    /** 201 when a payment is created, 200 when an earlier identical request is replayed. */
    @PostMapping
    public ResponseEntity<PaymentResponse> register(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody RegisterPaymentRequest request) {

        RegistrationResult result = paymentService.register(request, validKey(idempotencyKey));
        PaymentResponse body = result.payment();

        if (result.created()) {
            URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                    .path("/{id}").buildAndExpand(body.id()).toUri();
            return ResponseEntity.created(location).body(body);
        }
        return ResponseEntity.ok(body);
    }

    @GetMapping("/{id}")
    public PaymentResponse get(@PathVariable UUID id) {
        return paymentService.get(id);
    }

    @GetMapping
    public PageResponse<PaymentResponse> list(
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) String provider,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {

        return queryService.list(status, provider, from, to, pageable);
    }

    @GetMapping("/stats")
    public PaymentStatsResponse stats(
            @RequestParam(required = false) String provider,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {

        return queryService.stats(provider, from, to);
    }

    @PatchMapping("/{id}/status")
    public PaymentResponse updateStatus(@PathVariable UUID id,
                                        @Valid @RequestBody UpdatePaymentStatusRequest request) {

        return paymentService.updateStatus(id, request.status(), request.errorCode(), request.errorMessage());
    }

    private static String validKey(String key) {
        if (key == null || key.isBlank() || key.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new InvalidRequestException(
                    "Idempotency-Key header must have between 1 and %d characters".formatted(MAX_IDEMPOTENCY_KEY_LENGTH));
        }
        return key.trim();
    }
}