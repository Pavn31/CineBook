package com.cenibook;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.cdimascio.dotenv.Dotenv;
import jakarta.annotation.PostConstruct;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import java.util.*;

@SpringBootApplication
@RestController
@RequestMapping("/api")
@JsonInclude(JsonInclude.Include.NON_NULL)
// class
public class CenibookApplication extends CenibookOwnerAndAdmin {

    // constructor
    public CenibookApplication(JdbcTemplate db) {
        super(db);
    }

    // main method
    public static void main(String[] args) {

        try {
            Dotenv dotenv = Dotenv.configure()
                    .ignoreIfMissing()
                    .load();

            dotenv.entries().forEach(entry -> {
                if (System.getProperty(entry.getKey()) == null) {
                    System.setProperty(entry.getKey(), entry.getValue());
                }
            });

        // catch
        } catch (Exception ignored) {
        }

        SpringApplication.run(CenibookApplication.class, args);
    }

    // =====================================================
    // DATABASE INITIALIZATION
    // =====================================================

    // lifecycle method
    @PostConstruct
    public void initializeDatabase() {

        db.execute("""
                CREATE TABLE IF NOT EXISTS otp_verifications (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    phone VARCHAR(30) NOT NULL,
                    purpose VARCHAR(30) NOT NULL DEFAULT 'BOOKING',
                    otp_hash VARCHAR(255) NOT NULL,
                    expires_at DATETIME(6) NOT NULL,
                    verified BOOLEAN NOT NULL DEFAULT FALSE,
                    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                )
                """);

        db.execute("""
                ALTER TABLE otp_verifications
                ADD COLUMN IF NOT EXISTS purpose VARCHAR(30) NOT NULL DEFAULT 'BOOKING'
                """);

        db.execute("""
                ALTER TABLE cinemas
                ADD COLUMN IF NOT EXISTS latitude DOUBLE NULL
                """);

        db.execute("""
                ALTER TABLE cinemas
                ADD COLUMN IF NOT EXISTS longitude DOUBLE NULL
                """);

        db.execute("""
                CREATE INDEX IF NOT EXISTS idx_cinemas_location
                ON cinemas(latitude, longitude)
                """);

        db.execute("""
                CREATE INDEX IF NOT EXISTS idx_shows_date_published
                ON shows(show_date, published)
                """);

        db.execute("""
                CREATE INDEX IF NOT EXISTS idx_bookings_user
                ON bookings(user_id)
                """);

        db.execute("""
                CREATE INDEX IF NOT EXISTS idx_bookings_show
                ON bookings(show_id)
                """);

        db.execute("""
                ALTER TABLE movies
                ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE
                """);

        db.execute("""
                ALTER TABLE movies
                ADD COLUMN IF NOT EXISTS catalog_category VARCHAR(20) NULL
                """);

        // Keep a fresh/demo installation bookable after a TMDB import. Real
        // deployments can replace this default cinema and schedule through
        // the admin endpoints, but an empty catalogue must not leave the
        // customer show picker unusable.
        Integer movieCount = db.queryForObject("SELECT COUNT(*) FROM movies", Integer.class);
        if (movieCount != null && movieCount > 0) {
            List<Long> movieIds = db.queryForList("SELECT id FROM movies WHERE active = TRUE", Long.class);
            movieIds.forEach(this::ensureDefaultShowSetup);
        }
    }

    // =====================================================
    // SECURITY CONFIGURATION
    // =====================================================

    // bean
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        http
                .csrf(csrf -> csrf.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .authorizeHttpRequests(auth -> auth
                        .anyRequest().permitAll()
                );

        return http.build();
    }

    // bean
    @Bean
    public WebMvcConfigurer corsConfigurer() {

        // anonymous class
        return new WebMvcConfigurer() {

            // override
            @Override
            public void addCorsMappings(CorsRegistry registry) {

                registry.addMapping("/**")
                        .allowedOrigins(allowedOrigins.split(","))
                        .allowedMethods(
                                "GET",
                                "POST",
                                "PUT",
                                "PATCH",
                                "DELETE",
                                "OPTIONS"
                        )
                        .allowedHeaders("*")
                        .allowCredentials(false);
            }
        };
    }
}
