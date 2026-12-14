package com.cenibook;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

// abstract class
public abstract class CenibookRequests {

    // =====================================================
    // REQUEST DTOs
    // =====================================================

    // record
    public record RegisterRequest(
            String fullName,
            String email,
            String password,
            String mobile
    ) {
    }

    // record
    public record LoginRequest(
            String email,
            String password
    ) {
    }

    // record
    public record OtpSendRequest(
            String mobile
    ) {
    }

    // record
    public record OtpVerifyRequest(
            String mobile,
            String otp,
            String firebaseIdToken
    ) {
    }

    // record
    public record PasswordResetRequest(String email, String mobile) {
    }

    // record
    public record PasswordResetConfirmRequest(
            String email,
            String mobile,
            String otp,
            String newPassword
    ) {
    }

    // record
    public record BookingRequest(
            Long showId,
            List<Long> seatIds
    ) {
    }

    // record
    public record PaymentOrderRequest(
            Long bookingId
    ) {
    }

    // record
    public record PaymentVerifyRequest(
            Long bookingId,
            String razorpayOrderId,
            String razorpayPaymentId,
            String razorpaySignature
    ) {
    }

    // record
    public record OwnerPaymentSettingsRequest(
            String upiId,
            String qrImageData
    ) {
    }

    // record
    public record CinemaRequest(
            String name,
            String address,
            String city,
            Double latitude,
            Double longitude,
            Boolean published
    ) {
    }

    // record
    public record ScreenRequest(
            Long cinemaId,
            String name,
            Integer capacity
    ) {
    }

    // record
    public record SeatInput(
            String seatNumber,
            String section
    ) {
    }

    // record
    public record SeatsRequest(
            List<SeatInput> seats
    ) {
    }

    // record
    public record ShowRequest(
            Long movieId,
            Long screenId,
            LocalDate showDate,
            LocalTime showTime,
            Integer pricePaise,
            Boolean published
    ) {
    }

    // record
    public record MovieRequest(
            Long tmdbId,
            String title,
            String originalTitle,
            String overview,
            String posterPath,
            String backdropPath,
            String releaseDate,
            Integer runtime,
            Double voteAverage,
            Integer voteCount,
            Double popularity,
            String genresJson,
            String originalLanguage,
            String trailerKey
    ) {
    }

    // record
    public record OwnerMovieRequest(
            String title,
            String genre,
            Integer pricePaise,
            String posterPath,
            String releaseDate,
            String trailerKey,
            String category
    ) {
    }
}
