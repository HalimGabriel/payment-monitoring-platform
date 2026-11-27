package com.gabrielhalim.paymonitor.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import com.gabrielhalim.paymonitor.TestcontainersConfiguration;
import com.gabrielhalim.paymonitor.payment.dto.RegisterPaymentRequest;
import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.repository.PaymentStatusHistoryRepository;
import com.gabrielhalim.paymonitor.payment.repository.PaymentTransactionRepository;
import com.gabrielhalim.paymonitor.payment.service.PaymentService;

/**
 * Reads /actuator/prometheus over real HTTP, exactly as Prometheus will.
 * Counters are cumulative and the Spring context is shared between test classes,
 * so assertions compare values before and after instead of expecting absolute numbers.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class MetricsIntegrationTest {

    private static final String PAYFAST = "provider=\"PAYFAST\"";

    @Value("${local.server.port}")
    int port;

    @Autowired
    PaymentService service;

    @Autowired
    TransactionTemplate tx;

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

    private String scrape() {
        return client.get().uri("/actuator/prometheus").accept(MediaType.TEXT_PLAIN).retrieve().body(String.class);
    }

    /** Sum of the samples of one metric whose label set contains every given fragment. */
    private double value(String metric, String... labelFragments) {
        return scrape().lines()
                .filter(line -> line.startsWith(metric + "{"))
                .filter(line -> Arrays.stream(labelFragments).allMatch(line::contains))
                .mapToDouble(line -> Double.parseDouble(line.substring(line.lastIndexOf(' ') + 1)))
                .sum();
    }

    private UUID register(String key) {
        return service.register(
                        new RegisterPaymentRequest(new BigDecimal("150.00"), "BRL", PaymentMethod.PIX, "PAYFAST"), key)
                .payment().id();
    }

    @Test
    void exposesJvmApplicationAndPaymentMetrics() {
        String body = scrape();

        assertThat(body).contains("jvm_memory_used_bytes");
        assertThat(body).contains("application=\"payment-monitor\"");
        for (String provider : new String[] { "PAYFAST", "PAYSAFE", "QUICKPAY" }) {
            assertThat(body).contains("payments_registered_total{")
                    .contains("provider=\"" + provider + "\"");
        }
        assertThat(body).contains("payments_in_flight{").contains("status=\"PENDING\"");
        assertThat(body).contains("payments_processing_duration_seconds_bucket{");
    }

    @Test
    void registrationAndCompletionAreCountedAndTimed() {
        double registeredBefore = value("payments_registered_total", PAYFAST, "method=\"PIX\"");
        double approvedBefore = value("payments_completed_total", PAYFAST, "status=\"APPROVED\"");
        double timedBefore = value("payments_processing_duration_seconds_count", PAYFAST, "status=\"APPROVED\"");

        UUID id = register("metrics-1");
        assertThat(value("payments_registered_total", PAYFAST, "method=\"PIX\"") - registeredBefore).isEqualTo(1.0);

        service.updateStatus(id, PaymentStatus.PROCESSING, null, null);
        assertThat(value("payments_completed_total", PAYFAST, "status=\"APPROVED\"")).isEqualTo(approvedBefore);

        service.updateStatus(id, PaymentStatus.APPROVED, null, null);
        assertThat(value("payments_completed_total", PAYFAST, "status=\"APPROVED\"") - approvedBefore)
                .isEqualTo(1.0);
        assertThat(value("payments_processing_duration_seconds_count", PAYFAST, "status=\"APPROVED\"") - timedBefore)
                .isEqualTo(1.0);
    }

    @Test
    void aTransitionRolledBackByTheDatabaseIsNeverCounted() {
        UUID id = register("metrics-2");
        service.updateStatus(id, PaymentStatus.PROCESSING, null, null);
        double approvedBefore = value("payments_completed_total", PAYFAST, "status=\"APPROVED\"");

        // The service call joins this outer transaction and publishes its event, then everything is rolled back.
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            service.updateStatus(id, PaymentStatus.APPROVED, null, null);
            throw new IllegalStateException("force rollback");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(service.get(id).status()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(value("payments_completed_total", PAYFAST, "status=\"APPROVED\"")).isEqualTo(approvedBefore);

        // Once it really commits, it is counted exactly once.
        service.updateStatus(id, PaymentStatus.APPROVED, null, null);
        assertThat(value("payments_completed_total", PAYFAST, "status=\"APPROVED\"") - approvedBefore)
                .isEqualTo(1.0);
    }
}