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
