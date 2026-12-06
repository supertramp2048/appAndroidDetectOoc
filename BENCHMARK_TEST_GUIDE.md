# KỊCH BẢN DEMO & BENCHMARK TỐI THIỂU PHỤ THUỘC TOOL TỰ VIẾT (`master`)

*(Thứ tự trình bày trên nhánh `master`: **Pha 1 bật thẳng `P5` chạy trọn bộ 2 Màn Tải trước trực quan bằng tay trên mạng thật (`Màn 1 → Màn 2`)** — không chạy thống kê CSV/Excel, đối chứng trực tiếp trên `Network Inspector`, `Logcat` và thanh Overlay; sau đó **Pha 2 chạy toàn bộ các bài test tối ưu Rendering & Bộ nhớ (`Màn 3 → Màn 5`)** bằng 100% công cụ chuẩn của Google/Android.)*

---

## 0. Ma trận phụ thuộc công cụ & Thứ tự 2 Pha Demo

| Pha / Thứ tự | Màn Demo | Mức phụ thuộc Tool tự viết | Vai trò của Tool tự viết (`PREFETCH DEMO`) | Công cụ chuẩn Google / Android làm bằng chứng chính |
|---|---|---|---|---|
| **PHA 1 — Kịch bản Tải trước (`P5`)**<br>*(Dùng `app-debugPerf.apk` hoặc `app-debug.apk`)* | **Màn 1:** Bật thẳng `P5` trình diễn 5 chức năng trực quan *(vuốt nhanh, dừng mắt `450 ms` + `FULL_HIT`/`LATE_HIT`, Markov bậc 2 + Backoff, `SWR 20s/60s`, **`RadioNetworkMonitor` + Quỹ `1024 KB`**)* | **Mức 1 — Tool làm công tắc & hiển thị trạng thái sóng** | Mở **`Cài đặt`** để chuyển `P0 ↔ P5` & tắt mô phỏng mạng; mở rộng Overlay (`▾`) ở Phần 3 & Phần 5 để theo dõi dự đoán và đồng hồ quỹ `.../1024 KB`. | • **`Android Studio App Inspection → Network Inspector`** *(hoặc **`Charles Proxy`**)* đặt song song **`Logcat` (`ActivityTaskManager: Fully drawn` — TTFD do Android OS bấm giờ qua `reportFullyDrawn()`)** |
| | **Màn 2:** **`Adaptive Lambda`** trực quan 2 chiều *(tự phanh khi lướt bỏ nhiều `HIGH_WASTE` & tự mở lại khi đọc nhiều `LOW_WASTE_HIGH_MISS`, Wi-Fi thật)* | **Mức 1 — Tool hiển thị trạng thái `λ`** | Mở rộng Overlay (`▾`) để nhìn dòng `ADAPTIVE_LAMBDA \| λ=...` nhảy số trực tiếp (`0.0000750 → 0.0000900 → 0.0000720`) sau thao tác tay. | • **`Android Studio App Inspection → Network Inspector`** *(thấy bắn → im lặng `0 request` → bắn trở lại)* + **`Logcat` (`Fully drawn`)** + **JUnit xanh (`215/215 passed`)** |
| **PHA 2 — Tối ưu Rendering & RAM**<br>*(Dùng cặp `Benchmark` APK Cũ vs Mới)* | **Màn 3:** Làm phẳng View Tree & bỏ `WebView` | **Mức 0 — 0% Tool tự viết** | **Thu gọn hoàn toàn (`▴`)**, không chạm vào. | *Show Layout Bounds* / *Layout Inspector 3D* |
| | **Màn 4:** Độ mượt `60/90/120 Hz` & tốc độ mở bài | **Mức 0 — 0% Tool tự viết** | **Thu gọn hoàn toàn (`▴`)**, không chạm vào. | *Profile HWUI Bars* + `adb shell dumpsys gfxinfo framestats` |
| | **Màn 5:** Tiết kiệm ~45 MB RAM & chống rò rỉ `EditorWebViewPool` | **Mức 0 — 0% Tool tự viết** | **Thu gọn hoàn toàn (`▴`)**, không chạm vào. | **Android Studio Profiler `View Live Telemetry`** + `adb shell dumpsys meminfo` |

### Quy tắc tách 2 Pha Build (tránh sai lệch kết quả)
- **Pha 1 (`app-debugPerf.apk`, `debuggable = true`, R8 rút gọn, đã gắn `reportFullyDrawn()`, quỹ `1024 KB` & `LiveAdaptiveLambda` — hoặc `app-debug.apk`):** Bắt buộc dùng bản có `debuggable = true` ở **Màn 1–2** để mở được **Android Studio `App Inspection → Network Inspector`** và xem **`ActivityTaskManager: Fully drawn`** trên `Logcat`. *(Ưu tiên `app-debugPerf.apk` vì gọn nhẹ hơn `app-debug.apk`.)*
- **Pha 2 (cặp APK `Benchmark` R8, `debuggable = false`, `<profileable android:shell="true" />`):** Chuyển sang cặp **`SocialApp (Cũ)` (`com.socialapp.legacy`)** và **`Đọc tin & Kiểm chứng` (Mới, `com.socialapp`)** để đo hiệu năng & RAM phát hành thật ở **Màn 3–5**. **Đóng Android Studio `Running Devices`** khi đo Màn 4 vì `studio.screen.sharing` ăn ~3,5–4 ms/khung hình và ép màn 90 Hz về 60 Hz.
- *(Tiện ích)* Các chế độ chọn trong `Cài đặt` và trạng thái thu gọn `▾`/`▴` tự động lưu qua `SharedPreferences` (`PrefetchDemoPreferences`) ở cả bản Mới và bản Benchmark Cũ vừa build lại.

---

## 1. Chuẩn bị APK & Công cụ (Làm trước ~3 phút)

| Thứ tự dùng | Phiên bản APK | Đường dẫn trên máy phát triển | Mục đích |
|---|---|---|---|
| **1 (Pha 1: Màn 1–2)** | **Bản Mới DebugPerf** (`com.socialapp`) | `app\build\outputs\apk\debugPerf\app-debugPerf.apk` (`8.905.684 bytes`) *(dự phòng: `app\build\outputs\apk\debug\app-debug.apk`)* | Demo trọn bộ cơ chế `P5` trực quan trên **`Network Inspector`** + **`Logcat` (`Fully drawn`)** và vòng phản hồi `Adaptive Lambda` ngay trên mạng thật. |
| **2 (Pha 2: Màn 3–5)** | **Bản Cũ Benchmark** (`com.socialapp.legacy`) | `C:\Users\ADMIN\.gemini\antigravity\brain\d94d0aed-1216-4553-8561-8b19d6bfa0e6\scratch\before_demo_benchmark.apk` (`3.373.376 bytes`) | Đối chứng trước tối ưu (0% Pillar 4.1, không có `app/src/main/baseline-prof.txt`, đã gắn lưu thanh test). |
| **2 (Pha 2: Màn 3–5)** | **Bản Mới Benchmark** (`com.socialapp`) | `app\build\outputs\apk\benchmark\app-benchmark.apk` (`3.478.508 bytes`) | Đối chứng sau tối ưu Pillar 4.1 + 120 Hz + `baseline-prof.txt` + Prefetch. |

Chạy tại thư mục gốc repo `c:\Users\ADMIN\Desktop\Bai tap lon\appAndroidDetectOoc`:

```powershell
# (Tùy chọn) Kiểm tra unit test & build lại DebugPerf + Benchmark APK
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebugPerf :app:assembleBenchmark --console=plain

# Bước chuẩn bị Pha 1 (Màn 1–2): cài app-debugPerf.apk
adb install -r "app\build\outputs\apk\debugPerf\app-debugPerf.apk"

# Khi chuyển sang Pha 2 (Màn 3–5): gỡ bản DebugPerf (nếu khác khóa ký) rồi cài cặp Benchmark Cũ + Mới
adb uninstall com.socialapp
adb install -r "C:\Users\ADMIN\.gemini\antigravity\brain\d94d0aed-1216-4553-8561-8b19d6bfa0e6\scratch\before_demo_benchmark.apk"
adb install -r "app\build\outputs\apk\benchmark\app-benchmark.apk"

# Nếu máy Xiaomi chặn adb install: đẩy vào /sdcard/Download rồi bấm cài trực tiếp trong Tệp tin
adb push "C:\Users\ADMIN\.gemini\antigravity\brain\d94d0aed-1216-4553-8561-8b19d6bfa0e6\scratch\before_demo_benchmark.apk" "/sdcard/Download/SocialApp_Cu_Benchmark.apk"
adb push "app\build\outputs\apk\benchmark\app-benchmark.apk" "/sdcard/Download/SocialApp_Moi_Benchmark.apk"
```

---

## 2. PHA 1 — Demo trực quan `P5` xuyên suốt (`Màn 1 → Màn 2`)

### 2.1. MÀN 1 (~2 phút — Mức 1): Bật thẳng `P5` trình diễn trọn bộ 5 chức năng trực quan trên mạng thật

> **Ý tưởng cốt lõi:** Vì **`P5`** trong [PrefetchEngine.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/core/prefetch/PrefetchEngine.java#L1106) đã tích hợp sẵn **Markov bậc 2 + Backoff**, ta chỉ cần lấy **1 mốc `P0` ở đầu** để so sánh rồi **bật luôn `P5`** đi 1 mạch hết 5 chức năng ngay trên mạng thật (`Network Inspector` + `Logcat`).

#### Bước 0 — Chuẩn bị 3 khung đối chứng khách quan (làm trước tiên)
1. Chia màn hình chiếu làm 3 góc rõ ràng: **Điện thoại Xiaomi (`app-debugPerf.apk`)**, **`Android Studio → App Inspection → Network Inspector`** *(hoặc **`Charles Proxy`**)* gắn vào `com.socialapp`, và **`Logcat`** đặt ngay bên cạnh (`⋮ → Move to → Right Top` / `Bottom Right`).
2. Trên **`Logcat`**, bấm **Clear Logcat** và dán đúng bộ lọc **1 dòng duy nhất** để Android OS tự in thời gian hiển thị hoàn chỉnh (**TTFD**):
   ```text
   tag:ActivityTaskManager message~:Fully\s+drawn.*com\.socialapp
   ```
3. Mở **`Cài đặt`** trên thanh Overlay → đặt **`Chế độ Mô phỏng mạng: TẮT`** (chạy API thật, không dùng timer giả lập). *(Nếu muốn mạng chậm khách quan để nhìn rõ độ trễ `MISS`, bật bóp mạng ngoài OS trên Emulator Cellular hoặc Charles Proxy.)*
4. **Làm sạch bảng `Connection View` trước mỗi phần:** Bấm **biểu tượng Thùng rác** (icon thứ 2 từ trái sang ở góc trên phải biểu đồ `NETWORK`). Không bôi chọn vùng thời gian cũ trên biểu đồ (giữ chế độ **live**) để request mới cập nhật theo thời gian thực.
5. **Giải thích độ tin cậy của 2 đồng hồ đo ngoài app:**
   - `Network Inspector` đứng ngoài logic dự đoán của app nên không thể vẽ giả request HTTP (`MISS` = hiện thanh request lúc bấm; `FULL_HIT 0 ms` = **0 request mới**; `SWR` = UI mở xong mới nổ request làm tươi).
   - `ActivityTaskManager: Fully drawn` do chính **hệ điều hành Android (`system_server`)** bấm giờ từ lúc `startActivity` tới lúc [PostDetailActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/post/PostDetailActivity.java#L314-L345) / [CommentsActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/comments/CommentsActivity.java#L168-L191) gọi `reportFullyDrawn()` sau **4 chốt chặn**: *(1) dữ liệu thật đã về & `AsyncListDiffer` commit xong, (2) skeleton ẩn & `RecyclerView` hiển thị, (3) `itemCount > 0 && childCount > 0`, (4) qua `OneShotPreDrawListener` vẽ xong khung hình thật*.

> **4 lưu ý để demo Màn 1 không bao giờ bị lệch:**
> 1. **Canh đúng thẻ giữa màn hình:** App chỉ tải trước đúng **1 thẻ bài có tâm gần chính giữa màn hình nhất** (`findCenterViewportPost` trong [FeedFragment.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/feed/FeedFragment.java#L243-L273)) — luôn canh bài cần demo vào giữa màn hình hoặc liếc ID vừa bắn trên `Network Inspector` trước khi bấm.
> 2. **Đổi sang bài MỚI sau khi đổi chính sách / giữa các bước:** Biến `lastDwellPostId` chặn lặp trên cùng 1 bài, nên luôn **cuộn sang 1 thẻ bài MỚI khác** đưa ra giữa màn hình.
> 3. **Canh chuẩn đồng hồ Cache (`20s` / `60s`):** Khi chuyển sang `P0`, bắt buộc bấm **`Đặt lại phiên hiện tại`**; test `FULL_HIT` phải bấm trong **`< 20 giây`**; test `SWR` phải bấm trong khoảng **`22–50 giây`** (không quá **`60 giây`**).
> 4. **Vuốt nhanh:** Khi demo "vuốt nhanh không nổ request", chỉ vuốt qua lại trong **4–5 bài đầu** (tránh vuốt tụt xuống đáy làm `PageLoader` gọi `posts?page=2`).

#### Phần 0 — Mốc đối chiếu `P0` (~15 giây): Bấm vào mới tải (`MISS`)
- Vào **`Cài đặt` → `Chính sách` → `P0 - Không tải trước`** → bấm **`Đặt lại phiên hiện tại`** → **thu gọn Overlay (`▴`)** → bấm **Thùng rác** trên `Network Inspector` & **Clear Logcat**.
- Cuộn 1 bài chưa mở ra giữa màn hình, dừng tay `1–2 giây`: **`Network Inspector` trống trơn (`0 request`)**.
- Chạm mở bài đó: **đúng lúc bấm**, `Network Inspector` mới gửi `GET /api/posts/{id}` (~1–2s), màn hình hiện khung xương chờ, và **`Logcat`** chỉ in `ActivityTaskManager: Fully drawn ... PostDetailActivity: +1s...ms` **sau khi gọi mạng & vẽ xong**.

#### Phần 1 — Bật `P5` chống tải bừa khi vuốt nhanh (~15 giây)
- Quay về Trang chủ (`Back`) → **`Cài đặt` → `Chính sách` → `P5 - Thích ứng mạng` → `Adaptive Lambda`** → **thu gọn Overlay (`▴`)** → bấm **Thùng rác** trên `Network Inspector`.
- Vuốt liên tục lên/xuống trong **4–5 bài đầu** (không dừng quá `0,4s`, không chạm đáy) → **`Network Inspector`: `0 request` nổ ra** (hệ thống tự hủy hẹn giờ dwell khi đang cuộn nhanh).

#### Phần 2 — Dừng mắt `450 ms` + Preload Glide + `FULL_HIT 0 ms` + `LATE_HIT` (~20 giây)
- **Dừng mắt `450 ms` (CHƯA BẤM):** Cuộn đưa **1 bài MỚI khác** (chưa mở ở Phần 0) vào **chính giữa màn hình** rồi thả tay đợi ~`1 giây` → dù chưa chạm mở bài, **`Network Inspector` lập tức tự bắn dòng JSON `GET /api/posts/{id}`**. *(Ghi chú: ảnh bìa/avatar thường đã được Glide tải sẵn khi thẻ xuất hiện trên Feed và `preloadedImageUrls` chỉ preload 1 lần/phiên nên khi mở bài cả JSON lẫn ảnh bìa đều `0 request mới`.)*
- **Kiểm chứng `FULL_HIT 0 ms` + tốc độ vẽ `Fully drawn`:** Đợi dòng JSON trên `Network Inspector` vừa báo `200` (bấm **trong `< 20 giây`**) → chạm mở **đúng bài ở giữa màn hình đó** → giao diện bật ra tức thì, **`Network Inspector`: `0 request` mới** và **`Logcat`** in ngay `Fully drawn ... PostDetailActivity: +...ms` rút ngắn sâu so với `P0`.
- *(Tùy chọn `LATE_HIT`):* Cuộn sang 1 bài mới khác, dừng mắt `~0,5s` và chạm mở **ngay lúc request JSON trên `Network Inspector` còn đang pending/in-flight** → **`Network Inspector` không đẻ thêm request thứ 2 trùng lặp**.

#### Phần 3 — Markov bậc 2 + Backoff chạy ngầm ngay trong `P5` (~20 giây)
- Đứng ngay tại `PostDetail` vừa mở (hoặc mở lại từ Feed) → **chạm mở rộng Overlay (`▾`)**:
  - **Dự đoán ngữ cảnh 2 bước:** Vì đi theo chuỗi `FEED_NEWEST → POST_DETAIL`, dòng dự đoán trên Overlay nhảy ngay sang **`FACT_CHECK (57%), COMMENTS (43%)`** (khác bậc 1 `COMMENTS 50%, FACT_CHECK 30%`) và `Network Inspector` **tự bắn ngầm `comments?page=1...`**.
  - **Mở Bình luận `0 ms`:** Đợi dòng `comments` báo `200` rồi bấm nút **Bình luận** → màn hình bật ra tức thì với **`0 request mới`** và **`Logcat`** in `Fully drawn ... CommentsActivity: +...ms`.
  - **Tự hạ bậc (Backoff `< 3` mẫu):** Bấm **`Back`** quay về `PostDetail` (`COMMENTS → POST_DETAIL`, ngữ cảnh 2 bước mới chưa đủ 3 mẫu) → nhìn dòng dự đoán trên Overlay **tự hạ bậc về bậc 1 (`COMMENTS 50%, FACT_CHECK 30%`)** thay vì đoán mù. *(Tùy chọn đổi filter `Logcat` thành `tag~:NavigationLearning|ActivityTaskManager` để thấy `learnedMaxOrder=2`.)*

#### Phần 4 — Độ tươi 2 tầng `SWR (20s / 60s)` (~20 giây)
- *Mục đích:* Chứng minh bài mở ra tức thì **`0 ms`** nhưng **không giữ dữ liệu cũ mãi**.
- Theo ngưỡng [PrefetchConfig.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/core/prefetch/PrefetchConfig.java): Quay về Feed (`Back`), canh đồng hồ đợi **từ giây 22 đến giây 50** kể từ lúc bài ở Phần 2 tải xong (**không quá `60 giây`**) → bấm **Thùng rác** trên `Network Inspector` → chạm mở lại **đúng bài đó**:
  - **Trên màn hình:** Nội dung bài bật ra **ngay lập tức (`0 ms`)** — không hiện khung xương chờ.
  - **Trên `Network Inspector`:** **Ngay sau khi UI đã hiện**, tự xuất hiện `1` request `GET /api/posts/{id}` chạy ngầm để làm tươi cache (`STALE → FRESH`).

#### Phần 5 (Trọng tâm 1) — `RadioNetworkMonitor` + Pareto `CostFactor` + Quỹ `1024 KB` (`1 MB`) (~35 giây)
- **Nguyên tắc điều tiết theo sóng thật** ([PrefetchEngine.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/core/prefetch/PrefetchEngine.java#L683-L720) & [RadioNetworkMonitor.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/core/prefetch/RadioNetworkMonitor.java#L112-L205)):

  | Mạng thật máy nhận diện | `CostFactor` | Tải `POST_DETAIL` (`60%`) | Tải tab phụ `20%` (`FEED_HOT`, `SEARCH`) | Preload ảnh Glide | Quỹ dữ liệu |
  |---|---:|---|---|---|---|
  | **Wi-Fi** (`Real:WIFI`) | `0.15` | **CÓ** | **CÓ** | **CÓ** *(không giới hạn)* | Không giới hạn |
  | **4G / LTE** (`Real:LTE`, `≥ 8 Mbps`) | `1.00` | **CÓ** *(tới chạm trần)* | **CÓ** *(nếu còn quỹ)* | **Tắt** khi quỹ còn `< 30%` | Trần **`1024 KB/phiên`** |
  | **3G** (`Real:3G`, `0,8–8 Mbps`) | `3.50` | **CÓ** *(tới chạm trần)* | **KHÔNG** *(Pareto lọc)* | **TẮT HẲN** | Trần **`1024 KB/phiên`** |
  | **EDGE** (`Real:EDGE`) hoặc **Data Saver** | `12.0` / — | **KHÔNG** (`0 request`) | **KHÔNG** | **TẮT HẲN** | Chặn 100% prefetch ngầm |

- **Mở rộng thanh đen Overlay (`▾`)** suốt Phần 5 (và tùy chọn mở `Logcat` lọc `tag:PrefetchEngine`), giữ `Chế độ Mô phỏng mạng: TẮT`, đi lần lượt **3 nấc trên điện thoại thật Xiaomi**:
  1. **Nấc 1 — Trên Wi-Fi (`Real:WIFI`):** Cuộn dừng mắt 1 bài mới → `Network Inspector` bắn API bình thường, Overlay hiện **`📶 Real:WIFI (0/1024 KB)`** *(không trừ quỹ 4G)*.
  2. **Nấc 2 — Tắt Wi-Fi, bật 4G (`Real:LTE` chạm trần `1024 KB`):**
     - Bấm **Thùng rác** trên `Network Inspector`, rồi cuộn dừng mắt `450 ms` lần lượt qua **5 bài MỚI** (mỗi bài ~1s):
       - Nhãn sóng tự nhảy từ **`Real:WIFI`** → **`Real:LTE`** (đọc `ConnectivityManager` của OS, không cần quyền `READ_PHONE_STATE`).
       - Quỹ 4G nhảy từng nấc **`180 → 360 → 540 → 720 → 900/1024 KB`** *(mỗi bài `POST_DETAIL` = `180 KB`; sau bài thứ 4 còn `< 30%` nên app tự cắt preload ảnh Glide trước)*.
     - **Dừng mắt sang bài thứ 6:** Vì `900 + 180 = 1080 > 1024 KB`, **`Network Inspector` im lặng (`0 request`)**, Overlay hiện **`⛔ Chặn tải trước POST_DETAIL:postId=... (Vượt ngân sách 4G / Data Saver)`** và `Logcat` in `[RadioBudget] Skipped prefetch`.
     - **Cách giải phóng quỹ:** Quỹ được quản lý theo **phiên (`session`)** — chỉ vào **`Cài đặt` → `Đặt lại phiên hiện tại`** *(về `0/1024 KB` ngay)* hoặc bật lại **Wi-Fi** *(bỏ qua trần `1024 KB`)* để chứng minh tải trước hoạt động lại.
  3. **Nấc 3 — Bật `Data Saver` trên 4G (`P5` phanh đứng ngay khi quỹ vẫn còn):**
     - Giữ máy đang ở **4G** *(Wi-Fi vẫn tắt)*, chạy nhanh lệnh ADB trong Terminal (hoặc bật trong `Cài đặt → Sử dụng dữ liệu → Tiết kiệm dữ liệu`):
       ```powershell
       adb shell cmd netpolicy set restrict-background true
       ```
     - Bấm **Thùng rác** trên `Network Inspector`, dừng mắt `450 ms` ở 1 bài MỚI khác → **`Network Inspector`: `0 request` API & ảnh**, Overlay hiện ngay **`⛔ Chặn tải trước ...`**.
     - Kết thúc Phần 5, tắt Data Saver và bật lại Wi-Fi:
       ```powershell
       adb shell cmd netpolicy set restrict-background false
       ```
- *(Tùy chọn nếu muốn show đủ cả sóng `3G` / `EDGE`: trên Xiaomi vào `Thẻ SIM → Loại mạng ưu tiên → Ưu tiên 3G` hoặc `*#*#4636#*#*` xem có lên `Real:3G` theo khu vực trạm sóng; ở VN mạng 2G đã tắt nên để demo `EDGE` ổn định nhất có thể mở phần chuyển sóng trên **Android Emulator → `Extended Controls (...) → Cellular → Network type` (`LTE` / `UMTS` / `EDGE`)** khi đã tắt Wi-Fi trong Emulator.)*

---

### 2.2. MÀN 2 (Trọng tâm 2 — ~45 giây — Mức 1): `Adaptive Lambda` trực quan 2 chiều trên Mạng thật (`Wi-Fi`)

1. **Bước 0 — Chứng minh công thức & cây test xanh (10 giây):**
   - Show nhanh **Cây Test màu xanh lá (`Run` panel của Android Studio — `215/215 passed`)**, nhấn mạnh [LiveAdaptiveLambdaTest.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/test/java/com/socialapp/core/prefetch/LiveAdaptiveLambdaTest.java), [AdaptiveLambdaControllerTest.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/test/java/com/socialapp/core/prefetch/AdaptiveLambdaControllerTest.java) và [PolicySuiteTest.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/test/java/com/socialapp/core/prefetch/PolicySuiteTest.java).
   - **1 câu chốt cơ chế** ([LiveAdaptiveLambdaTracker.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/core/prefetch/LiveAdaptiveLambdaTracker.java), [AdaptiveLambdaController.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/core/prefetch/AdaptiveLambdaController.java#L60-L70) & [P5Experiment.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/core/prefetch/P5Experiment.java#L86-L88)): Quyết định tải dựa trên $U = p \cdot \hat{T} - \lambda \cdot \text{bytes} > 0$; sau mỗi cửa sổ `3` mẫu, nếu người dùng bỏ phí nhiều (`waste > 35%`) thì tự nhân **$\lambda \times 1{,}2$ (`HIGH_WASTE`)** để tự phanh lại, còn nếu đang bỏ sót nhiều (`waste < 25%` và `MISS > 50%`) thì nhân **$\lambda \times 0{,}8$ (`LOW_WASTE_HIGH_MISS`)** để tự mở khóa tải lại.
2. **Bước 1 — Chuẩn bị sạch (~5 giây):**
   - Giữ điện thoại trên **Wi-Fi**, **`Chế độ Mô phỏng mạng: TẮT`**, **`Chính sách: P5 - Thích ứng mạng`** (`Adaptive Lambda`).
   - Mở **`Cài đặt` → `Đặt lại phiên hiện tại`** để về mốc khởi đầu sạch (`ADAPTIVE_LAMBDA | λ=0.0000750 ms/B | Waste N/A | MISS N/A | WAITING_FOR_OBSERVATION`).
   - **Mở rộng thanh đen Overlay (`▾`)**, bấm **Thùng rác** trên **`Network Inspector`** & **Clear Logcat** (`tag:ActivityTaskManager message~:Fully\s+drawn.*com\.socialapp`).
3. **Bước 2 — Chiều 1: Lướt bỏ 3 bài → Tự tăng `λ` → Tự phanh tải trước (`HIGH_WASTE`) (~15 giây):**
   - Trên Feed, cuộn dừng mắt `~1 giây` lần lượt qua **3 bài MỚI liên tiếp** (bài 1 → bài 2 → bài 3) **NHƯNG KHÔNG BẤM MỞ BÀI NÀO** *(chờ mỗi bài nổ `GET /api/posts/{id}` báo `200` trên `Network Inspector` rồi mới cuộn sang bài tiếp theo)*.
   - Cuộn dừng mắt `~1 giây` ở **bài thứ 4**:
     - **Dòng dưới Overlay tự nhảy:** **`λ=0.0000900 ms/B | Waste 100.0% | ... | HIGH_WASTE`**.
     - **Dòng hành động Overlay:** **`⛔ P5 phanh Post #... (λ=0.0000900, HIGH_WASTE)`**.
     - **Trên `Network Inspector`:** **IM LẶNG (`0 request` `GET /api/posts/{id}`)** cho bài thứ 4!
4. **Bước 3 — Chiều 2: Mở đọc 3 bài → Tự giảm `λ` → Tự mở khóa tải trước (`LOW_WASTE_HIGH_MISS`) (~15 giây):**
   - Chạm mở đọc **3 bài MỚI liên tiếp** (chính bài thứ 4 vừa bị phanh và thêm 2 bài mới nữa — vì `P5` đang phanh nên cả 3 bài đều **`MISS`**, `Network Inspector` chỉ tải lúc bấm).
   - Sau khi mở bài thứ 3 xong, chỉ vào **dòng dưới Overlay tự nhảy:** **`λ=0.0000720 ms/B | ... | LOW_WASTE_HIGH_MISS`**.
   - Bấm **`Back`** về Feed, bấm **Thùng rác** trên **`Network Inspector`**, cuộn dừng mắt `~1 giây` ở **1 bài MỚI tiếp theo**:
     - **Trên `Network Inspector`:** **`P5` TỰ BẮN `GET /api/posts/{id}` TRỞ LẠI** ngay trước khi bấm!
     - Đợi báo `200` rồi chạm mở bài đó → **`0 request` mới (`FULL_HIT 0 ms`)** và **`Logcat`** in ngay **`Fully drawn ... PostDetailActivity: +...ms`** nhanh trở lại.

---

## 3. PHA 2 — Các bài test cho những thay đổi tối ưu của ta (`Màn 3 → Màn 5`) — 0% Tool tự viết

> **Chuyển sang cặp APK Benchmark (`SocialApp (Cũ)` `com.socialapp.legacy` vs `Đọc tin & Kiểm chứng` `com.socialapp`):**
> Thu gọn hoàn toàn thanh Overlay (chạm **`▾`** để chuyển sang trạng thái **`▴`**) ở cả 2 app. Không sử dụng bất kỳ số đo nào từ tool tự viết trong suốt Màn 3–5.

### 3.1. MÀN 3 (~45 giây): Làm phẳng View Tree & bỏ `WebView` đọc bài — *Show Layout Bounds*
1. Trên điện thoại: **Cài đặt → Tùy chọn nhà phát triển → Hiển thị giới hạn bố cục (Show layout bounds) → BẬT**. *(Nếu muốn xoay cây View 3D bằng Layout Inspector trên máy tính, chạy lại trên `app-debugPerf.apk`.)*
2. Mở **`SocialApp (Cũ)` (`com.socialapp.legacy`)**:
   - **Feed:** Mỗi thẻ bài có **~19 khung viền đỏ/xanh lồng nhau** (`19 View/thẻ`).
   - **PostDetail:** Toàn bộ nội dung bài chỉ là **1 khung lớn `WebView` (`post_detail_web_view`)** nằm trong `NestedScrollView`.
   - **Comments:** Mỗi bình luận **~17 khung View lồng nhau**.
3. Vuốt tắt hẳn bản Cũ khỏi Recents → Mở **`Đọc tin & Kiểm chứng` (Mới, `com.socialapp`)**:
   - **Feed:** Mỗi thẻ chỉ còn **1 khung phẳng duy nhất (`SinglePassFeedPostView` — 0 View con)**.
   - **PostDetail:** **0 `WebView`**, tách thành từng block Native nhẹ (`DetailHeaderBlockView`, `SinglePassRichTextView`, `SinglePassQuoteView`, `InlineImageBlockView`).
   - **Comments:** Mỗi bình luận chỉ còn **1 khung phẳng (`SinglePassCommentView`)**.
4. Tắt **Show layout bounds** trước khi qua Màn 4.

---

### 3.2. MÀN 4 (~60 giây): Độ mượt `60/90/120 Hz` & tốc độ mở bài — *Profile HWUI* + `dumpsys gfxinfo`
*(Đóng Android Studio `Running Devices`; đặt màn hình `90 Hz` / `120 Hz`; kéo sẵn 2–3 trang mạng thật nếu muốn có ảnh thumbnail thật khi cuộn.)*

1. Bật **Tùy chọn nhà phát triển → Hồ sơ kết xuất HWUI (Profile HWUI rendering) → Trên màn hình dưới dạng thanh (On screen as bars)**.
2. Cuộn nhanh Feed và mở cùng 1 bài viết trên **`SocialApp (Cũ)`**, sau đó vuốt tắt bản Cũ và lặp lại y hệt trên **`Đọc tin & Kiểm chứng` (Mới)**:
   - **Bản Cũ:** Các cột dựng cao chạm/vượt vạch ngân sách (`16,67 ms` @ 60 Hz / `11,1 ms` @ 90 Hz / `8,33 ms` @ 120 Hz) khi cuộn và khựng ~0,6–0,7s khi `WebView` khởi tạo ở `PostDetail`.
   - **Bản Mới:** Cột thấp và đều nhờ `StaticLayout` dựng sẵn ở nền (`BlockPrecomputer` + `BlockLayoutCache`), L2 Glide khớp cache (`BlockImageOptions`), 0 cấp phát Listener/Paint thừa và mở bài tức thì.
3. **Lệnh đọc số liệu trực tiếp từ `SurfaceFlinger`/`HWUI` (Android gốc):**
   ```powershell
   adb shell dumpsys gfxinfo com.socialapp.legacy reset
   # (Cuộn Feed bản Cũ ~10 giây)
   adb shell dumpsys gfxinfo com.socialapp.legacy framestats | Select-String "Janky frames|50th percentile|90th percentile|95th percentile|99th percentile"

   adb shell dumpsys gfxinfo com.socialapp reset
   # (Cuộn Feed bản Mới ~10 giây)
   adb shell dumpsys gfxinfo com.socialapp framestats | Select-String "Janky frames|50th percentile|90th percentile|95th percentile|99th percentile"
   ```
4. Tắt **Hồ sơ kết xuất HWUI → Tắt (Off)**.

---

### 3.3. MÀN 5 (~60 giây): Tiết kiệm ~45 MB RAM & chống rò rỉ `WebView` — *Profiler `View Live Telemetry`* + `dumpsys meminfo`
*(Chạy luân phiên từng app vì cả hai Benchmark APK đều có `<profileable android:shell="true" />`.)*

1. Mở **Android Studio → Profiler → Home** → chọn tiến trình đang chạy (`com.socialapp.legacy` hoặc `com.socialapp`, cột Manifest ghi **`Profileable`**) → chọn **`View Live Telemetry` → `Start profiler task`**.
2. **Cách đọc nhanh dải `MEMORY`:**
   - **`Total`** *(đường trên cùng)*: Tổng RAM tiến trình đang giữ.
   - **`Native`** & **`Code`**: Bộ nhớ C/C++ và thư viện `.so` của nhân Chromium (`WebView`).
   - **`Graphics`**: Bộ đệm texture/compositor GPU.
   - **`Java`**: Heap các đối tượng View/Adapter.
3. **Hai thao tác test trực tiếp:**
   - **Test 5A (`Feed` → `PostDetail`):** Đứng yên 5 giây lấy mốc nền → bấm mở 1 bài viết giống nhau. Bản Cũ dựng đứng bậc thang (`Native`/`Code`/`Total` tăng mạnh và không tụt lại mốc cũ khi nhấn Back); Bản Mới chỉ nhích nhẹ (**0 `WebView`**).
   - **Test 5B (`ComposeActivity` × 5 lần):** Mở màn Tạo bài viết (nút FAB cây bút) rồi bấm Back **5 lần liên tiếp**. Bản Cũ leo dần từng nấc qua mỗi vòng (`5 WebView / 6 Activity`); Bản Mới chỉ tăng nhẹ ở lần 1 rồi **đi ngang phẳng ở lần 2–5** nhờ `EditorWebViewPool` tái sử dụng 1 `WebView` dùng chung.
4. **Lệnh chốt số `TOTAL PSS` & đếm `WebViews` từ kernel Android:**
   ```powershell
   adb shell dumpsys meminfo com.socialapp.legacy | Select-String "TOTAL PSS|TOTAL:|WebViews:|Activities:"
   adb shell dumpsys meminfo com.socialapp        | Select-String "TOTAL PSS|TOTAL:|WebViews:|Activities:"
   ```

---

## 4. Bảng số liệu đối chiếu chuẩn (theo đúng thứ tự Pha 1 → Pha 2)

*(Chỉ dùng để tham chiếu kết quả nghiên cứu đã đo sạch — không đọc số liệu lưu sẵn thay cho số liệu của lượt chạy live mới.)*

### 4.1. Thực nghiệm `T4.B.2` đã lưu (21 session đánh giá độc lập, LTE mô phỏng, 5.0×)

| Chỉ số | P0 (`E0`) | P5 Fixed (`E2`) | P5 Adaptive (`E3`) | `E3` vs `E2` |
|---|---:|---:|---:|---|
| **Hit rate** | 0,00% (0/84) | 75,00% (63/84) | 69,05% (58/84) | −5,95 điểm % |
| **Độ trễ tải TB (`Mean load latency`)** | 14,893 ms | 4,440 ms | 4,786 ms | +0,345 ms *(thấp hơn P0 67,87%)* |
| **Dữ liệu lãng phí (`Wasted prefetch`)** | 0 B | 7.741.440 B (~7,74 MB) | 6.379.520 B (~6,38 MB) | **Giảm 17,59%** |
| **Tổng dữ liệu mô phỏng** | 11.192.320 B (~11,19 MB) | 18.380.800 B (~18,38 MB) | 17.018.880 B (~17,02 MB) | **Giảm 7,41%** |

### 4.2. Hiệu năng Rendering & Bộ nhớ — Tầng 4.1 (`gfxinfo` & `meminfo`, Pixel 6 Pro 60 Hz, median 5 lần chạy)

| Hạng mục kiểm chứng | Bản Cũ (`com.socialapp.legacy`) | Bản Mới (`com.socialapp`) | Cải thiện thực tế |
|---|---|---|---|
| **Số View trên Feed (10 thẻ)** | **95 Views** (19 View/thẻ) | **5 Views** (1 View/thẻ) | **-94,7% Views** |
| **Số View ở Bình luận** | **85 Views** (17 View/dòng) | **5 Views** (1 View/dòng) | **-94,1% Views** |
| **Độ giật cuộn Feed (`Janky %`)** | **4,05%** | **1,00%** | **-75,3% giật khung** |
| **UI Thread P95 khi cuộn Feed** | **6,27 ms** (đỉnh **15,95 ms**) | **4,34 ms** | **-30,8% P95 / -72,8% đỉnh** |
| **Thời gian mở `PostDetail` (cold)** | **683 ms** | **313 ms** | **Nhanh gấp 2,2× (-54,2%)** |
| **RAM khi đọc bài (`TOTAL PSS`)** | **113,49 MB** (`1 WebView`) | **68,37 MB** (`0 WebView`) | **-45,12 MB (-39,8%)** |
| **Độ giật cuộn `PostDetail`** | **6,72%** | **2,34%** | **-65,2% giật khung** |
| **Mở/đóng Soạn bài 5 lần** | **5 WebView / 6 Activity** | **1 WebView dùng chung** (về **0** khi thiếu RAM) | **-80% tích tụ WebView** |

*(Chuẩn 120 Hz: Phiên bản mới bổ sung đồng bộ khóa L2 Glide, Sliding-window preloader, Listener zero-allocation, tối ưu `DateTimeUtils` với `ThreadLocal`, `<profileable>` R8 + `baseline-prof.txt` và API ưu tiên 90/120 Hz.)*

---

## 5. Checklist 1 phút & Xử lý sự cố nhanh

### Checklist trước giờ trình bày
- [ ] **Pha 1 — Màn 1 (`P5` trọn bộ trực quan):** Cài `app-debugPerf.apk`, mở **`Network Inspector`** cạnh **`Logcat`** (`tag:ActivityTaskManager message~:Fully\s+drawn.*com\.socialapp`), tắt mô phỏng mạng, bật sẵn 4G để test Phần 5 (`1024 KB` + `Data Saver` nhớ tắt lại sau khi xong).
- [ ] **Pha 1 — Màn 2 (`Adaptive Lambda` 2 chiều trên Wi-Fi):** Mở sẵn cây JUnit xanh (`215/215`), giữ **`Mô phỏng: TẮT`**, **`P5 (Adaptive Lambda)`** trên Wi-Fi, mở rộng Overlay (`▾`), bấm **`Đặt lại phiên hiện tại`** (`λ=0.0000750`) → lướt bỏ 3 bài để thấy tự phanh `0.0000900` ở bài thứ 4 → mở đọc 3 bài để thấy mở khóa `0.0000720` trở lại trên **`Network Inspector`** & **`Logcat`**.
- [ ] **Pha 2 — Màn 3–5 (Mức 0):** Chuyển sang cặp **Benchmark APK** (`SocialApp_Cu_Benchmark.apk` & `SocialApp_Moi_Benchmark.apk`), thu gọn thanh Overlay (`▴`) ở cả 2 app, đóng Android Studio `Running Devices` khi đo Màn 4.

### Xử lý sự cố thường gặp trong 10 giây
- **Bật app thấy báo *"Đã xảy ra lỗi. Vui lòng thử lại sau."* khi mới cài đè trên Xiaomi:** Do Auto-Backup khôi phục token cũ không khớp KeyStore → **Cài đặt → Ứng dụng → Đọc tin & Kiểm chứng → Lưu trữ → Xóa dữ liệu**.
- **Màn 1/Màn 2 dừng mắt ở bài viết nhưng `Network Inspector` không thấy gọi API:** Kiểm tra `Chế độ Mô phỏng mạng` phải là **`TẮT`**, `Chính sách` là **`P5`**, nhớ cuộn sang **bài MỚI**, hoặc xem Overlay có đang báo **`⛔ P5 phanh ... (HIGH_WASTE)`** / chạm trần **`1024 KB`** không (nếu cần đưa về ban đầu, bấm **`Cài đặt` → `Đặt lại phiên hiện tại`**).
- **Đang dùng `Data Saver` xong quên tắt khiến 4G các app khác bị hạn chế:** Chạy `adb shell cmd netpolicy set restrict-background false` (kiểm tra lại bằng `adb shell cmd netpolicy get restrict-background` ra `disabled`).
- **Muốn giải phóng quỹ `1024 KB`, đưa `λ` về `0.0000750` hoặc xóa cache giữa 2 lượt demo ở Pha 1:** Bấm **`Cài đặt` → `Đặt lại phiên hiện tại`**.
- **Máy Xiaomi chặn `adb install` (`INSTALL_FAILED_USER_RESTRICTED`):** Dùng `adb push` vào `/sdcard/Download/` rồi bấm cài trực tiếp trong Tệp tin.
