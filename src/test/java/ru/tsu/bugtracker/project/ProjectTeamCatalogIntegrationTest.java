package ru.tsu.bugtracker.project;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import ru.tsu.bugtracker.BaseIntegrationTest;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests covering project creation with Git integration, team
 * finalization/invitations and the component/label catalog plus archiving.
 */
class ProjectTeamCatalogIntegrationTest extends BaseIntegrationTest {

	private static final String PASSWORD = "Password123!";

	@Test
	void projectLifecycle_createWithGitTeamFinalizeAndInvitations() throws Exception {
		String ownerEmail = uniqueEmail("owner");
		String ownerToken = registerVerifiedAndLogin("Project Owner", ownerEmail, PASSWORD);

		String projectName = "Lifecycle " + UUID.randomUUID();
		String repositoryUrl = "https://github.com/tsu/demo-" + UUID.randomUUID();

		MvcResult createResult = this.mockMvc
			.perform(post("/api/v1/projects")
				.header("Authorization", bearer(ownerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"name", projectName,
						"description", "Lifecycle project",
						"techStack", "Java, Spring Boot",
						"gitRepositoryUrl", repositoryUrl))))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").exists())
			.andExpect(jsonPath("$.gitIntegration.connected").value(true))
			.andExpect(jsonPath("$.bugTrackingEnabled").value(false))
			.andReturn();

		UUID projectId = readId(createResult);

		this.mockMvc
			.perform(post("/api/v1/projects")
				.header("Authorization", bearer(ownerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"name", projectName,
						"description", "Duplicate project",
						"techStack", "Java",
						"gitRepositoryUrl", repositoryUrl))))
			.andExpect(status().isConflict());

		String existingMemberEmail = uniqueEmail("member");
		registerVerifiedAndLogin("Existing Member", existingMemberEmail, PASSWORD);

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(ownerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"email", existingMemberEmail,
						"role", "TESTER"))))
			.andExpect(status().is2xxSuccessful())
			.andExpect(jsonPath("$.outcome").value("MEMBER_ADDED"));

		String invitedEmail = uniqueEmail("invite");

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(ownerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"email", invitedEmail,
						"role", "DEVELOPER"))))
			.andExpect(status().is2xxSuccessful())
			.andExpect(jsonPath("$.outcome").value("INVITATION_SENT"));

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members/finalize", projectId)
				.header("Authorization", bearer(ownerToken)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.bugTrackingEnabled").value(true));

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/invitations", projectId)
				.header("Authorization", bearer(ownerToken)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].email", hasItem(invitedEmail)));
	}

	@Test
	void catalogAndArchive_componentsLabelsMergeAndArchivedConflict() throws Exception {
		String ownerToken = registerVerifiedAndLogin("Catalog Owner", uniqueEmail("catalog-owner"), PASSWORD);

		UUID projectId = createProject(ownerToken, "Catalog " + UUID.randomUUID());

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/components", projectId)
				.header("Authorization", bearer(ownerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"name", "Backend",
						"description", "API"))))
			.andExpect(status().isCreated());

		UUID uiLabelId = createLabel(ownerToken, projectId, "ui", "#FF0000");
		UUID frontendLabelId = createLabel(ownerToken, projectId, "frontend", "#00FF00");

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/labels/merge", projectId)
				.header("Authorization", bearer(ownerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"sourceLabelIds", List.of(uiLabelId),
						"targetLabelId", frontendLabelId))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/archive", projectId)
				.header("Authorization", bearer(ownerToken)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("ARCHIVED"));

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/components", projectId)
				.header("Authorization", bearer(ownerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"name", "Frontend",
						"description", "UI"))))
			.andExpect(status().isConflict());
	}

	private UUID createProject(String token, String name) throws Exception {
		MvcResult result = this.mockMvc
			.perform(post("/api/v1/projects")
				.header("Authorization", bearer(token))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"name", name,
						"description", "Catalog project",
						"techStack", "Java",
						"gitRepositoryUrl", "https://github.com/tsu/demo-" + UUID.randomUUID()))))
			.andExpect(status().isCreated())
			.andReturn();
		return readId(result);
	}

	private UUID createLabel(String token, UUID projectId, String name, String color) throws Exception {
		MvcResult result = this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/labels", projectId)
				.header("Authorization", bearer(token))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"name", name,
						"color", color))))
			.andExpect(status().isCreated())
			.andReturn();
		return readId(result);
	}

	private UUID readId(MvcResult result) throws Exception {
		String id = this.objectMapper.readTree(result.getResponse().getContentAsString())
			.path("id")
			.asString();
		return UUID.fromString(id);
	}

}
