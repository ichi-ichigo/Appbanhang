# Phân công báo cáo Smart Card cho nhóm 4 người

Cập nhật: **02/12/2026**. Phạm vi là chức năng Smart Card trong app Android, sử dụng applet Java Card chạy trên **JCIDE native Standard 3.0.5**.

Phân công riêng theo yêu cầu mốc đầu: [Báo cáo lần 1 — nhóm A/B/C/D](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/PHAN_CONG_BAO_CAO_LAN_1.md). Giữ cùng A/B/C/D, cùng chức năng và các file phụ trách qua các lần báo cáo.

Thay “Thành viên A–D” bằng họ tên và mã sinh viên của nhóm. Bảng dưới phân công người phụ trách giải thích source, chuẩn bị phần báo cáo và thực hiện demo.

**Mở source trực tiếp trên GitHub, nhánh `main`:**

| Phần dự án | Liên kết cho cả nhóm |
|---|---|
| Toàn bộ Smart Card | [SmartCard](https://github.com/ichi-ichigo/Appbanhang/tree/main/SmartCard) |
| Applet Java Card | [8 lớp applet](https://github.com/ichi-ichigo/Appbanhang/tree/main/SmartCard/javacard/applet/src/com/smarteshop/card) |
| Bridge Node.js | [Source bridge](https://github.com/ichi-ichigo/Appbanhang/tree/main/SmartCard/javacard/bridge) |
| Source Android của thẻ | [android-source/src/main](https://github.com/ichi-ichigo/Appbanhang/tree/main/SmartCard/android-source/src/main) |

Bridge là mã nguồn thuộc dự án và đã có trên Git ở `SmartCard/javacard/bridge`. Khi demo, bridge chạy trên máy tính của người demo. Dữ liệu chạy riêng tư như khóa, archive thẻ và journal trong `javacard/state/` được giữ ngoài Git. Các liên kết file trong tài liệu mở trực tiếp trên GitHub để thành viên trong nhóm xem được dù chưa clone dự án.

## 1. Bảng phân công tổng quát

| Thành viên | Phần phụ trách | Chức năng trình bày |
|---|---|---|
| **A — ………………** | **Applet, APDU và kết nối simulator** | Kiến trúc; vòng đời applet; nhận/gửi APDU; build CAP; kết nối Android với JCIDE; lưu và khôi phục thẻ. |
| **B — ………………** | **PIN, hồ sơ và mật mã** | Phát hành/cá nhân hóa thẻ; xác thực và đổi PIN; mã hóa hồ sơ AES/HMAC; sinh khóa, ký và kiểm tra RSA. |
| **C — ………………** | **Ví, điểm và giao dịch** | Nạp tiền; thanh toán; tích điểm/xếp hạng; biên nhận; chống xử lý trùng; đồng bộ và đối soát giao dịch. |
| **D — ………………** | **Giao diện thành viên, quản trị và QR** | Hiển thị thẻ; danh sách/lọc/tìm thẻ; khóa/mở thẻ; chi tiết thẻ; tạo/quét QR; quyền truy cập dữ liệu. |

Mỗi người có một phần trực tiếp liên quan applet, đồng thời giải thích các file Android/bridge phục vụ chức năng mình phụ trách. Đây là **một hệ thống và một applet**, các phần gọi lẫn nhau.

## 2. Thành viên A — Applet, APDU và kết nối simulator

### Chức năng cần nắm

- Giải thích luồng: **Android → bridge Node → Java PC/SC → JCIDE/JCVM → applet**.
- Trình bày applet là gì; phân biệt source `.java`, project `.jcproj`, solution `.jcsln` và gói `.cap`.
- Giải thích `install()`, `select()`, `process()`, AID, việc lựa chọn applet và các trường của APDU.
- Theo dõi cách lệnh đi vào đúng chức năng và cách applet trả dữ liệu/SW.
- Giải thích simulator được bật ở máy người demo; Android kết nối qua USB/ADB reverse.
- Giải thích checkpoint: lưu trạng thái simulator có mã hóa và khôi phục khi mở lại VM hoặc chuyển thẻ logic.

Lệnh cần biết: SELECT (`CLA=00`, `INS=A4`), INFO (`INS=12`) và checkpoint (`INS=E0`). Trọng tâm checkpoint là luồng lưu/phục hồi và cách bảo vệ dữ liệu, không cần trình bày lần lượt toàn bộ field của ảnh thẻ.

### File chính

| File | Chức năng và phần cần trình bày |
|---|---|
| [MemberCardApplet.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/MemberCardApplet.java) | Điểm vào applet; cấp phát dữ liệu/bộ nhớ; `install()`, `select()`, `process()` và điều kiện cho phép thao tác. |
| [CardApdu.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardApdu.java) | Kiểm tra header/độ dài, nhận dữ liệu APDU, phân phối theo INS; hàm `info()` và trả dữ liệu theo từng đoạn. Phần PIN/mật mã/ví/quản trị do thành viên tương ứng giải thích tiếp. |
| [MemberCard.jcproj](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/MemberCard.jcproj), [MemberCard.jcsln](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/MemberCard.jcsln) | Cấu trúc project/solution JCIDE; package, AID, các lớp và cấu hình build CAP. |
| [RuntimeWorker.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/src/main/java/com/smarteshop/bridge/RuntimeWorker.java) | Worker Java dùng `javax.smartcardio` để gửi APDU qua virtual PC/SC reader. |
| [server.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/server.cjs) | Nhận HTTP từ Android, kiểm tra ghép nối/Firebase ID token, chuyển yêu cầu tới service. |
| [native-runtime.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/native-runtime.cjs) | Kết nối reader, điều phối thẻ đang hoạt động, khóa reader giữa các tiến trình và checkpoint sau thao tác thay đổi trạng thái. |
| [jcide-provisioner.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/jcide-provisioner.cjs) | Nạp/cài CAP qua GlobalPlatformPro khi runtime cần chuẩn bị instance applet. |
| [CardCheckpoint.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardCheckpoint.java) | Kênh APDU đặc quyền `E0` để xuất/nhập trạng thái simulator có mã hóa và xác thực. |
| [native-checkpoint.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/native-checkpoint.cjs), [native-archive.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/native-archive.cjs) | Phía host của checkpoint; lưu archive AES-GCM và đọc/khôi phục trạng thái đã lưu. |
| [JavaCardBridgeClient.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/service/JavaCardBridgeClient.java), [JavaCardConnectionActivity.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/JavaCardConnectionActivity.java) | Android gửi yêu cầu đến bridge; cấu hình và kiểm tra kết nối simulator. |

Các file chạy/build cần mở thêm khi cô hỏi:

| File | Dùng để làm gì |
|---|---|
| [RUN_SIMULATOR.bat](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/RUN_SIMULATOR.bat) | Điểm bật simulator/bridge và ghép nối điện thoại hằng ngày. |
| [start-javacard-bridge.ps1](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/scripts/start-javacard-bridge.ps1) | Chuẩn bị host, bật JCIDE, khởi động bridge và cấu hình USB. |
| [start-jcide-simulator.ps1](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/scripts/start-jcide-simulator.ps1) | Mở project, chọn Standard 3.0.5 và chờ virtual reader sẵn sàng. |
| [initialize-jcide-project.ps1](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/scripts/initialize-jcide-project.ps1) | Tạo cấu hình chạy package/applet từ project khi clone mới; giữ cấu hình có package đã được người dùng thiết lập. |
| [build-javacard-cap.ps1](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/scripts/build-javacard-cap.ps1) | Biên dịch Java Card và converter tạo CAP. |
| [install-native-tools.ps1](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/scripts/install-native-tools.ps1), [set-javacard-connection.ps1](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/scripts/set-javacard-connection.ps1) | Chuẩn bị GlobalPlatformPro và cấu hình kết nối riêng cho app trên điện thoại. |

### Demo và câu hỏi phản biện

**Demo:** bật bằng BAT, mở thẻ trên Android; chỉ vào `process()` trong JCIDE, minh họa SELECT/INFO và SW `9000`. Nếu dùng breakpoint, nhấn F5 cho APDU hoàn tất trước khi chuyển phần demo.

| Cô có thể hỏi | Ý chính cần trả lời |
|---|---|
| Applet chạy trên điện thoại hay ở đâu? | CAP chạy trong JCVM của JCIDE trên PC; Android là giao diện và bên gửi yêu cầu. |
| `.jcproj` có phải code applet không? | Là cấu hình project; code nằm trong các file `.java`, converter tạo gói `.cap`. |
| Đóng simulator thì thẻ còn không? | Runtime lưu checkpoint mã hóa trên PC và dùng nó để khôi phục; cần giữ cả archive và khóa trong thư mục trạng thái. |
| Xem lỗi và debug ở đâu? | Build/converter xem Output; đặt breakpoint ở source Java trong JCIDE, F10 đi từng bước và F5 chạy tiếp. |

## 3. Thành viên B — PIN, hồ sơ và mật mã

### Chức năng cần nắm

- Trình bày việc cá nhân hóa thẻ: mã thẻ, PIN, dữ liệu ban đầu và sinh cặp khóa RSA.
- PIN gồm 6 chữ số; kiểm tra PIN, quản lý số lần thử, khóa khi hết lượt và đổi PIN.
- Giải thích PIN verifier, salt và bí mật riêng của thẻ; PIN không được lưu dưới dạng rõ trong Firestore.
- Giải thích AES-256-CBC, IV ngẫu nhiên, padding và HMAC-SHA256 bảo vệ hồ sơ; kiểm MAC trước khi giải mã.
- Giải thích đổi PIN phải cập nhật dữ liệu/khóa liên quan mà vẫn đọc được hồ sơ.
- Giải thích RSA-2048: applet ký challenge/biên nhận, phía host/Android kiểm chữ ký bằng public key.

INS cần tra trong `CardApdu.java`: khởi tạo `10`, kiểm PIN `20`, đổi PIN `24`, public key `14`, hồ sơ `70/72/74/76`, challenge/chữ ký `60/61`.

### File chính

| File | Chức năng và phần cần trình bày |
|---|---|
| [CardPin.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardPin.java) | `initialize()`, `derive()`, `verify()`, `changePin()`; kiểm định dạng PIN, sinh khóa RSA khi khởi tạo và cập nhật trạng thái PIN. |
| [CardProfile.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardProfile.java) | `beginProfile()`, `appendProfile()`, `commitProfile()`, `encryptInactive()`, `decryptProfile()`; nhận hồ sơ theo đoạn, mã hóa/xác thực và đọc lại hồ sơ. |
| [CardData.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardData.java) | Hash/MAC và các hàm xử lý byte dùng chung. Phần cộng/trừ/so sánh tiền phối hợp với thành viên C. |
| [CardProfileActivity.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/CardProfileActivity.java) | Màn hình nhập, sửa và đọc hồ sơ thông qua applet. |
| [CardProfile.java — Android](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/model/CardProfile.java) | Model và kiểm tra dữ liệu hồ sơ; khác với `CardProfile.java` trong applet. |
| [PinInputDialog.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/PinInputDialog.java), [PinVerificationResult.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/model/PinVerificationResult.java) | Thu nhận PIN ở giao diện và biểu diễn kết quả; việc kiểm PIN thực sự nằm ở applet. |
| [RsaSignatureService.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/crypto/RsaSignatureService.java) | Kiểm chữ ký giao dịch bằng public key; Android không tự ký thay applet. |
| [AppletSecurityDialog.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/AppletSecurityDialog.java) | Màn hình giải thích bảo mật và minh họa các thao tác APDU của thẻ. |

**Đọc phối hợp:** trong [MemberCardApplet.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/MemberCardApplet.java), xem đối tượng `KeyPair`, AES/HMAC và vùng transient. Trong [CardApdu.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardApdu.java), xem INS `14`, `60`, `61`, `62`, `70`: xuất public key, ký/đọc chữ ký và đọc hồ sơ.

### Demo và câu hỏi phản biện

**Demo:** dùng thẻ demo, nhập PIN sai một lần rồi nhập đúng; lưu/đọc hồ sơ; đổi PIN rồi chứng minh PIN cũ bị từ chối và PIN mới đọc được hồ sơ. Để thẻ hoạt động trước khi chuyển sang phần thanh toán của thành viên C.

| Cô có thể hỏi | Ý chính cần trả lời |
|---|---|
| Ai kiểm tra PIN? | `CardPin.verify()` trong applet; Android chỉ gửi yêu cầu và nhận kết quả. |
| Tại sao vừa AES vừa HMAC? | AES mã hóa nội dung; HMAC kiểm tra tính toàn vẹn/xác thực hồ sơ. |
| RSA được dùng để mã hóa hồ sơ không? | Hồ sơ dùng AES/HMAC; RSA dùng ký challenge và biên nhận. |
| Khóa RSA sinh ở đâu? | `KeyPair` được cấp phát ở constructor; `CardPin.initialize()` gọi `genKeyPair()` để sinh cặp khóa trong applet. |
| Hồ sơ lớn nhất bao nhiêu? | Native đang dùng hỗ trợ tối đa 1.024 byte UTF-8, gồm toàn bộ JSON hồ sơ. |

## 4. Thành viên C — Ví, điểm và giao dịch

### Chức năng cần nắm

- Nạp tiền sau xác thực PIN; thanh toán có kiểm số dư và thông tin đơn hàng.
- Tính điểm khi thanh toán và suy ra hạng thành viên từ số điểm.
- Giải thích cập nhật trạng thái nguyên tử trong applet bằng `JCSystem.beginTransaction()`/`commitTransaction()`.
- Giải thích `operationId`, sequence, biên nhận có chữ ký và ACK; xử lý retry mà không trừ tiền lần nữa.
- Phân biệt số dư/trạng thái trong applet với bản đồng bộ và lịch sử trên Firestore.
- Giải thích SQLite journal cục bộ phục vụ phục hồi thao tác khi mất phản hồi hoặc đồng bộ chưa hoàn tất.

INS cần tra: nạp `30`, thanh toán `40`, đọc số dư sau xác thực `50`, biên nhận `62`. Transaction trong applet và transaction Firestore là hai phạm vi riêng; operation ID, receipt, ACK và journal phối hợp kết quả giữa hai bên.

### File chính

| File | Chức năng và phần cần trình bày |
|---|---|
| [CardWallet.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardWallet.java) | `wallet()`, `prepareReceipt()`, `publishReceipt()`, `replayed()`; nạp/trừ tiền, điểm, sequence, receipt và kiểm yêu cầu trùng. |
| [service.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/service.cjs) | Điều phối nghiệp vụ; tập trung `prepareWallet()`, `finalize()`, `reconcilePending()`, `resolveUnfinished()` và đồng bộ giao dịch/đơn hàng. Các nhánh PIN/quản trị phối hợp với thành viên B/4. |
| [journal.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/journal.cjs) | Nhật ký SQLite, operation ID, trạng thái thao tác và dữ liệu cần để đối soát/khôi phục. |
| [firestore.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/firestore.cjs) | Giao tiếp Firestore, đọc/ghi và transaction; không thay applet thực hiện thuật toán ví. |
| [CardCheckout.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/service/CardCheckout.java) | Chuẩn bị và kiểm tra dữ liệu đơn hàng khi thanh toán bằng thẻ. |
| [PaymentActivity.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/app/src/main/java/com/example/appbanhang/PaymentActivity.java) | Phần `handleSmartCardPayment()` và `buildSmartCardOrder()` trong màn hình thanh toán chung. Chỉ báo cáo nhánh Smart Card. |
| [CardTransaction.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/model/CardTransaction.java), [CardTransactionAdapter.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/CardTransactionAdapter.java) | Model và cách hiển thị lịch sử nạp/thanh toán, chữ ký và dữ liệu biên nhận. |
| [dialog_top_up.xml](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/res/layout/dialog_top_up.xml), [item_card_transaction.xml](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/res/layout/item_card_transaction.xml) | Giao diện nhập tiền nạp và một dòng lịch sử giao dịch. |

**Đọc phối hợp:** [card-runtime.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/card-runtime.cjs), các hàm `wallet()`, `receipt()`, `recover()` và phần xác thực chữ ký. ACK được gửi qua `admin(3, ...)`; phía applet xử lý trong [CardAdmin.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardAdmin.java), nhánh `action == 3`.

### Demo và câu hỏi phản biện

**Demo:** với thẻ demo số dư/điểm ban đầu bằng 0, nạp 200.000 đồng rồi thanh toán đơn 100.000 đồng. Kết quả mong đợi: số dư 100.000 đồng, thêm 1 điểm và có lịch sử giao dịch. Giải thích việc gửi lại cùng operation ID không tạo thêm một lần thanh toán.

Quy tắc điểm trong code: **mỗi giao dịch PAYMENT cộng `floor(số tiền / 100000)` điểm**; nạp tiền không cộng điểm. Hạng hiện tại: STANDARD dưới 200 điểm, SILVER từ 200, GOLD từ 500, PLATINUM từ 1.000 điểm.

| Cô có thể hỏi | Ý chính cần trả lời |
|---|---|
| Bấm thanh toán lại có bị trừ hai lần không? | Hệ thống dùng operation ID, sequence, receipt và journal để phát hiện yêu cầu lặp/đối soát kết quả. |
| Mất mạng sau khi applet đã trừ tiền thì sao? | Có thể còn thao tác chờ đồng bộ; hệ thống đối soát biên nhận và journal thay vì tự gửi lại một giao dịch mới. |
| Vì sao phải ACK biên nhận? | Xác nhận phía issuer đã đối soát biên nhận; applet mới cho phép thao tác thay đổi tiếp theo khi hết trạng thái pending. |
| Dữ liệu được lưu ở đâu? | Applet giữ trạng thái thẻ; Firestore giữ bản đồng bộ/đơn/lịch sử; journal và checkpoint trên PC phục vụ phục hồi. |

## 5. Thành viên D — Thành viên, quản trị, QR và quyền dữ liệu

### Chức năng cần nắm

- Giải thích màn hình thẻ, mã thẻ, trạng thái, số dư, điểm và hạng thành viên.
- Giải thích đường gọi từ Android đến manager/bridge; giao diện không tự kiểm PIN hay tự tính số dư thay applet.
- Trình bày danh sách quản trị: tìm kiếm, lọc tất cả/hoạt động/đã khóa và xem chi tiết.
- Khóa/mở thẻ ở applet qua lệnh issuer có nonce/HMAC; phân biệt nút quản trị trên UI với kiểm tra quyền phía service/Rules.
- Trình bày QR chỉ mang mã định danh để tra cứu; QR không chứa PIN/private key và không thay thế xác thực.
- Giải thích quyền sở hữu thẻ, quyền quản trị và các collection Firestore liên quan.

INS cần tra: lấy nonce quản trị `82`, thực thi lệnh `84`; action 1 là khóa, 2 là mở và 3 là ACK receipt. Các mã INS trong tài liệu viết theo hệ hexadecimal; APDU đầy đủ còn có header và dữ liệu theo từng lệnh.

### File chính

| File | Chức năng và phần cần trình bày |
|---|---|
| [VirtualCardActivity.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/VirtualCardActivity.java), [VirtualCard.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/model/VirtualCard.java) | Màn hình và model thẻ thành viên; hiển thị trạng thái/số dư/hạng, phát hành và gọi các chức năng thẻ. |
| [VirtualCardManager.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/service/VirtualCardManager.java), [AppletCardManager.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/service/AppletCardManager.java) | API chức năng phía Android; đọc thẻ, phát hành, gọi bridge, cập nhật model và chuyển kết quả tới UI. |
| [AdminVirtualCardListActivity.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/AdminVirtualCardListActivity.java), [AdminVirtualCardAdapter.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/AdminVirtualCardAdapter.java) | Danh sách quản trị, tìm kiếm/lọc và thao tác trạng thái thẻ. |
| [AdminCardDetails.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/AdminCardDetails.java) | Định dạng thông tin quản trị trong cửa sổ chi tiết thẻ. |
| [CardAdmin.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardAdmin.java) | Kiểm nonce/HMAC/sequence; `action=1` khóa, `action=2` mở khóa, `action=3` ACK receipt. Nhánh ACK phối hợp thành viên C. |
| [CardQrCode.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/util/CardQrCode.java), [QrCodeHelper.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/util/QrCodeHelper.java) | Kiểm định dạng mã thẻ, tạo payload/ảnh QR và hỗ trợ xử lý QR. |
| [CardQrLookupActivity.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/CardQrLookupActivity.java), [CardQrCaptureActivity.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/CardQrCaptureActivity.java) | Nhận/quét QR bằng camera, đọc mã và tra cứu thẻ theo quyền tài khoản. |
| [firestore.rules](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/firestore.rules) | Quyền đọc/ghi thẻ, chủ sở hữu và quản trị; các ràng buộc tài chính phối hợp thành viên C. |
| [activity_virtual_card.xml](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/res/layout/activity_virtual_card.xml), [activity_admin_virtual_card_list.xml](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/res/layout/activity_admin_virtual_card_list.xml), [activity_card_qr_lookup.xml](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/res/layout/activity_card_qr_lookup.xml) | Các layout chính của thẻ thành viên, danh sách quản trị và tra cứu QR. |

**Đọc phối hợp:** [service.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/service.cjs), kiểm tra chủ sở hữu/quản trị và nhánh `setStatus`; [card-runtime.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/card-runtime.cjs), hàm `admin()` tạo/gửi lệnh có HMAC. Collection chính gồm `javacard_cards`, `javacard_owners`, `javacard_transactions`, `javacard_operations`, `javacard_checkouts`.

### Demo và câu hỏi phản biện

**Demo:** hiển thị thẻ; quét QR và tra cứu; chuyển sang tài khoản quản trị để lọc/tìm thẻ, xem chi tiết, khóa rồi mở lại thẻ demo. Phần này thực hiện sau phần thanh toán để tránh làm gián đoạn giao dịch trước.

| Cô có thể hỏi | Ý chính cần trả lời |
|---|---|
| Chụp được QR có dùng được tiền trong thẻ không? | QR chỉ là mã tra cứu. Thao tác cần kiểm tra quyền và xác thực theo chức năng; thanh toán vẫn cần PIN. |
| Chỉ ẩn nút admin là đủ bảo vệ chưa? | UI chỉ hỗ trợ sử dụng; còn kiểm tra quyền ở service/Firestore Rules và xác thực lệnh issuer trong applet. |
| Thẻ khóa thì mở lại bằng cách nào? | Quản trị gửi yêu cầu được kiểm tra quyền; applet kiểm nonce/HMAC và xử lý action mở khóa. |
| Vì sao chi tiết quản trị không hiện PIN/private key? | Màn hình chỉ hiển thị dữ liệu quản lý; bí mật xác thực và vật liệu khóa không được đưa ra chi tiết thẻ. |

## 6. Các file dùng chung — mỗi người giải thích đúng đoạn của mình

| File | Phân chia khi trình bày |
|---|---|
| `MemberCardApplet.java` | A: vòng đời/bộ nhớ/trạng thái; B: đối tượng và vùng nhớ liên quan mật mã. |
| `CardApdu.java` | A: nhận/phân phối APDU; B: PIN/hồ sơ/RSA; C: ví/receipt; D: nonce/lệnh quản trị. |
| `CardData.java` | B: hash/MAC; C: biểu diễn và phép tính tiền bằng mảng byte. |
| `card-runtime.cjs` | A: `exchange/select/info`; B: PIN/hồ sơ/challenge; C: wallet/receipt/recover; D: admin. |
| `service.cjs` | C đầu mối đồng bộ/đối soát; B giải thích nhánh bảo mật; D giải thích quyền và `setStatus`. |
| `AppletCardManager.java` | D đầu mối Android; B trình bày các lời gọi PIN/hồ sơ; C trình bày lời gọi thanh toán và kiểm biên nhận. |
| `CardAdmin.java` | D: khóa/mở; C: ACK biên nhận. |
| `firestore.rules` | D: quyền sở hữu/quản trị; C: ràng buộc thẻ, giao dịch và đơn hàng. |

Các bảng trên phân theo **chức năng cần hiểu và giải thích**. Khi chuẩn bị, mỗi người nên chỉ được đường gọi từ nút trên app tới hàm applet của phần mình, không chỉ nhớ tên file.

## 7. Trình tự báo cáo và demo chung

Gợi ý: mỗi người trình bày khoảng **4 phút**, sau đó dành khoảng **4 phút** cho demo liên kết và câu hỏi; điều chỉnh theo thời lượng cô quy định.

| Thứ tự | Người | Nội dung bàn giao |
|---|---|---|
| 1 | A | Giới thiệu đề tài, sơ đồ kết nối; bật simulator, giải thích applet/APDU và đưa app về màn hình thẻ. |
| 2 | B | Cá nhân hóa thẻ demo, PIN, hồ sơ AES/HMAC và RSA; kết thúc với thẻ hoạt động/PIN đúng. |
| 3 | C | Nạp tiền, thanh toán, điểm và lịch sử; giải thích receipt/ACK, retry và đồng bộ. |
| 4 | D | QR, danh sách quản trị, lọc/chi tiết và khóa/mở thẻ; giải thích quyền truy cập. |

Chuẩn bị trước tài khoản thành viên và tài khoản quản trị đã có quyền, thẻ demo, đơn hàng mẫu và QR có thể đưa cho camera quét. Thống nhất một máy tính chạy JCIDE/bridge cùng một điện thoại làm thiết bị demo chính.

## 8. Những điểm cả 4 người cần trả lời thống nhất

| Nội dung | Cách mô tả đúng dự án |
|---|---|
| Applet viết bằng gì? | Java dùng API Java Card; JCIDE mở project và debug source, converter tạo CAP. |
| Có applet thật chạy không? | Có CAP chạy trên simulator native JCIDE; Android giao tiếp tới cùng VM qua bridge/PC/SC. |
| Có cần NFC hay thẻ vật lý không? | Demo hiện tại dùng virtual reader và USB/ADB reverse; điện thoại không cần NFC. |
| Firebase lưu gì? | Mã/chủ sở hữu thẻ, bản đồng bộ số dư/điểm/trạng thái, hồ sơ mã hóa và lịch sử/đơn hàng. |
| Trạng thái thẻ/khóa lưu thế nào? | Applet giữ trạng thái khi chạy; checkpoint/archive mã hóa và journal nằm riêng trên PC trong `SmartCard/javacard/state/`. |
| Chép source sang máy khác có dùng lại ngay thẻ cũ không? | Cần cài môi trường; thẻ cũ cần dữ liệu trạng thái chuyển riêng. Clone Git không chứa khóa/thẻ cá nhân; có thể dùng tài khoản mới để phát hành thẻ demo. |
| Có phải bảo mật như chip vật lý không? | Đây là simulator phần mềm có checkpoint đặc quyền chứa vật liệu khóa dưới dạng mã hóa; không khẳng định khóa không thể rời phần cứng như một thẻ vật lý. |
| Giới hạn hiện tại? | Cần PC chạy JCIDE/bridge, Internet cho Firebase và hồ sơ native tối đa 1.024 byte UTF-8. |

## 9. Cách chạy trước buổi báo cáo

Chạy từ thư mục gốc **Appbanhang** trên máy Windows đã cài Android Studio/JDK, Node.js 24+, JavaCardKit/JCIDE và virtual PC/SC driver:

```powershell
npm --prefix SmartCard/javacard/bridge ci
.\gradlew.bat :app:assembleDebug
```

1. Cài APK tại `app/build/outputs/apk/debug/app-debug.apk` vào điện thoại.
2. Cắm USB, mở khóa điện thoại và cho phép gỡ lỗi USB.
3. Trong JCIDE bật **Enable PCSC Interface**, dùng model **Standard 3.0.5**.
4. Nháy đúp **RUN_SIMULATOR.bat** tại thư mục gốc hoặc trong SmartCard.
5. Giữ JCIDE/máy tính chạy; đăng nhập app → **Tài khoản → Thẻ thành viên**.
6. Thực hiện demo theo thứ tự ở mục 7; nếu dừng tại breakpoint thì nhấn **F5** để tiếp tục.

Khi tải dự án từ Git, xem [README trên nhánh main](https://github.com/ichi-ichigo/Appbanhang#readme). Bấm tên file trong các bảng để mở đúng source trên GitHub; khi cần chạy demo, clone dự án và làm theo README trên máy của người demo.
