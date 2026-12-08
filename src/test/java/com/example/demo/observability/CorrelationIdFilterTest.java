package com.example.demo.observability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import jakarta.servlet.ServletException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {
    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.remove(CorrelationIdFilter.MDC_KEY);
    }

    @Test
    void generatesAnIdAndRestoresExistingMdcEvenOnFailure() {
        MDC.put(CorrelationIdFilter.MDC_KEY, "previous");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdFilter.HEADER, "untrusted-client-value");
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThrows(ServletException.class, () -> filter.doFilter(request, response, (req, res) -> {
            String id = MDC.get(CorrelationIdFilter.MDC_KEY);
            assertEquals(id, response.getHeader(CorrelationIdFilter.HEADER));
            assertNotEquals("untrusted-client-value", id);
            assertEquals(id, UUID.fromString(id).toString());
            throw new ServletException("test");
        }));
        assertEquals("previous", MDC.get(CorrelationIdFilter.MDC_KEY));
    }

    @Test
    void removesMdcWhenThereWasNoPreviousValue() throws Exception {
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(),
                (request, response) -> { });
        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY));
    }
}
