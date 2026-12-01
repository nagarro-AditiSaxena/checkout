package com.example.checkout.security;

import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

import com.example.checkout.persistence.UserEntity;

@Service
public class JwtTokenService {

	private final JwtEncoder jwtEncoder;
	private final String issuer;
	private final long expiresInSeconds;

	public JwtTokenService(
			JwtEncoder jwtEncoder,
			@Value("${security.jwt.issuer}") String issuer,
			@Value("${security.jwt.access-token-ttl-seconds}") long expiresInSeconds) {
		if (expiresInSeconds <= 0) {
			throw new IllegalArgumentException("JWT access-token lifetime must be positive.");
		}
		this.jwtEncoder = jwtEncoder;
		this.issuer = issuer;
		this.expiresInSeconds = expiresInSeconds;
	}

	public String createToken(UserEntity user) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(issuer)
				.subject(user.getId().toString())
				.issuedAt(now)
				.expiresAt(now.plusSeconds(expiresInSeconds))
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	public long getExpiresInSeconds() {
		return expiresInSeconds;
	}
}
