# Locking benchmark — optimistic vs pessimistic trên hot row

**Ngày đo:** 21/08/2026 · **Môi trường:** máy dev Windows *(điền CPU/RAM)*, Postgres 17 chạy Testcontainers **cùng máy** → số chỉ có giá trị **so sánh tương đối**, không phải con số production.
**Tham số:** HikariCP pool = 50 · thread ≤ pool (không đo pool starvation) · warmup 2 vòng bỏ kết quả · mỗi kịch bản N request đồng thời (CountDownLatch mở cổng cùng lúc) vào **1 product duy nhất**, stock = N · optimistic = facade retry tối đa 3 lần + backoff 50ms · pessimistic = `SELECT ... FOR UPDATE`.
**Harness:** `LockBenchmarkTest` (chạy tay, `@Disabled` trên CI). Latency đo từ lúc gọi tới lúc trả về, gồm cả retry/backoff — tức là latency người dùng cảm nhận.

## Kết quả cuối (run 3 — sạch)

| Kịch bản | threads | success | fail | wall (ms) | p50 | p95 | p99 |
|---|---|---|---|---|---|---|---|
| Pessimistic | 10 | 9 | 1 | 34 | 21.3 | 32.2 | 32.2 |
| Optimistic | 10 | 6 | 4 | 213 | 82.6 | 208.6 | 208.6 |
| Pessimistic | 50 | 49 | 1 | 162 | 84.3 | 152.7 | 160.2 |
| Optimistic | 50 | 15 | **35 (70%)** | 271 | 164.6 | 268.2 | 268.2 |

## Phát hiện

1. **Pessimistic = hàng đợi dự đoán được.** p50 ≈ ½ wall, p99 ≈ wall — thread cuối chờ đúng bằng cả hàng. Mọi request (trừ 1 — xem câu hỏi mở) đều thành công. Throughput hot row ~300 req/s.
2. **Optimistic trên hot row từ chối 54-74% request** (dao động qua 3 lần chạy) khi cạn 3 retry. Latency của người thắng bị backoff chi phối.
3. **Backoff không phải để lịch sự — để lệch pha.** Run 2 (lỡ xoá backoff): p50 giảm 162→69ms nhưng fail tăng 54%→74%, vì các đợt retry đồng pha đâm vào nhau (thundering herd). Khôi phục backoff là bắt buộc.
4. **Giới hạn phạm vi:** benchmark này đo đúng một kịch bản — tranh chấp cực đại trên MỘT row. Đây là sân nhà của pessimistic. Optimistic thắng khi xung đột hiếm (write rải trên nhiều row) — setup này cố tình không đo trường hợp đó. Kết luận rút ra: **chọn lock theo phân bố tranh chấp, không theo niềm tin.**

## Nhật ký phương pháp (3 lần chạy — vì sao 2 lần đầu bị loại)

| Run | Kết quả bất thường | Nguyên nhân truy ra |
|---|---|---|
| 1 | Pessimistic x50 wall = **75.348ms**, lock bàn giao đều tăm tắp ~1507ms/lần | `Thread.sleep(1500)` demo còn sót trong `decreaseStockWithPessimisticLock` — mỗi tx ôm lock 1.5s. 50 × 1.5s ≈ 75s, khớp từng ms |
| 2 | Optimistic p50 giảm nửa nhưng fail 54%→74% | Xoá nhầm **backoff** trong facade thay vì sleep demo → retry đồng pha |
| 3 | Số hợp lệ (bảng trên) | Xoá đúng sleep, khôi phục backoff |

> Bài học phương pháp: số vô lý là artifact cho tới khi chứng minh ngược lại — timestamps cách đều nhau chính là dấu vân tay của sleep nhân tạo.

## Câu hỏi mở

- [ ] **Pessimistic fail = đúng 1 ở mọi lần chạy** (x10 lẫn x50, cả 3 run) — quá đều để là ngẫu nhiên. Việc tiếp: log `e.getClass() + message` trong catch của harness, chạy lại, truy root cause → lên PROBLEMS.md khi tìm ra.
