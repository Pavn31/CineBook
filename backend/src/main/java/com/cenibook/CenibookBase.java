package com.cenibook;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import java.util.Date;

// abstract class
public abstract class CenibookBase extends CenibookRequests {

    // field
    protected final JdbcTemplate db;
    // field
    protected final SecureRandom random = new SecureRandom();

    // injected field
    @Value("${cenibook.jwt.secret:}")
    protected String jwtSecret;

    // injected field
    @Value("${cenibook.jwt.expiration:86400000}")
    protected long jwtExpiration;

    // injected field
    @Value("${razorpay.key.id:}")
    protected String razorpayKey;

    // injected field
    @Value("${razorpay.key.secret:}")
    protected String razorpaySecret;

    // injected field
    @Value("${msg91.auth.key:}")
    protected String msg91AuthKey;

    // injected field
    @Value("${msg91.otp.template.id:}")
    protected String msg91OtpTemplateId;

    // injected field
    @Value("${msg91.otp.expiry.minutes:5}")
    protected int msg91OtpExpiryMinutes;

    // injected field
    @Value("${firebase.web.api.key:}")
    protected String firebaseWebApiKey;

    // injected field
    @Value("${dev.fixed.otp:}")
    protected String devFixedOtp;

    // injected field
    @Value("${ADMIN_API_KEY:}")
    protected String adminApiKey;

    // injected field
    @Value("${RAZORPAY_WEBHOOK_SECRET:}")
    protected String webhookSecret;

    // injected field
    @Value("${cenibook.cors.allowed-origins:http://localhost:5500}")
    protected String allowedOrigins;

    // injected field
    @Value("${google.places.api-key:}")
    protected String googlePlacesApiKey;

    // injected field
    @Value("${cenibook.cinema.default-city:}")
    protected String defaultCinemaCity;

    // injected field
    @Value("${tmdb.api-key:}")
    protected String tmdbApiKey;

    // field
    protected final ObjectMapper objectMapper = new ObjectMapper();

    // constructor
    public CenibookBase(JdbcTemplate db) {
        this.db = db;
    }

    // method
    protected void ensureDefaultShowSetup(Long movieId) {
        Long cinemaId = db.query("SELECT id FROM cinemas ORDER BY id LIMIT 1", rs -> rs.next() ? rs.getLong(1) : null);
        if (cinemaId == null) {
            db.update("""
                    INSERT INTO cinemas (name, address, city, published, created_at, updated_at)
                    VALUES ('CineBook Main Cinema', 'Main Street', 'Your City', TRUE, NOW(6), NOW(6))
                    """);
            cinemaId = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        }

        Long screenId = db.query("SELECT id FROM screens WHERE cinema_id = ? ORDER BY id LIMIT 1",
                rs -> rs.next() ? rs.getLong(1) : null, cinemaId);
        if (screenId == null) {
            db.update("""
                    INSERT INTO screens (cinema_id, name, capacity, created_at, updated_at)
                    VALUES (?, 'Main Screen', 144, NOW(6), NOW(6))
                    """, cinemaId);
            screenId = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        }

        Integer seatCount = db.queryForObject("SELECT COUNT(*) FROM seats WHERE screen_id = ?", Integer.class, screenId);
        if (seatCount == null || seatCount == 0) {
            String[] rows = {"A", "B", "C", "D", "E", "F", "G", "H", "J", "K", "L", "M"};
            for (String row : rows) {
                String section = "A".equals(row) || "B".equals(row) || "C".equals(row) || "D".equals(row)
                        || "E".equals(row) || "F".equals(row) || "G".equals(row) || "H".equals(row)
                        ? "STANDARD" : "BALCONY";
                for (int number = 1; number <= 12; number++) {
                    db.update("""
                            INSERT INTO seats (screen_id, seat_number, section, created_at, updated_at)
                            VALUES (?, ?, ?, NOW(6), NOW(6))
                            """, screenId, row + number, section);
                }
            }
        }

        LocalDate showDate = LocalDate.now();
        Integer showCount = db.queryForObject("""
                SELECT COUNT(*) FROM shows
                WHERE movie_id = ? AND screen_id = ? AND show_date = ? AND show_time = ?
                """, Integer.class, movieId, screenId, showDate, LocalTime.of(19, 0));
        if (showCount == null || showCount == 0) {
            db.update("""
                    INSERT INTO shows (movie_id, screen_id, show_date, show_time, price_paise, published, created_at, updated_at)
                    VALUES (?, ?, ?, ?, 25000, TRUE, NOW(6), NOW(6))
                    """, movieId, screenId, showDate, LocalTime.of(19, 0));
        }
    }

    // =====================================================
    // AUTHENTICATION HELPERS
    // =====================================================

    // method
    protected String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    // method
    protected String hashPassword(String password) {

        try {

            org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder encoder =
                    new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();

            return encoder.encode(password);

        // catch
        } catch (Exception e) {

            // throw exception
            throw new IllegalStateException(
                    "Unable to hash password",
                    e
            );
        }
    }

    // method
    protected boolean verifyPassword(
            String password,
            String encodedPassword
    ) {

        org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder encoder =
                new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();

        return encoder.matches(password, encodedPassword);
    }

    // method
    protected String generateToken(
            Long userId,
            String role
    ) {

        if (jwtSecret == null || jwtSecret.isBlank()) {
            // throw exception
            throw new IllegalStateException(
                    "JWT_SECRET is not configured"
            );
        }

        SecretKey key = Keys.hmacShaKeyFor(
                jwtSecret.getBytes(StandardCharsets.UTF_8)
        );

        Date now = new Date();

        Date expiry = new Date(
                now.getTime() + jwtExpiration
        );

        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("role", role)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(key)
                .compact();
    }

    // method
    protected Long getAuthenticatedUserId(String authorization) {

        if (authorization == null
                || !authorization.startsWith("Bearer ")) {

            // throw exception
            throw new UnauthorizedException(
                    "Authentication token is required"
            );
        }

        String token = authorization.substring(7);

        try {

            SecretKey key = Keys.hmacShaKeyFor(
                    jwtSecret.getBytes(StandardCharsets.UTF_8)
            );

            String subject = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload()
                    .getSubject();

            return Long.parseLong(subject);

        // catch
        } catch (Exception e) {

            // throw exception
            throw new UnauthorizedException(
                    "Invalid or expired token"
            );
        }
    }

    // method
    protected void requireOwner(Long userId) {

        List<Map<String, Object>> users = db.queryForList("""
                SELECT role
                FROM users
                WHERE id = ?
                """, userId);

        if (users.isEmpty()
                || !"OWNER".equals(
                        String.valueOf(users.get(0).get("role"))
                )) {

            // throw exception
            throw new UnauthorizedException("Owner access required");
        }
    }

    // =====================================================
    // PAYMENT HELPERS
    // =====================================================

    // method
    protected String hmacSha256(
            String secret,
            String payload
    ) {

        try {

            Mac mac = Mac.getInstance("HmacSHA256");

            mac.init(new javax.crypto.spec.SecretKeySpec(
                    secret.getBytes(StandardCharsets.UTF_8),
                    "HmacSHA256"
            ));

            byte[] hash = mac.doFinal(
                    payload.getBytes(StandardCharsets.UTF_8)
            );

            StringBuilder hex = new StringBuilder();

            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }

            return hex.toString();

        // catch
        } catch (Exception e) {

            // throw exception
            throw new IllegalStateException(
                    "Unable to generate payment signature",
                    e
            );
        }
    }

    // method
    protected Object[] combineParameters(
            List<Long> seatIds,
            Long showId
    ) {

        List<Object> parameters = new ArrayList<>(seatIds);
        parameters.add(showId);

        return parameters.toArray();
    }

    // =====================================================
    // CUSTOM EXCEPTIONS
    // =====================================================

    // custom exception
    protected static class UnauthorizedException
            extends RuntimeException {

        // constructor
        public UnauthorizedException(String message) {
            super(message);
        }
    }

    // exception handler
    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<?> handleUnauthorized(
            UnauthorizedException e
    ) {

        return ResponseEntity
                .status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", e.getMessage()));
    }

    // exception handler
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> handleBadRequest(
            IllegalArgumentException e
    ) {

        return ResponseEntity
                .badRequest()
                .body(Map.of("error", e.getMessage()));
    }

    // exception handler
    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> handleGeneralError(
            Exception e
    ) {

        e.printStackTrace();

        return ResponseEntity
                .internalServerError()
                .body(Map.of("error", "Internal server error"));
    }
}
