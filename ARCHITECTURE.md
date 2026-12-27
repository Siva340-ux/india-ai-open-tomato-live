# Architecture Overview — `tomato-live-dispatch`

## System Architecture Diagram

```text
                        +-----------------------------------+
                        | External Payment Provider / Eval  |
                        |  (POST /api/payments/webhook)     |
                        +-----------------+-----------------+
                                          |
                                          | HMAC-SHA256 (X-Signature)
                                          v
+--------------------+     HTTPS     +-----------------------------------+
| Client / Swagger   +-------------> | Railway Edge (sin1)               |
| (/docs, REST API)  |   Bearer JWT  | india-ai-open-tomato-live-        |
+--------------------+               | production.up.railway.app         |
                                     +-----------------+-----------------+
                                                       |
                                                       | Port 8080 (Dockerfile ENTRYPOINT)
                                                       v
                                     +-----------------------------------+
                                     | Spring Boot App (Java 21)         |
                                     |  - Security Filter (JWT + HMAC)   |
                                     |  - webhook-controller             |
                                     |  - order-controller               |
                                     |  - dispatch-controller            |
                                     |  - eval-controller                |
                                     +----+-------------------------+----+
                                          |                         |
                     JDBC (MySQL)         |                         | Redis Protocol
                                          v                         v
                         +----------------+-------+   +-------------+--------------+
                         | Railway MySQL          |   | Railway Redis              |
                         | (mysql-volume)         |   | (redis-volume)             |
                         | Orders, Events, State  |   | Dispatch Fanout & Cache    |
                         +------------------------+   +----------------------------+
