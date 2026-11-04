# Smarteshop Cloud Functions

Các Functions là ranh giới tin cậy cho quyền quản trị. Client Android không được tự ghi role vào Firestore.

## Cài và kiểm tra cục bộ

```powershell
cd functions
npm install
npm run build
```

Để dùng emulator, cài Firebase CLI, đăng nhập đúng Firebase project rồi chạy `npm run emulate`.

## Cấp quản trị viên đầu tiên

`setStaffRole` chỉ cho `super_admin` gọi, nên cần bootstrap một tài khoản `super_admin` một lần bằng Firebase Admin SDK trong môi trường quản trị an toàn. Không đưa service-account JSON, private key hay UID quản trị vào repository.

Sau khi custom claim được cấp/thu, người dùng phải đăng xuất/đăng nhập lại (hoặc app force-refresh token) để app nhận role mới.

## Deploy

Sau khi build/emulator pass và Firebase project đúng môi trường staging/production:

```powershell
cd functions
npm run deploy
```

Chỉ deploy Functions sau khi đã kiểm tra region `asia-southeast1`, billing/quota, App Check policy và audit log. Functions hiện có:

- `getAdminDashboardMetrics`: trả số liệu tổng hợp theo role, không trả chi tiết khách/đơn.
- `setStaffRole`: chỉ `super_admin` cấp/thu role; ghi audit log.
