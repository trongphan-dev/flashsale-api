# Flash Sale API

![CI](https://github.com/trongphan-dev/flashsale-api/actions/workflows/ci.yml/badge.svg)
[Docker image trên GHCR](https://github.com/trongphan-dev/flashsale-api/pkgs/container/flashsale-api)

REST API mô phỏng hệ thống flash sale e-commerce, xây bằng Spring Boot. Bài toán trung tâm: **oversell** — khi hàng trăm người mua đồng thời một sale chỉ có 10 suất, hệ thống phải đảm bảo đúng 10 order thành công, không bao giờ nhiều hơn.

## Quick start

Chỉ cần Docker:

```bash
docker compose up -d --build
```

Chờ `docker compose ps` báo cả 2 service `(healthy)`, rồi mở:

- Swagger UI: http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health

Không chạy app cũng xem được API spec tại [docs/openapi.json](docs/openapi.json).

## Tech stack

Java 21 · Spring Boot 3.5 · PostgreSQL 17 · Flyway · Testcontainers · springdoc-openapi · Docker Compose · GitHub Actions → GHCR

## Kiến trúc

```mermaid
flowchart LR
    C[Client] --> A[REST Controller<br/>/api/v1]
    A --> S[Service layer<br/>pessimistic lock - SELECT FOR UPDATE]
    S --> P[(PostgreSQL 17<br/>schema quản lý bằng Flyway)]
    J[Scheduled job<br/>đóng sale hết hạn] --> P
```

## API chính

| Method | Path | Mô tả | Codes |
|---|---|---|---|
| POST | `/api/v1/flash-sales/{id}/buy` | Mua 1 suất flash sale | 200 · 404 · 409 sold-out |
| POST | `/api/v1/orders` | Tạo order | 🔴 [kiểm lại code thật] |
| GET | `/api/v1/products` | Danh sách product (phân trang) | 200 |
| POST | `/api/v1/products` | Tạo product | 🔴 [201 hay 200?] |
| PUT | `/api/v1/products/{id}` | Cập nhật product | 200 · 404 |
| DELETE | `/api/v1/products/{id}` | Xoá product | 🔴 [204 hay 200?] |

## Problems solved

**1. Oversell do race condition.** 100 request đồng thời mua sale có 10 stock → 🔴 [XX/100 — checkout commit trước fix, chạy lại test lấy số thật] order thành công. Root cause: check-then-update không nguyên tử — hai transaction cùng đọc `available_stock = 10` rồi cùng trừ. Fix: pessimistic lock (`SELECT ... FOR UPDATE`) + atomic decrement (`UPDATE ... WHERE available_stock >= :quantity`). Sau fix: đúng 10/100, kiểm chứng bằng concurrent test chạy trên Testcontainers. Trade-off: lock serialize các request trên cùng 1 row → throughput giảm; hướng nâng cấp là Redis distributed lock (roadmap).

**2. N+1 query.** Liệt kê flash sale kèm product: 🔴 [200 query — kiểm lại số này bằng log hibernate.SQL trước khi giữ] cho 1 trang kết quả. Root cause: lazy loading nổ 1 query/entity con. Fix: `JOIN FETCH` (và biến thể `@EntityGraph`) → 1 query duy nhất.

**3. Image size + tốc độ build CI.** Multi-stage build (JRE-alpine + layered jar): 🔴 [X.X GB — chạy docker build bản single-stage cũ để lấy số, hoặc bỏ vế này] → 393 MB. CI dùng BuildKit cache (`type=gha, mode=max`): docker build 2m17s → 1m02s (cache hit 0% → 36%), cả pipeline 3m58s → 2m22s.

**4. Transaction pitfalls.** Self-invocation: gọi method `@Transactional` từ cùng class không đi qua proxy → transaction không kích hoạt. Rollback-only: catch exception bên trong transaction nhưng transaction đã bị đánh dấu rollback-only → commit ném `UnexpectedRollbackException`. Demo cách ly bằng `REQUIRES_NEW` trong 🔴 [trỏ tới class/test cụ thể trong repo].

Chi tiết từng vấn đề (hiện tượng / root cause / fix / trade-off): [PROBLEMS.md](PROBLEMS.md)

## Roadmap

Redis distributed lock → tách microservices → Kafka event pipeline.
