package ru.tsu.bugtracker.bug;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import ru.tsu.bugtracker.BaseIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BugPlanningRemainingIntegrationTest extends BaseIntegrationTest {

	@Test
	void bugClarifyCloseReopenCollaborationAndPlanningEndpoints() throws Exception {
		String devEmail = uniqueEmail("dev");
		String testerEmail = uniqueEmail("tester");

		String leadToken = registerVerifiedAndLogin("Lead User", uniqueEmail("lead"), "Password123!");
		String devToken = registerVerifiedAndLogin("Dev User", devEmail, "Password123!");
		String testerToken = registerVerifiedAndLogin("Tester User", testerEmail, "Password123!");

		String devUserId = this.userRepository.findByEmailIgnoreCase(devEmail)
			.orElseThrow()
			.getId()
			.toString();

		MvcResult projectResult = this.mockMvc
			.perform(post("/api/v1/projects")
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("name", "Planning project " + UUID.randomUUID(), "description", "Integration test project"))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		String projectId = idFrom(projectResult);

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

		MvcResult bug1Result = this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/bugs", projectId)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"title", "First bug",
						"description", "First bug description",
						"stepsToReproduce", "Open page",
						"environment", "Chrome",
						"recommendedPriority", "HIGH"))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		String bug1 = idFrom(bug1Result);

		MvcResult bug2Result = this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/bugs", projectId)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"title", "Second bug",
						"description", "Second bug description",
						"stepsToReproduce", "Open another page",
						"environment", "Chrome",
						"recommendedPriority", "MEDIUM"))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		String bug2 = idFrom(bug2Result);

		this.mockMvc
			.perform(patch("/api/v1/bugs/{bugId}", bug1)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("title", "Updated bug title"))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/assign", bug1)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("assigneeId", devUserId))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/backlog", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(get("/api/v1/tasks/my")
				.header("Authorization", bearer(devToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(put("/api/v1/bugs/{bugId}/plan", bug1)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("priority", "HIGH", "rationale", "Ready for work"))))
			.andExpect(status().is2xxSuccessful());

		MvcResult takeResult = this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/take", bug1)
				.header("Authorization", bearer(devToken)))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		assertEquals("IN_PROGRESS", statusFrom(takeResult));

		MvcResult clarificationResult = this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/request-clarification", bug1)
				.header("Authorization", bearer(devToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("question", "Need steps?"))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		assertEquals("NEEDS_INFO", statusFrom(clarificationResult));

		MvcResult clarifyResult = this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/clarify", bug1)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"stepsToReproduce", "Step 1",
						"environment", "Chrome",
						"comment", "Added"))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		assertEquals("IN_PROGRESS", statusFrom(clarifyResult));

		MvcResult closeResult = this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/close-without-fix", bug1)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("resolution", "DUPLICATE", "comment", "Dup"))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		assertEquals("CLOSED", statusFrom(closeResult));

		MvcResult reopenResult = this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/reopen", bug1)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("comment", "Reopen"))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		assertEquals("REOPENED", statusFrom(reopenResult));

		MvcResult commentResult = this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/comments", bug1)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("text", "Note"))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		String commentId = idFrom(commentResult);

		this.mockMvc
			.perform(patch("/api/v1/bugs/{bugId}/comments/{commentId}", bug1, commentId)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("text", "Note2"))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(delete("/api/v1/bugs/{bugId}/comments/{commentId}", bug1, commentId)
				.header("Authorization", bearer(testerToken)))
			.andExpect(status().is2xxSuccessful());

		MockMultipartFile file = new MockMultipartFile(
				"file", "a.txt", "text/plain", "hi".getBytes(StandardCharsets.UTF_8));
		MvcResult attachmentResult = this.mockMvc
			.perform(multipart("/api/v1/bugs/{bugId}/attachments", bug1)
				.file(file)
				.header("Authorization", bearer(testerToken)))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		String attachmentId = idFrom(attachmentResult);

		this.mockMvc
			.perform(get("/api/v1/bugs/{bugId}/attachments", bug1)
				.header("Authorization", bearer(testerToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(delete("/api/v1/attachments/{attachmentId}", attachmentId)
				.header("Authorization", bearer(testerToken)))
			.andExpect(status().is2xxSuccessful());

		MvcResult linkResult = this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/links", bug1)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("targetBugId", bug2, "linkType", "RELATES_TO"))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		String linkId = idFrom(linkResult);

		this.mockMvc
			.perform(delete("/api/v1/bugs/{bugId}/links/{linkId}", bug1, linkId)
				.header("Authorization", bearer(testerToken)))
			.andExpect(status().is2xxSuccessful());
	}

	private String idFrom(MvcResult result) throws Exception {
		return this.objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
			.path("id")
			.asString();
	}

	private String statusFrom(MvcResult result) throws Exception {
		return this.objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
			.path("status")
			.asString();
	}

}
