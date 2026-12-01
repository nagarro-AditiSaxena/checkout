package com.example.checkout.auth;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.checkout.api.ApiException;
import com.example.checkout.persistence.UserEntity;
import com.example.checkout.persistence.UserRepository;
import com.example.checkout.security.JwtTokenService;

@Service
public class AuthService {

	private final UserRepository users;
	private final PasswordEncoder passwordEncoder;
	private final JwtTokenService tokens;

	public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtTokenService tokens) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.tokens = tokens;
	}

	@Transactional
	public AuthResponse register(RegisterRequest request) {
		String email = normalizeEmail(request.email());
		if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_password", "Password is too long.");
		}
		if (users.existsByEmail(email)) {
			throw duplicateEmail();
		}

		UserEntity user = new UserEntity(UUID.randomUUID(), email, passwordEncoder.encode(request.password()));
		try {
			users.saveAndFlush(user);
		} catch (DataIntegrityViolationException exception) {
			throw duplicateEmail();
		}
		return response(user);
	}

	@Transactional(readOnly = true)
	public AuthResponse login(LoginRequest request) {
		UserEntity user = users.findByEmail(normalizeEmail(request.email()))
				.filter(candidate -> passwordEncoder.matches(request.password(), candidate.getPasswordHash()))
				.orElseThrow(() -> new ApiException(
						HttpStatus.UNAUTHORIZED, "invalid_credentials", "Email or password is incorrect."));
		return response(user);
	}

	@Transactional(readOnly = true)
	public UserView getCurrentUser(UUID userId) {
		UserEntity user = users.findById(userId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "User was not found."));
		return new UserView(user.getId(), user.getEmail());
	}

	private AuthResponse response(UserEntity user) {
		return new AuthResponse(new UserView(user.getId(), user.getEmail()),
				tokens.createToken(user), "Bearer", tokens.getExpiresInSeconds());
	}

	private static String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

	private static ApiException duplicateEmail() {
		return new ApiException(HttpStatus.CONFLICT, "email_already_registered", "Email is already registered.");
	}
}
