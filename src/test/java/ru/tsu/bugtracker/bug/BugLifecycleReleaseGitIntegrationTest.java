package ru.tsu.bugtracker.bug;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import ru.tsu.bugtracker.BaseIntegrationTest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BugLifecycleReleaseGitIntegrationTest extends BaseIntegrationTest {

	private static final String PASSWORD = "StrongPass123!";

	@Test
	void bugPlanningReleaseAndGitFixFlow_endToEnd() throws Exception {
		String leadEmail = uniqueEmail("lead");
		String devEmail = uniqueEmail("dev");
		String testerEmail = uniqueEmail("tester");
		String observerEmail = uniqueEmail("observer");

		String leadToken = registerVerifiedAndLogin("Lead User", leadEmail, PASSWORD);
		String devToken = registerVerifiedAndLogin("Dev User", devEmail, PASSWORD);
		String testerToken = registerVerifiedAndLogin("Tester User", testerEmail, PASSWORD);
		String observerToken = registerVerifiedAndLogin("Observer User", observerEmail, PASSWORD);

		UUID devUserId = this.userRepository.findByEmailIgnoreCase(devEmail).orElseThrow().getId();

		String projectName = "Lifecycle Project " + UUID.randomUUID();
		MvcResult projectResult = this.mockMvc
			.perform(post("/api/v1/projects")
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"name", projectName,
						"gitRepositoryUrl", "https://github.com/tsu/demo-" + UUID.randomUUID()))))
			.andExpect(status().isCreated())
			.andReturn();
		UUID projectId = UUID.fromString(this.objectMapper.readTree(projectResult.getResponse().getContentAsString())
			.path("id")
			.asString());

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", devEmail, "role", "DEVELOPER"))))
			.andExpect(status().isOk());
		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", testerEmail, "role", "TESTER"))))
			.andExpect(status().isOk());
		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", observerEmail, "role", "OBSERVER"))))
			.andExpect(status().isOk());
		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members/finalize", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().isOk());

		MvcResult releaseResult = this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/releases", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("version", "1.0.0"))))
			.andExpect(status().isCreated())
			.andReturn();
		UUID releaseId = UUID.fromString(this.objectMapper.readTree(releaseResult.getResponse().getContentAsString())
			.path("id")
			.asString());

		Map<String, Object> createBugBody = Map.of(
				"title", "Login page crashes",
				"description", "The login page crashes on submit",
				"stepsToReproduce", "Open login page and submit credentials",
				"environment", "Chrome / Windows",
				"recommendedPriority", "HIGH",
				"newLabels", List.of("backend"));

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/bugs", projectId)
				.header("Authorization", bearer(observerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(createBugBody)))
			.andExpect(status().isForbidden());

		MvcResult bugResult = this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/bugs", projectId)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(createBugBody)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("NEW"))
			.andReturn();
		UUID bugId = UUID.fromString(this.objectMapper.readTree(bugResult.getResponse().getContentAsString())
			.path("id")
			.asString());

		this.mockMvc
			.perform(put("/api/v1/bugs/{bugId}/plan", bugId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"priority", "CRITICAL",
						"rationale", "Urgent"))))
			.andExpect(status().isBadRequest());

		this.mockMvc
			.perform(put("/api/v1/bugs/{bugId}/plan", bugId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"priority", "CRITICAL",
						"priorityChangeReason", "Blocker",
						"rationale", "Urgent",
						"targetReleaseId", releaseId,
						"assigneeId", devUserId))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PLANNED"))
			.andExpect(jsonPath("$.targetRelease.id").value(releaseId.toString()));

		this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/take", bugId)
				.header("Authorization", bearer(devToken)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("IN_PROGRESS"));

		this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/fix", bugId)
				.header("Authorization", bearer(devToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("commits", List.of(Map.of("commitHash", "missing-sha"))))))
			.andExpect(status().isUnprocessableContent());

		this.mockMvc
			.perform(get("/api/v1/bugs/{bugId}", bugId)
				.header("Authorization", bearer(devToken)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("IN_PROGRESS"));

		this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/fix", bugId)
				.header("Authorization", bearer(devToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("commits", List.of(Map.of("commitHash", "abc123def"))))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("IN_REVIEW"))
			.andExpect(jsonPath("$.commits[0].commitHash").value("abc123def"));

		this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/verify", bugId)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"decision", "CONFIRM",
						"fixedInReleaseId", releaseId,
						"comment", "OK"))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CLOSED"))
			.andExpect(jsonPath("$.resolution").value("FIXED"))
			.andExpect(jsonPath("$.fixedInRelease.id").value(releaseId.toString()));

		this.mockMvc
			.perform(post("/api/v1/releases/{releaseId}/publish", releaseId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("releaseNotes", "Done"))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RELEASED"));

		this.mockMvc
			.perform(patch("/api/v1/releases/{releaseId}", releaseId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("name", "x"))))
			.andExpect(status().isConflict());
	}

}
