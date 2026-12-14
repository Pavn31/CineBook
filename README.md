# CineBook — Online Movie Ticket Booking System

<p align="center">
  <strong>A modern cinema ticket booking platform built with Java Spring Boot.</strong>
  <br>
  Discover movies, explore cinemas, select seats, and book tickets online.
</p>

---

## About CineBook

**CineBook** is a full-stack online movie ticket booking application designed to simplify the cinema booking experience.

Users can browse movies, discover nearby cinemas, explore available showtimes, select seats through an interactive theatre interface, and complete bookings using online payments.

The platform also provides dedicated owner and administrator functionality for managing cinema operations.

## Features

### User Features
- Browse movies and view movie details.
- Discover cinemas and nearby theatres.
- Explore available showtimes.
- Interactive 3D theatre and seat selection.
- User registration and authentication.
- OTP-based verification.
- Password reset functionality.
- Secure online ticket booking.
- Razorpay payment integration.
- Digital tickets with QR codes.
- Booking history and cancellation.

### Cinema Owner Features
- Owner dashboard.
- Add and manage movies.
- Import movie information using TMDB.
- Manage cinema payment settings.
- View customer bookings.

### Administrator Features
- Administrative dashboard.
- Manage movies and cinemas.
- Create screens and configure seats.
- Schedule movie shows.
- Manage registered users.
- Monitor bookings and payments.

---

## Technology Stack

| Component | Technology |
|---|---|
| Frontend | HTML5, CSS3, JavaScript |
| 3D Interface | Three.js |
| Backend | Java 21 |
| Backend Framework | Spring Boot 3.4.5 |
| API | REST API |
| Database | MariaDB |
| Database Access | Spring Data JPA |
| Security | Spring Security |
| Authentication | JWT |
| Payment Gateway | Razorpay |
| OTP Verification | MSG91 / Firebase |
| Movie Information | TMDB API |
| Cinema Discovery | Google Places API |
| Build Tool | Apache Maven |

---

## Project Structure

```text
CineBook/
│
├── frontend/
│   └── index.html
│
├── backend/
│   │
│   ├── src/
│   │   └── main/
│   │       │
│   │       ├── java/
│   │       │   └── com/
│   │       │       └── cenibook/
│   │       │           ├── CenibookApplication.java
│   │       │           ├── CenibookBase.java
│   │       │           ├── CenibookRequests.java
│   │       │           ├── CenibookPublicAndAuth.java
│   │       │           ├── CenibookBookingAndPayment.java
│   │       │           └── CenibookOwnerAndAdmin.java
│   │       │
│   │       └── resources/
│   │           ├── application.properties
│   │           └── schema.sql
│   │
│   ├── .env.example
│   └── pom.xml
│
└── README.md
```

---

## Java Source Code

All backend Java source files are organized in one directory.

**[OPEN JAVA SOURCE CODE FOLDER](backend/src/main/java/com/cenibook/)**

### Java Files

| Java File | Responsibility |
|---|---|
| [CenibookApplication.java](backend/src/main/java/com/cenibook/CenibookApplication.java) | Main Spring Boot application and API entry point. |
| [CenibookBase.java](backend/src/main/java/com/cenibook/CenibookBase.java) | Base configuration, shared utilities, security and common functionality. |
| [CenibookRequests.java](backend/src/main/java/com/cenibook/CenibookRequests.java) | Request DTOs and data validation structures. |
| [CenibookPublicAndAuth.java](backend/src/main/java/com/cenibook/CenibookPublicAndAuth.java) | Public APIs, user registration, authentication and OTP verification. |
| [CenibookBookingAndPayment.java](backend/src/main/java/com/cenibook/CenibookBookingAndPayment.java) | Ticket bookings, seat reservations and Razorpay payment operations. |
| [CenibookOwnerAndAdmin.java](backend/src/main/java/com/cenibook/CenibookOwnerAndAdmin.java) | Cinema owner operations and administrator management APIs. |

---

## Getting Started

### Prerequisites

Make sure you have installed:

- Java Development Kit (JDK) 21 or later.
- Apache Maven.
- MariaDB or MySQL.
- Git.
- A modern web browser.

### 1. Clone the Repository

```bash
git clone YOUR_REPOSITORY_URL
cd CineBook
```

### 2. Configure the Database

Create the database:

```sql
CREATE DATABASE cenibook;
```

Import the database schema:

```bash
mariadb -u root -p cenibook < backend/src/main/resources/schema.sql
```

### 3. Configure Environment Variables

Navigate to the backend directory:

```bash
cd backend
```

Create your environment file:

```bash
cp .env.example .env
```

Configure the required credentials in `.env`:

```env
SERVER_PORT=8080

DB_URL=jdbc:mariadb://localhost:3306/cenibook
DB_USERNAME=cinebook
DB_PASSWORD=YOUR_DATABASE_PASSWORD

JWT_SECRET=YOUR_SECRET_KEY
JWT_EXPIRATION=86400000

ADMIN_API_KEY=YOUR_ADMIN_KEY

RAZORPAY_KEY_ID=
RAZORPAY_KEY_SECRET=
RAZORPAY_WEBHOOK_SECRET=

MSG91_AUTH_KEY=
MSG91_OTP_TEMPLATE_ID=

FIREBASE_WEB_API_KEY=

GOOGLE_PLACES_API_KEY=
CINEMA_DEFAULT_CITY=

TMDB_API_KEY=
```

Fill in the credentials for the external services you intend to use. Refer to `.env.example` for all supported configuration options.

### 4. Start the Backend

From the `backend` directory:

```bash
mvn spring-boot:run
```

The backend API will start at:

```text
http://localhost:8080
```

Health check:

```text
http://localhost:8080/api/health
```

### 5. Start the Frontend

Open another terminal from the project root:

```bash
python -m http.server 5500 --directory frontend
```

Open your browser:

```text
http://localhost:5500
```

---

## API Modules

The backend exposes REST API functionality for the following modules:

| API Endpoint | Description |
|---|---|
| `/api/health` | Backend health status |
| `/api/auth` | Registration, login and authentication |
| `/api/movies` | Movie catalogue and details |
| `/api/cinemas` | Cinema discovery and management |
| `/api/shows` | Showtimes and seat availability |
| `/api/bookings` | Ticket booking and booking history |
| `/api/payments` | Payment creation and verification |
| `/api/owner` | Cinema owner operations |
| `/api/admin` | Administrative operations |

---

## Database

CineBook uses MariaDB for storing application data.

The database manages information related to:

- Users and authentication.
- Movies and cinemas.
- Screens and seats.
- Movie shows and schedules.
- Ticket bookings.
- Payment transactions.
- Cinema owner payment settings.

The database schema is available here:

[View Database Schema](backend/src/main/resources/schema.sql)

---

## Integrations

| Service | Purpose |
|---|---|
| Razorpay | Online payment processing |
| TMDB | Movie metadata and movie search |
| Google Places API | Nearby cinema discovery |
| MSG91 | OTP verification |
| Firebase | Phone authentication |

---

## Security

CineBook implements multiple security mechanisms:

- JWT-based authentication.
- Spring Security configuration.
- Password hashing.
- OTP verification.
- Protected administrative operations.
- Environment-based credential management.
- Payment signature verification.

**Important:** Never commit your `.env` file, API keys, database passwords, or private credentials to GitHub.

---

## Future Scope

Potential improvements include:

- Enhanced 3D cinema experience.
- Advanced cinema discovery.
- Improved booking management.
- Additional payment options.
- Performance optimization.
- Production deployment and monitoring.

---

## Authors

**Pavan Badiger**, **Manjunath Neeli**, **Parasharam Vaddar**

Developers of CineBook.

---

<p align="center">
  <strong>CineBook</strong>
  <br>
  Making movie ticket booking simpler.
</p>
