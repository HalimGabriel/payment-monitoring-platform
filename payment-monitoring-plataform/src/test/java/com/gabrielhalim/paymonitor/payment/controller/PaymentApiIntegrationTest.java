package com.gabrielhalim.paymonitor.payment.controller;

import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.APPROVED;
import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.PENDING;
import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.PROCESSING;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import com.gabrielhalim.paymonitor.TestcontainersConfiguration;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatusHistory;
import com.gabrielhalim.paymonitor.payment.repository.PaymentStatusHistoryRepository;
import com.gabrielhalim.paymonitor.payment.repository.PaymentTransactionRepository;

/**
 * Exercises the payment API over real HTTP against the full application and a real PostgreSQL.
 * RestClient.exchange() is used because, unlike retrieve(), it does not throw on 4xx/5xx responses.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class PaymentApiIntegrationTest {

    private static final String PAYMENTS = "/api/v1/payments";
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT =
            new ParameterizedTypeReference<>() {
            };

    @Value("${local.server.port}")
    int port;

    @Autowired
    PaymentTransactionRepository payments;

    @Autowired
    PaymentStatusHistoryRepository history;

    RestClient client;

    @BeforeEach
    void setUp() {
        history.deleteAll();
        payments.deleteAll();
        client = RestClient.create("http://localhost:" + port);
    }

    // ---------------------------------------------------------------- registration

    @Test
    void registerReturns201WithLocationAndPendingPayment() {
        Reply reply = post("key-1", paymentJson("150.00", "PAYFAST"));

        assertThat(reply.code()).isEqualTo(201);
        assertThat(reply.headers().getLocation()).isNotNull();
        assertThat(reply.headers().getLocation().getPath()).endsWith(PAYMENTS + "/" + reply.text("id"));
        assertThat(reply.text("status")).isEqualTo("PENDING");
        assertThat(reply.text("provider")).isEqualTo("PAYFAST");
        assertThat(reply.body().get("completedAt")).isNull();
    }

    @Test
    void replayReturns200AndAnIdenticalBody() {
        Reply first = post("key-1", paymentJson("150.00", "PAYFAST"));
        Reply second = post("key-1", paymentJson("150.00", "PAYFAST"));

        assertThat(second.code()).isEqualTo(200);
        // The first response comes from memory and the second from the database:
        // they must be indistinguishable (same amount scale, same timestamp precision).
        assertThat(second.body()).isEqualTo(first.body());
        assertThat(payments.count()).isEqualTo(1);
    }

    @Test
    void sameKeyWithDifferentContentReturns409() {
        post("key-1", paymentJson("150.00", "PAYFAST"));

        Reply reply = post("key-1", paymentJson("999.00", "PAYFAST"));

        assertThat(reply.code()).isEqualTo(409);
        assertThat(reply.text("title")).isEqualTo("Idempotency key conflict");
        assertThat(payments.count()).isEqualTo(1);
    }

    @Test
    void missingIdempotencyKeyReturns400() {
        Reply reply = post(null, paymentJson("150.00", "PAYFAST"));

        assertThat(reply.code()).isEqualTo(400);
        assertThat(payments.count()).isZero();
    }

    @Test
    void invalidBodyReturns400WithFieldErrorsInEnglish() {
        Reply reply = post("key-1",
                "{\"amount\": -5, \"currency\": \"brl\", \"paymentMethod\": \"PIX\", \"provider\": \"PAYFAST\"}");

        assertThat(reply.code()).isEqualTo(400);
        assertThat(reply.text("title")).isEqualTo("Validation failed");

        @SuppressWarnings("unchecked")
        List<Map<String, String>> errors = (List<Map<String, String>>) reply.body().get("errors");
        List<String> fields = errors.stream().map(error -> error.get("field")).toList();
        assertThat(fields).containsExactlyInAnyOrder("amount", "currency");

        String amountMessage = errors.stream()
                .filter(error -> "amount".equals(error.get("field")))
                .map(error -> error.get("message"))
                .findFirst().orElseThrow();
        assertThat(amountMessage).isEqualTo("must be greater than 0");
        assertThat(payments.count()).isZero();
    }

    @Test
    void malformedJsonReturns400() {
        Reply reply = post("key-1", "{\"amount\": ");

        assertThat(reply.code()).isEqualTo(400);
        assertThat(payments.count()).isZero();
    }

    @Test
    void unknownProviderReturns400() {
        Reply reply = post("key-1", paymentJson("150.00", "NOPE"));

        assertThat(reply.code()).isEqualTo(400);
        assertThat(reply.text("title")).isEqualTo("Unknown provider");
    }

    // ---------------------------------------------------------------- status transitions

    @Test
    void lifecycleProducesConsistentResponsesAndOrderedHistory() {
        String id = create("key-1", "PAYFAST", "150.00");

        advance(id, "PROCESSING");
        Reply approved = patchStatus(id, status("APPROVED"));

        assertThat(approved.code()).isEqualTo(200);
        assertThat(approved.text("status")).isEqualTo("APPROVED");
        assertThat(approved.body().get("completedAt")).isNotNull();
        assertThat(approved.body().get("processingTimeMs")).isNotNull();

        // What the update returned must match what a later read returns.
        assertThat(get(PAYMENTS + "/" + id).body()).isEqualTo(approved.body());

        List<PaymentStatus> trail = history.findByTransactionIdOrderByChangedAtAsc(UUID.fromString(id)).stream()
                .map(PaymentStatusHistory::getToStatus)
                .toList();
        assertThat(trail).containsExactly(PENDING, PROCESSING, APPROVED);
    }

    @Test
    void failedPaymentExposesErrorDetails() {
        String id = create("key-1", "PAYFAST", "150.00");
        advance(id, "PROCESSING");

        Reply failed = patchStatus(id,
                "{\"status\": \"FAILED\", \"errorCode\": \"PROVIDER_ERROR\", \"errorMessage\": \"Upstream returned 502\"}");

        assertThat(failed.code()).isEqualTo(200);
        assertThat(failed.text("status")).isEqualTo("FAILED");
        assertThat(failed.text("errorCode")).isEqualTo("PROVIDER_ERROR");
        assertThat(failed.text("errorMessage")).isEqualTo("Upstream returned 502");
    }

    @Test
    void invalidTransitionReturns409AndChangesNothing() {
        String id = create("key-1", "PAYFAST", "150.00");

        Reply reply = patchStatus(id, status("APPROVED"));

        assertThat(reply.code()).isEqualTo(409);
        assertThat(reply.text("title")).isEqualTo("Invalid status transition");
        assertThat(get(PAYMENTS + "/" + id).text("status")).isEqualTo("PENDING");
        assertThat(history.count()).isEqualTo(1);
    }

    @Test
    void terminalPaymentRejectsFurtherChanges() {
        String id = create("key-1", "PAYFAST", "150.00");
        advance(id, "PROCESSING", "APPROVED");

        Reply reply = patchStatus(id,
                "{\"status\": \"FAILED\", \"errorCode\": \"X\", \"errorMessage\": \"late failure\"}");

        assertThat(reply.code()).isEqualTo(409);
        Reply current = get(PAYMENTS + "/" + id);
        assertThat(current.text("status")).isEqualTo("APPROVED");
        assertThat(current.body().get("errorCode")).isNull();
    }

    @Test
    void invalidStatusUpdateBodiesReturn400() {
        String id = create("key-1", "PAYFAST", "150.00");

        assertThat(patchStatus(id, "{}").code()).isEqualTo(400);
        assertThat(patchStatus(id, status("FLYING")).code()).isEqualTo(400);
        assertThat(get(PAYMENTS + "/" + id).text("status")).isEqualTo("PENDING");
    }

    @Test
    void unknownPaymentReturns404() {
        Reply reply = get(PAYMENTS + "/00000000-0000-0000-0000-000000000000");

        assertThat(reply.code()).isEqualTo(404);
        assertThat(reply.text("title")).isEqualTo("Payment not found");
    }

    @Test
    void malformedIdReturns400() {
        assertThat(get(PAYMENTS + "/not-a-uuid").code()).isEqualTo(400);
    }

    // ---------------------------------------------------------------- listing

    @Test
    void listFiltersCombineAndNormalizeTheProvider() {
        String approved = create("k1", "PAYFAST", "10.00");
        advance(approved, "PROCESSING", "APPROVED");
        String failed = create("k2", "PAYFAST", "20.00");
        advance(failed, "PROCESSING", "FAILED");
        create("k3", "PAYSAFE", "30.00");

        assertThat(total(get(PAYMENTS))).isEqualTo(3);
        assertThat(total(get(PAYMENTS + "?status=APPROVED"))).isEqualTo(1);
        assertThat(total(get(PAYMENTS + "?provider=payfast"))).isEqualTo(2);
        assertThat(total(get(PAYMENTS + "?provider=PAYFAST&status=FAILED"))).isEqualTo(1);
        assertThat(total(get(PAYMENTS + "?status=CANCELLED"))).isZero();
    }

    @Test
    void paginationIsOrderedAndComplete() {
        String first = create("k1", "PAYFAST", "10.00");
        String second = create("k2", "PAYFAST", "20.00");
        String third = create("k3", "PAYFAST", "30.00");

        Reply page0 = get(PAYMENTS + "?size=2&page=0&sort=createdAt,asc");
        Reply page1 = get(PAYMENTS + "?size=2&page=1&sort=createdAt,asc");

        assertThat(ids(page0)).containsExactly(first, second);
        assertThat(ids(page1)).containsExactly(third);
        assertThat(total(page0)).isEqualTo(3);
        assertThat(((Number) page0.body().get("totalPages")).intValue()).isEqualTo(2);
    }

    @Test
    void pageSizeIsCappedAt100() {
        Reply reply = get(PAYMENTS + "?size=1000");

        assertThat(reply.code()).isEqualTo(200);
        assertThat(((Number) reply.body().get("size")).intValue()).isEqualTo(100);
    }

    @Test
    void invalidQueryParametersReturn400() {
        Reply forbiddenSort = get(PAYMENTS + "?sort=idempotencyKey");
        assertThat(forbiddenSort.code()).isEqualTo(400);
        assertThat(forbiddenSort.text("title")).isEqualTo("Invalid request");

        assertThat(get(PAYMENTS + "?from=2026-11-26T10:00:00Z&to=2026-11-26T09:00:00Z").code()).isEqualTo(400);
        assertThat(get(PAYMENTS + "?status=NOT_A_STATUS").code()).isEqualTo(400);
        assertThat(get(PAYMENTS + "?from=yesterday").code()).isEqualTo(400);
        assertThat(get(PAYMENTS + "/stats?from=2026-11-26T10:00:00Z&to=2026-11-26T09:00:00Z").code())
                .isEqualTo(400);
    }

    @Test
    void dateFilterIncludesAndExcludesByCreationTime() {
        create("k1", "PAYFAST", "10.00");
        Instant now = Instant.now();

        String inFuture = PAYMENTS + "?from=" + now.plus(1, ChronoUnit.HOURS);
        String aroundNow = PAYMENTS + "?from=" + now.minus(1, ChronoUnit.HOURS)
                + "&to=" + now.plus(1, ChronoUnit.HOURS);
        String inThePast = PAYMENTS + "?to=" + now.minus(1, ChronoUnit.HOURS);

        assertThat(total(get(inFuture))).isZero();
        assertThat(total(get(aroundNow))).isEqualTo(1);
        assertThat(total(get(inThePast))).isZero();
    }

    // ---------------------------------------------------------------- statistics and health

    @Test
    void statsReflectThePaymentsOfTheWindow() {
        String a = create("k1", "PAYFAST", "10.00");
        advance(a, "PROCESSING", "APPROVED");
        String b = create("k2", "PAYFAST", "10.00");
        advance(b, "PROCESSING", "APPROVED");
        String c = create("k3", "PAYFAST", "10.00");
        advance(c, "PROCESSING", "FAILED");
        create("k4", "PAYFAST", "10.00"); // stays PENDING: must not dilute the rates
        String other = create("k5", "PAYSAFE", "10.00");
        advance(other, "PROCESSING", "APPROVED");

        Reply payfast = get(PAYMENTS + "/stats?provider=payfast");

        assertThat(payfast.code()).isEqualTo(200);
        assertThat(payfast.text("provider")).isEqualTo("PAYFAST");
        assertThat(number(payfast.body().get("total"))).isEqualTo(4);
        assertThat(number(payfast.body().get("finalized"))).isEqualTo(3);
        assertThat(((Number) payfast.body().get("failureRate")).doubleValue()).isEqualTo(0.3333);
        assertThat(((Number) payfast.body().get("successRate")).doubleValue()).isEqualTo(0.6667);
        assertThat(payfast.body().get("averageProcessingTimeMs")).isNotNull();

        @SuppressWarnings("unchecked")
        Map<String, Object> byStatus = (Map<String, Object>) payfast.body().get("byStatus");
        assertThat(number(byStatus.get("APPROVED"))).isEqualTo(2);
        assertThat(number(byStatus.get("FAILED"))).isEqualTo(1);
        assertThat(number(byStatus.get("PENDING"))).isEqualTo(1);

        assertThat(number(get(PAYMENTS + "/stats").body().get("total"))).isEqualTo(5);
    }

    @Test
    void healthEndpointIsUp() {
        Reply reply = get("/actuator/health");

        assertThat(reply.code()).isEqualTo(200);
        assertThat(reply.text("status")).isEqualTo("UP");
    }

    @Test
    void errorResponsesCarryTheRequestIdThatAlsoTravelsInTheHeader() {
        Reply reply = get(PAYMENTS + "/00000000-0000-0000-0000-000000000000");

        String headerId = reply.headers().getFirst("X-Request-Id");
        assertThat(headerId).isNotBlank();
        assertThat(reply.text("requestId")).isEqualTo(headerId);
    }

    // ---------------------------------------------------------------- helpers

    private record Reply(HttpStatusCode status, HttpHeaders headers, Map<String, Object> body) {

        int code() {
            return status.value();
        }

        String text(String key) {
            return String.valueOf(body.get(key));
        }
    }

    private Reply send(HttpMethod method, String path, String idempotencyKey, String json) {
        RestClient.RequestBodySpec spec = client.method(method).uri(path);
        if (idempotencyKey != null) {
            spec = spec.header("Idempotency-Key", idempotencyKey);
        }
        if (json != null) {
            spec = spec.contentType(MediaType.APPLICATION_JSON).body(json);
        }
        return spec.exchange((request, response) ->
                new Reply(response.getStatusCode(), response.getHeaders(), response.bodyTo(JSON_OBJECT)));
    }

    private Reply get(String path) {
        return send(HttpMethod.GET, path, null, null);
    }

    private Reply post(String idempotencyKey, String json) {
        return send(HttpMethod.POST, PAYMENTS, idempotencyKey, json);
    }

    private Reply patchStatus(String id, String json) {
        return send(HttpMethod.PATCH, PAYMENTS + "/" + id + "/status", null, json);
    }

    private static String status(String status) {
        return "{\"status\": \"%s\"}".formatted(status);
    }

    private static String paymentJson(String amount, String provider) {
        return "{\"amount\": %s, \"currency\": \"BRL\", \"paymentMethod\": \"PIX\", \"provider\": \"%s\"}"
                .formatted(amount, provider);
    }

    private String create(String idempotencyKey, String provider, String amount) {
        Reply reply = post(idempotencyKey, paymentJson(amount, provider));
        assertThat(reply.code()).isEqualTo(201);
        return reply.text("id");
    }

    private void advance(String id, String... statuses) {
        for (String next : statuses) {
            assertThat(patchStatus(id, status(next)).code()).isEqualTo(200);
        }
    }

    private static long total(Reply reply) {
        return ((Number) reply.body().get("totalElements")).longValue();
    }

    private static long number(Object value) {
        return ((Number) value).longValue();
    }

    @SuppressWarnings("unchecked")
    private static List<String> ids(Reply reply) {
        List<Map<String, Object>> content = (List<Map<String, Object>>) reply.body().get("content");
        return content.stream().map(item -> String.valueOf(item.get("id"))).toList();
    }
}