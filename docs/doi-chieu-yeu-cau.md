# Đối chiếu yêu cầu đề tài 3: Quản lý công việc học tập

## Phạm vi và trạng thái

- Nhánh hiện tại: `fix/ai-integration`; tại thời điểm bắt đầu nhánh đã trỏ cùng commit với `develop` (`59a14c7`). Các thay đổi trong lượt này chưa commit, push hoặc merge.
- AI dùng FastAPI/OpenAI. Khóa nằm trong `server/.env` trên máy chạy backend; Android chỉ biết URL backend.
- Trang chủ có 5 lựa chọn. Tổng quan và trình lập kế hoạch là màn hình con; không hiển thị tên/mã thành viên trên giao diện.

## Bảng yêu cầu và cách kiểm tra

| Yêu cầu | Vị trí triển khai | Cách kiểm tra | Kết quả thực tế |
| --- | --- | --- | --- |
| Quản lý môn học | `app/src/main/java/com/example/quanlycongviechoctap/ui/subjects/SubjectsFragment.kt`; `data/StudyRepository.kt`; `data/local/dao/SubjectDao.kt` | Thêm, sửa, xóa; xóa môn có nhiệm vụ phải xác nhận. `FinalFlowTest` tạo môn qua form; repository test xác minh xóa dây chuyền. | Đạt trên Pixel 6 API 35; test instrumentation đầy đủ thành công. |
| Quản lý nhiệm vụ và hạn nộp | `ui/tasks/TasksFragment.kt`; `data/local/entity/TaskEntity.kt`; `data/local/dao/TaskDao.kt` | Tạo/sửa/xóa nhiệm vụ, chọn môn/ưu tiên/hạn, xem chi tiết; kiểm tra hạn trong Tổng quan và Nhắc việc. | Đạt; luồng UI tạo nhiệm vụ và các test tổng quan/hạn nộp thành công. |
| Nhắc việc | `reminders/ReminderPolicy.kt`, `ReminderScheduler.kt`, `ReminderWorker.kt`, `ReminderNotifications.kt`; `ui/reminders/RemindersFragment.kt` | Kiểm tra lịch WorkManager được thay/hủy; worker đọc lại trạng thái, quyền và hạn; quyền bị từ chối không làm mất danh sách hạn. | Đạt trong instrumentation trên emulator. Thời điểm notification thật vẫn phụ thuộc Android/WorkManager; xem mục giới hạn bên dưới. |
| Theo dõi tiến độ | `ui/progress/StepsProgressFragment.kt`; `data/TaskProgress.kt`; `data/StudyRepository.kt` | Tích/bỏ tích bước, thay thứ tự, sửa/xóa; kiểm tra 0%, 33%, 66%, 100%; giữ dữ liệu sau mở Activity lại. | Đạt bằng UI/repository test; live AI test cũng hoàn thành một bước và đọc lại trạng thái. |
| AI chia nhiệm vụ thành bước | Android: `data/AiStudyClient.kt`, `ui/StudyViewModel.kt`, `ui/progress/StepsProgressFragment.kt`; backend: `server/main.py` `/ai/task-breakdown` | Gửi nhiệm vụ “Hoàn thành bài tập lớn Android”; kiểm tra phản hồi 3–12 bước, không rỗng/trùng; sửa nội dung rồi xác nhận lưu; thử hủy và lỗi. | Đạt bằng gọi OpenAI thật và `AiLiveIntegrationTest`; phản hồi thực tế dưới đây có 8 bước. Kiểm thử UI fake chỉ dùng làm test và không được tính là bằng chứng AI. |
| AI đề xuất kế hoạch | Android: `data/AiStudyClient.kt`, `data/StudyPlanGenerator.kt`, `data/StudyRepository.kt`, `ui/plan/StudyPlanFragment.kt`; backend: `server/main.py` `/ai/study-plan` | Yêu cầu kế hoạch cho cùng nhiệm vụ; kiểm tra đủ ID đúng một lần, ngày hợp lệ, giới hạn bước/ngày; xem trước, hủy hoặc xác nhận lưu. | Đạt bằng gọi OpenAI thật ở backend và từ Android; Room lưu đầy đủ kế hoạch, bước được hoàn thành và Nhắc việc vẫn mở được. |
| Một Trang chủ dẫn đến các chức năng; không có thông tin thành viên | `ui/home/HomeFragment.kt`, `ui/AppSection.kt`, `MainActivity.kt`, `res/layout/fragment_home.xml` | `FinalFlowTest` mở 5 khu vực; rà chuỗi giao diện và layout. | Đạt; chỉ có 5 lựa chọn ở Trang chủ, các màn hình khác được mở từ Trang chủ/Tổng quan/nhiệm vụ. Không tìm thấy tên hoặc mã thành viên trong tài nguyên giao diện. |

## Luồng hoàn chỉnh

| Bước | Kiểm thử / thao tác | Kết quả |
| --- | --- | --- |
| Tạo môn → tạo nhiệm vụ có hạn | `FinalFlowTest.createSubjectTaskStepsSavePlanCompleteSearchAndOpenAllFiveSections` | Đạt trên Pixel 6 API 35. |
| AI chia bước | `AiLiveIntegrationTest.realAiBreaksDownAndPlansTheRequestedAndroidAssignment`; backend gọi OpenAI thật | Đạt; endpoint trả bước, UI Android hiển thị danh sách để xem lại. |
| Chỉnh sửa và lưu bước | `FinalFlowTest` chỉnh nội dung danh sách trong hộp thoại rồi lưu; live test xác nhận lưu các bước thật | Đạt; dữ liệu chỉ ghi sau thao tác xác nhận. |
| Hủy đề xuất / lỗi AI | `FinalFlowTest` hủy hộp thoại, gửi lại danh sách trùng và tạo lỗi AI test-only | Đạt; số bước cũ không đổi, không lưu trùng. |
| AI đề xuất kế hoạch → xác nhận | `AiLiveIntegrationTest` qua `AiStudyClient` thật; gọi nút xem trước/lưu trên Android | Đạt; backend xác minh lịch trước khi trả, app xác minh lần nữa trước khi lưu Room. |
| Bấm lưu lặp | `StudyPlanRepositoryTest.aiPlanDatesPersistAndRepeatedStepSaveDoesNotDuplicateRows` | Đạt; lưu lại thay lịch cùng nhiệm vụ, không nhân bản hàng; bước trùng tên không được thêm lại. |
| Hoàn thành bước → cập nhật tiến độ | `FinalFlowTest` và `AiLiveIntegrationTest` | Đạt; Room phản ánh bước xong và phần trăm tiến độ cập nhật. |
| Xem hạn và nhắc việc | `FinalFlowTest`, `RemindersTest`, `AiLiveIntegrationTest` | Đạt; nhiệm vụ có hạn còn trong Room, màn hình Nhắc việc mở được sau khi dùng AI. |

## Migration, offline và an toàn dữ liệu

| Kiểm tra | Vị trí | Kết quả |
| --- | --- | --- |
| Schema v1 → v2 → v3 giữ dữ liệu môn, nhiệm vụ, bước, lịch cũ | `data/local/StudyDatabase.kt`; `androidTest/.../DatabaseMigrationTest.kt` | Đạt trên emulator. Cột liên kết bước của lịch cũ tiếp tục nullable; dữ liệu cũ được giữ. |
| Schema v2 → v3 giữ quan hệ và mặc định nhắc tắt | `androidTest/.../DatabaseMigrationTest.kt` | Đạt trên emulator. |
| Quản lý thủ công khi không dùng AI | Màn hình thủ công dùng `StudyRepository`/Room; các nút mạng chỉ là hai thao tác AI | Đạt qua test UI/Room chạy với backend AI giả hoặc không gọi backend. Chưa thực hiện thao tác tắt Wi-Fi bằng tay trên thiết bị thật. |
| Hủy đề xuất/lỗi AI không xóa dữ liệu | Bản nháp AI không ghi xuống Room; repository chỉ lưu sau xác nhận và dùng transaction | Đạt qua test UI và test repository. |
| Chống lưu trùng | `saveSuggestedSteps`, `saveStudyPlan`, index unique `plan_entries.stepId` | Đạt; test lặp lưu bước/kế hoạch không tạo bản sao. |
| Khóa API không vào Android/Git/log | `.gitignore`; cấu hình server; rà APK, file Git đang theo dõi và output/log build | Đạt: APK 0 hit khóa/chuỗi khóa; Git đang theo dõi 0 hit; `server/.env` bị ignore; build/log 0 hit. Không hiển thị giá trị khóa trong báo cáo. |

## Kết quả AI thật

Ngày chạy: **12/12/2026**, múi giờ `Asia/Ho_Chi_Minh`. `server/.env` đã có cấu hình `OPENAI_API_KEY` và `OPENAI_MODEL`; giá trị không được in ra. Không dùng mock trong hai kết quả dưới đây.

Nhiệm vụ: **Hoàn thành bài tập lớn Android**. Backend trả HTTP 200 cho chia bước và lập kế hoạch. Một kết quả chia bước thực tế gồm:

1. Phân tích yêu cầu và chức năng của ứng dụng
2. Thiết kế giao diện người dùng (UI)
3. Lập trình các tính năng chính của ứng dụng
4. Tích hợp các thành phần và thư viện cần thiết
5. Kiểm thử ứng dụng trên thiết bị thật và giả lập
6. Sửa lỗi và tối ưu hiệu năng ứng dụng
7. Chuẩn bị nội dung và cấu trúc báo cáo
8. Viết báo cáo hoàn chỉnh và trình bày kết quả

Với giới hạn **2 bước/ngày**, kết quả AI thật xếp lịch:

| Ngày | Bước |
| --- | --- |
| 12/12/2026 | Phân tích yêu cầu; thiết kế giao diện |
| 13/12/2026 | Lập trình tính năng; tích hợp thành phần |
| 14/12/2026 | Kiểm thử; sửa lỗi và tối ưu |
| 15/12/2026 | Chuẩn bị nội dung/cấu trúc báo cáo |
| 16/12/2026 | Viết và trình bày báo cáo |

`AiLiveIntegrationTest` cũng chạy qua client và giao diện Android bằng backend/API thật: nhận bước, xác nhận lưu, yêu cầu kế hoạch, lưu kế hoạch, hoàn thành bước và mở Nhắc việc. Kết quả live riêng: **1 test đạt**. Bộ instrumentation thường dùng fake cho tính ổn định và bỏ qua test live nếu không truyền `realAi=true`.

## Kết quả build và kiểm thử

Lệnh build tổng hợp chạy trên emulator **Pixel 6 API 35**:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug
server/.venv/bin/python -m unittest discover -s server -p 'test_*.py' -v
```

- Android debug APK/build: **BUILD SUCCESSFUL**.
- Unit Android: **23 đạt, 0 lỗi, 0 bỏ qua**.
- Instrumentation mặc định: **22 test, 21 đạt, 0 lỗi, 1 bỏ qua** (`AiLiveIntegrationTest` cần bật tường minh); luồng UI, v1/v2 migration và dữ liệu đều đạt.
- Instrumentation live AI chạy riêng: **1 đạt**, không mock.
- Backend unittest: **6 đạt, 0 lỗi**; gồm kết quả AI, ràng buộc kế hoạch, sửa một lần khi phản hồi thiếu và timeout.
- Lint: **0 lỗi, 37 cảnh báo**. Báo cáo: `app/build/reports/lint-results-debug.html`.
- Báo cáo test: `app/build/reports/tests/testDebugUnitTest/index.html` và `app/build/reports/androidTests/connected/debug/index.html`.

## Ảnh cần chụp bổ sung cho báo cáo

1. Trang chủ đủ 5 khu vực, không có tên/mã thành viên.
2. Danh sách môn và form tạo nhiệm vụ gồm môn, ưu tiên, hạn nộp, tùy chọn nhắc.
3. Kết quả AI chia bước trước khi sửa; hộp thoại sau khi người dùng chỉnh; danh sách sau khi lưu.
4. Hủy gợi ý bước và trạng thái cũ còn nguyên; trạng thái khi backend lỗi/mất mạng.
5. Xem trước kế hoạch AI có ngày và bước; lịch cũ sau khi hủy; lịch mới sau khi xác nhận.
6. Tiến độ 0%, 33%, 66% và 100%; một bước đã hoàn thành được thể hiện trong lịch.
7. Tổng quan, lọc/tìm kiếm, nhóm nhiệm vụ sắp đến hạn và quá hạn.
8. Nhắc việc khi được cấp quyền và khi bị từ chối; trang cài đặt notification channel.
9. Dữ liệu trước/sau khi nâng cấp database hoặc mở lại ứng dụng sau khi hoàn thành một phần nhiệm vụ.

Khi chụp, dùng dữ liệu giả và che thông báo/tên tài khoản trên thanh trạng thái. Không chụp `.env`, khóa API, màn hình terminal chứa biến môi trường hoặc thông tin thành viên.
