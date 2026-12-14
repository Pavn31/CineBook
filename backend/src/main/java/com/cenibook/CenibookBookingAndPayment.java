package com.cenibook;

import com.razorpay.Order;
import com.razorpay.Payment;
import com.razorpay.RazorpayClient;
import org.json.JSONObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

// abstract class
public abstract class CenibookBookingAndPayment extends CenibookPublicAndAuth {

    // constructor
    public CenibookBookingAndPayment(JdbcTemplate db) {
        super(db);
    }

    // REST method
    @PostMapping("/bookings")
    @Transactional
    public ResponseEntity<?> createBooking(
            @RequestHeader(
                    value = "Authorization",
                    required = false
            ) String authorization,
            @RequestBody BookingRequest request
    ) {

        Long userId = getAuthenticatedUserId(authorization);

        if (request.showId() == null
                || request.seatIds() == null
                || request.seatIds().isEmpty()) {

            // throw exception
            throw new IllegalArgumentException(
                    "Show and seats are required"
            );
        }

        if (request.seatIds().size() != new HashSet<>(
                request.seatIds()
        ).size()) {

            // throw exception
            throw new IllegalArgumentException(
                    "Duplicate seats are not allowed"
            );
        }

        List<Map<String, Object>> shows = db.queryForList("""
                SELECT sh.id, sh.price_paise
                FROM shows sh
                JOIN movies m ON m.id = sh.movie_id
                JOIN screens sc ON sc.id = sh.screen_id
                JOIN cinemas c ON c.id = sc.cinema_id
                WHERE sh.id = ?
                  AND sh.published = TRUE
                  AND m.active = TRUE
                  AND c.published = TRUE
                FOR UPDATE
                """, request.showId());

        if (shows.isEmpty()) {
            // throw exception
            throw new IllegalArgumentException("Show not found");
        }

        int pricePaise = ((Number) shows.get(0).get(
                "price_paise"
        )).intValue();

        List<Long> seatIds = request.seatIds();

        String placeholders = String.join(
                ",",
                Collections.nCopies(seatIds.size(), "?")
        );

        List<Object> parameters = new ArrayList<>(seatIds);

        List<Object> seatParameters = new ArrayList<>(parameters);
        seatParameters.add(request.showId());
        List<Map<String, Object>> seats = db.queryForList(
                "SELECT s.id FROM seats s "
                        + "JOIN screens sc ON sc.id = s.screen_id "
                        + "JOIN shows sh ON sh.screen_id = sc.id "
                        + "WHERE s.id IN (" + placeholders + ") "
                        + "AND sh.id = ?",
                seatParameters.toArray()
        );

        if (seats.size() != seatIds.size()) {
            // throw exception
            throw new IllegalArgumentException(
                    "One or more seats do not exist"
            );
        }

        Integer alreadyBooked = db.queryForObject(
                """
                SELECT COUNT(*)
                FROM booking_seats bs
                JOIN bookings b ON b.id = bs.booking_id
                WHERE bs.seat_id IN (
                """ + placeholders + """
                )
                AND b.show_id = ?
                AND b.status IN ('CREATED', 'PAYMENT_PENDING', 'PAID')
                AND (
                    b.status = 'PAID'
                    OR b.expires_at > NOW(6)
                )
                """,
                Integer.class,
                combineParameters(seatIds, request.showId())
        );

        if (alreadyBooked != null && alreadyBooked > 0) {
            // throw exception
            throw new IllegalArgumentException(
                    "One or more seats are already booked"
            );
        }

        long subtotalPaise = (long) pricePaise * seatIds.size();
        long totalAmount = Math.round(subtotalPaise * 1.18d);

        if (totalAmount > Integer.MAX_VALUE) {
            // throw exception
            throw new IllegalArgumentException("Booking amount is too large");
        }

        String bookingCode = "CB"
                + System.currentTimeMillis()
                + random.nextInt(1000);

        db.update("""
                INSERT INTO bookings (
                    booking_id,
                    user_id,
                    show_id,
                    amount_paise,
                    status,
                    expires_at,
                    created_at,
                    updated_at
                )
                VALUES (
                    ?, ?, ?, ?, 'CREATED',
                    DATE_ADD(NOW(6), INTERVAL 10 MINUTE),
                    NOW(6), NOW(6)
                )
                """,
                bookingCode,
                userId,
                request.showId(),
                (int) totalAmount
        );

        Long bookingId = db.queryForObject(
                "SELECT LAST_INSERT_ID()",
                Long.class
        );

        for (Long seatId : seatIds) {

            db.update("""
                    INSERT INTO booking_seats (
                        booking_id,
                        seat_id,
                        created_at,
                        updated_at
                    )
                    VALUES (?, ?, NOW(6), NOW(6))
                    """,
                    bookingId,
                    seatId
            );
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(
                Map.of(
                        "id", bookingId,
                        "bookingId", bookingCode,
                        "showId", request.showId(),
                        "seatIds", seatIds,
                        "amountPaise", totalAmount,
                        "amountRupees", totalAmount / 100.0,
                        "status", "CREATED"
                )
        );
    }

    // REST method
    @GetMapping("/bookings")
    public List<Map<String, Object>> getBookings(
            @RequestHeader(
                    value = "Authorization",
                    required = false
            ) String authorization
    ) {

        Long userId = getAuthenticatedUserId(authorization);

        return db.queryForList("""
                SELECT b.id,
                       b.booking_id,
                       b.amount_paise,
                       b.status,
                       b.expires_at,
                       b.created_at,
                       sh.show_date,
                       sh.show_time,
                       m.title AS movie_title,
                       m.poster_path,
                       c.name AS cinema_name,
                       c.city,
                       sc.name AS screen_name
                FROM bookings b
                JOIN shows sh ON sh.id = b.show_id
                JOIN movies m ON m.id = sh.movie_id
                JOIN screens sc ON sc.id = sh.screen_id
                JOIN cinemas c ON c.id = sc.cinema_id
                WHERE b.user_id = ?
                ORDER BY b.created_at DESC
                """, userId);
    }

    // REST method
    @GetMapping("/bookings/{id}")
    public Map<String, Object> getBooking(
            @RequestHeader(
                    value = "Authorization",
                    required = false
            ) String authorization,
            @PathVariable Long id
    ) {

        Long userId = getAuthenticatedUserId(authorization);

        List<Map<String, Object>> bookings = db.queryForList("""
                SELECT b.id,
                       b.booking_id,
                       b.user_id,
                       b.show_id,
                       b.amount_paise,
                       b.status,
                       b.expires_at,
                       b.created_at,
                       sh.show_date,
                       sh.show_time,
                       m.title AS movie_title,
                       m.poster_path,
                       c.name AS cinema_name,
                       c.address,
                       c.city,
                       sc.name AS screen_name
                FROM bookings b
                JOIN shows sh ON sh.id = b.show_id
                JOIN movies m ON m.id = sh.movie_id
                JOIN screens sc ON sc.id = sh.screen_id
                JOIN cinemas c ON c.id = sc.cinema_id
                WHERE b.id = ?
                  AND b.user_id = ?
                """,
                id,
                userId
        );

        if (bookings.isEmpty()) {
            // throw exception
            throw new IllegalArgumentException("Booking not found");
        }

        Map<String, Object> booking = new LinkedHashMap<>(
                bookings.get(0)
        );

        List<Map<String, Object>> seats = db.queryForList("""
                SELECT s.id, s.seat_number, s.section
                FROM booking_seats bs
                JOIN seats s ON s.id = bs.seat_id
                WHERE bs.booking_id = ?
                ORDER BY s.seat_number
                """, id);

        booking.put("seats", seats);

        return booking;
    }

    // REST method
    @PostMapping("/bookings/{id}/cancel")
    @Transactional
    public Map<String, Object> cancelBooking(
            @RequestHeader(
                    value = "Authorization",
                    required = false
            ) String authorization,
            @PathVariable Long id
    ) {

        Long userId = getAuthenticatedUserId(authorization);

        List<Map<String, Object>> bookings = db.queryForList("""
                SELECT id, status
                FROM bookings
                WHERE id = ?
                  AND user_id = ?
                FOR UPDATE
                """,
                id,
                userId
        );

        if (bookings.isEmpty()) {
            // throw exception
            throw new IllegalArgumentException("Booking not found");
        }

        String status = String.valueOf(
                bookings.get(0).get("status")
        );

        if ("PAID".equals(status)) {
            // throw exception
            throw new IllegalArgumentException(
                    "Paid bookings cannot be cancelled through this endpoint"
            );
        }

        if ("CANCELLED".equals(status)
                || "EXPIRED".equals(status)) {

            return Map.of(
                    "message", "Booking is already cancelled or expired",
                    "status", status
            );
        }

        db.update("""
                UPDATE bookings
                SET status = 'CANCELLED',
                    updated_at = NOW(6)
                WHERE id = ?
                """, id);

        return Map.of(
                "message", "Booking cancelled",
                "status", "CANCELLED"
        );
    }

    // =====================================================
    // RAZORPAY PAYMENT
    // =====================================================

    // REST method
    @PostMapping("/payments/create-order")
    @Transactional
    public Map<String, Object> createPaymentOrder(
            @RequestHeader(
                    value = "Authorization",
                    required = false
            ) String authorization,
            @RequestBody PaymentOrderRequest request
    ) {

        Long userId = getAuthenticatedUserId(authorization);

        if (razorpayKey == null || razorpayKey.isBlank()
                || razorpaySecret == null || razorpaySecret.isBlank()) {

            // throw exception
            throw new IllegalArgumentException(
                    "Razorpay is not configured"
            );
        }

        List<Map<String, Object>> bookings = db.queryForList("""
                SELECT id, booking_id, amount_paise, status
                FROM bookings
                WHERE id = ?
                  AND user_id = ?
                FOR UPDATE
                """,
                request.bookingId(),
                userId
        );

        if (bookings.isEmpty()) {
            // throw exception
            throw new IllegalArgumentException("Booking not found");
        }

        Map<String, Object> booking = bookings.get(0);

        String status = String.valueOf(booking.get("status"));

        if (!"CREATED".equals(status)
                && !"PAYMENT_PENDING".equals(status)) {

            // throw exception
            throw new IllegalArgumentException(
                    "Booking is not available for payment"
            );
        }

        int amountPaise = ((Number) booking.get(
                "amount_paise"
        )).intValue();

        try {

            RazorpayClient razorpayClient = new RazorpayClient(
                    razorpayKey,
                    razorpaySecret
            );

            JSONObject orderRequest = new JSONObject();

            orderRequest.put("amount", amountPaise);
            orderRequest.put("currency", "INR");
            orderRequest.put(
                    "receipt",
                    String.valueOf(booking.get("booking_id"))
            );

            Order order = razorpayClient.orders.create(orderRequest);

            String orderId = order.get("id");

            db.update("""
                    UPDATE bookings
                    SET razorpay_order_id = ?,
                        status = 'PAYMENT_PENDING',
                        updated_at = NOW(6)
                    WHERE id = ?
                    """,
                    orderId,
                    request.bookingId()
            );

            db.update("""
                    INSERT INTO payments (
                        booking_id,
                        razorpay_order_id,
                        amount_paise,
                        status,
                        created_at,
                        updated_at
                    )
                    VALUES (?, ?, ?, 'CREATED', NOW(6), NOW(6))
                    ON DUPLICATE KEY UPDATE
                        razorpay_order_id = VALUES(razorpay_order_id),
                        amount_paise = VALUES(amount_paise),
                        status = 'CREATED',
                        updated_at = NOW(6)
                    """,
                    request.bookingId(),
                    orderId,
                    amountPaise
            );

            return Map.of(
                    "orderId", orderId,
                    "amount", amountPaise,
                    "currency", "INR",
                    "key", razorpayKey,
                    "bookingId", request.bookingId()
            );

        // catch
        } catch (Exception e) {

            // throw exception
            throw new IllegalArgumentException(
                    "Unable to create payment order"
            );
        }
    }

    // REST method
    @PostMapping("/payments/verify")
    @Transactional
    public Map<String, Object> verifyPayment(
            @RequestHeader(
                    value = "Authorization",
                    required = false
            ) String authorization,
            @RequestBody PaymentVerifyRequest request
    ) {

        Long userId = getAuthenticatedUserId(authorization);

        List<Map<String, Object>> bookings = db.queryForList("""
                SELECT id, status, razorpay_order_id, amount_paise
                FROM bookings
                WHERE id = ?
                  AND user_id = ?
                FOR UPDATE
                """,
                request.bookingId(),
                userId
        );

        if (bookings.isEmpty()) {
            // throw exception
            throw new IllegalArgumentException("Booking not found");
        }

        Map<String, Object> booking = bookings.get(0);

        String storedOrderId = String.valueOf(
                booking.get("razorpay_order_id")
        );

        if (!storedOrderId.equals(request.razorpayOrderId())) {
            // throw exception
            throw new UnauthorizedException("Invalid Razorpay order");
        }

        String payload = request.razorpayOrderId()
                + "|"
                + request.razorpayPaymentId();

        String expectedSignature = hmacSha256(
                razorpaySecret,
                payload
        );

        if (!MessageDigest.isEqual(
                expectedSignature.getBytes(StandardCharsets.UTF_8),
                request.razorpaySignature().getBytes(StandardCharsets.UTF_8)
        )) {

            // throw exception
            throw new UnauthorizedException(
                    "Payment signature verification failed"
            );
        }

        try {
            RazorpayClient razorpayClient = new RazorpayClient(razorpayKey, razorpaySecret);
            Payment verifiedPayment = razorpayClient.payments.fetch(request.razorpayPaymentId());
            String paymentOrderId = verifiedPayment.get("order_id");
            String paymentStatus = verifiedPayment.get("status");
            int paymentAmount = ((Number) verifiedPayment.get("amount")).intValue();
            int bookingAmount = ((Number) booking.get("amount_paise")).intValue();
            if (!storedOrderId.equals(paymentOrderId)
                    || !"captured".equalsIgnoreCase(paymentStatus)
                    || paymentAmount != bookingAmount) {
                // throw exception
                throw new UnauthorizedException("Payment is not captured or does not match this booking");
            }
        // catch
        } catch (UnauthorizedException e) {
            throw e;
        // catch
        } catch (Exception e) {
            // throw exception
            throw new IllegalArgumentException("Unable to confirm captured payment with Razorpay");
        }

        db.update("""
                UPDATE bookings
                SET status = 'PAID',
                    updated_at = NOW(6)
                WHERE id = ?
                """,
                request.bookingId()
        );

        db.update("""
                UPDATE payments
                SET razorpay_payment_id = ?,
                    signature = ?,
                    status = 'CAPTURED',
                    updated_at = NOW(6)
                WHERE booking_id = ?
                """,
                request.razorpayPaymentId(),
                request.razorpaySignature(),
                request.bookingId()
        );

        return Map.of(
                "message", "Payment verified",
                "status", "PAID"
        );
    }

    // REST method
    @GetMapping("/payments/{bookingId}")
    public Map<String, Object> getPaymentStatus(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long bookingId
    ) {
        Long userId = getAuthenticatedUserId(authorization);
        List<Map<String, Object>> rows = db.queryForList("""
                SELECT b.id AS booking_db_id, b.booking_id, b.amount_paise, b.status,
                       sh.show_date, sh.show_time, m.id AS movie_id, m.title AS movie_title,
                       c.name AS cinema_name, sc.name AS screen_name,
                       p.razorpay_payment_id AS payment_id
                FROM bookings b
                JOIN shows sh ON sh.id = b.show_id
                JOIN movies m ON m.id = sh.movie_id
                JOIN screens sc ON sc.id = sh.screen_id
                JOIN cinemas c ON c.id = sc.cinema_id
                LEFT JOIN payments p ON p.booking_id = b.id
                WHERE b.id = ? AND b.user_id = ?
                """, bookingId, userId);
        // throw exception
        if (rows.isEmpty()) throw new IllegalArgumentException("Booking not found");
        Map<String, Object> result = new LinkedHashMap<>(rows.get(0));
        List<String> seats = db.queryForList("""
                SELECT s.seat_number
                FROM booking_seats bs
                JOIN seats s ON s.id = bs.seat_id
                WHERE bs.booking_id = ?
                ORDER BY s.seat_number
                """, String.class, bookingId);
        result.put("seats", seats);
        result.put("bookingDbId", result.remove("booking_db_id"));
        result.put("bookingId", result.remove("booking_id"));
        result.put("amountPaise", result.remove("amount_paise"));
        result.put("movieId", result.remove("movie_id"));
        result.put("movieTitle", result.remove("movie_title"));
        result.put("showDate", result.remove("show_date"));
        result.put("showTime", result.remove("show_time"));
        result.put("cinemaName", result.remove("cinema_name"));
        result.put("screenName", result.remove("screen_name"));
        result.put("paymentId", result.remove("payment_id"));
        return result;
    }

    // REST method
    @PostMapping("/payments/webhook")
    @Transactional
    public ResponseEntity<?> razorpayWebhook(
            @RequestHeader(
                    value = "X-Razorpay-Signature",
                    required = false
            ) String signature,
            @RequestBody String body
    ) {

        if (webhookSecret == null || webhookSecret.isBlank()
                || signature == null || signature.isBlank()) {

            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Webhook signature missing"));
        }

        String expected = hmacSha256(webhookSecret, body);

        if (!MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8)
        )) {

            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid webhook signature"));
        }

        try {

            JSONObject event = new JSONObject(body);

            String eventType = event.optString("event");

            if ("payment.captured".equals(eventType)) {

                JSONObject paymentEntity = event
                        .getJSONObject("payload")
                        .getJSONObject("payment")
                        .getJSONObject("entity");

                String orderId = paymentEntity.optString("order_id");
                String paymentId = paymentEntity.optString("id");

                List<Map<String, Object>> payments = db.queryForList("""
                        SELECT booking_id
                        FROM payments
                        WHERE razorpay_order_id = ?
                        """, orderId);

                if (!payments.isEmpty()) {

                    Long bookingId = ((Number) payments.get(0)
                            .get("booking_id")).longValue();

                    db.update("""
                            UPDATE payments
                            SET razorpay_payment_id = ?,
                                status = 'CAPTURED',
                                updated_at = NOW(6)
                            WHERE booking_id = ?
                            """,
                            paymentId,
                            bookingId
                    );

                    db.update("""
                            UPDATE bookings
                            SET status = 'PAID',
                                updated_at = NOW(6)
                            WHERE id = ?
                            """,
                            bookingId
                    );
                }
            }

            if ("payment.failed".equals(eventType)) {

                JSONObject paymentEntity = event
                        .getJSONObject("payload")
                        .getJSONObject("payment")
                        .getJSONObject("entity");

                String orderId = paymentEntity.optString("order_id");

                db.update("""
                        UPDATE payments
                        SET status = 'FAILED',
                            updated_at = NOW(6)
                        WHERE razorpay_order_id = ?
                        """,
                        orderId
                );

                db.update("""
                        UPDATE bookings
                        SET status = 'FAILED',
                            updated_at = NOW(6)
                        WHERE razorpay_order_id = ?
                          AND status <> 'PAID'
                        """,
                        orderId
                );
            }

            return ResponseEntity.ok(
                    Map.of("received", true)
            );

        // catch
        } catch (Exception e) {

            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Invalid webhook payload"));
        }
    }
}
