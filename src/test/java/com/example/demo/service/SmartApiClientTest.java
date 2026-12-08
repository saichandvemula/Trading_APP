package com.example.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.demo.config.AngelOneProperties;
import com.example.demo.exception.SmartApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpEntity;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.RestClientException;
import static org.mockito.Mockito.mock;

class SmartApiClientTest {
    private final RestTemplate restTemplate = mock(RestTemplate.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void reportsRejectedApiKeyInsteadOfTreatingResponseAsCandleData() throws Exception {
        JsonNode response = objectMapper.readTree(
                "{\"success\":false,\"message\":\"Invalid API Key\",\"errorCode\":\"AG8004\",\"data\":\"\"}");
        when(restTemplate.postForObject(any(String.class), any(HttpEntity.class), eq(JsonNode.class)))
                .thenReturn(response);
        SmartApiClient client = new SmartApiClient(restTemplate, properties("test-api-key"));

        SmartApiException exception = assertThrows(SmartApiException.class,
                () -> client.candleData("test-jwt", "NSE", "99926000", "ONE_MINUTE", "2026-11-25 00:00", "2026-11-30 15:30"));

        assertEquals("Angel One rejected the API key (AG8004). Check ANGEL_ONE_API_KEY.", exception.getMessage());
        assertFalse(exception.getMessage().contains("test-api-key"));
        ArgumentCaptor<HttpEntity> request = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForObject(any(String.class), request.capture(), eq(JsonNode.class));
        assertEquals("test-api-key", request.getValue().getHeaders().getFirst("X-PrivateKey"));
    }

    @Test
    void missingApiKeyFailsBeforeSendingRequest() {
        SmartApiClient client = new SmartApiClient(restTemplate, properties(""));

        SmartApiException exception = assertThrows(SmartApiException.class,
                () -> client.candleData("test-jwt", "NSE", "99926000", "ONE_MINUTE", "2026-11-25 00:00", "2026-11-30 15:30"));

        assertEquals("Angel One API key is missing. Configure ANGEL_ONE_API_KEY.", exception.getMessage());
        verifyNoInteractions(restTemplate);
    }

    @Test
    void preservesDocumentedSuccessResponse() throws Exception {
        JsonNode response = objectMapper.readTree("{\"status\":true,\"data\":[]}");
        when(restTemplate.postForObject(any(String.class), any(HttpEntity.class), eq(JsonNode.class)))
                .thenReturn(response);
        SmartApiClient client = new SmartApiClient(restTemplate, properties("test-api-key"));

        assertEquals(response, client.candleData("test-jwt", "NSE", "99926000", "ONE_MINUTE", "2026-11-25 00:00", "2026-11-30 15:30"));
    }

    @Test
    void brokerRejectionAndTransportFailureDoNotExposeRawMessages() throws Exception {
        JsonNode response = objectMapper.readTree("{\"status\":false,\"message\":\"sensitive broker detail\"}");
        when(restTemplate.postForObject(any(String.class), any(HttpEntity.class), eq(JsonNode.class)))
                .thenReturn(response)
                .thenThrow(new RestClientException("sensitive transport detail"));
        SmartApiClient client = new SmartApiClient(restTemplate, properties("test-api-key"));

        assertEquals("Angel One rejected the request", assertThrows(SmartApiException.class,
                () -> client.fullMarketQuote("jwt", "NSE", List.of("3045"))).getMessage());
        assertEquals("SmartAPI request failed", assertThrows(SmartApiException.class,
                () -> client.fullMarketQuote("jwt", "NSE", List.of("3045"))).getMessage());
    }

    @Test
    void fullQuoteUsesDocumentedEndpointAndRequestShape() throws Exception {
        JsonNode response = objectMapper.readTree("{\"status\":true,\"data\":{\"fetched\":[]}}");
        when(restTemplate.postForObject(any(String.class), any(HttpEntity.class), eq(JsonNode.class)))
                .thenReturn(response);
        SmartApiClient client = new SmartApiClient(restTemplate, properties("test-api-key"));
        assertEquals(response, client.fullMarketQuote("test-jwt", "NSE", List.of("3045")));
        ArgumentCaptor<HttpEntity> request = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForObject(
                eq("https://example.test/rest/secure/angelbroking/market/v1/quote/"),
                request.capture(), eq(JsonNode.class));
        assertEquals(java.util.Map.of("mode", "FULL", "exchangeTokens", java.util.Map.of("NSE", List.of("3045"))),
                request.getValue().getBody());
        assertEquals("Bearer test-jwt", request.getValue().getHeaders().getFirst("Authorization"));
    }

    private AngelOneProperties properties(String apiKey) {
        return new AngelOneProperties(apiKey, "", "", "", "127.0.0.1", "", "", "https://example.test",
                "wss://example.test", new AngelOneProperties.OptionChain("", "", 10),
                new AngelOneProperties.Websocket(false, "test", 1, List.of()));
    }
}
