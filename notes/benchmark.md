# Locking benchmark — optimistic vs pessimistic trên hot row

**Ngày đo:** 21/08/2026 · **Môi trường:** máy dev Windows *(điền CPU/RAM)*, Postgres 17 chạy Testcontainers **cùng máy** → số chỉ có giá trị **so sánh tương đối**, không phải con số production.
**Tham số:** HikariCP pool = 50 · thread ≤ pool (không đo pool starvation) · warmup 2 vòng bỏ kết quả · mỗi kịch bản N request đồng thời (CountDownLatch mở cổng cùng lúc) vào **1 product duy nhất**, stock = N · optimistic = facade retry tối đa 3 lần + backoff 50ms · pessimistic = `SELECT ... FOR UPDATE`.
**Harness:** `LockBenchmarkTest` (chạy tay, `@Disabled` trên CI). Latency đo từ lúc gọi tới lúc trả về, gồm cả retry/backoff — tức là latency người dùng cảm nhận.

## Kết quả cuối (run 4 — 11/10/2026, sau khi sửa 2 bug, xem "Nhật ký phương pháp")

| Kịch bản | threads | success | fail | wall (ms) | p50 | p95 | p99 |
|---|---|---|---|---|---|---|---|
| Pessimistic | 10 | 10 | 0 | 27 | 15.9 | 27.6 | 27.6 |
| Optimistic | 10 | 6 | 4 | 180 | 68.5 | 179.2 | 179.2 |
| Pessimistic | 50 | **50** | 0 | 126 | 67.3 | 119.2 | 125.3 |
| Optimistic | 50 | 24 | **26 (52%)** | 215 | 158.1 | 209.3 | 211.2 |

> Fail của optimistic qua 4 lần chạy: **52-74%** — dao động lớn, đừng trích một con số đơn lẻ như thể nó cố định.

<details><summary>Run 3 (21/08) — giữ lại để đối chiếu, có bug <code>@Positive</code></summary>

| Kịch bản | threads | success | fail | wall (ms) | p50 | p95 | p99 |
|---|---|---|---|---|---|---|---|
| Pessimistic | 10 | 9 | 1 | 34 | 21.3 | 32.2 | 32.2 |
| Optimistic | 10 | 6 | 4 | 213 | 82.6 | 208.6 | 208.6 |
| Pessimistic | 50 | 49 | 1 | 162 | 84.3 | 152.7 | 160.2 |
| Optimistic | 50 | 15 | 35 (70%) | 271 | 164.6 | 268.2 | 268.2 |
</details>

## Phát hiện

1. **Pessimistic = hàng đợi dự đoán được.** p50 ≈ ½ wall, p99 ≈ wall — thread cuối chờ đúng bằng cả hàng. Mọi request đều thành công (50/50 sau khi sửa bug — xem run 4). Throughput hot row ~300 req/s.
2. **Optimistic trên hot row từ chối 54-74% request** (dao động qua 3 lần chạy) khi cạn 3 retry. Latency của người thắng bị backoff chi phối.
3. **Backoff không phải để lịch sự — để lệch pha.** Run 2 (lỡ xoá backoff): p50 giảm 162→69ms nhưng fail tăng 54%→74%, vì các đợt retry đồng pha đâm vào nhau (thundering herd). Khôi phục backoff là bắt buộc.
4. **Giới hạn phạm vi:** benchmark này đo đúng một kịch bản — tranh chấp cực đại trên MỘT row. Đây là sân nhà của pessimistic. Optimistic thắng khi xung đột hiếm (write rải trên nhiều row) — setup này cố tình không đo trường hợp đó. Kết luận rút ra: **chọn lock theo phân bố tranh chấp, không theo niềm tin.**

## Nhật ký phương pháp (3 lần chạy — vì sao 2 lần đầu bị loại)

| Run | Kết quả bất thường | Nguyên nhân truy ra |
|---|---|---|
| 1 | Pessimistic x50 wall = **75.348ms**, lock bàn giao đều tăm tắp ~1507ms/lần | `Thread.sleep(1500)` demo còn sót trong `decreaseStockWithPessimisticLock` — mỗi tx ôm lock 1.5s. 50 × 1.5s ≈ 75s, khớp từng ms |
| 2 | Optimistic p50 giảm nửa nhưng fail 54%→74% | Xoá nhầm **backoff** trong facade thay vì sleep demo → retry đồng pha |
| 3 | Pessimistic fail **đúng 1** ở mọi lần (x10 lẫn x50) | Harness nuốt exception nên chưa thấy — xem run 4 |
| 4 | (11/10) Thêm log exception vào catch → lộ **2 bug** | ① `@Positive` trên `Product.stock`: người mua **món cuối** đưa kho 1→0, Bean Validation chặn lúc update → món cuối **không bao giờ bán được**. Vì luôn là món cuối nên luôn fail đúng 1, bất kể 10 hay 50 luồng. Sửa: `@PositiveOrZero` (hết hàng đã có `InsufficientStockException` lo). ② `@CacheEvict(key = "#id")` trong `ProductStockFacade` trong khi tham số tên `productId` → key null → evict nổ **sau** khi đã trừ kho và commit → optimistic báo fail dù DB đã ghi (0/50). Vào từ commit Redis cache 08/09, sau run 3. Facade chỉ benchmark gọi, API không dính. Sửa: đổi tên tham số cho khớp key |

> Bài học phương pháp: số vô lý là artifact cho tới khi chứng minh ngược lại — timestamps cách đều nhau chính là dấu vân tay của sleep nhân tạo.

## Câu hỏi mở

- [x] ~~**Pessimistic fail = đúng 1 ở mọi lần chạy**~~ → **Đóng 11/10:** `@Positive` trên `stock` chặn kho về 0 (xem run 4). Bài học: **một con số fail không kèm lý do thì chưa phải kết quả đo** — harness giờ luôn in exception.
- [ ] **Oversell check — 50 người mua, kho 49** (`PESSIMISTIC 50/49` trong harness): kỳ vọng đúng 49 thành công, 1 `InsufficientStockException`, `final stock = 0`. *(điền kết quả)*
