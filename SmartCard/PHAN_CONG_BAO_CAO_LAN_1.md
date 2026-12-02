# Phân công báo cáo lần 1 — Smart Card, nhóm A/B/C/D

Theo ảnh yêu cầu **Lần 1 — 30/11/2026**. Tài liệu soạn ngày **02/12/2026**, chỉ tập trung nội dung cần báo cáo ở mốc này.

**Giữ nguyên người và mảng chức năng của [bản phân công toàn dự án](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/PHAN_CONG_NHOM_4_NGUOI.md):** người số 1 cũ là A, số 2 là B, số 3 là C, số 4 là D. Điền cùng họ tên/MSSV vào cả hai bản; các lần sau vẫn giữ người phụ trách các chức năng và file này.

## 1. Yêu cầu lần 1 trong ảnh

| Yêu cầu | Người chủ trì | Minh chứng cần chuẩn bị |
|---|---|---|
| Có giao diện cho phần mềm trên máy tính. | **D** — giao diện; **A** — môi trường kết nối. | Mở được phần mềm, các màn hình/thao tác cơ bản và kết nối với applet. Xem lưu ý nền tảng bên dưới. |
| Có ý tưởng bài toán, mô tả rõ ràng, chi tiết các chức năng. | **C** — nghiệp vụ; **A** — kiến trúc. | Bài toán thẻ thành viên cửa hàng giày, người sử dụng, dữ liệu và luồng chức năng. |
| Tạo, thay đổi, kiểm tra PIN; giới hạn số lần nhập sai. | **B**, phối hợp **D** ở giao diện. | Phát hành với PIN, kiểm PIN, đổi PIN, thử sai và chứng minh giới hạn lượt. |
| Triển khai lưu thông tin lên thẻ. | **B** — ghi/đọc hồ sơ; **A** — trạng thái applet/APDU. **C** hỗ trợ điều phối và đồng bộ. | Ghi hồ sơ, đọc lại từ applet và chỉ ra vùng dữ liệu persistent trong code. |

**Nền tảng cần ghi đúng:** ảnh yêu cầu ghi giao diện trên máy tính. Theo phương án bạn đã chọn trước đó, dự án hiện có **giao diện Android**, còn máy tính chạy **JCIDE/bridge**. Phân công dưới đây bám vào phương án Android đó; không mô tả dự án là đã có một ứng dụng desktop riêng. Khi đối chiếu tiêu chí giao diện với cô, nêu rõ nền tảng thực tế của nhóm.

AES và RSA thuộc trọng tâm **lần 2** trong ảnh; CSDL, hoàn thiện toàn bộ chức năng và báo cáo Word/PowerPoint thuộc **lần 3**. Source hiện đã tích hợp nhiều phần này: lần 1 chọn nội dung cần chứng minh, vẫn giữ nguyên code đang chạy.

## 2. Khóa phân công — học cùng mảng, cùng file qua các lần báo cáo

| Người | Mảng cố định trong cả dự án | Phần trình bày ở lần 1 |
|---|---|---|
| **A — Họ tên/MSSV: ………………** | Applet, APDU, kết nối simulator, lưu/khôi phục trạng thái. | Giới thiệu kiến trúc; mở applet; vòng đời; gửi/nhận APDU và giải thích chỗ lưu dữ liệu của thẻ. |
| **B — Họ tên/MSSV: ………………** | PIN, hồ sơ và mật mã. | Tạo/kiểm/đổi PIN, giới hạn lượt; ghi và đọc hồ sơ trên applet. Đào sâu AES/HMAC/RSA ở lần 2. |
| **C — Họ tên/MSSV: ………………** | Ví, điểm, giao dịch và các file service/journal/dữ liệu liên quan. | Đặc tả nghiệp vụ; điều phối cấp thẻ/lưu hồ sơ; bản ghi và biên nhận của thao tác. Nạp/thanh toán/điểm vẫn thuộc C ở các lần sau. |
| **D — Họ tên/MSSV: ………………** | Giao diện thành viên, quản trị, QR và quyền truy cập. | Giao diện thẻ, form nhập, nút chức năng và thông báo kết quả. Quản trị/QR vẫn thuộc D ở các lần sau. |

**Điểm quan trọng:** `CardPin.java` và `CardProfile.java` vẫn thuộc B. C vẫn học `CardWallet.java`, `service.cjs`, `journal.cjs`, `firestore.cjs`; ở lần 1 chỉ chọn các phần của chúng đang hỗ trợ cấp thẻ, đổi PIN và lưu hồ sơ. Các file dùng chung được chia theo hàm/nhánh nghiệp vụ, không chuyển toàn bộ file sang người khác.

## 3. A — Applet, APDU và môi trường chạy

### A cần trình bày

- Đề tài thẻ thành viên cửa hàng giày; phân biệt giao diện Android, bridge và applet.
- Luồng **Android → bridge → Java PC/SC → JCIDE/JCVM → applet**.
- Source `.java`, project `.jcproj`, solution `.jcsln`, gói `.cap` và AID dùng để chọn applet.
- `install()`, `select()`, `process()`; cách nhận lệnh APDU và trả dữ liệu/mã SW.
- Các field/mảng persistent giữ trạng thái thẻ; các buffer transient chỉ phục vụ xử lý tạm.

### File đúng phần của A

| File trên GitHub | Đoạn cần học cho lần 1 |
|---|---|
| [MemberCardApplet.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/MemberCardApplet.java) | `install()`, `select()`, `process()`, `register()`; các field `cardId`, `attempts`, `status`, `cipherA/cipherB`, `profileLength/profileVersion` và vùng transient. A giải thích cấu trúc; B giải thích logic PIN/hồ sơ. |
| [CardApdu.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardApdu.java) | Nhận/kiểm tra APDU, phân phối theo INS, `info()` và gửi dữ liệu theo đoạn. |
| [MemberCard.jcproj](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/MemberCard.jcproj), [MemberCard.jcsln](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/MemberCard.jcsln) | Package, applet AID, các lớp và cách mở/build project trong JCIDE. |
| [RuntimeWorker.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/src/main/java/com/smarteshop/bridge/RuntimeWorker.java) | Đường gửi APDU qua virtual PC/SC reader; chưa cần giải thích mọi nhánh xử lý lỗi. |
| [server.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/server.cjs), [native-runtime.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/native-runtime.cjs) | Nhận yêu cầu từ Android, kết nối native simulator; phân biệt bridge với applet. |
| [RUN_SIMULATOR.bat](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/RUN_SIMULATOR.bat), [start-jcide-simulator.ps1](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/scripts/start-jcide-simulator.ps1), [initialize-jcide-project.ps1](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/scripts/initialize-jcide-project.ps1) | Cách bật hệ thống, chọn model Standard và chuẩn bị cấu hình chạy package ở lần clone đầu. |

**Demo của A:** bật simulator, mở project/source applet, chỉ luồng vào `process()`; minh họa SELECT/INFO trả `9000`. Checkpoint vẫn thuộc A, nhưng lần 1 chỉ cần giải thích mục đích giữ/khôi phục trạng thái khi VM được mở lại, chưa cần phân tích giao thức backup.

**Câu cần trả lời:** “Applet chạy ở đâu?”, “Vì sao có Android mà vẫn cần JCIDE?”, “Lệnh APDU được xử lý tại file nào?”.

## 4. B — PIN và lưu/đọc hồ sơ trên thẻ

### B cần trình bày

- Tạo PIN khi cá nhân hóa/phát hành thẻ; PIN hiện gồm **6 chữ số**.
- Kiểm tra PIN trong applet; nhập đúng đặt lại số lượt còn lại về 3.
- Đổi PIN: PIN cũ hợp lệ, PIN mới đúng định dạng, đọc lại được hồ sơ bằng PIN mới.
- Giới hạn **3 lần sai**: sai lần 1 còn 2, sai lần 2 còn 1, sai lần 3 khóa; bộ đếm/trạng thái nằm trong applet.
- Ghi hồ sơ theo các bước bắt đầu → gửi từng đoạn → commit; đọc lại dữ liệu sau xác thực.
- Chỉ ra dữ liệu hồ sơ nằm trong các mảng persistent của applet; `plain` là buffer transient.

### File đúng phần của B

| File trên GitHub | Đoạn cần học cho lần 1 |
|---|---|
| [CardPin.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardPin.java) | `checkPinFormat()`, `initialize()`, `verify()`, `changePin()`; các nhánh `attempts`, `status` và kết quả sai PIN. |
| [CardProfile.java — applet](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardProfile.java) | `beginProfile()`, `appendProfile()`, `commitProfile()`, `decryptProfile()`; luồng ghi/đọc và cập nhật `profileBank`, `profileLength`, `profileVersion`. |
| [CardProfileActivity.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/CardProfileActivity.java), [CardProfile.java — model Android](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/model/CardProfile.java) | `askPin()`, `showProfile()`, `toJson()/fromJson()`; nhập/hiển thị họ tên, ngày sinh, liên hệ và địa chỉ. |
| [PinInputDialog.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/PinInputDialog.java), [PinVerificationResult.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/model/PinVerificationResult.java) | Form PIN và dữ liệu kết quả. Việc kiểm PIN thực sự do `CardPin.verify()` thực hiện. |
| [card-runtime.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/card-runtime.cjs) | Phần B trong file dùng chung: `initialize()`, `verify()`, `changePin()`, `writeProfile()`, `readProfile()`. |

**Phối hợp với D:** các lời gọi `issueCard()`, `verifyPinAndSync()`, `changePinAndSync()`, `loadProfile()/saveProfile()` trong [VirtualCardManager.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/service/VirtualCardManager.java) và phần tương ứng của [AppletCardManager.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/service/AppletCardManager.java). D giải thích nối giao diện/service; B giải thích xử lý PIN/hồ sơ phía sau.

**APDU cần tra:** khởi tạo `10`, kiểm PIN `20`, đổi PIN `24`, đọc hồ sơ `70`, bắt đầu/gửi đoạn/commit `72/74/76`. Các mã này là INS hexadecimal; SELECT chuẩn dùng `CLA=00`, các lệnh riêng của applet dùng `CLA=80`.

**Demo của B:** phát hành thẻ demo; sai PIN một lần rồi nhập đúng; đổi PIN; lưu một hồ sơ ngắn và đọc lại bằng PIN mới. Kiểm tra tới mức khóa 3 lần sai thực hiện **cuối buổi trên thẻ demo**, sau khi đã xong phần lưu/đọc.

**Mô tả đúng source hiện tại:** PIN được triển khai bằng verifier và bộ đếm `attempts/status`, không dùng lớp `OwnerPIN`. Hồ sơ hiện đã được mã hóa trong applet; buổi 1 tập trung chứng minh ghi/đọc/lưu, buổi 2 B tiếp tục giải thích AES/HMAC/RSA trong chính các file của mình.

## 5. C — Đặc tả nghiệp vụ, bản ghi và biên nhận thao tác

### C cần trình bày

- Bài toán: cửa hàng giày quản lý thành viên bằng mã thẻ, PIN và thông tin hồ sơ; thành viên và quản trị có vai trò khác nhau.
- Mô tả chức năng rõ đầu vào/kết quả: phát hành, xem/sửa hồ sơ, đổi PIN, trạng thái thẻ; giới thiệu mục đích nạp/thanh toán/điểm/quản trị/QR trong toàn đề tài.
- Giải thích phần service điều phối: nhận yêu cầu, gọi applet, nhận kết quả/biên nhận rồi cập nhật bản ghi.
- Giải thích metadata như mã thao tác, sequence, phiên bản hồ sơ/PIN và trạng thái hoàn tất ở mức cần cho buổi 1.
- Phân biệt **dữ liệu được lưu trong applet** với **bản đồng bộ trên Firestore** và **journal hỗ trợ phục hồi**.

### Bảng đặc tả C chuẩn bị cùng B/D

| Chức năng lần 1 | Đầu vào | Kết quả/điều kiện cần mô tả |
|---|---|---|
| Phát hành thẻ | Tài khoản đăng nhập, tên, PIN 6 chữ số. | Thẻ được cá nhân hóa, có mã thẻ và hồ sơ ban đầu; không tạo thêm thẻ trùng cho tài khoản đã có thẻ. |
| Kiểm PIN | Thẻ và PIN. | Đúng thì xác thực; sai thì giảm lượt; hết 3 lượt thì khóa. |
| Đổi PIN | PIN cũ và PIN mới. | PIN cũ hợp lệ, PIN mới đúng định dạng/khác PIN cũ; PIN mới đọc được hồ sơ. |
| Lưu/đọc hồ sơ | PIN và các trường hồ sơ. | Applet ghi dữ liệu; đọc lại trả đúng nội dung; tổng JSON nằm trong giới hạn 1.024 byte. |
| Xem thẻ và kết quả | Tài khoản/thẻ hiện tại. | Hiện mã, trạng thái và thông báo thành công/lỗi; UI không tự quyết định kết quả xác thực. |

### File đúng phần của C

| File trên GitHub | Đoạn cần học cho lần 1 |
|---|---|
| [service.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/service.cjs) | `issue()`, `toRecord()`, `sync()`, `finalize()`: điều phối và tạo/cập nhật bản ghi sau khi applet xử lý. B vẫn giải thích `CardPin.initialize()` và ghi hồ sơ trong applet. |
| [CardWallet.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/applet/src/com/smarteshop/card/CardWallet.java) | `prepareReceipt()`, `publishReceipt()`, `replayed()` được các thao tác đổi PIN/ghi hồ sơ dùng chung. Hàm `wallet()` và quy tắc tiền/điểm vẫn thuộc C, trình bày sâu ở mốc hoàn thiện nghiệp vụ. |
| [journal.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/journal.cjs) | `begin()`, `save()` và trạng thái thao tác; giải thích lý do có mã thao tác/nhật ký. |
| [firestore.cjs](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/javacard/bridge/firestore.cjs) | Đọc/ghi bản đồng bộ; đây là phần hỗ trợ của hệ thống hiện có, không thay bằng chứng lưu thông tin vào applet. |

**Demo của C:** sau khi B cấp thẻ/đổi PIN/lưu hồ sơ, chỉ ra yêu cầu đã hoàn tất và bản ghi trả về đã cập nhật. Có thể mở code `finalize()` để giải thích luồng; lần 1 chưa bắt buộc demo đầy đủ nạp tiền/thanh toán hoặc giảng cơ chế đối soát phức tạp.

`CardTransaction.java`, `CardTransactionAdapter.java`, `CardCheckout.java` và nhánh Smart Card trong `PaymentActivity.java` **vẫn thuộc C** theo bản tổng. Các file này dùng cho nghiệp vụ giao dịch ở các lần sau. Ghi hồ sơ/đổi PIN có biên nhận nội bộ, nhưng không phải mọi thao tác đều tạo một dòng lịch sử giao dịch tiền.

**Câu cần trả lời:** “Ý tưởng giải quyết bài toán gì?”, “Chức năng nhận gì/trả gì?”, “Vì sao có Firebase mà vẫn phải lưu trên applet?”.

## 6. D — Giao diện thành viên và nối các thao tác cơ bản

### D cần trình bày

- Màn hình chưa có thẻ, nút phát hành; màn hình có thẻ và dữ liệu hiển thị.
- Các nút mở hồ sơ, đổi PIN, kết nối simulator; trạng thái đang tải/thành công/lỗi.
- Luồng bấm nút → manager → bridge → kết quả cập nhật lại UI.
- Phân biệt nhập PIN ở UI với kiểm tra PIN trong applet; phối hợp B khi demo.
- Giữ các phần quản trị/QR của D cho mốc báo cáo tiếp theo, không chuyển cho người khác.

### File đúng phần của D

| File trên GitHub | Đoạn cần học cho lần 1 |
|---|---|
| [VirtualCardActivity.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/ui/VirtualCardActivity.java) | `initViews()`, `setupEvents()`, `loadCardData()`, `displayCardDetails()`; nút mở form phát hành/đổi PIN và thông báo kết quả. |
| [VirtualCard.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/model/VirtualCard.java) | Model thẻ dùng hiển thị: mã thẻ, trạng thái, số dư/điểm, phiên bản và thông tin bản đồng bộ. Model hồ sơ cá nhân `CardProfile.java` vẫn thuộc B. |
| [VirtualCardManager.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/service/VirtualCardManager.java) | API chức năng mà màn hình gọi: đọc/phát hành thẻ, kiểm/đổi PIN, tải/lưu hồ sơ. D trình bày cách nối lời gọi; B giải thích logic PIN/hồ sơ. |
| [AppletCardManager.java](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/java/com/example/appbanhang/smartcard/service/AppletCardManager.java) | `getCurrent()`, `issue()`, `verify()`, `profile()` và callback cập nhật model/UI. Đây là file dùng chung theo nhánh chức năng. |
| [activity_virtual_card.xml](https://github.com/ichi-ichigo/Appbanhang/blob/main/SmartCard/android-source/src/main/res/layout/activity_virtual_card.xml) | Bố cục màn hình thẻ, nút chức năng, trạng thái tải/lỗi và khu vực thông tin. |

**Demo của D:** mở app → Tài khoản → Thẻ thành viên; giới thiệu bố cục/nút chức năng, sau đó phối hợp B thao tác PIN và hồ sơ. Màn hình `CardProfileActivity.java` và dialog PIN vẫn do B học/trình bày như bản tổng; D phụ trách điểm mở và nhận kết quả tại màn hình thẻ.

**Câu cần trả lời:** “Màn hình nào đã chạy?”, “Nút này gọi service nào?”, “Kết quả PIN/lưu hồ sơ được đưa về UI thế nào?”.

## 7. Kịch bản báo cáo và demo lần 1

| Bước | Người | Nội dung và kết quả cần thấy |
|---|---|---|
| 1 | **A + C** | Giới thiệu bài toán; C mô tả chức năng/đầu vào/kết quả, A giải thích kiến trúc Android–bridge–applet. |
| 2 | **A** | Bật hệ thống, mở source applet, minh họa SELECT/INFO và kết nối đang hoạt động. |
| 3 | **D** | Trình bày giao diện thực tế và đường mở các chức năng cơ bản. |
| 4 | **B + D** | Phát hành thẻ demo với PIN nhóm tự chọn; sai PIN một lần rồi nhập đúng; đổi PIN và kiểm tra PIN cũ/mới. |
| 5 | **B** | Lưu họ tên/ngày sinh/liên hệ mẫu ngắn, đóng/mở màn hình hồ sơ và đọc lại bằng PIN mới; chỉ đoạn ghi/đọc trong applet. |
| 6 | **C** | Giải thích kết quả/biên nhận/bản ghi đồng bộ của thao tác vừa làm; phân biệt với dữ liệu thực sự trên thẻ. |
| 7 | **B + D** | Cuối buổi, kiểm tra 3 lần sai trên thẻ demo để chứng minh giới hạn; UI hiện trạng thái bị khóa. |

Chuẩn bị **thẻ/tài khoản demo riêng**, hồ sơ chỉ chứa dữ liệu mẫu và tổng JSON dưới **1.024 byte**. Giới hạn đến mức khóa làm sau cùng để không chặn demo ghi/đọc. Các lần nhập sai cần là các thao tác riêng; retry cùng một operation ID đã bị từ chối không trừ thêm lượt.

### Cách chỉ ra thông tin đã lưu trên thẻ

1. D mở màn hình, B gửi lưu hồ sơ; chỉ các INS `72/74/76` trong `CardApdu.java` và hàm tương ứng ở `CardProfile.java`.
2. Chỉ vùng `cipherA/cipherB`, `profileLength/profileVersion` trong `MemberCardApplet.java`: đây là trạng thái persistent của applet. `plain` là buffer transient, được xóa sau xử lý.
3. B đọc lại qua INS `70` sau kiểm PIN. Không chỉ mở bảng Firestore rồi kết luận đã lưu vào thẻ.
4. A giải thích: applet giữ trạng thái khi VM chạy; checkpoint/archive trên PC hỗ trợ khôi phục khi mở lại simulator. C giải thích Firestore chỉ là bản đồng bộ trong kiến trúc hiện tại.

## 8. Ranh giới giữ nguyên cho các lần sau

| Mảng/file | Chủ trì cố định | Lần 1 chọn phần nào? |
|---|---|---|
| Vòng đời applet, dispatch APDU, native runtime và checkpoint | **A** | Cấu trúc, kết nối và đường ghi/đọc; chưa cần phân tích toàn bộ giao thức checkpoint. |
| `CardPin.java`, `CardProfile.java`, hồ sơ Android và mật mã | **B** | PIN và lưu/đọc; lần 2 tiếp tục AES/HMAC/RSA trong cùng mảng. |
| `CardWallet.java`, `service.cjs`, `journal.cjs`, `firestore.cjs`, nghiệp vụ tiền/điểm | **C** | Đặc tả chức năng, bản ghi và biên nhận hỗ trợ thao tác; các lần sau tiếp tục ví/giao dịch. |
| Màn hình thẻ, model `VirtualCard`, facade manager, quản trị và QR | **D** | UI thành viên cơ bản và nối chức năng; các lần sau tiếp tục quản trị/QR. |

Các hàm trong `card-runtime.cjs`, `CardApdu.java`, `service.cjs`, `AppletCardManager.java` được dùng chung theo chức năng như bản tổng. Ví dụ B giải thích PIN/hồ sơ, C giải thích receipt/đồng bộ, A giải thích vận chuyển APDU và D giải thích callback UI.

## 9. Mở source và chạy trước buổi báo cáo

- [Source applet Java Card](https://github.com/ichi-ichigo/Appbanhang/tree/main/SmartCard/javacard/applet/src/com/smarteshop/card).
- [Source bridge](https://github.com/ichi-ichigo/Appbanhang/tree/main/SmartCard/javacard/bridge).
- [Source Android của thẻ](https://github.com/ichi-ichigo/Appbanhang/tree/main/SmartCard/android-source/src/main).
- [README: cài môi trường, build APK và chạy simulator](https://github.com/ichi-ichigo/Appbanhang#readme).

Sau khi chuẩn bị môi trường theo README, cài APK, cắm điện thoại và cho phép gỡ lỗi USB; nháy **RUN_SIMULATOR.bat**, giữ JCIDE/máy tính chạy rồi mở phần Thẻ thành viên. Nếu JCIDE hỏi xem tutorials ở lần đầu thì chọn **Cancel**. Nếu đang dừng tại breakpoint, dùng **F5** để APDU hoàn tất trước khi đổi người demo.
