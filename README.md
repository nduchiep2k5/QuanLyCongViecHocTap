# Quản lý công việc học tập

Ứng dụng Android bằng Kotlin, giao diện XML/Material, dữ liệu cục bộ Room, nhắc việc bằng WorkManager. Không cần tài khoản hoặc máy chủ. Trang chủ là màn hình gốc duy nhất, có đúng 5 lựa chọn; không hiển thị tên, mã sinh viên hoặc người phụ trách của nhóm thực hiện.

## Mở và chạy project

1. Mở Android Studio → **Open** → chọn thư mục chứa `settings.gradle.kts`, chờ Gradle Sync.
2. Cấu hình SDK trong SDK Manager và Gradle JDK. Cấu hình trong repo: compile/target SDK **37**, min SDK **26**, AGP **9.5.3**, Gradle Wrapper **9.6.0**, daemon JVM **25** (`gradle/gradle-daemon-jvm.properties`). Dùng Android Studio tương thích với cấu hình này; lần đầu cần Internet để tải SDK/dependency/JDK nếu chưa có.
3. Android Studio tạo `local.properties` với `sdk.dir` phù hợp máy của bạn. Không sao chép đường dẫn SDK của máy khác và không commit file này.
4. Tạo máy ảo API 26 trở lên trong **Device Manager**; dùng API 33+ để demo quyền thông báo. Chọn module **app**, chọn thiết bị rồi **Run**.
5. Trên macOS/Linux có thể dùng lệnh dưới đây; trên Windows thay `./gradlew` bằng `gradlew.bat`. Nếu wrapper thiếu quyền chạy trên macOS/Linux, chạy `chmod +x gradlew`.

```sh
./gradlew :app:assembleDebug
./gradlew :app:installDebug
```

Mở **Quản lý học tập** trên máy ảo. APK: `app/build/outputs/apk/debug/app-debug.apk`. Để giữ dữ liệu khi cập nhật, dùng Run hoặc `adb install -r` cùng application ID/chữ ký; không uninstall hoặc Clear data. Lệnh `adb` trong hướng dẫn cần có Android SDK `platform-tools` trong PATH.

## Năm lựa chọn trên Trang chủ

| Lựa chọn | Chức năng |
| --- | --- |
| Quản lý môn học | Thêm, đổi tên, xóa môn; xác nhận xóa cả nhiệm vụ liên quan. |
| Quản lý nhiệm vụ | Chọn môn, tiêu đề, mô tả, ưu tiên, ngày/giờ hạn nộp; thêm/sửa/xóa, xem chi tiết và cấu hình nhắc. |
| Các bước và tiến độ | Thêm/sửa/xóa/đổi thứ tự bước, tích/bỏ tích, xem tiến độ; hoàn thành thủ công khi không có bước. |
| Đề xuất kế hoạch, tổng quan | Mở Tổng quan với số đếm, tìm kiếm và bộ lọc; nút **Đề xuất kế hoạch** mở xem trước/lưu kế hoạch theo ngày. |
| Nhắc việc và hạn nộp | Danh sách nhiệm vụ chưa xong theo hạn, trạng thái quyền thông báo và nút mở cài đặt/xin quyền. |

Nút **Quay lại** trở về màn hình trước. Tổng quan và Đề xuất kế hoạch là màn hình con, không phải một Trang chủ thứ hai.

### Quy tắc tiến độ và kế hoạch

- Có bước: tiến độ = số bước hoàn thành / tổng số bước × 100, lấy phần nguyên; chỉ hoàn thành khi tất cả bước hoàn thành. Không cho đánh dấu hoàn thành thủ công khi còn bước.
- Không có bước: trạng thái thủ công tương ứng 0%/100%. Xóa bước cuối giữ trạng thái hoàn thành hiện tại. Thêm bước mới hoặc bỏ tích sẽ tính lại trạng thái.
- Kế hoạch lấy các bước chưa xong theo thứ tự, chia từ hôm nay đến ngày hạn nộp, tối đa 1–5 bước/ngày. Đây là phân bổ **theo ngày**, không phải dự báo số giờ cần học.
- Không tạo kế hoạch nếu đã đến/quá hạn, thiếu hạn, hết bước cần làm hoặc không đủ số ngày. Khi dữ liệu đã thay đổi sau xem trước, từ chối lưu đề xuất cũ.
- Lưu kế hoạch mới thay kế hoạch trước của nhiệm vụ. Sửa tên bước và dấu hoàn thành phản ánh trong kế hoạch đã lưu. Xóa bước xóa mục kế hoạch liên quan. **Đổi hạn nộp xóa kế hoạch cũ**; người dùng cần tạo và lưu đề xuất lại.
- Xóa nhiệm vụ hoặc môn học xóa dây chuyền bước/kế hoạch; không ảnh hưởng môn khác. Dữ liệu lưu trong `study_planner.db`, schema hiện tại phiên bản 3, có migration 1→2→3.

### Tổng quan, tìm kiếm và hạn nộp

- Số đếm toàn bộ nhiệm vụ: chưa xong, đã xong, sắp đến hạn trong **24 giờ tới**, quá hạn. Đúng thời điểm hạn nộp được coi là quá hạn nếu chưa hoàn thành; không lưu thêm trạng thái quá hạn vào database.
- Danh sách gần hạn gồm tối đa 5 nhiệm vụ chưa xong có hạn trong tương lai, tăng dần theo hạn. Nhiệm vụ không có hạn vẫn vào số đếm chưa/đã xong nhưng không vào nhóm hạn.
- Tìm theo tiêu đề có dấu/không dấu, không phân biệt hoa/thường; kết hợp môn học, mức ưu tiên và trạng thái. Bộ lọc chỉ tác động danh sách kết quả, không đổi số tổng hoặc 5 việc gần hạn. Giữ lựa chọn khi quay lại/tạo lại Activity; có nút xóa bộ lọc.
- Màn hình **Nhắc việc** dùng nhóm **Sắp đến hạn** cho mọi hạn trong tương lai (khác cửa sổ 24 giờ của số đếm Tổng quan); nhóm **Quá hạn** chỉ chứa nhiệm vụ chưa xong. Giao diện giải thích phạm vi này.
- Dữ liệu thay đổi được quan sát qua Room; mốc hạn cập nhật mỗi 15 giây khi màn hình đang mở và khi quay lại.

### Nhắc việc và quyền thông báo

- Trong thêm/sửa nhiệm vụ: **Không nhắc**, **Trước 24 giờ**, **Trước 1 giờ**. Có notification channel **Nhắc việc và hạn nộp**.
- Android 13+ xin `POST_NOTIFICATIONS` khi lưu nhắc lần đầu. Từ chối quyền vẫn lưu nhiệm vụ, hiển thị hạn nộp, tìm kiếm và tiến độ bình thường. Nút cài đặt trên màn hình Nhắc việc cho phép xin lại/mở cài đặt hệ thống.
- Mỗi nhiệm vụ có công việc WorkManager riêng: thay lịch khi đổi hạn/thời gian nhắc; hủy khi tắt nhắc, hoàn thành, xóa nhiệm vụ hoặc xóa môn. Mở app đối chiếu lại lịch với dữ liệu.
- Trước khi gửi, worker kiểm tra dữ liệu hiện tại: nhiệm vụ tồn tại, chưa xong, lịch vẫn đúng, chưa quá hạn và quyền/kênh đang bật. Lưu dấu đã gửi để không gửi lặp cùng lịch.
- WorkManager **không bảo đảm chính xác từng phút**. Nếu mốc nhắc đã qua nhưng hạn chưa tới thì được chạy ngay khi hệ thống cho phép; nếu đã quá hạn thì không gửi nhắc cũ. Sau khi force-stop, cần mở lại app để công việc nền tiếp tục được hệ thống cho phép chạy.

## Kịch bản demo và kết quả mong đợi

Dùng dữ liệu demo riêng, tránh xóa dữ liệu học tập thật.

1. **Trang chủ:** chỉ ra đúng 5 thẻ, mở từng thẻ rồi quay lại. Chụp màn hình khi chưa có dữ liệu; không có thông tin nhóm thực hiện.
2. **Môn và nhiệm vụ:** tạo môn “Lập trình Android”; tạo “Bài tập Room”, ưu tiên cao, hạn sau 2 ngày. Thử bỏ trống tên/tiêu đề/ngày giờ để thấy kiểm tra đầu vào, sau đó lưu hợp lệ.
3. **Chia bước:** thêm “Thiết kế dữ liệu”, “Viết giao diện”, “Kiểm thử”; sửa tên và đổi thứ tự. Ban đầu 0/3, 0%.
4. **Kế hoạch:** Trang chủ → Đề xuất kế hoạch, tổng quan → Đề xuất kế hoạch; chọn nhiệm vụ, giới hạn 2 bước/ngày → xem trước → lưu. Ngày đầu 2 bước, ngày tiếp 1 bước.
5. **Tiến độ:** hoàn thành 1 bước → 33%; 2 bước → 66%; 3 bước → 100%. Kiểm tra chi tiết nhiệm vụ, Tổng quan và dấu đã xong trong kế hoạch. Bỏ tích một bước → 66%, nhiệm vụ trở lại chưa xong.
6. **Tìm kiếm:** gõ “bai tap room”, lọc môn/ưu tiên/trạng thái. Thử không có kết quả, xóa bộ lọc, xoay màn hình. Số tổng không đổi do lọc.
7. **Hạn nộp:** thêm một nhiệm vụ hạn sau 1 giờ và một nhiệm vụ hạn hôm qua. Số sắp đến hạn +1, quá hạn +1 so với trước đó. Hoàn thành nhiệm vụ quá hạn không có bước → quá hạn giảm 1, đã xong tăng 1. Đề xuất kế hoạch cho nhiệm vụ quá hạn có bước phải bị từ chối.
8. **Nhắc nhanh:** nhiệm vụ hạn sau 30 phút, nhắc trước 24 giờ → mốc nhắc đã qua, công việc đủ điều kiện chạy ngay. Cho phép thông báo, đưa app về nền, chờ hệ thống chạy. Chạm thông báo mở Nhắc việc. Không yêu cầu xuất hiện đúng một phút cụ thể.
9. **Từ chối quyền:** dùng cài đặt hệ thống tắt Notifications hoặc từ chối hộp thoại lần đầu; tạo/sửa nhiệm vụ có nhắc. Danh sách vẫn hoạt động, worker không gửi. Bật lại, trở về app; thử thêm tắt riêng kênh thông báo.
10. **Sửa/xóa:** sửa mô tả/ưu tiên không đổi tiến độ; đổi hạn làm mất kế hoạch cũ để lập lại và thay lịch nhắc. Xóa một bước làm mất mục kế hoạch tương ứng. Xóa nhiệm vụ/môn có dữ liệu phụ thuộc; xác nhận dữ liệu phụ và lịch nhắc không còn, môn khác vẫn nguyên.
11. **Lưu bền:** giữ nhiệm vụ 1/2 bước (50%) và kế hoạch đã lưu; thoát/mở lại, xoay máy, rồi force-stop/mở lại. Kiểm tra tên, hạn, thứ tự bước, tiến độ và kế hoạch còn nguyên. Không Clear data/uninstall.

## Build và kiểm thử

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
# Máy ảo/thiết bị phải hiện trong adb devices:
./gradlew :app:connectedDebugAndroidTest
```

Bộ kiểm thử tạo dữ liệu riêng và dọn sau khi chạy (riêng `RestartPersistenceTest.aPrepare` giữ fixture cho bước `zVerifyAndClean`). Không chạy đồng thời nhiều phiên instrumentation trên cùng thiết bị.

| Phạm vi | Kiểm thử |
| --- | --- |
| Tiến độ | 0/50/100%, làm tròn 66%, thêm/bỏ tích/xóa bước, bỏ qua bước của nhiệm vụ khác, hoàn thành thủ công. |
| Đề xuất | Thứ tự, chỉ bước chưa xong, số bước/ngày, thiếu ngày/hạn, đúng thời điểm hết hạn, qua nửa đêm theo múi giờ. |
| Room/quan hệ | Lưu/mở database, thay kế hoạch, đề xuất cũ bị từ chối, đổi hạn vô hiệu hóa kế hoạch, hoàn thành/sửa tên bước, xóa dây chuyền và chặn bước mồ côi. |
| Migration | Fixture schema v2 → v3, giữ nhiệm vụ/bước/kế hoạch, mặc định nhắc tắt, quan hệ xóa vẫn đúng. |
| Tích hợp UI | Tạo môn/nhiệm vụ bằng form, chia bước, xem trước/lưu kế hoạch, hoàn thành bước, tạo lại Activity, tìm kiếm và 5 lựa chọn. |
| Tổng quan | Số đếm khi hoàn thành một phần/toàn bộ bước, hoàn thành thủ công, kết hợp lọc và giữ lọc khi tạo lại Activity. |
| Nhắc việc | Thay/hủy WorkManager theo sửa/hoàn thành/xóa, worker cũ/đã xóa, quyền bị từ chối và danh sách hạn vẫn hoạt động. |

Test quyền từ chối có điều kiện Android 13+ và quyền chưa được cấp; phải xem báo cáo **skipped**, không coi test bị bỏ qua là đã đạt. Thao tác nhấn **Không cho phép** trên hộp thoại hệ thống vẫn cần demo thủ công.

### Kiểm tra qua hai tiến trình riêng

Cài cả APK app và test trước; chạy `aPrepare`, force-stop app, rồi chạy `zVerifyAndClean` (không cài lại/không xóa data ở giữa):

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class 'com.example.quanlycongviechoctap.RestartPersistenceTest#aPrepare' com.example.quanlycongviechoctap.test/androidx.test.runner.AndroidJUnitRunner
adb shell am force-stop com.example.quanlycongviechoctap
adb shell am instrument -w -e class 'com.example.quanlycongviechoctap.RestartPersistenceTest#zVerifyAndClean' com.example.quanlycongviechoctap.test/androidx.test.runner.AndroidJUnitRunner
```

### Kết quả rà soát tích hợp — 11/12/2026

- Nhánh `fix/final-integration`, tạo từ `origin/develop` đã tích hợp; không push/merge.
- `:app:assembleDebug`, `:app:testDebugUnitTest`, `:app:lintDebug` và `:app:connectedDebugAndroidTest`: **BUILD SUCCESSFUL**.
- Unit: **20 đạt, 0 lỗi, 0 bỏ qua**.
- Máy ảo Pixel 6 API 35: **18 đạt, 0 lỗi, 0 bỏ qua**. Bao gồm luồng tạo môn → nhiệm vụ → chia bước → lưu kế hoạch → hoàn thành bước → tìm kiếm → mở Nhắc việc; migration v2→v3; xóa dây chuyền; quyền thông báo bị từ chối.
- Đóng tiến trình riêng: `aPrepare` đạt → `adb force-stop` → `zVerifyAndClean` đạt. Đã đọc lại tiến độ 50%, trạng thái bước, lựa chọn nhắc và các mục kế hoạch sau khi tiến trình được khởi chạy lại.
- Lint: **0 lỗi, 37 cảnh báo**. Cảnh báo chưa được dọn trong phạm vi rà soát này; xem báo cáo HTML/SARIF để biết vị trí và loại cảnh báo.
- Khi chạy Gradle theo tiêu chí daemon JDK 25, tải JDK bị treo trong môi trường hiện tại. Build cuối chạy bằng JDK 21 đã cài, tạm bỏ tiêu chí daemon trong lúc chạy rồi khôi phục `gradle/gradle-daemon-jvm.properties` nguyên trạng. Không có thay đổi trong repo đối với cấu hình daemon. Trên máy mới/offline, Gradle có thể cần tải JDK 25 trước khi khởi động theo cấu hình đã commit.
- Không phát hiện lỗi build, unit, instrumentation hoặc migration v2→v3 trong các kiểm tra trên. Đây không phải bằng chứng cho mọi phiên bản Android/thiết bị; mục kiểm tra thủ công bên dưới vẫn cần thực hiện.

Các báo cáo được tạo tại:

- Unit: `app/build/reports/tests/testDebugUnitTest/index.html`.
- Máy ảo: `app/build/reports/androidTests/connected/debug/index.html`.
- Lint: `app/build/reports/lint-results-debug.html`.
- XML máy ảo: `app/build/outputs/androidTest-results/connected/debug/`.

### Các bước vẫn cần thử thủ công

- Hộp thoại quyền lần đầu: Allow/Deny, từ chối nhiều lần rồi bật lại trong Settings; tắt riêng channel.
- Thông báo thật khi app nền, màn hình khóa/Doze, khởi động lại thiết bị, chạm thông báo. Kiểm thử scheduler không chứng minh thời gian giao thông báo thực tế.
- Giao diện trên màn hình nhỏ, font lớn, bàn phím, dark mode; thiết bị API 26–32 và thiết bị thật.
- Nâng APK từ các bản phát hành cũ thực tế, đặc biệt schema v1; test migration v2 không thay thế mọi đường nâng cấp.

## Tài liệu cần thu thập cho báo cáo

### Ảnh màn hình

Đặt ảnh riêng trong tài liệu báo cáo; dùng dữ liệu giả, tránh thông báo/tên cá nhân trên thanh hệ thống.

1. Trang chủ đủ 5 lựa chọn (có thể 2 ảnh khi cần cuộn).
2. Môn học và form nhiệm vụ hợp lệ; một ảnh lỗi nhập liệu.
3. Danh sách bước ở 0%, 33%/66% và 100%.
4. Xem trước kế hoạch, kế hoạch đã lưu có bước đã xong, cảnh báo không đủ ngày/quá hạn.
5. Tổng quan số đếm và 5 nhiệm vụ gần hạn; kết quả tìm có lọc và trường hợp không có kết quả.
6. Nhắc việc: sắp đến hạn/quá hạn; quyền bị từ chối nhưng danh sách vẫn hiện.
7. Hộp thoại xin quyền, thông báo thật và màn hình sau khi chạm thông báo.
8. Xác nhận xóa môn có nhiệm vụ và kết quả sau xóa; dữ liệu còn nguyên sau mở lại app.

### Sơ đồ

- Use case: quản lý môn, nhiệm vụ, bước, lập kế hoạch, tổng quan/tìm kiếm, nhắc việc.
- Sơ đồ điều hướng: Trang chủ → 5 màn hình, Tổng quan → Đề xuất kế hoạch, nhiệm vụ/kết quả tìm → Các bước và tiến độ.
- Kiến trúc: Activity/Fragment → ViewModel/Repository → DAO/Room; Room → scheduler → WorkManager → worker → notification.
- ERD với các khóa chính/ngoại và CASCADE; không vẽ WorkManager như bảng nghiệp vụ tự quản lý của ứng dụng.
- Sequence: lưu bước/tính lại tiến độ; thay hạn/thay lịch nhắc; worker đọc lại nhiệm vụ và kiểm tra quyền trước gửi.

```mermaid
erDiagram
    subjects ||--o{ tasks : "subjectId / CASCADE"
    tasks ||--o{ steps : "taskId / CASCADE"
    tasks ||--o{ plan_entries : "taskId / CASCADE"
    steps o|--o| plan_entries : "stepId unique / CASCADE"
```

`plan_entries.stepId` nullable để tương thích dữ liệu cũ; các kế hoạch mới do repository tạo đều gắn với bước thuộc đúng nhiệm vụ.

### Kết quả và bằng chứng

- Bảng test case: điều kiện đầu vào, thao tác, kỳ vọng, kết quả thực tế, Pass/Fail/Chưa thử, thiết bị/API, ngày chạy.
- Log `BUILD SUCCESSFUL`, tổng test đạt/thất bại/bỏ qua; xuất báo cáo HTML/XML và danh sách cảnh báo lint.
- APK debug, mã commit/nhánh đã kiểm tra, phiên bản công cụ và API máy ảo; không chỉ chụp một dòng build rồi kết luận mọi chức năng đạt.
- Video demo ngắn theo kịch bản trên; ghi thời gian nhắc dự kiến và lúc thông báo thực tế đến, không khẳng định WorkManager chạy chính xác.
- Danh sách giới hạn, lỗi còn tồn tại và các trường hợp chưa thử thủ công.
