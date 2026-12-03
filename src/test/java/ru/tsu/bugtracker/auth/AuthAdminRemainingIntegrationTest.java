package ru.tsu.bugtracker.auth;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;

import ru.tsu.bugtracker.BaseIntegrationTest;
import ru.tsu.bugtracker.user.User;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthAdminRemainingIntegrationTest extends BaseIntegrationTest {

	private static final String INITIAL_PASSWORD = "Password123!";

	private static final String RESET_PASSWORD = "NewPassword123!";

	@Test
	void healthAndAuthEmailFlows() throws Exception {
		this.mockMvc.perform(get("/api/v1/health"))
			.andExpect(status().isOk());

		String email = uniqueEmail("auth-flow");
		this.mockMvc.perform(post("/api/v1/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"email", email,
						"password", INITIAL_PASSWORD,
						"fullName", "Auth Flow User"))))
			.andExpect(status().isCreated());

		this.mockMvc.perform(post("/api/v1/auth/resend-verification")
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", email))))
			.andExpect(status().isConflict());

		String verifyToken = extractToken(captureLastMail());
		this.mockMvc.perform(post("/api/v1/auth/verify-email")
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("token", verifyToken))))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc.perform(post("/api/v1/auth/password-reset/request")
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", email))))
			.andExpect(status().isAccepted());

		String resetToken = extractToken(captureLastMail());
		this.mockMvc.perform(post("/api/v1/auth/password-reset/confirm")
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"token", resetToken,
						"newPassword", RESET_PASSWORD))))
			.andExpect(status().is2xxSuccessful());

		login(email, RESET_PASSWORD);
	}

	@Test
	void adminRemainingEndpoints() throws Exception {
		String adminEmail = uniqueEmail("admin");
		registerVerifiedAndLogin("Admin User", adminEmail, INITIAL_PASSWORD);

		User admin = this.userRepository.findByEmailIgnoreCase(adminEmail)
			.orElseThrow(() -> new IllegalStateException("Admin user not found: " + adminEmail));
		admin.setAdmin(true);
		this.userRepository.save(admin);
		String adminToken = login(adminEmail, INITIAL_PASSWORD);

		String targetEmail = uniqueEmail("target");
		this.mockMvc.perform(post("/api/v1/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of(
						"email", targetEmail,
						"password", INITIAL_PASSWORD,
						"fullName", "Target User"))))
			.andExpect(status().isCreated());

		UUID targetId = this.userRepository.findByEmailIgnoreCase(targetEmail)
			.orElseThrow(() -> new IllegalStateException("Target user not found: " + targetEmail))
			.getId();

		this.mockMvc.perform(get("/api/v1/admin/users/{userId}", targetId)
				.header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
			.andExpect(status().isOk());

		this.mockMvc.perform(post("/api/v1/admin/users/{userId}/verify-email", targetId)
				.header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
			.andExpect(status().is2xxSuccessful());

		this.mockMvc.perform(post("/api/v1/admin/users/{userId}/password-reset", targetId)
				.header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
			.andExpect(status().isAccepted());

		this.mockMvc.perform(patch("/api/v1/admin/users/{userId}/admin-role", targetId)
				.header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("isAdmin", true))))
			.andExpect(status().isOk());

		this.mockMvc.perform(patch("/api/v1/admin/users/{userId}/admin-role", targetId)
				.header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("isAdmin", false))))
			.andExpect(status().isOk());

		this.mockMvc.perform(post("/api/v1/admin/users/{userId}/deactivate", targetId)
				.header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("reason", "Offboarded"))))
			.andExpect(status().is2xxSuccessful());
	}

	private SimpleMailMessage captureLastMail() {
		ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(this.javaMailSender, atLeastOnce()).send(captor.capture());
		return captor.getValue();
	}

	private String extractToken(SimpleMailMessage message) {
		String text = message.getText();
		assertNotNull(text, "Mail text must not be null");
		int tokenIndex = text.indexOf("token=");
		assertTrue(tokenIndex >= 0, "Mail text must contain token=");

		String remainder = text.substring(tokenIndex + "token=".length());
		int end = remainder.length();
		for (int i = 0; i < remainder.length(); i++) {
			if (Character.isWhitespace(remainder.charAt(i))) {
				end = i;
				break;
			}
		}

		String token = remainder.substring(0, end);
		assertFalse(token.isBlank(), "Token must not be blank");
		return token;
	}

}
