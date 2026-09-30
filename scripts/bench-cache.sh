#!/bin/bash
# Đo p50/p95 đường MISS (xuống DB) vs HIT (từ Redis) cho GET /api/v1/products/{id}
#
# Vì sao dùng keep-alive (một process curl, N URL) thay vì gọi curl N lần:
#   mỗi lần gọi curl là một process mới + một TCP connect mới (~2,8ms trên Docker
#   Desktop/Windows). Chi phí đó rơi vào ĐUÔI phân bố và át thời gian thật của app
#   -> đo kiểu per-process ra p95 = 23ms, đo keep-alive ra p95 = 2,15ms.
#   Bài học: đo p95 của chính cái thước trước khi tin p95 của hệ thống.
#
# Cách tạo MISS: redis-cli -r ... FLUSHDB chạy ở process nền, xoá liên tục.
# Chạy: bash scripts/bench-cache.sh

set -u
URL="${URL:-http://localhost:8080/api/v1/products/1}"
REDIS="${REDIS:-flashsale-api-redis-1}"
N="${N:-200}"
TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT

pct(){ sort -n "$1" | awk -v p="$2" '{a[NR]=$1} END{if(NR==0){print "n/a";exit} i=int(NR*p/100); if(i<1)i=1; printf "%.2f", a[i]*1000}'; }
urls(){ for _ in $(seq "$N"); do echo "$URL"; done; }
# curl ghi cả body lẫn số -> bóc số ở cuối mỗi dòng
timings(){ grep -oE '[0-9]+\.[0-9]{6}$'; }

echo "URL=$URL  n=$N"

# ---- HIT: prime 1 lần rồi bắn N request, tất cả vào cache
docker exec "$REDIS" redis-cli FLUSHDB >/dev/null 2>&1
curl -s -o /dev/null "$URL"
curl -s -w "%{time_total}\n" $(urls) 2>/dev/null | timings | tail -n +2 > "$TMP/hit.txt"

# ---- MISS: xoá cache liên tục ở nền -> gần như mọi request đều miss
docker exec -d "$REDIS" redis-cli -r 100000 -i 0 FLUSHDB >/dev/null 2>&1
sleep 1
curl -s -w "%{time_total}\n" $(urls) 2>/dev/null | timings | tail -n +2 > "$TMP/miss.txt"
docker exec "$REDIS" sh -c 'pkill -f "redis-cli -r" || true' >/dev/null 2>&1

printf "MISS (xuong DB)  p50=%-7s p95=%-7s p99=%s ms\n" "$(pct "$TMP/miss.txt" 50)" "$(pct "$TMP/miss.txt" 95)" "$(pct "$TMP/miss.txt" 99)"
printf "HIT  (tu Redis)  p50=%-7s p95=%-7s p99=%s ms\n" "$(pct "$TMP/hit.txt" 50)"  "$(pct "$TMP/hit.txt" 95)"  "$(pct "$TMP/hit.txt" 99)"
echo "DBSIZE sau khi do: $(docker exec "$REDIS" redis-cli DBSIZE)  (0 = vong MISS that su miss)"
echo "TTL mot key (phai ~600, KHONG phai -1): $(docker exec "$REDIS" redis-cli TTL products_details::1)"
