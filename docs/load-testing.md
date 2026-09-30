# Load testing — JMeter

> Viết 23/09/2026. Cách chạy và đọc một bài load test cho đường mua flash sale, kèm các lỗi đo đã gặp.
> Người mới dùng JMeter: đọc [`jmeter-setup.md`](./jmeter-setup.md) trước.

---

## 1. Buổi này để làm gì — hai sản phẩm

| | Sản phẩm | Vì sao cần |
|---|---|---|
| **① Kỹ năng** | Dùng được JMeter + **đọc được báo cáo** + biết khi nào phép đo **không hợp lệ** | Dùng lại được ở mọi dự án sau |
| **② Kết quả** | **3 câu SQL chậm nhất** + **bảng số p50/p95/p99/throughput** | Input cho bước `EXPLAIN` và số "trước" để so với số "sau" |

Cả hai đều tính. ① không có thì lần sau lại phải hỏi; ② không có thì bước `EXPLAIN` chạy trên query đoán mò.

**Chuỗi 3 bước:**
`JMeter (query nào chậm?)` → `EXPLAIN (vì sao chậm?)` → `Index (sửa xong nhanh hơn bao nhiêu?)`

---

## 2. JMeter — năm khái niệm, chỉ năm

| Khái niệm | Nghĩa | Trong file `scripts/flashsale-load.jmx` |
|---|---|---|
| **Test Plan** | Cả bài test | Nút gốc |
| **Thread Group** | Nhóm người dùng ảo. **1 thread = 1 người** | `00 - WARMUP` (5 người) và `01 - LOAD ramp` (200 người) |
| **Ramp-up** | Bao lâu để **thả hết** số người đó vào. Ramp 10s + 200 người = ~20 người/giây | `-Jramp=10` |
| **Duration** *(hoặc Loops)* | Khi nào thread **chết**. Theo thời gian, hoặc theo số vòng | `-Jduration=60` |
| **Sampler (HTTP Request)** | Một lần bấm. Chính là `POST /api/v1/flash-sales/1/buy` | Nút lá |

### Duration hay Loops — chọn sai là hỏng cả bài đo

- **Loops**: mỗi thread làm N request rồi **chết**.
- **Duration**: mỗi thread làm **liên tục** cho tới khi hết giờ.

🔴 **Ca thật 23/09:** đặt `loops=5`, mỗi thread làm 5 request (~40ms) rồi chết, trong khi ramp kéo 30 giây. Thread 1 chết từ giây 0,04; thread 2 mới vào giây 0,15. **Chúng không bao giờ gặp nhau.**
→ Khai 200 người, thực tế đo được **tối đa 2 người cùng lúc**.
→ Kết luận: **muốn đo tranh chấp thì phải dùng duration**, không dùng loops.

### Dùng UI hay dòng lệnh

- **UI** (`jmeter` gõ trần): để **nhìn cây, sửa tham số, xem từng response**. Thêm `View Results Tree` để đọc *nội dung* lỗi — chính nó cho thấy ngay `409 Flash sale is not active`.
- **Dòng lệnh** (`jmeter -n`): để **đo**. UI vẽ đồ thị realtime ngốn CPU/RAM và làm lệch số.

> Quy trình chuẩn trong công ty: **dựng plan bằng UI → lưu `.jmx` → đo bằng CLI.**

---

## 3. Đọc báo cáo — từng cột, bằng số thật của mình

Mở `target/report-*/index.html`, bảng **Statistics**. Đây là kết quả chạy lần 2 (23/09 17:41):

| Label | #Samples | Error % | Average | Min | Max | Median | 90th | 95th | 99th | Throughput |
|---|---|---|---|---|---|---|---|---|---|---|
| `POST buy` | 1000 | 0.00% | 7.97 | 5 | 37 | 7.00 | 11.00 | 13.00 | 16.00 | 33.53/s |
| `POST buy (warmup)` | 100 | 0.00% | 8.43 | 6 | 37 | 7.00 | 11.00 | 12.00 | 36.78 | 58.82/s |

### Đọc theo thứ tự này, đừng đọc từ trái sang

**Bước 1 — `Error %`.** Khác 0 thì **dừng, mọi số còn lại vô nghĩa**.
*Lần chạy đầu 23/09: Error = 100%, mà `Average = 5ms` trông rất đẹp — 5ms đó là thời gian **bị từ chối**, không phải thời gian mua hàng.*

**Bước 2 — bỏ qua dòng `(warmup)`.** Nó tồn tại để hâm JVM (JIT chưa compile thì chậm giả tạo). Chỉ đọc dòng `POST buy`.

**Bước 3 — `Median` (p50) = 7ms.** Nửa số người nhanh hơn mức này. Đây là *"cảm giác bình thường"*.

**Bước 4 — `95th` = 13ms, `99th` = 16ms.** 🔑 **Hai con số quan trọng nhất.**
p99 = 16ms nghĩa là **1% người dùng chờ ≥16ms**. Nghe nhỏ, nhưng nếu p99 = 2000ms thì 1% khách hàng chờ 2 giây — **và họ chính là người đi phàn nàn**.

**Bước 5 — `Average` = 7.97ms. Con số ít giá trị nhất.**
Ví dụ: 99 request 10ms + 1 request 5000ms → trung bình 60ms, nghe ổn. Nhưng có **một người chờ 5 giây**. Trung bình **giấu đúng cái đuôi** cần thấy. Đây là lý do ngành dùng percentile chứ không dùng mean.

**Bước 6 — `Throughput` = 33.53/s.** Sức chứa: hệ thống nuốt được 33 request mỗi giây.

**Bước 7 — `Max` = 37ms.** Request tệ nhất. Lệch xa p99 nghĩa là có **đuôi dài** — thường là GC pause hoặc một lần chờ lock.

### APDEX
`Apdex = 1.000` nghĩa là **mọi request đều dưới ngưỡng "hài lòng" 500ms**. Đây là điểm tổng hợp, chỉ liếc qua — nó không thay được p99.

---

## 4. 🔴 Ba phép kiểm TÍNH HỢP LỆ — làm trước khi tin bất kỳ số nào

Bài học đắt nhất ngày 23/09: **báo cáo đẹp không có nghĩa phép đo đúng.** Ba lần chạy, hai lần báo cáo xanh mà số vô nghĩa.

| # | Kiểm gì | Cách kiểm | Hỏng thì sao |
|---|---|---|---|
| **1** | **Error % = 0** | Nhìn bảng Statistics | Đang đo đường lỗi, không phải đường thành công |
| **2** | **Concurrency thật = số mình khai** | `allThreads` trong `.jtl` (cột 13) | Khai 200 mà thực tế 2 → đang đo hệ thống **rảnh rỗi** |
| **3** | **Dữ liệu cho phép chạy đường thành công** | Sale phải `ACTIVE`, còn hạn, còn stock | Sold-out / hết hạn → 409 hàng loạt |

```powershell
# Phép kiểm 2 — chạy SAU mỗi lần đo
Get-Content target/load-c200.jtl | Select-Object -Skip 1 |
  ForEach-Object { ($_ -split ',')[12] } | Measure-Object -Maximum
```

```powershell
# Phép kiểm 3 — chạy TRƯỚC mỗi lần đo
docker exec flashsale-api-db-1 psql -U flashsale -d flashsale -c "SELECT id, available_stock, status, end_at > now() AS con_han FROM flash_sales WHERE id=1;"
```

> ⚠️ **Cái bẫy 409 kép:** code ném `IllegalStateException` cho **cả** *"Sold out"* **lẫn** *"Flash sale is not active"*, và cả hai ra **cùng mã 409**. Nhìn số 409 không phân biệt được. Phải đọc **body** của response (`View Results Tree` trong UI) hoặc query DB.

---

## 5. Phân tích — cây quyết định

Sau khi ba phép kiểm đều đạt, đọc số theo cây này:

```
p99 có xấu không (>500ms)?
│
├── KHÔNG ──► Tăng threads lên tiếp cho tới khi nó xấu.
│            Chưa thấy điểm gãy thì chưa biết sức chứa.
│
└── CÓ ─────► Chậm ở ĐÂU?
             │
             ├── pg_stat_activity: wait_event_type = 'Lock'
             │   └─► Tranh chấp khoá. FOR UPDATE xếp hàng trên
             │       cùng một dòng tồn kho. Không phải lỗi index.
             │
             ├── pg_stat_activity: rỗng / query chạy nhanh
             │   └─► DB rảnh mà app chậm ⇒ nghẽn ở TẦNG APP:
             │       HikariCP pool cạn (mặc định 10) hoặc Tomcat thread.
             │
             └── pg_stat_activity: query chạy LÂU
                 └─► 🎯 Chép câu query đó ra. ĐÂY LÀ OUTPUT ①,
                     là đầu vào của EXPLAIN ngày mai.
```

**Cách so hai lần đo:** chỉ đổi **một** biến mỗi lần. Đổi pool 10→50 thì giữ nguyên threads/ramp/duration. Đổi hai thứ cùng lúc thì không biết cái nào gây ra chênh lệch.

---

## 6. Lệnh

```powershell
# Chuẩn bị dữ liệu (phép kiểm 3)
docker exec flashsale-api-db-1 psql -U flashsale -d flashsale -c "UPDATE flash_sales SET status='ACTIVE', available_stock=500000, start_at=now()-interval '1 hour', end_at=now()+interval '30 days' WHERE id=1;"

# Đo — 70 giây
cd D:\learn\Career\flashsale-api\flashsale-api
jmeter -n -t scripts/flashsale-load.jmx -Jthreads=200 -Jramp=10 -Jduration=60 -l target/load-c200.jtl -e -o target/report-c200

# Trong lúc đang chạy, terminal thứ 2 — chạy 2-3 lần, đây là OUTPUT ①
docker exec flashsale-api-db-1 psql -U flashsale -d flashsale -c "SELECT now()-query_start AS runtime, wait_event_type, wait_event, left(query,90) FROM pg_stat_activity WHERE state='active' AND query NOT ILIKE '%pg_stat_activity%' ORDER BY runtime DESC LIMIT 5;"

# Kiểm tính hợp lệ rồi mới đọc report
Get-Content target/load-c200.jtl | Select-Object -Skip 1 | ForEach-Object { ($_ -split ',')[12] } | Measure-Object -Maximum
start target/report-c200/index.html
```

---

## 7. Bảng ghi kết quả — chép vào `PROBLEMS.md`

**Ghi đủ tham số, không chỉ kết quả.** Thiếu tham số thì hai tuần sau chính mình không đọc lại được số của mình.

```
| Tham số        | Lần A | Lần B |
|----------------|-------|-------|
| threads        | 200   | 200   |
| ramp (s)       | 10    | 10    |
| duration (s)   | 60    | 60    |
| HikariCP pool  | 10    | 50    |
| MAX allThreads |       |       |   <- phép kiểm 2
| Error %        |       |       |   <- phép kiểm 1

| Kết quả    | Lần A | Lần B |
|------------|-------|-------|
| p50        |       |       |
| p95        |       |       |
| p99        |       |       |
| throughput |       |       |

3 query chậm nhất:
1.
2.
3.

Cổ chai nằm ở ____, vì ____
```

---

## 8. Bốn câu tự kiểm

1. **Vì sao dùng p99 chứ không dùng trung bình?**
2. **Vì sao phải warmup JVM trước khi đo?**
3. **Làm sao biết bài load test của mình có thật sự tạo được tải hay không?** *(→ `allThreads`, và ca thật 23/09 khai 200 đo được 2)*
4. **Threads nhiều hơn connection pool thì đang đo cái gì?** *(→ pool starvation, không phải hệ thống)*

Câu 3 là câu ít người trả lời được — và nó đến từ một lần làm sai thật.
