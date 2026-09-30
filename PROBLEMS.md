# PROBLEMS

Nhật ký các bug/vấn đề thật đã gặp trong project, theo format: **Hiện tượng → Root cause → Fix → Trade-off**. Mọi con số đều do test trong repo đo ra, chạy lại được.

---

## 1. Race condition — oversell 94/100 khi flash sale chỉ có 10 suất

**Hiện tượng.** Test bắn 100 request mua đồng thời (`ExecutorService` 100 thread + `CountDownLatch` mở cổng cùng lúc) vào flash sale có `available_stock = 10`: **94 order được tạo thành công** (lần chạy khác: 95 — race đúng nghĩa, mỗi lần mỗi khác). Kỳ quái hơn: stock trong DB còn **4**, tức vừa bán lố vừa trừ thiếu.

**Root cause.** Luồng mua là check-then-set không nguyên tử: `đọc stock → if (stock > 0) → set stock - 1 → save`. Hàng chục transaction cùng đọc `stock = 10` trước khi bất kỳ ai kịp ghi, nên ai cũng thấy "còn hàng". Số stock còn 4 là **lost update**: các lệnh ghi `10 - 1 = 9` đè lên nhau thay vì cộng dồn. Transaction (`@Transactional`) KHÔNG tự cứu được — isolation mặc định READ_COMMITTED không chặn hai transaction cùng đọc một giá trị rồi cùng ghi.

**Fix.** Pessimistic lock: `SELECT ... FOR UPDATE` (`@Lock(PESSIMISTIC_WRITE)` trên `findByIdForUpdate`). Transaction đầu tiên giữ row, 99 transaction sau xếp hàng, mỗi transaction thấy stock MỚI NHẤT sau khi người trước commit. Kết quả đo: **đúng 10/100 thành công, stock về 0**. `FlashSaleRaceConditionTest` giữ cả hai bản — bản không lock (`buyWithoutLock`) để tái hiện bug, bản có lock có assertion `success == 10` chặn regression trên CI.

**Trade-off.** Lock serialize toàn bộ request trên cùng một row — flash sale hot là điểm nghẽn đúng chỗ nóng nhất. Chấp nhận được ở quy mô 1 instance + 1 DB; bước sau là Redis distributed lock để chặn từ trước khi chạm DB, hoặc atomic UPDATE (`UPDATE ... SET stock = stock - 1 WHERE stock >= 1`) đổi độ linh hoạt lấy throughput.

---

## 2. N+1 query — 23 query cho một trang danh sách 25 sản phẩm

**Hiện tượng.** Bật `show-sql`, gọi API danh sách sản phẩm: console tràn query. Đo chính xác bằng Hibernate Statistics: `findAll()` 25 sản phẩm rồi chạm `product.getCategory().getName()` → **23 query** = 1 (danh sách) + 22 (mỗi category khác nhau 1 query lazy-load).

**Root cause.** `@ManyToOne(fetch = LAZY)` trả về proxy — chạm thuộc tính nào ngoài id là Hibernate bắn thêm 1 query cho entity đó. Vòng lặp render danh sách chạm category của từng product → 1 + N query. Không thấy ở dev vì dữ liệu ít; N phình theo dữ liệu thật.

**Fix.** Nói cho DB biết trước mình cần gì: `JOIN FETCH` trong JPQL (`findAllWithCategory`) hoặc `@EntityGraph(attributePaths = "category")` — cả hai về **1 query duy nhất**. `ProductNPlusOneTest` đo bằng `Statistics.getPrepareStatementCount()` và assert đúng công thức `1 + số category distinct` cho bản lazy, `== 1` cho bản fetch — không đếm log bằng mắt.

**Trade-off.** Không sửa bằng cách chuyển EAGER — EAGER là quyết định toàn cục, mọi query dính JOIN kể cả nơi không cần. Fetch là quyết định **theo use-case**: danh sách cần category thì fetch, chỗ khác cứ lazy. Cẩn trọng khi JOIN FETCH collection (`@OneToMany`) kèm phân trang — Hibernate sẽ phân trang trong memory.

---

## 3. Transaction pitfalls — rollback-only và self-invocation

**Hiện tượng.** `POST /orders` khi hết stock: thiết kế là lưu order với status FAILED và trả response bình thường (đã `try/catch InsufficientStockException` hẳn hoi) — nhưng API nổ **500 `UnexpectedRollbackException`** lúc commit. Catch rồi mà vẫn rollback.

**Root cause.** `InventoryService.deduct` có `@Transactional(REQUIRED)` → **tham gia cùng transaction** với `placeOrder`. Khi `InsufficientStockException` (RuntimeException) bay xuyên qua proxy của `deduct`, interceptor của Spring đánh dấu transaction chung là **rollback-only NGAY TẠI ĐÓ** — trước khi caller kịp catch. `placeOrder` catch được exception, làm tiếp, nhưng đến lúc commit thì transaction đã bị kết án từ trước → `UnexpectedRollbackException`. Bài học lõi: **catch exception không gỡ được dấu rollback-only** — dấu được đóng ở tầng proxy, không phải tầng code của mình.

**Fix.** `@Transactional(REQUIRED, noRollbackFor = InsufficientStockException.class)` trên `deduct` — hết stock là nghiệp vụ dự kiến, không phải lỗi hệ thống, không được phép giết transaction. Order FAILED giờ commit được. `OrderTransactionRollbackTest` chứng minh: đặt 5 sản phẩm khi stock còn 1 → response FAILED, order nằm trong DB, stock giữ nguyên.

**Pitfall cùng gốc — self-invocation.** `@Transactional`/`@Retryable` hoạt động bằng proxy bọc quanh bean; gọi method từ **chính class đó** (`this.method()`) là đi thẳng, không qua proxy → annotation im lặng không chạy, không báo lỗi gì. Đây là lý do retry cho optimistic lock được tách ra [ProductStockFacade](src/main/java/com/trongphan/flashsale_api/facade/ProductStockFacade.java): facade gọi `productService.decreaseStock` **từ bean khác** nên đi qua proxy, `@Transactional` + retry theo `@Version` kích hoạt thật (kiểm chứng trong `ProductOptimisticLockTest`).

**Case thứ hai cùng bệnh (audit 19/08).** `ProductService.update` gọi `create` trong cùng class — `@Transactional` của `create` không kích hoạt qua đường gọi đó. Fix: `update` tự quản transaction của mình (`@Transactional` + thao tác repository trực tiếp), không mượn method cùng class. Bài học audit: self-invocation không tự lộ — phải chủ động rà mọi cặp method `@Transactional` gọi nhau nội bộ.

**Trade-off.** `noRollbackFor` là quyết định per-exception: phải phân loại rõ exception nào là nghiệp vụ dự kiến (commit tiếp) vs lỗi thật (rollback). Phân loại sai chiều là lưu dữ liệu rác vào DB. Phương án thay thế REQUIRES_NEW bị loại: deduct commit độc lập, nếu phần sau của placeOrder fail thì stock đã trừ mà order rollback — mất nhất quán.

---

## 4. Schema versioning — từ ddl-auto sang Flyway

**Hiện tượng.** Giai đoạn đầu để Hibernate tự sinh schema (`ddl-auto`). Hệ quả: schema mỗi máy một kiểu tuỳ lịch sử chạy, không có cách nào biết production đang ở "phiên bản schema" nào, và một lần đổi entity là Hibernate lặng lẽ đổi schema theo — không review, không rollback được.

**Root cause.** `ddl-auto` sinh schema từ trạng thái entity HIỆN TẠI, không có khái niệm lịch sử. Hai máy chạy 2 version code khác nhau → 2 schema khác nhau, drift không phát hiện được.

**Fix.** Flyway: schema là chuỗi migration bất biến `V1__create_category_product` → `V2__create_orders` → `V3__create_flash_sale` → `V4__seed_data`, có checksum, chạy theo thứ tự, ghi sổ vào bảng `flyway_schema_history`. Hibernate chuyển về `ddl-auto: validate` — chỉ đối chiếu entity với schema, phát hiện lệch là fail fast lúc khởi động thay vì lặng lẽ sửa. Test chạy PostgreSQL thật qua Testcontainers nên toàn bộ chuỗi migration được verify trên CI mỗi lần push.

**Trade-off.** Mọi thay đổi schema phải viết migration mới (kể cả sửa 1 cột) và migration đã push là bất biến — sửa checksum cũ là Flyway từ chối chạy. Chậm hơn `ddl-auto` lúc prototyping, đổi lại schema thành code: review được trong PR, tái lập được y hệt trên máy mới, CI, và production.

---

## 5. Phân trang không ổn định — ORDER BY thiếu tie-break (audit 19/08)

**Hiện tượng.** `ProductRepository.search()` và các finder nhận `Pageable` để client tự quyết sort. Sort theo cột **không unique** (vd `price` — nhiều sản phẩm cùng giá) thì Postgres không đảm bảo thứ tự giữa các dòng bằng nhau → hai lần query cùng trang có thể trả thứ tự khác nhau → **dòng bị lặp hoặc biến mất khi lật trang**. Bug không hiện ở dev (data ít, plan ổn định), chỉ lộ trên data thật.

**Root cause.** SQL không có ORDER BY toàn phần thì thứ tự trong nhóm giá trị bằng nhau là undefined behavior — phụ thuộc plan, parallel worker, vacuum. Phân trang = cắt lát một thứ tự; thứ tự không ổn định thì lát cắt không khớp nhau.

**Fix.** Service luôn nối `id` (unique) vào cuối sort: sort trống → default `Sort.by("id")`, có sort → `sort.and(Sort.by("id"))`. Test chứng minh phải sort theo **cột không unique** (nhiều row cùng `price`) rồi assert hai trang không giao nhau — bản test đầu sort theo `id` là vô nghĩa vì id vốn unique, có fix hay không cũng xanh.

**Trade-off.** Ép thêm một khoá sort phụ — chi phí gần 0 (id đã có index PK), đổi lấy thứ tự ổn định tuyệt đối. Đây là loại lỗi audit tìm ra chứ không phải bug report tìm ra: chưa ai kêu, nhưng chắc chắn sẽ nổ khi có người lật trang trên data trùng giá trị.

---

## 6. StaleObjectStateException trong test — tái sử dụng entity detached (20/08)

**Hiện tượng.** Test seed 4 sản phẩm bằng **một object duy nhất** trong vòng lặp (`saveAndFlush` 4 lần, đổi name mỗi lần) → lần lặp thứ 3 nổ `Row was updated or deleted by another transaction`. "Another transaction" thực ra là chính lần save trước đó.

**Root cause.** Lần 1: object chưa có id → `persist`, được gán `id, version=0`, commit xong thành detached. Lần 2: object có id → `save()` đi nhánh **`merge`** → UPDATE, DB version lên 1 — nhưng `merge` trả về **một instance managed khác**, object gốc trong tay vẫn giữ `version=0`. Lần 3: `UPDATE ... WHERE version=0` trúng 0 row → Hibernate kết luận xung đột optimistic lock. Đúng cơ chế `@Version` của chính project, tự cắn mình trong test.

**Fix.** (a) Ý đồ dữ liệu: tạo **object mới mỗi vòng lặp** — muốn 4 row thì phải 4 entity. (b) Idiom nhớ đời: cần dùng tiếp entity sau save thì luôn hứng giá trị trả về `entity = repository.save(entity)`.

**Bài học kèm — Testcontainers không cách ly giữa các test.** Container là `@Bean` trong Spring context, context được cache cho cả lần chạy → mọi test class dùng chung một DB. Data test này bơm vào sẽ nằm đó khi test khác chạy. Quy ước chốt: test đọc/ghi thường → `@Transactional` (rollback tự động); test concurrency/locking → cần commit thật, tự dọn bằng `@AfterEach`.

---

## Sổ audit tuần 6 (kết luận có bằng chứng)

| # | Mục | Kết luận |
|---|---|---|
| ① | Self-invocation | **2 case tìm thấy, đã fix** — retry facade (từ trước) + `update` gọi `create` cùng class (19/08). Đã rà callers của mọi method `@Transactional` |
| ② | HHH000104 pagination + fetch | **Không có case** — bằng chứng: các query phân trang không fetch collection; 2 query fetch là ManyToOne `category`, không phân trang |
| ③ | ORDER BY tie-break | **Có bug thật, đã fix** — entry 5 |
| ⑥ | CI chặn khi test fail | **PASS** — `mvnw -B verify` (không skip test) + job image `needs: build` + chỉ chạy trên main → test đỏ là không có image |
| ④⑤ | Health chạm DB · jarmode | *(đang làm 20/08 — điền kết quả vào đây)* |

---

## 7. Cache-aside với Redis — số đo, và hai cái bẫy (10/09)

**Số đo.** `GET /api/v1/products/{id}`, n=199 mỗi nhóm, warm-up 50 call mỗi đường, **connection keep-alive** (một process curl, 200 URL):

| | p50 | p95 | p99 | max |
|---|---|---|---|---|
| MISS — xuống Postgres | 3,85 ms | 5,35 ms | 6,39 ms | 7,07 ms |
| **HIT — từ Redis** | **1,42 ms** | **2,15 ms** | 2,81 ms | 3,73 ms |
| | 2,7× | 2,5× | | |

*MISS được tạo bằng `redis-cli -r 100000 -i 0 FLUSHDB` chạy ở process nền, `DBSIZE=0` sau khi đo xác nhận. Vẫn có thể lọt vài call hit trong khe giữa PUT và FLUSHDB kế tiếp — p50 cách nhau 2,7× nên không ảnh hưởng kết luận.*

**Bẫy 1 — đo sai dụng cụ trước khi đo hệ thống.** Lần đo đầu ra `HIT p95 = 23,4 ms` **tệ hơn** `MISS p95 = 20,0 ms`, và 20/200 call HIT vượt 20 ms. Vô lý: đường cache không thể chậm hơn đường DB ở đuôi.

*Root cause:* mỗi phép đo là **một process `curl` mới + một TCP connect mới**, qua Docker Desktop trên Windows. Chi phí đó rơi vào đuôi phân bố và át hoàn toàn thời gian thật của ứng dụng — phân bố hai đỉnh, p50 sạch nhưng p95 là nhiễu.

*Bằng chứng:* đo lại đúng cùng endpoint, cùng máy, chỉ đổi sang **tái dùng connection** → `p95: 23,4 ms → 2,15 ms`, số call vượt 20 ms: **20/200 → 0/199**.

*Bài học:* **chi phí dụng cụ đo ≈ 2,8 ms** (HIT per-process p50 4,2 − HIT keep-alive p50 1,42). Khi chi phí đó cùng cỡ với thứ đang đo thì mọi con số đuôi là rác. Trước khi tin p95, phải đo p95 của chính cái thước.

**Bẫy 2 — `time-to-live` bị Spring bỏ qua, cache chạy TTL vô hạn.** Cấu hình đặt sai nhánh:

```yaml
# SAI — cache nằm dưới spring.data
spring:
  data:
    cache:
      type: redis
      redis:
        time-to-live: 600000

# ĐÚNG — cache ngang hàng data
spring:
  cache:
    type: redis
    redis:
      time-to-live: 600000
      cache-null-values: false
  data:
    redis:
      timeout: 200ms
      connect-timeout: 200ms
```

*Cách phát hiện:* `redis-cli TTL products_details::1` → **`-1`** (không hết hạn) thay vì `~600`. Property sai nhánh thì Spring Boot **không báo lỗi**, chỉ im lặng dùng default.

*Vì sao không phải lỗi chính tả:* TTL là **chặn trên duy nhất** cho hai kịch bản stale — (a) reader nạp giá cũ vào cache sau khi writer đã evict; (b) `@CacheEvict` thất bại vì Redis chết, DB đã commit giá mới mà cache còn giá cũ. Không có TTL thì giá trị sai nằm trong Redis **vĩnh viễn**.

**Degrade — `timeout` và `CacheErrorHandler` là hai việc khác nhau.** `timeout` biến *treo* thành *exception*; `CacheErrorHandler` biến *exception* thành *degrade*. Thiếu timeout thì request đứng ở `GET` và handler không bao giờ chạy → test `docker pause` fail dù đã có handler.

`@Cacheable` mặc định dùng `SimpleCacheErrorHandler` — **rethrow**, nên Redis chết là endpoint trả 500. Phải implement `CachingConfigurer.errorHandler()`; khai một bean `CacheErrorHandler` trơ trọi thì **Spring bỏ qua**.

Quyết định thiết kế ở `handleCacheEvictError`: **vẫn nuốt lỗi, nhưng log mức ERROR**. Lý do — lúc evict fail thì transaction DB **đã commit**; ném exception ra chỉ khiến caller tưởng update thất bại trong khi nó đã thành công. Đổi một lỗi dữ liệu **có chặn trên là TTL** thành một lỗi sai sự thật là lỗ.

---

## 8. Kafka không khởi động được — `listeners` và `advertised.listeners` là hai thứ khác nhau (16/09)

**Triệu chứng.** `docker compose up -d kafka` → container chết ngay, log:

```
java.lang.IllegalArgumentException: requirement failed:
advertised.listeners cannot use the nonroutable meta-address 0.0.0.0.
Use a routable IP address.
  at kafka.server.KafkaConfig.validateValues(KafkaConfig.scala:1022)
  at kafka.tools.StorageTool$.execute(StorageTool.scala:79)
```

Chết ở bước **format storage**, tức trước cả khi broker lên — Kafka validate config rồi mới chạy.

**Khó hiểu ở chỗ:** `KAFKA_ADVERTISED_LISTENERS` của tôi **không hề có** `0.0.0.0`:

```yaml
KAFKA_LISTENERS:            PLAINTEXT://0.0.0.0:9092,CONTROLLER://0.0.0.0:9093
KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://localhost:9092    # ← không có 0.0.0.0
```

### Khái niệm — hai địa chỉ, hai nhiệm vụ ngược hướng nhau

| | `listeners` | `advertised.listeners` |
|---|---|---|
| Nghĩa | broker **mở tai** ở đâu (bind) | địa chỉ broker **bảo client gọi lại** |
| Hướng | vào trong | ra ngoài |
| `0.0.0.0` hợp lệ? | ✅ "nghe trên mọi card mạng" | ❌ **vô nghĩa** — không ai quay số vào "mọi nơi" |

*Ví von:* `listeners` = những đường dây điện thoại cắm vào nhà. `advertised.listeners` = số in trên danh thiếp. Cắm bao nhiêu dây cũng được, nhưng in "0.0.0.0" lên danh thiếp thì không ai gọi được.

**Vì sao cần advertised — client Kafka nối HAI bước:**

```
Bước 1: client ──► bootstrap-servers (địa chỉ mình cấu hình)
               ◄── metadata: "partition này nằm ở broker X, địa chỉ X là <advertised>"
Bước 2: client ──► ĐỊA CHỈ VỪA NHẬN  ← produce/consume thật xảy ra ở đây
```

Bước 1 chỉ để **hỏi đường**. Bước 2 mới làm việc. Kafka có nhiều broker, dữ liệu chia theo partition, nên client phải nối **thẳng** tới broker giữ partition mình cần → broker buộc phải tự khai địa chỉ.

### Root cause

1. `advertised.listeners` **tự điền từ `listeners`** cho listener nào không khai riêng.
2. Từ **Kafka 3.9** (KRaft quorum động, KIP-853), listener **CONTROLLER cũng bị đem đi quảng cáo** — bản ≤3.8 thì không. *Đây là lý do tutorial cũ copy vào 3.9 là gãy.*
3. CONTROLLER không có trong dòng advertised → lấy fallback từ `listeners` → `0.0.0.0:9093` → validate chặn.

Và **không chữa được bằng cách thêm CONTROLLER vào `advertised.listeners`** — Kafka cấm. Chỗ duy nhất sửa được là dòng `listeners`.

### Cách sửa — một từ

```yaml
KAFKA_LISTENERS: PLAINTEXT://0.0.0.0:9092,CONTROLLER://localhost:9093
                                          #          ↑ 0.0.0.0 → localhost
```

Được vì đang chạy **combined mode 1 node**: controller chỉ nói chuyện với chính nó qua loopback, khớp luôn `KAFKA_CONTROLLER_QUORUM_VOTERS: 1@localhost:9093`. Sau khi sửa → `Kafka Server started`.

### 🔴 Bẫy KẾ TIẾP — chưa dính, nhưng sẽ dính khi app vào compose

`advertised` hiện là `localhost:9092`, **chỉ đúng cho client chạy trên host** (app chạy từ IDE qua port mapping) — giống hệt cách postgres `localhost:5434` và redis `localhost:6379` đang dùng.

Khi app chạy **trong** compose và bootstrap bằng `kafka:9092`:
- bước 1 **thành công** — nối được
- bước 2 broker bảo *"gọi localhost:9092"* → app quay số vào **chính container của nó** → treo

> **Triệu chứng: bootstrap được nhưng produce/consume timeout.** Trông như Kafka chết, thực ra Kafka sống và đang chỉ sai đường.

Chữa bằng **hai listener riêng** (cần khi đưa Kafka lên prod):

```yaml
KAFKA_LISTENERS: PLAINTEXT://0.0.0.0:19092,PLAINTEXT_HOST://0.0.0.0:9092,CONTROLLER://localhost:9093
KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://kafka:19092,PLAINTEXT_HOST://localhost:9092
KAFKA_LISTENER_SECURITY_PROTOCOL_MAP: CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT,PLAINTEXT_HOST:PLAINTEXT
```

App trong compose bootstrap `kafka:19092`, app từ IDE bootstrap `localhost:9092` — mỗi client nhận về địa chỉ đúng với "thế giới" của nó.

**Bài học chung:** khai advertised theo **thế giới của client**, không theo thế giới của broker. Cùng một tầng với câu *"vì sao app trong container gọi `localhost:5432` không ra Postgres"*.

---

## 9. Load test flash-sale: cổ chai là KHOÁ, không phải index (23/09/2026)

### Tham số

| Tham số | Lần A *(không hợp lệ)* | Lần B *(hợp lệ)* |
|---|---|---|
| threads khai | 200 | 200 |
| ramp (s) | 30 | 10 |
| cách dừng | `loops=5` | `duration=60` |
| **MAX allThreads đo được** | **2** ❌ | **202** ✅ |
| Error % | 0% | 0% |
| #samples | 1.000 | 11.935 |
| HikariCP pool | 10 (mặc định) | 10 (mặc định) |

### Kết quả

| | Lần A | Lần B |
|---|---|---|
| p50 | 7 ms | **959 ms** |
| p95 | 13 ms | **1.126 ms** |
| p99 | 16 ms | **1.184 ms** |
| throughput | 33,5/s | **196/s** |
| min | 5 ms | 18 ms |

### Ba lần đo hỏng trước khi có một lần đúng

1. **Err 100%** — `flash_sales.status = ENDED`, `end_at` đã qua từ 13/08. Code ném
   `IllegalStateException("Flash sale is not active")` → handler map thành **409**, *trùng mã
   với "Sold out"*. Nhìn con số 409 không phân biệt được hai nguyên nhân.
2. **Concurrency = 2 dù khai 200** — `loops=5` khiến mỗi thread làm 5 request (~40ms) rồi
   chết, trong khi ramp kéo 30s ⇒ thread trước chết từ lâu thread sau mới vào, **không bao
   giờ chồng nhau**. Báo cáo vẫn xanh 100% PASS, p99 = 16ms. **Số đẹp, phép đo vô nghĩa.**
3. Sửa sang `scheduler + duration=60` → thread sống suốt 60s → concurrency thật 200.

> 🔑 **Luật rút ra: trước khi tin p99, kiểm ba thứ —** Error% = 0 · `allThreads` đúng bằng số
> mình khai · dữ liệu cho phép chạy đường thành công. Cùng họ với bài học đã ghi ở
> `scripts/bench-cache.sh`: *đo p95 của chính cái thước trước khi tin p95 của hệ thống.*

### Chẩn đoán

`pg_stat_activity` trong lúc chạy — cả 5 dòng active đều là **cùng một query**
(`findByIdForUpdate` = `SELECT ... FOR UPDATE` trên `flash_sales`):

```
wait_event_type | wait_event    | số dòng
Lock            | transactionid | 1     <- người kế tiếp, chờ transaction đang giữ commit
Lock            | tuple         | 4     <- chờ SUẤT xếp hàng (Postgres ép nhận dòng theo thứ tự)
```

**Cổ chai = tranh chấp khoá trên MỘT dòng, không phải thiếu index.**
200 người cùng mua một đợt sale ⇒ tất cả `FOR UPDATE` đúng `flash_sales.id = 1` ⇒ đoạn đó
bị **tuần tự hoá**, mỗi lúc chỉ một transaction vào được.

**Bằng chứng số học:** độ trễ tăng **137×** (7ms → 959ms) mà throughput chỉ tăng **5,8×**
(33,5 → 196/s) — chữ ký của hệ thống **đã bão hoà**.
Kiểm bằng định luật Little: `196/s × 0,93s ≈ 182 ≈ 200` ⇒ gần như mọi user lúc nào cũng đang chờ.
Trần tính được: `1/196 ≈ 5,1ms` là thời gian mỗi transaction giữ khoá. **Thêm thread không
bao giờ vượt trần này** — chỉ có thể rút ngắn đoạn giữ khoá, hoặc bỏ tuần tự (chia stock
thành nhiều dòng, hoặc trừ kho ở Redis rồi chốt sổ sau).

### Hệ quả cho kế hoạch

`EXPLAIN` trên query này sẽ ra **Index Scan theo khoá chính, rất nhanh** — *bản thân query
không chậm, cái chậm là chờ*. ⇒ Buổi `EXPLAIN` phải nhắm vào query **thật sự quét dữ liệu**
(danh sách sản phẩm, lịch sử đơn), không phải đường flash-sale buy.
**Phép đo đã loại trừ một giả thuyết sai trước khi tốn một buổi vào nó.**
