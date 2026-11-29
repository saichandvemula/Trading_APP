package com.example.demo;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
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
		mockMvc.perform(post("/api/v1/analysis/analyze")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"instrument":"NIFTY","timeframe":"1m"}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.instrument").value("NIFTY"))
				.andExpect(jsonPath("$.coveragePercent").value(0))
				.andExpect(jsonPath("$.candleData.status").value("NO_DATA"))
				.andExpect(jsonPath("$.results[0].signal").value("NO_DATA"))
				.andExpect(jsonPath("$.results[0].status").value("DEGRADED"));
	}
}
