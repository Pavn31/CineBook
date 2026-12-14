package com.cenibook;

import com.razorpay.Payment;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import java.util.Date;

// abstract class
public abstract class CenibookOwnerAndAdmin extends CenibookBookingAndPayment {

    // constructor
    public CenibookOwnerAndAdmin(JdbcTemplate db) {
        super(db);
    }

    // =====================================================
    // OWNER PAYMENT SETTINGS
    // =====================================================

    // method
    private Map<?, ?> tmdbGet(String path, Map<String, Object> parameters) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(10_000);
        requestFactory.setReadTimeout(20_000);
        RestClient client = RestClient.builder()
                .baseUrl("https://api.themoviedb.org")
                .requestFactory(requestFactory)
                .build();
        RestClient.RequestHeadersUriSpec<?> get = client.get();
        boolean bearerToken = tmdbApiKey.trim().length() > 100;
        RestClient.RequestHeadersSpec<?> request;
        if (bearerToken) {
            request = get.uri(uriBuilder -> {
                uriBuilder.path(path);
                parameters.forEach(uriBuilder::queryParam);
                return uriBuilder.build();
            }).header("Authorization", "Bearer " + tmdbApiKey.trim());
        } else {
            request = get.uri(uriBuilder -> {
                uriBuilder.path(path).queryParam("api_key", tmdbApiKey.trim());
                parameters.forEach(uriBuilder::queryParam);
                return uriBuilder.build();
            });
        }
        try {
            return request.retrieve().body(Map.class);
        // catch
        } catch (RestClientResponseException e) {
            String detail = e.getResponseBodyAsString();
            if (detail == null || detail.isBlank()) detail = e.getStatusText();
            if (e.getStatusCode().value() == 401) {
                // throw exception
                throw new IllegalArgumentException(
                        "TMDB rejected TMDB_API_KEY. Replace it with a valid TMDB API key or v4 Read Access Token in backend/.env, then restart the backend.");
            }
            // throw exception
            throw new IllegalArgumentException(
                    "TMDB request failed (HTTP " + e.getStatusCode().value() + "): " + detail);
        // catch
        } catch (ResourceAccessException e) {
            // throw exception
            throw new IllegalArgumentException(
                    "Could not connect to TMDB. Check the backend server's internet/DNS access.");
        }
    }

    // REST method
    @GetMapping("/owner/tmdb/search")
    public Map<String, Object> searchTmdbMovies(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam String query
    ) {
        Long userId = getAuthenticatedUserId(authorization);
        requireOwner(userId);
        if (tmdbApiKey == null || tmdbApiKey.isBlank()) {
            // throw exception
            throw new IllegalArgumentException("TMDB is not configured. Add TMDB_API_KEY to backend/.env");
        }
        // throw exception
        if (query == null || query.isBlank()) throw new IllegalArgumentException("Movie search text is required");

        Map<?, ?> response = tmdbGet("/3/search/movie", Map.of(
                "query", query.trim(),
                "include_adult", false,
                "language", "en-US"));
        Object results = response == null ? null : response.get("results");
        return Map.of("results", results == null ? List.of() : results);
    }

    // REST method
    @PostMapping("/owner/tmdb/import/{tmdbId}")
    @Transactional
    public Map<String, Object> importTmdbMovie(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long tmdbId
    ) {
        Long userId = getAuthenticatedUserId(authorization);
        requireOwner(userId);
        if (tmdbApiKey == null || tmdbApiKey.isBlank()) {
            // throw exception
            throw new IllegalArgumentException("TMDB is not configured. Add TMDB_API_KEY to backend/.env");
        }

        Map<?, ?> movie = tmdbGet("/3/movie/" + tmdbId, Map.of("language", "en-US"));
        // throw exception
        if (movie == null || movie.get("id") == null) throw new IllegalArgumentException("TMDB movie not found");

        String genresJson;
        try {
            Object genres = movie.get("genres");
            genresJson = objectMapper.writeValueAsString(genres == null ? List.of() : genres);
        // catch
        } catch (Exception e) {
            // throw exception
            throw new IllegalArgumentException("TMDB genre data is invalid");
        }
        Object releaseDate = movie.get("release_date");
        java.sql.Date releaseSqlDate = null;
        if (releaseDate != null && !String.valueOf(releaseDate).isBlank()) {
            try {
                releaseSqlDate = java.sql.Date.valueOf(String.valueOf(releaseDate));
            // catch
            } catch (IllegalArgumentException e) {
                // throw exception
                throw new IllegalArgumentException("TMDB returned an invalid release date");
            }
        }
        db.update("""
                INSERT INTO movies (
                    tmdb_id, title, original_title, overview, poster_path, backdrop_path,
                    release_date, runtime, vote_average, vote_count, popularity, genres_json,
                    original_language, trailer_key, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, NOW(6), NOW(6))
                ON DUPLICATE KEY UPDATE
                    title = VALUES(title), original_title = VALUES(original_title), overview = VALUES(overview),
                    poster_path = VALUES(poster_path), backdrop_path = VALUES(backdrop_path), release_date = VALUES(release_date),
                    runtime = VALUES(runtime), vote_average = VALUES(vote_average), vote_count = VALUES(vote_count),
                    popularity = VALUES(popularity), genres_json = VALUES(genres_json), original_language = VALUES(original_language),
                    active = TRUE,
                    updated_at = NOW(6)
                """,
                tmdbId,
                movie.get("title"), movie.get("original_title"), movie.get("overview"), movie.get("poster_path"),
                movie.get("backdrop_path"), releaseSqlDate,
                movie.get("runtime"), movie.get("vote_average"), movie.get("vote_count"), movie.get("popularity"),
                genresJson, movie.get("original_language"));

        ensureDefaultShowSetup(tmdbId == null ? null : db.queryForObject(
                "SELECT id FROM movies WHERE tmdb_id = ?", Long.class, tmdbId));

        Long localId = db.queryForObject("SELECT id FROM movies WHERE tmdb_id = ?", Long.class, tmdbId);
        return Map.of("message", "Movie imported from TMDB", "movieId", localId, "tmdbId", tmdbId);
    }

    // REST method
    @DeleteMapping("/owner/movies/{id}")
    public Map<String, Object> removeOwnerMovie(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long id
    ) {
        Long userId = getAuthenticatedUserId(authorization);
        requireOwner(userId);

        int updated = db.update("UPDATE movies SET active = FALSE, updated_at = NOW(6) WHERE id = ?", id);
        // throw exception
        if (updated == 0) throw new IllegalArgumentException("Movie not found");
        return Map.of("message", "Movie removed from the catalogue", "movieId", id);
    }

    // REST method
    @GetMapping("/owner/payment-settings")
    public Map<String, Object> getOwnerPaymentSettings(
            @RequestHeader(
                    value = "Authorization",
                    required = false
            ) String authorization
    ) {

        Long userId = getAuthenticatedUserId(authorization);

        List<Map<String, Object>> settings = db.queryForList("""
                SELECT upi_id, qr_image_data
                FROM owner_payment_settings
                WHERE owner_id = ?
                """, userId);

        if (settings.isEmpty()) {
            return Map.of(
                    "upiId", "",
                    "qrImageData", ""
            );
        }

        Map<String, Object> result = new LinkedHashMap<>();

        result.put("upiId", settings.get(0).get("upi_id"));
        result.put("qrImageData", settings.get(0).get("qr_image_data"));

        return result;
    }

    // REST method
    @GetMapping("/payment-settings")
    public Map<String, Object> getPublicPaymentSettings() {
        List<Map<String, Object>> settings = db.queryForList("""
                SELECT upi_id, qr_image_data
                FROM owner_payment_settings
                ORDER BY owner_id
                LIMIT 1
                """);
        if (settings.isEmpty()) return Map.of("upiId", "", "qrImageData", "");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("upiId", settings.get(0).get("upi_id"));
        result.put("qrImageData", settings.get(0).get("qr_image_data"));
        return result;
    }

    // REST method
    @GetMapping("/owner/bookings")
    public List<Map<String, Object>> getOwnerBookings(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        Long userId = getAuthenticatedUserId(authorization);
        requireOwner(userId);
        return db.queryForList("""
                SELECT b.id, b.booking_id, b.amount_paise, b.status, b.created_at,
                       u.email, u.mobile, m.title AS movie_title,
                       c.name AS cinema_name, c.city, sh.show_date, sh.show_time,
                       GROUP_CONCAT(s.seat_number ORDER BY s.seat_number SEPARATOR ',') AS seats_csv
                FROM bookings b
                JOIN users u ON u.id = b.user_id
                JOIN shows sh ON sh.id = b.show_id
                JOIN movies m ON m.id = sh.movie_id
                JOIN screens sc ON sc.id = sh.screen_id
                JOIN cinemas c ON c.id = sc.cinema_id
                LEFT JOIN booking_seats bs ON bs.booking_id = b.id
                LEFT JOIN seats s ON s.id = bs.seat_id
                GROUP BY b.id, b.booking_id, b.amount_paise, b.status, b.created_at,
                         u.email, u.mobile, m.title, c.name, c.city, sh.show_date, sh.show_time
                ORDER BY b.created_at DESC
                """);
    }

    // REST method
    @PutMapping("/owner/payment-settings")
    public Map<String, Object> updateOwnerPaymentSettings(
            @RequestHeader(
                    value = "Authorization",
                    required = false
            ) String authorization,
            @RequestBody OwnerPaymentSettingsRequest request
    ) {

        Long userId = getAuthenticatedUserId(authorization);

        requireOwner(userId);

        db.update("""
                INSERT INTO owner_payment_settings (
                    owner_id,
                    upi_id,
                    qr_image_data,
                    created_at,
                    updated_at
                )
                VALUES (?, ?, ?, NOW(6), NOW(6))
                ON DUPLICATE KEY UPDATE
                    upi_id = VALUES(upi_id),
                    qr_image_data = VALUES(qr_image_data),
                    updated_at = NOW(6)
                """,
                userId,
                request.upiId(),
                request.qrImageData()
        );

        return Map.of(
                "message",
                "Payment settings updated"
        );
    }

    // =====================================================
    // ADMIN AUTHENTICATION
    // =====================================================

    // method
    private void requireAdmin(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey
    ) {

        if (adminApiKey == null
                || adminApiKey.isBlank()
                || suppliedKey == null
                || !MessageDigest.isEqual(
                        adminApiKey.getBytes(StandardCharsets.UTF_8),
                        suppliedKey.getBytes(StandardCharsets.UTF_8)
                )) {

            // throw exception
            throw new UnauthorizedException("Admin access denied");
        }
    }

    // =====================================================
    // ADMIN DASHBOARD
    // =====================================================

    // REST method
    @GetMapping("/admin/dashboard")
    public Map<String, Object> adminDashboard(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey
    ) {

        requireAdmin(suppliedKey);

        Integer users = db.queryForObject(
                "SELECT COUNT(*) FROM users",
                Integer.class
        );

        Integer movies = db.queryForObject(
                "SELECT COUNT(*) FROM movies",
                Integer.class
        );

        Integer cinemas = db.queryForObject(
                "SELECT COUNT(*) FROM cinemas",
                Integer.class
        );

        Integer bookings = db.queryForObject(
                "SELECT COUNT(*) FROM bookings",
                Integer.class
        );

        Integer paidBookings = db.queryForObject("""
                SELECT COUNT(*)
                FROM bookings
                WHERE status = 'PAID'
                """,
                Integer.class
        );

        Long revenue = db.queryForObject("""
                SELECT COALESCE(SUM(amount_paise), 0)
                FROM bookings
                WHERE status = 'PAID'
                """,
                Long.class
        );

        Map<String, Object> result = new LinkedHashMap<>();

        result.put("users", users);
        result.put("movies", movies);
        result.put("cinemas", cinemas);
        result.put("bookings", bookings);
        result.put("paidBookings", paidBookings);
        result.put("revenuePaise", revenue);
        result.put(
                "revenueRupees",
                revenue == null ? 0 : revenue / 100.0
        );

        return result;
    }

    // =====================================================
    // ADMIN - CINEMAS
    // =====================================================

    // REST method
    @PostMapping("/admin/cinemas")
    public ResponseEntity<?> addCinema(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey,
            @RequestBody CinemaRequest request
    ) {

        requireAdmin(suppliedKey);

        if (request.name() == null || request.name().isBlank()
                || request.city() == null || request.city().isBlank()) {

            // throw exception
            throw new IllegalArgumentException(
                    "Cinema name and city are required"
            );
        }

        db.update("""
                INSERT INTO cinemas (
                    name,
                    address,
                    city,
                    latitude,
                    longitude,
                    published,
                    created_at,
                    updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, NOW(6), NOW(6))
                """,
                request.name(),
                request.address(),
                request.city(),
                request.latitude(),
                request.longitude(),
                request.published()
        );

        Long id = db.queryForObject(
                "SELECT LAST_INSERT_ID()",
                Long.class
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(
                Map.of(
                        "message", "Cinema created",
                        "cinemaId", id
                )
        );
    }

    // REST method
    @PutMapping("/admin/cinemas/{id}")
    public Map<String, Object> updateCinema(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey,
            @PathVariable Long id,
            @RequestBody CinemaRequest request
    ) {

        requireAdmin(suppliedKey);

        int updated = db.update("""
                UPDATE cinemas
                SET name = ?,
                    address = ?,
                    city = ?,
                    latitude = ?,
                    longitude = ?,
                    published = ?,
                    updated_at = NOW(6)
                WHERE id = ?
                """,
                request.name(),
                request.address(),
                request.city(),
                request.latitude(),
                request.longitude(),
                request.published(),
                id
        );

        if (updated == 0) {
            // throw exception
            throw new IllegalArgumentException("Cinema not found");
        }

        return Map.of("message", "Cinema updated");
    }

    // =====================================================
    // ADMIN - SCREENS
    // =====================================================

    // REST method
    @PostMapping("/admin/screens")
    public ResponseEntity<?> addScreen(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey,
            @RequestBody ScreenRequest request
    ) {

        requireAdmin(suppliedKey);

        db.update("""
                INSERT INTO screens (
                    cinema_id,
                    name,
                    capacity,
                    created_at,
                    updated_at
                )
                VALUES (?, ?, ?, NOW(6), NOW(6))
                """,
                request.cinemaId(),
                request.name(),
                request.capacity()
        );

        Long id = db.queryForObject(
                "SELECT LAST_INSERT_ID()",
                Long.class
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(
                Map.of(
                        "message", "Screen created",
                        "screenId", id
                )
        );
    }

    // =====================================================
    // ADMIN - SEATS
    // =====================================================

    // REST method
    @PostMapping("/admin/screens/{screenId}/seats")
    public ResponseEntity<?> addSeats(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey,
            @PathVariable Long screenId,
            @RequestBody SeatsRequest request
    ) {

        requireAdmin(suppliedKey);

        if (request.seats() == null || request.seats().isEmpty()) {
            // throw exception
            throw new IllegalArgumentException("Seats are required");
        }

        Integer screenExists = db.queryForObject("""
                SELECT COUNT(*)
                FROM screens
                WHERE id = ?
                """,
                Integer.class,
                screenId
        );

        if (screenExists == null || screenExists == 0) {
            // throw exception
            throw new IllegalArgumentException("Screen not found");
        }

        for (SeatInput seat : request.seats()) {

            db.update("""
                    INSERT INTO seats (
                        screen_id,
                        seat_number,
                        section,
                        created_at,
                        updated_at
                    )
                    VALUES (?, ?, ?, NOW(6), NOW(6))
                    """,
                    screenId,
                    seat.seatNumber(),
                    seat.section()
            );
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(
                Map.of(
                        "message", "Seats added",
                        "count", request.seats().size()
                )
        );
    }

    // =====================================================
    // ADMIN - SHOWS
    // =====================================================

    // REST method
    @PostMapping("/admin/shows")
    public ResponseEntity<?> addShow(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey,
            @RequestBody ShowRequest request
    ) {

        requireAdmin(suppliedKey);

        db.update("""
                INSERT INTO shows (
                    movie_id,
                    screen_id,
                    show_date,
                    show_time,
                    price_paise,
                    published,
                    created_at,
                    updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, NOW(6), NOW(6))
                """,
                request.movieId(),
                request.screenId(),
                request.showDate(),
                request.showTime(),
                request.pricePaise(),
                request.published()
        );

        Long id = db.queryForObject(
                "SELECT LAST_INSERT_ID()",
                Long.class
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(
                Map.of(
                        "message", "Show created",
                        "showId", id
                )
        );
    }

    // REST method
    @PostMapping("/owner/movies")
    @Transactional
    public ResponseEntity<?> addOwnerMovie(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody OwnerMovieRequest request
    ) {
        Long userId = getAuthenticatedUserId(authorization);
        requireOwner(userId);
        if (request.title() == null || request.title().isBlank()
                || request.genre() == null || request.genre().isBlank()
                || request.posterPath() == null || request.posterPath().isBlank()) {
            // throw exception
            throw new IllegalArgumentException("Movie title, genre and poster URL are required");
        }

        java.sql.Date releaseDate = null;
        if (request.releaseDate() != null && !request.releaseDate().isBlank()) {
            try {
                releaseDate = java.sql.Date.valueOf(request.releaseDate());
            // catch
            } catch (IllegalArgumentException e) {
                // throw exception
                throw new IllegalArgumentException("Release date must use YYYY-MM-DD format");
            }
        }

        String genresJson;
        try {
            genresJson = objectMapper.writeValueAsString(List.of(Map.of("name", request.genre())));
        // catch
        } catch (Exception e) {
            // throw exception
            throw new IllegalArgumentException("Movie genre data is invalid");
        }

        db.update("""
                INSERT INTO movies (
                    tmdb_id, title, original_title, overview, poster_path, backdrop_path,
                    release_date, runtime, vote_average, vote_count, popularity, genres_json,
                    original_language, trailer_key, active, catalog_category, created_at, updated_at
                ) VALUES (NULL, ?, ?, ?, ?, NULL, ?, NULL, 0, 0, 0, ?, 'en', ?, TRUE, ?, NOW(6), NOW(6))
                """,
                request.title().trim(), request.title().trim(), request.title().trim(),
                request.posterPath().trim(), releaseDate, genresJson, request.trailerKey(),
                "coming_soon".equals(request.category()) ? "coming_soon" : "now_showing");

        Long movieId = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        ensureDefaultShowSetup(movieId);
        if (request.pricePaise() != null && request.pricePaise() > 0) {
            db.update("""
                    UPDATE shows SET price_paise = ?
                    WHERE movie_id = ? AND show_date = ? AND show_time = ?
                    """, request.pricePaise(), movieId, LocalDate.now(), LocalTime.of(19, 0));
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(
                Map.of("message", "Movie published", "movieId", movieId));
    }

    // =====================================================
    // ADMIN - MOVIES
    // =====================================================

    // REST method
    @PostMapping("/admin/movies")
    public ResponseEntity<?> addMovie(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey,
            @RequestBody MovieRequest request
    ) {

        requireAdmin(suppliedKey);

        db.update("""
                INSERT INTO movies (
                    tmdb_id,
                    title,
                    original_title,
                    overview,
                    poster_path,
                    backdrop_path,
                    release_date,
                    runtime,
                    vote_average,
                    vote_count,
                    popularity,
                    genres_json,
                    original_language,
                    trailer_key,
                    created_at,
                    updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(6), NOW(6))
                """,
                request.tmdbId(),
                request.title(),
                request.originalTitle(),
                request.overview(),
                request.posterPath(),
                request.backdropPath(),
                request.releaseDate(),
                request.runtime(),
                request.voteAverage(),
                request.voteCount(),
                request.popularity(),
                request.genresJson(),
                request.originalLanguage(),
                request.trailerKey()
        );

        Long id = db.queryForObject(
                "SELECT LAST_INSERT_ID()",
                Long.class
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(
                Map.of(
                        "message", "Movie created",
                        "movieId", id
                )
        );
    }

    // REST method
    @PutMapping("/admin/movies/{id}")
    public Map<String, Object> updateMovie(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey,
            @PathVariable Long id,
            @RequestBody MovieRequest request
    ) {

        requireAdmin(suppliedKey);

        int updated = db.update("""
                UPDATE movies
                SET tmdb_id = ?,
                    title = ?,
                    original_title = ?,
                    overview = ?,
                    poster_path = ?,
                    backdrop_path = ?,
                    release_date = ?,
                    runtime = ?,
                    vote_average = ?,
                    vote_count = ?,
                    popularity = ?,
                    genres_json = ?,
                    original_language = ?,
                    trailer_key = ?,
                    updated_at = NOW(6)
                WHERE id = ?
                """,
                request.tmdbId(),
                request.title(),
                request.originalTitle(),
                request.overview(),
                request.posterPath(),
                request.backdropPath(),
                request.releaseDate(),
                request.runtime(),
                request.voteAverage(),
                request.voteCount(),
                request.popularity(),
                request.genresJson(),
                request.originalLanguage(),
                request.trailerKey(),
                id
        );

        if (updated == 0) {
            // throw exception
            throw new IllegalArgumentException("Movie not found");
        }

        return Map.of("message", "Movie updated");
    }

    // REST method
    @DeleteMapping("/admin/movies/{id}")
    public Map<String, Object> deleteMovie(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey,
            @PathVariable Long id
    ) {

        requireAdmin(suppliedKey);

        int deleted = db.update(
                "UPDATE movies SET active = FALSE, updated_at = NOW(6) WHERE id = ?",
                id
        );

        if (deleted == 0) {
            // throw exception
            throw new IllegalArgumentException("Movie not found");
        }

        return Map.of("message", "Movie removed from the catalogue");
    }

    // =====================================================
    // ADMIN - BOOKINGS
    // =====================================================

    // REST method
    @GetMapping("/admin/bookings")
    public List<Map<String, Object>> adminBookings(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey
    ) {

        requireAdmin(suppliedKey);

        return db.queryForList("""
                SELECT b.id,
                       b.booking_id,
                       b.amount_paise,
                       b.status,
                       b.created_at,
                       u.email,
                       u.mobile,
                       m.title AS movie_title,
                       c.name AS cinema_name,
                       c.city,
                       sh.show_date,
                       sh.show_time
                FROM bookings b
                JOIN users u ON u.id = b.user_id
                JOIN shows sh ON sh.id = b.show_id
                JOIN movies m ON m.id = sh.movie_id
                JOIN screens sc ON sc.id = sh.screen_id
                JOIN cinemas c ON c.id = sc.cinema_id
                ORDER BY b.created_at DESC
                """);
    }

    // =====================================================
    // ADMIN - USERS
    // =====================================================

    // REST method
    @GetMapping("/admin/users")
    public List<Map<String, Object>> adminUsers(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey
    ) {

        requireAdmin(suppliedKey);

        return db.queryForList("""
                SELECT id, email, mobile, role, created_at
                FROM users
                ORDER BY created_at DESC
                """);
    }

    // =====================================================
    // ADMIN - PAYMENTS
    // =====================================================

    // REST method
    @GetMapping("/admin/payments")
    public List<Map<String, Object>> adminPayments(
            @RequestHeader(
                    value = "X-Admin-Key",
                    required = false
            ) String suppliedKey
    ) {

        requireAdmin(suppliedKey);

        return db.queryForList("""
                SELECT p.id,
                       p.booking_id,
                       p.razorpay_order_id,
                       p.razorpay_payment_id,
                       p.amount_paise,
                       p.status,
                       p.created_at,
                       b.booking_id AS booking_reference,
                       u.email
                FROM payments p
                JOIN bookings b ON b.id = p.booking_id
                JOIN users u ON u.id = b.user_id
                ORDER BY p.created_at DESC
                """);
    }
}
