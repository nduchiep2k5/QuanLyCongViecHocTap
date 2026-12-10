# QuanLyCongViecHocTap

Ứng dụng Android quản lý môn học, nhiệm vụ và các bước thực hiện; lưu dữ liệu cục bộ bằng Room.

## Các bước và tiến độ

- Mở **Các bước và tiến độ** từ trang chủ và chọn nhiệm vụ, hoặc mở chi tiết nhiệm vụ → **Quản lý bước**.
- Thêm, sửa tên, xóa bước; dùng ↑/↓ để thay đổi thứ tự; tích hoặc bỏ tích để cập nhật hoàn thành.
- Khi có bước, tiến độ = số bước hoàn thành / tổng số bước × 100, hiển thị phần trăm nguyên (bỏ phần thập phân). Nhiệm vụ chỉ hoàn thành khi tất cả bước hoàn thành.
- Bỏ tích hoặc thêm bước mới sẽ tính lại trạng thái. Không thể đánh dấu thủ công nhiệm vụ đang có bước.
- Khi không có bước, dùng nút đánh dấu/bỏ hoàn thành để chuyển giữa 0% và 100%. Xóa bước cuối giữ trạng thái hoàn thành hiện tại, sau đó có thể đổi thủ công.
- Tiến độ xuất hiện trong danh sách, chi tiết nhiệm vụ và màn hình quản lý bước. Ứng dụng không hiển thị thông tin thành viên.

`TaskProgressCalculator` là nơi duy nhất tính phần trăm và trạng thái theo bước. `StudyRepository` lưu thay đổi bước cùng trạng thái nhiệm vụ trong một transaction; đọc nhiệm vụ kèm bước nhất quán bằng Room. Sửa thông tin nhiệm vụ không ghi đè trạng thái mới bằng dữ liệu cũ của hộp thoại. Các màn hình dùng chung cách định dạng `formatTaskProgress`.

## Build và kiểm tra

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
# Cần thiết bị/máy ảo đã kết nối qua adb:
./gradlew :app:connectedDebugAndroidTest
```

APK debug: `app/build/outputs/apk/debug/app-debug.apk`.

Kiểm thử tự động bao phủ 0%, 50%, 100%; thêm/bỏ tích/xóa bước sau hoàn thành; sửa tên và đổi thứ tự; hoàn thành thủ công; giữ trạng thái khi mở lại database, tạo lại màn hình và đóng/mở lại Activity; hiển thị tiến độ ở danh sách và chi tiết. Dữ liệu kiểm thử được dọn sau khi chạy.

Kiểm tra mở lại ứng dụng: tạo nhiệm vụ có hai bước → tích một bước (50%) → đóng hẳn ứng dụng và mở lại → kiểm tra tên, thứ tự, dấu tích và tiến độ; tích bước còn lại (100%), bỏ một dấu tích (50%), bỏ cả hai (0%).

## Nhắc việc và hạn nộp

Mở từ thẻ **Nhắc việc và hạn nộp** ở Trang chủ. Hai nhóm chỉ gồm nhiệm vụ chưa hoàn thành có hạn nộp: **Sắp đến hạn** (mọi hạn trong tương lai) và **Quá hạn** (hạn nhỏ hơn hoặc bằng thời gian hiện tại), xếp hạn tăng dần. Danh sách cập nhật theo Room và mỗi 15 giây khi màn hình đang mở.

Trong hộp thoại thêm/sửa nhiệm vụ, chọn **Không nhắc**, **Trước 24 giờ** hoặc **Trước 1 giờ**. Android 13+ hỏi quyền khi lưu nhiệm vụ có nhắc lần đầu; từ chối vẫn lưu nhiệm vụ và hiển thị đầy đủ danh sách. Nút **Bật / cài đặt thông báo** trên màn hình Nhắc việc cho phép xin lại quyền hoặc mở cài đặt hệ thống.

WorkManager dùng công việc duy nhất cho từng nhiệm vụ, thay công việc cũ khi đổi hạn/thời gian nhắc. Theo dõi dữ liệu toàn ứng dụng để hủy cả khi hoàn thành qua bước, hoàn thành thủ công, xóa nhiệm vụ hoặc xóa môn học. Khi mở lại ứng dụng, lịch được đối chiếu với dữ liệu đã lưu. Worker đọc lại nhiệm vụ trong transaction ngay trước khi gửi, bỏ lịch cũ, nhiệm vụ đã xóa/hoàn thành/quá hạn; lưu dấu đã gửi để tránh gửi lại khi mở ứng dụng. Room nâng từ phiên bản 2 lên 3 bằng migration, giữ nguyên dữ liệu cũ; mặc định các nhiệm vụ cũ không bật nhắc.

Thời gian nhắc là thời điểm sớm nhất, không bảo đảm chính xác từng phút vì WorkManager chịu điều phối của Android. Nếu mốc nhắc đã qua nhưng hạn nộp chưa tới, công việc được phép chạy ngay; nếu đã quá hạn thì không gửi thông báo cũ. Không cần kết nối mạng. Xem [tài liệu WorkManager về độ trễ](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work).

### Thử trên máy ảo

1. Khởi động máy ảo Android 13+ trong Device Manager, chọn module `app` rồi Run; hoặc chạy `./gradlew :app:installDebug` và mở app.
2. Tạo môn học, tạo một nhiệm vụ có hạn trong quá khứ và một nhiệm vụ có hạn tương lai. Vào Trang chủ → Nhắc việc và hạn nộp, kiểm tra hai nhóm. Hoàn thành một nhiệm vụ để kiểm tra nó biến mất.
3. Tạo nhiệm vụ hạn ngày mai, giờ hiện tại cộng khoảng 3–5 phút, chọn **Trước 24 giờ**, cho phép thông báo. Đưa app về nền và chờ. Thời điểm chạy có thể muộn. Có thể thử nhanh bằng hạn sau 30 phút và nhắc trước 24 giờ: mốc nhắc đã qua nên công việc đủ điều kiện chạy ngay.
4. Chạm thông báo để mở Nhắc việc; nút quay lại đưa về Trang chủ. Đóng/mở lại app để kiểm tra không gửi lặp cùng lịch.
5. Với một nhiệm vụ có mốc nhắc còn ở tương lai, sửa hạn hoặc đổi 24 giờ thành 1 giờ. Trong Android Studio → App Inspection → Background Task Inspector, kiểm tra chỉ còn một công việc đang chờ cho nhiệm vụ đó.
6. Thử hoàn thành thủ công, hoàn thành mọi bước, xóa nhiệm vụ, và xóa môn học chứa nhiều nhiệm vụ có nhắc: công việc tương ứng phải bị hủy. Bỏ hoàn thành trước khi nhắc đã gửi sẽ tạo lại lịch.
7. Trong Settings → Apps → ứng dụng → Notifications, tắt quyền rồi mở app: hai nhóm vẫn hoạt động, không có thông báo. Bật lại qua nút cài đặt trong app, quay lại app để đối chiếu lịch. Cũng thử tắt riêng kênh **Nhắc việc và hạn nộp**.
8. Giữ dữ liệu rồi nâng cấp bản cũ bằng `adb install -r app/build/outputs/apk/debug/app-debug.apk` để kiểm tra migration. Không dùng Clear data/uninstall khi thử giữ dữ liệu.

Kiểm thử `ReminderPolicyTest` bao phủ mốc 24 giờ, chạy muộn, quá hạn, hoàn thành, tắt nhắc và chống gửi lặp. `RemindersTest` chạy với Room và WorkManager thật trên máy ảo, kiểm tra thay lịch, hủy theo tiến độ, xóa nhiệm vụ, xóa dây chuyền và worker có dữ liệu cũ.

## Tổng quan và tìm kiếm

Từ Trang chủ chọn **Đề xuất kế hoạch, tổng quan** để mở **Tổng quan học tập**. Nút **Đề xuất kế hoạch** bên trong vẫn mở chức năng lập kế hoạch hiện có. Trang chủ tiếp tục là màn hình gốc duy nhất; không có thông tin tên/mã thành viên.

- Bốn số đếm luôn tính trên **toàn bộ nhiệm vụ**: chưa xong, đã xong, sắp đến hạn trong 24 giờ tới, quá hạn. Hai nhóm hạn chỉ tính nhiệm vụ chưa xong. Đúng thời điểm hạn nộp được tính là quá hạn. Nhiệm vụ không có hạn vẫn được tính vào chưa/đã xong nhưng không vào hai nhóm hạn.
- Hiển thị tối đa 5 nhiệm vụ chưa xong có hạn tương lai gần nhất, theo hạn tăng dần; không bao gồm nhiệm vụ đã quá hạn. Chạm nhiệm vụ để quản lý bước và cập nhật tiến độ.
- Tìm theo tiêu đề, không phân biệt hoa/thường hoặc dấu tiếng Việt; kết hợp đồng thời môn học, mức ưu tiên và trạng thái. Trạng thái gồm tất cả, chưa xong, chưa bắt đầu, đang thực hiện, đã xong, sắp đến hạn và quá hạn. Kết quả có hạn xếp tăng dần, nhiệm vụ chưa có hạn nằm cuối.
- Bộ lọc chỉ áp dụng vào danh sách kết quả tìm kiếm; không đổi các số đếm tổng và danh sách 5 nhiệm vụ gần hạn. Có nút xóa toàn bộ bộ lọc và hướng dẫn riêng khi chưa có dữ liệu hoặc không tìm thấy kết quả. Giữ lựa chọn khi quay lại màn hình hoặc tạo lại Activity.
- Dữ liệu cập nhật từ Room khi sửa nhiệm vụ, hoàn thành/bỏ hoàn thành bước, hoàn thành thủ công hoặc xóa dữ liệu. Mốc hạn được tính lại mỗi 15 giây khi màn hình đang mở và khi quay lại. Không thêm cột hoặc lưu trạng thái quá hạn trùng lặp.

### Kiểm tra Tổng quan trên máy ảo

1. Run module `app`, mở Trang chủ → **Đề xuất kế hoạch, tổng quan**. Với dữ liệu trống, kiểm tra bốn số 0 và hướng dẫn thêm môn học/nhiệm vụ.
2. Tạo nhiệm vụ A có hạn trong một giờ, nhiệm vụ B có hạn hôm qua và nhiệm vụ C đã hoàn thành. Kiểm tra chưa xong +2, đã xong +1, sắp đến hạn +1, quá hạn +1 so với số liệu trước khi tạo.
3. Thêm bước cho A rồi hoàn thành bước cuối: chưa xong giảm 1, đã xong tăng 1, sắp đến hạn giảm 1. Bỏ hoàn thành một bước thì các số trở lại. Nếu mới hoàn thành một phần số bước, nhiệm vụ vẫn thuộc nhóm chưa xong.
4. Hoàn thành thủ công B khi không có bước: quá hạn và chưa xong giảm 1, đã xong tăng 1. Nhiệm vụ đã xong không bị tính quá hạn dù hạn đã qua.
5. Tìm tiêu đề có dấu/không dấu, chọn đồng thời môn học, ưu tiên và trạng thái; thử không có kết quả, xóa bộ lọc và xoay màn hình. Các số tổng không đổi khi lọc.
6. Mở **Đề xuất kế hoạch**, quay lại Tổng quan rồi quay lại Trang chủ. Kiểm tra luồng cũ vẫn hoạt động.

`DashboardCalculatorTest` bao phủ ranh giới thời gian, dữ liệu trống, nhiệm vụ không hạn, hoàn thành, sắp xếp/giới hạn 5 nhiệm vụ và kết hợp bộ lọc. `DashboardUiTest` kiểm tra số đếm trực tiếp sau thay đổi bước/nhiệm vụ, tìm không dấu, kết hợp bộ lọc, tạo lại Activity và điều hướng.
