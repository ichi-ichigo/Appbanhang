# Tài liệu Kiến trúc & Luồng hoạt động của App Bán Hàng

Dự án này là một hệ thống thương mại điện tử hoàn chỉnh bao gồm ứng dụng di động dành cho User và Admin (viết bằng Java/Android) cùng với một trang quản trị nền web (viết bằng HTML/JS/Angular). Toàn bộ dữ liệu được lưu trữ trên Firebase (Firestore, Firebase Storage, Firebase Auth).

Dưới đây là giải thích chi tiết về luồng hoạt động, các file liên quan, cách lưu trữ sản phẩm và cách User/Admin giao tiếp.

---

## 1. Luồng hoạt động của App User

Luồng người dùng (User) đi từ lúc mở app, đăng nhập, xem sản phẩm, thêm vào giỏ hàng, cho đến lúc thanh toán và theo dõi đơn hàng.

### Các thành phần và file chính:
*   **Xác thực (Authentication)**
    *   `SplashActivity.java`: Màn hình khởi động, kiểm tra xem user đã đăng nhập chưa.
    *   `LoginActivity.java` & `RegisterActivity.java`: Xử lý đăng nhập và đăng ký.
    *   `AuthManager.java`: Chịu trách nhiệm tương tác với Firebase Auth để quản lý phiên đăng nhập.
*   **Giao diện chính (Main Navigation)**
    *   `MainActivity.java`: Chứa Bottom Navigation Bar để điều hướng giữa các tab.
    *   Các Fragment chính: `HomeFragment.java` (Trang chủ), `SearchFragment.java` (Tìm kiếm), `CartFragment.java` (Giỏ hàng), `WishlistFragment.java` (Yêu thích), `AccountFragment.java` (Tài khoản).
*   **Xem & Tương tác Sản phẩm**
    *   `ProductDetailActivity.java`: Hiển thị chi tiết một sản phẩm.
    *   `ProductAdapter.java` & `ProductDisplayUtils.java`: Xử lý cách hiển thị danh sách sản phẩm.
    *   `ImageManager.java`: Dùng thư viện Glide để load ảnh từ Firebase Storage (`gs://...`) về ImageView của app.
*   **Giỏ hàng & Thanh toán (Cart & Checkout)**
    *   `CartManager.java`: Quản lý logic thêm/bớt/tính tiền trong giỏ hàng.
    *   `AddToCartActivity.java` & `CartActivity.java`: Giao diện quản lý giỏ hàng của user.
    *   `BillingAddressActivity.java` & `PaymentActivity.java`: Nhập địa chỉ giao hàng, phương thức thanh toán và tạo đơn hàng. 
    *   `OrderSuccessActivity.java`: Hiển thị khi đặt hàng thành công.
*   **Quản lý đơn hàng**
    *   `OrderHistoryActivity.java` & `MyOrderDetailActivity.java`: Giúp user xem lại lịch sử đơn hàng và theo dõi trạng thái đơn hàng (Đang chờ xử lý, Đang giao, v.v.).

---

## 2. Luồng hoạt động của Admin

Admin có 2 nền tảng để quản lý hệ thống: **Bên trong Android App** và **Web Admin**.

### A. Bên trong Android App
Nếu một User đăng nhập bằng tài khoản được cấp quyền Admin (được kiểm tra qua file `AdminAccessManager.java`), họ có thể truy cập vào các màn hình quản trị đặc quyền.

*   `AdminDashboardActivity.java`: Màn hình tổng quan của Admin. Hiển thị thống kê tổng số đơn hàng đang chờ, doanh thu, v.v.
*   `AdminProductListActivity.java` & `AdminProductDetailActivity.java`: Xem danh sách sản phẩm. Thêm mới, chỉnh sửa hoặc xóa sản phẩm. Admin cũng có thể quản lý các biến thể (SKU - size, màu) và thêm ảnh sản phẩm tại đây.
*   `AdminOrderListActivity.java` & `AdminOrderDetailActivity.java`: Xem tất cả đơn hàng của mọi khách hàng. Admin dùng màn hình này để cập nhật trạng thái đơn hàng (từ PENDING sang CONFIRMED, SHIPPED, v.v.).
*   `AdminUserListActivity.java`: Xem và quản lý danh sách người dùng.
*   `AdminVoucherListActivity.java` & `AdminVoucherDetailActivity.java`: Tạo và chỉnh sửa mã giảm giá (voucher).
*   `AdminAuditLogListActivity.java`: Theo dõi nhật ký hoạt động (lịch sử chỉnh sửa, thay đổi của admin khác).

### B. Môi trường Web Admin (`/web-admin`)
Dự án có cung cấp một bộ mã nguồn frontend web nhẹ nhàng để Admin có thể thao tác bằng trình duyệt máy tính cho tiện lợi.
*   `app.js`, `index.html`, `styles.css`: Là một ứng dụng web Single-Page viết bằng AngularJS. File `app.js` chứa toàn bộ logic (Controller) kết nối trực tiếp với Firebase Firestore để quản lý Sản phẩm, Đơn hàng, Users, và Banners.

---

## 3. Cách lưu trữ Sản phẩm

Toàn bộ dữ liệu được quản lý dựa trên **Firebase Firestore** (Database NoSQL) và **Firebase Storage** (Lưu trữ file). Quá trình này được quy định chủ yếu trong `FirestoreRepository.java` và `AdminProductDetailActivity.java`.

*   **Database (Firestore):** 
    Sản phẩm được lưu vào Collection có tên là `products`. Mỗi sản phẩm là một **Document** chứa các field như:
    *   `id` (Mã sản phẩm), `name` (Tên), `price` (Giá), `description` (Mô tả).
    *   `category` (Danh mục), `brand` (Thương hiệu).
    *   `status` (Trạng thái: ACTIVE, HIDDEN, DRAFT).
    *   `imageUrl` (Đường dẫn ảnh chính).
    *   `stock` (Số lượng tồn kho chung).
*   **Biến thể sản phẩm (SKUs):**
    Bên trong mỗi Document sản phẩm, có một Sub-collection (bảng con) tên là `skus`. Đây là nơi lưu chi tiết các biến thể (ví dụ: Size S màu Đỏ, Size M màu Xanh) cùng với giá tiền và số lượng tồn kho riêng cho từng biến thể đó.
*   **Lưu trữ Ảnh (Storage):**
    Khi Admin thêm mới sản phẩm và chọn ảnh từ điện thoại, app sẽ gọi **Firebase Storage** để tải ảnh đó lên thư mục `products/<filename>`. Sau khi tải xong, Firebase trả về một URL (link ảnh). Link ảnh này sau đó sẽ được lưu vào thuộc tính `imageUrl` của sản phẩm trên Firestore. Khi user mở app, `ImageManager.java` sẽ lấy URL này để tải ảnh hiển thị lên màn hình.

---

## 4. Giao tiếp giữa User và Admin

Sự giao tiếp trong hệ thống này không phải là chat trực tiếp (real-time chat), mà là **giao tiếp thông qua trạng thái Dữ liệu (State-driven communication)** tập trung ở Collection `orders`.

1.  **User khởi tạo thông tin:**
    *   User tạo đơn hàng bằng cách ấn thanh toán. Một Document mới sẽ được ghi vào Collection `orders` trên Firestore với trạng thái (status) ban đầu là `PENDING_PAYMENT` hoặc `PENDING`.
2.  **Admin nhận thông tin:**
    *   Màn hình `AdminOrderListActivity` (hoặc Web Admin) luôn lắng nghe/query các đơn hàng từ Collection `orders`. Admin sẽ nhìn thấy đơn hàng mới của User hiện lên.
3.  **Admin phản hồi (Cập nhật tiến độ):**
    *   Khi Admin đóng gói hoặc giao cho đơn vị vận chuyển, họ sẽ mở `AdminOrderDetailActivity` và thay đổi trạng thái đơn hàng (ví dụ: đổi thành `CONFIRMED` hoặc `SHIPPED`). Thông tin này được cập nhật ngay lập tức vào Firestore.
4.  **User nhận cập nhật:**
    *   User vào mục "Lịch sử đơn hàng" (`OrderHistoryActivity`). Màn hình này sẽ đọc lại Collection `orders` và hiển thị trạng thái mới nhất. Nếu hệ thống có cấu hình thông báo (Push Notification qua Firebase Cloud Messaging), User sẽ nhận được thông báo về máy điện thoại báo rằng "Đơn hàng của bạn đang được giao".
5.  **Tương tác gián tiếp khác:**
    *   Tồn kho: Khi Admin cập nhật số lượng tồn kho (thông qua Cloud Functions `adjustInventory`), User sẽ không thể mua nếu tồn kho bằng 0.
    *   Vouchers: Admin tạo mã giảm giá trong Collection `vouchers`, User tự động nhìn thấy và áp dụng mã khi thanh toán thông qua `CartManager`.
