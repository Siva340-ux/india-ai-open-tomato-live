# tomato-live-dispatch

Order dispatch, payment webhook verification, and live rider tracking backend built with **Java 21** and **Spring Boot**, deployed on **Railway** with **MySQL** and **Redis**.

## Live Deployment
- **Base URL:** `https://india-ai-open-tomato-live-production.up.railway.app`
- **API Docs (Swagger / OpenAPI 3.1):** `https://india-ai-open-tomato-live-production.up.railway.app/docs`
- **OpenAPI Spec:** `/v3/api-docs`

## Architecture Highlights
- **Webhook Integrity:** HMAC-SHA256 signature verification (`X-Signature`) rejects forged payment webhooks (`401 Unauthorized`) before mutating order state.
- **Auth Guardrails:** JWT bearer authentication protects API routes (`401 Missing or invalid token` when absent/invalid).
- **Storage & Fanout:** Persistent **MySQL** for order/event state and **Redis** for low-latency dispatch fanout and rider workflows.
- **Reproducible Builds:** Multi-stage Java 21 `Dockerfile` (`eclipse-temurin:21-jdk` -> `eclipse-temurin:21-jre`) running `app.jar` on `${PORT:-8080}`.

## API Surface
- **Webhooks:** `POST /api/payments/webhook`
- **Orders:** `POST /api/orders`, `GET /api/orders/{id}`, `POST /api/orders/{id}/status`
- **Dispatch & Riders:** `POST /api/dispatch/orders/{orderId}/fanout`, `GET /api/riders/offers`, `POST /api/riders/offers/{offerId}/accept`, `POST /api/riders/offers/{offerId}/reject`, `POST /api/riders/location`
- **Eval:** `POST /api/eval/actors`

## Environment Variables (Railway)
```env
SPRING_DATASOURCE_URL=jdbc:mysql://${{MySQL.MYSQLHOST}}:${{MySQL.MYSQLPORT}}/${{MySQL.MYSQLDATABASE}}?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC
SPRING_DATASOURCE_USERNAME=${{MySQL.MYSQLUSER}}
SPRING_DATASOURCE_PASSWORD=${{MySQL.MYSQLPASSWORD}}
SPRING_DATA_REDIS_HOST=${{Redis.REDISHOST}}
SPRING_DATA_REDIS_PORT=${{Redis.REDISPORT}}
SPRING_DATA_REDIS_PASSWORD=${{Redis.REDISPASSWORD}}
WEBHOOK_SECRET=<your-webhook-secret>
JWT_SECRET=<base64-256-bit-secret>
EVAL_ENABLED=true
