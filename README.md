# Phone OTP Authentication — Spring Boot

A runnable Java 17 / Spring Boot REST API demonstrating phone-number OTP login, OTP expiry, resend cooldown, attempt limits, BCrypt-hashed OTP storage, and JWT-protected endpoints.

## 1. Run locally

Requirements: JDK 17+, Maven 3.9+, and PostgreSQL.

Create a database (e.g. `otp_auth`), set credentials via environment variables, and start the app:

```bash
export DB_URL=jdbc:postgresql://localhost:5432/otp_auth
export DB_USERNAME=postgres
export DB_PASSWORD=your_postgres_password
mvn spring-boot:run
```

For local testing without an SMS gateway, set `SMS_PROVIDER=log` so the OTP is printed in the console.

For 2Factor SMS OTP delivery, set `SMS_PROVIDER=twofactor` and provide `TWOFACTOR_API_KEY` through the environment or a local, untracked `.env` file. `TWOFACTOR_CHANNEL` defaults to `SMS`; configure the provider's SMS template with `TWOFACTOR_TEMPLATE` if needed. Do not commit provider credentials.

The Docker build excludes local `.env` files. For Render, add provider credentials as service environment variables. If using Twilio, set `SMS_PROVIDER=twilio`, `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, and `TWILIO_FROM_NUMBER`; no Twilio credentials are hard-coded in the image.

The public health endpoint is `GET http://localhost:8080/actuator/health`. It reports application and dependency health without exposing component details.

## 2. API flow

Use E.164 phone format (India example: `+919876543210`).

### Request OTP

```bash
curl -X POST http://localhost:8080/api/auth/request-otp \
  -H 'Content-Type: application/json' \
  -d '{"phoneNumber":"+919876543210"}'
```

Find the development OTP in the application console.

### Verify OTP and get JWT

```bash
curl -X POST http://localhost:8080/api/auth/verify-otp \
  -H 'Content-Type: application/json' \
  -d '{"phoneNumber":"+919876543210","otp":"123456"}'
```

Response:

```json
{"accessToken":"<jwt>","tokenType":"Bearer"}
```

### Call a protected endpoint

```bash
curl http://localhost:8080/api/me \
  -H 'Authorization: Bearer <jwt>'
```

## 3. Enable real SMS using Twilio

Create/configure a Twilio account and a sender number permitted for your destination. Set environment variables, then run:

```bash
export SMS_PROVIDER=twilio
export TWILIO_ACCOUNT_SID=your_account_sid
export TWILIO_AUTH_TOKEN=your_auth_token
export TWILIO_FROM_NUMBER=+1xxxxxxxxxx
export JWT_SECRET='replace-with-a-cryptographically-random-secret-at-least-32-bytes-long'
mvn spring-boot:run
```

For Indian production traffic, confirm current DLT/template, sender-ID, and provider requirements with your chosen SMS gateway (for example, an India-focused provider). Implement `SmsSender` for that provider; keep credentials in a secret manager/environment variables, never source control.

## 4. Important production hardening

This is a starter project, not a production-ready identity service. Before deployment:
- Add distributed rate limits per phone number and IP (e.g. Redis/API gateway), abuse detection, CAPTCHA/risk checks, and monitoring.
- Use a persistent database such as PostgreSQL; configure migrations (Flyway/Liquibase), backups, and retention cleanup for OTP rows.
- Avoid logging OTPs; the included log sender is development-only.
- Use an SMS provider with delivery callbacks and handle provider failures transactionally.
- Use a cryptographically random JWT secret, short token lifetime, refresh-token rotation/revocation, and key rotation.
- Consider generic responses to prevent phone-number enumeration, and enforce HTTPS.
- Add tests, audit logging without OTP values, and operational alerts.
- Review privacy/consent and applicable telecom requirements for your deployment region.

## 5. Configuration

| Property | Default | Purpose |
|---|---:|---|
| `app.otp.ttl-seconds` | 300 | OTP validity |
| `app.otp.resend-cooldown-seconds` | 60 | Minimum resend interval |
| `app.otp.max-attempts` | 5 | Verification attempts |
| `app.jwt.expiration-seconds` | 3600 | Access-token lifetime |
| `app.sms.provider` | `twofactor` | `log`, `twilio`, or `twofactor` |
| `app.sms.twofactor.api-key` | — | 2Factor API key; set via `TWOFACTOR_API_KEY` |

