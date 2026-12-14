package com.cenibook;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

// abstract class
public abstract class CenibookPublicAndAuth extends CenibookBase {

    // constructor
    public CenibookPublicAndAuth(JdbcTemplate db) {
        super(db);
    }
    // method
    private String smsDestination(String mobile) {
        String value = mobile == null ? "" : mobile.trim();
        if (value.startsWith("+")) return value;
        String digits = value.replaceAll("\\D", "");
        if (digits.startsWith("00")) return "+" + digits.substring(2);
        if (digits.length() == 10) return "+91" + digits;
        if (digits.length() == 12 && digits.startsWith("91")) return "+" + digits;
        return value;
    }

    // method
    private Map<?, ?> sendMsg91Otp(String mobile) {
        if (msg91AuthKey == null || msg91AuthKey.isBlank()
                || msg91OtpTemplateId == null || msg91OtpTemplateId.isBlank()) {
            // throw exception
            throw new IllegalArgumentException(
                    "MSG91 is not configured. Set MSG91_AUTH_KEY and MSG91_OTP_TEMPLATE_ID in backend/.env");
        }
        try {
            Map<?, ?> response = RestClient.create("https://control.msg91.com")
                    .post()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v5/otp")
                            .queryParam("template_id", msg91OtpTemplateId)
                            .queryParam("mobile", smsDestination(mobile))
                            .queryParam("otp_length", "6")
                            .queryParam("otp_expiry", String.valueOf(msg91OtpExpiryMinutes))
                            .queryParam("realTimeResponse", "1")
                            .build())
                    .header("authkey", msg91AuthKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of())
                    .retrieve()
                    .body(Map.class);
            if (response == null || !"success".equalsIgnoreCase(String.valueOf(response.get("type")))) {
                // throw exception
                throw new IllegalArgumentException("MSG91 could not send the OTP.");
            }
            return response;
        // catch
        } catch (RestClientResponseException e) {
            // throw exception
            throw new IllegalArgumentException("MSG91 OTP send failed: " + e.getResponseBodyAsString());
        }
    }

    // method
    private void verifyMsg91Otp(String mobile, String otp) {
        if (msg91AuthKey == null || msg91AuthKey.isBlank()) {
            // throw exception
            throw new IllegalArgumentException("MSG91 is not configured. Set MSG91_AUTH_KEY in backend/.env");
        }
        try {
            Map<?, ?> response = RestClient.create("https://control.msg91.com")
                    .get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v5/otp/verify")
                            .queryParam("otp", otp)
                            .queryParam("mobile", smsDestination(mobile))
                            .build())
                    .header("authkey", msg91AuthKey)
                    .retrieve()
                    .body(Map.class);
            if (response == null || !"success".equalsIgnoreCase(String.valueOf(response.get("type")))) {
                // throw exception
                throw new UnauthorizedException("Invalid or expired OTP");
            }
        // catch
        } catch (RestClientResponseException e) {
            // throw exception
            throw new UnauthorizedException("MSG91 OTP verification failed");
        }
    }

    // method
    private void verifyFirebaseIdToken(String mobile, String idToken) {
        if (idToken == null || idToken.isBlank() || firebaseWebApiKey == null || firebaseWebApiKey.isBlank()) {
            // throw exception
            throw new UnauthorizedException("Firebase phone verification is not configured");
        }
        try {
            Map<?, ?> response = RestClient.create("https://identitytoolkit.googleapis.com")
                    .post()
                    .uri(uriBuilder -> uriBuilder
                            .path("/v1/accounts:lookup")
                            .queryParam("key", firebaseWebApiKey)
                            .build())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("idToken", idToken))
                    .retrieve()
                    .body(Map.class);
            Object users = response == null ? null : response.get("users");
            if (!(users instanceof List<?> userList) || userList.isEmpty()
                    || !(userList.get(0) instanceof Map<?, ?> firebaseUser)) {
                // throw exception
                throw new UnauthorizedException("Firebase phone verification failed");
            }
            String verifiedPhone = String.valueOf(firebaseUser.get("phoneNumber"));
            if (!smsDestination(mobile).equals(verifiedPhone)) {
                // throw exception
                throw new UnauthorizedException("Verified phone number does not match booking mobile");
            }
        // catch
        } catch (RestClientResponseException e) {
            // throw exception
            throw new UnauthorizedException("Firebase phone verification failed");
        }
    }

    // =====================================================
    // HEALTH
    // =====================================================

    // REST method
    @GetMapping("/health")
    public Map<String, Object> health() {

        return Map.of(
                "status", "UP",
                "application", "CineBook",
                "timestamp", LocalDateTime.now().toString()
        );
    }

    // =====================================================
    // MOVIES
    // =====================================================

    // REST method
    @GetMapping("/movies")
    public List<Map<String, Object>> getMovies(
            @RequestParam(required = false) String search
    ) {

        if (search == null || search.isBlank()) {

            return db.queryForList("""
                    SELECT id, tmdb_id, title, original_title,
                           overview, poster_path, backdrop_path,
                           release_date, runtime, vote_average,
                           vote_count, popularity, genres_json,
                           original_language, trailer_key, catalog_category
                    FROM movies
                    WHERE active = TRUE
                    ORDER BY popularity DESC, title
                    """);
        }

        return db.queryForList("""
                SELECT id, tmdb_id, title, original_title,
                       overview, poster_path, backdrop_path,
                       release_date, runtime, vote_average,
                       vote_count, popularity, genres_json,
                       original_language, trailer_key, catalog_category
                FROM movies
                WHERE active = TRUE
                  AND (title LIKE ?
                   OR original_title LIKE ?
                  )
                ORDER BY popularity DESC, title
                """,
                "%" + search + "%",
                "%" + search + "%"
        );
    }

    // REST method
    @GetMapping("/movies/{id}")
    public Map<String, Object> getMovie(@PathVariable Long id) {

        List<Map<String, Object>> result = db.queryForList("""
                SELECT id, tmdb_id, title, original_title,
                       overview, poster_path, backdrop_path,
                       release_date, runtime, vote_average,
                       vote_count, popularity, genres_json,
                       original_language, trailer_key, catalog_category
                FROM movies
                WHERE id = ?
                  AND active = TRUE
                """, id);

        if (result.isEmpty()) {
            // throw exception
            throw new IllegalArgumentException("Movie not found");
        }

        return result.get(0);
    }

    // =====================================================
    // CINEMAS
    // =====================================================

    // REST method
    @GetMapping("/cinemas")
    public List<Map<String, Object>> getCinemas(
            @RequestParam(required = false) String city
    ) {

        if (city == null || city.isBlank()) {

            return db.queryForList("""
                    SELECT id, name, address, city,
                           latitude, longitude
                    FROM cinemas
                    WHERE published = TRUE
                    ORDER BY name
                    """);
        }

        return db.queryForList("""
                SELECT id, name, address, city,
                       latitude, longitude
                FROM cinemas
                WHERE published = TRUE AND city = ?
                ORDER BY name
                """, city);
    }

    // REST method
    @GetMapping("/cinemas/live")
    public Map<String, Object> getLiveCinemas(
            @RequestParam(required = false) String city
    ) {
        if (googlePlacesApiKey == null || googlePlacesApiKey.isBlank()) {
            // throw exception
            throw new IllegalArgumentException("Live cinema updates are not configured. Add GOOGLE_PLACES_API_KEY to backend/.env");
        }

        String searchCity = city == null || city.isBlank() ? defaultCinemaCity : city.trim();
        if (searchCity == null || searchCity.isBlank()) {
            // throw exception
            throw new IllegalArgumentException("Provide a city or configure CINEMA_DEFAULT_CITY in backend/.env");
        }

        Map<?, ?> payload = RestClient.create("https://places.googleapis.com")
                .post()
                .uri("/v1/places:searchText")
                .header("X-Goog-Api-Key", googlePlacesApiKey)
                .header("X-Goog-FieldMask", "places.id,places.displayName,places.formattedAddress,places.location,places.googleMapsUri,places.businessStatus")
                .body(Map.of(
                        "textQuery", "cinemas in " + searchCity,
                        "includedType", "movie_theater",
                        "maxResultCount", 20
                ))
                .retrieve()
                .body(Map.class);

        List<Map<String, Object>> cinemas = new ArrayList<>();
        Object places = payload == null ? null : payload.get("places");
        if (places instanceof List<?> placeList) {
            for (Object item : placeList) {
                if (!(item instanceof Map<?, ?> place)) continue;
                Map<String, Object> cinema = new LinkedHashMap<>();
                cinema.put("placeId", place.get("id"));
                Object displayName = place.get("displayName");
                cinema.put("name", displayName instanceof Map<?, ?> name ? name.get("text") : displayName);
                cinema.put("address", place.get("formattedAddress"));
                cinema.put("mapsUrl", place.get("googleMapsUri"));
                cinema.put("businessStatus", place.get("businessStatus"));
                Object location = place.get("location");
                if (location instanceof Map<?, ?> coordinates) {
                    cinema.put("latitude", coordinates.get("latitude"));
                    cinema.put("longitude", coordinates.get("longitude"));
                }
                cinemas.add(cinema);
            }
        }

        return Map.of("city", searchCity, "source", "Google Places API (New)", "cinemas", cinemas);
    }

    // =====================================================
    // SHOWS
    // =====================================================

    // REST method
    @GetMapping("/shows")
    public List<Map<String, Object>> getShows(
            @RequestParam(required = false) Long movieId,
            @RequestParam(required = false) Long cinemaId,
            @RequestParam(required = false) String date
    ) {

        LocalDate selectedDate = date == null
                ? LocalDate.now()
                : LocalDate.parse(date);

        StringBuilder sql = new StringBuilder("""
                SELECT sh.id AS show_id,
                       sh.show_date,
                       sh.show_time,
                       sh.price_paise,
                       m.id AS movie_id,
                       m.title,
                       m.poster_path,
                       m.backdrop_path,
                       m.original_language,
                       m.genres_json,
                       m.runtime,
                       c.id AS cinema_id,
                       c.name AS cinema_name,
                       c.address,
                       c.city,
                       sc.id AS screen_id,
                       sc.name AS screen_name
                FROM shows sh
                JOIN movies m ON m.id = sh.movie_id
                JOIN screens sc ON sc.id = sh.screen_id
                JOIN cinemas c ON c.id = sc.cinema_id
                WHERE sh.published = TRUE
                  AND sh.show_date = ?
                  AND c.published = TRUE
                  AND m.active = TRUE
                """);

        List<Object> params = new ArrayList<>();
        params.add(selectedDate);

        if (movieId != null) {
            sql.append(" AND m.id = ?");
            params.add(movieId);
        }

        if (cinemaId != null) {
            sql.append(" AND c.id = ?");
            params.add(cinemaId);
        }

        sql.append(" ORDER BY c.name, sh.show_time");

        return db.queryForList(sql.toString(), params.toArray());
    }

    // REST method
    @GetMapping("/shows/{id}")
    public Map<String, Object> getShow(@PathVariable Long id) {

        List<Map<String, Object>> result = db.queryForList("""
                SELECT sh.id AS show_id,
                       sh.show_date,
                       sh.show_time,
                       sh.price_paise,
                       m.id AS movie_id,
                       m.title,
                       m.poster_path,
                       m.backdrop_path,
                       m.runtime,
                       c.id AS cinema_id,
                       c.name AS cinema_name,
                       c.address,
                       c.city,
                       sc.id AS screen_id,
                       sc.name AS screen_name
                FROM shows sh
                JOIN movies m ON m.id = sh.movie_id
                JOIN screens sc ON sc.id = sh.screen_id
                JOIN cinemas c ON c.id = sc.cinema_id
                WHERE sh.id = ?
                  AND sh.published = TRUE
                  AND c.published = TRUE
                  AND m.active = TRUE
                """, id);

        if (result.isEmpty()) {
            // throw exception
            throw new IllegalArgumentException("Show not found");
        }

        return result.get(0);
    }

    // =====================================================
    // SEATS
    // =====================================================

    // REST method
    @GetMapping("/shows/{showId}/seats")
    public List<Map<String, Object>> getSeats(
            @PathVariable Long showId
    ) {

        return db.queryForList("""
                SELECT s.id,
                       s.seat_number,
                       s.section,
                       CASE
                           WHEN b.id IS NOT NULL THEN TRUE
                           ELSE FALSE
                       END AS booked
                FROM shows sh
                JOIN movies m ON m.id = sh.movie_id
                JOIN screens sc ON sc.id = sh.screen_id
                JOIN cinemas c ON c.id = sc.cinema_id
                JOIN seats s ON s.screen_id = sc.id
                LEFT JOIN booking_seats bs ON bs.seat_id = s.id
                LEFT JOIN bookings b
                    ON b.id = bs.booking_id
                    AND b.show_id = sh.id
                    AND b.status IN (
                        'CREATED',
                        'PAYMENT_PENDING',
                        'PAID'
                    )
                    AND (
                        b.status = 'PAID'
                        OR b.expires_at > NOW()
                    )
                WHERE sh.id = ?
                  AND sh.published = TRUE
                  AND m.active = TRUE
                  AND c.published = TRUE
                ORDER BY s.section, s.seat_number
                """, showId);
    }

    // =====================================================
    // AUTHENTICATION
    // =====================================================

    // REST method
    @PostMapping("/auth/register")
    public ResponseEntity<?> register(
            @RequestBody RegisterRequest request
    ) {
        String email = normalizeEmail(request.email());
        String mobile = request.mobile() == null ? "" : request.mobile().trim();

        if (request.fullName() == null || request.fullName().isBlank()
                || mobile.isBlank()
                || email.isBlank()
                || request.password() == null
                || request.password().length() < 8) {

            // throw exception
            throw new IllegalArgumentException(
                    "Valid email and password of at least 8 characters are required"
            );
        }

        Integer existing = db.queryForObject("""
                SELECT COUNT(*)
                FROM users
                WHERE LOWER(TRIM(email)) = ? OR mobile = ?
                """, Integer.class, email, mobile);

        if (existing != null && existing > 0) {
            // throw exception
            throw new IllegalArgumentException("Account already exists. Use Forgot password to recover it.");
        }

        String passwordHash = hashPassword(request.password());

        db.update("""
                INSERT INTO users (
                    full_name,
                    email,
                    mobile,
                    password_hash,
                    role,
                    created_at,
                    updated_at
                )
                VALUES (?, ?, ?, ?, 'CUSTOMER', NOW(6), NOW(6))
                """,
                request.fullName(),
                email,
                mobile,
                passwordHash
        );

        Long userId = db.queryForObject(
                "SELECT LAST_INSERT_ID()",
                Long.class
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(
                Map.of(
                        "message", "Registration successful",
                        "userId", userId
                )
        );
    }

    // REST method
    @PostMapping("/auth/login")
    public Map<String, Object> login(
            @RequestBody LoginRequest request
    ) {
        String email = normalizeEmail(request.email());

        List<Map<String, Object>> users = db.queryForList("""
                SELECT id, full_name, email, mobile, password_hash, role, enabled
                FROM users
                WHERE LOWER(TRIM(email)) = ?
                """, email);

        if (users.isEmpty()) {
            // throw exception
            throw new UnauthorizedException("Invalid email or password");
        }

        Map<String, Object> user = users.get(0);

        String storedHash = String.valueOf(user.get("password_hash"));

        if (!verifyPassword(request.password(), storedHash)
                || !Boolean.TRUE.equals(user.get("enabled"))) {
            // throw exception
            throw new UnauthorizedException("Invalid email or password");
        }

        Long userId = ((Number) user.get("id")).longValue();

        String token = generateToken(
                userId,
                String.valueOf(user.get("role"))
        );

        Map<String, Object> userResponse = new LinkedHashMap<>();

userResponse.put("id", userId);
userResponse.put("fullName", user.get("full_name"));
userResponse.put("email", user.get("email"));
userResponse.put("mobile", user.get("mobile"));
userResponse.put("role", user.get("role"));

Map<String, Object> response = new LinkedHashMap<>();
response.put("token", token);
response.put("user", userResponse);

return response;
    }

    // REST method
    @GetMapping("/auth/me")
    public Map<String, Object> getCurrentUser(
            @RequestHeader(
                    value = "Authorization",
                    required = false
            ) String authorization
    ) {

        Long userId = getAuthenticatedUserId(authorization);

        List<Map<String, Object>> users = db.queryForList("""
                SELECT id, full_name, email, mobile, role, created_at
                FROM users
                WHERE id = ?
                """, userId);

        if (users.isEmpty()) {
            // throw exception
            throw new UnauthorizedException("User not found");
        }

        return users.get(0);
    }

    // =====================================================
    // OTP VERIFICATION
    // =====================================================

    // REST method
    @PostMapping("/auth/otp/send")
    public Map<String, Object> sendOtp(
            @RequestBody OtpSendRequest request
    ) {

        if (request.mobile() == null
                || request.mobile().isBlank()) {

            // throw exception
            throw new IllegalArgumentException("Mobile number is required");
        }

        if (devFixedOtp != null && !devFixedOtp.isBlank()) {
            return Map.of("message", "OTP sent successfully", "expiresInMinutes", 5);
        }
        Map<?, ?> msg91Response = sendMsg91Otp(request.mobile());
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("message", "OTP sent successfully");
        response.put("expiresInMinutes", msg91OtpExpiryMinutes);
        response.put("requestId", msg91Response.get("request_id"));

        return response;
    }

    // REST method
    @PostMapping("/auth/otp/verify")
    public Map<String, Object> verifyOtp(
            @RequestBody OtpVerifyRequest request
    ) {

        if (devFixedOtp != null && !devFixedOtp.isBlank()
                && devFixedOtp.equals(request.otp())) {
            return Map.of("message", "Mobile number verified", "verified", true);
        }
        if (request.firebaseIdToken() == null || request.firebaseIdToken().isBlank()) {
            // throw exception
            throw new UnauthorizedException("Firebase verification is required");
        }
        verifyFirebaseIdToken(request.mobile(), request.firebaseIdToken());

        return Map.of(
                "message", "Mobile number verified",
                "verified", true
        );
    }

    // REST method
    @PostMapping("/auth/password-reset/request")
    public Map<String, Object> requestPasswordReset(@RequestBody PasswordResetRequest request) {
        String email = request.email() == null ? "" : request.email().trim().toLowerCase();
        String mobile = request.mobile() == null ? "" : request.mobile().trim();
        if (email.isBlank() || mobile.isBlank()) {
            // throw exception
            throw new IllegalArgumentException("Email and registered mobile number are required");
        }

        Integer matches = db.queryForObject(
                "SELECT COUNT(*) FROM users WHERE LOWER(TRIM(email)) = ? AND mobile = ?",
                Integer.class, email, mobile);
        if (matches == null || matches == 0) {
            // throw exception
            throw new IllegalArgumentException("No account matches that email and mobile number");
        }

        Map<?, ?> msg91Response = sendMsg91Otp(mobile);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("message", "Reset OTP sent successfully");
        response.put("expiresInMinutes", msg91OtpExpiryMinutes);
        response.put("requestId", msg91Response.get("request_id"));
        return response;
    }

    // REST method
    @PostMapping("/auth/password-reset/confirm")
    @Transactional
    public Map<String, Object> confirmPasswordReset(@RequestBody PasswordResetConfirmRequest request) {
        String email = request.email() == null ? "" : request.email().trim().toLowerCase();
        String mobile = request.mobile() == null ? "" : request.mobile().trim();
        String otp = request.otp() == null ? "" : request.otp().trim();
        if (email.isBlank() || mobile.isBlank() || otp.isBlank()
                || request.newPassword() == null || request.newPassword().length() < 8) {
            // throw exception
            throw new IllegalArgumentException("Email, mobile, OTP and a password of at least 8 characters are required");
        }

        Integer matches = db.queryForObject(
                "SELECT COUNT(*) FROM users WHERE LOWER(TRIM(email)) = ? AND mobile = ?",
                Integer.class, email, mobile);
        // throw exception
        if (matches == null || matches == 0) throw new UnauthorizedException("Invalid password reset details");

        verifyMsg91Otp(mobile, otp);

        db.update("UPDATE users SET password_hash = ?, enabled = TRUE, updated_at = NOW(6) WHERE LOWER(TRIM(email)) = ? AND mobile = ?",
                hashPassword(request.newPassword()), email, mobile);
        return Map.of("message", "Password reset successfully");
    }

    // =====================================================
    // BOOKINGS
    // =====================================================
}
