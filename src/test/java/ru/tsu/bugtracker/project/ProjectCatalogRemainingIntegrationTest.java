package ru.tsu.bugtracker.project;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.web.servlet.MvcResult;

import ru.tsu.bugtracker.BaseIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProjectCatalogRemainingIntegrationTest extends BaseIntegrationTest {

	private static final String PASSWORD = "Password123!";

	@Test
	void projectAndTeamRemainingEndpoints() throws Exception {
		String leadEmail = uniqueEmail("proj-lead");
		String user2Email = uniqueEmail("proj-user2");
		String inviteEmail1 = uniqueEmail("proj-invite1");
		String inviteEmail2 = uniqueEmail("proj-invite2");

		String leadToken = registerVerifiedAndLogin("Project Lead", leadEmail, PASSWORD);
		String user2Token = registerVerifiedAndLogin("Project User", user2Email, PASSWORD);
		assertNotNull(user2Token);

		MvcResult createResult = this.mockMvc
			.perform(post("/api/v1/projects")
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("name", "ProjRem " + UUID.randomUUID()))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		UUID projectId = readId(createResult, "id");

		this.mockMvc
			.perform(get("/api/v1/projects").header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(patch("/api/v1/projects/{projectId}", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("description", "Updated"))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", user2Email, "role", "DEVELOPER"))))
			.andExpect(status().is2xxSuccessful());

		MvcResult membersResult = this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		UUID memberId = findMemberId(membersResult, user2Email);
		assertNotNull(memberId);

		this.mockMvc
			.perform(patch("/api/v1/projects/{projectId}/members/{memberId}/role", projectId, memberId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("role", "TESTER"))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(delete("/api/v1/projects/{projectId}/members/{memberId}", projectId, memberId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", inviteEmail1, "role", "TESTER"))))
			.andExpect(status().is2xxSuccessful());

		ArgumentCaptor<SimpleMailMessage> mailCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(this.javaMailSender, atLeastOnce()).send(mailCaptor.capture());
		String invite1Token = extractInvitationToken(mailCaptor, inviteEmail1);

		String invite1TokenJwt = registerVerifiedAndLogin("Invite One", inviteEmail1, PASSWORD);

		this.mockMvc
			.perform(get("/api/v1/invitations/{token}", invite1Token))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(post("/api/v1/invitations/{token}/accept", invite1Token)
				.header("Authorization", bearer(invite1TokenJwt)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", inviteEmail2, "role", "OBSERVER"))))
			.andExpect(status().is2xxSuccessful());

		MvcResult invitationsResult = this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/invitations", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		UUID invitationId = findInvitationId(invitationsResult, inviteEmail2);
		assertNotNull(invitationId);

		this.mockMvc
			.perform(delete("/api/v1/projects/{projectId}/invitations/{invitationId}", projectId, invitationId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());
	}

	@Test
	void catalogRemainingEndpoints() throws Exception {
		String leadEmail = uniqueEmail("catalog-lead");
		String leadToken = registerVerifiedAndLogin("Catalog Lead", leadEmail, PASSWORD);

		MvcResult createResult = this.mockMvc
			.perform(post("/api/v1/projects")
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("name", "ProjRem " + UUID.randomUUID()))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		UUID projectId = readId(createResult, "id");

		MvcResult componentResult = this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/components", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("name", "Comp1"))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		UUID componentId = readId(componentResult, "id");

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/components", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(patch("/api/v1/projects/{projectId}/components/{componentId}", projectId, componentId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("name", "Comp2"))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(delete("/api/v1/projects/{projectId}/components/{componentId}", projectId, componentId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());

		MvcResult labelResult = this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/labels", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("name", "lbl1", "color", "#112233"))))
			.andExpect(status().is2xxSuccessful())
			.andReturn();
		UUID labelId = readId(labelResult, "id");

		this.mockMvc
			.perform(get("/api/v1/projects/{projectId}/labels", projectId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(patch("/api/v1/projects/{projectId}/labels/{labelId}", projectId, labelId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("name", "lbl2"))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc
			.perform(delete("/api/v1/projects/{projectId}/labels/{labelId}", projectId, labelId)
				.header("Authorization", bearer(leadToken)))
			.andExpect(status().is2xxSuccessful());
	}

	private UUID readId(MvcResult result, String field) throws Exception {
		String value = this.objectMapper.readTree(result.getResponse().getContentAsString()).path(field).asString();
		return UUID.fromString(value);
	}

	private UUID findMemberId(MvcResult result, String email) throws Exception {
		var members = this.objectMapper.readTree(result.getResponse().getContentAsString()).path("members");
		for (int i = 0; i < members.size(); i++) {
			var member = members.get(i);
			if (email.equalsIgnoreCase(member.path("user").path("email").asString())) {
				return UUID.fromString(member.path("id").asString());
			}
		}
		throw new AssertionError("Member not found for " + email);
	}

	private UUID findInvitationId(MvcResult result, String email) throws Exception {
		var invitations = this.objectMapper.readTree(result.getResponse().getContentAsString());
		for (int i = 0; i < invitations.size(); i++) {
			var invitation = invitations.get(i);
			if (email.equalsIgnoreCase(invitation.path("email").asString())) {
				return UUID.fromString(invitation.path("id").asString());
			}
		}
		throw new AssertionError("Invitation not found for " + email);
	}

	private String extractInvitationToken(ArgumentCaptor<SimpleMailMessage> mailCaptor, String email) {
		return mailCaptor.getAllValues()
			.stream()
			.filter((message) -> message.getTo() != null && Arrays.asList(message.getTo()).contains(email))
			.map(SimpleMailMessage::getText)
			.filter((text) -> text != null && text.contains("/invitations/"))
			.map((text) -> text.substring(text.indexOf("/invitations/") + "/invitations/".length())
				.trim()
				.split("\\s+")[0])
			.findFirst()
			.orElseThrow(() -> new AssertionError("Invitation email not captured for " + email));
	}

}
