package com.example.checkout.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.example.checkout.persistence.UserEntity;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

class JwtTokenServiceTests {

	private static final String ISSUER = "https://checkout.test";
	private static final String SECRET = "test-only-secret-never-used-outside-tests-123456";

	@Test
	void tokenContainsUserSubjectAndShortExpiry() {
		SecretKey secretKey = new SecretKeySpec(SECRET.getBytes(), "HmacSHA256");
		NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
		JwtTokenService tokens = new JwtTokenService(encoder, ISSUER, 900);
		UUID userId = UUID.randomUUID();
		UserEntity user = new UserEntity(userId, "user@example.com", "not-a-real-password-hash");

		String token = tokens.createToken(user);
		JwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey).macAlgorithm(MacAlgorithm.HS256).build();
		((NimbusJwtDecoder) decoder).setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
		Jwt claims = decoder.decode(token);

		assertEquals(userId.toString(), claims.getSubject());
		assertEquals(ISSUER, claims.getIssuer().toString());
		assertEquals(900, claims.getExpiresAt().getEpochSecond() - claims.getIssuedAt().getEpochSecond());
		assertTrue(claims.getExpiresAt().isAfter(Instant.now()));
	}
}
