# Smarteshop — Smart Card Java Card

Mã nguồn ứng dụng Android và chức năng thẻ thành viên chạy bằng applet trên simulator JCIDE.

Phân công chức năng, source, demo và phản biện cho nhóm: [Phân công nhóm 4 người](SmartCard/PHAN_CONG_NHOM_4_NGUOI.md).

Theo mốc yêu cầu môn học: [Phân công báo cáo lần 1 — A/B/C/D](SmartCard/PHAN_CONG_BAO_CAO_LAN_1.md). Nhãn A/B/C/D và phần phụ trách giữ thống nhất với bản toàn dự án.

```text
Android → Node bridge → Java PC/SC → JCIDE Standard 3.0.5 → MemberCardApplet
                 ↕
       Firebase Authentication / Firestore
```

## Source chính

| Đường dẫn | Chức năng |
|---|---|
| [SmartCard/android-source/src/main](SmartCard/android-source/src/main) | Giao diện thẻ, QR, PIN, hồ sơ, ví và kết nối bridge trong app Android. |
| [SmartCard/javacard/applet/src/com/smarteshop/card](SmartCard/javacard/applet/src/com/smarteshop/card) | 8 lớp applet: APDU, PIN, AES/HMAC, RSA, ví, quản trị và checkpoint. |
| [MemberCard.jcsln](SmartCard/javacard/applet/MemberCard.jcsln) | Solution để mở source applet bằng JCIDE. |
| [RuntimeWorker.java](SmartCard/javacard/src/main/java/com/smarteshop/bridge/RuntimeWorker.java) | Worker Java kết nối PC/SC tới virtual reader của JCIDE. |
| [SmartCard/javacard/bridge](SmartCard/javacard/bridge) | API, xử lý nghiệp vụ, checkpoint mã hóa và đồng bộ Firestore. |
| [SmartCard/scripts](SmartCard/scripts) | Chuẩn bị công cụ, build CAP, bật simulator/bridge, ghép nối và dừng bridge. |
| [SmartCard/firestore.rules](SmartCard/firestore.rules) | Quy tắc dữ liệu thẻ, giao dịch và quyền truy cập. |
| [app/src/main](app/src/main) | Phần ứng dụng bán hàng dùng chung với chức năng thẻ. |
| [functions](functions), [web-admin](web-admin) | Backend và giao diện quản trị của ứng dụng bán hàng. |

Thư mục SmartCard là source chính được Gradle sử dụng trực tiếp. Applet không chứa giao diện; giao diện chạy trên Android. Thẻ có PIN 6 chữ số, hồ sơ AES/HMAC, chữ ký RSA-2048, ví, điểm thành viên và khóa/mở thẻ.

## Tải dự án

```powershell
git clone https://github.com/ichi-ichigo/Appbanhang.git
cd Appbanhang
```

Nhánh mặc định `main` đã có `SmartCard/javacard`; không cần chuyển sang nhánh khác. Trong thư mục này có source applet, solution JCIDE, worker PC/SC và bridge.

## Chuẩn bị

- Máy tính Windows 10/11 cho launcher PowerShell và simulator JAVACOS/JCIDE.
- Android Studio/Android SDK và JDK 21 cho build Gradle.
- JavaCardKit/JCIDE, Java Card SDK 3.0.5 và JDK 8 để converter tạo CAP. Script mặc định tìm SDK tại `C:\JavaCardKit\SDK`.
- Node.js 24 trở lên.
- Virtual PC/SC driver của JAVACOS. Trong JCIDE bật **Tool → IDE Options → Run/Debug → Configuration → Enable PCSC Interface**, chọn **Standard 3.0.5**.
- Điện thoại cho phép gỡ lỗi USB. Không cần NFC vì app kết nối simulator qua bridge.

## Build và chạy

Mở thư mục gốc bằng Android Studio. Tại PowerShell trong thư mục gốc:

```powershell
npm --prefix SmartCard/javacard/bridge ci
.\gradlew.bat :app:assembleDebug
```

APK sinh tại `app/build/outputs/apk/debug/app-debug.apk`. Cài bằng Android Studio hoặc `adb install -r`.

Sau đó cắm điện thoại, mở khóa, cho phép gỡ lỗi USB và nhấp đúp [RUN_SIMULATOR.bat](RUN_SIMULATOR.bat). Script build host/CAP, chuẩn bị GlobalPlatformPro, mở JCIDE và ghép nối USB. Giữ JCIDE và máy tính chạy, mở app → **Tài khoản → Thẻ thành viên**. Đăng ký/đăng nhập tài khoản; nếu chưa có thẻ, chọn **Phát hành thẻ** và tạo PIN ngay trên điện thoại. Khi cần cài đặt tùy chỉnh, xem tham số ở [start-javacard-bridge.ps1](SmartCard/scripts/start-javacard-bridge.ps1).

Ở lần chạy đầu, launcher tự tạo cấu hình chạy package từ `.jcproj`/`.jcsln` bằng [initialize-jcide-project.ps1](SmartCard/scripts/initialize-jcide-project.ps1). Nếu JCIDE hỏi có xem tutorials không, chọn **Cancel**; launcher sẽ chờ hộp thoại đóng rồi chọn model Standard và gửi F8.

Bridge dùng Firebase Auth/Firestore của project trong cấu hình; các Cloud Functions Smart Card cũ không phải runtime thẻ JCIDE hiện tại. Có thể xem và đặt breakpoint trực tiếp ở source applet trong JCIDE. Nếu debugger đang dừng APDU, nhấn F5 để tiếp tục.

Hồ sơ native hiện tối đa 1.024 byte UTF-8. Dữ liệu thẻ và khóa được tạo riêng trong `SmartCard/javacard/state/`; Git không chứa thẻ của người dùng. Clone mới không khôi phục khóa/thẻ đã có chỉ từ Firestore. Người demo mới nên dùng tài khoản mới để phát hành thẻ; muốn dùng lại thẻ hiện có trên máy khác thì chuyển riêng toàn bộ thư mục trạng thái và giữ bí mật, không đưa lên Git. Không xóa thư mục trạng thái khi muốn giữ thẻ qua lần khởi động.

Bản source này giữ các file cần để build/chạy. Test, fixture, báo cáo lỗi, log, dữ liệu cá nhân, công cụ chẩn đoán, dependency đã tải và sản phẩm build được giữ ngoài nhánh này. Các dependency được khôi phục bằng Gradle/npm; GP.jar được script tải từ release chính thức và kiểm SHA-256.
