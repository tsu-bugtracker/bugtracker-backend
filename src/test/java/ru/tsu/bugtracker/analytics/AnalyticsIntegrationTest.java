package ru.tsu.bugtracker.analytics;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import ru.tsu.bugtracker.BaseIntegrationTest;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AnalyticsIntegrationTest extends BaseIntegrationTest {

	private static final String PASSWORD = "Password123!";

	@Test
	void analyticsAndExport_dashboardMetricsReportsAndSummary() throws Exception {
		String leadEmail = uniqueEmail("analytics-lead");
		String observerEmail = uniqueEmail("analytics-observer");
		String leadToken = registerVerifiedAndLogin("Analytics Lead", leadEmail, PASSWORD);
		String observerToken = registerVerifiedAndLogin("Analytics Observer", observerEmail, PASSWORD);

		MvcResult createResult = this.mockMvc
			.perform(post("/api/v1/projects")
				.header(HttpHeaders.AUTHORIZATION, bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("name", "Analytics " + UUID.randomUUID()))))
			.andExpect(status().isCreated())
			.andReturn();
		String projectId = this.objectMapper.readTree(createResult.getResponse().getContentAsString())
			.path("id")
			.asString();

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header(HttpHeaders.AUTHORIZATION, bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", observerEmail, "role", "OBSERVER"))))
			.andExpect(status().isOk());

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/dashboard", projectId)
				.header(HttpHeaders.AUTHORIZATION, bearer(leadToken)))
			.andExpect(status().isOk());

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/metrics", projectId)
				.header(HttpHeaders.AUTHORIZATION, bearer(leadToken)))
			.andExpect(status().isOk());

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/reports", projectId)
				.header(HttpHeaders.AUTHORIZATION, bearer(leadToken))
				.param("from", "2026-01-01")
				.param("to", "2026-12-31"))
			.andExpect(status().isOk());

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/reports/export", projectId)
				.header(HttpHeaders.AUTHORIZATION, bearer(leadToken))
				.param("from", "2026-01-01")
				.param("to", "2026-12-31")
				.param("format", "CSV"))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith("text/csv"));

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/reports/export", projectId)
				.header(HttpHeaders.AUTHORIZATION, bearer(leadToken))
				.param("from", "2026-01-01")
				.param("to", "2026-12-31")
				.param("format", "JSON"))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

		MvcResult pdfResult = this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/reports/export", projectId)
				.header(HttpHeaders.AUTHORIZATION, bearer(leadToken))
				.param("from", "2026-01-01")
				.param("to", "2026-12-31")
				.param("format", "PDF"))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PDF))
			.andReturn();
		byte[] pdfBytes = pdfResult.getResponse().getContentAsByteArray();
		assertTrue(pdfBytes.length >= 4, "PDF export should not be empty");
		assertArrayEquals("%PDF".getBytes(StandardCharsets.US_ASCII), Arrays.copyOf(pdfBytes, 4));

		this.mockMvc
			.perform(get("/api/v1/analytics/summary")
				.header(HttpHeaders.AUTHORIZATION, bearer(observerToken)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalProjects").value(greaterThanOrEqualTo(1)));

		this.mockMvc
			.perform(get("/api/v1/analytics/summary")
				.header(HttpHeaders.AUTHORIZATION, bearer(leadToken)))
			.andExpect(status().isForbidden());
	}

}
