# JMeter — tự dựng bài test bằng tay, từ con số 0

> Viết 29/09/2026. Đọc file này **trước** [`load-testing.md`](./load-testing.md).
> Mục tiêu: **tự tay dựng lại** được `scripts/flashsale-load.jmx` mà không nhìn file đó.
> Làm xong, mở file có sẵn ra so sánh thì phải nhận ra được từng nút.

---

## Phần 1 — Concept: load test trả lời câu hỏi gì

### Câu hỏi
App trả lời nhanh khi **một người** bấm. Vậy **N người bấm cùng lúc** thì sao?
- Có còn nhanh không? Chậm đi bao nhiêu?
- Tới bao nhiêu người thì bắt đầu gãy?
- Chậm là **do đâu**? (DB, khoá, pool connection, CPU, GC…)

### Vì sao không tự bấm được
Muốn 200 người cùng bấm thì cần 200 người thật. JMeter là **cái máy đóng vai 200 người**: mỗi "người" là một thread, bấm lặp đi lặp lại rồi ghi lại mỗi lần bấm mất bao lâu.

### Bài test nào cũng có đúng 4 vai

| Vai | Hỏi gì | Tên trong JMeter |
|---|---|---|
| **Ai** bấm | Bao nhiêu người, vào lúc nào, bấm bao lâu | **Thread Group** |
| Bấm **cái gì** | URL nào, method nào, body gì | **Sampler** (HTTP Request) |
| Bấm **kèm gì** | Header, cookie, token… dùng chung cho mọi lần bấm | **Config Element** (HTTP Header Manager) |
| **Ghi chép** kết quả | Mỗi lần bấm thành công hay lỗi, mất bao lâu | **Listener** (View Results Tree, Aggregate Report) |

Nhớ được 4 vai này thì mở JMeter ra sẽ thấy nó chỉ là **một cái cây gồm 4 loại nút**.

### Ba con số đọc ra được

- **Latency (thời gian chờ)**: một lần bấm mất bao lâu. Đọc theo **percentile**:
  - **p50**: một nửa số lần nhanh hơn mức này, tức cảm giác "bình thường".
  - **p99**: 1% lần chậm nhất. Đây là những người sẽ đi phàn nàn.
- **Throughput**: mỗi giây hệ thống xử lý xong **bao nhiêu** lần bấm, tức sức chứa.
- **Error %**: bao nhiêu lần bấm bị lỗi. **Khác 0 thì mọi số khác vô nghĩa.**

> Vì sao không dùng trung bình: 99 lần 10ms + 1 lần 5000ms thì trung bình ra 60ms, nghe ổn, trong khi có người chờ 5 giây. Trung bình **giấu mất cái đuôi**.

### Đo để làm gì: phán hệ thống = so số đo với nhu cầu

Load test trả lời câu hỏi của business: *"0h có 5.000 người mua trong 1 phút, có chịu nổi không, khách chờ bao lâu?"*
- 5.000 / 60s ≈ **83 req/s nhu cầu**. Đo được **196 req/s sức chứa** → đủ.
- *"196 req/s"* đứng một mình **không tốt cũng không tệ**. Chỉ có nghĩa khi đặt cạnh nhu cầu.

**Vì sao tăng dần N (ví dụ quán phở):** ít khách thì tô/phút tăng theo, khách chờ không đổi. Tới lúc bếp chạy hết mức thì **tô/phút đứng yên, khách chờ tăng vọt**. Đó là **điểm gãy = sức chứa thật**. N là núm dễ vặn nhất để tìm điểm này.

**Ba câu phán mọi hệ thống:**
1. Đủ sức chứa không? (throughput tối đa so với cao điểm dự kiến)
2. Khách chờ chấp nhận được không? (p95/p99 so với ngưỡng)
3. Gãy ở đâu, vì sao? (cổ chai, từ đó biết sửa gì)

**Số đo 23/09:** người ×100 → throughput ×5,8, p50 ×137 ⇒ đã qua điểm gãy. Trần = 1000ms ÷ ~5ms giữ khoá ≈ 200 req/s, thêm thread không vượt được.

---

## Phần 1c — Thiết kế bài test: vì sao flash sale test như vậy

### Khuôn 6 câu, dùng cho mọi bài test
1. Hệ thống **sợ nhất** điều gì? → test cái gì
2. Tải **thật** trông thế nào? → endpoint, dữ liệu, kiểu tải
3. Muốn **biết** điều gì? → tăng dần / spike / giữ đều
4. Bao lâu, bao nhiêu người? → thông số
5. Nhìn số **nào**? → client (chậm không) + server (vì sao)
6. Phép đo có **hỏng** không? → 3 phép kiểm hợp lệ

### ① Flash sale sợ 2 thứ, test bằng 2 công cụ
- **Bán lố** (đúng/sai) → JUnit: `FlashSaleRaceConditionTest.java`, kiểm kết quả cuối chính xác.
- **Chậm/sập khi tranh nhau** (nhanh/chậm) → JMeter.

### ② Mỗi lựa chọn trong `.jmx` có lý do
| Lựa chọn | Vì sao | Chọn khác thì |
|---|---|---|
| Cùng `saleId=1` | Flash sale = 1 sản phẩm hot, tranh **cùng một dòng** | `saleId` ngẫu nhiên → mất tranh chấp → test cửa hàng thường |
| `userId` ngẫu nhiên | Nhiều khách khác nhau | Cùng user → lệch vì luật/cache theo user |
| Kho 500.000 | Không hết hàng giữa chừng | Kho nhỏ → toàn 409, đo tốc độ từ chối |
| Không nghỉ giữa 2 lần bấm | Lúc mở bán khách bấm liên tục = ca xấu nhất | Có nghỉ → thực tế hơn cho trang thường nhưng nhẹ hơn |

### ④ Thông số
- **Warmup**: bỏ giai đoạn JIT/pool chưa ấm.
- **200 threads**: vượt chắc trần ~200 req/s. Muốn thấy điểm gãy thì chạy nhiều mức 1→10→50→100→200.
- **Ramp 10s**: không lẫn cú sốc khởi động.
- **Duration 60s**: đủ trạng thái ổn định + đủ mẫu (100 mẫu thì p99 = 1 request; ~12.000 mẫu thì p99 dựa trên ~120 request).

### ⑤ Số nào nói lên gì
- **Client (JMeter) → CÓ chậm không:** Error % (cổng) · Throughput (sức chứa, ngừng tăng = chạm trần) · p50 (người bình thường) · p95/p99 (người xui nhất) · Max (đuôi bất thường).
- **Server → VÌ SAO chậm:** `pg_stat_activity` toàn `Lock` = tranh khoá · query chạy lâu = cần EXPLAIN/index · DB rảnh mà app chậm = pool / Tomcat thread / **GC**.

### Giới hạn của bài test hiện tại 
- JMeter + app + DB **chung một laptop** → số tuyệt đối không phải production, chỉ tin **so sánh trước/sau**.
- **Mô hình đóng** → không thấy lúc quá tải thật.
- **Chưa có spike** → chưa trả lời được "đúng 0h cùng bấm".
- **Kho lớn** → chưa đo khoảnh khắc hết hàng.

> **Tóm lại:** bài test này trả lời được cổ chai ở đâu và trần là bao nhiêu. Nó chưa trả lời được hệ thống có trụ nổi lúc quá tải hay spike, vì dùng mô hình đóng trên một máy.

---

## Phần 2 — Chuẩn bị

1. **Cài JMeter** (bản dùng ở đây: 5.6.3): tải zip từ jmeter.apache.org, giải nén, cần Java 8+. Dưới đây gọi thư mục giải nén là `<JMETER_HOME>`.
2. **App phải đang chạy** ở `localhost:8080` và DB đang lên.
   Kiểm tra: mở `http://localhost:8080/actuator/health` → ra `UP`.
3. **Dữ liệu phải cho phép mua**: sale `id=1` đang `ACTIVE`, còn hạn, còn hàng.
   ```powershell
   docker exec flashsale-api-db-1 psql -U flashsale -d flashsale -c "UPDATE flash_sales SET status='ACTIVE', available_stock=500000, start_at=now()-interval '1 hour', end_at=now()+interval '30 days' WHERE id=1;"
   ```
   *Vì sao:* sale hết hạn thì mọi lần bấm đều ra 409. Bạn sẽ đo được **tốc độ bị từ chối**, không phải tốc độ mua hàng.
4. **Tự bấm thử 1 lần bằng Swagger** (`http://localhost:8080/swagger-ui.html`, `POST /api/v1/flash-sales/1/buy`, body `{"userId": 1}`).
   *Vì sao:* tay bấm còn không chạy thì JMeter cũng không chạy. Đây là mốc so sánh.

---

## Phần 3 — Dựng bài test trong UI, từng bước

Mở UI: chạy `<JMETER_HOME>\bin\jmeter.bat` (Linux/macOS: `bin/jmeter`).
Màn hình trái là **cái cây**, bên phải là **ô cấu hình** của nút đang chọn. Mọi thứ đều thêm bằng **chuột phải → Add**.

### Bước 1 — Test Plan (gốc cây)
- Chọn `Test Plan`, đổi **Name** thành `Flash Sale - buy`.
- Để nguyên các ô khác.

### Bước 2 — Thread Group (**Ai** bấm)
Chuột phải `Test Plan` → **Add → Threads (Users) → Thread Group**.

| Ô | Điền | Vì sao |
|---|---|---|
| Name | `LOAD` | |
| Action to be taken after a Sampler error | `Continue` | Một lần lỗi không làm dừng người ảo đó |
| **Number of Threads (users)** | **`1`** *(lúc đầu)* | Bắt đầu với 1 người để kiểm bài test chạy đúng. Đúng rồi mới tăng |
| **Ramp-up period (seconds)** | `1` | Mất bao lâu để thả **hết** số người vào. 200 người + ramp 10s ≈ 20 người/giây |
| **Loop Count** | `1` *(lúc đầu)* | Mỗi người bấm mấy lần |

> 🔑 **Loop Count và Duration — chỗ đã làm hỏng phép đo ngày 23/09.**
> - **Loop Count = N**: mỗi người bấm N lần rồi **nghỉ luôn**.
> - **Infinite + Duration**: mỗi người bấm **liên tục cho tới hết giờ**.
>
> Muốn đo nhiều người **cùng lúc** thì phải dùng Duration. Dùng Loop mà mỗi người bấm xong trong 40ms thì người 1 đã nghỉ trước khi người 2 kịp vào, tức **khai 200 người nhưng thực tế chỉ có 2 người cùng lúc**.
> Lúc đầu dùng Loop = 1 để kiểm, lúc đo thật mới đổi sang Duration (Bước 7).

### Bước 3 — HTTP Header Manager (bấm **kèm gì**)
Chuột phải `LOAD` → **Add → Config Element → HTTP Header Manager**.
- Bấm **Add**, điền: Name = `Content-Type`, Value = `application/json`.

*Vì sao:* controller nhận body bằng `@RequestBody`. Thiếu header này thì Spring không biết body là JSON, trả về **415 Unsupported Media Type**.

### Bước 4 — HTTP Request (bấm **cái gì**)
Chuột phải `LOAD` → **Add → Sampler → HTTP Request**.

| Ô | Điền |
|---|---|
| Name | `POST buy` |
| Protocol | `http` |
| Server Name or IP | `localhost` |
| Port Number | `8080` |
| **Method** | `POST` |
| **Path** | `/api/v1/flash-sales/1/buy` |
| Tab **Body Data** | `{"userId": ${__Random(1,1000000)}}` |

*Vì sao `${__Random(...)}`:* đây là **hàm của JMeter**. Mỗi lần bấm, nó thay bằng một số ngẫu nhiên, nên mỗi lượt mua là **một khách khác nhau** như ngoài đời, không phải một người mua 12.000 lần.

> Đây chính là những gì bạn đã điền trong Swagger ở Phần 2. JMeter chỉ làm lại việc đó hàng nghìn lần.

### Bước 5 — Listener (**ghi chép**)
Chuột phải `LOAD` → **Add → Listener**, thêm 2 cái:
1. **View Results Tree**: xem **từng** lần bấm, cả request lẫn response body. Dùng để **gỡ lỗi**.
2. **Aggregate Report**: bảng thống kê p50/p90/p95/p99/throughput/error. Dùng để **đọc số**.

Cây lúc này:
```
Flash Sale - buy
└── LOAD                      (Thread Group)
    ├── HTTP Header Manager
    ├── POST buy              (HTTP Request)
    ├── View Results Tree
    └── Aggregate Report
```

**Lưu lại**: `Ctrl+S`, đặt tên `scripts/my-flashsale.jmx`. File `.jmx` chỉ là cái cây này ghi ra dạng XML.

### Bước 6 — Chạy thử với 1 người (smoke test)
- Bấm nút ▶ **Start** (tam giác xanh).
- Mở **View Results Tree**, chọn dòng `POST buy`:
  - Tab **Sampler result**: `Response code: 200`?
  - Tab **Request**: đúng URL, đúng body không?
  - Tab **Response data**: có `orderId` không?

**Lỗi thường gặp:**

| Thấy | Nghĩa là | Sửa |
|---|---|---|
| `Connection refused` | App chưa chạy | Bật app |
| **415** | Thiếu header JSON | Kiểm Bước 3 |
| **400** | Body sai hoặc thiếu `userId` | Kiểm tab Body Data |
| **409** + body *"not active"* | Sale hết hạn/không active | Chạy lại lệnh UPDATE ở Phần 2 |
| **409** + body *"Sold out"* | Hết hàng | Tăng `available_stock` |

> ⚠️ Cả hai loại 409 cùng mã. **Phải đọc body** mới biết là loại nào.

Trước khi làm tiếp, **đoán trước**: với 1 người thì một lần bấm mất khoảng bao nhiêu ms?

### Bước 7 — Chuyển sang đo thật
Chỉ sang bước này khi Bước 6 ra **200**.

1. **Tắt View Results Tree** (chuột phải → Disable). Nó giữ mọi response trong RAM, chạy 12.000 lần sẽ làm chậm chính JMeter và **làm lệch số đo**.
2. Sửa Thread Group:
   - Number of Threads: `10` *(tăng dần: 10 → 50 → 200, mỗi mức chạy một lần)*
   - Ramp-up: `5`
   - Loop Count: tick **Infinite**
   - Tick **Specify Thread lifetime** → **Duration (seconds)**: `30`
3. Chạy ▶, chờ hết 30 giây, đọc **Aggregate Report** theo thứ tự: **Error %** → **Median** → **99% Line** → **Throughput**.

**Đoán trước khi chạy mỗi mức:** tăng người từ 10 lên 200 thì **p50** tăng hay giữ nguyên? **Throughput** tăng tuyến tính hay chạm trần?
*(Đáp án đo được ngày 23/09 nằm trong `load-testing.md` §3 và `PROBLEMS.md` entry 9. Đoán xong rồi mới mở ra xem.)*

### Bước 8 — Warmup (hâm máy)
Lần đo đầu tiên sau khi bật app thường **chậm giả tạo**, vì JVM chưa kịp biên dịch code nóng (JIT) và pool connection chưa mở đủ.
Cách chữa: thêm một Thread Group thứ hai **đứng trước** `LOAD`, tên `WARMUP`, 5 người × 20 lần, và **bỏ qua số của nó**.
Trong Test Plan, tick **Run Thread Groups consecutively** để WARMUP chạy xong rồi LOAD mới chạy.

---

## Phần 4 — Vì sao đo thật lại chạy bằng dòng lệnh

UI vẽ bảng và đồ thị theo thời gian thực nên **tốn CPU/RAM của chính máy đang đo**. Máy JMeter bận thì nó bấm chậm đi, và số đo phản ánh JMeter chứ không phải app.

**Quy trình chuẩn: dựng và sửa bằng UI, lưu `.jmx`, đo bằng CLI.**

```powershell
jmeter -n -t scripts/my-flashsale.jmx -l target/run.jtl -e -o target/report-run
```
- `-n`: không mở UI
- `-t`: file kịch bản
- `-l`: file ghi thô từng lần bấm (`.jtl`)
- `-e -o`: sinh báo cáo HTML vào thư mục đó

### Tham số hoá: không phải mở UI mỗi lần đổi số người
Trong Thread Group, thay số cứng `200` bằng `${__P(threads,200)}` (nghĩa là *"lấy tham số `threads` từ dòng lệnh, không có thì dùng 200"*). Khi chạy:
```powershell
jmeter -n -t scripts/my-flashsale.jmx -Jthreads=50 -Jramp=10 -Jduration=60 -l target/c50.jtl -e -o target/report-c50
```
`-Jthreads=50` truyền vào `${__P(threads,...)}`. Đây là lý do file `flashsale-load.jmx` có sẵn chứa đầy `${__P(...)}`.

---

## Phần 4b — Hai mô hình tạo tải

**Hiểu nhầm hay gặp:** *"mỗi request 0,2s thì 1 giây chỉ có tối đa 10 user"*. Sai: các thread chạy **song song**, không xếp hàng nhau. 10 thread × (1 / 0,2s) = **50 req/s**, và lúc nào cũng có **10 người đang chờ**.

**Định luật Little:** `số người đồng thời = throughput × thời gian chờ`.
Số thật 22/09: 196 req/s × 0,93s ≈ 182 ≈ 200 thread.

| | **A: Mô hình đóng** (Thread Group) | **B: Mô hình mở** (Open Model Thread Group) |
|---|---|---|
| Cố định cái gì | **Số người** N, bấm xong mới bấm tiếp | **Tốc độ đến** (req/s), không đợi trả lời |
| Hệ thống chậm đi thì | Tải **tự giảm**, không bao giờ quá tải thật | Hàng đợi **dài ra mãi**, latency tăng tới timeout |
| Trả lời câu hỏi | N người cùng lúc thì chờ bao lâu, cổ chai ở đâu | Chịu được bao nhiêu req/s trước khi sập |

**Điểm mù của A:** p99 = 1,2s đo được ngày 23/09 là **mức tốt nhất**. Nếu lượng khách thật đổ vào 300 req/s, lớn hơn sức chứa 196 req/s, thì latency không dừng ở 1,2s.

**Spike test** (ramp = 0, cả N người vào cùng lúc): trả lời *"cú sốc đúng giờ mở bán có sập không"*. Phải warmup trước, nếu không số đo lẫn lỗi "chưa ấm máy". Không cho thấy điểm gãy.

→ **Không có kiểu đúng hay sai, chỉ có kiểu hợp với câu hỏi.**

---

## Phần 5 — Tự kiểm: đã hiểu hay mới làm theo

Trả lời **không nhìn file**:
1. Bốn vai trong một bài test là gì, và mỗi vai là nút nào trong JMeter?
2. Vì sao đo tranh chấp thì phải dùng Duration, không dùng Loop Count?
3. Vì sao chạy thử với 1 người trước?
4. Vì sao đo thật phải tắt View Results Tree và chạy bằng CLI?
5. Mở `scripts/flashsale-load.jmx` trong UI. Nó khác bài bạn vừa dựng ở chỗ nào?

Trả lời được cả 5 thì mới đọc sang `load-testing.md` (cách đọc báo cáo + chẩn đoán cổ chai).

---

## Phần 6 — JMeter nói "chậm", tìm "chậm ở đâu"

### Concept
Request đi: `JMeter → Tomcat (thread) → code → HikariCP (mượn connection) → PostgreSQL (query / chờ khoá)`.
Ở mỗi chặng request chỉ có thể đang **LÀM** (CPU cao) hoặc **CHỜ** (CPU thấp, hàng đợi dài).
**Chẩn đoán = đi từng chặng, hỏi "đang làm hay đang chờ, chờ cái gì?"**

| Chặng | Hỏi | Nhìn bằng |
|---|---|---|
| Cả máy | Máy có đuối không | Task Manager → Performance → CPU |
| HikariCP | Có xếp hàng mượn connection không | `/actuator/metrics/hikaricp.connections.pending` (và `.active`) |
| PostgreSQL | Đang làm hay chờ, chờ gì | `pg_stat_activity` |
| JVM | GC có dừng app không | GC log |

### Cây loại trừ, nhìn TRONG LÚC JMeter đang chạy
```
1. CPU ~100%?        CÓ → máy đuối, số đo phản ánh laptop, dừng
                     KHÔNG → đang CHỜ gì đó ↓
2. Hikari pending>0? CÓ → xếp hàng mượn connection; vì sao connection bị giữ lâu? ↓
                     KHÔNG → pool không phải vấn đề ↓
3. pg_stat_activity: wait_event_type = Lock        → tranh chấp khoá
                     trống + query chạy lâu        → query chậm → EXPLAIN/index
                     trống + query nhanh           → DB ổn, chậm ở app → GC, code
```

### Setup
- **Actuator metrics** (chỉ `application-dev.yml`; Spring mặc định giấu vì metrics lộ thông tin nội bộ):
  ```yaml
  management:
    endpoints:
      web:
        exposure:
          include: health,metrics
  ```
- **pg_stat_activity** (mỗi dòng = 1 connection, ảnh chụp tức thời, chạy 2-3 lần khi đang có tải):
  ```powershell
  docker exec flashsale-api-db-1 psql -U flashsale -d flashsale -c "SELECT state, wait_event_type, wait_event, now()-query_start AS runtime, left(query,60) FROM pg_stat_activity WHERE datname='flashsale' AND query NOT ILIKE '%pg_stat_activity%';"
  ```
  `state`: active = có việc / idle = rảnh trong pool · `wait_event_type`: **trống = đang LÀM**, Lock = chờ khoá, IO = chờ đĩa, Client = chờ app.

### Lần đo 23/09 theo cây này
p50 959ms, throughput đứng 196/s → (CPU: chưa ghi) → (Hikari: chưa đo, gần chắc pending cao vì 200 người/10 connection) → `pg_stat_activity`: 5/5 dòng `Lock` trên `findByIdForUpdate`.
**Câu chuyện:** giành 10 connection (chờ lần 1) → mượn được thì xếp hàng khoá dòng id=1 (chờ lần 2), ~5ms/người → trần ~200 req/s; thêm connection/thread không giúp.

### Bảng điền lần đo tới (200 người)
| Nhìn | Số | Kết luận |
|---|---|---|
| CPU | ___ % | |
| Hikari active / pending | ___ / ___ | |
| pg_stat_activity | ___ dòng Lock | |
| Câu chuyện | *"Chậm vì ___, bằng chứng là ___"* | |
