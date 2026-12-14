# CineBook

Modern online movie ticket booking application.

## What it does

CineBook lets users:

- Browse movies and cinemas
- Choose a date and showtime
- Select seats in a 3D theatre view
- Register and log in securely
- Verify bookings with OTP
- Pay using Razorpay
- Receive digital tickets with QR codes
- View booking history

Owners and administrators can manage movies, cinemas, screens, seats, shows, bookings, and payment settings.

## Built with

| Part | Technology |
|---|---|
| Frontend | HTML, CSS, JavaScript, Three.js |
| Backend | Java 21, Spring Boot |
| Security | Spring Security, JWT, OTP |
| Database | MariaDB / MySQL |
| Payments | Razorpay |

## Folder structure

```text
CineBook/
├── frontend/
│   └── index.html
├── backend/
│   ├── pom.xml
│   ├── .env.example
│   └── src/main/
│       ├── java/com/cenibook/CenibookApplication.java
│       └── resources/
│           ├── application.properties
│           └── schema.sql
└── README.md
```

## Requirements

- Java 21+
- Maven 3.9+
- MariaDB 10.6+ or MySQL 8+
- Razorpay test account for payment testing

## Run locally

### 1. Set up the database

```bash
mariadb -u root -p < backend/src/main/resources/schema.sql
```

### 2. Configure environment variables

```bash
cd backend
cp .env.example .env
```

Update `.env` with database credentials, a JWT secret, and Razorpay test keys.

### 3. Start the API

```bash
cd backend
mvn spring-boot:run
```

Backend URL: `http://localhost:8080`

Health check: `http://localhost:8080/api/health`

### 4. Start the frontend

From the project root:

```bash
python -m http.server 5500 --directory frontend
```

Open `http://localhost:5500` in your browser.

## Before booking

A new database is empty. Add movies, cinemas, screens, seats, and showtimes through the admin API before using the booking flow.

To make a user an owner:

```sql
UPDATE users SET role = 'OWNER' WHERE email = 'owner@example.com';
```

## API areas

- `/api/auth` — registration, login, OTP, password reset
- `/api/movies` — movie catalogue
- `/api/cinemas` — cinema catalogue and discovery
- `/api/shows` — showtimes
- `/api/bookings` — ticket bookings and history
- `/api/payments` — Razorpay payments
- `/api/owner` — owner dashboard operations
- `/api/admin` — administration operations

## Notes

- Use Razorpay test mode during development.
- Never commit `.env` or private API keys.
- Real cinema and showtime data must be added before customers can book.
- Production deployment should use HTTPS, backups, monitoring, and rate limiting.
