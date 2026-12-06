# HANDOFF TRIỂN KHAI KỸ THUẬT TRỤ CỘT 4.1 — `SocialApp` (`appAndroidDetectOoc`)
## Unified Off-Main-Thread Flattened Block Rendering Architecture

> **Mục đích tài liệu:** Đặc tả kỹ thuật đầy đủ, đã chốt lý thuyết & thiết kế kiến trúc cho **Trụ cột 4.1 (Tầng 4 — Runtime & Rendering Load)**, bàn giao trực tiếp cho session triển khai (`Reviewing Social App Project Session`) để bắt tay code ngay trên codebase `SocialApp` mà không cần phân tích lại từ đầu.

---

## 1. Ngữ cảnh Project & Ràng buộc bắt buộc

- **Tech stack thực tế (`app/build.gradle`, `gradle/libs.versions.toml`):**
  - Single-module Android, **Java 11**, AGP `8.9.1`, `minSdk 24`, `compileSdk 36`, `targetSdk 36`, `viewBinding true`.
  - Thư viện đang có: `appcompat 1.7.1`, `material 1.14.0`, `constraintlayout 2.2.1`, `swiperefreshlayout 1.1.0`, `browser 1.8.0` (`CustomTabsIntent`), `retrofit 2.11.0`, `okhttp 4.12.0`, `glide 4.16.0`, `navigation 2.8.5`, `junit 4.13.2`, `mockwebserver`, `core-testing 2.2.0`, `espresso-core 3.7.0`.
- **Ràng buộc chất lượng & tương thích:**
  1. Giữ nguyên **100% tính năng và phong cách giao diện NYT Editorial** hiện có (màu sắc, font serif/sans-serif, kích thước chữ, hành động click avatar/author/comments/card, upvote/downvote, follow, factcheck, share, overflow menu, expand/collapse replies).
  2. Không làm sai lệch bộ thí nghiệm prefetch Tầng 3 (`PrefetchManager`, `PrefetchEngine`, `Repository.load()`, `MockNetworkEngine`, `ReplayEngine`, `BatchExperimentRunner`).
  3. Mọi tối ưu phải chạy an toàn từ **API 24 đến API 36** (ví dụ `RenderNode` chỉ bật ở API 29+, API 24–28 fallback mượt về vẽ `Canvas` trực tiếp).

---

## 2. Hiện trạng mã nguồn cần tái cấu trúc trên `SocialApp`

| Màn hình / Thành phần | File hiện tại | Nút thắt đã kiểm toán từ code |
| :--- | :--- | :--- |
| **Feed / Search / Profile** (4 nơi dùng chung `FeedAdapter`) | `FeedAdapter.java`, `PostCardView.java`, `view_post_card.xml`, `FeedFragment.java`, `SearchFragment.java`, `ProfileFragment.java`, `ProfileActivity.java` | `PostCardView` (kế thừa `MaterialCardView`) inflate `view_post_card.xml` tạo **19 View/ViewGroup**, sâu **5 tầng**, 3 `MaterialCardView`, 3 `LinearLayout` có `layout_weight="1"`; `FeedAdapter.setPosts()` gọi `notifyDataSetChanged()` (line 38); `DateTimeUtils.formatRelativeTime()` và đo chữ tiếng Việt chạy trên Main Thread. |
| **Chi tiết bài viết** | `PostDetailActivity.java`, `activity_post_detail.xml`, `PostDetailRepository.java` | `NestedScrollView` bọc `<WebView android:layout_height="wrap_content">` dù `setJavaScriptEnabled(false)` (line 159) → tốn **30–60MB RAM** Chromium Renderer, **chớp trắng 200–400ms**, và `wrap_content` trong `NestedScrollView` tước mất khả năng ảo hóa. `readingProgressBar` đang bám vào `NestedScrollView`. |
| **Bình luận** | `CommentsActivity.java`, `CommentsAdapter.java`, `item_comment.xml`, `CommentsRepository.java` | `item_comment.xml` tạo **17 View/ViewGroup**, chứa `LinearLayout` có `weight="1"` lồng trong `LinearLayout` có `weight="1"` ($2 \times 2 = 4$ lượt `onMeasure`), có `comment_replies_container` thừa luôn `GONE`; `CommentsAdapter.setComments()` gọi `notifyDataSetChanged()` (line 55). |
| **Trình soạn thảo** | `ComposeActivity.java`, `activity_compose.xml`, `WebAppInterface.java`, `assets/editor/editor.html` | Là màn hình **duy nhất** cần JS (`contenteditable`). Hiện tạo lạnh `<WebView>` trực tiếp trong XML gây khựng mở màn hình. |
| **Quản lý bộ nhớ** | `MyApplication.java`, `AppContainer.java` | Chưa có `onTrimMemory()` / `onLowMemory()` và chưa có pool/cache chia sẻ giữa các màn hình. |

---

## 3. Đặc tả chi tiết 6 kỹ thuật cấu thành Trụ cột 4.1

Tổ chức package mới gọn gàng dưới:
- `com.socialapp.core.ui.blocks.model` — Các lớp dữ liệu `ContentBlock` bất biến
- `com.socialapp.core.ui.blocks.parser` — `HtmlBlockAstParser`
- `com.socialapp.core.ui.blocks.layout` — `BlockPrecomputer`, `BlockLayoutCache`, `TextPaintRegistry`, `MeasuredBlockSpec`
- `com.socialapp.core.ui.blocks.view` — Các Custom View phẳng (`SinglePassFeedPostView`, `SinglePassCommentView`, `SinglePassRichTextView`, `SinglePassQuoteView`, `InlineImageBlockView`, `DetailHeaderBlockView`, `DetailActionBlockView`, `CodeBlockView`, `TableBlockView`) + `ExploreByTouchHelper`
- `com.socialapp.core.ui.blocks.adapter` — `UnifiedBlockAdapter`, `ContentBlockDiffCallback`, `BlockWarmupEngine`, `UnifiedBlockViewPool`
- `com.socialapp.feature.compose.EditorWebViewPool` + `WebAppInterfaceProxy`

---

### Kỹ thuật 4.1.1 — Mô hình Khối nội dung phẳng thống nhất (`ContentBlock`)

Biến cả **Feed**, **PostDetail** và **Comments** thành cùng một mô hình danh sách tuyến tính `List<ContentBlock>` hiển thị trên `RecyclerView`:

```java
public interface ContentBlock {
    int TYPE_FEED_POST = 1;
    int TYPE_AD_SLOT = 2;
    int TYPE_DETAIL_HEADER = 3;
    int TYPE_RICH_TEXT = 4;     // h1..h4, p, ul/ol/li
    int TYPE_QUOTE = 5;         // blockquote
    int TYPE_INLINE_IMAGE = 6;  // img + optional figcaption
    int TYPE_CODE = 7;          // pre / code
    int TYPE_TABLE = 8;         // table (chỉ mount khi HTML có <table>)
    int TYPE_DETAIL_ACTION = 9; // source link + upvote/downvote/comments/factcheck
    int TYPE_COMMENT = 10;      // comment depth 0..2

    @NonNull String getBlockId();
    int getBlockType();
    int getContentHash();
    @Nullable Object getChangePayload(@NonNull ContentBlock newItem);
}
```

- **Feed / Search / Profile:** `FeedPostBlock` + `AdSlotBlock` (giữ nguyên quy tắc `AD_FREQUENCY = 5` của `FeedAdapter`).
- **PostDetail:** `DetailHeaderBlock` → chuỗi `[RichTextBlock | QuoteBlock | InlineImageBlock | CodeBlock | TableBlock]` (sinh từ `HtmlBlockAstParser`) → `DetailActionBlock` → `AdSlotBlock`.
- **Comments:** `CommentBlock` (gồm `CommentResource`, `depth` 0–2, `isRepliesExpanded`).

---

### Kỹ thuật 4.1.2 — Bộ phân tích HTML sang AST ngoài Main Thread (`HtmlBlockAstParser`)

Thay thế hoàn toàn `<WebView>` và `buildEditorialHtml()` trong `PostDetailActivity.java`:

1. **Nguyên tắc phân tích:**
   - Chạy **100% trên Worker Thread** (không bao giờ parse trên Main Thread).
   - **Tuyệt đối không dùng Regex** để tách thẻ HTML (vì Regex thất bại trên thẻ lồng nhau như `<div><div>A</div>B</div>` và có nguy cơ *catastrophic backtracking*).
   - Cài đặt **Streaming Tag-Stack HTML Parser** thuần Java (0 dependency ngoài, <400 LOC, có giải mã HTML entities `&amp;`, `&lt;`, `&gt;`, `&quot;`, `&nbsp;`, `&#...;`). *(Nếu trong quá trình test thấy HTML crawl từ backend quá dị dạng, có thể cân nhắc tùy chọn Jsoup, nhưng ưu tiên thuần Java trước để giữ APK nhẹ).*
2. **Tập thẻ hỗ trợ đầy đủ (khớp 100% `editor.html` + CSS `buildEditorialHtml()`):**
   - **Thẻ cấp khối (*Block-level*):**
     - `<h1>`, `<h2>` (`21sp` serif bold), `<h3>` (`19sp` serif bold), `<h4>` → `RichTextBlock` với `TextStyle.HEADING_H1..H4`.
     - `<p>`, `<div>`, `<br>` → `RichTextBlock` (`18sp` serif, `lineHeight 1.85`, đoạn đầu tiên `19sp` theo `.lead` / `p:first-of-type`).
     - `<ul>`, `<ol>`, `<li>` → `RichTextBlock` có tiền tố `• ` hoặc số thứ tự + thụt lề.
     - `<blockquote>` → `QuoteBlock` (nền `#F8FAFC`, thanh dọc trái `3dp` màu `#1E5AA8`, chữ serif nghiêng `#334155`).
     - `<img src="..." alt="...">` + `<figcaption>` (hoặc `<em>` caption ngay sau `<img>`) → `InlineImageBlock`.
     - `<pre>` → `CodeBlock` (nền `#EEF2F6`, monospace `14sp`, cuộn ngang được).
     - `<table>` (`<tr>`, `<th>`, `<td>`) → `TableBlock` (chỉ tạo khi gặp `<table>`).
   - **Thẻ nội dòng (*Inline-level* — KHÔNG tách thành block riêng!):**
     - `<b>`/`<strong>` → `StyleSpan(Typeface.BOLD)`
     - `<i>`/`<em>` → `StyleSpan(Typeface.ITALIC)`
     - `<u>` → `UnderlineSpan`
     - `<code>` (nội dòng) → `TypefaceSpan("monospace")` + `BackgroundColorSpan(0xFFEEF2F6)`
     - `<a href="...">` → custom `UrlClickableSpan(href)` (màu `#1E5AA8`, gạch chân, gọi callback mở `CustomTabsIntent`)
     - Gói toàn bộ vào `SpannableStringBuilder` của khối cha.
   - **Graceful Fallback cho thẻ HTML lạ:** Không được làm mất chữ hay crash — bỏ qua vỏ thẻ lạ và giữ nguyên nội dung văn bản bên trong thành `RichTextBlock` (`<p>`).
3. **Thay `NestedScrollView` bằng `RecyclerView` trên `PostDetailActivity`:**
   - Xóa `NestedScrollView` và `WebView` khỏi `activity_post_detail.xml`, thay bằng `<androidx.recyclerview.widget.RecyclerView android:id="@+id/post_detail_recycler_view" />`.
   - **`readingProgressBar`:** Gắn `RecyclerView.OnScrollListener` tính theo **pixel cuộn** (không tính theo số block vì sẽ bị nhảy giật cục):
     ```java
     int offset = rv.computeVerticalScrollOffset();
     int range = rv.computeVerticalScrollRange() - rv.computeVerticalScrollExtent();
     int progress = (range > 0) ? Math.min(100, Math.max(0, (int) ((offset * 100f) / range))) : 0;
     binding.readingProgressBar.setProgress(progress);
     ```
   - **Tóm tắt plain-text cho nút Fact-Check (`btnFactcheck`):** Trích trực tiếp từ các `RichTextBlock` đã parse sẵn, bỏ gọi `Html.fromHtml()` đồng bộ trên Main Thread ở `PostDetailActivity.java` line 122!

---

### Kỹ thuật 4.1.3 — Định hình văn bản ngoài Main Thread (`BlockPrecomputer` & L1 Cache)

1. **An toàn đa luồng cho `TextPaint` (`TextPaintRegistry`):**
   - **Cấm** dùng chung 1 biến `static TextPaint` có thể bị sửa đổi giữa nhiều Worker Thread (gây *race condition* đè cỡ chữ/font).
   - Tạo sẵn tập hằng **`TextPaint` bất biến (read-only)** theo từng `StyleId` (`FEED_CATEGORY`, `FEED_TITLE`, `FEED_BYLINE`, `FEED_SOURCE`, `DETAIL_TITLE`, `DETAIL_H2`, `DETAIL_H3`, `DETAIL_BODY`, `DETAIL_QUOTE`, `COMMENT_AUTHOR`, `COMMENT_BODY`...), tái tạo lại khi `density` hoặc `fontScale` thay đổi (hoặc dùng `ThreadLocal<TextPaint>`).
2. **Dựng `StaticLayout` bằng `StaticLayout.Builder` (hỗ trợ sẵn từ API 23 / `minSdk 24`) trên Worker Thread:**
   - Công thức chiều rộng khả dụng $W_{\text{avail}}$ tính trước từ `DisplayMetrics.widthPixels`:
     - **Feed Title:** $W_{\text{title}} = W_{\text{screen}} - 32\text{dp} - \mathbb{I}_{\text{hasThumb}} \cdot (104\text{dp} + 14\text{dp})$ (`maxLines = 3`, `TruncateAt.END`, `lineSpacingExtra = 3.5dp`, serif `17.5sp` bold).
     - **Comment Body (`depth` $\in \{0,1,2\}$):** $W_{\text{comment}}(d) = W_{\text{screen}} - 32\text{dp} - d \cdot 24\text{dp} - 34\text{dp (avatar)} - 10\text{dp (gap)}$ (`14sp`, `lineSpacingExtra = 3dp`).
     - **PostDetail Body / Quote:** $W_{\text{body}} = W_{\text{screen}} - 36\text{dp}$ (Quote trừ thêm padding trái/phải `40dp`).
   - Đồng thời gọi sẵn `DateTimeUtils.formatRelativeTime()` / `formatFullDateTime()` trên Worker Thread để Main Thread không phải parse chuỗi ngày giờ.
   - Cộng trừ từ `staticLayout.getHeight()` ra sẵn `totalHeight` và toàn bộ khung tọa độ `Rect` đóng gói vào đối tượng bất biến `MeasuredCardSpec` / `MeasuredCommentSpec` / `MeasuredTextBlockSpec`.
3. **Khóa L1 `BlockLayoutCache` (LRU) bắt buộc đủ 5 trường:**
   ```text
   CacheKey = (blockId, contentHash, availableWidthPx, fontScale, styleId)
   ```
   - Đủ 5 trường để: (a) xoay màn hình / chia đôi màn hình (`availableWidthPx`), (b) tăng cỡ chữ hệ thống (`fontScale`), và (c) cùng 1 bài viết ở Feed (`17.5sp / 3 dòng`) vs. PostDetail (`25sp / đủ dòng`) (`styleId`) không bao giờ đụng nhau.
4. **Resize Guard trong `onMeasure()`:**
   - Nếu `MeasureSpec.getSize(widthMeasureSpec) != spec.targetWidthPx` hoặc `fontScale` đổi (Cache Miss do vừa xoay máy / chia đôi màn hình), View lập tức dựng lại **1 `StaticLayout` mới** theo chiều rộng thực tế và cập nhật vào L1 Cache dưới khóa mới.

---

### Kỹ thuật 4.1.4 — Vẽ phẳng 1 lượt (`Single-Pass Custom View`), `RenderNode`, Hit-Testing & Accessibility

1. **Phẳng hóa `PostCardView` (19 View → 1 View) & `item_comment.xml` (17 View → 1 View):**
   - **`onMeasure()`:** $O(1)$ — chỉ kiểm tra Resize Guard rồi gọi `setMeasuredDimension(width, spec.totalHeight)`.
   - **`onDraw(Canvas)`:** Vẽ tuần tự 1 lượt `staticLayout.draw(canvas)`, `drawText`, `drawLine` (hairline divider), avatar & thumbnail (nạp ảnh bằng Glide `CustomTarget<Drawable>` kèm vẽ bo góc `4dp` / tròn `circleCrop` và gọi `invalidate()` khi ảnh về; *lưu ý*: đảm bảo hủy Glide target trong `onViewRecycled` để không hiển thị nhầm ảnh thẻ cũ).
   - **Tối ưu bằng `android.graphics.RenderNode` (API 29+, fallback vẽ `Canvas` trực tiếp trên API 24–28):**
     - Ghi toàn bộ phần giao diện **bán tĩnh** (chuyên mục, tiêu đề `StaticLayout`, byline, `voteScore`, `commentsCount`, đường kẻ) 1 lần vào `RenderNode` khi bind/đổi dữ liệu.
     - **Bắt buộc `beginRecording()` lại** khi nội dung thay đổi (ví dụ `voteScore` đổi `▲ 24 → ▲ 25` hoặc bình luận đổi `"Xem N phản hồi"` → `"Ẩn phản hồi"`).
     - **Vẽ hiệu ứng động từng khung hình (Material Ripple `selectableItemBackground`) BÊN NGOÀI `RenderNode`** (`rippleDrawable.draw(canvas)` trước/sau `canvas.drawRenderNode(renderNode)`), tuyệt đối không nhét ripple vào chung `RenderNode` tĩnh!
2. **Touch Hit-Testing trong `onTouchEvent(MotionEvent)`:**
   - Đảm bảo vùng chạm các nút nhỏ (`avatarRect`, `commentsRect`, `replyRect`, `loadRepliesRect`, `menuRect`) đạt tối thiểu `48dp` (touch slop padding) theo chuẩn Material.
   - **Thứ tự kiểm tra bắt buộc khi `ACTION_UP`:** Kiểm tra các vùng con cụ thể (`avatarRect`, `authorRect`, `commentsRect`, `replyRect`, `loadRepliesRect`, `menuRect`) **TRƯỚC** `cardRect` (vì vùng con nằm bên trong `cardRect`).
   - **Chạm link `<a href>` trong `SinglePassRichTextView` (hỗ trợ cả link ngắt qua 2 dòng):**
     ```java
     int line = layout.getLineForVertical((int) (y - textTop));
     int offset = layout.getOffsetForHorizontal(line, x - textLeft);
     UrlClickableSpan[] spans = spanned.getSpans(offset, offset, UrlClickableSpan.class);
     if (spans.length > 0) {
         listener.onLinkClick(spans[0].getUrl());
     }
     ```
3. **Accessibility (`ExploreByTouchHelper`):**
   - Gắn `ViewCompat.setAccessibilityDelegate(this, touchHelper)` trên cả `SinglePassFeedPostView` và `SinglePassCommentView`.
   - Khai báo đầy đủ **Virtual Accessibility Nodes** (`virtualViewId`, `boundsInParent` khớp `Rect`, `contentDescription` tiếng Việt đầy đủ, `ACTION_CLICK`) để TalkBack và Espresso tương tác 100% như View thật.
4. **Chống Layout Shift (CLS) trên `InlineImageBlockView`:**
   - Đặt sẵn khung tỷ lệ giữ chỗ cố định (ví dụ `16:9`, hoặc theo metadata `width/height` nếu có) với nền skeleton xám trước khi Glide tải xong ảnh để đoạn văn bên dưới không bị nhảy tụt vị trí đọc.

---

### Kỹ thuật 4.1.5 — `AsyncListDiffer` (`DiffUtil`) & Chuỗi Làm ấm 3 Tầng (`L1 → L2 → L3`)

1. **Thay `notifyDataSetChanged()` bằng `AsyncListDiffer<ContentBlock>`:**
   - Chạy thuật toán sai khác Myers' $O(N + D^2)$ trên Worker Thread cho cả `FeedAdapter` và `CommentsAdapter`.
   - Thực thi đúng hợp đồng 3 hàm trong `DiffUtil.ItemCallback<ContentBlock>`:
     - `areItemsTheSame(oldItem, newItem)` → so sánh `oldItem.getBlockId().equals(newItem.getBlockId())` (**phải trả `true` khi cùng bài/bình luận** để tránh `Removed + Inserted` gây nhấp nháy & mất payload).
     - `areContentsTheSame(oldItem, newItem)` → so sánh `getContentHash()` / các trường hiển thị (**trả `false`** khi có trường thay đổi).
     - `getChangePayload(oldItem, newItem)` → trả về **đối tượng delta nhỏ** (vd: `VotePayload`, `RepliesExpandedPayload`, `TitlePayload`) để `onBindViewHolder(holder, pos, payloads)` chỉ cập nhật cục bộ và chỉ re-record đúng phần cần thiết, không tải lại ảnh.
2. **Chuỗi Làm ấm 3 Tầng (`BlockWarmupEngine`):**
   - **L1 (Worker Thread):** Ngay khi `FeedRepository`, `PostDetailRepository`, `CommentsRepository` hoặc `PrefetchManager` nhận JSON, lập tức chạy `HtmlBlockAstParser` + `BlockPrecomputer` đẩy kết quả vào `BlockLayoutCache`.
   - **L2 (Worker / Glide):** Khi màn hình không cuộn, gọi `Glide.preload(targetW, targetH)` cho thumbnail các bài sắp hiện và ảnh đầu bài của `PostDetail`.
   - **L3 (Main Thread lúc rảnh — `IdleHandler` + Shared Pool):**
     - Khởi tạo **1 `UnifiedBlockViewPool` (`RecyclerView.RecycledViewPool`)** dùng chung cho `FeedFragment`, `SearchFragment`, `ProfileFragment` (và `maxRecycledViews` cấu hình hợp lý cho từng `BlockType`), bỏ qua `onCreateViewHolder()` khi chuyển tab.
     - Gắn `Looper.myQueue().addIdleHandler(...)` **sau khi khung hình đầu tiên đã vẽ** (tuyệt đối không chạy trong `HomeActivity.onCreate()` để tránh làm chậm Cold Start / TTFD) để tạo trước 3–5 `BlockViewHolder` trống đưa vào pool.
3. **Gắn `onTrimMemory()` tại `MyApplication.java`:**
   - `TRIM_MEMORY_RUNNING_MODERATE`: cắt 50% L1 `BlockLayoutCache` & tỉa bớt L3 Pool.
   - `TRIM_MEMORY_RUNNING_LOW` / `UI_HIDDEN`: xóa L1 dư, xả L3 Pool, gọi `Glide.trimMemory(level)` và hủy `EditorWebViewPool` nếu không có `ComposeActivity` đang mở.
   - `TRIM_MEMORY_RUNNING_CRITICAL` / `onLowMemory()`: `clear()` toàn bộ L1, L3 và `Glide.clearMemory()`.

---

### Kỹ thuật 4.1.6 — `EditorWebViewPool` cho `ComposeActivity` (Chống rò rỉ Activity)

1. Tạo singleton `EditorWebViewPool` trong `AppContainer`:
   - Làm ấm **duy nhất 1 `WebView`** khi app rảnh (`IdleHandler` sau khung hình đầu của `HomeActivity`) bằng **`new MutableContextWrapper(applicationContext)`**.
   - Tải trước `file:///android_asset/editor/editor.html` và gắn **`WebAppInterfaceProxy`** (lớp trung gian giữ delegate có thể xóa `clearDelegate()`, **không** gắn trực tiếp lambda bắt tham chiếu Activity vào `addJavascriptInterface()`).
2. Trong `activity_compose.xml`: thay `<WebView android:id="@+id/compose_editor_web_view" />` bằng `<FrameLayout android:id="@+id/compose_editor_container" />`.
3. Vòng đời trong `ComposeActivity`:
   - `onCreate()`: lấy WebView từ pool → `contextWrapper.setBaseContext(this)` → gắn callback vào `WebAppInterfaceProxy` → `addView` vào `compose_editor_container` → gọi `setHtml(...)` ngay (nếu đã warm xong).
   - `onDestroy()`: gỡ WebView khỏi `compose_editor_container` → gọi `setHtml('')` xóa dữ liệu cũ → `proxy.clearDelegate()` → trả **`contextWrapper.setBaseContext(applicationContext)`** → trả về pool (tuyệt đối không leak `ComposeActivity`).

---

## 4. Lộ trình triển khai cuốn chiếu đề xuất (4 bước, build xanh sau từng bước)

| Bước | Nội dung triển khai | Kiểm chứng bắt buộc (Gate) |
| :--- | :--- | :--- |
| **Step 1 — Core Foundation** | Tạo `ContentBlock`, `TextPaintRegistry`, `BlockLayoutCache` (khóa 5 trường), `BlockPrecomputer` (`StaticLayout.Builder` + format time), `UnifiedBlockViewPool`, `BlockWarmupEngine`, và nối `MyApplication.onTrimMemory()`. | Unit test `BlockLayoutCache` (đủ 5 khóa, không đụng Feed vs Detail), test đa luồng `TextPaintRegistry` không race condition, test công thức `W_title` và `W_comment(depth=0..2)`. |
| **Step 2 — Feed & Comments Single-Pass + DiffUtil** | Xây `SinglePassFeedPostView`, `SinglePassCommentView` (`RenderNode` API 29+ với ripple ngoài `RenderNode`, Hit-Testing `Rect` ưu tiên nút con trước `cardRect`, `ExploreByTouchHelper`), tích hợp `AsyncListDiffer` + Payload vào `FeedAdapter` & `CommentsAdapter`, chia sẻ `UnifiedBlockViewPool` cho `FeedFragment`/`SearchFragment`/`ProfileFragment`, gắn `IdleHandler`. | Unit test `ContentBlockDiffCallback` (đủ 3 hàm + payload); kiểm tra tay UI 1:1 với `view_post_card.xml` & `item_comment.xml`, click từng vùng, TalkBack/a11y, xoay màn hình (Resize Guard), đo `dumpsys gfxinfo` khi cuộn nhanh. |
| **Step 3 — HTML AST Parser & `PostDetailActivity`** | Xây `HtmlBlockAstParser` (Tag-Stack thuần Java + `SpannableStringBuilder` + `UrlClickableSpan` + fallback thẻ lạ), xây các block đọc bài (`DetailHeaderBlockView`, `SinglePassRichTextView` với link `line/offset`, `SinglePassQuoteView`, `InlineImageBlockView` giữ tỷ lệ chống CLS, `CodeBlockView`, `TableBlockView`, `DetailActionBlockView`), thay `NestedScrollView + WebView` trong `PostDetailActivity` & `activity_post_detail.xml` bằng `RecyclerView` + pixel `readingProgressBar`. | Unit test `HtmlBlockAstParserTest` phủ toàn bộ thẻ `editor.html` + `buildEditorialHtml()` + thẻ lồng nhau + thẻ lạ + link 2 dòng; đo thời gian mở `PostDetailActivity` & PSS RAM (xác nhận không còn tiến trình Chromium & hết chớp trắng). |
| **Step 4 — `EditorWebViewPool` cho `ComposeActivity`** | Xây `EditorWebViewPool` (`MutableContextWrapper`) + `WebAppInterfaceProxy`, thay `<WebView>` bằng `<FrameLayout>` trong `activity_compose.xml`, nối `onTrimMemory()` hủy pool khi RAM thấp. | Test mở/đóng `ComposeActivity` nhiều lần (tạo mới, sửa bài, chèn ảnh, lưu nháp, thoát không leak Activity, nội dung bài cũ không dính sang bài mới). |
