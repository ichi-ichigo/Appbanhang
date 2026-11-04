# Kế hoạch nâng cấp Smarteshop thành hệ thống bán hàng hoàn chỉnh

> Mục tiêu: nâng cấp ứng dụng bán giày hiện tại thành một hệ thống có thể vận hành thực tế bằng **một ứng dụng Android native duy nhất** (`com.example.appbanhang`).
>
> Người dùng đăng nhập chung một màn hình. Sau khi Firebase xác thực, app đọc role từ Firebase Auth custom claims để điều hướng/quyền truy cập:
>
> - `customer`: chỉ dùng khu mua sắm.
> - `staff`, `inventory_manager`, `marketing`, `admin`, `super_admin`: thấy thêm **khu quản trị native trong cùng app**, đúng theo quyền được cấp.
>
> `web-admin/` **không phải sản phẩm quản trị chính thức** sau nâng cấp. Chỉ giữ tạm làm tư liệu/backup cho đến khi khu quản trị trong app nghiệm thu, sau đó xóa khỏi bản phát hành hoặc chuyển sang kho lưu trữ.

---

## 1. Hiện trạng đã kiểm tra

### Đang có

- App Android native Java + XML, `minSdk 28`, Firebase Authentication, Firestore, Storage, FCM, Glide và SQLite.
- Luồng khách hàng cơ bản: đăng ký/đăng nhập, trang chủ, tìm kiếm, chi tiết sản phẩm, yêu thích, giỏ hàng, voucher, địa chỉ, đặt hàng, lịch sử đơn, hồ sơ.
- Dữ liệu Firebase đang có các collection chính: `products`, `banners`, `vouchers`, `users`, `cart/{uid}/items`, `orders`.
- Thư mục `web-admin/` đang thao tác sản phẩm qua Firebase Web SDK.

### Các điểm cần xử lý trước khi mở rộng

| Mức độ | Phát hiện | Rủi ro/cách xử lý |
|---|---|---|
| Khẩn cấp | `firestore.rules` đang cho mọi người `write`, `update`, `delete` ở nhiều collection; đơn hàng và thông tin người dùng cũng bị đọc/sửa quá rộng. | Không phát hành với rules này. Đưa phân quyền role vào Firebase Auth custom claims và chỉ cho backend/admin đã xác thực ghi dữ liệu nhạy cảm. |
| Khẩn cấp | App khách tự tạo đơn, tự tăng lượt voucher, và giá/tổng tiền được lấy từ client. | Tạo đơn, trừ tồn, dùng voucher phải chạy bằng Cloud Functions/transaction ở server để không thể sửa giá, dùng quá số lượng hoặc oversell. |
| Cao | “Thanh toán QR” hiện chỉ là hiển thị QR rồi người dùng tự bấm xác nhận. | Chỉ xem là chuyển khoản chờ đối soát. Tích hợp cổng thanh toán có callback/webhook trước khi gán `PAID`. |
| Cao | `products` dùng cả field `id` kiểu `int` lẫn document ID; đơn hàng dùng ID SQLite cục bộ. | Chuẩn hóa document ID do server tạo/ULID, giữ mã hiển thị riêng (`productCode`, `orderCode`). |
| Cao | Chưa thấy luồng trừ/hoàn tồn kho nguyên tử và lịch sử thay đổi tồn. | Quản lý theo SKU/biến thể, transaction và collection nhật ký kho. |
| Trung bình | Mã app tập trung ở Activity/manager, đồng thời dùng SQLite và Firestore. | Chuyển dần sang kiến trúc lớp dữ liệu rõ ràng, một nguồn dữ liệu chuẩn và offline cache có kiểm soát. |
| Trung bình | Tìm kiếm Firestore hiện là prefix theo `name`, chưa phù hợp tìm không dấu, theo mã, thương hiệu, bộ lọc. | Dùng Algolia/Meilisearch/Typesense hoặc Cloud Functions tạo chỉ mục; chỉ dùng Firestore cho truy vấn lọc đơn giản. |

Các điểm trên được thấy tại `app/build.gradle.kts`, `firestore.rules`, `PaymentActivity.java`, `FirestoreRepository.java` và `web-admin/`.

---

## 2. Kiến trúc đích

```text
                         Smarteshop Android APK
                 ┌─────────────────────────────────┐
Đăng nhập chung ─►  Role gate / điều hướng          │
                 │  customer  → Khu mua sắm         │
                 │  staff+    → Khu quản trị native │
                 └───────────────┬─────────────────┘
                                 │
              Firebase Auth + FCM + HTTPS / Callable Cloud Functions
                                 │
       Firestore + Storage + Analytics + Crashlytics + Payment webhook
```

### Cấu trúc Gradle đề xuất

```text
Appbanhang/
├── app/                    # Một APK: khu khách + khu quản trị theo role
├── core-model/             # DTO/model, enum dùng chung
├── core-data/              # Firebase API, repository, Room cache, mapper
├── core-ui/                # theme, component, utility dùng chung (nếu cần)
├── functions/              # Firebase Cloud Functions (TypeScript)
├── firestore.rules
├── storage.rules
└── docs/
```

Không cần tách toàn bộ ngay từ đầu. Giữ một module `:app`, rồi chỉ tách `core-model`/`core-data` khi code dùng chung đủ nhiều. Một APK cần có:

- Một `applicationId` hiện tại: `com.example.appbanhang`; một Firebase Android app, một signing/release pipeline.
- Một màn hình login/đăng ký chung. Firebase xác thực xong phải force refresh ID token, kiểm tra `role` claim và tải hồ sơ.
- Điều hướng theo role: `customer` vào trang chủ khách; role nhân viên/admin vào dashboard quản trị (có thể có nút chuyển sang chế độ khách nếu nghiệp vụ cần).
- Route quản trị không được đăng ký như launcher/exported entry point công khai; mỗi route/use case kiểm role lần nữa, không chỉ ẩn menu.
- Giao diện Android native. Có thể chọn **Kotlin + Jetpack Compose** cho màn hình mới; app khách XML cũ được chuyển dần, không cần rewrite một lần.

### Kiến trúc code

- UI: Compose + ViewModel + StateFlow cho phần mới; XML cũ chỉ gọi ViewModel/repository, không gọi Firestore trực tiếp từ Activity.
- Domain: use case rõ ràng, ví dụ `CreateOrder`, `ChangeOrderStatus`, `AdjustInventory`, `CreateVoucher`.
- Data: Repository che giấu Firebase/Room/API; DTO Firestore tách khỏi model UI/domain.
- Dependency injection: Hilt.
- Cục bộ: Room cho catalog, giỏ, đơn đã xem; DataStore cho thiết lập/token không nhạy cảm. Không lưu mật khẩu, private key hay quyền admin ở client.
- Tác vụ nền: WorkManager cho đồng bộ có retry, upload ảnh và gửi sự kiện; không dùng worker để tự gán thanh toán thành công.

---

## 3. Chuẩn hóa nghiệp vụ và dữ liệu

### 3.1. Role và quyền

| Role | Quyền chính |
|---|---|
| `customer` | Xem catalog, quản lý giỏ/địa chỉ của chính mình, đặt đơn qua server, xem đơn của mình, đánh giá sản phẩm đủ điều kiện. |
| `staff` | Xem và xử lý đơn được phân công, không được sửa cấu hình, voucher hoặc xóa sản phẩm. |
| `inventory_manager` | Quản lý sản phẩm, SKU, tồn kho, nhập/xuất kho; không được duyệt hoàn tiền. |
| `marketing` | Banner, voucher, chiến dịch; chỉ đọc đơn ở mức cần thiết. |
| `admin` | Toàn quyền vận hành theo audit log. |
| `super_admin` | Quản lý role/nhân viên và cấu hình nhạy cảm; giới hạn số lượng tài khoản. |

- Role phải nằm trong **Firebase Auth custom claims**, được cấp/thu hồi bằng Cloud Function chạy bằng quyền quản trị; không lấy role chỉ từ document `users` do client có thể sửa.
- Mỗi thao tác quan trọng phải có `actorUid`, thời gian server, trước/sau thay đổi và lý do trong `auditLogs`.
- Khu quản trị kiểm tra claim lúc mở app, sau refresh token và trước các action nhạy cảm. Bị thu quyền thì rời khỏi khu quản trị/khóa phiên ngay.

### 3.2. Collection/schema khuyến nghị

| Đường dẫn | Field quan trọng | Ghi chú |
|---|---|---|
| `users/{uid}` | `profile`, `roleSnapshot`, `status`, `createdAt`, `updatedAt` | `roleSnapshot` chỉ phục vụ hiển thị; quyền thật là custom claim. |
| `products/{productId}` | `productCode`, `name`, `brandId`, `categoryId`, `status`, `description`, `media`, `ratingSummary`, `createdAt` | Không lưu stock tổng ở đây làm nguồn quyết định. |
| `products/{productId}/skus/{skuId}` | `skuCode`, `size`, `color`, `price`, `compareAtPrice`, `stockOnHand`, `reservedQuantity`, `isActive` | Mỗi size/màu là một SKU. |
| `inventoryMovements/{id}` | `skuId`, `type`, `quantityDelta`, `reason`, `referenceType`, `referenceId`, `actorUid`, `createdAt` | Bất biến, không sửa/xóa; dùng đối soát tồn kho. |
| `carts/{uid}` | `items`, `updatedAt` | Chỉ là giỏ tạm; giá cuối cùng luôn tính lại ở server. |
| `orders/{orderId}` | `orderCode`, `customerUid`, snapshot người nhận, `items`, các khoản tiền, `status`, `payment`, `timeline` | Lưu snapshot tên/giá/SKU tại thời điểm đặt; không phụ thuộc sản phẩm sau này. |
| `paymentTransactions/{id}` | `orderId`, `provider`, `providerTransactionId`, `amount`, `status`, `rawEventRef`, timestamps | Chỉ backend/callback payment ghi. |
| `vouchers/{voucherId}` | điều kiện, ngân sách/lượt, thời gian, `usageCount`, `status`, `eligible...` | Đổi thông qua server transaction; lưu `voucherRedemptions`. |
| `banners/{bannerId}` | ảnh, deeplink, thời gian hiển thị, thứ tự, trạng thái | Kiểm tra link trước khi publish. |
| `reviews/{reviewId}` | `orderId`, `productId`, rating, nội dung, media, status | Chỉ khách đã nhận hàng mới tạo; có moderation. |
| `notifications/{uid}/items/{id}` | type, deeplink, readAt, payload đã lọc | Không đưa dữ liệu nhạy cảm trong FCM payload. |
| `auditLogs/{id}` | actor, action, target, before/after, reason, createdAt | Backend ghi, append-only. |
| `appConfig/{key}` | cấu hình giao hàng, nội dung, feature flags | Có version và người sửa. |

### 3.3. Chuẩn trạng thái

Không dùng text tự do như `"Dang xu ly"` làm logic. Dùng enum không dấu/tiếng Anh, UI tự dịch tiếng Việt:

```text
Order: PENDING_PAYMENT → CONFIRMED → PACKING → SHIPPED → DELIVERED
                       ↘ PAYMENT_FAILED / CANCELLED / RETURN_REQUESTED
Payment: UNPAID | PENDING | PAID | FAILED | REFUNDED | PARTIALLY_REFUNDED
Product: DRAFT | ACTIVE | HIDDEN | ARCHIVED
```

Mọi chuyển trạng thái có bảng transition hợp lệ. Ví dụ `DELIVERED` không quay thẳng về `PACKING`; hoàn hàng đi qua `RETURN_REQUESTED` rồi `RETURNED/REFUNDED`.

### 3.4. Tiền, thời gian và mã

- Tiền dùng số nguyên đơn vị VND (`long`), không dùng `double` để tính đơn hàng/thanh toán.
- Timestamp dùng server (`Timestamp`); định dạng theo `vi-VN` chỉ ở UI.
- ID document sinh bằng backend/ULID; mã hiển thị dạng `ORD-20260908-XXXX`, `SKU-NIKE-AF1-42-WHT`.
- Thêm version schema/migration note. Dữ liệu cũ phải map từ `id`, `orderId`, `orderStatus`, `totalAmount` sang schema mới bằng script có log và bản backup.

---

## 4. Những Cloud Functions bắt buộc

| Function/API | Nhiệm vụ | Kiểm soát bắt buộc |
|---|---|---|
| `createOrder` | Nhận SKU, số lượng, voucher, địa chỉ; đọc giá server, khóa/trừ tồn transaction, tính phí và tạo đơn. | Auth customer, validate input, idempotency key, rate limit. |
| `cancelOrder` | Hủy khi trạng thái cho phép và hoàn tồn/voucher theo chính sách. | Chủ đơn hoặc role được phép; idempotent. |
| `changeOrderStatus` | Admin/staff cập nhật trạng thái và timeline. | RBAC, transition hợp lệ, audit log, gửi FCM. |
| `adjustInventory` | Nhập/xuất/kiểm kê tồn và tạo movement. | Chỉ role kho/admin, số âm có lý do, audit. |
| `redeemVoucher` | Xác minh điều kiện và tăng usage cùng transaction tạo đơn. | Không tin discount/usage từ client. |
| `createPayment` | Tạo transaction/cổng thanh toán và trả deeplink/URL an toàn cho app. | Kiểm tra order/customer/amount server. |
| `paymentWebhook` | Nhận callback nhà cung cấp, xác thực chữ ký, cập nhật payment/order. | Secret chỉ ở server, chống replay, log raw event đã che dữ liệu nhạy cảm. |
| `setStaffRole` | Cấp hoặc thu custom claim. | Chỉ `super_admin`, audit bắt buộc. |
| `publishNotification` | Gửi FCM theo đơn, user hoặc campaign đã chọn. | Kiểm tra role/segment và nội dung. |
| Scheduled jobs | Hết hạn voucher/banner, nhắc đơn chưa thanh toán, tổng hợp báo cáo. | Timezone rõ ràng, retry, giám sát lỗi. |

Tất cả endpoint phải trả lỗi chuẩn, có request ID và không lộ secret/stack trace. Thêm App Check cho Android, rate limit và alert cho tỷ lệ lỗi bất thường.

---

## 5. Khu quản trị native trong cùng ứng dụng Android

### 5.1. Quy tắc sản phẩm

- Khu quản trị là các screen/route Android native trong chính module `:app`; **không tạo app thứ hai, không dùng WebView**, không nhúng dashboard HTML và không mở trang web quản trị thay thế.
- Sau đăng nhập, gọi `getIdToken(true)` để nhận claim mới nhất. App chuyển tới `CustomerHome` cho `customer`, hoặc `AdminDashboard` cho role nhân viên/admin. Nếu tài khoản có cả hai nhu cầu, hiển thị mục `Chuyển sang mua sắm`/`Chuyển sang quản trị` theo quyền.
- Menu/tab `Quản trị` chỉ xuất hiện khi role phù hợp. Tuy nhiên mỗi ViewModel/use case/Cloud Function vẫn kiểm role ở server; ẩn menu chỉ là trải nghiệm, không phải bảo mật.
- Khuyến nghị Kotlin + Jetpack Compose + Material 3 cho khu admin, tối ưu tablet (navigation rail/drawer, bảng có filter), vẫn chạy tốt trên điện thoại. App khách XML hiện có được chuyển dần khi chạm tới.
- Có session timeout, refresh token khi app quay lại foreground và sau thay đổi role; hỗ trợ biometric chỉ để mở lại phiên đã đăng nhập, không thay thế Firebase Auth.
- Khi logout, đổi tài khoản hoặc bị thu role: xóa cache widget/admin, xóa back stack route quản trị và điều hướng lại login hoặc khu khách theo claim mới.

### 5.2. Các màn hình admin cần có

| Nhóm | Màn hình/chức năng | Tiêu chí hoàn thành |
|---|---|---|
| Bảo mật | Login, quên mật khẩu, kiểm tra role, thiết bị không có quyền | Customer đăng nhập app chỉ vào khu mua sắm; route/API quản trị bị chặn. Token role hết hiệu lực thì không còn thao tác quản trị được. |
| Dashboard | Doanh thu hôm nay/7 ngày/30 ngày, số đơn theo trạng thái, sản phẩm sắp hết, biểu đồ, đơn cần xử lý | Chỉ số lấy từ aggregation server, chọn khoảng ngày, có trạng thái tải/lỗi/rỗng. |
| Đơn hàng | Danh sách phân trang, lọc theo trạng thái/thời gian/thanh toán, tìm mã đơn/SĐT, chi tiết timeline | Chuyển trạng thái đúng role, nhập mã vận đơn, gửi thông báo, log audit. |
| Sản phẩm | Danh sách/tìm/lọc, tạo/sửa/ẩn/lưu nháp, upload nhiều ảnh, xem trước | Validate đầy đủ, không xóa cứng nếu đã phát sinh đơn; `ARCHIVED` thay vì delete. |
| SKU & kho | Size/màu/giá/ảnh từng SKU, nhập/xuất/kiểm kê, cảnh báo tồn thấp | Tồn thay đổi bằng transaction và có `inventoryMovements`. |
| Danh mục | Brand, category, size guide, thuộc tính | Không cho xóa khi còn sản phẩm dùng; chuyển archive hoặc yêu cầu thay thế. |
| Khách hàng | Danh sách, chi tiết tổng quan đơn/chi tiêu, trạng thái tài khoản | Che dữ liệu nhạy cảm; không hiển thị mật khẩu/token; quyền theo role. |
| Voucher | Tạo điều kiện, thời gian, đối tượng, lượt dùng/budget, bật/tắt, báo cáo dùng | Server kiểm tra điều kiện lúc checkout, tránh oversubscription. |
| Banner/CMS | Banner có lịch chạy, deeplink, thứ tự, preview | Publish/unpublish, kiểm tra media/deeplink, audit. |
| Thông báo | Mẫu FCM, gửi theo user/segment, preview và lịch gửi | Có confirm trước bulk send, limit và thống kê delivery/open. |
| Báo cáo | Doanh thu, đơn, conversion, top SKU, tồn, voucher, xuất CSV | Dữ liệu tính server; CSV phân quyền và có audit download. |
| Cài đặt | Phí ship, ngưỡng freeship, thông tin nhận QR/cổng payment, feature flags | Chỉ admin/super_admin sửa; version config và rollback. |
| Quản trị | Nhân viên/role, audit log, phiên bản app | Chỉ super_admin quản lý quyền; không thể tự nâng quyền. |

### 5.3. Luồng admin quan trọng

**Tạo sản phẩm:** DRAFT → thêm media Storage → khai báo SKU/giá/tồn → validate → preview → ACTIVE. Khi sản phẩm đã có đơn, chỉ chỉnh thông tin cho phép; giá/ảnh trong đơn cũ vẫn là snapshot.

**Xử lý đơn:** Dashboard báo đơn mới → nhân viên mở chi tiết → `CONFIRMED` → `PACKING` → nhập đơn vị vận chuyển/mã vận đơn → `SHIPPED` → `DELIVERED`. Mỗi bước là function server, ghi timeline/audit và FCM cho khách.

**Điều chỉnh tồn:** Chọn SKU → chọn nhập/xuất/kiểm kê → nhập số và lý do → xác nhận → server ghi `inventoryMovements` và cập nhật stock transaction → dashboard cảnh báo thấp cập nhật.

---

## 6. Nâng cấp ứng dụng khách

### P0 — cần có để vận hành an toàn

- Đăng nhập Firebase hoàn chỉnh: xác minh email, đổi mật khẩu, xóa tài khoản theo chính sách, điều khoản/quyền riêng tư.
- Checkout server-side: xác nhận địa chỉ, phí giao, tồn SKU, voucher, giá snapshot và đơn idempotent.
- Thanh toán COD + cổng thanh toán thật. Với QR chuyển khoản, chỉ `PAID` khi webhook có chữ ký hợp lệ hoặc admin đối soát có audit.
- Theo dõi đơn thời gian thực: trạng thái, timeline, mã vận đơn, nút hủy chỉ ở trạng thái được phép.
- Đồng bộ giỏ theo tài khoản, không mất khi đổi thiết bị; UI offline, retry và thông báo lỗi rõ ràng.
- Notification FCM/deeplink: đơn mới, thanh toán, giao hàng, voucher; cho phép bật/tắt theo loại.

### P1 — tăng trải nghiệm và doanh thu

- Danh mục, filter size/màu/brand/khoảng giá/khuyến mãi/còn hàng, sắp xếp; tìm kiếm tiếng Việt không dấu và theo mã SKU.
- SKU thực: khách chọn size/màu trước khi thêm giỏ; báo hết hàng/chỉ còn ít; size guide.
- Trang sản phẩm: gallery zoom, mô tả chuẩn hóa, đánh giá đã mua, Q&A, gợi ý sản phẩm liên quan và recently viewed.
- Địa chỉ nhiều nơi, đặt mặc định, kiểm tra số điện thoại; ước tính phí/thời gian giao hàng.
- Wishlist đồng bộ cloud, back-in-stock notification.
- Voucher wallet: điều kiện minh bạch, voucher phù hợp được gợi ý; áp lại ở server khi thanh toán.
- Referral/loyalty tiers chỉ triển khai sau khi đơn/hoàn tiền đã đáng tin cậy.

### P2 — nâng cao

- Recommendation dựa trên xem/mua (ban đầu rule-based, sau đó cá nhân hóa với đồng ý của người dùng).
- A/B test remote config cho banner, onboarding, voucher; có kill switch.
- Chat hỗ trợ/ticket có SLA, lịch sử và phân quyền nhân viên.
- Theo dõi vận chuyển qua đối tác logistics/API, tự đồng bộ trạng thái nhưng vẫn có retry/audit.
- Accessibility: mô tả ảnh, content description, font scale, độ tương phản, mục tiêu chạm tối thiểu.
- Đa ngôn ngữ/đa tiền tệ chỉ thực hiện nếu mô hình vận hành thật sự cần.

### 6.1. Android Home Screen Widgets

Widget là phần hiển thị ngoài màn hình chính Android, **không phải web** và không thay thế giao diện chính của app. Nên phát triển sau khi các API đơn hàng/tồn kho đã ổn định.

| APK | Widget | Nội dung và thao tác |
|---|---|---|
| App khách | `Theo dõi đơn hàng` (2×2/4×2) | Mã đơn gần nhất, trạng thái, ETA/mã vận đơn nếu có; chạm để mở thẳng chi tiết đơn trong app khách. |
| App khách | `Ưu đãi hôm nay` (4×2) | Một banner/voucher đã được lọc hợp lệ; chạm để mở catalog hoặc voucher wallet. Không hiển thị mã riêng tư trên widget lock-screen nếu người dùng chưa mở khóa. |
| Khu quản trị | `Việc cần xử lý` (2×2/4×2) | Số đơn mới, đơn chờ thanh toán, yêu cầu hủy/trả; chạm mở route đơn đã lọc trong khu quản trị. |
| Khu quản trị | `Cảnh báo kho` (4×2) | Tổng SKU dưới ngưỡng tồn và tối đa 3 SKU cần xử lý; chạm mở danh sách tồn thấp. Không ghi tên/số điện thoại khách hàng. |

**Cách triển khai:**

- Dùng Jetpack **Glance AppWidget** cho widget mới (hoặc `AppWidgetProvider` nếu cần tương thích đặc biệt); khai báo receiver/provider và preview trong một APK. Widget quản trị chỉ hiển thị khi tài khoản hiện tại có role tương ứng.
- Tạo `WidgetRepository` chỉ đọc dữ liệu đã được server lọc. Admin widget gọi endpoint/collection aggregation đã phân quyền; không cấp quyền Firestore rộng hơn chỉ để widget hoạt động.
- Cập nhật bằng WorkManager theo chu kỳ hệ điều hành cho phép, khi nhận FCM event cần thiết và sau thao tác thành công trong app. Không poll liên tục, không đòi foreground service.
- Hiển thị các trạng thái `Đang tải`, `Chưa đăng nhập`, `Không có dữ liệu`, `Không có quyền` và `Cập nhật lúc …`; có nút refresh nếu widget hỗ trợ.
- Dùng `PendingIntent`/deep link có `orderId` hoặc filter đã xác thực. Khi app mở từ widget, kiểm tra lại session, ownership/role và tải dữ liệu từ server; tuyệt đối không tin payload widget.
- Không lưu PII, access token, danh sách đơn chi tiết, QR thanh toán hoặc số tiền nhạy cảm trong `SharedPreferences` của widget. Khi logout/thu role, xóa cache widget và cập nhật thành trạng thái đăng nhập lại.
- Hỗ trợ dark mode, font scale, TalkBack `contentDescription`, cỡ widget linh hoạt và kiểm thử trên launcher Samsung/Pixel phổ biến.

**Tiêu chí nghiệm thu widget:** đổi trạng thái đơn hoặc tồn kho ở server thì widget phản ánh trong thời gian cập nhật đã công bố; chạm widget luôn mở đúng APK/màn hình; customer không đọc được dữ liệu admin; logout hoặc thu role không còn để lại dữ liệu nhạy cảm trên home screen.

---

## 7. Bảo mật Firebase và quyền riêng tư

### Quy tắc bắt buộc

1. Thay `firestore.rules` hiện tại **trước** khi ra bản mới. Không có `allow read, write: if true` ở collection nghiệp vụ.
2. Khách chỉ đọc sản phẩm/banner đang `ACTIVE` và dữ liệu công khai; chỉ đọc/sửa document thuộc UID của mình ở `users`, `carts`, `notifications`.
3. Khách chỉ đọc đơn có `customerUid == request.auth.uid`; tạo/cập nhật thanh toán/tồn/voucher/đơn qua Cloud Functions.
4. Admin có custom claim phù hợp mới đọc/ghi phần quản trị; riêng quyền cấp role chỉ backend xử lý.
5. Thiết lập `storage.rules`: chỉ role phù hợp upload media theo đường dẫn quy ước, giới hạn MIME/type/kích thước; ảnh khách review ở prefix khác và phải moderation.
6. Bật Firebase App Check cho Android release, Secret Manager cho key payment/API, Crashlytics/Analytics tắt hoặc che PII.
7. Có retention policy, luồng export/xóa dữ liệu cá nhân, chính sách riêng tư và consent notification/analytics.

### Ví dụ hướng rules mới (minh họa, không copy nguyên trạng)

```text
isSignedIn() = request.auth != null
isAdmin() = isSignedIn() && request.auth.token.role in ['admin', 'super_admin']
owns(uid) = isSignedIn() && request.auth.uid == uid

users/{uid}:       customer chỉ đọc/ghi profile của chính mình; admin đọc theo role
carts/{uid}:       chỉ owner đọc/ghi
orders/{orderId}:  customer chỉ đọc nếu customerUid trùng UID;
                   client không được tự đổi status/total/payment
products/...:      public chỉ đọc ACTIVE; write chỉ role/backend
auditLogs/...:     client không được ghi trực tiếp, chỉ admin được đọc theo role
```

Rules phải được kiểm thử bằng Firebase Emulator Suite cho tối thiểu: anonymous, customer A, customer B, staff, inventory_manager, admin và super_admin. Backend Admin SDK không bị rules giới hạn nên mỗi Function vẫn phải tự kiểm role/input.

---

## 8. Kế hoạch triển khai theo giai đoạn

### Giai đoạn 0 — Chốt phạm vi và sao lưu (2–4 ngày)

- [ ] Chốt đối tác thanh toán, vận chuyển, policy hủy/hoàn/đổi hàng, công thức phí ship, nhóm nhân viên và role.
- [ ] Export Firestore/Storage, snapshot rules hiện tại, ghi inventory ban đầu và tạo Firebase project môi trường `dev`, `staging`, `production` nếu chưa có.
- [ ] Tạo backlog, wireframe khu mua sắm + khu quản trị trong app, định nghĩa event analytics và acceptance criteria.
- [ ] Lập data dictionary và mapping dữ liệu cũ; tuyệt đối không migration trực tiếp trên production không có backup/rollback.

### Giai đoạn 1 — Nền tảng và khẩn cấp bảo mật (1–2 tuần)

- [ ] Tạo `functions/`, Firebase Emulator, Secret Manager, App Check, CI kiểm rules.
- [ ] Tạo custom claim/role, admin bootstrap có kiểm soát, audit logs.
- [ ] Viết Firestore/Storage rules mới và test matrix quyền.
- [ ] Chuẩn hóa ID, enum trạng thái, số tiền `long`, schema version; migration thử nghiệm trên staging.
- [ ] Tắt/thu hồi quyền truy cập `web-admin` sau khi xác định người vận hành đã chuyển sang khu quản trị trong app; không để web cũ có quyền ghi production.

**Điểm nghiệm thu:** không thể đọc đơn người khác, sửa giá/tồn/voucher bằng client hoặc mở route/API quản trị bằng tài khoản `customer`.

### Giai đoạn 2 — Checkout tin cậy (1–2 tuần)

- [ ] Xây `createOrder`, `cancelOrder`, transaction trừ/hoàn tồn và voucher redemption.
- [ ] Chuyển `PaymentActivity` sang gọi use case/server; thêm idempotency để bấm lại không nhân đôi đơn.
- [ ] Tích hợp COD trước; sau đó payment provider + webhook xác thực chữ ký.
- [ ] Viết migration/cập nhật lịch sử đơn; triển khai FCM status/timeline.

**Điểm nghiệm thu:** cùng SKU có hai người mua không bán vượt tồn; retry mạng không tạo hai đơn; mọi đơn có snapshot giá/địa chỉ/item.

### Giai đoạn 3 — Xây khu quản trị Android native MVP (2–3 tuần)

- [ ] Thêm navigation graph/route `admin/*` vào `:app`; đăng ký role gate sau login và build variants `debug/staging/release` hiện có.
- [ ] Kotlin/Compose/Hilt, theme quản trị, tablet adaptive UI, login chung + role gate.
- [ ] Dashboard, danh sách/chi tiết/chuyển trạng thái đơn, FCM admin.
- [ ] CRUD product + SKU + upload Storage + inventory movements.
- [ ] Banner/voucher cơ bản, audit log, empty/loading/error states.

**Điểm nghiệm thu:** tài khoản admin có thể thực hiện toàn bộ chu trình tạo hàng → tồn → nhận đơn → giao đơn ngay trong ứng dụng Android; tài khoản customer không thấy/không gọi được chức năng này và không cần mở `web-admin`.

### Giai đoạn 4 — Hoàn thiện app khách và vận hành (2–3 tuần)

- [ ] MVVM/repository/Hilt cho phần được sửa; Room/DataStore/WorkManager cho offline và retry.
- [ ] Catalog/filter/search mới, SKU selection, gallery, địa chỉ nhiều nơi, order tracking, notification center.
- [ ] Voucher wallet, wishlist cloud, reviews đủ điều kiện, help/ticket cơ bản.
- [ ] Cải thiện accessibility, validation, skeleton/loading, analytics funnel.

### Giai đoạn 5 — Báo cáo, nâng cao và phát hành (1–2 tuần)

- [ ] Aggregation báo cáo server, export CSV có quyền, low-stock/abandoned order jobs.
- [ ] Remote Config/feature flags, campaign notification an toàn, crash/performance monitoring.
- [ ] Test bảo mật, test tải checkout, beta nội bộ/closed testing, duyệt Play policy, rollout có thể rollback.

Thời gian là ước lượng cho một nhóm nhỏ có sẵn Firebase. Giai đoạn 1 và 2 không nên cắt ngắn vì chúng quyết định tính an toàn của tiền, đơn và tồn kho.

---

## 9. Kiểm thử và tiêu chí nghiệm thu

### Test tự động

- Unit test: pricing, voucher, order state machine, stock calculation, mapper và ViewModel.
- Integration test với Emulator: rules của từng role, Functions transaction, webhook giả lập, retry/idempotency.
- UI test Android: login, checkout, trạng thái loading/error, admin role gate, product/SKU/order flows.
- Regression test cho app cũ: giỏ, địa chỉ, wishlist, lịch sử đơn vẫn hiển thị sau migration.
- Security test: đổi UID/role trong request, sửa giá client, gọi webhook giả, upload file sai type/quá cỡ, rate-limit.

### Test thủ công bắt buộc

| Tình huống | Kết quả mong đợi |
|---|---|
| Customer A thử mở đơn Customer B | Bị từ chối ở rules/API và không lộ metadata nhạy cảm. |
| Hai khách mua SKU còn 1 sản phẩm | Chỉ một đơn thành công; đơn còn lại nhận lỗi hết hàng rõ ràng. |
| Mất mạng khi bấm đặt hàng rồi mở lại app | Không nhân đôi đơn; trạng thái cuối cùng đối chiếu được bằng idempotency key. |
| QR/COD/payment callback lặp lại | Payment transaction và trạng thái đơn không bị xử lý lặp. |
| Staff cố tạo voucher/cấp role | Bị chặn; audit ghi lại lần thử nếu cần. |
| Admin điều chỉnh tồn | Stock và movement khớp, có actor/lý do/reference. |
| Token admin bị thu hồi | App refresh token, bỏ các route/cache/widget quản trị và quay về khu khách hoặc login theo claim mới. |

### Definition of Done cho bản phát hành

- Không còn production rule công khai ghi/xóa dữ liệu nghiệp vụ.
- Khu quản trị là Android native trong cùng APK, không phụ thuộc web/webview để vận hành và bị khóa bằng role server-side.
- Đơn, payment, voucher và tồn kho được backend kiểm soát nguyên tử, có audit.
- Có staging, backup/rollback migration, monitoring crash/function và alert lỗi payment/stock.
- Tỷ lệ test các use case nghiệp vụ quan trọng đạt mục tiêu nhóm đặt ra; toàn bộ luồng P0 pass trên ít nhất một điện thoại thật và một emulator.
- Có `CHANGELOG`, privacy policy, tài liệu vận hành sự cố, tài khoản/role onboarding-offboarding.

---

## 10. Thứ tự thay đổi trực tiếp trong repository

1. Tạo `docs/` và chuyển tài liệu này vào đó khi ổn định; thêm `functions/`, `storage.rules`, emulator config, môi trường staging.
2. Thêm navigation graph/route `admin/*`, role gate sau login, theme quản trị và deep link nội bộ trong module `app/`; không tạo module hay package APK thứ hai.
3. Chuyển model/enum/repository dùng chung sang `core-model`/`core-data` nếu cần, hoặc tách package chung theo từng PR nhỏ.
4. Thay rules và deploy Function trước khi đổi checkout trên `app/`.
5. Refactor `PaymentActivity`, `FirestoreRepository` và manager để client không còn trực tiếp quyết định giá, payment status, voucher usage hoặc stock.
6. Xây Admin MVP; chạy song song dữ liệu staging; xác nhận mọi thao tác sản phẩm/đơn/kho có trong APK.
7. Thu hồi cấu hình Firebase Web cũ, dừng `web-admin` khỏi release; chỉ archive sau khi backup và xác nhận nghiệp vụ.
8. Từng bước chuyển app khách Java/XML sang Kotlin/Compose ở màn hình được chạm tới, tránh một PR rewrite quá lớn.

---

## 11. Quyết định cần chốt trước khi code

- Cổng thanh toán ưu tiên và thông tin pháp lý/tài khoản merchant.
- Đối tác vận chuyển và cách lấy tracking; nếu chưa có, vận hành trạng thái ship thủ công trong khu quản trị.
- Chính sách hủy, hoàn tiền, đổi size, thời gian giữ tồn khi `PENDING_PAYMENT`.
- Danh sách tài khoản cần quyền quản trị, role của từng người và quy trình cấp/thu quyền.
- Có hay không catalog/giá theo nhiều chi nhánh, đa kho, membership/loyalty và đa ngôn ngữ. Các quyết định này ảnh hưởng schema ngay từ đầu.

## Kết luận

Ưu tiên đúng là: **khóa bảo mật Firebase → đưa checkout/tồn/voucher/payment về server → xây khu quản trị native trong cùng app và khóa bằng role → hoàn thiện trải nghiệm khách → báo cáo và tối ưu**. Không nên chỉ thêm giao diện admin trước, vì với rules hiện tại bất kỳ client nào cũng có thể sửa dữ liệu vận hành.
