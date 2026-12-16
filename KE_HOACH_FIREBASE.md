# Tài khoản, đồng bộ và làm việc nhóm

Kế hoạch mở rộng ứng dụng Quản lý công việc học tập · Android Studio · [develop tại 6959ea8](https://github.com/nduchiep2k5/QuanLyCongViecHocTap/tree/6959ea8c2bfd7a6d4f862a871c3287c4ac48bf30)

Giữ Room để làm việc ngoại tuyến. Dùng Firebase Authentication cho tài khoản, Cloud Firestore để lưu dữ liệu đã đồng bộ và Firebase Cloud Messaging (FCM) để nhận thông báo nhóm. FastAPI hiện có kiểm tra quyền, đọc ghi Firestore và gửi FCM. Android tiếp tục đọc từ Room và chỉ trao đổi dữ liệu học tập với FastAPI.

## Cách sử dụng

1. Thực hiện từng prompt theo thứ tự P01 đến P09. Khi dùng bản Markdown, bạn có thể đặt file ở thư mục gốc cạnh settings.gradle.kts và dùng lệnh ngắn bên dưới. Khi dùng bản HTML, bấm Sao chép prompt ở từng bước.
2. Sau mỗi bước, xem thay đổi, chạy thử theo tiêu chí bên dưới, commit và push nhánh. Mở Pull Request vào develop, kiểm tra rồi merge. Cập nhật develop trước khi chuyển sang bước kế tiếp. Chỉ đưa bản đã nghiệm thu sang main.
3. Để thử trên hai máy, dùng cùng project Firebase và cùng một backend. Chuẩn bị tài khoản A, B và hai thiết bị D1, D2. Thử đồng bộ bằng A trên cả hai máy. Thử làm việc nhóm bằng A trên D1 và B trên D2.

```text
Đọc KE_HOACH_FIREBASE.md ở thư mục gốc. Áp dụng quy tắc chung và chỉ thực hiện P01, gồm cả kiểm thử và tiêu chí nghiệm thu. Sửa trực tiếp project, không tự push hoặc merge. Sau khi xong, dừng để tôi chạy thử.
```

Sau khi ghép xong bước hiện tại, thay P01 bằng mã tiếp theo. File hướng dẫn có thể để ngoài commit.

## Kế hoạch 4 tuần dự kiến

| Mốc | Bước | Điều kiện hoàn thành |
| --- | --- | --- |
| Tuần 1 | P01–P02 | Bản cũ nâng cấp được. A và B đăng nhập trên một máy mà không lẫn dữ liệu. |
| Tuần 2 | P03–P05 | Hai máy đồng bộ và máy mới khôi phục được sau khi mất mạng. |
| Tuần 3 | P06–P07 | Nhóm tạo, mời, chia sẻ, giao việc, cập nhật và thu hồi quyền được. |
| Tuần 4 | P08–P09 | Máy nhận thông báo từ server và nhóm có đủ bằng chứng chạy thử. |

| Bước | Nhánh từ develop | Công việc |
| --- | --- | --- |
| P01 | `feature/account-data-scope` | Tách dữ liệu khách và tài khoản |
| P02 | `feature/firebase-auth` | Đăng ký, đăng nhập và đăng xuất |
| P03 | `feature/sync-api` | API đồng bộ cá nhân trên Firestore |
| P04 | `feature/offline-sync` | Đồng bộ Android và nhập dữ liệu cũ |
| P05 | `feature/account-restore` | Khôi phục khi đổi điện thoại |
| P06 | `feature/team-api` | Nhóm, chia sẻ và phân quyền trên máy chủ |
| P07 | `feature/team-workspace` | Giao diện chia sẻ và làm việc nhóm |
| P08 | `feature/server-notifications` | Thông báo máy chủ bằng FCM |
| P09 | `test/cloud-integration` | Nghiệm thu trên hai thiết bị |

## Mã nguồn và quyết định thiết kế

| Vị trí | Điểm cần chú ý |
| --- | --- |
| Android | Kotlin, XML/Material, MainActivity và AppSection đang tổ chức 5 mục. Đặt Tài khoản và Hộp thư trên thanh trên, Nhóm học tập bên trong Quản lý nhiệm vụ. |
| Room v3 | StudyDatabase.getDatabase() đang giữ một instance. StudyApplication và StudyViewModel giữ repository. ReminderWorker tự mở database. Đổi tài khoản phải xử lý cả bốn vị trí. |
| Định danh | Các bảng subjects, tasks, steps và plan_entries có khóa Long tự tăng. Thêm UUID cho đồng bộ. Giữ stepId có thể null của kế hoạch cũ và không đồng bộ dấu đã nhắc trên từng máy. |
| Máy chủ | server/main.py đã có /health, /ai/task-breakdown và /ai/study-plan. Dùng lại FastAPI, giữ hợp đồng AI và cấu hình aiBaseUrl. App hiện dùng địa chỉ loopback để demo, cần backend HTTPS hoạt động liên tục khi dùng từ xa. |

| Phạm vi | Đề xuất |
| --- | --- |
| Phạm vi nhóm | Chủ nhóm chia sẻ một nhiệm vụ của mình, giao cho một thành viên và theo dõi tiến độ. Cả nhóm xem nhiệm vụ đã chia sẻ. Chỉ chủ nhóm hoặc người được giao được cập nhật tiến độ theo quyền. Vào Nhóm học tập từ Quản lý nhiệm vụ. |
| Dữ liệu cũ | Dữ liệu v3 ban đầu thuộc chế độ khách trên máy. Chỉ nhập vào tài khoản được chọn sau khi người dùng xem số lượng và xác nhận. Lưu các thay đổi cá nhân khi ngoại tuyến và gửi lại khi có mạng. |
| Giới hạn khôi phục | Máy mới nhận trạng thái gần nhất đã đồng bộ thành công. Trước khi đổi máy, kiểm tra hàng chờ trên máy cũ đã trống. Khôi phục theo tài khoản không phải chức năng quay lại phiên bản trước khi xóa. |
| Đồng bộ và nhắc việc | Đồng bộ khi đăng nhập, mở lại app, sau khi sửa, khi mạng trở lại và khi bấm Đồng bộ ngay. Bản đầu không cam kết cập nhật tức thời. WorkManager tiếp tục nhắc hạn cá nhân. FCM thông báo sự kiện nhóm, hộp thư giữ sự kiện để xem lại. |
| Bảo vệ quyền truy cập | Android dùng Firebase Auth và FCM. FastAPI là nơi duy nhất đọc ghi dữ liệu Firestore bằng Admin SDK. Vì SDK máy chủ bỏ qua Firestore Security Rules, backend bắt buộc kiểm tra UID, tư cách thành viên và quyền trên từng đối tượng. Chỉ dùng dữ liệu nhóm khi đã kiểm tra được quyền qua mạng. |

## Chuẩn bị theo từng mốc

| Thời điểm | Việc cần làm |
| --- | --- |
| Trước P01 | Lưu mốc Git của bản hiện tại. Tạo bộ dữ liệu thử trên bản cũ gồm 1 môn, 2 nhiệm vụ, 3 bước, 1 kế hoạch đã lưu và 1 lịch nhắc. Nâng cấp tại chỗ với cùng applicationId và chữ ký để kiểm tra migration. Đừng gỡ bản cũ trên máy chứa dữ liệu cần giữ. |
| Trước P02 | Trong Firebase Console, tạo hoặc chọn một project dành cho nhóm. Thêm ứng dụng Android với applicationId com.example.quanlycongviechoctap. Tải google-services.json vào app/google-services.json và bật Authentication → Sign-in method → Email/Password. Nếu applicationId thực tế đã đổi, dùng đúng giá trị của bản đang build. |
| Trước P03 | Tạo Cloud Firestore ở chế độ Production. Khóa truy cập trực tiếp từ ứng dụng cho các collection của dự án. FastAPI dùng Firebase Admin SDK và quyền IAM tối thiểu. Dùng Application Default Credentials hoặc trỏ GOOGLE_APPLICATION_CREDENTIALS đến khóa dịch vụ ngoài repo. Không đưa khóa này vào app. Có thể dùng Emulator Suite cho Auth và Firestore khi phát triển. |
| Trước P04 | Chạy cùng một FastAPI cho cả hai thiết bị. Với máy ảo hoặc điện thoại nối USB, chạy adb devices rồi adb -s SERIAL reverse tcp:8000 tcp:8000 cho từng thiết bị, thay SERIAL bằng mã thực. Dùng http://127.0.0.1:8000 cho debug qua đường hầm. Khi dùng ngoài máy phát triển, cấu hình URL HTTPS cho backend đang hoạt động. |
| Trước P08 | Kiểm tra Firebase Cloud Messaging API và quyền gửi của backend trong cùng project. Dùng thiết bị hoặc máy ảo có Google Play services, thử một máy cấp quyền và một máy từ chối. Cho tiến trình gửi sự kiện chạy trong lúc demo. Cần thử FCM thật riêng với các bài kiểm thử giả lập. |

## Quy tắc chung

Hãy sửa trực tiếp repository QuanLyCongViecHocTap trong Android Studio. Đọc README, hướng dẫn repository và mã nguồn hiện tại. Đây là tính năng bổ sung cho ứng dụng có sẵn. Kiểm tra Git, dùng nhánh ghi dưới đây từ develop đã tích hợp bước trước. Nếu đang ở đúng nhánh thì tiếp tục. Không ghi đè, reset hay stash thay đổi của người khác. Nếu không chuyển nhánh an toàn được, dừng trước khi sửa và nêu lý do. Không tự push, merge hoặc triển khai lên môi trường thật.

Giữ Kotlin, XML, một MainActivity và đúng 5 mục Trang chủ. Đặt tài khoản và hộp thư ở thanh trên, nhóm ở Quản lý nhiệm vụ. Không đưa tên hay mã sinh viên của nhóm phát triển vào giao diện. Giữ chức năng cá nhân offline, tiến độ, tìm kiếm, nhắc hạn và hai luồng AI sẵn có. Bảo toàn dữ liệu, không dùng destructive migration. Không ghi bí mật hoặc token vào Git, APK hay log. Chỉ triển khai phạm vi bước này.

Chạy ./gradlew :app:assembleDebug và các kiểm thử liên quan tới phần đã sửa. Khi sửa server, chạy thêm bộ kiểm thử Python từ thư mục gốc theo README. Sửa lỗi do thay đổi gây ra. Cuối cùng báo nhánh, file chính đã sửa, lệnh và kết quả thực tế, thao tác cần thử trên thiết bị, cấu hình còn thiếu. Phân biệt kiểm thử giả lập với dịch vụ thật. Không báo đạt cho phần chưa chạy.

## Bộ prompt

Mỗi khối dưới đây đã kèm quy tắc chung để sao chép riêng. Chỉ chạy bước được yêu cầu.

### P01 · Tách dữ liệu khách và tài khoản

Nâng cấp từ Room v3 mà vẫn mở được dữ liệu cũ. Hai tài khoản có thể có cùng ID cục bộ mà không nhìn thấy dữ liệu của nhau.

```text
P01 · Tách dữ liệu khách và tài khoản
Nhánh feature/account-data-scope

Hãy sửa trực tiếp repository QuanLyCongViecHocTap trong Android Studio. Đọc README, hướng dẫn repository và mã nguồn hiện tại. Đây là tính năng bổ sung cho ứng dụng có sẵn. Kiểm tra Git, dùng nhánh ghi dưới đây từ develop đã tích hợp bước trước. Nếu đang ở đúng nhánh thì tiếp tục. Không ghi đè, reset hay stash thay đổi của người khác. Nếu không chuyển nhánh an toàn được, dừng trước khi sửa và nêu lý do. Không tự push, merge hoặc triển khai lên môi trường thật.

Giữ Kotlin, XML, một MainActivity và đúng 5 mục Trang chủ. Đặt tài khoản và hộp thư ở thanh trên, nhóm ở Quản lý nhiệm vụ. Không đưa tên hay mã sinh viên của nhóm phát triển vào giao diện. Giữ chức năng cá nhân offline, tiến độ, tìm kiếm, nhắc hạn và hai luồng AI sẵn có. Bảo toàn dữ liệu, không dùng destructive migration. Không ghi bí mật hoặc token vào Git, APK hay log. Chỉ triển khai phạm vi bước này.

1. Đọc StudyDatabase.kt, StudyApplication.kt, StudyRepository.kt, StudyViewModel.kt, bốn entity và các DAO, ReminderScheduler.kt, ReminderWorker.kt. Xác minh phiên bản thật tại thời điểm sửa. Bản tham chiếu dùng study_planner.db v3, ID Long tự tăng, repository và database dùng chung cho toàn app.
2. Tạo cơ chế chọn hồ sơ khách hoặc UID. Ưu tiên mỗi hồ sơ một file Room, giữ study_planner.db cũ cho khách. Tên file tài khoản dùng định danh an toàn từ UID. Bước này chỉ dùng hồ sơ khách trong giao diện, để P02 gắn tài khoản thật. Tách đường dẫn khởi tạo, vòng đời repository, Flow, ViewModel và worker theo hồ sơ. Không tạo tài khoản Firebase giả. Viết kiểm thử chuyển hồ sơ bằng đối tượng phiên thử nghiệm.
3. Giữ Long và các khóa ngoại cục bộ. Bổ sung UUID bền vững cho subjects, tasks, steps, plan_entries để giao tiếp giữa các máy. Tạo migration 3→4 nếu v3 vẫn là bản mới nhất, cấp UUID khác nhau cho từng hàng cũ, tạo chỉ mục duy nhất. Giữ migration 1→2→3, thứ tự bước, kế hoạch cũ có stepId null và trường nhắc. Chuẩn bị version cho môn và cụm nhiệm vụ gồm nhiệm vụ, bước, kế hoạch. UUID không được đổi khi sửa.
4. Sửa cơ chế WorkManager đang dựa vào taskId. Phân biệt hồ sơ trong tên việc, tag, input, ID thông báo và đường dẫn khi chạm. Hủy hoặc chuyển lịch cũ đúng hồ sơ, loại worker lỗi thời. Không cho worker hoặc callback AI của A chạy với dữ liệu B. Khi đổi hồ sơ, dừng luồng cũ, xóa màn hình trước khỏi back stack, đối chiếu lịch của hồ sơ mới. notifiedReminderKey chỉ có ý nghĩa trên máy.
5. Kiểm tra AndroidManifest.xml, backup_rules.xml và data_extraction_rules.xml. Không để bản sao hệ điều hành tự gán phiên, hàng chờ, định danh thiết bị hoặc cache riêng của một tài khoản sang tài khoản khác. Ghi rõ chính sách cho dữ liệu khách. Cập nhật DatabaseMigrationTest, RemindersTest và các fixture liên quan.

Tiêu chí nghiệm thu
Nâng cấp bản v3 có dữ liệu, đối chiếu số lượng và quan hệ. Khởi động lại để xác nhận UUID không đổi. Chuyển hồ sơ thử A → B với cùng taskId, bảo đảm không lẫn danh sách, nhắc việc hay màn hình chi tiết.

Chạy ./gradlew :app:assembleDebug và các kiểm thử liên quan tới phần đã sửa. Khi sửa server, chạy thêm bộ kiểm thử Python từ thư mục gốc theo README. Sửa lỗi do thay đổi gây ra. Cuối cùng báo nhánh, file chính đã sửa, lệnh và kết quả thực tế, thao tác cần thử trên thiết bị, cấu hình còn thiếu. Phân biệt kiểm thử giả lập với dịch vụ thật. Không báo đạt cho phần chưa chạy.
```

### P02 · Đăng ký, đăng nhập và đăng xuất

Người dùng chọn tiếp tục trên máy hoặc đăng nhập bằng email. FastAPI xác định tài khoản từ ID token hợp lệ.

```text
P02 · Đăng ký, đăng nhập và đăng xuất
Nhánh feature/firebase-auth

Hãy sửa trực tiếp repository QuanLyCongViecHocTap trong Android Studio. Đọc README, hướng dẫn repository và mã nguồn hiện tại. Đây là tính năng bổ sung cho ứng dụng có sẵn. Kiểm tra Git, dùng nhánh ghi dưới đây từ develop đã tích hợp bước trước. Nếu đang ở đúng nhánh thì tiếp tục. Không ghi đè, reset hay stash thay đổi của người khác. Nếu không chuyển nhánh an toàn được, dừng trước khi sửa và nêu lý do. Không tự push, merge hoặc triển khai lên môi trường thật.

Giữ Kotlin, XML, một MainActivity và đúng 5 mục Trang chủ. Đặt tài khoản và hộp thư ở thanh trên, nhóm ở Quản lý nhiệm vụ. Không đưa tên hay mã sinh viên của nhóm phát triển vào giao diện. Giữ chức năng cá nhân offline, tiến độ, tìm kiếm, nhắc hạn và hai luồng AI sẵn có. Bảo toàn dữ liệu, không dùng destructive migration. Không ghi bí mật hoặc token vào Git, APK hay log. Chỉ triển khai phạm vi bước này.

1. Đọc app/build.gradle.kts, gradle/libs.versions.toml, MainActivity, HomeFragment, AppSection và cơ chế hồ sơ ở P01. Tích hợp Google Services plugin, Firebase Android BoM và firebase-auth tương thích cấu hình hiện có. Dùng applicationId thực, hiện là com.example.quanlycongviechoctap. Viết hướng dẫn đặt app/google-services.json và bật Email/Password. Không tự tạo khóa, file cấu hình thật hoặc bắt buộc đăng nhập khi vừa mở bản cũ.
2. Thêm lối vào Tài khoản ở thanh trên của Trang chủ. Dùng Fragment hoặc hộp thoại để đăng ký email, mật khẩu, xác nhận mật khẩu, đăng nhập, gửi thư đặt lại mật khẩu, xem phiên và đăng xuất. Có trạng thái tải, chặn gửi lặp và lỗi tiếng Việt. Cho phép dùng chế độ khách. Dùng FirebaseAuth để duy trì phiên, không lưu mật khẩu trong Room.
3. Nối UID với hồ sơ P01. Chờ xác định phiên trước khi hiển thị dữ liệu để tránh nháy hồ sơ cũ, xóa form nhạy cảm khi thoát. Đăng nhập lần đầu chưa được tự tải dữ liệu khách lên máy chủ. Cho biết dữ liệu trên máy đang tách biệt. Đăng xuất phải loại thông báo và lịch của phiên cũ, không xóa thay đổi đang chờ.
4. Mở rộng server/main.py bằng router và dependency xác thực Firebase Admin SDK. Thêm GET /v1/me. Gửi Authorization Bearer Firebase ID token, xác minh bằng SDK và chỉ lấy UID từ token đã xác thực. Trả 401 khi thiếu/sai/hết hạn, 403 khi thiếu quyền. Client lấy token qua SDK, làm mới tối đa một lần nếu 401. Dùng cấu hình và HTTP client dùng chung phù hợp với aiBaseUrl/BuildConfig.AI_BASE_URL hiện có.
5. Giữ /health, /ai/task-breakdown và /ai/study-plan. Không làm hỏng AiStudyClient, server/test_main.py hay integration_check.py. Khi đưa backend lên mạng, bảo vệ hai route AI bằng xác thực và cập nhật client/test. Chỉ cho phép chế độ khách gọi AI không xác thực trong cấu hình demo loopback rõ ràng. Tách HTTP nội bộ debug khỏi HTTPS release, rà soát usesCleartextTraffic.
6. Viết hướng dẫn Firebase Auth Emulator cho kiểm thử. Cấu hình Admin SDK phía server qua môi trường. Khi thiếu cấu hình, ghi thao tác thiết lập chính xác, không vô hiệu hóa xác thực. Không đưa service account vào app/google-services.json.

Tiêu chí nghiệm thu
Đăng ký A, thử mật khẩu sai, đăng nhập đúng, mở lại app, yêu cầu đặt lại mật khẩu, đăng xuất và đăng nhập B. /v1/me trả đúng UID khi hợp lệ và 401 khi thiếu token. Dữ liệu khách vẫn còn.

Chạy ./gradlew :app:assembleDebug và các kiểm thử liên quan tới phần đã sửa. Khi sửa server, chạy thêm bộ kiểm thử Python từ thư mục gốc theo README. Sửa lỗi do thay đổi gây ra. Cuối cùng báo nhánh, file chính đã sửa, lệnh và kết quả thực tế, thao tác cần thử trên thiết bị, cấu hình còn thiếu. Phân biệt kiểm thử giả lập với dịch vụ thật. Không báo đạt cho phần chưa chạy.
```

### P03 · API đồng bộ cá nhân trên Firestore

FastAPI lưu đúng dữ liệu từng tài khoản, nhận lại yêu cầu bị gửi lặp và phát hiện xung đột giữa hai thiết bị.

```text
P03 · API đồng bộ cá nhân trên Firestore
Nhánh feature/sync-api

Hãy sửa trực tiếp repository QuanLyCongViecHocTap trong Android Studio. Đọc README, hướng dẫn repository và mã nguồn hiện tại. Đây là tính năng bổ sung cho ứng dụng có sẵn. Kiểm tra Git, dùng nhánh ghi dưới đây từ develop đã tích hợp bước trước. Nếu đang ở đúng nhánh thì tiếp tục. Không ghi đè, reset hay stash thay đổi của người khác. Nếu không chuyển nhánh an toàn được, dừng trước khi sửa và nêu lý do. Không tự push, merge hoặc triển khai lên môi trường thật.

Giữ Kotlin, XML, một MainActivity và đúng 5 mục Trang chủ. Đặt tài khoản và hộp thư ở thanh trên, nhóm ở Quản lý nhiệm vụ. Không đưa tên hay mã sinh viên của nhóm phát triển vào giao diện. Giữ chức năng cá nhân offline, tiến độ, tìm kiếm, nhắc hạn và hai luồng AI sẵn có. Bảo toàn dữ liệu, không dùng destructive migration. Không ghi bí mật hoặc token vào Git, APK hay log. Chỉ triển khai phạm vi bước này.

1. Mở rộng server/ hiện có. Dùng Firestore qua Firebase Admin SDK trên FastAPI. Tất cả route /v1 đồng bộ dùng dependency P02. Không cấp quyền đọc ghi Firestore trực tiếp cho Android. Thêm cấu hình rules chặn client trực tiếp trong phạm vi ứng dụng, hướng dẫn IAM tối thiểu. Không deploy tự động. Kiểm tra quyền từng đối tượng ngay tại backend.
2. Mô hình tối giản cho bài tập lớn gồm môn và cụm nhiệm vụ. Cụm có một phiên bản chung cho nhiệm vụ, bước, kế hoạch. Dùng UUID tham chiếu, giữ khóa Long cục bộ trong phạm vi một máy. Lưu subjectName, colorHex, tiêu đề, mô tả, hạn tùy chọn, ưu tiên, trạng thái thủ công, reminderMinutes, thứ tự bước, trạng thái từng bước, kế hoạch và ghi chú. Giữ stepId null cho dữ liệu lịch sử. Không tải notifiedReminderKey hoặc trạng thái quyền thông báo. Có giới hạn kích thước phù hợp với Firestore và báo lỗi nếu vượt, không cắt dữ liệu.
3. Tạo POST /v1/sync/push và GET /v1/sync/pull. Mỗi thay đổi có operationId, loại, UUID, baseVersion và nội dung. Kiểm tra quyền từ UID, quan hệ môn–nhiệm vụ–bước–kế hoạch và các quy tắc StudyRepository. Dùng giao dịch Firestore kiểm tra version, cập nhật và ghi xác nhận thao tác cùng lúc. Gửi lại cùng operationId và cùng dữ liệu phải trả kết quả đã áp dụng. Chặn tái dùng ID với nội dung khác.
4. Dùng phiên bản tăng ở server và bản ghi xóa (tombstone). Xung đột trả 409 cùng bản hiện hành được phép xem. Không dùng đồng hồ điện thoại để quyết định ghi đè. Khi xóa môn, chặn đọc/ghi các nhiệm vụ con đã mất cha, đồng bộ việc xóa xuống máy khác và bảo vệ trước các sửa đổi cũ. Giữ dấu xóa đủ để không làm sống lại bản ghi bằng yêu cầu offline.
5. Với quy mô lớp học, có thể trả toàn bộ trạng thái cá nhân kèm tombstone cho lần kéo đầu và những lần làm mới thủ công. Nếu phân trang, cần dấu kết thúc và mốc nhất quán. Hỗ trợ tải lại sau gián đoạn. Không suy ra xóa từ một trang thiếu hoặc phản hồi lỗi. Viết hợp đồng request, response và mã lỗi kèm ví dụ trong docs/sync-api.md.
6. Kiểm tra bằng Firestore Emulator với hai UID. Giữ Admin SDK và dự án kiểm thử tách khỏi sản xuất, không yêu cầu OpenAI để kiểm thử đồng bộ.

Tiêu chí nghiệm thu
Gửi lại một thao tác hai lần chỉ có một bản ghi. A và B không truy cập được dữ liệu riêng của nhau. Hai máy sửa cùng version, máy thứ hai nhận xung đột. Một thay đổi cũ không thể khôi phục nhiệm vụ đã xóa.

Chạy ./gradlew :app:assembleDebug và các kiểm thử liên quan tới phần đã sửa. Khi sửa server, chạy thêm bộ kiểm thử Python từ thư mục gốc theo README. Sửa lỗi do thay đổi gây ra. Cuối cùng báo nhánh, file chính đã sửa, lệnh và kết quả thực tế, thao tác cần thử trên thiết bị, cấu hình còn thiếu. Phân biệt kiểm thử giả lập với dịch vụ thật. Không báo đạt cho phần chưa chạy.
```

### P04 · Đồng bộ Android và nhập dữ liệu cũ

Sửa ngoại tuyến rồi đồng bộ khi có mạng. Dữ liệu khách chỉ được nhập một lần vào tài khoản đã xác nhận.

```text
P04 · Đồng bộ Android và nhập dữ liệu cũ
Nhánh feature/offline-sync

Hãy sửa trực tiếp repository QuanLyCongViecHocTap trong Android Studio. Đọc README, hướng dẫn repository và mã nguồn hiện tại. Đây là tính năng bổ sung cho ứng dụng có sẵn. Kiểm tra Git, dùng nhánh ghi dưới đây từ develop đã tích hợp bước trước. Nếu đang ở đúng nhánh thì tiếp tục. Không ghi đè, reset hay stash thay đổi của người khác. Nếu không chuyển nhánh an toàn được, dừng trước khi sửa và nêu lý do. Không tự push, merge hoặc triển khai lên môi trường thật.

Giữ Kotlin, XML, một MainActivity và đúng 5 mục Trang chủ. Đặt tài khoản và hộp thư ở thanh trên, nhóm ở Quản lý nhiệm vụ. Không đưa tên hay mã sinh viên của nhóm phát triển vào giao diện. Giữ chức năng cá nhân offline, tiến độ, tìm kiếm, nhắc hạn và hai luồng AI sẵn có. Bảo toàn dữ liệu, không dùng destructive migration. Không ghi bí mật hoặc token vào Git, APK hay log. Chỉ triển khai phạm vi bước này.

1. Đọc docs/sync-api.md và hợp đồng thực của FastAPI. Nối Room với /v1/sync/push và /v1/sync/pull. UI luôn đọc từ Room. Với tài khoản, thêm bảng hàng chờ bền vững (outbox) theo hồ sơ và migration tương ứng. Ghi thao tác trong cùng giao dịch Room với thay đổi cục bộ. Bắt đủ các hàm trong StudyRepository, kể cả lưu bước do AI gợi ý, đổi thứ tự, đánh dấu, lưu/thay kế hoạch và xóa dây chuyền. Khi xóa, giữ UUID trước khi mất hàng con. Không xếp hàng thao tác tải từ máy chủ hoặc thay đổi riêng của thiết bị.
2. Lập lịch một SyncWorker duy nhất theo UID, yêu cầu có mạng. Kích hoạt khi đăng nhập, mở lại app, sau chỉnh sửa và Đồng bộ ngay. Gắn trạng thái chờ, đang đồng bộ, lỗi, xung đột, số thay đổi còn lại và lần đồng bộ thành công gần nhất vào màn hình Tài khoản. Không gọi mạng khi đang giữ giao dịch Room. Kiểm tra phiên trước khi gửi và trước khi ghi trả về.
3. Gửi môn trước nhiệm vụ. Trên máy vừa đăng nhập chưa từng đồng bộ, ưu tiên tải dữ liệu từ tài khoản, tuyệt đối không dùng danh sách trống trên máy để thay thế dữ liệu máy chủ. Bảo toàn thứ tự thay đổi trên cùng đối tượng và baseVersion đã được xác nhận. Gửi lại sau timeout bằng cùng operationId. Chỉ xóa đúng thao tác đã xác nhận. Nếu có thay đổi mới trong khi chờ, không để phản hồi cũ ghi đè. Retry có backoff cho lỗi tạm thời. Xử lý 401, 403, 409 riêng. Khi xung đột, giữ cả hai bản đến khi người dùng chọn dùng bản máy chủ hoặc giữ bản của mình. Nếu máy chủ đã xóa, chỉ cho lưu thành bản sao với UUID mới sau xác nhận.
4. Áp dụng dữ liệu tải về theo UUID, ánh xạ vào Long cục bộ đúng quan hệ, xử lý dấu xóa và tính lại tiến độ. Khi mở app hoặc đồng bộ lại, không nhân bản bản ghi. Giữ quy tắc đổi hạn làm mất hiệu lực kế hoạch cũ, kiểm tra đề xuất AI đã lỗi thời và cập nhật lịch nhắc sau đồng bộ.
5. Với dữ liệu khách từ v3, hiển thị tài khoản đích, số môn, nhiệm vụ, bước, kế hoạch và lựa chọn “Nhập vào tài khoản” hoặc “Để sau”. Hợp nhất bằng UUID, không gộp theo tên hoặc Long. Dùng mã lượt nhập bền vững để tiếp tục khi app dừng giữa chừng. Chỉ đánh dấu đã chuyển sau khi xác minh đầy đủ và nhận xác nhận server. Cách ly dữ liệu đã nhập khỏi hồ sơ khách dùng chung. Không đưa lại dữ liệu này sang B sau khi A đã nhận. Nếu người dùng chọn để sau, giữ toàn bộ dữ liệu khách trên máy.

Tiêu chí nghiệm thu
D1 nhập dữ liệu cũ vào A, D2 đăng nhập A và làm mới. D1 ngoại tuyến sửa một bước, đóng mở app rồi nối lại mạng. D2 nhận đúng một thay đổi. Đổi sang B không thấy dữ liệu hoặc hàng chờ của A.

Chạy ./gradlew :app:assembleDebug và các kiểm thử liên quan tới phần đã sửa. Khi sửa server, chạy thêm bộ kiểm thử Python từ thư mục gốc theo README. Sửa lỗi do thay đổi gây ra. Cuối cùng báo nhánh, file chính đã sửa, lệnh và kết quả thực tế, thao tác cần thử trên thiết bị, cấu hình còn thiếu. Phân biệt kiểm thử giả lập với dịch vụ thật. Không báo đạt cho phần chưa chạy.
```

### P05 · Khôi phục khi đổi điện thoại

Đăng nhập cùng tài khoản trên thiết bị mới để lấy lại dữ liệu đã đồng bộ, kể cả khi quá trình tải bị ngắt.

```text
P05 · Khôi phục khi đổi điện thoại
Nhánh feature/account-restore

Hãy sửa trực tiếp repository QuanLyCongViecHocTap trong Android Studio. Đọc README, hướng dẫn repository và mã nguồn hiện tại. Đây là tính năng bổ sung cho ứng dụng có sẵn. Kiểm tra Git, dùng nhánh ghi dưới đây từ develop đã tích hợp bước trước. Nếu đang ở đúng nhánh thì tiếp tục. Không ghi đè, reset hay stash thay đổi của người khác. Nếu không chuyển nhánh an toàn được, dừng trước khi sửa và nêu lý do. Không tự push, merge hoặc triển khai lên môi trường thật.

Giữ Kotlin, XML, một MainActivity và đúng 5 mục Trang chủ. Đặt tài khoản và hộp thư ở thanh trên, nhóm ở Quản lý nhiệm vụ. Không đưa tên hay mã sinh viên của nhóm phát triển vào giao diện. Giữ chức năng cá nhân offline, tiến độ, tìm kiếm, nhắc hạn và hai luồng AI sẵn có. Bảo toàn dữ liệu, không dùng destructive migration. Không ghi bí mật hoặc token vào Git, APK hay log. Chỉ triển khai phạm vi bước này.

1. Dùng lại bộ đồng bộ ở P04. Khi một UID lần đầu đăng nhập trên máy chưa có dữ liệu, tự tải trạng thái hiện hành từ server. Phân biệt cơ sở dữ liệu chưa khởi tạo, tài khoản mới chưa có dữ liệu và lỗi mạng. Tuyệt đối không coi Room trống trên máy mới là yêu cầu xóa dữ liệu đám mây. Nếu có dữ liệu khách, giữ quy trình xác nhận nhập, tách khỏi khôi phục.
2. Trong Tài khoản, thêm “Khôi phục từ tài khoản” để tải lại khi cần. Cho xem lần đồng bộ gần nhất, số thay đổi chưa gửi, tiến độ và nút thử lại. Khi có dữ liệu chưa đồng bộ hoặc xung đột, bảo toàn phần chờ, xử lý theo P04 và không ghi đè toàn bộ cơ sở dữ liệu.
3. Tải vào vùng tạm hoặc xác minh bộ dữ liệu hoàn chỉnh trước khi áp dụng. Dùng giao dịch Room theo hồ sơ. Khôi phục liên kết UUID sang ID cục bộ theo đúng thứ tự môn, nhiệm vụ, bước, kế hoạch. Kiểm tra số lượng, quan hệ, thứ tự, trạng thái, kế hoạch lịch sử có stepId null, thời gian hạn dạng epoch và ngày học. Chặn mất dữ liệu khi đứt mạng, đổi tài khoản giữa chừng hoặc bấm khôi phục hai lần.
4. Sau thành công, tải lại số liệu, lịch nhắc và giao diện. Giữ tùy chọn reminderMinutes, không sao chép notifiedReminderKey, định danh FCM, quyền thông báo hoặc lịch WorkManager của máy cũ. Dùng chính sách nhắc hiện có của máy mới và tránh lên lịch trùng.
5. Hướng dẫn người dùng trên máy cũ bấm Đồng bộ ngay, chờ hàng đợi về 0 và hết xung đột trước khi đổi máy. Nêu rõ dữ liệu chỉ có trên máy cũ chưa thể tự khôi phục từ server. Không cung cấp nút xóa trắng để thử nghiệm.

Tiêu chí nghiệm thu
A đồng bộ dữ liệu trên D1. A đăng nhập trên D2 sạch, ngắt mạng giữa chừng rồi thử lại hai lần. Đối chiếu số lượng, tiến độ, lịch đã lưu, hạn và nhắc. D1 vẫn còn dữ liệu và D2 không sinh bản sao.

Chạy ./gradlew :app:assembleDebug và các kiểm thử liên quan tới phần đã sửa. Khi sửa server, chạy thêm bộ kiểm thử Python từ thư mục gốc theo README. Sửa lỗi do thay đổi gây ra. Cuối cùng báo nhánh, file chính đã sửa, lệnh và kết quả thực tế, thao tác cần thử trên thiết bị, cấu hình còn thiếu. Phân biệt kiểm thử giả lập với dịch vụ thật. Không báo đạt cho phần chưa chạy.
```

### P06 · Nhóm, chia sẻ và phân quyền trên máy chủ

Chủ nhóm chia sẻ một nhiệm vụ có sẵn. Thành viên chỉ thấy phần được chia sẻ và chỉ cập nhật tiến độ được giao.

```text
P06 · Nhóm, chia sẻ và phân quyền trên máy chủ
Nhánh feature/team-api

Hãy sửa trực tiếp repository QuanLyCongViecHocTap trong Android Studio. Đọc README, hướng dẫn repository và mã nguồn hiện tại. Đây là tính năng bổ sung cho ứng dụng có sẵn. Kiểm tra Git, dùng nhánh ghi dưới đây từ develop đã tích hợp bước trước. Nếu đang ở đúng nhánh thì tiếp tục. Không ghi đè, reset hay stash thay đổi của người khác. Nếu không chuyển nhánh an toàn được, dừng trước khi sửa và nêu lý do. Không tự push, merge hoặc triển khai lên môi trường thật.

Giữ Kotlin, XML, một MainActivity và đúng 5 mục Trang chủ. Đặt tài khoản và hộp thư ở thanh trên, nhóm ở Quản lý nhiệm vụ. Không đưa tên hay mã sinh viên của nhóm phát triển vào giao diện. Giữ chức năng cá nhân offline, tiến độ, tìm kiếm, nhắc hạn và hai luồng AI sẵn có. Bảo toàn dữ liệu, không dùng destructive migration. Không ghi bí mật hoặc token vào Git, APK hay log. Chỉ triển khai phạm vi bước này.

1. Thêm router /v1/groups vào FastAPI và tài liệu docs/team-api.md. Dùng Firebase UID đã xác minh, Firestore Admin và kiểm tra quyền với mọi thao tác. Thêm nhóm, thành viên, lời mời và liên kết tới nhiệm vụ gốc qua UUID. Dùng vai trò OWNER, MEMBER và trường assigneeUid cho nhiệm vụ. Chỉ chủ nhóm được tạo và thu hồi lời mời, gỡ thành viên, chia sẻ hoặc thu hồi nhiệm vụ của chính họ và phân công. Cho phép thành viên tự rời nhóm. Nếu chủ nhóm muốn rời, yêu cầu giải tán nhóm sau xác nhận và giữ lại nhiệm vụ cá nhân.
2. Hỗ trợ mời bằng mã dùng một lần, tạo ngẫu nhiên đủ mạnh, lưu dạng băm, có thời hạn, giới hạn số lần thử và tiêu thụ bằng giao dịch. Người nhận đã đăng nhập xem tên nhóm, xác nhận tham gia bằng mã. Xử lý mã sai, hết hạn, thu hồi, dùng lại hoặc đã là thành viên. Không cung cấp danh sách mọi tài khoản. Sử dụng tên hiển thị của người dùng thật hoặc bí danh trong nhóm, không gắn cứng danh sách sinh viên phát triển.
3. Bản đầu cho phép mỗi nhiệm vụ thuộc tối đa một nhóm tại một thời điểm. Giữ một bản gốc có version. Liên kết chia sẻ không sao chép cả môn học. Chỉ trả tiêu đề, mô tả được xác nhận chia sẻ, hạn, ưu tiên, bước, tiến độ và người được giao. Không lộ môn khác, lịch AI riêng, tùy chọn nhắc, token hay email không cần thiết. Dữ liệu chia sẻ cho người nhận dùng API nhóm riêng, không trộn vào dữ liệu riêng của họ.
4. Thành viên nhóm xem nhiệm vụ đã chia sẻ. Chủ nhóm và người được giao được cập nhật dấu hoàn thành từng bước hoặc trạng thái thủ công nếu chưa có bước. Chỉ chủ sở hữu sửa nội dung, thứ tự, hạn và xóa. Kiểm tra quyền cấp trường, membership đang hoạt động, nhiệm vụ còn tồn tại, người nhận thuộc nhóm và version trong giao dịch. Thay đổi tiến độ phải phản ánh trong /v1/sync/pull của chủ sở hữu. Dùng chung quy tắc với P03, không cho ghi vòng qua API cá nhân.
5. Khi rời/bị gỡ khỏi nhóm, thu hồi chia sẻ, xóa nhiệm vụ hoặc xóa môn, tất cả đường đọc/ghi và phân công liên quan phải mất hiệu lực. Khi thành viên rời, bỏ phân công cho họ. Thêm các sự kiện có eventId bền vững cho gia nhập, giao việc, đổi hạn và hoàn thành để P08 có thể gửi thông báo. Không phát sinh sự kiện trùng khi retry.

Tiêu chí nghiệm thu
Dùng ba UID thử nghiệm. A chủ nhóm, B thành viên, C ngoài nhóm. B chưa được giao chỉ xem, được giao thì tích bước, không xóa được. C không đọc được dù biết UUID. Sau thu hồi, B không truy cập được nữa. Thử cả đường API cá nhân và API nhóm.

Chạy ./gradlew :app:assembleDebug và các kiểm thử liên quan tới phần đã sửa. Khi sửa server, chạy thêm bộ kiểm thử Python từ thư mục gốc theo README. Sửa lỗi do thay đổi gây ra. Cuối cùng báo nhánh, file chính đã sửa, lệnh và kết quả thực tế, thao tác cần thử trên thiết bị, cấu hình còn thiếu. Phân biệt kiểm thử giả lập với dịch vụ thật. Không báo đạt cho phần chưa chạy.
```

### P07 · Giao diện chia sẻ và làm việc nhóm

Tạo nhóm, tham gia bằng mã, giao nhiệm vụ và xem tiến độ chung ngay trong ứng dụng.

```text
P07 · Giao diện chia sẻ và làm việc nhóm
Nhánh feature/team-workspace

Hãy sửa trực tiếp repository QuanLyCongViecHocTap trong Android Studio. Đọc README, hướng dẫn repository và mã nguồn hiện tại. Đây là tính năng bổ sung cho ứng dụng có sẵn. Kiểm tra Git, dùng nhánh ghi dưới đây từ develop đã tích hợp bước trước. Nếu đang ở đúng nhánh thì tiếp tục. Không ghi đè, reset hay stash thay đổi của người khác. Nếu không chuyển nhánh an toàn được, dừng trước khi sửa và nêu lý do. Không tự push, merge hoặc triển khai lên môi trường thật.

Giữ Kotlin, XML, một MainActivity và đúng 5 mục Trang chủ. Đặt tài khoản và hộp thư ở thanh trên, nhóm ở Quản lý nhiệm vụ. Không đưa tên hay mã sinh viên của nhóm phát triển vào giao diện. Giữ chức năng cá nhân offline, tiến độ, tìm kiếm, nhắc hạn và hai luồng AI sẵn có. Bảo toàn dữ liệu, không dùng destructive migration. Không ghi bí mật hoặc token vào Git, APK hay log. Chỉ triển khai phạm vi bước này.

1. Đọc docs/team-api.md và kiểm tra hợp đồng thực của server. Mở “Nhóm học tập” từ Quản lý nhiệm vụ, ví dụ bằng hai thẻ Cá nhân và Nhóm. Dùng Fragment, ViewModel và lớp gọi API có xác thực theo project. Khi chưa đăng nhập, hướng dẫn đăng nhập để dùng nhóm. Giữ đúng 5 mục Trang chủ.
2. Làm các luồng tạo nhóm, danh sách nhóm của tôi, tạo/copy mã mời, nhập mã, xác nhận tham gia, xem thành viên, rời nhóm, gỡ thành viên, giải tán nhóm và thu hồi mã. Cho người dùng thấy thời hạn mã. Hiển thị quyền theo dữ liệu tài khoản thật, không gắn tên nhóm phát triển.
3. Trong chi tiết nhiệm vụ cá nhân đã đồng bộ, cho chủ nhóm chọn “Chia sẻ với nhóm”, xem trước nội dung sẽ chia sẻ, chọn nhóm và người thực hiện hoặc để chưa giao. Nếu còn thay đổi chưa gửi thì đồng bộ trước, không tạo nhiệm vụ nhóm thứ hai. Hỗ trợ đổi người được giao và ngừng chia sẻ. Hỏi xác nhận trước khi thu hồi hoặc xóa một nhiệm vụ đang được chia sẻ.
4. Hiển thị danh sách nhiệm vụ nhóm, lọc “Giao cho tôi”, chi tiết, hạn, các bước và tiến độ. Chủ nhóm và người được giao được đánh dấu hoàn thành theo API P06. Chỉ cập nhật giao diện thành công sau xác nhận từ server. Làm mới khi mở, quay lại, kéo để tải hoặc sau sửa. Chủ sở hữu thấy tiến độ mới cả ở mục cá nhân sau đồng bộ. Không đếm trùng trong tổng quan.
5. Để bản đầu dễ kiểm soát quyền, phần cộng tác yêu cầu có mạng. Không lưu nội dung riêng của người khác trong bảng cá nhân. Khi mất quyền, đổi UID hoặc rời nhóm, gỡ dữ liệu nhóm đang hiển thị, loại kết quả trả muộn và xử lý điều hướng an toàn. Khi 409, cho tải lại phiên bản mới. Khi mất mạng, giải thích ngắn gọn và cho thử lại. Giữ phần cá nhân dùng được ngoại tuyến.

Tiêu chí nghiệm thu
A tạo nhóm và gửi mã cho B. B gia nhập, A chia sẻ và giao nhiệm vụ có 2 bước. B tích 1 bước, A làm mới thấy 50%. A thu hồi, B không thể mở lại. Kiểm tra tổng quan của A không đếm nhiệm vụ hai lần.

Chạy ./gradlew :app:assembleDebug và các kiểm thử liên quan tới phần đã sửa. Khi sửa server, chạy thêm bộ kiểm thử Python từ thư mục gốc theo README. Sửa lỗi do thay đổi gây ra. Cuối cùng báo nhánh, file chính đã sửa, lệnh và kết quả thực tế, thao tác cần thử trên thiết bị, cấu hình còn thiếu. Phân biệt kiểm thử giả lập với dịch vụ thật. Không báo đạt cho phần chưa chạy.
```

### P08 · Thông báo máy chủ bằng FCM

Người được giao nhận thông báo từ FastAPI. Chạm vào thông báo mở đúng nhiệm vụ sau khi kiểm tra quyền.

```text
P08 · Thông báo máy chủ bằng FCM
Nhánh feature/server-notifications

Hãy sửa trực tiếp repository QuanLyCongViecHocTap trong Android Studio. Đọc README, hướng dẫn repository và mã nguồn hiện tại. Đây là tính năng bổ sung cho ứng dụng có sẵn. Kiểm tra Git, dùng nhánh ghi dưới đây từ develop đã tích hợp bước trước. Nếu đang ở đúng nhánh thì tiếp tục. Không ghi đè, reset hay stash thay đổi của người khác. Nếu không chuyển nhánh an toàn được, dừng trước khi sửa và nêu lý do. Không tự push, merge hoặc triển khai lên môi trường thật.

Giữ Kotlin, XML, một MainActivity và đúng 5 mục Trang chủ. Đặt tài khoản và hộp thư ở thanh trên, nhóm ở Quản lý nhiệm vụ. Không đưa tên hay mã sinh viên của nhóm phát triển vào giao diện. Giữ chức năng cá nhân offline, tiến độ, tìm kiếm, nhắc hạn và hai luồng AI sẵn có. Bảo toàn dữ liệu, không dùng destructive migration. Không ghi bí mật hoặc token vào Git, APK hay log. Chỉ triển khai phạm vi bước này.

1. Bổ sung Firebase Cloud Messaging cho Android và Firebase Admin SDK Python cho backend. Đối chiếu tài liệu và phiên bản SDK thực tế để chọn cặp đăng ký/gửi tương thích. Ưu tiên FID đã đăng ký FCM và callback onRegistered khi cả hai SDK hỗ trợ. Nếu phải dùng registration token và onNewToken theo SDK hiện hành của project, dùng đúng trường token ở server. Không trộn hai loại ID. Tuyệt đối không dùng định danh cài đặt làm thông tin xác thực người dùng.
2. Tạo API đăng ký/cập nhật và hủy đăng ký thiết bị theo phiên xác thực. Hỗ trợ nhiều thiết bị trên một UID. Khi đăng nhập, thay đổi định danh, đăng xuất hoặc đổi tài khoản, cập nhật liên kết máy–tài khoản và hủy liên kết cũ. Xử lý đăng xuất khi offline bằng cách chặn hiển thị cho phiên cũ và đối chiếu liên kết khi có mạng. Loại định danh mà FCM xác nhận không còn hợp lệ. Không log ID/token nhạy cảm.
3. Dùng các sự kiện ở P06. Khi B nhận việc hoặc hạn thay đổi, gửi cho người nhận. Khi B hoàn thành nhiệm vụ, báo cho chủ nhóm. Sau giao dịch thành công, một tiến trình phía server xử lý hàng chờ sự kiện bền vững. Ghi trạng thái gửi theo eventId và thiết bị, giới hạn retry với lỗi tạm thời, không gửi lại tùy tiện sau restart. Kiểm tra lại thành viên và người nhận trước gửi. Không gửi cho chính người vừa thao tác, không có endpoint cho client gửi đến UID bất kỳ.
4. Thêm hộp thư theo UID trên server và biểu tượng chuông ở thanh trên. Nội dung tối thiểu, có đã đọc/chưa đọc. Dùng payload FCM tối thiểu, không chứa tên nhiệm vụ hoặc dữ liệu học tập. Xử lý ở app để không tự hiện thông tin cho sai tài khoản. Kiểm tra phiên, chống trùng theo eventId, dùng kênh “Hoạt động nhóm”. Mở đúng màn hình ở cả khởi động lạnh và khi app đang chạy, phân biệt với open_reminders cũ trong MainActivity. Luôn xác minh lại quyền trước khi hiển thị chi tiết. Nếu bị thu hồi, thông báo nội dung không còn khả dụng. Không dùng FCM làm nguồn lưu dữ liệu.
5. Tận dụng luồng xin POST_NOTIFICATIONS đã có. Khi bị từ chối hoặc không nhận được push, người dùng vẫn xem được hộp thư sau khi tải lại. WorkManager giữ nhắc trước hạn cá nhân 1 giờ/24 giờ. FCM gửi sự kiện nhóm để tránh nhắc hạn hai lần.
6. Ghi hướng dẫn chạy tiến trình gửi, cấu hình Admin SDK/FCM và cách thử hai thiết bị. Unit test có thể dùng bộ gửi giả. Kiểm tra gửi thật bằng sự kiện từ FastAPI nếu đủ cấu hình. Phân biệt server đã ghi sự kiện, FCM đã nhận yêu cầu và điện thoại đã hiển thị.

Tiêu chí nghiệm thu
A giao việc cho B bằng app, B nhận đúng một thông báo trên từng máy cho phép và chạm mở đúng nhiệm vụ. Thử app ở nền, từ chối quyền, đăng xuất B rồi đăng nhập A và mở thông báo cũ sau thu hồi. Hộp thư vẫn hoạt động khi không cấp quyền.

Chạy ./gradlew :app:assembleDebug và các kiểm thử liên quan tới phần đã sửa. Khi sửa server, chạy thêm bộ kiểm thử Python từ thư mục gốc theo README. Sửa lỗi do thay đổi gây ra. Cuối cùng báo nhánh, file chính đã sửa, lệnh và kết quả thực tế, thao tác cần thử trên thiết bị, cấu hình còn thiếu. Phân biệt kiểm thử giả lập với dịch vụ thật. Không báo đạt cho phần chưa chạy.
```

### P09 · Nghiệm thu trên hai thiết bị

Kiểm tra toàn bộ sản phẩm sau tích hợp và ghi bằng chứng thực tế để demo, làm báo cáo.

```text
P09 · Nghiệm thu trên hai thiết bị
Nhánh test/cloud-integration

Hãy sửa trực tiếp repository QuanLyCongViecHocTap trong Android Studio. Đọc README, hướng dẫn repository và mã nguồn hiện tại. Đây là tính năng bổ sung cho ứng dụng có sẵn. Kiểm tra Git, dùng nhánh ghi dưới đây từ develop đã tích hợp bước trước. Nếu đang ở đúng nhánh thì tiếp tục. Không ghi đè, reset hay stash thay đổi của người khác. Nếu không chuyển nhánh an toàn được, dừng trước khi sửa và nêu lý do. Không tự push, merge hoặc triển khai lên môi trường thật.

Giữ Kotlin, XML, một MainActivity và đúng 5 mục Trang chủ. Đặt tài khoản và hộp thư ở thanh trên, nhóm ở Quản lý nhiệm vụ. Không đưa tên hay mã sinh viên của nhóm phát triển vào giao diện. Giữ chức năng cá nhân offline, tiến độ, tìm kiếm, nhắc hạn và hai luồng AI sẵn có. Bảo toàn dữ liệu, không dùng destructive migration. Không ghi bí mật hoặc token vào Git, APK hay log. Chỉ triển khai phạm vi bước này.

1. Kiểm tra các phần P01–P08 trên develop đã ghép. Lập bảng yêu cầu → màn hình, file, endpoint → điều kiện → kỳ vọng → kết quả quan sát → bằng chứng. Sửa lỗi tìm được trong phạm vi tích hợp, không mở rộng chức năng. Dùng tài khoản và dữ liệu thử riêng, không xóa dữ liệu thật.
2. Kiểm tra cập nhật từ Room v3 và đường nâng cấp 1→2→3→mới nhất. Thử dữ liệu khách từ chối/đồng ý nhập, nhập lại sau gián đoạn, đổi tài khoản trên cùng máy và hai UID có cùng Long ID. Kiểm tra dữ liệu, lịch nhắc, worker, đề xuất AI cũ, hộp thư và màn hình đã mở trước đó không lọt sang tài khoản khác.
3. D1 và D2 cùng tài khoản A. Thử thêm môn, nhiệm vụ, bước, kế hoạch, đánh dấu tiến độ, đổi hạn, xóa dây chuyền, ghi offline rồi khởi động lại và kết nối lại. Sửa cùng nhiệm vụ từ hai máy, thử mất phản hồi sau khi server ghi thành công. Đối chiếu UUID, số lượng và version. Khôi phục trên thiết bị thử sạch hai lần. Trước khi dùng máy mới, xác nhận máy cũ không còn hàng chờ hoặc xung đột.
4. D1 dùng A và D2 dùng B. Tạo nhóm, thử mã mời sai/hết hạn/dùng lại, chia sẻ, giao việc, đổi hạn, cập nhật bước, hoàn thành, thu hồi và đổi người dùng. Thử thêm UID C không thuộc nhóm. Kiểm tra quyền tại FastAPI bằng test tự động với dữ liệu thử, kiểm tra đường mở từ thông báo và không hiển thị trùng giữa FCM và WorkManager.
5. Chạy từ gốc dự án các lệnh phù hợp gồm ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug, ./gradlew :app:connectedDebugAndroidTest khi có máy thử, server/.venv/bin/python -m unittest discover -s server -p 'test_*.py' -v khi dùng venv theo README và suite mới nếu có. Kiểm tra lại FinalFlowTest, RestartPersistenceTest, DatabaseMigrationTest, RemindersTest, hai route AI và tìm kiếm. Chỉ chạy thử AI tính phí khi có cấu hình và chủ động bật kiểm thử live theo README.
6. Cập nhật README.md và docs/doi-chieu-yeu-cau.md, ghi rõ cách mở project, chuẩn bị Firebase, server, worker, Android, máy thử và kịch bản demo. Thêm docs/kiem-thu-dong-bo.md ghi kết quả thật theo từng ca, thiết bị và giới hạn. Không đưa bí mật, file .env hay khóa dịch vụ vào gói nộp. Ghi riêng phần kiểm thử giả lập, phần chạy thật và phần chưa thử.

Tiêu chí nghiệm thu
Chỉ đánh dấu đã xác minh khi có bằng chứng. Nêu rõ thiết bị nhận FCM thật hay mới có xác nhận từ máy chủ. Nếu thiếu thiết bị hoặc cấu hình, cung cấp đúng bước còn thiếu và không ghi đạt thay cho người thử.

Chạy ./gradlew :app:assembleDebug và các kiểm thử liên quan tới phần đã sửa. Khi sửa server, chạy thêm bộ kiểm thử Python từ thư mục gốc theo README. Sửa lỗi do thay đổi gây ra. Cuối cùng báo nhánh, file chính đã sửa, lệnh và kết quả thực tế, thao tác cần thử trên thiết bị, cấu hình còn thiếu. Phân biệt kiểm thử giả lập với dịch vụ thật. Không báo đạt cho phần chưa chạy.
```

## Kịch bản nghiệm thu

| Lượt | Thiết bị và tài khoản | Thao tác và kết quả mong đợi |
| --- | --- | --- |
| 01 | D1 · A | Tạo môn Android, nhiệm vụ “Làm bài tập lớn”, 2 bước, hạn nộp và lịch nhắc. Đồng bộ đến khi hàng đợi trống. |
| 02 | D2 · A | Đăng nhập trên máy sạch. Đối chiếu dữ liệu vừa tạo, tải lại lần hai và xác nhận không trùng. |
| 03 | D1 + D2 · A | Tắt mạng D1, sửa tiêu đề và tích một bước. Mở mạng, đồng bộ, làm mới D2 và kiểm tra 50%. |
| 04 | D1 · A / D2 · B | Đăng xuất A trên D2. B đăng nhập, kiểm tra dữ liệu riêng của A không hiện. B tham gia nhóm bằng mã do A tạo. |
| 05 | D1 · A / D2 · B | A giao nhiệm vụ cho B. B chạm thông báo từ máy chủ, hoàn thành bước cuối. A thấy 100% và thông báo hoàn thành. |
| 06 | D1 · A / D2 · B | A ngừng chia sẻ. B thử mở mục cũ trong hộp thư. App từ chối và không hiển thị nội dung nhiệm vụ. |

## Tài liệu đối chiếu

- [Mã nguồn đã đối chiếu](https://github.com/nduchiep2k5/QuanLyCongViecHocTap/tree/6959ea8c2bfd7a6d4f862a871c3287c4ac48bf30)
- [Kết nối Firebase với Android](https://firebase.google.com/docs/android/setup)
- [Đăng nhập bằng email và mật khẩu](https://firebase.google.com/docs/auth/android/password-auth)
- [Xác minh ID token ở máy chủ](https://firebase.google.com/docs/auth/admin/verify-id-tokens)
- [Cấu hình Firebase Admin SDK](https://firebase.google.com/docs/admin/setup)
- [Firestore Security Rules và IAM](https://firebase.google.com/docs/firestore/security/get-started)
- [Giao dịch trong Firestore](https://firebase.google.com/docs/firestore/manage-data/transactions)
- [Firebase Emulator Suite](https://firebase.google.com/docs/emulator-suite)
- [Đăng ký FCM cho Android](https://firebase.google.com/docs/cloud-messaging/android/get-started)
- [Gửi FCM bằng Admin SDK](https://firebase.google.com/docs/cloud-messaging/send/admin-sdk)
- [Quy tắc sao lưu Android](https://developer.android.com/identity/data/autobackup)
