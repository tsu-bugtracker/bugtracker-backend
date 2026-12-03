package ru.tsu.bugtracker.bug;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import ru.tsu.bugtracker.BaseIntegrationTest;
import ru.tsu.bugtracker.bug.dto.CreateBugLinkRequest;
import ru.tsu.bugtracker.bug.dto.CreateBugRequest;
import ru.tsu.bugtracker.project.ProjectRole;
import ru.tsu.bugtracker.project.dto.AddProjectMemberRequest;
import ru.tsu.bugtracker.project.dto.CreateProjectRequest;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BugCollaborationIntegrationTest extends BaseIntegrationTest {

	@Test
	void bugCollaboration_commentsAttachmentsLinksAndHistory() throws Exception {
		String leadEmail = uniqueEmail("lead");
		String testerEmail = uniqueEmail("tester");
		String leadToken = registerVerifiedAndLogin("Lead User", leadEmail, "Password123!");
		String testerToken = registerVerifiedAndLogin("Tester User", testerEmail, "Password123!");

		MvcResult projectResult = this.mockMvc
			.perform(post("/api/v1/projects")
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(new CreateProjectRequest("Collaboration " + leadEmail, "Project for collaboration test",
						null, null, null, null))))
			.andExpect(status().isCreated())
			.andReturn();
		UUID projectId = responseId(projectResult);

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(new AddProjectMemberRequest(testerEmail, ProjectRole.TESTER))))
			.andExpect(status().isOk());

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members/finalize", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().isOk());

		MvcResult bug1Result = this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/bugs", projectId)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(new CreateBugRequest("First collaboration bug", "First bug description",
						"Open the page", "test", "Expected result", "Actual result", BugPriority.MEDIUM,
						null, null, null))))
			.andExpect(status().isCreated())
			.andReturn();
		UUID bug1 = responseId(bug1Result);

		MvcResult bug2Result = this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/bugs", projectId)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(new CreateBugRequest("Second collaboration bug", "Second bug description",
						"Open the page", "test", "Expected result", "Actual result", BugPriority.HIGH,
						null, null, null))))
			.andExpect(status().isCreated())
			.andReturn();
		UUID bug2 = responseId(bug2Result);

		this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/comments", bug1)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("text", "Check logs"))))
			.andExpect(status().isCreated());

		this.mockMvc
			.perform(get("/api/v1/bugs/{bugId}/comments", bug1)
				.header("Authorization", bearer(testerToken)))
			.andExpect(status().isOk())
			.andExpect(content().string(containsString("Check logs")));

		when(this.s3StorageService.download(anyString()))
			.thenReturn("error".getBytes(StandardCharsets.UTF_8));

		MvcResult attachmentResult = this.mockMvc
			.perform(multipart("/api/v1/bugs/{bugId}/attachments", bug1)
				.file(new MockMultipartFile("file", "log.txt", "text/plain",
						"error".getBytes(StandardCharsets.UTF_8)))
				.header("Authorization", bearer(testerToken)))
			.andExpect(status().isCreated())
			.andReturn();
		UUID attachmentId = responseId(attachmentResult);

		this.mockMvc
			.perform(get("/api/v1/attachments/{attachmentId}/download", attachmentId)
				.header("Authorization", bearer(testerToken)))
			.andExpect(status().isOk())
			.andExpect(content().bytes("error".getBytes(StandardCharsets.UTF_8)));

		this.mockMvc
			.perform(post("/api/v1/bugs/{bugId}/links", bug1)
				.header("Authorization", bearer(testerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(new CreateBugLinkRequest(bug2, BugLinkType.RELATES_TO))))
			.andExpect(status().isCreated());

		this.mockMvc
			.perform(get("/api/v1/bugs/{bugId}/history", bug1)
				.header("Authorization", bearer(testerToken)))
			.andExpect(status().isOk());

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/bugs", projectId)
				.header("Authorization", bearer(testerToken)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalElements").value(2));
	}

	private UUID responseId(MvcResult result) throws Exception {
		String id = this.objectMapper.readTree(result.getResponse().getContentAsString())
			.path("id")
			.asString();
		return UUID.fromString(id);
	}

}
