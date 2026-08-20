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
