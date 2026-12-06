# BÁO CÁO NGHIÊN CỨU & THIẾT KẾ KIẾN TRÚC TỐI ƯU TẢI HIỂN THỊ ANDROID
## Trụ cột 4.1: Kiến trúc Dựng hình Khối Phẳng Ngoài Luồng Chính (*Unified Block-Based Off-Main-Thread & Single-Pass Rendering Architecture*) cho Ứng dụng `SocialApp`

> **Phạm vi báo cáo:** Phân tích bài toán, đề xuất giải pháp tổng thể và đi sâu cơ chế kỹ thuật cho 5 kỹ thuật thành phần (`4.1.1` – `4.1.5`) thuộc Tầng 4 (*Runtime & Rendering Load*) trên dự án `SocialApp` (`appAndroidDetectOoc` — Single-module Java 11, AGP 8.9.1, `minSdk 24`, `compileSdk`/`targetSdk 36`, XML Views + `RecyclerView`, Glide 4.16.0, Retrofit/OkHttp).  
> **Phụ lục dữ liệu khảo sát chi tiết (20 tiêu chí chuẩn hóa):** [android_loading_paradigms/report.md](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/android_loading_paradigms/report.md) (tổng hợp từ 5 tệp JSON đã qua kiểm định 100% độ phủ trường bởi `validate_json.py`).

---

## DANH MỤC TỪ VIẾT TẮT, THUẬT NGỮ KỸ THUẬT VÀ KÝ HIỆU

### 1. Chú thích từ viết tắt và thuật ngữ kỹ thuật

| Thuật ngữ / Viết tắt | Tên đầy đủ & Giải thích ngắn gọn |
| :--- | :--- |
| **AOSP** | *Android Open Source Project* — mã nguồn mở nền tảng hệ điều hành Android gốc do Google phát triển. |
| **API / `minSdk` / `targetSdk`** | Giao diện lập trình ứng dụng; mức API thấp nhất hỗ trợ (`minSdk 24` = Android 7.0) và mức API mục tiêu (`targetSdk 36` = Android 16). |
| **AST** | *Abstract Syntax Tree* — cây cú pháp trừu tượng biểu diễn cấu trúc phân cấp các thẻ HTML sau bước phân tích cú pháp. |
| **BiDi** | *Bidirectional Text* — thuật toán xử lý văn bản hai chiều theo chuẩn Unicode UAX #9. |
| **CLS** | *Cumulative Layout Shift* — hiện tượng xô lệch/nhảy bố cục ngoài ý muốn khi ảnh hoặc nội dung tải xong muộn. |
| **DisplayList / `RenderNode`** | Danh sách lệnh vẽ 2D đã ghi sẵn trong hệ thống đồ họa HWUI của Android (mở công khai API `RenderNode` từ API 29) giúp GPU phát lại mà không cần Main Thread ghi lại từ đầu. |
| **DOM / CSSOM** | *Document / CSS Object Model* — cây đối tượng tài liệu HTML và kiểu dáng CSS nội bộ bên trong nhân trình duyệt Chromium (`WebView`). |
| **FBO** | *Framebuffer Object* — bộ đệm khung hình ngoài màn hình (*offscreen*) cấp phát trên bộ nhớ GPU cho lớp đồ họa trung gian (*compositing layer*). |
| **GC / Stop-the-World** | *Garbage Collection* — cơ chế thu gom rác tự động của ART; pha tạm dừng ngắn luồng ứng dụng khi gom rác dễ gây rớt khung hình. |
| **GPOS / GSUB** | Hai bảng định vị (*Glyph Positioning* — căn chỉnh dấu thanh chồng tiếng Việt `mark`/`mkmk`) và thay thế ký tự (*Glyph Substitution*) trong phông chữ OpenType. |
| **HWUI / Skia** | Tầng tăng tốc đồ họa 2D phần cứng của Android (`libhwui`) và thư viện lõi Skia biên dịch lệnh vẽ sang OpenGL ES / Vulkan. |
| **IPC** | *Inter-Process Communication* — giao tiếp liên tiến trình (giữa tiến trình chính `com.socialapp` và tiến trình renderer cách ly `SandboxedProcessService` của Chromium). |
| **Jank / Frozen Frame** | Khung hình chậm (vượt chu kỳ VSync 16,67 ms ở 60 Hz) và khung hình đóng băng (mất hơn 700 ms để hiển thị). |
| **JNI** | *Java Native Interface* — cầu nối cho phép mã Java/Kotlin gọi xuống thư viện C/C++ native của hệ thống (Minikin, HarfBuzz, ICU). |
| **LMK / LMKD** | *Low Memory Killer (Daemon)* — cơ chế hệ điều hành Android tự động chấm dứt tiến trình khi bộ nhớ RAM vật lý bị thiếu hụt. |
| **LRU** | *Least Recently Used* — chính sách bộ nhớ đệm loại bỏ phần tử ít được sử dụng gần đây nhất khi đạt trần dung lượng. |
| **Minikin / HarfBuzz / ICU** | Bộ ba thư viện C++ lõi của Android đảm nhiệm chọn phông chữ dự phòng, định hình glyph/dấu thanh tiếng Việt (HarfBuzz) và phân đoạn/ngắt dòng Unicode (ICU). |
| **NFA / ReDoS** | *Regular Expression Denial of Service* — lỗi bộ máy Regex quay lui (*backtracking*) rơi vào độ phức tạp hàm mũ gây treo CPU trên chuỗi HTML dị dạng. |
| **OOM** | *Out-Of-Memory* — lỗi cạn kiệt bộ nhớ khiến ứng dụng bị văng đột ngột. |
| **P50 / P95 / P99** | Các phân vị thống kê (50% trung vị, 95% và 99% đuôi chậm — phản ánh trải nghiệm khung hình/độ trễ tệ nhất của người dùng). |
| **PSS** | *Proportional Set Size* — dung lượng RAM thực tế một tiến trình chiếm dụng (bộ nhớ riêng cộng phần chia theo tỷ lệ của bộ nhớ dùng chung). |
| **TTID / TTFD** | *Time to Initial Display* (thời gian vẽ khung hình đầu tiên) và *Time to Full Display* (thời gian hiển thị hoàn chỉnh nội dung chính). |
| **VSync** | *Vertical Synchronization* — xung nhịp đồng bộ dọc của màn hình điều phối `Choreographer` dựng từng khung hình mới. |
| **WYSIWYG** | *What You See Is What You Get* — trình soạn thảo trực quan hiển thị định dạng ngay trong lúc nhập liệu (`editor.html`). |

### 2. Chú thích ký hiệu toán học và độ phức tạp thuật toán

| Ký hiệu | Ý nghĩa trong báo cáo |
| :--- | :--- |
| **$f$** | Tần số làm tươi màn hình (đơn vị Hz; phổ biến 60 Hz, 90 Hz, 120 Hz). |
| **$T_{\text{VSync}}$** | Ngân sách thời gian tối đa cho một khung hình: $T_{\text{VSync}} = \frac{1000}{f}$ (ms). |
| **$T_{\text{Main}},\; T_{\text{Render/GPU}}$** | Thời gian xử lý của Main Thread và tổng thời gian đồng bộ/raster hóa của `RenderThread`/GPU trên một khung hình (ms). |
| **$O(1),\; O(K),\; O(N)$** | Độ phức tạp hằng số (độc lập kích thước đầu vào) và tuyến tính theo số phần tử cố định trong thẻ $K$ hoặc độ dài chuỗi/danh sách $N$. |
| **$O(2^D)$** | Độ phức tạp hàm mũ theo độ sâu lồng nhau $D$ (xảy ra khi lồng $D$ tầng `LinearLayout` có `layout_weight` hoặc quay lui Regex NFA). |
| **$O(N + D^2),\; O(M^2)$** | Độ phức tạp thuật toán sai khác Myers với $N = \text{len}(\text{old}) + \text{len}(\text{new})$, $D$ là khoảng cách chỉnh sửa (*edit distance*) và $M$ là số phần tử không khớp trong lượt dò di chuyển. |
| **$W_{\text{avail}}$** | Chiều rộng khả dụng tính bằng pixel dành cho khung chữ sau khi trừ lề và các phần tử cạnh bên (ảnh thumbnail, avatar, thụt lề). |
| **$\text{depth}$** | Bậc phân cấp thụt lề của bình luận trong chuỗi phản hồi ($\text{depth} \in \{0, 1, 2\}$). |
| **$L_1,\; L_2,\; L_3$** | Ba tầng làm ấm theo độ sâu chuẩn bị: $L_1$ (Dữ liệu + AST + `StaticLayout`), $L_2$ (Ảnh giải mã sẵn trong Glide), $L_3$ (`ViewHolder` dựng sẵn trong Pool). |
| **$N \ge 30$** | Số lượt chạy lặp tối thiểu cho mỗi nhánh trong thực nghiệm so sánh A/B nhằm đảm bảo ý nghĩa thống kê. |

---

## PHẦN 1: ĐẶT VẤN ĐỀ — PHÂN TÍCH NÚT THẮT THỰC TẾ

### 1.1. Ràng buộc vật lý của đường ống dựng hình Android & Đường găng Main Thread

Trong kiến trúc đồ họa Android, mọi khung hình giao diện đều chịu ràng buộc thời gian thực nghiêm ngặt bởi nhịp đồng bộ dọc **VSync** với chu kỳ:

$$T_{\text{VSync}} = \frac{1000}{f}\text{ ms}$$

Cụ thể, toàn bộ công việc chuẩn bị và dựng một khung hình phải hoàn tất trong **16,67 ms** (màn hình 60 Hz), **11,11 ms** (90 Hz) hoặc chỉ **8,33 ms** (120 Hz). Dưới sự điều phối của `Choreographer`, quy trình dựng khung hình được phân chia thành hai giai đoạn chính:
1. **Main Thread (UI Thread):** Xử lý sự kiện chạm (`Input`), cập nhật hoạt ảnh (`Animation`), và duyệt cây giao diện qua 3 pha `Measure → Layout → Draw` để ghi nhận danh sách lệnh vẽ (*DisplayList* / `RenderNode`). Vì cây `View` Android là trạng thái chia sẻ có thể thay đổi (*mutable shared state*), Android bắt buộc toàn bộ thao tác lên cây `View` phải diễn ra đơn luồng trên Main Thread.
2. **`RenderThread` (HWUI/Skia) & GPU:** Đồng bộ danh sách lệnh vẽ, biên dịch sang OpenGL ES/Vulkan và tô pixel thực tế (*Rasterization*) lên bộ đệm màn hình.

Điều kiện để ứng dụng không xảy ra hiện tượng rớt khung hình (*jank* / *frozen frames*) là:

$$T_{\text{Main}} + T_{\text{Render/GPU}} \le T_{\text{VSync}}$$

Đồng thời, Main Thread không được bị chặn chờ đồng bộ tác vụ I/O, không bị đình trệ do Garbage Collection (*Stop-the-World*) từ việc cấp phát hàng loạt đối tượng ngắn hạn, và không bị chiếm dụng bởi khởi tạo thư viện native nặng. Trên thực tế, ngay cả khi dữ liệu API đã nằm sẵn trong RAM nhờ cơ chế tải trước (*Prefetching*), ứng dụng vẫn có thể khựng nặng nếu nút thắt nằm ngay trên đường găng dựng hình của Main Thread.

---

### 1.2. Bốn nút thắt định lượng trực tiếp trên mã nguồn `SocialApp`

Qua kiểm toán trực tiếp mã nguồn thực tế của `SocialApp`, bốn nút thắt cốt lõi trên đường găng hiển thị (*hot paths*) được xác định như sau:

#### Nút thắt 1 — Bùng nổ cây `ViewGroup` lồng sâu & Hiện tượng đo lặp $O(2^D)$
Trong AOSP `LinearLayout.measureVertical()` / `measureHorizontal()`, bất kỳ phần tử con nào dùng `layout_weight > 0` đều kích hoạt chu trình **đo 2 lượt (*double taxation*)** (lượt 1 đo kích thước tự nhiên để tính phần dư, lượt 2 chia phần dư theo trọng số rồi đo lại). Khi lồng $D$ tầng `LinearLayout` có `weight`, số lượt gọi `onMeasure()` cho các nút lá tăng theo hàm mũ $O(2^D)$:
* Trên luồng bảng tin ([PostCardView.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/core/ui/PostCardView.java) + [view_post_card.xml](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/res/layout/view_post_card.xml)), mỗi thẻ bài viết inflate thành **19 đối tượng `View`/`ViewGroup`** trải sâu **5–6 tầng**, bao gồm **3 `MaterialCardView`** và **3 `LinearLayout` có `layout_weight="1"`**, đồng thời gọi `DateTimeUtils.formatRelativeTime()` (cấp phát `SimpleDateFormat`) ngay trên Main Thread trong `onBindViewHolder()`.
* Trên luồng bình luận ([CommentsAdapter.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/comments/CommentsAdapter.java) + [item_comment.xml](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/res/layout/item_comment.xml)), mỗi dòng bình luận inflate **17 đối tượng `View`/`ViewGroup`**, trong đó một cột dọc có `layout_weight="1"` lại bọc một hàng tiêu đề ngang có phần tử đệm `layout_weight="1"` (tạo $2 \times 2 = 4$ lượt đo cho các nút lá), cộng thêm một `comment_replies_container` trạng thái `GONE` không sử dụng.

#### Nút thắt 2 — Định hình văn bản tiếng Việt (*Text Shaping*) đồng bộ trên Main Thread
Mỗi khi `TextView.setText()` và `TextView.onMeasure()` chạy trên Main Thread cho tiêu đề tiếng Việt `17,5sp` font `serif` đậm (tối đa 3 dòng) hoặc bình luận phân cấp (`depth 0..2`), Android phải vượt cầu JNI xuống lớp C++ **Minikin + ICU + HarfBuzz** để phân tách hướng đọc BiDi, tra cứu bảng OpenType `GSUB`/`GPOS` (`mark`/`mkmk`) định vị các dấu thanh ghép tiếng Việt (`ế`, `ở`, `ằ`, `ữ`), tính kerning và chạy thuật toán ngắt dòng. Theo số liệu đo từ đội ngũ Android UI của Google, chỉ riêng việc đo một khối văn bản phức tạp ~80 từ (~520 ký tự) trên máy tầm trung đã tiêu tốn **~15,6 ms** — gần như đốt cạn toàn bộ ngân sách 16,67 ms của một khung hình 60 Hz — và chiếm **50–75%** tổng thời gian bind mỗi thẻ.

#### Nút thắt 3 — Gánh nặng khởi tạo Chromium `WebView` & Phá vỡ ảo hóa trong `NestedScrollView`
* Tại màn hình đọc chi tiết bài viết ([PostDetailActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/post/PostDetailActivity.java#L157-L274) và [activity_post_detail.xml](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/res/layout/activity_post_detail.xml)), dù JavaScript đã tắt hoàn toàn (`setJavaScriptEnabled(false)`), việc nhúng `<WebView android:layout_height="wrap_content">` để hiển thị HTML tĩnh vẫn kích hoạt toàn bộ tiến trình khởi động Chromium (`WebViewFactory.getProvider()`, nạp `libwebviewchromium.so`, khởi chạy tiến trình cách ly `SandboxedProcessService`), chặn Main Thread **200–500 ms** (gây chớp trắng nội dung) và chiếm tổng cộng **~80–220+ MB PSS** (gồm ~30–70 MB ở tiến trình chủ và ~50–150+ MB ở tiến trình renderer). Nghiêm trọng hơn, đặt `WebView(wrap_content)` trong `NestedScrollView` truyền `MeasureSpec.UNSPECIFIED`, **triệt tiêu hoàn toàn cơ chế cắt khung nhìn (*viewport culling*)** của Chromium và buộc Blink phải dàn trang toàn bộ bài viết dài cùng lúc. Ngoài ra, nút Fact-Check (dòng 122) còn gọi `Html.fromHtml()` chạy bộ phân tích TagSoup đồng bộ ngay trên Main Thread.
* Tại màn hình soạn thảo bài viết ([ComposeActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/compose/ComposeActivity.java) và [activity_compose.xml](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/res/layout/activity_compose.xml)), bộ gõ WYSIWYG [editor.html](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/assets/editor/editor.html) cần JavaScript nên bắt buộc giữ `WebView`, nhưng hiện đang được inflate đồng bộ trong `onCreate()` (gây khựng 200–500+ ms mỗi lần mở) và không có cơ chế giải phóng vòng đời `onResume()`/`onPause()`/`onDestroy()`.

#### Nút thắt 4 — Cập nhật danh sách toàn phần (`notifyDataSetChanged`) & Thiếu làm ấm đa tầng
Cả [FeedAdapter.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/feed/FeedAdapter.java#L38) và [CommentsAdapter.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/comments/CommentsAdapter.java#L55) hiện gọi `notifyDataSetChanged()`, buộc `RecyclerView` hủy toàn bộ trạng thái bind hiện hữu, đo và vẽ lại mọi thẻ trên màn hình ngay cả khi chỉ nối thêm 10 bài phân trang hoặc đổi 1 con số điểm vote. Đồng thời, `FeedFragment`, `SearchFragment`, `ProfileFragment` và `ProfileActivity` tạo các `RecyclerView` tách biệt mà không chia sẻ `RecycledViewPool` hay chuẩn bị trước văn bản/ảnh ở nền.

---

### 1.3. Vì sao các biện pháp tối ưu phổ thông là chưa đủ?

| Biện pháp phổ thông | Giới hạn bản chất chưa xử lý được |
| :--- | :--- |
| **Chuyển sang `ConstraintLayout`** | Loại được độ sâu $2^D$ của `LinearLayout`, nhưng mỗi thẻ vẫn giữ **15–16 đối tượng `View` thật** (10 thẻ = 160 View trong Heap), vẫn phải inflate XML qua reflection, chạy bộ giải Cassowary và gọi `measure → layout → draw` tuần tự trên Main Thread. |
| **Chỉ dùng `PrecomputedTextCompat`** | Chỉ tính trước phần `MeasuredText` không phụ thuộc chiều rộng; khi bind vào `TextView`, Main Thread vẫn phải chạy `LineBreaker`, cấp phát `StaticLayout` và gánh toàn bộ bộ máy trạng thái nặng nề của `TextView`. |
| **Chỉ dựa vào `LayoutCache` mặc định của AOSP Minikin** | Bộ đệm nội bộ của Minikin (`kMaxEntries = 5000`, giới hạn chuỗi $\le 128$ ký tự) chỉ lưu từng mảnh từ ngắn chứ không lưu ngắt dòng cả đoạn văn, không bỏ được chi phí qua cầu JNI và nhanh chóng bị đào thải trên bảng tin đa dạng. |
| **Chỉ dùng `WebViewCompat.startUpWebView()` cho trang đọc bài** | Chỉ đẩy sớm thời điểm khởi động Chromium, không xóa bỏ được gánh nặng **~80–220+ MB PSS đa tiến trình** và không sửa được lỗi mất ảo hóa của `WebView(wrap_content)` trong `NestedScrollView`. |
| **Chỉ tối ưu mạng / Prefetching (Tầng 3)** | Chỉ dịch chuyển thời điểm dữ liệu JSON về tới RAM; ngay khi đạt `FULL_HIT` (0 ms mạng), toàn bộ nút thắt inflate 19 View, shaping HarfBuzz và dựng `WebView` vẫn bùng nổ trên Main Thread. |

---

## PHẦN 2: TRÌNH BÀY CÁCH GIẢI QUYẾT TỔNG THỂ

### 2.1. Tư tưởng kiến trúc: Hợp nhất khung View theo Khối phẳng (*Unified Block-Based Architecture*)

Thay vì vá rời rạc từng màn hình, giải pháp tổng thể **tái cấu trúc toàn bộ luồng đọc của `SocialApp` (`Feed`, `Search`, `Profile`, `PostDetail`, `Comments`) về một kiến trúc dữ liệu và dựng hình duy nhất**:
1. **Thống nhất mô hình dữ liệu:** Mọi màn hình đọc nội dung đều được biểu diễn thành một danh sách bất biến các **Khối nội dung nguyên tử (`List<ContentBlock>`)** hiển thị trên một `RecyclerView` ảo hóa (`UnifiedBlockAdapter`).
2. **Dịch chuyển tính toán nặng khỏi Main Thread:** Toàn bộ quá trình phân tích HTML sang AST (`HtmlBlockAstParser`), định hình chữ tiếng Việt (`StaticLayout.Builder`), tính tọa độ khung hình chữ nhật (`MeasuredCardSpec`/`MeasuredCommentSpec`) và tính sai khác danh sách (*Myers' Diff*) được thực thi trên Worker Thread. Main Thread chỉ nhận kết quả đã tính sẵn để thực hiện `onMeasure()` trong $O(1)$ và phát lại `RenderNode` trong `onDraw()`.
3. **Phân tách ranh giới `WebView` rõ ràng:** Tháo bỏ hoàn toàn `WebView` + `NestedScrollView` khỏi luồng đọc bài viết (`PostDetailActivity`); cô lập `WebView` duy nhất cho trình soạn thảo WYSIWYG (`ComposeActivity`) thông qua một **Singleton Pool làm ấm sẵn có hoán đổi ngữ cảnh an toàn (`EditorWebViewPool`)**.

---

### 2.2. Sơ đồ kiến trúc đường ống tổng thể

```mermaid
flowchart LR
    subgraph DATA["Tầng Dữ liệu & Tải trước (Tầng 3)"]
        R["Repository / PrefetchManager"]
    end

    subgraph WORKER["Worker Threads (Ngoài Main Thread)"]
        AST["4.1.3 HtmlBlockAstParser (O(N) Tag-Stack)"]
        TXT["4.1.2 BlockPrecomputer + StaticLayout.Builder"]
        DIFF["4.1.4 AsyncListDiffer (Myers O(N+D^2))"]
        L2["4.1.4 Glide.preload (L2 Bitmap Cache)"]
    end

    subgraph CACHE["Bộ nhớ đệm & Pool có quản trị onTrimMemory"]
        L1["L1 BlockLayoutCache (5-field Key LRU)"]
        L3["L3 UnifiedBlockViewPool + IdleHandler"]
        WVP["4.1.5 EditorWebViewPool (MutableContextWrapper)"]
    end

    subgraph MAIN["Main Thread (VSync <= 16.67ms / 8.33ms)"]
        V["4.1.1 SinglePass*View (0 View con, O(1) Measure)"]
        RN["RenderNode Static DisplayList + Dynamic Ripple/Image"]
        COMP["ComposeActivity (Attach EditorWebView ~15ms)"]
    end

    subgraph GPU["RenderThread (HWUI/Skia) & GPU"]
        RAST["Replay SkiaDisplayList & Rasterize"]
    end

    R --> AST
    R --> TXT
    R --> L2
    AST --> TXT
    TXT --> L1
    R --> DIFF
    L1 --> V
    L2 --> V
    L3 --> V
    DIFF --> V
    V --> RN
    RN --> RAST
    WVP --> COMP
```

---

### 2.3. Tách bạch ranh giới: 5 Kỹ thuật chính thức vs. Thiết kế tích hợp trên `SocialApp`

Cần phân biệt minh bạch hai lớp kiến thức trong báo cáo:
* **5 kỹ thuật thành phần (`4.1.1` → `4.1.5`) đều là kỹ thuật CHÍNH THỨC của ngành Android**, có tiền lệ công nghiệp ở quy mô hàng trăm triệu–hàng tỷ người dùng (Meta, Google, Telegram, Notion, Tencent), dựa trên API công khai của AOSP/Jetpack và các công trình học thuật được bình duyệt.
* **Kiến trúc hợp nhất ("Trụ cột 4.1")** và tên các lớp cài đặt nội bộ (`MeasuredCardSpec`, `BlockLayoutCache`, `BlockPrecomputer`, `BlockWarmupEngine`, `UnifiedBlockViewPool`, `HtmlBlockAstParser`, `EditorWebViewPool`) là **lớp thiết kế tích hợp hệ thống** tổ chức 5 kỹ thuật chính thức đó thành một dây chuyền đồng bộ cho `SocialApp`.

Bảng tổng hợp 5 kỹ thuật thành phần theo quy ước chuẩn 6 cột:

| Tầng tối ưu | Kỹ thuật & Nhóm (A/B) | Bài toán được giải quyết (Thực tế) | Cơ chế cốt lõi | Ứng dụng thực tế (trên project hiện tại) | Độ chín & Rủi ro |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **4. Runtime & Rendering Load** | **4.1.1. Single-Pass View Flattening & `RenderNode` DisplayList Caching**<br>*(Nhóm A)* | Thẻ Feed (19 View, 5–6 tầng) và Bình luận (17 View, $2^2$ lượt đo `weight`) gây nghẽn `measure/layout`, overdraw GPU và rác GC khi cuộn nhanh. | Thay cây `ViewGroup` bằng 1 Custom `View` phẳng (0 View con), `onMeasure()` $O(1)$ từ `MeasuredCardSpec`, tách lớp tĩnh vào `android.graphics.RenderNode` (API 29+), `Rect` hit-testing và `ExploreByTouchHelper`. | Thay [PostCardView.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/core/ui/PostCardView.java) / [view_post_card.xml](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/res/layout/view_post_card.xml) và [item_comment.xml](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/res/layout/item_comment.xml) trên Feed, Search, Profile, Comments. | **Production-proven** *(Big-tech: Telegram, Meta Litho, Fabric)*<br>Mất tiện ích XML preview; đòi hỏi cài chặt `Drawable.Callback`, hủy Glide target và đồng bộ TalkBack/UIAutomator. |
| **4. Runtime & Rendering Load** | **4.1.2. Off-Main-Thread Text Shaping & Width-Keyed `StaticLayout` Cache**<br>*(Nhóm A)* | Định hình dấu thanh ghép tiếng Việt (Minikin/HarfBuzz) và ngắt dòng chiếm 50–75% thời gian bind trên Main Thread. | Dựng `StaticLayout.Builder` ngoài Main Thread với `TextPaint` bất biến, lưu `BlockLayoutCache` theo khóa 5 thành phần `(blockId, contentHash, widthPx, fontScale, styleId)` + *Resize Guard* trong `onMeasure()`. | Tiền tính toán tiêu đề Feed, thân bài chi tiết và bình luận phân cấp trong `BlockPrecomputer` + `BlockLayoutCache` + `TextPaintRegistry`. | **Production-proven** *(Meta TextLayoutBuilder, Instagram, Telegram, Google)*<br>Phải hỗ trợ `FontScaleConverter` phi tuyến (API 34+) và chống cắt dấu thanh tiếng Việt (API 28+/35+). |
| **4. Runtime & Rendering Load** | **4.1.3. AST-to-Block Document Virtualization (Thay `WebView`)**<br>*(Nhóm A)* | Mở `PostDetailActivity` bị khựng 200–500 ms, chớp trắng, tốn 80–220+ MB PSS và mất ảo hóa do `WebView(wrap_content)` trong `NestedScrollView`. | Dùng Streaming Tag-Stack Parser $O(N)$ (tránh Regex ReDoS) tách `contentHtml` thành các khối `ContentBlock` phẳng gắn `Spannable` nội dòng, hiển thị trên 1 `RecyclerView` chỉ dựng 4–5 khối trong khung nhìn. | Tháo bỏ `postDetailWebView`, `NestedScrollView` và `Html.fromHtml()` đồng bộ khỏi [PostDetailActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/post/PostDetailActivity.java) và [activity_post_detail.xml](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/res/layout/activity_post_detail.xml). | **Production-proven** *(Telegram Instant View, Notion, Markwon)*<br>Chỉ phủ tập thẻ HTML biên tập xác định (không chạy JS/`<iframe>`); cần *graceful fallback* giữ văn bản thuần cho thẻ lạ. |
| **4. Runtime & Rendering Load** | **4.1.4. Myers' Diff (`AsyncListDiffer`) & Multi-Tier Speculative Warming (`L1→L3`)**<br>*(Nhóm A)* | `notifyDataSetChanged()` ép vẽ lại cả màn hình khi phân trang/upvote; chuyển tab bị khựng do phải tạo ViewHolder và giải mã ảnh lại từ đầu. | Chạy thuật toán Myers $O(N+D^2)$ không gian $O(N)$ ở nền kèm *Partial Payload Bind*; kết hợp làm ấm 3 tầng: L1 (`BlockLayoutCache`) → L2 (`Glide.preload`) → L3 (`UnifiedBlockViewPool` + `IdleHandler`). | Thay `notifyDataSetChanged()` trong [FeedAdapter.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/feed/FeedAdapter.java) & [CommentsAdapter.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/comments/CommentsAdapter.java), dùng chung pool trên `HomeActivity`. | **Production-proven** *(Google Jetpack, Meta IGListKit, Airbnb Epoxy)*<br>Phải khớp `EngineKey` Glide ở L2, tránh leak Activity khi chia sẻ pool và giới hạn 1–2 ViewHolder/nhịp `IdleHandler`. |
| **4. Runtime & Rendering Load** | **4.1.5. Pre-warmed Singleton `EditorWebViewPool` với `MutableContextWrapper`**<br>*(Nhóm A)* | Mở màn hình soạn bài WYSIWYG `editor.html` bị trễ 200–500+ ms nạp Chromium; nếu giữ Singleton trực tiếp lại làm rò rỉ toàn bộ `ComposeActivity`. | Khởi tạo ấm sẵn 1 `WebView` bằng `MutableContextWrapper(applicationContext)` sau khung hình đầu tiên, bọc JS bridge qua `WebAppInterfaceProxy` có thể xóa delegate, hoán đổi Context khi mở/đóng và hủy khi thiếu RAM. | Thay `<WebView>` tĩnh trong [activity_compose.xml](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/res/layout/activity_compose.xml) bằng `<FrameLayout>`, tối ưu [ComposeActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/compose/ComposeActivity.java) & [WebAppInterface.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/compose/WebAppInterface.java). | **Production-proven** *(Tencent VasSonic, Meituan, ByteDance, Jetpack WebKit)*<br>Trên Android 14–16 (`targetSdk 36`), `TRIM_MEMORY_RUNNING_LOW` ngừng kích hoạt nên bắt buộc móc `TRIM_MEMORY_UI_HIDDEN`/`BACKGROUND` và `onRenderProcessGone()`. |

---

## PHẦN 3: ĐI SÂU VÀO CƠ CHẾ GIẢI QUYẾT CHI TIẾT (4.1.1 → 4.1.5)

### 3.1. Kỹ thuật 4.1.1 — Phẳng hóa View 1 lượt & Cache DisplayList với `RenderNode`

#### Cơ chế thuật toán & đường ống HWUI
1. **Nén độ phức tạp `onMeasure()` từ $O(2^D)$ xuống $O(1)$:** Thay vì duyệt cây `ViewGroup` đệ quy trên Main Thread, bộ giải hình học tuyến tính $O(K)$ trên Worker Thread (`BlockPrecomputer`) tính trước toàn bộ chiều cao chữ, tọa độ vẽ (`BlockRect`), đường cơ sở chữ (*baseline Y*) và vùng chạm mở rộng $\ge 48\text{ dp}$, đóng gói thành đối tượng bất biến `MeasuredCardSpec` / `MeasuredCommentSpec`. Khi Android gọi `onMeasure()`, View phẳng chỉ kiểm tra *Resize Guard* và gọi `setMeasuredDimension(width, spec.totalHeightPx)` trong thời gian hằng số ($< 0{,}1\text{ ms}$).
2. **Tách lớp tĩnh vào `android.graphics.RenderNode` (API 29+):** Dù mọi hardware-accelerated View đều có backing `RenderNode` ngầm, nếu vẽ chung chữ/đường kẻ tĩnh với hiệu ứng chạm `RippleDrawable` (60/120 Hz) hoặc ảnh Glide fade-in trong `onDraw()`, Main Thread buộc phải ghi lại toàn bộ lệnh Skia (`SkTextBlob`, `drawLine`) ở từng khung hình hoạt ảnh. Giải pháp chuẩn là ghi toàn bộ phần tĩnh **1 lần duy nhất** vào một `RenderNode` con (`beginRecording()`/`endRecording()`, giữ mặc định `setUseCompositingLayer(false)` để không cấp phát FBO GPU tốn kém), còn `RippleDrawable` và ảnh bất đồng bộ vẽ ở lớp ngoài cùng `canvas.drawRenderNode(staticNode)`. Trên API 24–28 hoặc khi `!canvas.isHardwareAccelerated()`, `onDraw()` tự động rơi về vẽ trực tiếp `Canvas` từ cùng đối tượng `spec`.
3. **Hit-Testing không gian ưu tiên & Trợ năng ảo (`ExploreByTouchHelper`):** `onTouchEvent()` kiểm tra theo thứ tự ưu tiên $O(M)$ ($M \le 5$ vùng chạm con như `avatarTouchRect`, `authorTouchRect`, `commentsTouchRect`, `replyTouchRect` trước khi rơi về `cardRect`), kết hợp `ViewConfiguration.getScaledTouchSlop()` để hủy trạng thái nhấn khi người dùng vuốt `RecyclerView`. Đồng thời, gắn `ExploreByTouchHelper` để khai báo cây nút ảo (*Virtual Accessibility Nodes*) sắp xếp từ trên xuống dưới, trái sang phải giúp TalkBack và UIAutomator tương tác bình thường mà không tạo thêm View thật.

#### So sánh phương án cài đặt & Hiện trạng trên `SocialApp`
* **Thuần Canvas (0 View con)** tối ưu tuyệt đối về số đối tượng View và overdraw nhưng đòi hỏi tự xử lý `Glide CustomTarget` + bo góc ảnh + hủy target trong `onViewRecycled()`. **Phương án lai siêu phẳng (3 View: 1 container + 1–2 `ImageView` trực tiếp)** giảm từ 19 View xuống 3 View (1 tầng phẳng) trong khi tận dụng thẳng `Glide.into(imageView)` và `Bitmap.Config.HARDWARE`.
* **Hiện trạng codebase:** Nền tảng Bước 1 (`FeedPostBlock`, `CommentBlock`, `MeasuredCardSpec`, `MeasuredCommentSpec`, `BlockPrecomputer`) đã có trong `com.socialapp.core.ui.blocks.{model,layout}`, trong khi tầng `com.socialapp.core.ui.blocks.view` (`SinglePassFeedPostView`, `SinglePassCommentView`) chưa được tạo và `FeedAdapter`/`CommentsAdapter` vẫn dùng XML cũ.
* **Các điểm biên bắt buộc xử lý:** Gắn đủ `Drawable.Callback` (`verifyDrawable`, `jumpDrawablesToCurrentState`, `setHotspot`) cho `RippleDrawable` để không dính vệt ripple trên thẻ tái chế; gọi `renderNode.discardDisplayList()` khi detach/recycle/trim memory để giải phóng bộ nhớ native `libhwui`; và lưu ý `Bitmap.Config.HARDWARE` không hỗ trợ `View.draw(softwareCanvas)` (dùng `PixelCopy` nếu cần chụp ảnh thẻ).

---

### 3.2. Kỹ thuật 4.1.2 — Định hình chữ tiếng Việt ngoài Main Thread & Cache `StaticLayout`

#### Giải phẫu đường ống Minikin/HarfBuzz & Tính an toàn luồng
1. **Bên trong `StaticLayout.Builder.build()`:** Mỗi lần dựng bố cục đoạn văn phải đi qua cầu JNI vào AOSP `frameworks/minikin` (`MeasuredText::build`) → **ICU** (phân tích `UBiDi` UAX #9 và `UBreakIterator`) → `FontCollection::itemize()` (chọn font `NotoSerif`/`Roboto`) → **HarfBuzz** (`hb_shape()` tra cứu bảng OpenType `GSUB`/`GPOS` gắn dấu thanh chồng `mark`/`mkmk` của tiếng Việt) → bộ ngắt dòng (`BREAK_STRATEGY_SIMPLE` tham lam $O(N)$ hoặc quy hoạch động dựa trên thuật toán **Knuth & Plass (1981)** ở `HIGH_QUALITY`/`BALANCED`).
2. **Cách ly `TextPaint` không khóa (*Lock-Free Confinement*):** Vì `android.graphics.TextPaint` bọc trạng thái native `SkPaint` có thể thay đổi, dùng chung một `TextPaint` giữa nhiều luồng sẽ gây hỏng thông số đo. Giải pháp là xuất bản các `PaintSnapshot` bất biến chỉ đọc theo `(density, fontScale)` qua `TextPaintRegistry`, giúp luồng nền (`BlockPrecomputer`, 2 daemon thread ở `NORM_PRIORITY - 1`) dựng `StaticLayout` song song hoàn toàn an toàn.
3. **Đại số khóa cache 5 thành phần & Dự đoán $W_{\text{avail}}$:** Khóa lưu trong `BlockLayoutCache` (LRU 256 mục) gồm 5 trường:
   $$\text{BlockCacheKey} = (\text{blockId},\; \text{contentHash},\; \text{availableWidthPx},\; \text{fontScale},\; \text{styleId})$$
   Chiều rộng khả dụng $W_{\text{avail}}$ được tính tất định từ `DisplayMetrics.widthPixels` (ví dụ tiêu đề Feed có ảnh thumbnail phải trừ $32\text{dp} + 118\text{dp}$, còn bình luận bậc `depth` trừ $32\text{dp} + \text{depth}\times 24\text{dp} + 44\text{dp}$). Nếu người dùng xoay màn hình hoặc chia đôi cửa sổ khiến `measuredWidth != spec.targetWidthPx`, **Resize Guard** trong `onMeasure()` tự tính lại đúng 1 lần và cập nhật cache.

#### Hai lỗ hổng biên phát hiện trực tiếp khi kiểm toán mã nguồn hiện tại của `SocialApp`
1. **Phóng chữ phi tuyến trên Android 14+ (API 34+):** `StyleId.computeTextSizePx()` (dòng 91) hiện tính tuyến tính `textSizeSp * density * fontScale`, chưa dùng `TypedValue.applyDimension(COMPLEX_UNIT_SP, ...)` có `FontScaleConverter` phi tuyến của Android 14+ → có thể làm lệch kích thước chữ so với chuẩn hệ thống ở `fontScale >= 1.3`.
2. **Nguy cơ cắt dấu thanh hoa tiếng Việt (`Ế`, `Ộ`, `Ầ`):** `BlockPrecomputer.buildStaticLayout()` (dòng 646–655) đang đặt `setIncludePad(false)` mà chưa bật `setUseLineSpacingFromFallbacks(true)` (API 28+) và `setUseBoundsForWidth(true)` (API 35+), dễ làm cụt đỉnh dấu mũ/thanh trên tiêu đề serif in đậm. Ngoài ra, `precomputeBlocksAsync()` (dòng 138–144) mới chỉ xử lý `FeedPostBlock` và `CommentBlock`, cần mở rộng thêm cho `RichTextBlock`/`QuoteBlock` của `PostDetailActivity`.

---

### 3.3. Kỹ thuật 4.1.3 — Ảo hóa tài liệu HTML theo Khối (*AST-to-Block Virtualization*)

#### Tại sao phải dùng Streaming Tag-Stack Parser $O(N)$ thay vì Regex hay DOM nặng?
* **Loại bỏ Regex (Tránh ReDoS):** Ngôn ngữ đánh dấu lồng nhau phi ngữ cảnh không thể phân tích đúng bằng biểu thức chính quy; bộ máy Regex NFA quay lui dễ rơi vào độ phức tạp mũ $O(2^N)$ gây treo CPU (*Davis et al., ESEC/FSE 2018*).
* **Máy trạng thái hữu hạn theo chuẩn WHATWG HTML5 §13.2.5:** `HtmlBlockAstParser` quét chuỗi `post.contentHtml` đúng 1 lượt tuyến tính $O(N)$ với ngăn xếp `ArrayDeque` kích thước giới hạn $O(D_{\text{depth}})$ (chỉ ~400 dòng Java thuần, 0 thư viện ngoài, tránh cả cây DOM nặng của Jsoup lẫn `HTMLSchema` reflection của AOSP TagSoup):
  * **Thẻ cấp khối (*Block tags*):** `<h1>..<h4>`, `<p>`, `<div>`, `<ul>/<ol>/<li>`, `<blockquote>`, `<img>` + `<figcaption>`, `<pre>`, `<table>` được phát ra thành các phần tử phẳng bất biến trong `List<ContentBlock>` (`DetailHeaderBlock`, `RichTextBlock`, `QuoteBlock`, `InlineImageBlock`, `CodeBlock`, `TableBlock`, `DetailActionBlock`).
  * **Thẻ nội dòng (*Inline tags*):** `<b>/<strong>`, `<i>/<em>`, `<u>`, `<code>`, `<a href>` được gộp thành các khoảng `Span` trên `SpannableStringBuilder` của khối cha để Minikin/HarfBuzz định hình nguyên đoạn văn không bị gãy kerning/dấu tiếng Việt. Thẻ lạ được bóc vỏ giữ lại văn bản thuần (*graceful fallback*), còn `<script>`/`<style>` bị bỏ qua trong trạng thái RAWTEXT.
* **Ánh xạ chạm siêu liên kết & Ảo hóa khung nhìn:** Thay vì `LinkMovementMethod` (dễ xung đột chạm với `RecyclerView`), tọa độ chạm `(x, y)` được ánh xạ trực tiếp $O(1)$ qua `StaticLayout.getLineForVertical(y - textTop)` và `getOffsetForHorizontal(line, x - textLeft)` (có kẹp biên `getLineLeft`/`getLineRight` để bấm vào khoảng trắng cuối dòng không kích hoạt nhầm link) rồi mở bằng `CustomTabsIntent` đã có sẵn. Toàn bộ `NestedScrollView + WebView` trong `activity_post_detail.xml` được thay bằng 1 `RecyclerView` duy nhất chỉ gắn ~4–5 khối đang nằm trong khung nhìn; thanh `readingProgressBar` chuyển sang tính nội suy bằng `computeVerticalScrollOffset() / (computeVerticalScrollRange() - computeVerticalScrollExtent())`; và chuỗi văn bản thuần tách sẵn được tái sử dụng trực tiếp cho nút Fact-Check (xóa bỏ `Html.fromHtml()` đồng bộ trên Main Thread).

#### Khả năng áp dụng trên `SocialApp`
Tập thẻ HTML mà [editor.html](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/assets/editor/editor.html) sinh ra rất gọn và xác định (`<b>`, `<i>`, `<u>`, `<h2>`, `<h3>`, `<ul>/<li>`, `<blockquote>`, `<img>`, `<a href>`, `<pre>`, `<code>`), đồng thời [PostDetailActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/post/PostDetailActivity.java#L159) đã tắt JS. Các hằng số `ContentBlock` (`TYPE_DETAIL_HEADER = 3` .. `TYPE_DETAIL_ACTION = 9`) và `StyleId` chi tiết đã có sẵn trong Bước 1; công việc còn lại là viết `HtmlBlockAstParser`, các Block View chi tiết (xử lý cuộn ngang cho `CodeBlockView`/`TableBlockView` và giữ tỷ lệ khung hình chống nhảy layout *CLS* cho `InlineImageBlockView`) và chuyển đổi `activity_post_detail.xml`.

---

### 3.4. Kỹ thuật 4.1.4 — Thuật toán Myers Diff (`AsyncListDiffer`) & Chuỗi làm ấm 3 tầng (`L1 → L2 → L3`)

#### Chiều sâu thuật toán & Điều phối đa tầng
1. **Thuật toán Myers không gian tuyến tính trong AndroidX `DiffUtil`:** Khác với bản quy hoạch động sơ khai tốn bộ nhớ $O(ND)$, AndroidX `DiffUtil` cài đặt cải tiến chia để trị hai chiều kiểu Hirschberg (`findMidPoint` + `CenteredArray`) đạt bộ nhớ **$O(N)$** và thời gian kỳ vọng **$O(N + D^2)$** (với $D$ là khoảng cách chỉnh sửa; kèm lượt phát hiện di chuyển $O(M^2)$ khi `detectMoves = true`, có thể tắt trên bảng tin đơn điệu). `AsyncListDiffer` chạy `calculateDiff()` trên luồng nền, dùng biến thế hệ `mMaxScheduledGeneration` loại bỏ kết quả diff cũ nếu có `submitList()` mới hơn chen vào, và phát thông báo tối thiểu qua `BatchingListUpdateCallback` cùng `getChangePayload()` (*Partial Bind* — ví dụ chỉ đổi số vote bằng `FeedMetricsPayload` mà không nạp lại ảnh hay shaping lại tiêu đề).
2. **Chuỗi làm ấm đồng bộ 3 tầng (`BlockWarmupEngine`):**
   * **Tầng L1 (Worker Thread — Data + AST + `StaticLayout`):** Ngay khi `Repository.load()` hoặc Markov `PrefetchManager` nhận JSON, lập tức parse AST và tính sẵn `StaticLayout` đưa vào `BlockLayoutCache`.
   * **Tầng L2 (Glide Executors — Bitmap/Texture):** Gọi `Glide.with(appContext).load(url).preload(w, h)` khi màn hình không cuộn để giải mã sẵn ảnh vào `LruResourceCache`/`LruBitmapPool`.
   * **Tầng L3 (Shared `UnifiedBlockViewPool` + `MessageQueue.IdleHandler`):** Chia sẻ chung một `RecycledViewPool` giữa các tab và tạo sẵn 3–5 `BlockViewHolder` trống chỉ sau khi khung hình đầu tiên đã vẽ xong.

#### Ba rủi ro thực tế phát hiện trong code nền của `SocialApp` cần khắc phục khi tích hợp
1. **Lệch khóa `EngineKey` ở L2 Glide:** `BlockWarmupEngine.warmupL2Images()` (dòng 116–118) hiện thiếu `.centerCrop()` (đang dùng ở `PostCardView:120`, `PostDetailActivity:258`) và `.circleCrop()` (`UserAvatarView:40`). Vì Glide băm `EngineKey` gồm cả `(width, height, transformations)`, sự lệch này sẽ gây **Cache Miss âm thầm** và giải mã ảnh 2 lần → bắt buộc dùng chung một `RequestOptions` factory duy nhất giữa L2 preload và tầng View.
2. **Rò rỉ `Activity Context` trên `UnifiedBlockViewPool` dùng chung:** `UnifiedBlockViewPool` đang là Singleton cấp Application trong `AppContainer`. Chia sẻ nó giữa `FeedFragment`, `SearchFragment`, `ProfileFragment` bên trong cùng `HomeActivity` (nhớ bật `LinearLayoutManager.setRecycleChildrenOnDetach(true)`) là an toàn; nhưng nếu chia sẻ sang các Activity riêng biệt (`ProfileActivity`, `CommentsActivity`, `PostDetailActivity`) mà View giữ trực tiếp `Activity Context` thì sẽ **leak toàn bộ Activity đã đóng** → bắt buộc dùng `MutableContextWrapper` hoặc tách Pool theo vòng đời từng Activity.
3. **Bẫy `IdleHandler` không có giới hạn VSync & cờ `memoryPressureActive` bị kẹt:** Khác với `RecyclerView.GapWorker` (có `mDeadlineNs` tự ngắt trước nhịp VSync), `IdleHandler.queueIdle()` chạy đồng bộ trên Main Thread không có deadline → phải chia nhỏ chỉ tạo **1–2 ViewHolder mỗi nhịp idle**. Đồng thời, khi `MyApplication.dispatchMemoryTrim()` bật `warmupEngine.setMemoryPressureActive(true)`, cần cơ chế khôi phục lại `false` khi áp lực bộ nhớ hạ nhiệt để không vô hiệu hóa làm ấm vĩnh viễn.

---

### 3.5. Kỹ thuật 4.1.5 — Pre-warmed Singleton `EditorWebViewPool` với `MutableContextWrapper`

#### Cơ chế vòng đời chống Memory Leak 5 chiều
Vì [ComposeActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/compose/ComposeActivity.java) là màn hình duy nhất còn cần trình soạn thảo WYSIWYG HTML/JS ([editor.html](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/assets/editor/editor.html)), giải pháp tách hoàn toàn quá trình khởi động Chromium khỏi vòng đời ngắn hạn của `ComposeActivity`:
1. **Làm ấm sau khung hình đầu:** Sau khi `HomeActivity` vẽ xong khung hình đầu tiên, `IdleHandler` khởi tạo duy nhất 1 `WebView` bọc trong `new MutableContextWrapper(applicationContext)` và nạp sẵn `editor.html` vào trạng thái DOM sẵn sàng.
2. **Hoán đổi ngữ cảnh & Cầu nối Proxy chống Leak:** Khi mở `ComposeActivity`, gọi `contextWrapper.setBaseContext(composeActivity)` (bắt buộc để hộp thoại JS `prompt()` tại `editor.html:116`, Theme và bàn phím IME có Activity Window token hợp lệ, tránh `BadTokenException`), gắn vào `<FrameLayout android:id="@+id/compose_editor_container">`, và gán delegate vào `WebAppInterfaceProxy`.
3. **Đóng gói đủ 5 bước thu hồi trong `onDestroy()`:** (i) Xóa sạch DOM nháp qua `setHtml('')`; (ii) Gỡ `WebView` khỏi `FrameLayout`; (iii) Xóa sạch delegate trên `WebAppInterfaceProxy`, `WebViewClient`, `WebChromeClient`; (iv) Giải phóng focus `InputMethodManager`; (v) Trả `contextWrapper.setBaseContext(applicationContext)`.

#### Các cập nhật hệ thống quan trọng cho `SocialApp` (`targetSdk 36`)
* **Thay đổi hành vi `onTrimMemory()` trên Android 14–16:** Từ Android 14 (API 34), hệ điều hành **ngừng phát `TRIM_MEMORY_RUNNING_LOW`** (và gắn `@Deprecated` ở Android 15 / API 35). Vì `SocialApp` cấu hình `targetSdk 36`, `EditorWebViewPool` bắt buộc phải móc giải phóng (`webView.destroy()` khi đang rảnh) vào **`TRIM_MEMORY_UI_HIDDEN` / `TRIM_MEMORY_BACKGROUND`** (đã được gom trong `MyApplication.dispatchMemoryTrim()`), kết hợp `onRenderProcessGone()` (API 26+) để tự tái tạo nếu LMK giết tiến trình renderer nền.
* **An toàn luồng & Bảo mật JS Bridge:** Hiện `WebAppInterface.java` (dòng 26–38) chạy trên luồng nền `JavaBridge` của Chromium và ghi trực tiếp vào biến không `volatile` `ComposeViewModel.contentHtml`, đồng thời `ComposeActivity` (dòng 267, 272) nối chuỗi JS bằng phép thay dấu nháy đơn sơ khai → cần chuyển callback về `Main Looper`, mã hóa chuỗi bằng `JSONObject.quote()`, dùng `webView.onPause()` cục bộ (tuyệt đối không gọi `WebView.pauseTimers()` toàn tiến trình khi `PostDetailActivity` chưa bỏ WebView), và bật quy tắc `-keepclassmembers` cho `@JavascriptInterface` trong `proguard-rules.pro` khi bật R8.

---

## PHẦN 4: KẾT QUẢ THỰC NGHIỆM TRƯỚC & SAU TRÊN `SocialApp`, ĐÁNH ĐỔI VÀ MỞ RỘNG ĐO KIỂM

### 4.1. Kết quả đo thực tế Trước và Sau khi triển khai trên `SocialApp`

Toàn bộ 5 kỹ thuật của Trụ cột 4.1 đã được triển khai hoàn chỉnh trên mã nguồn cục bộ (`47` lớp Java trong `com.socialapp.core.ui.blocks.*`, tích hợp vào `18` tệp màn hình/layout hiện có) và vượt qua **102 / 102 bài kiểm thử đơn vị tự động (0 lỗi)** — bao gồm **35 unit test mới** xác minh `HtmlBlockAstParser`, `BlockLayoutCache`, `BlockPrecomputer`, `ContentBlockDiffCallback`, thứ tự `HitTestOrder` và vòng đời chống rò rỉ của `EditorWebViewPool`.

#### Thiết lập đo đối chứng trực tiếp
* **Hai phiên bản đối chứng:** `before.apk` (trích xuất chỉ-đọc từ commit gốc `9a62a81` trước khi triển khai 4.1 — dùng `PostCardView` 19 View, `item_comment` 17 View, `NestedScrollView + WebView` ở `PostDetailActivity`, `WebView` tạo mới ở `ComposeActivity`) so với `after.apk` (mã nguồn triển khai đủ 4.1).
* **Thiết bị & Môi trường cố định:** Máy ảo **Pixel 6 Pro** khởi động sạch (`-no-snapshot-load`, `Android 13 / API 33`, `x86_64`, màn hình `1440×3120`, `560 dpi`, `60 Hz`, `RAM 3 GB`), chạy chế độ dữ liệu giả lập cố định (`FakeDataSource` — cùng bài viết, cùng nội dung HTML và danh sách bình luận để triệt tiêu 100% nhiễu mạng). Phiên đo tách làm 2 pha (Pha A đo Đường Đọc `0 WebView`, Pha B đo các màn hình có `WebView` để không gây nhiễu ngữ cảnh GPU giữa các bài đo), khởi động sạch tiến trình (`am force-stop`) giữa các lượt mở, ghi nhận bằng `adb shell am start -W`, `dumpsys gfxinfo com.socialapp framestats` (đo chính xác từng pha CPU Main Thread theo nanô giây) và `dumpsys meminfo com.socialapp`.

#### Bảng tổng hợp kết quả cải thiện hiệu năng thực tế Trước & Sau trên `SocialApp`

| Chỉ số hiệu năng thực tế trên `SocialApp` | Trước khi áp dụng (`before.apk`) | Sau khi áp dụng (`after.apk`) | Mức cải thiện thực đo |
| :--- | :--- | :--- | :--- |
| **Tỷ lệ khung hình giật khi cuộn Feed (`Janky frames`, trung vị 5 đợt)** | `4,05%` *(TB 4,77%)* | `1,00%` *(TB 1,19%)* | **Giảm 75,3%** *(99% khung hình mượt)* |
| **Độ trễ vẽ khung hình cuộn Feed (`gfxinfo P95`, trung vị 5 đợt)** | `29,0 ms` *(TB 30,6 ms)* | `20,0 ms` *(TB 19,6 ms)* | **Giảm 31,0%** *(TB -35,9%, chạm 17 ms ổn định)* |
| **Thời gian xử lý CPU Main Thread cuộn Feed (`UI_CPU P95`, `framestats`)** | `6,27 ms` *(TB 8,15 ms; đỉnh 15,95 ms)* | `4,34 ms` *(TB 4,21 ms; đỉnh 4,90 ms)* | **Giảm 30,8%** *(TB -48,3%, đỉnh lượt đầu -72,8%)* |
| **Thời gian pha `Measure + Layout` cuộn Feed (`framestats P95`)** | `1,80 ms` *(đỉnh 3,36 ms)* | `1,57 ms` *(đỉnh 1,74 ms)* | **Giảm 12,9%** *(đỉnh -48,2%)* |
| **Thời gian mở trang đọc bài (`PostDetailActivity`, trung vị 5 lượt)** | `683 ms` *(TB 747,0 ms)* | `313 ms` *(TB 319,4 ms)* | **Nhanh hơn 54,2%** *(-370 ms, gấp 2,2×)* |
| **RAM sử dụng tại trang đọc bài (`PostDetail` PSS, trung vị 5 lượt)** | `113,49 MB` (`1 WebView`) | `68,37 MB` (`0 WebView`) | **Giảm 45,12 MB (-39,8%)**, xóa hẳn `WebView` |
| **Tỷ lệ giật khi cuộn bài viết (`PostDetail` Janky, trung vị 3 đợt)** | `6,72%` | `2,34%` | **Giảm 65,2%** tỷ lệ khung hình giật |
| **Cuộn danh sách Bình luận (`Comments` P95 • Janky, trung vị 5 đợt)** | `18,0 ms` • `3,26%` | `17,0 ms` • `2,89%` | **-5,6% P95** • **-11,3% jank** *(trên bộ mẫu 5 bình luận)* |
| **Tồn đọng `ComposeActivity` sau 5 vòng mở/đóng + ép GC** | `5 WebView` • `6 Activity` (`117,02 MB`) | `1 WebView` (`0 WebView` sau `TRIM_RUNNING_LOW`) | **Giảm 80% WebView tồn đọng**, không tích lũy |

*Ghi chú cấu trúc nền đằng sau mức cải thiện trên:* Phép kiểm đếm trực tiếp từ `dumpsys activity top` xác nhận cây View trong `feed_recycler_view` giảm từ `95 View` (**19,0 View/thẻ**) xuống `5 View` (**1,0 View/thẻ**, giảm 94,7%), `comments_recycler_view` giảm từ `85 View` (**17,0 View/hàng**) xuống `5 View` (**1,0 View/hàng**, giảm 94,1%), và bộ nhớ `RenderNode` cửa sổ giảm **42,1–45,8%** (`391,7 → 226,7 kB` ở Feed; `584,0 → 316,3 kB` ở Comments).

#### Hai phát hiện thực nghiệm quan trọng & Điều chỉnh kiến trúc từ số đo thật
1. **Đánh đổi giữa làm ấm sớm vs. làm ấm theo nhu cầu của `EditorWebViewPool`:** Ở đợt đo đầu tiên khi `HomeActivity.onCreate()` gọi làm ấm sẵn `EditorWebViewPool` ngay sau khung hình đầu tiên, thời gian mở `ComposeActivity` lần đầu giảm mạnh **42,3%** (`591 ms → 341 ms`), nhưng việc khởi tạo sớm Chromium lại kéo theo tiến trình WebView vào toàn bộ **Đường Đọc**, làm RAM `Feed` và `PostDetailActivity` tăng thêm **+34 MB** (`70,9 MB → 104,6 MB`) và gây tranh chấp ngữ cảnh GPU với HWUI trên máy ảo. Từ bằng chứng thực đo này, kiến trúc đã được tinh chỉnh sang cơ chế **khởi tạo lười theo nhu cầu (*lazy-on-first-compose*)**: giữ Đường Đọc tuyệt đối **0 `WebView`** (bảo toàn mức giảm **45,12 MB PSS** ở `PostDetailActivity` và giữ tỷ lệ giật cuộn Feed ở mức **1,00%**), chỉ khởi tạo 1 `WebView` duy nhất khi người dùng thực sự mở `ComposeActivity`, tái sử dụng trong Pool cho các lần sau và tự hủy sạch về **`0 WebView`** khi hệ thống phát `onTrimMemory()` (`TRIM_MEMORY_RUNNING_LOW` / `UI_HIDDEN` / `BACKGROUND`).
2. **Loại bỏ `canvas.clipPath()` trong vòng lặp `onDraw()`:** Quá trình phân tích `dumpsys gfxinfo` đã phát hiện việc gọi `canvas.clipPath(oval/roundRect)` trên mỗi khung hình ở `SinglePassFeedPostView` và `SinglePassCommentView` gây cấp phát vùng đệm trung gian trên Skia; mã nguồn đã được tối ưu sang cắt tròn/bo góc 1 lần ngoài luồng chính qua Glide `.circleCrop()` và `.transform(CenterCrop, RoundedCorners)` mà vẫn giữ nguyên 102/102 unit test PASS.

---

### 4.2. Ma trận đánh đổi & Ranh giới áp dụng

| Khía cạnh | Lợi ích thu được trên đường găng | Chi phí bị dịch chuyển & Rủi ro cần kiểm soát |
| :--- | :--- | :--- |
| **CPU & Độ mượt khung hình** | Giảm **75,3%** giật cuộn Feed (`4,05% → 1,00%`), giảm **31,0%** độ trễ P95 (`29 → 20 ms`), giảm **30,8% trung vị / -72,8% đỉnh** CPU Main Thread, và tăng tốc mở `PostDetailActivity` **+54,2%** (`683 → 313 ms`, gấp 2,2×). | Dịch chuyển CPU sang các luồng nền (`BlockPrecompute-*`, `AsyncListDiffer`, Glide); cần điều tiết để không tranh chấp CPU khi cuộn nhanh và giới hạn 1–2 ViewHolder mỗi nhịp `IdleHandler`. |
| **Bộ nhớ (Java Heap & Native PSS)** | Giảm trực tiếp **45,12 MB PSS (-39,8%)** tại `PostDetailActivity` nhờ bỏ `WebView`; giảm **42–46%** bộ nhớ `RenderNode` và triệt tiêu tích lũy `5 WebView → 1 WebView` ở `ComposeActivity`. | Cần kiểm soát ngân sách RAM cho `BlockLayoutCache` (256 mục), `UnifiedBlockViewPool` và 1 `EditorWebViewPool` khi đang giữ ấm → đã gắn cơ chế xả phân tầng qua `MyApplication.onTrimMemory()`. |
| **Bảo trì & Kiểm thử** | Không tăng thời gian biên dịch Gradle, không thêm thư viện NDK `.so` (không vướng chuẩn 16 KB ELF), tuân thủ 100% chính sách Google Play, đạt **102/102 unit test PASS**. | Tăng độ phức tạp mã Java cho Custom View phẳng (`Rect` hit-testing, `ExploreByTouchHelper`, đồng bộ Sáng/Tối & `fontScale`), đồng bộ `HtmlBlockAstParser` với `editor.html`, và bất biến hóa snapshot DTO. |

**Ranh giới áp dụng:** Kiến trúc 4.1 **chỉ nên dùng** cho các đường nóng hiệu năng (*hot paths*) gồm danh sách cuộn mật độ cao (`Feed`, `Search`, `Profile`, `Comments`) và nội dung đọc tuyến tính (`PostDetailActivity`). **Không nên áp dụng** cho màn hình cài đặt tĩnh, biểu mẫu web phức tạp, trang chứa JavaScript/`<iframe>` bên thứ ba, hoặc thay thế trình soạn thảo WYSIWYG (`ComposeActivity`).

---

### 4.3. Đối chiếu với số liệu tham chiếu độc lập trong công nghiệp

| Thành phần | Số liệu tham chiếu đã công bố (Nguồn độc lập) | Kết quả thực chứng tương ứng trên `SocialApp` (`Pixel 6 Pro Emulator`) |
| :--- | :--- | :--- |
| **4.1.1 View Flattening & `RenderNode`** | • **Meta Litho:** Cải thiện hiệu năng cuộn tới **35%**, giảm **~2,5%** tỷ lệ crash OOM.<br>• **React Native Fabric:** Giảm 67–80% số host View.<br>• **Google Android Developers:** Làm phẳng layout tăng tốc `measure/layout` **~40%**. | Giảm **75,3%** tỷ lệ giật cuộn Feed (`4,05% → 1,00%`), giảm **31,0%** độ trễ P95 (`29 → 20 ms`), giảm **48,2%** đỉnh `Measure+Layout` (từ `19 → 1 View` Feed & `17 → 1 View` Comments). |
| **4.1.2 Off-Main-Thread Text Shaping** | • **Google Android UI Team:** Đo 1 khối ~80 từ (~520 ký tự) trên Main Thread tốn **~15,6 ms**; tính trước ngoài luồng chính giảm **~90–95%** chi phí đo chữ trên UI Thread. | Đưa CPU Main Thread cuộn Feed (`UI_CPU P95`) từ `6,27 ms` (đỉnh `15,95 ms`) xuống **`4,34 ms`** (**-30,8% trung vị / -72,8% đỉnh**), kết hợp 10 unit test xác minh `BlockLayoutCache` 5 thành phần. |
| **4.1.3 AST-to-Block thay `WebView`** | • **Android Developers / Chromium:** Khởi tạo `WebView` lần đầu chặn UI Thread **200–500 ms**, tiêu tốn nhiều chục đến hàng trăm MB PSS.<br>• **Notion Mobile (2022–2023):** Rời WebView sang native blocks tăng tốc khởi tạo **~3×**. | Mở `PostDetailActivity` giảm từ **`683 ms → 313 ms` (-54,2%, gấp 2,2×)**, RAM giảm **`113,49 MB → 68,37 MB` (-45,12 MB / -39,8%)**, tỷ lệ giật cuộn bài giảm **65,2%** (`6,72% → 2,34%`), bỏ hẳn `WebView` (`1 → 0`). |
| **4.1.4 Myers `AsyncListDiffer` & L1–L3** | • **AOSP / Công nghiệp:** `AsyncListDiffer` đưa chi phí tính diff trên UI Thread về **0 ms**; chia sẻ Pool + `IdleHandler` loại bỏ inflate đột biến lúc cuộn. | Đã tích hợp `AsyncListDiffer` + `FeedMetricsPayload` / `CommentRepliesPayload` + `UnifiedBlockViewPool` dùng chung giữa Feed, Search, Profile và làm ấm L1–L2–L3. |
| **4.1.5 `EditorWebViewPool`** | • **Tencent VasSonic / Meituan / ByteDance:** Tái sử dụng `WebView` cô lập giúp giảm độ trễ mở lại và thu hồi RAM khi `onTrimMemory()`. | Sau 5 vòng mở/đóng `ComposeActivity`: số `WebView` tồn đọng giảm **`5 → 1` (-80%)**, xả sạch về **`0 WebView`** khi `TRIM_MEMORY_RUNNING_LOW`; khi bật làm ấm sớm giảm mở lần đầu **42,3%** (`591 → 341 ms`). |

---

### 4.4. Giao thức mở rộng đo kiểm trên thiết bị Android thật (A/B Ablation)

Để chứng minh quan hệ nhân quả và loại bỏ nhiễu mạng từ backend Render/HuggingFace, thực nghiệm trên `SocialApp` được thiết kế theo chuẩn **đối chứng cặp nhiều nhánh (*Multi-Arm Ablation*)**:

1. **Điều kiện kiểm soát môi trường:**
   * Dùng bản build release không debug (`CompilationMode.Partial()` cho Baseline Profiles đồng nhất giữa các nhánh), tắt vẽ lại HUD của `GlobalDemoOverlayManager` trong lúc đo để không làm nhiễu `FrameTimingMetric`.
   * Cố định dữ liệu mạng qua `MockNetworkEngine` + `ReplayEngine` (`mock_replay_100_sessions.json`) hoặc `MockWebServer` cục bộ với 3 bộ bài viết HTML tiếng Việt chuẩn hóa (ngắn 5 khối, trung bình 20 khối có ảnh/trích dẫn, nặng 50 khối có `<pre>`/`<table>`/link nhiều dòng).
   * Thực thi tối thiểu $N \ge 30$ lượt xen kẽ cho mỗi nhánh (có `adb shell am force-stop com.socialapp` và nghỉ ổn định nhiệt giữa các đợt) trên cả **2 phân khúc thiết bị thật**: máy RAM thấp 3–4 GB (Android 10–12, 60 Hz) và máy hiện đại Android 14–16 (90/120 Hz, `targetSdk 36`).
2. **Các nhánh so sánh (Ablation Arms):**
   * **Arm 0 (Control — Legacy):** `PostCardView` (19 View), `item_comment.xml` (17 View), `notifyDataSetChanged()`, `PostDetailActivity` dùng `NestedScrollView + WebView`, `ComposeActivity` dùng `<WebView>` trực tiếp.
   * **Arm 1 (Diff + L1/L2/L3 Warming):** Thêm `AsyncListDiffer` + `BlockPayloads` + L1/L2/L3 (tách riêng tác động của diffing & làm ấm).
   * **Arm 2 (Full Pillar 4.1.1 – 4.1.4):** Bật đầy đủ Single-Pass View Flattening + `RenderNode` (API 29+) + `StaticLayout` Cache + AST-to-Block `RecyclerView` thay `WebView` ở `PostDetailActivity`.
   * **Arm 3 (Full Pillar 4.1 + 4.1.5 `EditorWebViewPool`):** Kiểm chứng mở `ComposeActivity` trên nền `PostDetailActivity` đã bỏ `WebView`, cộng thêm kịch bản đua tốc độ (*Cold-Race*: bấm mở soạn thảo trước khi `IdleHandler` hoàn tất).
3. **Bộ công cụ đo lường & Kiểm định thống kê:**
   * **Hiệu năng khung hình & Khởi mở:** Jetpack Macrobenchmark (`FrameTimingMetric`: `frameDurationCpuMs` P50/P95/P99, `frameOverrunMs`; `StartupTimingMetric` + `FullyDrawnReporter` cho True-TTFD), Perfetto (`Trace.beginSection` quanh `HtmlBlockAstParser`, `BlockPrecomputer`, `onMeasure`, `onDraw`, `RenderNode.beginRecording`), `adb shell dumpsys gfxinfo com.socialapp framestats`, và `JankStats` / `ApplicationStartInfo` (API 35+).
   * **Bộ nhớ & Chỉ số bảo vệ (Guardrails):** `adb shell dumpsys meminfo` trên **cả 2 tiến trình** (`com.socialapp` và `com.socialapp:sandboxed_process*` để đo trọn PSS & `partition_alloc`), kiểm thử `adb shell am send-trim-memory` (`RUNNING_LOW` trên API $\le 33$ và `UI_HIDDEN`/`BACKGROUND` trên API 34+), LeakCanary + heap dump qua 10 vòng mở/xoay/đóng Activity (bắt buộc **0 Activity leak**), kiểm tra sai khác ảnh chụp màn hình Light/Night & `fontScale` 1.0/1.3, và kiểm tra TalkBack/UIAutomator.
   * **Phân tích thống kê:** So sánh trung vị, P95, P99 kèm khoảng tin cậy bootstrap 95% và kiểm định phi tham số **Mann-Whitney U / Wilcoxon signed-rank**.

---

## PHẦN 5: TÀI LIỆU THAM KHẢO CHÍNH

1. **Knuth, D. E., & Plass, M. F. (1981).** *Breaking Paragraphs into Lines*. Software: Practice and Experience, 11(11), 1119–1184.
2. **Myers, E. W. (1986).** *An O(ND) Difference Algorithm and Its Variations*. Algorithmica, 1(1–4), 251–266.
3. **Higgins, B. D., Flinn, J., Giuli, T. J., Noble, B., Peplin, C., & Watson, D. (2012).** *Informed Mobile Prefetching (IMP)*. ACM MobiSys 2012.
4. **Davis, J. C., Coghlan, C. A., Servant, F., & Lee, D. (2018).** *The Impact of Regular Expression Denial of Service (ReDoS) in Practice: An Empirical Study at the Ecosystem Scale*. ACM ESEC/FSE 2018.
5. **Liang, Y., Li, J., Ausavarungnirun, R., Pan, R., Shi, L., Kuo, T.-W., & Xue, C. J. (2020).** *Acclaim: Adaptive Memory Reclaim to Improve User Experience in Android Systems*. USENIX ATC 2020.
6. **Kirisame, M., Shenoy, P., & Panchekha, P. (2022).** *Optimal Heap Limits for Reducing Browser Memory Use*. PACMPL / OOPSLA 2022 (`arXiv:2204.10455`).
7. **Yang, Y., Wang, C., Zhang, Y., & Lin, Z. (2023).** *SoK: Decoding the Super App Enigma: The Security Mechanisms, Threats, and Trade-offs in OS-alike Apps*. `arXiv:2306.07495`.
8. **Liao, D., Pan, S., Yang, S., Zhao, Y., Xing, Z., & Sun, X. (2024/2025).** *A Comparative Study of Android Performance Issues in Real-world Applications and Literature*. ACM TOSEM (`arXiv:2407.05090`).
9. **Wu, Y., He, Z., Wang, Q., Wang, Y., & Liu, H. (2025).** *LayoutOptimizer: A layout rendering performance optimizer for Android application*. Science of Computer Programming, Vol. 244, 103287.
10. **Liu, W., et al. (2025).** *GUIWatcher: Automatically Detecting GUI Lags by Analyzing Mobile Application Screencasts*. ICSE-SEIP 2025 (`arXiv:2502.04202`).
11. **Hu, Q., et al. / ByteDance (2025).** *XTrace: A Non-Invasive Dynamic Tracing Framework for Android Applications in Production*. `arXiv:2512.21555`.
12. **Tài liệu kỹ thuật chính thức & Hệ thống sản phẩm:** Android Developers (`android.graphics.RenderNode`, `StaticLayout.Builder`, `ExploreByTouchHelper`, `DiffUtil`/`AsyncListDiffer`, `MutableContextWrapper`, Jetpack WebKit `1.16.0` `startUpWebView`, Jetpack Macrobenchmark, `JankStats`, `ApplicationStartInfo`); Meta Engineering (*Litho*, *TextLayoutBuilder*, *React Native Fabric*); Telegram Android (*ChatMessageCell*, *Instant View*); Notion Engineering Blog (2022–2023); Tencent (*VasSonic*); `noties/Markwon` & `jhy/jsoup`; WHATWG HTML Living Standard §13.2.5.
