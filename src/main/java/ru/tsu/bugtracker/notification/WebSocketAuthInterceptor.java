package ru.tsu.bugtracker.notification;

import java.util.List;
import java.util.UUID;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

import ru.tsu.bugtracker.security.JwtService;

@Component
public class WebSocketAuthInterceptor implements ChannelInterceptor {

	private static final String AUTHORIZATION_HEADER = "Authorization";

	private static final String BEARER_PREFIX = "Bearer ";

	private final JwtService jwtService;

	public WebSocketAuthInterceptor(JwtService jwtService) {
		this.jwtService = jwtService;
	}

	@Override
	public Message<?> preSend(Message<?> message, MessageChannel channel) {
		StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);

		if (accessor != null && StompCommand.CONNECT.equals(accessor.getCommand())) {
			String header = accessor.getFirstNativeHeader(AUTHORIZATION_HEADER);
			if (header == null || !header.startsWith(BEARER_PREFIX)) {
				throw new MessagingException("Missing WebSocket JWT token");
			}

			String token = header.substring(BEARER_PREFIX.length()).trim();
			if (token.isEmpty()) {
				throw new IllegalArgumentException("Invalid WebSocket JWT token");
			}

			try {
				Claims claims = this.jwtService.parseAndValidateAccessToken(token);
				UUID userId = this.jwtService.extractUserId(claims);
				accessor.setUser(new UsernamePasswordAuthenticationToken(userId.toString(), null, List.of()));
			}
			catch (JwtException | IllegalArgumentException ex) {
				throw new MessagingException("Invalid WebSocket JWT token", ex);
			}
		}

		return message;
	}

}
