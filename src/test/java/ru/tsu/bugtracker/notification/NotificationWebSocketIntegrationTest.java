package ru.tsu.bugtracker.notification;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import ru.tsu.bugtracker.BaseIntegrationTest;
import tools.jackson.databind.JsonNode;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationWebSocketIntegrationTest extends BaseIntegrationTest {

	@Test
	void notificationsAndWebSocket_stompHandshakeAndSubscription() throws Exception {
		String password = "Password123!";
		String leadEmail = uniqueEmail("lead");
		String observerEmail = uniqueEmail("observer");
		String leadToken = registerVerifiedAndLogin("Lead User", leadEmail, password);
		String observerToken = registerVerifiedAndLogin("Observer User", observerEmail, password);

		MvcResult projectResult = this.mockMvc
			.perform(post("/api/v1/projects")
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("name", "WebSocket project " + UUID.randomUUID()))))
			.andExpect(status().isCreated())
			.andReturn();
		JsonNode projectBody = this.objectMapper
			.readTree(projectResult.getResponse().getContentAsString());
		String projectId = projectBody.path("id").asString();

		this.mockMvc
			.perform(post("/api/v1/projects/{projectId}/members", projectId)
				.header("Authorization", bearer(leadToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("email", observerEmail, "role", "OBSERVER"))))
			.andExpect(status().isOk());

		MvcResult notificationsResult = this.mockMvc
			.perform(get("/api/v1/notifications")
				.header("Authorization", bearer(observerToken)))
			.andExpect(status().isOk())
			.andReturn();
		JsonNode notificationsBody = this.objectMapper
			.readTree(notificationsResult.getResponse().getContentAsString());
		assertTrue(notificationsBody.path("unreadCount").asLong() >= 1,
				"Observer should have at least one unread notification");
		String notificationId = notificationsBody.path("items").path(0).path("id").asString();

		this.mockMvc
			.perform(post("/api/v1/notifications/{notificationId}/read", notificationId)
				.header("Authorization", bearer(observerToken)))
			.andExpect(status().isNoContent());

		this.mockMvc
			.perform(post("/api/v1/subscriptions")
				.header("Authorization", bearer(observerToken))
				.contentType(MediaType.APPLICATION_JSON)
				.content(toJson(Map.of("targetType", "PROJECT", "targetId", projectId))))
			.andExpect(status().isCreated());

		String wsUrl = "ws://localhost:" + this.port + "/ws";

		WebSocketStompClient unauthenticatedClient = new WebSocketStompClient(new StandardWebSocketClient());
		assertThrows(Exception.class, () -> unauthenticatedClient
			.connectAsync(wsUrl, new WebSocketHttpHeaders(), new StompHeaders(), new StompSessionHandlerAdapter() {
			})
			.get(5, TimeUnit.SECONDS));

		WebSocketStompClient authenticatedClient = new WebSocketStompClient(new StandardWebSocketClient());
		StompHeaders connectHeaders = new StompHeaders();
		connectHeaders.add("Authorization", bearer(observerToken));
		StompSession session = authenticatedClient
			.connectAsync(wsUrl, new WebSocketHttpHeaders(), connectHeaders, new StompSessionHandlerAdapter() {
			})
			.get(5, TimeUnit.SECONDS);
		assertTrue(session.isConnected());
		session.disconnect();
	}

}
