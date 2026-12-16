# Đối chiếu yêu cầu và bằng chứng kiểm thử

## Phạm vi rà soát

Phạm vi của sản phẩm kết thúc tại P05. Không triển khai P06, P07, P08 hoặc P09 cũ trong `KE_HOACH_FIREBASE.md`; ứng dụng hiện không có nhóm, hộp thư, FCM, Cloud Functions hay Cloud Storage.

Rà soát được thực hiện trên nhánh `fix/final-integration`, tạo từ `develop` tại `afb998c`. Thay đổi chưa commit, push hoặc merge. Nhánh `develop` không bị thay đổi.

## Ma trận chức năng

| Yêu cầu | Thành phần chính | Bằng chứng đã chạy | Trạng thái và giới hạn |
| --- | --- | --- | --- |
| Quản lý môn học | `ui/subjects/SubjectsFragment.kt`, `data/StudyRepository.kt`, `data/local/dao/SubjectDao.kt` | `FinalFlowTest`, `StudyPlanRepositoryTest.deletingTaskAndSubjectCascadesWithoutAffectingOtherSubjects` | Luồng thêm và xóa dây chuyền được kiểm tra trên emulator; sửa/xóa và xác nhận xóa cần kiểm tra thủ công theo README. |
| Quản lý nhiệm vụ và hạn nộp | `ui/tasks/TasksFragment.kt`, `data/local/entity/TaskEntity.kt`, DAO Room | `FinalFlowTest`, `DashboardUiTest`, `StudyPlanRepositoryTest` | Lưu hạn, thay hạn làm mất kế hoạch cũ, xóa dây chuyền và thống kê được kiểm tra tự động. |
| AI chia nhiệm vụ thành bước | Android `data/AiStudyClient.kt`, `ui/progress/StepsProgressFragment.kt`; FastAPI `/ai/task-breakdown` | `AiStudyClientValidationTest`, `FinalFlowTest`, backend `test_main.py` | Hợp đồng và UI dùng test/fake đã chạy. Không gọi OpenAI thật trong lượt rà soát này; cần backend/key và kiểm tra thủ công nếu muốn xác minh chất lượng phản hồi live. |
| AI đề xuất kế hoạch | `data/StudyPlanGenerator.kt`, `ui/plan/StudyPlanFragment.kt`, `StudyRepository` và FastAPI `/ai/study-plan` | `StudyPlanGeneratorTest`, `StudyPlanRepositoryTest`, backend `test_main.py` | Giới hạn ngày, bước, dữ liệu cũ và lưu Room đã test. Ca `AiLiveIntegrationTest` bị bỏ qua trong suite mặc định; chưa thử dịch vụ AI live. |
| Theo dõi tiến độ | `data/TaskProgress.kt`, `ui/progress/StepsProgressFragment.kt`, DAO/Repository | `StepsProgressUiTest`, `StepsRepositoryTest`, `FinalFlowTest` | Tích/bỏ tích, cập nhật trạng thái, lưu sau mở lại và luồng 0/33/66/100% đã có kiểm thử tự động. |
| Nhắc việc WorkManager | `reminders/ReminderScheduler.kt`, `ReminderWorker.kt`, `ReminderNotifications.kt`, `ui/reminders/RemindersFragment.kt` | `RemindersTest` (4 test trong suite instrumentation) | Lịch thay/hủy, điều kiện quyền, trạng thái nhiệm vụ và worker cũ được kiểm tra bằng WorkManager test driver/emulator. Không chứng minh thời điểm gửi thực trên mọi hãng máy; cần thử notification, Doze và quyền trên thiết bị thật. |
| Tìm kiếm, lọc, thống kê | `data/DashboardCalculator.kt`, `ui/dashboard/DashboardFragment.kt` | `DashboardCalculatorTest`, `DashboardUiTest`, `FinalFlowTest` | Tìm có/không dấu, filter kết hợp, giữ filter khi tạo lại Activity và số tổng được kiểm tra. |
| Đăng ký, đăng nhập, đăng xuất, quên mật khẩu | `ui/account/AccountFragment.kt`, `StudyApplication`, Firebase Auth | `FirebaseAccountUiTest`; Auth Emulator `FirebaseAuthEmulatorFlowTest.emulatorAuthSwitchesLocalProfilesAndKeepsGuestData` chạy riêng | Test Emulator riêng đạt 1/1, gồm sai/đúng mật khẩu, sign out, yêu cầu reset, giữ guest và đổi UID. Chưa gửi email/reset trên Firebase production. |
| Firebase token và API xác thực | `server/auth.py`, route `/v1/me`, dependency FastAPI | `server/test_auth.py` | Thiếu/sai/hết hạn/revoked token, tài khoản disabled và cùng identity cho sync/AI được kiểm tra bằng test. Không dùng credential production. |
| Đồng bộ nhiều thiết bị, retry, cô lập UID | `data/sync/SyncWorker.kt`, `SyncApiClient.kt`, `SyncRoomApplier.kt`, backend `server/sync_routes.py` | Android `OfflineSyncRepositoryTest`, `OfflineSyncIsolationAndImportTest`, `SyncApiClientTest`; Firestore Emulator `test_sync_emulator.py` (6/6) | Test Room, operation retry, UID isolation, idempotency, version conflict và tombstone đã chạy với emulator/fake. Không kết nối Firestore production hoặc hai điện thoại thật trong lượt này. |
| Xử lý xung đột | `data/sync/SyncConflictResolver.kt`, `AccountFragment.kt`; Firestore transaction backend | `OfflineSyncRepositoryTest.conflictsKeepBothVersionsUntilAChoiceAndSaveCopyUsesNewUuid`; emulator `test_concurrent_edits_of_one_version_apply_only_one_change` | Hai thay đổi cùng version chỉ áp dụng một bản trên emulator; client giữ trạng thái để chọn. UX xử lý trực tiếp trên hai thiết bị vẫn cần kiểm tra thủ công. |
| Khôi phục/đổi điện thoại | `SyncRoomApplier.kt`, `SyncSnapshotValidator.kt`, `StudyApplication`, màn hình Tài khoản | `OfflineSyncRepositoryTest` (snapshot lặp, snapshot không hợp lệ/atomic, snapshot rỗng); `OfflineSyncIsolationAndImportTest`; `RestartPersistenceTest` | Áp dụng snapshot, ngắt dữ liệu không đầy đủ, liên kết Room và nhập guest có xác nhận đã được kiểm tra trên emulator. Thử khôi phục thật trên thiết bị sạch hai lần vẫn là bước thủ công. |
| Chế độ khách | `StudyProfile.kt`, `StudyDatabase.kt`, `LegacyDataImporter.kt` | `ProfileDataIsolationTest`, `OfflineSyncIsolationAndImportTest`, Auth Emulator test | Guest DB giữ nguyên khi đăng nhập/đăng xuất; nhập guest yêu cầu xác nhận và chỉ hoàn tất sau ACK/xác minh. Cần thử quy trình nâng cấp từ bản cài cũ thật trước khi bảo vệ. |
| Nâng cấp Room, không xóa dữ liệu | `data/local/StudyDatabase.kt`, migration 1→2→3→4→5 | `DatabaseMigrationTest` (4 test) | Fixture schema v1, v2, v3 và v4 được nâng tới schema hiện tại; giữ dữ liệu/quan hệ cũ, kế hoạch lịch sử và tùy chọn nhắc. Fixture không thay thế nâng cấp APK trên thiết bị có dữ liệu thật. |
| Sao lưu và chuyển thiết bị | `res/xml/backup_rules.xml`, `data_extraction_rules.xml` | Android Lint và build resources | Chỉ database khách được đưa vào backup/device transfer. Tài khoản và lịch nền được tạo lại theo UID/thiết bị; cần xác minh chính sách backup trên Android thật. |
| Năm lựa chọn điều hướng, tiếng Việt, không thông tin nhóm | `ui/home/HomeFragment.kt`, `ui/AppSection.kt`, layout/strings | `FinalFlowTest`; `:app:lintDebug` | Placeholder “Hộp thư” và màn hình section rỗng đã xóa. Trang chủ giữ năm đích đang hoạt động; xác nhận trực quan trên màn hình nhỏ/font lớn là thủ công. |

## Phạm vi Firebase và bảo mật

- Firebase Android SDK dùng Authentication. Không có Android Firestore hoặc Firebase Messaging dependency.
- Backend dùng Firebase Admin SDK cho Authentication và Firestore; không khởi tạo client Messaging. Không có mã nhóm, FCM, Functions hoặc Storage trong app/server hiện tại.
- `firestore.rules` chặn truy cập Firestore trực tiếp từ client. FastAPI xác minh token rồi xác định UID; service account chỉ nằm ngoài repo qua `GOOGLE_APPLICATION_CREDENTIALS`.
- `app/google-services.json` là cấu hình client cần cung cấp theo Firebase project và bị loại khỏi Git; file local không được đọc/in trong báo cáo. Firebase API key nhận diện project, không thay thế xác thực. Không đưa service-account private key, OpenAI key, ID token hay mật khẩu vào app/Git/log.
- Cấu hình đồng bộ cần một Firestore database mặc định, phù hợp quota Spark trong giới hạn. Xem quota hiện hành tại [Firebase pricing plans](https://firebase.google.com/docs/projects/billing/firebase-pricing-plans) và [Firestore quotas](https://firebase.google.com/docs/firestore/quotas). Spark không lưu trữ/host FastAPI hoặc bao gồm chi phí OpenAI.

## Kết quả kiểm thử đã chạy

Môi trường Android: Pixel 6 emulator. Lệnh build/test/lint cuối sau thay đổi app:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug
```

- Build APK debug: thành công.
- Android unit test: 24 đạt, 0 lỗi, 0 bỏ qua.
- Android instrumentation mặc định: 42 test, 40 đạt, 0 lỗi, 2 bỏ qua. Hai test bị bỏ qua có điều kiện là `AiLiveIntegrationTest` (không bật gọi AI thật) và Auth Emulator test (đã chạy riêng).
- Auth Emulator instrumentation riêng: 1 đạt, 0 lỗi, gồm luồng tài khoản và cô lập guest/UID.
- Room migration: 4/4 test đạt trong instrumentation mặc định.
- Lint: 0 lỗi; còn 2 cảnh báo rằng Gradle Wrapper/Firebase BoM có phiên bản mới hơn. Không nâng version tự động trong lượt rà soát để tránh thay đổi toolchain/dependency chưa cần thiết.

Backend:

```sh
server/.venv/bin/python -m unittest discover -s server -p 'test_*.py' -v
```

- 23 test Auth, Firebase service, AI contract và sync contract đạt; 0 lỗi.
- Sáu test Firestore bị bỏ qua trong lệnh tổng quát nếu emulator chưa chạy. Chạy riêng bằng lệnh emulator bên dưới; kết quả lần rà soát: 6 đạt, 0 lỗi.

```sh
FIREBASE_CLI_DISABLE_UPDATE_CHECK=1 firebase emulators:exec --only firestore --project demo-study-sync \
  "env FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 GCLOUD_PROJECT=demo-study-sync server/.venv/bin/python -m unittest discover -s server -p 'test_sync_emulator.py' -v"
```

Không chạy OpenAI live hoặc Firebase production. Vì vậy các test fake/Emulator không được coi là xác nhận dịch vụ live hay đồng bộ giữa hai điện thoại thật.

## Bước kiểm tra thủ công còn lại

1. Nâng APK trên thiết bị có dữ liệu từ phiên bản cũ bằng cùng chữ ký/application ID; đối chiếu số lượng môn, nhiệm vụ, bước, quan hệ, kế hoạch và nhắc trước/sau.
2. Dùng hai điện thoại hoặc emulator độc lập, một UID; đồng bộ, sửa khi offline, mở lại app rồi bật mạng và xác nhận máy còn lại nhận đúng một bản.
3. Sửa cùng một nhiệm vụ trên hai thiết bị từ cùng version; xem xung đột, chọn bản và đồng bộ lại. Thử mất kết nối sau thao tác server được ghi.
4. Khôi phục trên một cài đặt sạch hai lần; đối chiếu nội dung, tiến độ, hạn/kế hoạch và lịch nhắc mới; xác nhận guest và UID khác không bị lẫn.
5. Trên thiết bị Android thật thử cấp/từ chối quyền thông báo, tắt channel, Doze, khởi động lại, force-stop/mở lại và chạm notification.
6. Nếu cần chứng minh AI thật, cấu hình backend bằng key thử riêng và chủ động bật test live; xác nhận cả sửa/hủy preview lẫn phản hồi lỗi. Nhà cung cấp AI có thể tính phí.
7. Kiểm tra trực quan màn hình nhỏ, font lớn, bàn phím và xoay màn hình; xác nhận không có màn hình/nút chưa triển khai.
