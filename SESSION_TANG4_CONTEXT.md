# CONTEXT BÀN GIAO SESSION MỚI: TỐI ƯU TẦNG 4 (RUNTIME & RENDERING LOAD) — `SocialApp` (`appAndroidDetectOoc`)

> **Mục đích tài liệu:** Lưu toàn bộ ngữ cảnh từ lúc bắt đầu đào sâu **Mục 4 (Tầng 4: Phân bổ tải thực thi — Runtime & Rendering Load)** đến quyết định hợp nhất khung View, dùng làm ngữ cảnh đầu vào trực tiếp cho session thiết kế và triển khai chi tiết.

---

## 1. Quy ước cố định của người dùng (Bắt buộc tuân thủ)
1. **Phạm vi:** Chỉ tập trung giải quyết bài toán thực tế trên project **`SocialApp` (`appAndroidDetectOoc`)** (Single-module Java 11, AGP 8.9.1, XML Views + ViewBinding + RecyclerView, Retrofit/OkHttp + Gson, Glide 4.16).
2. **Quy ước bảng kỹ thuật 6 cột:** Khi trình bày bảng danh sách kỹ thuật, bắt buộc giữ đúng 6 cột:
   `| Tầng tối ưu | Kỹ thuật & Nhóm (A/B) | Bài toán được giải quyết (Thực tế) | Cơ chế cốt lõi | Ứng dụng thực tế (trên project hiện tại) | Độ chín & Rủi ro |`
3. **Tài liệu tổng hợp gốc:** Xem tại [TECH_DIRECTION_OPTIMIZATION.md](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/TECH_DIRECTION_OPTIMIZATION.md).

---

## 2. Diễn biến tư duy & Quyết định kiến trúc ở Mục 4 (Tầng 4)

### 2.1. Vấn đề của cách tiếp cận ban đầu ở Tầng 4
- Ban đầu Tầng 4 bị tách thành 3 kỹ thuật nhỏ lẻ (*Async ViewHolder Pre-computation*, *Flattened Single-Pass Custom Canvas*, *Text Shaping `StaticLayout`/`PrecomputedTextCompat`*).
- **Đánh giá của người dùng:** 3 hướng này quá nhỏ và vụn vặt vì thực chất chỉ là 3 mảnh của cùng một việc vẽ thẻ `PostCardView` trên Feed, trong khi bỏ sót các nút thắt thực thi & dựng hình lớn khác của toàn ứng dụng.

### 2.2. Phát hiện từ kiểm toán mã nguồn thực tế ở Tầng 4
Qua rà soát code thực tế của `SocialApp`, có **4 nút thắt tải thực thi & dựng hình cấp hệ thống**:
1. **Đường ống hiển thị danh sách Feed & Bình luận:**
   - [FeedAdapter.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/feed/FeedAdapter.java) (dùng `notifyDataSetChanged()`), [PostCardView.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/core/ui/PostCardView.java) (inflate đồng bộ [view_post_card.xml](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/res/layout/view_post_card.xml) gồm `MaterialCardView` lồng >10 View con, đo chữ tiếng Việt và tải ảnh trên Main Thread) và [CommentsAdapter.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/comments/CommentsAdapter.java).
2. **Nút thắt `WebView` đặt trong `NestedScrollView` khi đọc bài viết chi tiết:**
   - [PostDetailActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/post/PostDetailActivity.java#L157-L274) đang khởi tạo cả một engine Chromium `WebView` mới bên trong `NestedScrollView` và gọi `loadDataWithBaseURL()` chỉ để hiển thị nội dung HTML (`post.contentHtml`), gây khựng Main Thread 200–400ms, chớp trắng nội dung và ngốn thêm 30–60MB RAM. (Tương tự [ComposeActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/compose/ComposeActivity.java) nạp `assets/editor/editor.html`).
3. **Nút thắt xử lý ảnh chụp màn hình Fact-Check OOC trên Main Thread:**
   - [ScreenCaptureService.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/factcheck/ScreenCaptureService.java#L295-L441) đang đặt callback `ImageReader` trên `mainHandler` (Main Thread), cấp phát 2 `Bitmap.Config.ARGB_8888` full màn hình (~10–15MB), gọi `copyPixelsFromBuffer()`, cắt ảnh và nén PNG ra file ngay trên luồng UI làm đơ máy 0.5–1.5s; tương tự [FactCheckHelperActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/factcheck/FactCheckHelperActivity.java#L59-L112) tải và gửi ảnh thô chưa tối ưu kích thước đầu vào cho model AI.
4. **Tranh chấp đa luồng & áp lực RAM không có điều phối trung tâm:**
   - Nhiều thread pool rời rạc chạy song song (`PrefetchManager` 4 threads, `PrefetchEngine` 2 threads, `MockNetworkEngine` 4 threads, `Repository` cachedThreadPool, `FactCheckHelperActivity` raw `new Thread()`, `GlobalDemoOverlayManager` vẽ lại HUD liên tục trên Main Thread) gây tranh chấp với RenderThread khi người dùng đang cuộn hoặc chụp màn hình.

### 2.3. Chốt hướng hợp nhất khung View (Điểm nhấn kiến trúc của người dùng)
- **Ý tưởng đã xác nhận:** Hợp nhất bài toán **(1) Unified Off-Main-Thread & Single-Pass Feed Rendering Engine** và **(2) WebView De-bloat trong `PostDetailActivity`** thành một giải pháp căn cơ duy nhất là **Tái cấu trúc lại khung View theo kiến trúc Khối nội dung phẳng thống nhất (*Unified Block-Based Rendering Architecture*)**:
  - Biến cả `Feed`, `PostDetail` và `Comments` thành cùng một mô hình danh sách các **Khối phẳng (*Flat Content Blocks*)** trên `RecyclerView`.
  - Nội dung `contentHtml` của bài viết được parse ở luồng nền (AST) thành các khối nguyên tử (`HeaderBlock`, `ParagraphBlock`, `InlineImageBlock`, `QuoteBlock`, `ActionBlock`, `CommentBlock`).
  - Tất cả các khối dùng chung **một engine đo bố cục chữ trước ngoài Main Thread (`StaticLayout` / `PrecomputedTextCompat`) + vẽ phẳng 1 lượt (`Single-Pass Custom View / Canvas / RenderNode`) + làm ấm đa tầng (`L1 Data → L2 Bitmap → L3 View Pool`)**.
  - **Hiệu quả:** Vừa giúp `Feed` và `Comments` cuộn mượt, vừa **tháo bỏ hoàn toàn `WebView` và `NestedScrollView` khỏi `PostDetailActivity`** (cắt 30–60MB RAM và 200–400ms chớp trắng). Chỉ giữ `WebView` (được pre-warm) cho trình soạn thảo JS `ComposeActivity` nếu cần.

---

## 3. Ba trụ cột triển khai của Tầng 4 cần đi sâu đưa ra hướng làm cụ thể trong Session này

1. **Trụ cột 4.1 — Tái cấu trúc khung View theo Khối phẳng thống nhất (*Unified Block-Based Off-Main-Thread & Single-Pass Rendering Architecture*):**
   - Áp dụng đồng bộ cho `FeedFragment`/`FeedAdapter`, `PostDetailActivity` (thay thế `WebView` + `NestedScrollView`) và `CommentsActivity`/`CommentsAdapter`.
2. **Trụ cột 4.2 — Đường ống chụp màn hình cắt trực tiếp ROI không sao chép & nén ảnh thích ứng AI (*Zero-Copy ROI Screen-Capture & Adaptive AI-Input Image Pipeline*):**
   - Áp dụng cho `ScreenCaptureService.java` và `FactCheckHelperActivity.java`.
3. **Trụ cột 4.3 — Bộ điều phối tài nguyên trung tâm nhận thức tương tác & áp lực RAM (*Centralized Interaction-Aware Runtime Arbiter & Memory-Pressure Degradation*):**
   - Điều phối thống nhất giữa `PrefetchManager`/`PrefetchEngine`, `GlobalDemoOverlayManager`, `ScreenCaptureService` và `UI RenderThread`.
