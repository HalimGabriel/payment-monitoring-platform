package com.gabrielhalim.paymonitor.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.FilterChain;

class RequestIdFilterTest {

    private static final String UUID_FORMAT =
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    private final RequestIdFilter filter = new RequestIdFilter();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final AtomicReference<String> idSeenByTheChain = new AtomicReference<>();
    private final FilterChain chain = (req, res) -> idSeenByTheChain.set(MDC.get(RequestIdFilter.MDC_KEY));

    @Test
    void generatesAnIdWhenTheCallerSendsNone() throws Exception {
        filter.doFilter(request, response, chain);

        String id = response.getHeader(RequestIdFilter.HEADER);
        assertThat(id).matches(UUID_FORMAT);
        assertThat(idSeenByTheChain.get()).isEqualTo(id);
    }

    @Test
    void reusesAValidIdSentByTheCaller() throws Exception {
        request.addHeader(RequestIdFilter.HEADER, "trace-123.abc_X");

        filter.doFilter(request, response, chain);

        assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo("trace-123.abc_X");
        assertThat(idSeenByTheChain.get()).isEqualTo("trace-123.abc_X");
    }

    @Test
    void replacesAnUnsafeIdInsteadOfWritingItToTheLogs() throws Exception {
        request.addHeader(RequestIdFilter.HEADER, "evil id\r\nSET-COOKIE: x");

        filter.doFilter(request, response, chain);

        assertThat(response.getHeader(RequestIdFilter.HEADER)).matches(UUID_FORMAT);
        assertThat(idSeenByTheChain.get()).matches(UUID_FORMAT);
    }

    @Test
    void clearsTheLoggingContextAfterTheRequest() throws Exception {
        filter.doFilter(request, response, chain);

        assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
    }
}