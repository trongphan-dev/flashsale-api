# Đọc execution plan — quy trình

> Viết 27/09/2026. Mọi ví dụ lấy từ plan thật của `orders` (514.345 dòng).

---

## 0. "Index có hoạt động không" là BA câu hỏi khác nhau

Đây là chỗ hay lẫn. Ba câu, ba nơi trả lời, ba kết luận khác nhau:

| Câu hỏi | Hỏi ở đâu | Trả lời bằng |
|---|---|---|
| **A. Query NÀY có dùng index không?** | `EXPLAIN` của query đó | **tên index** xuất hiện ở dòng node |
| **B. Index này có AI dùng không?** *(toàn hệ thống)* | `pg_stat_user_indexes` | `idx_scan > 0` |
| **C. Dùng rồi nhưng có HIỆU QUẢ không?** | `EXPLAIN` | **`Index Cond` vs `Filter`** + `Buffers` |

**Câu C là câu hay bị bỏ sót** — một query có thể *dùng* index mà index **không giúp gì cho điều kiện lọc**.

---

## 1. Quy trình 6 bước

### Bước 0 · Đọc từ TRONG RA NGOÀI

Dòng **thụt sâu nhất chạy TRƯỚC**. Dòng trên cùng là kết quả cuối.

```
Limit                          ← chạy CUỐI
  -> Sort                      ← chạy thứ 2
       -> Seq Scan on orders   ← chạy ĐẦU TIÊN
```

### Bước 1 · Tìm **node lấy dữ liệu** — dòng scan sâu nhất

Đây là dòng quyết định. Chỉ có 5 loại:

| Node | Có dùng index? | Nghĩa |
|---|---|---|
| `Seq Scan` / `Parallel Seq Scan` | ❌ **KHÔNG** | Quét cả bảng |
| `Index Scan using <tên>` | ✅ | Tra index → về heap lấy dòng, **giữ được thứ tự của index** |
| `Index Only Scan using <tên>` | ✅ **tốt nhất** | Không về heap lần nào |
| `Bitmap Index Scan on <tên>` | ✅ | Gom con trỏ vào bitmap trước |
| `Bitmap Heap Scan` | *(đi kèm cái trên)* | Đọc heap theo thứ tự trang — **MẤT thứ tự index** |

> **Thấy tên index = trả lời xong câu A.** Không thấy tên nào = không index nào được dùng.

### Bước 2 · 🔑 `Index Cond` hay `Filter` — câu C nằm ở đây

| Dòng trong plan | Nghĩa | Tốt/xấu |
|---|---|---|
| **`Index Cond:`** | Index **tự thu hẹp** — chỉ dòng khớp mới bị chạm | ✅ index đang làm việc lọc |
| **`Filter:`** | Dòng **đã đọc lên rồi mới vứt** | ⚠️ index **không** giúp ở điều kiện này |
| **`Recheck Cond:`** | Của bitmap — kiểm lại sau khi đọc trang | bình thường |
| **`Rows Removed by Filter:`** | Bao nhiêu dòng đọc rồi vứt | càng lớn càng phí |

### Bước 3 · Tính tỉ lệ hữu ích

```
Rows Removed by Filter  ÷  actual rows
```

| Tỉ lệ | Nghĩa |
|---|---|
| ~0 | Index thu hẹp chuẩn |
| vài chục lần | Chấp nhận được |
| **hàng nghìn lần** | 🔴 **Thiếu index**, hoặc index sai cột |

### Bước 4 · `Buffers` — đơn vị chi phí trung thực nhất

```
Buffers: shared hit=1608 read=3782
```

| | Nghĩa |
|---|---|
| `shared hit` | Trang lấy từ **bộ nhớ đệm** — rẻ |
| `shared read` | Trang đọc từ **đĩa** — đắt |
| `temp read/written` | 🔴 **Tràn ra đĩa tạm** — sort/hash không đủ `work_mem` |

> **Vì sao `Buffers` trung thực hơn `Execution Time`:** thời gian phụ thuộc máy đang bận hay rảnh, cache nóng hay nguội. **Số trang phải chạm thì không đổi.** So hai plan thì so `Buffers` trước, so thời gian sau.

### Bước 5 · `rows=` ước lượng vs `actual rows` — sức khoẻ thống kê

```
(cost=... rows=8 ...) (actual time=... rows=3 ...)
        ↑ planner ĐOÁN              ↑ THỰC TẾ
```

Lệch **>10 lần** ⇒ thống kê cũ ⇒ chạy `ANALYZE <bảng>;`. Planner đoán sai thì chọn sai cách quét, và lỗi đó **không phải lỗi của index**.

### Bước 6 · Các dòng cảnh báo cần nhớ mặt

| Dòng | Nghĩa |
|---|---|
| `Sort Method: top-N heapsort  Memory: 30kB` | ✅ Chỉ giữ N dòng tốt nhất — rẻ |
| `Sort Method: external merge  Disk: 33392kB` | 🔴 **Sort tràn đĩa** |
| `Heap Fetches: 0` | ✅ Index Only Scan **thật** |
| `Heap Fetches: <số lớn>` | ⚠️ Mang tên "Only" nhưng vẫn về heap → chạy `VACUUM` |
| `Workers Launched: 2` | Quét song song — đỡ tệ, **không chữa được gốc** |
| `Rows Removed by Filter: <lớn>` | 🔴 Đọc rồi vứt |

---

## 2. Ba ca đọc thật — plan của chính mình

### Ca 1 · Index làm ĐÚNG việc lọc

```
Bitmap Index Scan on idx_orders_user_created
  Index Cond: (user_id = 12345)
Buffers: shared hit=6        · Execution Time: 0.146 ms
```
Có tên index ✅ · có `Index Cond` ✅ · **không** có `Filter` ✅ · 6 trang.
→ **Index đang làm việc lọc.** *(Trước khi có index: Seq Scan, 5.390 trang, 15,7ms.)*

### Ca 2 · Index được dùng nhưng KHÔNG để lọc — ca quan trọng nhất

```
Index Scan using idx_orders_created_id on orders
  Filter: ((status)::text = 'CONFIRMED'::text)
  Rows Removed by Filter: 44
Buffers: shared hit=67       · Execution Time: 0.136 ms
```

Đọc đúng: index **có** được dùng, nhưng index nằm trên `created_at` — **nó không giúp lọc `status` chút nào** (nên mới có `Filter`).

Nó giúp bằng cách khác: **cho sẵn thứ tự**. Postgres đi dọc index theo `created_at DESC`, gặp dòng `CONFIRMED` thì lấy, đủ 20 thì **dừng** → đọc 64 dòng thay vì 514.345. Và node `Sort` **biến mất**.

> 🔑 **Index có hai công dụng: LỌC và KHỎI SORT.** Ca này là công dụng thứ hai. Phân biệt được hai cái là câu trả lời hạng A.

### Ca 3 · Index được dùng mà vẫn CHẬM HƠN

```
Index Scan using idx_orders_created_id on orders
  actual rows=400020
Buffers: shared hit=395756 read=5046   · Execution Time: 241.621 ms
```

Có tên index, không có `Filter` — theo bước 1-2 thì "ổn". Nhưng **chậm hơn cả khi không có index** (230,8ms).

`Buffers` tố cáo: **400.802 trang**, so với 5.318 trang lúc Seq Scan → **gấp 75 lần**.

Vì `OFFSET 400000` buộc phải **sản xuất đủ 400.020 dòng** rồi vứt. Index bỏ được phép sort nhưng đổi lấy 400 nghìn lần về heap.

> 🔑 **Bài học: tên index xuất hiện KHÔNG có nghĩa là nhanh.** Phải nhìn `Buffers`. Và: **không index nào chữa được `OFFSET` lớn** — phải đổi cách truy cập (keyset).

---

## 3. Bảng tra: triệu chứng → chẩn đoán → làm gì

| Thấy gì | Nghĩa | Làm gì |
|---|---|---|
| `Seq Scan` + `Rows Removed by Filter` khổng lồ | Thiếu index trên cột lọc | Thêm index cột trong `Filter` |
| `Seq Scan` mà lấy >25% bảng | **Seq Scan ĐÚNG** | Không làm gì |
| Có `Sort` + `LIMIT` | Sắp xếp rồi mới cắt | Index trên cột `ORDER BY` để bỏ `Sort` |
| `external merge Disk:` | Sort tràn đĩa | Bỏ `Sort` bằng index, hoặc tăng `work_mem` |
| `rows=` lệch `actual rows` >10× | Thống kê cũ | `ANALYZE <bảng>;` |
| Có tên index nhưng `Buffers` khổng lồ | Index được dùng mà vô ích | Đổi **cách truy cập**, không phải thêm index |
| `Heap Fetches` lớn ở Index Only Scan | Visibility map cũ | `VACUUM <bảng>;` |
| `idx_scan = 0` | Chưa ai dùng index đó | Cân nhắc **xoá** |

---

## 4. Năm câu tự hỏi mỗi lần nhìn plan

1. Node lấy dữ liệu sâu nhất là gì — **có tên index trong đó không?**
2. Điều kiện của tôi nằm ở **`Index Cond`** hay **`Filter`**?
3. `Rows Removed by Filter` **gấp bao nhiêu lần** `actual rows`?
4. `Buffers` bao nhiêu trang — và có `temp` không?
5. `rows=` ước lượng có gần `actual rows` không?

Trả lời được 5 câu này là đọc được plan. Không cần thuộc gì thêm.

---

## 5. Lệnh kiểm index toàn hệ thống *(câu B)*

```sql
-- Index nào chưa ai dùng lần nào + tốn bao nhiêu đĩa
SELECT indexrelname, idx_scan,
       pg_size_pretty(pg_relation_size(indexrelid)) AS size
FROM pg_stat_user_indexes
WHERE relname = 'orders'
ORDER BY idx_scan;

-- Bảng nào đang bị quét tuần tự nhiều nhất (ứng viên thêm index)
SELECT relname, seq_scan, seq_tup_read, idx_scan
FROM pg_stat_user_tables
ORDER BY seq_tup_read DESC;
```

> `idx_scan` là bộ đếm **tích luỹ từ lần reset gần nhất**. Index mới tạo thì đương nhiên bằng 0 — phải để hệ thống chạy một thời gian mới kết luận được.
