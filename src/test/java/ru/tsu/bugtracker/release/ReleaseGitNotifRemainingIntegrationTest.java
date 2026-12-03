package ru.tsu.bugtracker.release;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import ru.tsu.bugtracker.BaseIntegrationTest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration coverage for the remaining release, Git integration and
 * notification/subscription endpoints.
 */
class ReleaseGitNotifRemainingIntegrationTest extends BaseIntegrationTest {

	@Test
	void releaseGitAndNotificationsRemainingEndpoints() throws Exception {
		String leadEmail = uniqueEmail("lead-rem");
		String devEmail = uniqueEmail("dev-rem");
		String testerEmail = uniqueEmail("tester-rem");
		String password = "Password123!";

		String leadToken = registerVerifiedAndLogin("Lead Rem", leadEmail, password);
		String devToken = registerVerifiedAndLogin("Dev Rem", devEmail, password);
		String testerToken = registerVerifiedAndLogin("Tester Rem", testerEmail, password);

		MvcResult projectResult = this.mockMvc
			.perform(post("/api/v1/projects")
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("name", "Remaining Endpoints Project " + UUID.randomUUID()))))
			.andExpect(status().isCreated())
			.andReturn();
		UUID projectId = idFrom(projectResult);

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", devEmail, "role", "DEVELOPER"))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", testerEmail, "role", "TESTER"))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members/finalize", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());

		MvcResult bugResult = this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/bugs", projectId)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"title", "Remaining endpoints bug",
						"description", "Bug used by the remaining endpoints integration test",
						"stepsToReproduce", "Call the remaining endpoints",
						"environment", "test",
						"recommendedPriority", "HIGH"))))
			.andExpect(status().isCreated())
			.andReturn();
		UUID bugId = idFrom(bugResult);

		// Releases
		MvcResult releaseResult = this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/releases", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("version", "0.9.0", "name", "Beta"))))
			.andExpect(status().isCreated())
			.andReturn();
		UUID releaseId = idFrom(releaseResult);

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/releases", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(get("/api/v1/releases/{releaseId}", releaseId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(patch("/api/v1/releases/{releaseId}", releaseId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("name", "Beta 2"))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(put("/api/v1/releases/{releaseId}/bugs", releaseId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("bugIds", List.of(bugId)))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(delete("/api/v1/releases/{releaseId}", releaseId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().isNoContent());

		// Git integration
		String repositoryUrl = "https://github.com/tsu/rem-" + UUID.randomUUID();

		this.mockMvc
			.perform(put("/api/v1/projects/{projectId}/git-integration", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"repositoryUrl", repositoryUrl,
						"provider", "GITHUB",
						"defaultBranch", "main"))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/git-integration", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/git-integration/sync", projectId)
				.header("Authorization", bearer(devToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of())))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/git-commits", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());

		MvcResult commitLinkResult = this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/commits", bugId)
				.header("Authorization", bearer(devToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("commitHash", "sha-rem-1"))))
			.andExpect(status().isCreated())
			.andReturn();
		UUID commitLinkId = idFrom(commitLinkResult);

		this.mockMvc
			.perform(delete("/api/v1/bugs/{bugId}/commits/{commitLinkId}", bugId, commitLinkId)
				.header("Authorization", bearer(devToken)))
			.andExpect(status().isNoContent());

		this.mockMvc
			.perform(delete("/api/v1/projects/{projectId}/git-integration", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().isNoContent());

		// Notifications and subscriptions
		this.mockMvc
			.perform(post("/api/v1/notifications/read-all")
				.header("Authorization", bearer(devToken)))
			.andExpect(status().isNoContent());

		MvcResult subscriptionResult = this.mockMvc
			.perform(post("/api/v1/subscriptions")
				.header("Authorization", bearer(devToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("targetType", "BUG", "targetId", bugId))))
			.andExpect(status().isCreated())
			.andReturn();
		UUID subscriptionId = idFrom(subscriptionResult);

		this.mockMvc
			.perform(get("/api/v1/subscriptions")
				.header("Authorization", bearer(devToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(delete("/api/v1/subscriptions/{subscriptionId}", subscriptionId)
				.header("Authorization", bearer(devToken)))
			.andExpect(status().isNoContent());
	}

	private UUID idFrom(MvcResult result) throws Exception {
		return UUID.fromString(this.objectMapper.readTree(result.getResponse().getContentAsString())
			.path("id")
			.asString());
	}

}
