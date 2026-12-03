package ru.tsu.bugtracker.auth;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import ru.tsu.bugtracker.BaseIntegrationTest;
import ru.tsu.bugtracker.user.User;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end coverage for the authentication lifecycle, the current-user profile
 * endpoints and the administrative user/audit endpoints.
 */
class AuthAdminProfileIntegrationTest extends BaseIntegrationTest {

	@Test
	void authLifecycle_registerLoginRefreshLogoutAndUnauthorized() throws Exception {
		this.mockMvc.perform(get("/api/v1/users/me"))
			.andExpect(status().isUnauthorized());

		String email = uniqueEmail("auth-lifecycle");
		String password = "Password123!";

		this.mockMvc
			.perform(post("/api/v1/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"email", email,
						"password", password,
						"fullName", "Auth Lifecycle"))))
			.andExpect(status().isCreated());

		this.mockMvc
			.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", email, "password", password))))
			.andExpect(status().is4xxClientError());

		User user = this.userRepository.findByEmailIgnoreCase(email)
			.orElseThrow(() -> new IllegalStateException("Registered user not found: " + email));
		user.setEmailVerified(true);
		this.userRepository.save(user);

		MvcResult loginResult = this.mockMvc
			.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", email, "password", password))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessToken").isNotEmpty())
			.andExpect(jsonPath("$.refreshToken").isNotEmpty())
			.andReturn();

		String refreshToken = readToken(loginResult, "refreshToken");

		MvcResult refreshResult = this.mockMvc
			.perform(post("/api/v1/auth/refresh")
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("refreshToken", refreshToken))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessToken").isNotEmpty())
			.andExpect(jsonPath("$.refreshToken").isNotEmpty())
			.andReturn();

		String accessToken = readToken(refreshResult, "accessToken");
		String rotatedRefreshToken = readToken(refreshResult, "refreshToken");

		this.mockMvc
			.perform(post("/api/v1/auth/logout")
				.header("Authorization", bearer(accessToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("refreshToken", rotatedRefreshToken))))
			.andExpect(status().isNoContent());
	}

	@Test
	void profileAndNotificationSettings_updateAndChangePassword() throws Exception {
		String email = uniqueEmail("profile");
		String originalPassword = "Password123!";
		String accessToken = registerVerifiedAndLogin("Profile User", email, originalPassword);

		this.mockMvc
			.perform(patch("/api/v1/users/me")
				.header("Authorization", bearer(accessToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("fullName", "Updated Profile User"))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.fullName").value("Updated Profile User"));

		this.mockMvc
			.perform(get("/api/v1/users/me/notification-settings")
				.header("Authorization", bearer(accessToken)))
			.andExpect(status().isOk());

		Map<String, Object> channels = Map.of("inApp", true, "email", true);
		Map<String, Object> events = Map.of(
				"bugCreated", channels,
				"bugAssigned", channels,
				"bugStatusChanged", channels,
				"bugCommented", channels,
				"mention", channels,
				"projectInvited", channels,
				"releasePublished", channels);

		this.mockMvc
			.perform(put("/api/v1/users/me/notification-settings")
				.header("Authorization", bearer(accessToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"inAppEnabled", true,
						"emailEnabled", false,
						"events", events))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.emailEnabled").value(false));

		String newPassword = "NewPassword456!";
		this.mockMvc
			.perform(put("/api/v1/users/me/password")
				.header("Authorization", bearer(accessToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"currentPassword", originalPassword,
						"newPassword", newPassword))))
			.andExpect(status().isOk());

		login(email, newPassword);
	}

	@Test
	void adminAndAudit_rbacBlockUnblockAndAuditLogs() throws Exception {
		String adminEmail = uniqueEmail("admin");
		String adminPassword = "AdminPass123!";
		String regularToken = registerVerifiedAndLogin("Admin Candidate", adminEmail, adminPassword);

		String targetEmail = uniqueEmail("target");
		String targetPassword = "TargetPass123!";
		registerVerifiedAndLogin("Blocked Target", targetEmail, targetPassword);

		this.mockMvc
			.perform(get("/api/v1/admin/users")
				.header("Authorization", bearer(regularToken)))
			.andExpect(status().isForbidden());

		User admin = this.userRepository.findByEmailIgnoreCase(adminEmail)
			.orElseThrow(() -> new IllegalStateException("Registered admin not found: " + adminEmail));
		admin.setAdmin(true);
		this.userRepository.save(admin);

		String adminToken = login(adminEmail, adminPassword);

		this.mockMvc
			.perform(get("/api/v1/admin/users")
				.header("Authorization", bearer(adminToken)))
			.andExpect(status().isOk());

		UUID targetId = this.userRepository.findByEmailIgnoreCase(targetEmail)
			.orElseThrow(() -> new IllegalStateException("Registered target not found: " + targetEmail))
			.getId();
		UUID adminId = admin.getId();

		this.mockMvc
			.perform(post("/api/v1/admin/users/" + targetId + "/block")
				.header("Authorization", bearer(adminToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("reason", "spam"))))
			.andExpect(status().isOk());

		this.mockMvc
			.perform(post("/api/v1/admin/users/" + adminId + "/block")
				.header("Authorization", bearer(adminToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("reason", "spam"))))
			.andExpect(status().is4xxClientError());

		this.mockMvc
			.perform(post("/api/v1/admin/users/" + targetId + "/unblock")
				.header("Authorization", bearer(adminToken)))
			.andExpect(status().isOk());

		this.mockMvc
			.perform(get("/api/v1/admin/audit-logs")
				.header("Authorization", bearer(adminToken)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items").isNotEmpty());
	}

	private String readToken(MvcResult result, String field) throws Exception {
		String token = this.objectMapper.readTree(result.getResponse().getContentAsString())
			.path(field)
			.asString();
		if (token == null || token.isBlank()) {
			throw new IllegalStateException("Response does not contain field: " + field);
		}
		return token;
	}

}
