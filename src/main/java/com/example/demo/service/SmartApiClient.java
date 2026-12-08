package com.example.demo.service;

import com.example.demo.config.AngelOneProperties;
import com.example.demo.exception.SmartApiException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

@Component
public class SmartApiClient {

    private static final Logger log = LoggerFactory.getLogger(SmartApiClient.class);
    private final RestTemplate restTemplate;
    private final AngelOneProperties properties;

    public SmartApiClient(RestTemplate restTemplate, AngelOneProperties properties) {
        this.restTemplate = restTemplate;
        this.properties = properties;
    }

    public JsonNode login(String clientCode, String password, String totp) {
        Map<String, String> body = new HashMap<>();
        body.put("clientcode", clientCode);
        body.put("password", password);
        body.put("totp", totp);
        return post("/rest/auth/angelbroking/user/v1/loginByPassword", body, null);
    }

    public JsonNode optionGreek(String jwtToken, String name, String expiryDate) {
        Map<String, String> body = new HashMap<>();
        body.put("name", name);
        body.put("expirydate", expiryDate);
        return post("/rest/secure/angelbroking/marketData/v1/optionGreek", body, jwtToken);
    }

    public JsonNode fullMarketQuote(String jwtToken, String exchange, List<String> tokens) {
        Map<String, Object> body = new HashMap<>();
        body.put("mode", "FULL");
        body.put("exchangeTokens", Map.of(exchange, tokens));
        return post("/rest/secure/angelbroking/market/v1/quote/", body, jwtToken);
    }

    public JsonNode candleData(
            String jwtToken,
            String exchange,
            String symbolToken,
            String interval,
            String fromDate,
            String toDate
    ) {
        Map<String, String> body = new HashMap<>();
        body.put("exchange", exchange);
        body.put("symboltoken", symbolToken);
        body.put("interval", interval);
        body.put("fromdate", fromDate);
        body.put("todate", toDate);
        return post("/rest/secure/angelbroking/historical/v1/getCandleData", body, jwtToken);
    }

    private JsonNode post(String path, Object body, String jwtToken) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new SmartApiException("Angel One API key is missing. Configure ANGEL_ONE_API_KEY.");
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        headers.set(HttpHeaders.USER_AGENT, "Mozilla/5.0");
        headers.set("X-UserType", "USER");
        headers.set("X-SourceID", "WEB");
        headers.set("X-ClientLocalIP", properties.clientLocalIp());
        headers.set("X-ClientPublicIP", properties.clientPublicIp());
        headers.set("X-MACAddress", properties.macAddress());
        headers.set("X-PrivateKey", properties.apiKey());
        if (jwtToken != null && !jwtToken.isBlank()) {
            headers.setBearerAuth(jwtToken.replace("Bearer ", ""));
        }

        try {
            JsonNode response = restTemplate.postForObject(
                    properties.restBaseUrl() + path,
                    new HttpEntity<>(body, headers),
                    JsonNode.class
            );
            if (response == null) {
                log.warn("Angel One returned an empty response: endpoint={}", path);
                throw new SmartApiException("SmartAPI returned an empty response");
            }
            if ((response.path("success").isBoolean() && !response.path("success").booleanValue())
                    || (response.has("status") && !response.path("status").asBoolean())) {
                if ("AG8004".equals(response.path("errorCode").asText())
                        || "AG8004".equals(response.path("errorcode").asText())) {
                    log.warn("Angel One request rejected: endpoint={}, reason=AG8004", path);
                    throw new SmartApiException("Angel One rejected the API key (AG8004). Check ANGEL_ONE_API_KEY.");
                }
                log.warn("Angel One request rejected: endpoint={}", path);
                throw new SmartApiException("Angel One rejected the request");
            }
            return response;
        } catch (RestClientException ex) {
            log.warn("Angel One request failed: endpoint={}, exceptionType={}", path, ex.getClass().getName());
            throw new SmartApiException("SmartAPI request failed", ex);
        }
    }
}
