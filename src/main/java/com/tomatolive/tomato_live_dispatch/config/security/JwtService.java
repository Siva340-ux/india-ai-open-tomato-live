package com.tomatolive.tomato_live_dispatch.security;

import com.tomatolive.tomato_live_dispatch.config.AppProperties;
import com.tomatolive.tomato_live_dispatch.domain.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey signingKey;

    public JwtService(AppProperties properties) {
        String secret = properties.getJwtSecret();
        if (secret == null || secret.length() < 32) {
            secret = "dev-only-secret-change-in-prod-min-32-chars!!";
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(String subjectId, Role role) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(subjectId)
                .claim("role", role.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(7, ChronoUnit.DAYS)))
                .signWith(signingKey)
                .compact();
    }

    public Claims parseAndValidate(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}