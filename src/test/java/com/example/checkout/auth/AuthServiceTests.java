package com.example.checkout.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.example.checkout.api.ApiException;
import com.example.checkout.persistence.UserEntity;
import com.example.checkout.persistence.UserRepository;
import com.example.checkout.security.JwtTokenService;

class AuthServiceTests {

	private final UserRepository users = mock(UserRepository.class);
	private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
	private final JwtTokenService tokens = mock(JwtTokenService.class);
	private final AuthService authService = new AuthService(users, passwordEncoder, tokens);

	@Test
	void registerNormalizesEmailAndStoresHashedPassword() {
		RegisterRequest request = new RegisterRequest("Alice@Example.com", "long-enough-password");
		when(users.existsByEmail("alice@example.com")).thenReturn(false);
		when(users.saveAndFlush(any(UserEntity.class))).thenAnswer(call -> call.getArgument(0));
		when(tokens.createToken(any(UserEntity.class))).thenReturn("signed-token");
		when(tokens.getExpiresInSeconds()).thenReturn(900L);

		AuthResponse response = authService.register(request);

		assertEquals("alice@example.com", response.user().email());
		assertEquals("signed-token", response.accessToken());
		verify(users).saveAndFlush(argThat(user -> !user.getPasswordHash().equals(request.password())
				&& passwordEncoder.matches(request.password(), user.getPasswordHash())));
	}

	@Test
	void registerReturnsConflictWhenUniqueEmailConstraintRejectsInsert() {
		RegisterRequest request = new RegisterRequest("alice@example.com", "long-enough-password");
		when(users.existsByEmail(request.email())).thenReturn(false);
		when(users.saveAndFlush(any(UserEntity.class)))
				.thenThrow(new DataIntegrityViolationException("duplicate email"));

		ApiException exception = assertThrows(ApiException.class, () -> authService.register(request));

		assertEquals(HttpStatus.CONFLICT, exception.getStatus());
		assertEquals("email_already_registered", exception.getCode());
	}

	@Test
	void loginUsesSameErrorForUnknownEmailAndWrongPassword() {
		LoginRequest request = new LoginRequest("alice@example.com", "wrong-password");
		when(users.findByEmail(request.email())).thenReturn(Optional.empty());

		ApiException exception = assertThrows(ApiException.class, () -> authService.login(request));

		assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatus());
		assertEquals("invalid_credentials", exception.getCode());
	}
}
