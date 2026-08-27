# DEPLOY.md — flashsale-api trên AWS Lightsail

> Live: https://api.trongphan.dev/actuator/health · Swagger: https://api.trongphan.dev/swagger-ui/index.html
> Server: Lightsail Ubuntu 24.04 · $12 (2GB/2vCPU/60GB) · Singapore · static IP `18.143.244.238`
> Deploy lần đầu: 23/08/2026, 22:44 (+07).

## 1. Kiến trúc

```
browser ── DNS (Cloudflare, A record "api", DNS-only/mây xám) ──> 18.143.244.238
   │
   └─ HTTPS :443 ──> Caddy (TLS termination, cert Let's Encrypt tự xin + tự gia hạn 90 ngày)
                        │  HTTP trần :8080 (an toàn: Docker internal network, cùng host, không rời máy)
                        └──> app (Spring Boot)
                                └──> Postgres :5432 (KHÔNG publish port — chỉ tồn tại trong network nội bộ)
```

### Luồng một request (viết để 3 tháng sau đọc lại vẫn hiểu)

**Bước 1 — DNS.** Browser cần IP của `api.trongphan.dev`. Thứ tự tra: cache browser → cache hệ điều hành → resolver nhà mạng (còn cache thì lấy luôn, TTL của record này là 300s). Cache miss thì đi chuỗi đầy đủ:
- **Root nameserver**: quản lý thông tin các đuôi miền (`.dev`, `.vn`...), trả về địa chỉ TLD nameserver của `.dev`.
- **TLD nameserver (.dev)**: biết miền `trongphan.dev` uỷ quyền cho nameserver nào — trả về Cloudflare. *(Porkbun là nơi MUA domain — registrar; nameserver đã trỏ về Cloudflare — hai vai khác nhau.)*
- **Authoritative nameserver (Cloudflare)**: giữ A record `api → 18.143.244.238`, trả IP.

A record để **DNS-only (mây xám)**: Cloudflare chỉ làm danh bạ, traffic đi thẳng browser → Lightsail. Bật mây cam (Proxied) là traffic vòng qua Cloudflare → ACME challenge gõ cửa nhầm nhà → không cấp được cert.

**Bước 2 — TLS handshake.** HTTPS mặc định port 443 — đúng port Caddy đang nghe. Browser và Caddy handshake: Caddy **trình certificate đã có sẵn**, browser kiểm (ai ký? còn hạn? CA có trong danh sách tin cậy cài sẵn của browser/OS?), hai bên thoả thuận khoá phiên. Thành công thì mọi trao đổi sau đó được mã hoá.

> ⚠️ Đừng nhầm thời điểm: **ACME challenge không nằm trong handshake.** Xin cert xảy ra MỘT LẦN lúc Caddy khởi động (xem bước 3); handshake với browser chỉ TRÌNH cert đã xin được. Một cái là làm hộ chiếu, một cái là trình hộ chiếu.

**Bước 3 — Caddy lấy cert (ACME challenge, xảy ra lúc `up -d` lần đầu).** Caddy gọi Let's Encrypt xin cert cho `api.trongphan.dev`. Let's Encrypt đưa token và yêu cầu Caddy phục vụ nó tại một URL **cổng 80**; Let's Encrypt tra DNS ra IP, gõ cửa cổng 80 kiểm token — đúng thì chứng minh được "kẻ xin cert thật sự kiểm soát domain" → cấp cert (hạn 90 ngày, Caddy tự gia hạn). Hệ quả vận hành: **DNS phải trỏ xong + firewall mở 80 TRƯỚC khi `up -d`**, không thì challenge fail.

**Bước 4 — TLS termination.** Caddy giải mã HTTPS thành HTTP trần rồi chuyển cho `app:8080` — app chỉ xử lý business, không đụng TLS. Response đi ngược lại: app → Caddy mã hoá → browser. HTTP trần ở đoạn này an toàn vì app và Caddy nói chuyện qua **Docker internal network trên cùng một máy** — gói tin không bao giờ ra ngoài; app và Postgres đều **không publish port**.

## 2. Dựng từ zero (11 bước — LÀM và VÌ SAO)

| # | Làm | Vì sao |
|---|---|---|
| 1 | Account AWS (free plan $100 credit, hạn 23/02/2027 — nhớ nâng paid ~01/02/2027) | Thuê máy chạy 24/7 thay vì máy cá nhân |
| 2 | Lightsail instance: Ubuntu 24.04 · $12 · 2GB · Singapore | 2GB tối thiểu cho JVM (~500MB) + Postgres + Caddy; Ubuntu vì mọi tài liệu viết cho `apt` |
| 3 | Attach **static IP** | IP mặc định đổi khi reboot → DNS trỏ vào IP đổi là domain chết |
| 4 | Firewall instance: chỉ mở **22 / 80 / 443** | 22 SSH cho mình · 80 cho ACME challenge + redirect · 443 HTTPS. **5432 đóng** — DB không bao giờ lộ ra internet |
| 5 | Cloudflare: A record `api → <static IP>`, **DNS only (mây xám)** | Danh bạ tên → IP; mây cam phá ACME (xem bước 3 ở trên) |
| 6 | SSH vào server (browser SSH của Lightsail hoặc key .pem) | Cặp khoá sinh CÙNG LÚC: mình giữ private (.pem), server giữ public trong `~/.ssh/authorized_keys`. Private không bao giờ rời máy mình — lộ .pem = mất server |
| 7 | `sudo apt update && sudo apt upgrade -y` · cài Docker (`get.docker.com`) · `sudo usermod -aG docker ubuntu` rồi **mở lại phiên SSH** | Vá OS; usermod cho user gọi docker không cần sudo — chỉ hiệu lực với phiên đăng nhập MỚI |
| 8 | `mkdir ~/flashsale` · tải `deploy/compose.prod.yml` + `deploy/Caddyfile` từ raw.githubusercontent | Bản thiết kế 3 container. Repo phải PUBLIC thì raw mới tải được (private → nhận trang "404: Not Found") |
| 9 | `echo "POSTGRES_PASSWORD=$(openssl rand -hex 16)" > .env` | Secret chỉ sống trên server — không nằm trong image, không nằm trên GitHub |
| 10 | `docker compose -f compose.prod.yml up -d` | Dựng Postgres (cửa đóng) + app (image GHCR do CI build) + Caddy (nghe 80/443, tự xin cert — xem bước 3 luồng request) |
| 11 | Nghiệm thu từ mạng NGOÀI (4G): `https://api.trongphan.dev/actuator/health` = `{"status":"UP"}` | Chứng minh người lạ trên internet vào được, không phải chỉ localhost |

## 3. Deploy bản mới

```
push lên main → CI: mvnw verify (test fail = không có image)
             → build image (layered jar) → push GHCR, tag: `main` + `sha-<commit>`
# trên server:
cd ~/flashsale
docker compose -f compose.prod.yml pull && docker compose -f compose.prod.yml up -d
docker image prune -f
```
Kiểm sau deploy: `docker compose -f compose.prod.yml ps` (app phải `Up (healthy)`) + curl health.

## 4. ROLLBACK

Mỗi commit có image riêng vĩnh viễn nhờ tag `type=sha` trong CI (`ghcr.io/trongphan-dev/flashsale-api:sha-xxxxxxx`). Bản mới lỗi thì quay về bản tốt gần nhất:

```
# 1. tìm SHA tốt gần nhất:  git log --oneline
# 2. trên server, sửa compose.prod.yml:
#    image: ghcr.io/trongphan-dev/flashsale-api:main  →  :sha-<commit tốt>
docker compose -f compose.prod.yml pull && docker compose -f compose.prod.yml up -d
# 3. hết sự cố: sửa lại :main, pull && up -d
```
Lưu ý: rollback CODE không rollback DB — migration Flyway đã chạy thì schema ở lại. Migration phải backward-compatible ít nhất 1 phiên bản.

## 5. Sự cố đã gặp (23/08/2026, đêm deploy đầu)

| Triệu chứng | Chẩn đoán | Nguyên nhân gốc → sửa |
|---|---|---|
| `usermod: cannot lock /etc/passwd` | Chạy ngay sau `apt upgrade` | Tiến trình cập nhật nền giữ khoá file hệ thống → chờ ~1 phút chạy lại; kiểm bằng `getent group docker` |
| `docker compose` báo `non-string key at top level: 404` | `head -5 compose.prod.yml` → file chỉ chứa chữ "404: Not Found" (14 byte) — curl tải về TRANG LỖI, không phải YAML | Repo GitHub đang private → raw URL bị chặn → **quét secret trước** rồi chuyển repo public → curl lại |
| Suýt: pull image `denied` | GHCR package mặc định private kể cả khi repo public | Package settings → Change visibility → Public (kiểm ẩn danh: token + manifest trả 200) |

## Chi phí

Xem COSTS.md. Tóm tắt: Lightsail $12/tháng (trừ vào credit $100 tới 23/02/2027 → 0 đồng tiền thật trong 6 tháng chiến dịch) + domain $8.75/năm (Porkbun).
