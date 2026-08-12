# Flash Sale API

![CI](https://github.com/trongphan-dev/flashsale-api/actions/workflows/ci.yml/badge.svg)
[Docker image trên GHCR](https://github.com/trongphan-dev/flashsale-api/pkgs/container/flashsale-api)

REST API mô phỏng hệ thống flash sale e-commerce, xây bằng Spring Boot. Bài toán trung tâm: **oversell** — 100 người mua đồng thời một sale chỉ có 10 suất thì hệ thống phải chốt đúng 10 order, không bao giờ nhiều hơn (không có lock, bản demo trong repo này bán lọt 94/100).

## Quick start

Chỉ cần Docker:

```bash
docker compose up -d --build
```

Chờ `docker compose ps` báo cả 2 service `(healthy)` (db check bằng `pg_isready`, app check bằng Actuator), rồi mở:

- Swagger UI: http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health

Không cần chạy app vẫn xem được API spec tại [docs/openapi.json](docs/openapi.json).

## Tech stack

Java 21 · Spring Boot 3.5 · PostgreSQL 17 · Flyway · Testcontainers · springdoc-openapi · Docker Compose · GitHub Actions → GHCR

## Kiến trúc

```mermaid
flowchart LR
    C[Client] --> A[REST Controller<br/>/api/v1]
    A --> S[Service layer<br/>pessimistic lock - SELECT FOR UPDATE]
    S --> P[(PostgreSQL 17<br/>schema: Flyway V1-V4)]
    J[Scheduled job<br/>đóng sale hết hạn] --> P
```

## API chính

| Method | Path | Mô tả | Codes |
|---|---|---|---|
| POST | `/api/v1/flash-sales/{id}/buy` | Mua 1 suất flash sale | 200 · 400 · 404 · 409 sold-out |
| POST | `/api/v1/orders` | Đặt order thường (FAILED nếu hết stock) | 200 · 400 · 404 |
| GET | `/api/v1/products` | Danh sách product — phân trang + filter name/giá | 200 |
| POST | `/api/v1/products` | Tạo product | 200 · 400 |
| PUT | `/api/v1/products/{id}` | Cập nhật product | 200 · 400 · 404 |
| DELETE | `/api/v1/products/{id}` | Xoá product | 204 · 404 |

## Problems solved

Mỗi con số dưới đây đều do test trong repo đo ra — chi tiết đầy đủ ở [PROBLEMS.md](PROBLEMS.md).

**1. Oversell do race condition.** 100 request mua đồng thời, sale có 10 stock: bản check-then-set không lock cho lọt **94/100 order** (stock trong DB còn 4 — lost update chồng lên nhau). Root cause: đọc stock rồi mới trừ, hai transaction cùng đọc giá trị cũ. Fix: pessimistic lock `SELECT ... FOR UPDATE`. Sau fix: **đúng 10/100**, stock về 0 — [FlashSaleRaceConditionTest](src/test/java/com/trongphan/flashsale_api/repository/FlashSaleRaceConditionTest.java) giữ cả hai kịch bản, bản không lock để tái hiện bug, bản có lock có assertion chặn regression. Trade-off: lock serialize request trên cùng row → giảm throughput; hướng nâng cấp là Redis distributed lock (roadmap).

**2. N+1 query.** `findAll()` 25 sản phẩm rồi chạm lazy `category`: **23 query** (1 danh sách + 22 category khác nhau). Fix: `JOIN FETCH` (và biến thể `@EntityGraph`) → **1 query**. Không đếm log bằng mắt — [ProductNPlusOneTest](src/test/java/com/trongphan/flashsale_api/repository/ProductNPlusOneTest.java) đo bằng Hibernate Statistics và assert đúng công thức `1 + số category`. Trade-off: không EAGER hoá quan hệ để "trị" N+1 — fetch theo từng use-case.

**3. Transaction pitfall: rollback-only.** `POST /orders` lúc hết stock trả 500 `UnexpectedRollbackException` dù exception đã được catch. Root cause: `InsufficientStockException` (RuntimeException) chui qua proxy `@Transactional(REQUIRED)` của service con → transaction chung bị đánh dấu rollback-only **trước khi** caller kịp catch → commit nổ. Fix: `noRollbackFor = InsufficientStockException.class` — hết stock là nghiệp vụ dự kiến, order FAILED phải được lưu. Chứng minh bằng [OrderTransactionRollbackTest](src/test/java/com/trongphan/flashsale_api/service/OrderTransactionRollbackTest.java). Cùng gốc proxy: `@Retryable`/`@Transactional` gọi từ chính class đó không kích hoạt → tách [ProductStockFacade](src/main/java/com/trongphan/flashsale_api/facade/ProductStockFacade.java).

**4. Schema versioning.** Bỏ `ddl-auto` sinh schema tự động → Flyway migration `V1..V4` + `ddl-auto: validate` (Hibernate chỉ đối chiếu, không sửa schema). Test chạy trên PostgreSQL thật qua Testcontainers nên migration được verify ở CI mỗi lần push. Trade-off: đổi schema nào cũng phải viết migration, bù lại schema thành code — review được, tái lập được trên mọi máy.

**5. Image 1.31 GB → 393 MB, CI build 2m17s → 1m02s.** Multi-stage build: stage builder (Maven + JDK, 1.31 GB) không bị ship, runtime chỉ còn JRE-alpine + layered jar (393 MB). CI cache BuildKit `type=gha,mode=max`: docker build 2m17s → 1m02s, cả pipeline 3m58s → 2m22s khi chỉ đổi code (layer dependencies giữ nguyên nhờ thứ tự `COPY pom.xml` → `go-offline` → `COPY src`).

## Roadmap

Redis distributed lock → tách microservices → Kafka event pipeline.
