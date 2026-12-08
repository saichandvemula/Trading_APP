package com.example.demo;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.mock.mockito.MockBean;
import com.example.demo.marketdata.CandlePreparation;
import com.example.demo.marketdata.CandlePreparationService;
import com.example.demo.marketdata.CandleTimeframe;
import java.util.List;
import static org.mockito.Mockito.when;

@AutoConfigureMockMvc
@SpringBootTest(properties = {
		"spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1",
		"spring.datasource.driver-class-name=org.h2.Driver",
		"spring.datasource.username=sa",
		"spring.datasource.password=",
		"spring.jpa.hibernate.ddl-auto=create-drop",
		"angel-one.websocket.enabled=false",
		"spring.task.scheduling.enabled=false"
})
class DemoApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockBean
	private CandlePreparationService candlePreparationService;

	@Test
	void contextLoads() {
	}

	@Test
	void versionedHealthEndpointReportsApplicationAndLiveFeedStatus() throws Exception {
		mockMvc.perform(get("/api/v1/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.angelOneWebSocketConnected").value(false));
	}

	@Test
	void instrumentsEndpointReturnsConfiguredUniverse() throws Exception {
		mockMvc.perform(get("/api/v1/instruments"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].symbol").value("ADANIENT"));
	}

	@Test
	void analysisEndpointReportsMissingLiveDataAsDegradedEvidence() throws Exception {
		when(candlePreparationService.prepare("NIFTY", CandleTimeframe.ONE_MINUTE))
				.thenReturn(new CandlePreparationService.PreparedCandles(
						new CandlePreparation("ANGEL_ONE_HISTORICAL", "NSE", "99926000", "1m",
								5, null, null, 0, 0, "NO_DATA", "No candles"), List.of()));
		MvcResult result = mockMvc.perform(post("/api/v1/analysis/analyze")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"instrument":"NIFTY","timeframe":"1m"}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.instrument").value("NIFTY"))
				.andExpect(jsonPath("$.coveragePercent").value(0))
				.andExpect(jsonPath("$.candleData.status").value("NO_DATA"))
				.andExpect(jsonPath("$.results[?(@.engineName == 'market-data-quality')].signal").value("NO_DATA"))
				.andExpect(jsonPath("$.results[?(@.engineName == 'market-data-quality')].status").value("DEGRADED"))
				.andReturn();
		String correlationId = result.getResponse().getHeader("X-Correlation-ID");
		assertEquals(1, jdbcTemplate.queryForObject(
				"select count(*) from analysis_workflow_audit where correlation_id = ? and workflow_status = 'COMPLETED'",
				Integer.class, correlationId));
		assertEquals(15, jdbcTemplate.queryForObject(
				"select count(*) from analysis_engine_audit e join analysis_workflow_audit w "
						+ "on e.workflow_audit_id = w.id where w.correlation_id = ?",
				Integer.class, correlationId));
	}

	@Test
	void malformedJsonReturnsBadRequestAndCorrelationId() throws Exception {
		mockMvc.perform(post("/api/v1/analysis/analyze")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"instrument\":"))
				.andExpect(status().isBadRequest())
				.andExpect(header().string("X-Correlation-ID",
						matchesPattern("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")))
				.andExpect(jsonPath("$.message").value("Malformed or missing request body"));
	}

	@Test
	void providerErrorsDoNotExposeExceptionMessage() throws Exception {
		when(candlePreparationService.prepare("NIFTY", CandleTimeframe.ONE_MINUTE))
				.thenThrow(new com.example.demo.exception.SmartApiException("sensitive provider detail"));
		MvcResult result = mockMvc.perform(post("/api/v1/analysis/analyze")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"instrument\":\"NIFTY\",\"timeframe\":\"1m\"}"))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.message").value("Market data provider request failed"))
				.andExpect(content().string(not(containsString("sensitive provider detail"))))
				.andReturn();
		String correlationId = result.getResponse().getHeader("X-Correlation-ID");
		assertEquals(1, jdbcTemplate.queryForObject(
				"select count(*) from analysis_workflow_audit where correlation_id = ? and workflow_status = 'FAILED'",
				Integer.class, correlationId));
		assertEquals(0, jdbcTemplate.queryForObject(
				"select count(*) from analysis_engine_audit e join analysis_workflow_audit w "
						+ "on e.workflow_audit_id = w.id where w.correlation_id = ?",
				Integer.class, correlationId));
	}

	@Test
	void unexpectedErrorsDoNotExposeExceptionMessage() throws Exception {
		when(candlePreparationService.prepare("NIFTY", CandleTimeframe.ONE_MINUTE))
				.thenThrow(new IllegalStateException("sensitive internal detail"));
		mockMvc.perform(post("/api/v1/analysis/analyze")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"instrument\":\"NIFTY\",\"timeframe\":\"1m\"}"))
				.andExpect(status().isInternalServerError())
				.andExpect(header().exists("X-Correlation-ID"))
				.andExpect(jsonPath("$.message").value("Unexpected server error"))
				.andExpect(content().string(not(containsString("sensitive internal detail"))));
	}
}
