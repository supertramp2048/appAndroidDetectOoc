# TÀI LIỆU KIẾN THỨC NỀN TẢNG — TRỤ CỘT 4.1 (`SocialApp`)
## Unified Off-Main-Thread Flattened Block Rendering Architecture

> **Cách dùng tài liệu này:**
> Tài liệu được chia đúng theo **6 kỹ năng con** trong lộ trình học **Socratic Tutor**. Bạn có thể đọc trước **Mục 2** (hoặc đọc một lượt cả 6 mục) để nắm chắc nền tảng Android, sau đó quay lại chat để luyện hỏi–đáp phản biện lên mức **5/5** cho từng mục.

---

## MỤC 1 (ĐÃ ĐẠT 5/5): VSync & Đường găng Main Thread (*Critical Path*)

- **Nhịp VSync:** Màn hình làm tươi theo xung nhịp cố định $T_{\text{VSync}} = \frac{1000}{f}\text{ ms}$ (`16,67ms` ở 60Hz, `11,11ms` ở 90Hz, `8,33ms` ở 120Hz).
- **`Choreographer`:** Chỉ đánh thức Main Thread **1 lần ở đầu mỗi nhịp VSync** để chuẩn bị 1 khung hình; làm xong sớm thì nghỉ chờ tới nhịp tiếp theo (không cộng dồn giữa các khung).
- **Phân công đường ống:**
  - **Main Thread (Kiến trúc sư):** chạy `Input → Animation → Measure / Layout / Draw` để ghi **danh sách lệnh vẽ (`DisplayList` / `RenderNode`)**, không tự tô pixel.
  - **`RenderThread` (HWUI/Skia) → GPU (Thợ thi công):** dịch sang lệnh OpenGL ES / Vulkan và tô toàn bộ pixel thật (chữ, nền, bo góc, ảnh) ra bộ đệm màn hình (*Rasterization*).
- **Tại sao UI đơn luồng:** Cây `View` là trạng thái chia sẻ có thể bị sửa đổi (*mutable shared state*); cho nhiều luồng cùng sửa sẽ gây loạn tọa độ/đè hình (*race condition*), còn gắn khóa (`synchronized`) làm các luồng chờ nhau gây chậm vẽ.
- **Điều kiện đủ để không drop khung hình:** $T_{\text{Main}} + T_{\text{Render/GPU}} \le T_{\text{VSync}}$, đồng thời Main Thread không bị chặn chờ đồng bộ Worker Thread (`future.get()`) và không bị GC Stop-the-World làm gián đoạn.

---

## MỤC 2: View Flattening & Single-Pass Custom View

### 2.1. Bên trong hệ thống `View` truyền thống của Android hoạt động thế nào?
Trong Android XML thông thường:
- **`View`** là một nút lá vẽ được lên màn hình (như `TextView`, `ImageView`). Mỗi `TextView` là một đối tượng Java rất nặng (chứa hàng trăm thuộc tính cho con trỏ, chọn văn bản, padding, drawable, trạng thái focus...).
- **`ViewGroup`** là thùng chứa các `View` con (như `LinearLayout`, `MaterialCardView`, `ConstraintLayout`).
- Khi Android cần vẽ một `ViewGroup`, Main Thread phải đi đệ quy qua cả cây theo 3 pha:
  1. **`onMeasure(widthSpec, heightSpec)`:** Cha hỏi từng con *"mày cao/rộng bao nhiêu?"*. Đặc biệt, nếu `LinearLayout` có `layout_weight`, nó buộc phải gọi `measure()` của con **2 lần** (lần 1 đo kích thước gốc để tính phần dư, lần 2 chia phần dư theo `weight` rồi đo lại). Nếu lồng $D$ tầng `LinearLayout` có `weight`, số lượt gọi `onMeasure()` cho con trong cùng tăng thành $2^D$.
  2. **`onLayout(l, t, r, b)`:** Cha gán tọa độ chính xác cho từng con.
  3. **`onDraw(Canvas)`:** Cha gọi lần lượt từng con ghi lệnh vẽ vào `Canvas`.

**Thực tế trên `SocialApp`:**
- [view_post_card.xml](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/res/layout/view_post_card.xml) + [PostCardView.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/core/ui/PostCardView.java): **19 đối tượng `View`/`ViewGroup`**, sâu 5 tầng, 3 `MaterialCardView`, 3 `LinearLayout` có `weight`.
- [item_comment.xml](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/res/layout/item_comment.xml): **17 đối tượng `View`/`ViewGroup`**, có `LinearLayout` dùng `weight` lồng trong `LinearLayout` dùng `weight` ($2 \times 2 = 4$ lượt measure).

### 2.2. Tại sao `ConstraintLayout` tốt hơn `LinearLayout` lồng nhau nhưng vẫn thua Single-Pass?
- **`ConstraintLayout`** phẳng hóa được **độ sâu cây** (còn 1 tầng, tránh bùng nổ $2^D$ của `LinearLayout`).
- Nhưng `ConstraintLayout` vẫn giữ đủ **15–16 View con thật** trên mỗi thẻ (10 thẻ = **160 đối tượng View** trong RAM), vẫn phải đọc XML qua reflection (*inflate*), vẫn chạy bộ giải phương trình ràng buộc (*Cassowary solver*), và vẫn gọi tuần tự `measure → layout → draw` cho từng View con trên Main Thread.

### 2.3. Kiến trúc Single-Pass Custom View (Phẳng hóa hoàn toàn)
Thay vì tạo 19 View con, ta kế thừa trực tiếp từ **`View`** (không phải `ViewGroup`, **0 View con**). Toàn bộ thẻ chỉ là **1 đối tượng Java duy nhất** (`SinglePassFeedPostView` hoặc `SinglePassCommentView`) gồm **4 cơ chế cốt lõi**:

#### Cơ chế 1: Tách "tính bố cục" (Worker Thread) khỏi `onMeasure()` (Main Thread)
- Trên **Worker Thread**, ta KHÔNG chạm vào `View`. Ta chỉ chạy tính toán thuần dữ liệu: dựng `StaticLayout` (xem Mục 3) để lấy chiều cao chữ `titleLayout.getHeight()`, rồi dùng phép cộng/trừ số nguyên tính ra toàn bộ tọa độ khung chữ nhật (`Rect`) và tổng chiều cao `totalHeight`, đóng gói vào một đối tượng bất biến `MeasuredCardSpec`.
- Trên **Main Thread**, hàm `onMeasure()` không cần đo đệ quy gì cả — chỉ báo lại con số `totalHeight` đã tính sẵn trong $O(1)$:
```java
@Override
protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
    int width = MeasureSpec.getSize(widthMeasureSpec);
    int height = (spec != null) ? spec.totalHeight : 0;
    setMeasuredDimension(width, height); // O(1), gần như 0ms!
}
```

#### Cơ chế 2: Vẽ 1 lượt trong `onDraw(Canvas)` & Cache lệnh vẽ với `RenderNode` (API 29+)
- `Canvas` là "tờ giấy vẽ 2D" nhận lệnh vẽ hình chữ nhật (`drawRect`), đường kẻ (`drawLine`), ảnh (`drawBitmap`), chữ đơn dòng (`drawText`), và đoạn chữ nhiều dòng (`staticLayout.draw(canvas)`).
- Ví dụ rút gọn của `onDraw`:
```java
@Override
protected void onDraw(@NonNull Canvas canvas) {
    // 1. Vẽ nền / hiệu ứng nhấn ripple
    rippleDrawable.draw(canvas);
    // 2. Vẽ chữ chuyên mục (1 dòng)
    canvas.drawText(spec.categoryText, spec.categoryX, spec.categoryBaselineY, categoryPaint);
    // 3. Vẽ tiêu đề nhiều dòng từ StaticLayout đã đo sẵn
    canvas.save();
    canvas.translate(spec.titleRect.left, spec.titleRect.top);
    spec.titleLayout.draw(canvas);
    canvas.restore();
    // 4. Vẽ đường kẻ ngăn cách (hairline divider)
    canvas.drawLine(spec.padX, spec.dividerY, getWidth() - spec.padX, spec.dividerY, dividerPaint);
}
```
- **Tối ưu bằng `android.graphics.RenderNode` (Android 10 / API 29+):**
  Các phần tĩnh (chữ, chuyên mục, đường kẻ) chỉ cần ghi lệnh vẽ **1 lần** khi bind dữ liệu mới vào `RenderNode` (`Canvas rec = renderNode.beginRecording(); ...; renderNode.endRecording();`). Ở những khung hình sau (như khi cuộn hoặc chạy hiệu ứng nhấn), `onDraw()` chỉ gọi đúng 1 dòng `canvas.drawRenderNode(renderNode)` → RenderThread/GPU phát lại trực tiếp mà Main Thread gần như không tốn CPU! *(Trên Android 7–9 / API 24–28 rơi về vẽ `Canvas` trực tiếp bình thường).*

#### Cơ chế 3: Touch Hit-Testing trong `onTouchEvent(MotionEvent)`
- Vì không còn `TextView`/`ImageView` con để gọi `commentsCount.setOnClickListener(...)`, khi người dùng chạm vào thẻ, Android gọi `onTouchEvent(MotionEvent event)` của `SinglePassView` với tọa độ điểm chạm `(x, y)` (tính theo góc trên-trái của thẻ).
- Trong `MeasuredCardSpec`, ta đã tính sẵn các hình chữ nhật `Rect(left, top, right, bottom)`: `avatarRect`, `authorRect`, `commentsRect` (có nới rộng tối thiểu `48dp` cho vùng dễ bấm).
- Thứ tự kiểm tra khi nhả tay (`ACTION_UP`):
```java
int x = (int) event.getX();
int y = (int) event.getY();
if (spec.avatarRect.contains(x, y) || spec.authorRect.contains(x, y)) {
    listener.onAuthorClick(post);
} else if (spec.commentsRect.contains(x, y)) {
    listener.onCommentsClick(post);
} else {
    listener.onCardClick(post); // Vùng còn lại mở PostDetailActivity
}
```
- **Chạm link `<a href>` trong đoạn văn (`RichTextBlock`):** Với chữ có gắn `ClickableSpan`, ta chuyển `(x, y)` thành vị trí ký tự trong `StaticLayout` bằng 2 hàm chuẩn của Android:
  ```java
  int line = layout.getLineForVertical(y - textTop);
  int offset = layout.getOffsetForHorizontal(line, x - textLeft);
  ClickableSpan[] spans = spanned.getSpans(offset, offset, ClickableSpan.class);
  ```

#### Cơ chế 4: Trợ năng (*Accessibility*) với `ExploreByTouchHelper`
- Khi không còn View con thật, trình đọc màn hình **TalkBack** (và công cụ test **Espresso**) chỉ nhìn thấy 1 khối phẳng duy nhất, không biết bên trong có nút Tác giả hay nút Bình luận.
- Giải pháp chuẩn của Android là gắn một lớp kế thừa **`ExploreByTouchHelper`** vào View (`ViewCompat.setAccessibilityDelegate(view, helper)`). Nó khai báo danh sách **nút ảo (*Virtual Accessibility Nodes*)**: mỗi nút có `virtualViewId` (vd: `ID_AVATAR = 1`, `ID_COMMENTS = 2`), tọa độ `Rect`, mô tả đọc (`"Mở bình luận, 8 bình luận"`) và hỗ trợ hành động `ACTION_CLICK`. Không tạo thêm View thật nào mà TalkBack/Espresso vẫn tương tác như bình thường.

#### Ghi chú về phương án "Thuần Canvas 100%" vs. "Lai siêu phẳng 1 tầng"
- **Thuần Canvas 100% (`0` View con):** Nhẹ nhất về số View, tự dùng Glide `CustomTarget<Drawable>` để nạp Bitmap/Drawable vào khung `thumbnailRect` và gọi `invalidate()`.
- **Lai siêu phẳng 1 tầng (`1` Custom ViewGroup + `1–2` `ImageView` trực tiếp cho Avatar/Thumbnail):** Cắt từ 19 View xuống còn **3 View** (1 tầng phẳng), giữ toàn bộ sức mạnh vẽ chữ bằng `StaticLayout` + `Canvas`, đồng thời tận dụng thẳng `Glide.into(imageView)` và `Bitmap.Config.HARDWARE`.

---

## MỤC 3: Định hình chữ ngoài Main Thread (*Off-Main-Thread Text Shaping*)

### 3.1. Tại sao đo chữ tiếng Việt lại tốn CPU?
Khi bạn đưa một chuỗi tiếng Việt (ví dụ tiêu đề có dấu thanh ghép, chữ nghiêng/đậm, font `serif`) vào `TextView`, Android phải gọi xuống lớp C++ **Minikin + HarfBuzz** để:
1. Phân tích chuỗi ký tự UTF-16 và hướng đọc (BiDi).
2. **Text Shaping:** Ghép ký tự và dấu thành *glyph ID* trong tệp font + tính khoảng cách quang học giữa các cặp chữ (*kerning*).
3. **Line Breaking:** Tính toán ngắt dòng sao cho vừa chiều rộng cho phép $W_{\text{avail}}$, cắt tối đa `maxLines = 3` và chèn dấu ba chấm `...` (`TruncateAt.END`).

Chạy việc này trên Main Thread khi cuộn nhanh chiếm **50–75%** thời gian đo của mỗi thẻ!

### 3.2. `StaticLayout` và `PrecomputedTextCompat` là gì?
- **`StaticLayout`** (API 23+ dùng `StaticLayout.Builder`, tương thích hoàn toàn `minSdk 24` của `SocialApp`): là một đối tượng **bất biến (immutable)** chứa kết quả hoàn chỉnh sau khi HarfBuzz đã định hình và ngắt dòng xong (số dòng, chiều cao tổng `getHeight()`, vị trí từng glyph). Nó **không dính gì tới `View`**, chỉ nhận vào 3 tham số thuần túy: `(CharSequence text, TextPaint paint, int availableWidthPx)` → **tạo hoàn toàn an toàn trên Worker Thread!**
- **`PrecomputedTextCompat`:** API của AndroidX dành cho trường hợp vẫn dùng `TextView` thật: tính trước phần *Text Shaping* ở Worker Thread rồi truyền vào `AppCompatTextView.setTextMetricsParamsCompat()` + `setTextFuture()`. (Khi ta vẽ phẳng bằng `Canvas` trong 4.1, dùng thẳng **`StaticLayout.Builder`** còn nhanh và gọn hơn nữa vì không qua `TextView`).

### 3.3. Dự đoán chiều rộng $W_{\text{avail}}$ & Xử lý khi xoay màn hình / đổi cỡ chữ
Để dựng `StaticLayout` từ trước (khi dữ liệu vừa về ở Worker Thread), ta phải biết **chiều rộng khả dụng $W_{\text{avail}}$** bằng pixel (`DisplayMetrics.widthPixels` trừ padding và các khối cạnh bên):
- **Tiêu đề Feed (`FeedPostBlock`):**
  - Nếu có ảnh thumbnail bên phải (`104dp` + lề `14dp`): $W_{\text{title}} = W_{\text{screen}} - 32\text{dp} - 118\text{dp}$
  - Nếu không có ảnh thumbnail: $W_{\text{title}} = W_{\text{screen}} - 32\text{dp}$
  *(Vì $W_{\text{title}}$ của bài có ảnh hẹp hơn bài không ảnh, cùng 1 tiêu đề nhưng bài có ảnh có thể xuống nhiều dòng hơn → `titleLayout.getHeight()` và `totalHeight` khác nhau!)*
- **Nội dung Bình luận (`CommentBlock` ở độ sâu `depth = 0, 1, 2`):**
  $$W_{\text{comment}}(\text{depth}) = W_{\text{screen}} - 32\text{dp} - (\text{depth} \times 24\text{dp}) - 34\text{dp (avatar)} - 10\text{dp (gap)}$$

**Chuyện gì xảy ra khi người dùng xoay ngang màn hình, chia đôi cửa sổ (*Multi-window*), hoặc đổi cỡ chữ hệ thống (`fontScale`)?**
- Không phải là "không xoay được màn hình"! Xoay màn hình vẫn chạy bình thường, nhưng `StaticLayout` cũ được ngắt dòng cho chiều rộng dọc (vd: `1080px`) sẽ bị **lệch chiều rộng** (quá hẹp gây thừa khoảng trắng, hoặc quá rộng gây tràn chữ) so với chiều rộng mới (`2400px`).
- **Cách xử lý chuẩn (Width-Keyed Cache + Resize Guard):**
  1. Khóa lưu trong **L1 `BlockLayoutCache`** bắt buộc gồm đủ 4 thành phần:
     `CacheKey = (blockId, contentHash, availableWidthPx, fontScale)`
  2. Trong `onMeasure(widthMeasureSpec, ...)`, nếu chiều rộng thực tế `measuredWidth != spec.targetWidthPx` (Cache Miss do vừa xoay máy), View lập tức tính lại `StaticLayout` **đúng 1 lần** theo `measuredWidth` mới và cập nhật cache.

---

## MỤC 4: Ảo hóa Tài liệu HTML theo Khối (*AST-to-Block Virtualization* thay `WebView`)

### 4.1. Tại sao `<WebView height="wrap_content">` trong `NestedScrollView` lại cực kỳ tệ?
Trong [activity_post_detail.xml](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/res/layout/activity_post_detail.xml) và [PostDetailActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/post/PostDetailActivity.java):
1. **Gánh nặng khởi tạo Chromium:** Chỉ để đọc HTML tĩnh (dòng 159 thậm chí đã tắt JS: `setJavaScriptEnabled(false)`), Android vẫn phải dựng cả engine trình duyệt Chromium, giao tiếp liên tiến trình (IPC) sang Chromium Renderer Process, nạp Blink/CSSOM → tốn **30–60MB RAM** và gây khựng **200–400ms** kèm chớp trắng (*white flash*).
2. **Mất hoàn toàn khả năng ảo hóa (*Virtualization*):** Khi đặt `WebView` ở chế độ `layout_height="wrap_content"` bên trong `NestedScrollView`, `NestedScrollView` đòi hỏi biết tổng chiều cao của `WebView` ngay lập tức. Chromium bị ép **dàn trang và giữ bộ nhớ cho toàn bộ bài báo dài 40 đoạn văn + ảnh trong 1 lượt** thay vì chỉ dựng phần đang nhìn thấy.

### 4.2. Cơ chế AST-to-Block Virtualization (Giống Notion, Medium, Telegram Instant View)
Ta thay toàn bộ `NestedScrollView + WebView` bằng **1 `RecyclerView` duy nhất** và một bộ phân tích chạy trên Worker Thread:

1. **Bước 1 — Phân tích HTML sang AST (`HtmlBlockAstParser` trên Worker Thread):**
   - Không dùng Regex (vì Regex gãy trên thẻ lồng nhau và dễ treo CPU do *backtracking*). Dùng **bộ đọc tuần tự + ngăn xếp thẻ (*Streaming Tag-Stack Parser*)** (hoặc `Jsoup`) duyệt chuỗi `post.contentHtml`.
   - **Thẻ cấp khối (*Block tags*):** `<h1>..<h4>`, `<p>`, `<div>`, `<blockquote>`, `<ul>/<ol>/<li>`, `<img>` + `<figcaption>`, `<pre>`, `<table>` → tách thành các phần tử độc lập trong `List<ContentBlock>`:
     - `DetailHeaderBlock` (Category, Title `25sp`, Byline + Follow, Ảnh bìa)
     - `RichTextBlock` (Tiêu đề phụ, đoạn văn, danh sách)
     - `QuoteBlock` (Nền `#F8FAFC`, thanh trái `#1E5AA8`, chữ serif nghiêng)
     - `InlineImageBlock` (Ảnh trong bài + chú thích, giữ tỷ lệ khung chống nhảy layout)
     - `CodeBlock` / `TableBlock` (chỉ tạo khi bài thực sự có `<pre>` hoặc `<table>`)
     - `DetailActionBlock` (Nguồn bài, Upvote/Downvote, Bình luận, Fact-Check) + `AdSlotBlock`
   - **Thẻ nội dòng (*Inline tags*):** `<b>/<strong>`, `<i>/<em>`, `<u>`, `<code>`, `<a href="...">` → không tách khối mới mà áp thành `Span` (`StyleSpan`, `UnderlineSpan`, `ClickableSpan` mở `CustomTabsIntent`) trên `SpannableStringBuilder` của khối cha.
2. **Bước 2 — Ảo hóa khung nhìn (*Viewport Virtualization*) trên `RecyclerView`:**
   - Bài viết 40 khối chỉ có khoảng **4–5 khối** nằm trong màn hình tại một thời điểm. `RecyclerView` chỉ gắn View và vẽ đúng 4–5 khối đó; khi cuộn xuống, khối trôi khỏi đỉnh màn hình được tái chế ngay để vẽ khối mới ở đáy.
   - Thanh tiến độ đọc `readingProgressBar` (trước bám vào `NestedScrollView`) chuyển sang nghe `RecyclerView.OnScrollListener` tính theo `computeVerticalScrollOffset() / (computeVerticalScrollRange() - computeVerticalScrollExtent())`.
   - **An toàn với HTML lạ:** Các thẻ không nhận diện được sẽ giữ lại phần chữ thuần (*graceful fallback*) để không bao giờ bị mất nội dung bài báo.

---

## MỤC 5: `DiffUtil` (Myers' $O(ND)$) & Chuỗi Làm ấm 3 Tầng (`L1 → L2 → L3`)

### 5.1. Tại sao `notifyDataSetChanged()` gây giật & `AsyncListDiffer` (`DiffUtil`) giải quyết thế nào?
Hiện tại [FeedAdapter.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/feed/FeedAdapter.java#L38) và [CommentsAdapter.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/comments/CommentsAdapter.java#L55) đều gọi `notifyDataSetChanged()`.
- **Vấn đề của `notifyDataSetChanged()`:** Nói với `RecyclerView` rằng *"toàn bộ dữ liệu đã mất hiệu lực, không biết cái nào cũ cái nào mới"* → `RecyclerView` buộc hủy gắn và đo/vẽ lại toàn bộ các item đang hiển thị trên màn hình (kể cả khi `PageLoader.loadNext()` chỉ nối thêm 10 bài ở cuối hoặc người dùng chỉ bấm Upvote 1 bài!).
- **Cơ chế của `DiffUtil` / `AsyncListDiffer`:**
  - Chạy **thuật toán sai khác của Eugene W. Myers** (độ phức tạp $O(N + D^2)$, với $D$ là số phần tử thay đổi) **trên Worker Thread** để so sánh danh sách cũ và mới qua 3 hàm:
    1. `areItemsTheSame(oldItem, newItem)`: so sánh định danh (`blockId`) — biết đây có phải cùng một bài/khối không.
    2. `areContentsTheSame(oldItem, newItem)`: so sánh nội dung (`contentHash` / các trường hiển thị) — biết nội dung bên trong có đổi không.
    3. `getChangePayload(oldItem, newItem)`: trả về chính xác **phần nhỏ vừa đổi** (vd: chỉ đổi `voteScore` hoặc `isRepliesExpanded`) để cập nhật cục bộ (*Partial Bind*) mà không phải vẽ lại ảnh hay `StaticLayout` tiêu đề!
  - Sau khi tính xong ở luồng nền, nó chỉ bắn đúng lệnh tối thiểu về Main Thread (`notifyItemRangeInserted(10, 10)` hoặc `notifyItemChanged(pos, payload)`).

### 5.2. Cơ chế Làm ấm 3 Tầng (`L1 → L2 → L3`)
Khai thác tính cục bộ về **không gian** (bài sắp cuộn tới) và **thời gian** (dữ liệu vừa được Tầng 3 Prefetch kéo về):

1. **Tầng L1 — Data + AST + `StaticLayout` Cache (RAM):**
   - Ngay khi `Repository.load()` hoặc `PrefetchManager` nhận JSON trên luồng nền, `BlockWarmupEngine` parse sẵn HTML AST và tính sẵn `StaticLayout` + `MeasuredCardSpec`, cất vào `LruCache` theo khóa `(blockId, contentHash, widthPx, fontScale)`.
2. **Tầng L2 — Bitmap / Texture Cache (Glide Preload):**
   - Khi `RuntimeArbiter` báo màn hình đang rảnh (không cuộn), gọi `Glide.preload(targetW, targetH)` cho thumbnail và ảnh đầu bài kế tiếp để ảnh đã giải mã sẵn trong bộ đệm.
3. **Tầng L3 — Shared `RecycledViewPool` + `MessageQueue.IdleHandler`:**
   - **Shared Pool:** `FeedFragment`, `SearchFragment`, `ProfileFragment`, `ProfileActivity` dùng chung **một `RecyclerView.RecycledViewPool`** (`UnifiedBlockViewPool`) để chuyển tab không phải tạo mới ViewHolder.
   - **`IdleHandler` Pre-allocation:** `Looper.myQueue().addIdleHandler(...)` chỉ chạy khi Main Thread thực sự rảnh (không có khung hình hay sự kiện chạm nào đang chờ) → tạo sẵn 3–5 `BlockViewHolder` trống bỏ vào Pool, giúp lần cuộn đầu tiên đạt **0 lần `onCreateViewHolder()`**.

---

## MỤC 6: `EditorWebViewPool` (`ComposeActivity`) & Ranh giới Đánh đổi

### 6.1. Tại sao vẫn giữ `WebView` cho `ComposeActivity`, và làm sao làm ấm không bị Leak?
- [ComposeActivity.java](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/java/com/socialapp/feature/compose/ComposeActivity.java) dùng [editor.html](file:///c:/Users/ADMIN/Desktop/Bai%20tap%20lon/appAndroidDetectOoc/app/src/main/assets/editor/editor.html) có thanh công cụ định dạng `contenteditable` chạy JavaScript (`document.execCommand`, `AndroidBridge`). Thay cả trình soạn thảo WYSIWYG này bằng Native là đánh đổi quá đắt và không cần thiết.
- **Kỹ thuật Pre-warmed Singleton `EditorWebViewPool`:**
  - Nếu khởi tạo `new WebView(composeActivity)` rồi cất vào Singleton Pool, thì sau khi đóng `ComposeActivity`, Singleton vẫn giữ tham chiếu mạnh tới `composeActivity` (qua `WebView.mContext` **và** qua `WebAppInterface` chứa lambda trỏ về Activity!) → **Memory Leak toàn bộ `ComposeActivity`!**
  - **Cách làm đúng chuẩn Production:**
    1. Tạo sẵn duy nhất **1 `WebView`** ở lúc app rảnh bằng **`new MutableContextWrapper(applicationContext)`** và load trước `editor.html`.
    2. Gắn một lớp trung gian **`WebAppInterfaceProxy`** vào `addJavascriptInterface()` (proxy này giữ tham chiếu mềm/có thể xóa `delegate = null` thay vì gắn trực tiếp lambda của Activity).
    3. Khi mở `ComposeActivity`: gọi `contextWrapper.setBaseContext(composeActivity)`, gán callback vào proxy, gắn `WebView` vào `FrameLayout`, gọi `setHtml(...)` (~15ms thay vì 300–400ms).
    4. Khi `ComposeActivity.onDestroy()`: gỡ khỏi `FrameLayout`, xóa trắng nội dung (`setHtml('')`), đặt `proxy.clearDelegate()`, và trả **`contextWrapper.setBaseContext(applicationContext)`** để GC giải phóng hoàn toàn `ComposeActivity`!
    5. Khi `RuntimeArbiter` báo thiếu RAM (`TRIM_MEMORY_RUNNING_LOW`), nếu `ComposeActivity` đang đóng thì gọi `webView.destroy()` để trả lại ~40MB RAM cho hệ điều hành.

### 6.2. Ranh giới đánh đổi của Kiến trúc 4.1 (Khi nào NÊN và KHÔNG NÊN dùng?)
- **NÊN dùng:** Danh sách cuộn mật độ cao lặp lại nhiều lần (Feed, Search, Profile, Comments) và nội dung đọc tuyến tính dạng bài báo/HTML tĩnh (`PostDetailActivity`).
- **KHÔNG NÊN dùng:** Trang web động chạy nhiều JavaScript/CSS3 phức tạp, biểu mẫu tương tác web, `<iframe>` bên thứ ba, hoặc trình soạn thảo WYSIWYG HTML (`ComposeActivity`).
- **Chi phí đánh đổi:** Code Custom View phẳng phức tạp hơn XML, phải tự viết Hit-Testing (`Rect`), Ripple và `ExploreByTouchHelper` — nên chỉ áp dụng cho các màn hình nằm trên đường nóng hiệu năng (*hot paths*).
