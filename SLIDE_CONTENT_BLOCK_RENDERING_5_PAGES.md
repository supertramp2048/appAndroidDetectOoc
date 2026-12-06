# NỘI DUNG SLIDE THUYẾT TRÌNH (5 TRANG)
## Kiến trúc Dựng hình Khối Phẳng Ngoài Luồng Chính — Tối ưu Tải Hiển thị trên Ứng dụng Android (`SocialApp`)

---

## SLIDE 1: ĐẶT VẤN ĐỀ — NÚT THẮT DỰNG HÌNH TRÊN ĐƯỜNG GĂNG MAIN THREAD

> **Gợi ý bố cục:** Thanh công thức VSync nổi bật trên cùng → Lưới 2×2 trình bày 4 nút thắt thực tế (mỗi thẻ 1 con số in đậm + giải thích ngắn) → Hộp chốt giới hạn của tối ưu phổ thông ở đáy.

### Nội dung trên Slide
* **Bối cảnh ràng buộc thời gian thực (VSync):** Để giữ mượt **60–120 khung hình/giây**, tổng thời gian xử lý của Main Thread và GPU chỉ được phép gói gọn trong:
  $$T_{\text{Main}} + T_{\text{Render/GPU}} \le T_{\text{VSync}} \quad (\mathbf{16,67\text{ ms}}\text{ ở 60 Hz} \;\mid\; \mathbf{8,33\text{ ms}}\text{ ở 120 Hz})$$
  Do đó, ngay cả khi dữ liệu mạng đã tải xong trong **0 ms**, ứng dụng vẫn giật khung hình (*jank*) nếu đường ống dựng hình trên Main Thread bị tắc nghẽn.
* **4 nút thắt thực tế kiểm toán trực tiếp trên mã nguồn `SocialApp`:**
  1. **Cây View lồng sâu & đo lặp hàm mũ $O(2^D)$:** Thẻ bài viết Feed (`PostCardView`) chứa **19 View / 5–6 tầng** (`3 MaterialCardView`, `3 LinearLayout` có `weight`); thẻ bình luận (`item_comment`) chứa **17 View** với `weight` lồng nhau buộc hệ thống đo lặp **4 lượt** trên mỗi nút lá.
  2. **Định hình chữ tiếng Việt đồng bộ trên Main Thread:** Bộ máy C++ Minikin + HarfBuzz xử lý dấu thanh ghép (`ế`, `ở`, `ữ`) và ngắt dòng chiếm **50–75%** thời gian bind thẻ (**~15,6 ms** cho 1 khối ~520 ký tự trên máy tầm trung — gần chạm trần khung hình 60 Hz).
  3. **`WebView(wrap_content)` đặt trong `NestedScrollView`:** Dù đã tắt JavaScript ở trang đọc bài (`PostDetailActivity`), khởi tạo Chromium vẫn chặn UI **200–500 ms** (gây chớp trắng), tiêu tốn **80–220+ MB RAM (PSS)** đa tiến trình và **phá vỡ hoàn toàn cơ chế ảo hóa** (ép dàn trang toàn bộ bài dài 40 đoạn cùng lúc).
  4. **Cập nhật danh sách toàn phần & thiếu chia sẻ bộ đệm:** Gọi `notifyDataSetChanged()` buộc hủy và vẽ lại toàn bộ khung nhìn mỗi khi phân trang hoặc bấm Upvote; các màn hình danh sách không dùng chung `RecycledViewPool`.
* **Vì sao các tối ưu phổ thông là chưa đủ:** `ConstraintLayout` vẫn giữ **15–16 View con** mỗi thẻ và chạy bộ giải ràng buộc trên Main Thread; `PrecomputedTextCompat` vẫn để Main Thread gánh `LineBreaker` và `TextView.onMeasure()`; tối ưu mạng không xóa được gốc rễ nghẽn dựng hình.

---

## SLIDE 2: GIẢI PHÁP TỔNG THỂ — KIẾN TRÚC KHỐI NỘI DUNG PHẲNG THỐNG NHẤT

> **Gợi ý bố cục:** Khẩu hiệu kiến trúc trên cùng → Sơ đồ đường ống 5 tầng đặt chính giữa slide → 2 thẻ đối xứng ở đáy tách bạch Đường Đọc (0 `WebView`) và Đường Soạn thảo (1 `WebView Pool`).

### Nội dung trên Slide
* **Tư tưởng chủ đạo — Đẩy toàn bộ tính toán ra Worker Thread, để Main Thread chỉ chạy $O(1)$:**
  * Thay vì vá rời rạc từng màn hình, toàn bộ luồng đọc của `SocialApp` (`Feed`, `Search`, `Profile`, `PostDetail`, `Comments`) được tái cấu trúc về **một mô hình dữ liệu thống nhất**: danh sách bất biến các **Khối nội dung phẳng (`List<ContentBlock>`)** hiển thị trên `RecyclerView` ảo hóa.
  * **Worker Threads** gánh trọn các công đoạn nặng: phân tích HTML sang AST, định hình chữ tiếng Việt (`StaticLayout`), tính trước tọa độ bố cục (`MeasuredSpec`), tính sai khác danh sách (*Myers Diff*) và giải mã trước ảnh.
  * **Main Thread** chỉ đọc thông số đã tính sẵn (`onMeasure()` chạy trong thời gian hằng số $O(1)$) và phát lại danh sách lệnh vẽ `RenderNode` xuống `RenderThread`/GPU.

```diagram
```

* **Phân tách ranh giới `WebView` rạch ròi:**
  * **Đường Đọc (`Feed`, `PostDetail`, `Comments`):** 100% Native Block `RecyclerView` — **tháo bỏ hoàn toàn `WebView` và `NestedScrollView`**.
  * **Đường Soạn thảo WYSIWYG (`ComposeActivity`):** Cô lập duy nhất **1 `WebView Pool`** làm ấm sẵn ngoài Activity, có kiểm soát giải phóng RAM.
* **Nền tảng kỹ thuật chính thức:** Tích hợp đồng bộ 5 kỹ thuật thực chiến đã được chứng minh quy mô lớn (*Meta Litho & TextLayoutBuilder, Telegram, Notion, Google Jetpack, Tencent VasSonic*) bằng Java 11 thuần trên Android.

---

## SLIDE 3: CƠ CHẾ LÕI 1 — TỐI ƯU DANH SÁCH & THẺ HIỂN THỊ

> **Gợi ý bố cục:** Chia 3 cột dọc song song tương ứng 3 mắt xích của luồng Feed & Bình luận: *(1) Cây 19 View → 1 Custom View + `RenderNode` | (2) Worker `StaticLayout` + Resize Guard | (3) Myers Diff + Bậc thang Làm ấm `L1 → L2 → L3`*.

### Nội dung trên Slide
1. **Phẳng hóa View 1 lượt & Cache DisplayList (`RenderNode`):**
   * Gộp toàn bộ **17–19 View lồng sâu** thành **1 Custom `View` phẳng duy nhất (0 View con)**, đo kích thước trong **$O(1)$** ($< 0{,}1\text{ ms}$) từ tọa độ `Rect` tính sẵn trên luồng nền.
   * Ghi chữ và đường kẻ tĩnh **1 lần** vào `android.graphics.RenderNode` (API 29+, tự rơi về vẽ `Canvas` trực tiếp trên API 24–28), tách riêng khỏi hiệu ứng chạm `RippleDrawable` để hoạt ảnh 60/120 Hz không ép Main Thread ghi lại toàn bộ lệnh vẽ.
   * Bắt sự kiện chạm chính xác bằng kiểm tra tọa độ `Rect` ($\ge 48\text{ dp}$) và bảo toàn đầy đủ trợ năng TalkBack/UIAutomator thông qua `ExploreByTouchHelper`.
2. **Định hình chữ tiếng Việt ngoài Main Thread (`StaticLayout` Cache):**
   * Chuyển toàn bộ bước định hình dấu thanh tiếng Việt của HarfBuzz/Minikin sang Worker Thread qua `StaticLayout.Builder` kết hợp `TextPaint` bất biến an toàn đa luồng.
   * Lưu bộ đệm LRU theo khóa 5 thành phần `(blockId, contentHash, availableWidthPx, fontScale, styleId)`, tích hợp **Resize Guard** tự đo lại đúng 1 lần khi xoay màn hình, đồng thời hỗ trợ `FontScaleConverter` phi tuyến (Android 14+) và chống cắt dấu thanh hoa (`Ế`, `Ộ`, `Ầ`) qua API 28+/35+.
3. **Cập nhật tăng tiến Myers (`AsyncListDiffer`) & Chuỗi làm ấm 3 tầng (`L1 → L2 → L3`):**
   * Thay `notifyDataSetChanged()` bằng thuật toán **Myers $O(N + D^2)$** (không gian tuyến tính $O(N)$) chạy ở nền kèm cập nhật cục bộ qua `getChangePayload` (*Partial Bind* — đổi điểm vote mà không nạp lại ảnh).
   * Kết hợp chuỗi làm ấm 3 tầng: **L1** (AST + `StaticLayout` Cache) → **L2** (`Glide.preload` đồng bộ `EngineKey` với `.centerCrop()`/`.circleCrop()`) → **L3** (chia sẻ `UnifiedBlockViewPool` giữa các tab và tạo sẵn 1–2 ViewHolder mỗi nhịp rảnh qua `IdleHandler`, tự xả khi `onTrimMemory()`).

---

## SLIDE 4: CƠ CHẾ LÕI 2 — LOẠI BỎ & CÔ LẬP `WebView`

> **Gợi ý bố cục:** Chia 2 nửa đối xứng Trái / Phải: *Nửa Trái* so sánh `NestedScrollView + WebView` (dàn cả 40 đoạn) vs. `HtmlBlockAstParser → RecyclerView` (chỉ vẽ 4–5 khối) | *Nửa Phải* vẽ sơ đồ vòng đời 4 bước của `EditorWebViewPool`.

### Nội dung trên Slide
* **1. Ảo hóa Tài liệu HTML theo Khối (*AST-to-Block* cho `PostDetailActivity`):**
  * Vì nội dung bài viết đã tắt JavaScript và chỉ sử dụng tập thẻ biên tập xác định, hệ thống dùng **Streaming Tag-Stack Parser chạy tuyến tính $O(N)$** trên Worker Thread (theo chuẩn WHATWG HTML5, **không dùng Regex** để triệt tiêu nguy cơ treo CPU do ReDoS $O(2^N)$ và không cần thư viện ngoài).
  * Tách thẻ cấp khối (`<h2>`, `<p>`, `<blockquote>`, `<img>`, `<pre>`, `<table>`) thành các `ContentBlock` phẳng độc lập; gộp thẻ nội dòng (`<b>`, `<i>`, `<a>`) thành `SpannableStringBuilder` với cơ chế bắt chạm siêu liên kết $O(1)$ qua `StaticLayout` (mở bằng `CustomTabsIntent`), đồng thời giữ văn bản thuần làm *graceful fallback* cho thẻ lạ.
  * **Khôi phục ảo hóa khung nhìn:** Dù bài viết dài 40 đoạn, `RecyclerView` chỉ gắn và vẽ **~4–5 khối đang nằm trên màn hình** → xóa bỏ chớp trắng **200–500 ms**, cắt bỏ **~80–220+ MB RAM (PSS)** đa tiến trình của Chromium và loại bỏ `Html.fromHtml()` đồng bộ khi bấm kiểm chứng Fact-Check.
* **2. `EditorWebViewPool` chống rò rỉ bộ nhớ (cô lập cho `ComposeActivity`):**
  * Màn hình soạn thảo cần trình soạn WYSIWYG JavaScript (`editor.html`) nên giữ **duy nhất 1 `WebView`** được làm ấm sẵn sau khung hình đầu tiên bằng `MutableContextWrapper(applicationContext)`.
  * Mở màn hình chỉ hoán đổi Context (`applicationContext → ComposeActivity`); khi đóng áp dụng **5 chốt chống rò rỉ Activity** trong `onDestroy()`: xóa nháp (`setHtml('')`), gỡ khỏi `FrameLayout`, xóa delegate trên `WebAppInterfaceProxy` (đưa callback `JavaBridge` về `Main Looper`), giải phóng focus bàn phím IME và trả Context về `applicationContext`.
  * **Thích ứng Android 14–16 (`targetSdk 36`):** Do `TRIM_MEMORY_RUNNING_LOW` ngừng kích hoạt từ API 34, pool tự hủy giải phóng RAM qua **`TRIM_MEMORY_UI_HIDDEN` / `TRIM_MEMORY_BACKGROUND`** và phục hồi tiến trình renderer qua `onRenderProcessGone()`.

---

## SLIDE 5: KẾT QUẢ CẢI THIỆN HIỆU NĂNG THỰC TẾ TRƯỚC & SAU TRÊN `SocialApp`

> **Gợi ý bố cục:** Thanh tóm tắt 3 con số bứt phá trên cùng (**-75,3% giật Feed • -54,2% thời gian mở bài • -45,1 MB RAM**) → Bảng kết quả thực đo Trước & Sau tập trung hoàn toàn vào hiệu năng thực tế → 2 hộp chốt ở đáy *(Trái: Phát hiện thực nghiệm & Điều chỉnh kiến trúc | Phải: Đánh đổi & Phạm vi áp dụng)*.

### Nội dung trên Slide
* **Kết quả đo hiệu năng thực tế Trước (`before.apk` — bản gốc) và Sau (`after.apk` — Kiến trúc Khối phẳng) trên `SocialApp`** *(Pixel 6 Pro Emulator sạch, Android 13 / API 33, 60 Hz, RAM 3 GB, dữ liệu giả lập cố định `FakeDataSource`, trung vị 5 lượt độc lập qua `am start -W`, `gfxinfo framestats` và `meminfo`)*:

| Chỉ số hiệu năng thực tế trên `SocialApp` | Trước khi áp dụng | Sau khi áp dụng | Cải thiện thực đo |
| :--- | :--- | :--- | :--- |
| **Tỷ lệ giật khung hình khi cuộn Feed (`Janky frames`)** | `4,05%` *(TB 4,77%)* | `1,00%` *(TB 1,19%)* | **Giảm 75,3%** *(99% khung mượt)* |
| **Độ trễ vẽ khung hình cuộn Feed (`gfxinfo P95`)** | `29,0 ms` *(TB 30,6 ms)* | `20,0 ms` *(TB 19,6 ms)* | **Giảm 31,0%** *(về 17 ms ổn định)* |
| **Thời gian CPU Main Thread cuộn Feed (`UI CPU P95`)** | `6,27 ms` *(đỉnh 15,95 ms)* | `4,34 ms` *(TB 4,21 ms)* | **Giảm 30,8%** *(TB -48,3%, đỉnh -72,8%)* |
| **Thời gian mở trang đọc bài (`PostDetailActivity`)** | `683 ms` *(TB 747 ms)* | `313 ms` *(TB 319 ms)* | **Nhanh hơn 54,2%** *(gấp 2,2×)* |
| **RAM sử dụng tại trang đọc bài (`PostDetail` PSS)** | `113,49 MB` (`1 WebView`) | `68,37 MB` (`0 WebView`) | **Giảm 45,12 MB (-39,8%)** |
| **Tỷ lệ giật khi cuộn bài viết (`PostDetail` Janky)** | `6,72%` | `2,34%` | **Giảm 65,2%** tỷ lệ giật |
| **Cuộn danh sách Bình luận (`Comments` P95 • Janky)** | `18,0 ms` • `3,26%` | `17,0 ms` • `2,89%` | **-5,6% P95** • **-11,3% jank** |
| **Tồn đọng `ComposeActivity` sau 5 vòng mở/đóng + GC** | `5 WebView` • `6 Activity` | `1 WebView` (`0` khi trim) | **Giảm 80% WebView**, không tích lũy |

* **Cơ sở tạo ra bước nhảy hiệu năng & Phát hiện thực nghiệm quan trọng:**
  * Mức giảm trễ và RAM trên đạt được trực tiếp nhờ phẳng hóa thẻ danh sách (`19 → 1 View` Feed, `17 → 1 View` Bình luận, giảm `42–46%` bộ nhớ `RenderNode`), thay `WebView` đọc bài bằng `RecyclerView` khối gốc, và đã kiểm chứng qua **102 / 102 unit test PASS**.
  * **Tinh chỉnh kiến trúc từ thực đo:** Khi thử làm ấm sớm `EditorWebViewPool` ngay ở `HomeActivity`, mở `ComposeActivity` lần đầu nhanh hơn **42,3%** (`591 → 341 ms`), nhưng kéo Chromium vào Đường Đọc gây tốn thêm **+34 MB RAM**. Chuyển sang **tạo lười theo nhu cầu (*lazy pool*)** giúp bảo toàn trọn mức giảm **-45,12 MB** khi đọc bài, vẫn tái sử dụng duy nhất `1 WebView` cho soạn thảo và tự hủy sạch về `0 WebView` khi nhận `onTrimMemory()`.
* **Đánh đổi & Ranh giới áp dụng:**
  * Đánh đổi chi phí bảo trì Custom `View` phẳng (tự xử lý `Rect` chạm, TalkBack `ExploreByTouchHelper`, Sáng/Tối) và quản trị RAM cache để đạt tốc độ mở bài gấp **2,2×** và giảm **75,3%** giật cuộn Feed.
  * Áp dụng tập trung cho đường nóng hiệu năng (*Feed, Comments, PostDetail*); không thay `WebView` cho trang web chạy JavaScript/`<iframe>` động.
