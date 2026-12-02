package ru.tsu.bugtracker;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import ru.tsu.bugtracker.auth.dto.LoginRequest;
import ru.tsu.bugtracker.auth.dto.RegisterRequest;
import ru.tsu.bugtracker.storage.S3StorageService;
import ru.tsu.bugtracker.user.User;
import ru.tsu.bugtracker.user.UserRepository;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.Mockito.lenient;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base class for integration tests that boot the full application context and
 * exercise the HTTP API through {@link MockMvc}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class BaseIntegrationTest {

	@LocalServerPort
	protected int port;

	@Autowired
	protected WebApplicationContext webApplicationContext;

	@Autowired
	protected ObjectMapper objectMapper;

	@Autowired
	protected UserRepository userRepository;

	@MockitoBean
	protected S3StorageService s3StorageService;

	@MockitoBean
	protected JavaMailSender javaMailSender;

	protected MockMvc mockMvc;

	@BeforeEach
	void setUpBase() {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(this.webApplicationContext)
			.apply(SecurityMockMvcConfigurers.springSecurity())
			.build();
		lenient().when(this.javaMailSender.createMimeMessage()).thenReturn(null);
	}

	protected String uniqueEmail(String prefix) {
		return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@test.local";
	}

	protected String registerVerifiedAndLogin(String fullName, String email, String password) {
		try {
			this.mockMvc
				.perform(post("/api/v1/auth/register")
					.contentType(MediaType.APPLICATION_JSON)
					.content(toJson(new RegisterRequest(email, password, fullName, null))))
				.andExpect(status().isCreated());
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to register user " + email, ex);
		}

		User user = this.userRepository.findByEmailIgnoreCase(email)
			.orElseThrow(() -> new IllegalStateException("Registered user not found: " + email));
		user.setEmailVerified(true);
		this.userRepository.save(user);

		return login(email, password);
	}

	protected String login(String email, String password) {
		String accessToken;
		try {
			MvcResult result = this.mockMvc
				.perform(post("/api/v1/auth/login")
					.contentType(MediaType.APPLICATION_JSON)
					.content(toJson(new LoginRequest(email, password))))
				.andExpect(status().isOk())
				.andReturn();
			accessToken = this.objectMapper.readTree(result.getResponse().getContentAsString())
				.path("accessToken")
				.asString();
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to log in as " + email, ex);
		}
		if (accessToken == null || accessToken.isBlank()) {
			throw new IllegalStateException("Login response does not contain an access token");
		}
		return accessToken;
	}

	protected String bearer(String token) {
		return "Bearer " + token;
	}

	protected String toJson(Object body) {
		return this.objectMapper.writeValueAsString(body);
	}

}
