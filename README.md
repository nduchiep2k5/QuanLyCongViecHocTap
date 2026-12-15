# Quản lý công việc học tập

Ứng dụng Android Kotlin/XML giúp theo dõi môn học, nhiệm vụ, tiến độ và hạn nộp. Room là nguồn dữ liệu trên thiết bị; WorkManager lên lịch nhắc việc. Hai thao tác AI gọi FastAPI. Firebase Authentication quản lý tài khoản, còn FastAPI dùng Firebase Admin SDK để đồng bộ dữ liệu cá nhân với Cloud Firestore.

## Phạm vi sản phẩm

Phạm vi chính thức kết thúc ở P05 trong `KE_HOACH_FIREBASE.md`. README này mô tả ứng dụng hiện tại; các bước P06–P09 cũ trong kế hoạch không thuộc phạm vi.

Trang chủ có đúng năm lựa chọn:

| Lựa chọn | Nội dung |
| --- | --- |
| Quản lý môn học | Thêm, sửa, xóa môn; xác nhận khi môn có nhiệm vụ liên quan. |
| Quản lý nhiệm vụ | Thêm, sửa, xóa nhiệm vụ; môn, mô tả, ưu tiên, hạn nộp và tùy chọn nhắc. |
| Các bước và tiến độ | Chia nhiệm vụ thành bước bằng AI hoặc nhập thủ công; sửa, sắp xếp, hoàn thành từng bước. |
| Đề xuất kế hoạch, tổng quan | Tìm kiếm, lọc, thống kê; xem trước đề xuất AI và chủ động xác nhận lưu. |
| Nhắc việc và hạn nộp | Xem việc sắp đến hạn/quá hạn, trạng thái quyền thông báo và mở cài đặt thông báo. |

Tài khoản nằm trên thanh đầu trang, không phải lựa chọn thứ sáu. Người dùng có thể dùng chế độ khách, đăng ký, đăng nhập, đăng xuất và yêu cầu đặt lại mật khẩu. Dữ liệu tài khoản được lưu vào Room riêng theo UID; dữ liệu khách cũ giữ ở `study_planner.db`. Đồng bộ và khôi phục cá nhân chạy qua FastAPI, có outbox ngoại tuyến, version, tombstone và xử lý xung đột. Màn hình không hiển thị thông tin nhóm phát triển.

Không có chức năng nhóm, hộp thư, FCM, Cloud Functions hoặc Cloud Storage. App Android chỉ tích hợp Firebase Authentication; Firestore chỉ được gọi từ backend qua Admin SDK. Không dùng Firebase SDK phía app để đọc/ghi Firestore.

## Mở và chạy Android

1. Mở Android Studio → **Open** → chọn thư mục chứa `settings.gradle.kts`, chờ Gradle Sync.
2. Cài SDK cần thiết và Gradle JDK theo cấu hình repository: compile/target SDK 37, min SDK 26, AGP 9.5.3, Gradle Wrapper 9.6.0, daemon JVM 25.
3. Android Studio tạo `local.properties` với `sdk.dir` của máy hiện tại. Không commit file này.
4. Tạo máy ảo API 26 trở lên trong Device Manager. API 33+ dùng để kiểm tra quyền thông báo.

```sh
./gradlew :app:assembleDebug
./gradlew :app:installDebug
```

APK debug: `app/build/outputs/apk/debug/app-debug.apk`. Khi nâng cấp bản cài, dùng cùng application ID và chữ ký, dùng `adb install -r` hoặc Run; không gỡ ứng dụng hay xóa dữ liệu nếu cần giữ Room.

## Firebase: Authentication và Firestore

### Android Authentication

Trong Firebase Console, đăng ký Android app với application ID `com.example.quanlycongviechoctap`, bật **Authentication → Sign-in method → Email/Password**, tải cấu hình và đặt tại `app/google-services.json`. File này được Git bỏ qua và cần cung cấp riêng trên mỗi máy. Hướng dẫn Auth Emulator và backend xác thực ở [docs/firebase-auth.md](docs/firebase-auth.md).

Firebase API key trong cấu hình Android là mã nhận diện project, không thay thế xác thực và không phải bí mật như service-account key. Giới hạn key theo API/project phù hợp; quyền truy cập dữ liệu dựa vào Firebase Auth, IAM và Firestore Security Rules. Xem [Firebase API key guidance](https://firebase.google.com/docs/projects/api-keys). Không commit cấu hình project riêng của lớp.

### Firestore và giới hạn Spark

Tạo một Firestore database mặc định trong cùng Firebase project. Backend cần service account tối thiểu có vai trò `Cloud Datastore User` (`roles/datastore.user`); giữ JSON ngoài repository và cấp đường dẫn bằng `GOOGLE_APPLICATION_CREDENTIALS`. Rules tại [firestore.rules](firestore.rules) từ chối truy cập trực tiếp từ client; FastAPI Admin SDK kiểm tra UID và bỏ qua Security Rules. Không deploy rules tự động. Hợp đồng, giới hạn payload và emulator test nằm tại [docs/sync-api.md](docs/sync-api.md).

Luồng sử dụng Firebase hiện tại chỉ cần Email/Password Authentication và một Firestore database mặc định, phù hợp với các quota không phí của Spark trong phạm vi giới hạn hiện hành: một database, 1 GiB lưu trữ, 50.000 lượt đọc/ngày, 20.000 lượt ghi/ngày, 20.000 lượt xóa/ngày và 10 GiB truyền dữ liệu ra/tháng. Quota Firestore được đặt lại theo ngày; khi vượt quota, request có thể bị từ chối cho tới chu kỳ tiếp theo. Xem [Firebase pricing plans](https://firebase.google.com/docs/projects/billing/firebase-pricing-plans) và [Firestore quotas](https://firebase.google.com/docs/firestore/quotas).

Spark không host FastAPI. Máy chủ FastAPI, dịch vụ OpenAI và chi phí vận hành ngoài Firebase (nếu có) được tính riêng. Dự án không triển khai Cloud Functions, Cloud Storage hay FCM.

## Chạy backend

Yêu cầu Python 3.11 trở lên. Từ thư mục gốc:

```sh
cd server
python3 -m venv .venv
source .venv/bin/activate       # Windows: .venv\Scripts\activate
python -m pip install -r requirements.txt
cp .env.example .env            # Windows: copy .env.example .env
```

Trong `server/.env`, cấu hình `OPENAI_API_KEY` và `OPENAI_MODEL` để dùng AI; cấu hình `GOOGLE_APPLICATION_CREDENTIALS` trỏ đến service-account JSON ở ngoài repo để dùng Firebase Admin. Không đưa OpenAI key, Firebase ID token, mật khẩu hoặc service-account private key vào Android, Git hay log. Khi thiếu cấu hình Firebase, backend vẫn khởi động nhưng endpoint cần Firebase báo lỗi cấu hình.

Khởi chạy backend từ thư mục `server`:

```sh
set -a
source .env
set +a
uvicorn main:app --host 127.0.0.1 --port 8000
```

Kiểm tra `GET /health` bằng `curl http://127.0.0.1:8000/health`. Trên Android Emulator, chạy `adb reverse tcp:8000 tcp:8000`; bản debug mặc định gọi `http://127.0.0.1:8000`. Có thể đặt URL debug bằng `-PaiBaseUrl=http://127.0.0.1:8000`. Bản release bắt buộc HTTPS qua `-PreleaseAiBaseUrl=https://...`. Chỉ bật `ALLOW_LOOPBACK_GUEST_AI=true` cho backend demo bind vào loopback.

## Lưu trữ, đồng bộ và khôi phục

- Room hiện ở schema v5, có chuỗi migration không phá hủy dữ liệu 1→2→3→4→5. UUID ổn định dùng để đồng bộ; ID `Long` và quan hệ Room tiếp tục là cục bộ.
- Khách tiếp tục dùng `study_planner.db`; mỗi UID có database và outbox riêng. Đăng nhập không tự đẩy dữ liệu khách lên tài khoản. Người dùng xác nhận nhập dữ liệu khách riêng; có thể chọn để sau.
- Android đọc/ghi Room khi offline. Worker đồng bộ yêu cầu mạng và gửi outbox đến FastAPI. Retry giữ cùng `operationId`; version server, tombstone và trạng thái xung đột ngăn tạo trùng hoặc ghi đè âm thầm.
- Máy mới đăng nhập đúng UID sẽ tải snapshot đầy đủ qua FastAPI, kiểm tra quan hệ rồi áp dụng trong transaction Room. Khôi phục lặp lại theo UUID không nhân bản. Dữ liệu chỉ còn trên máy cũ hoặc chưa được server xác nhận không thể khôi phục.
- Android backup/device transfer chỉ gồm database khách; database tài khoản, UID đang chọn và lịch WorkManager không chuyển thiết bị. Máy mới tạo lại lịch nhắc từ dữ liệu đã khôi phục và quyền thông báo tại máy đó.
- Khi đổi điện thoại, trên máy cũ chọn **Tài khoản → Đồng bộ ngay**, đợi số chờ gửi bằng 0 và xử lý xung đột. Trên máy mới đăng nhập cùng email rồi đợi đồng bộ hoàn tất; nếu gián đoạn, kết nối lại và chọn **Khôi phục từ tài khoản**.

## AI, tìm kiếm và nhắc việc

AI chia nhiệm vụ thành bước và đề xuất kế hoạch theo ngày. Kết quả bước được sửa trước khi lưu; kế hoạch được xem trước và chỉ lưu khi xác nhận. Hai luồng cần mạng, FastAPI và OpenAI key; có thể phát sinh phí theo tài khoản nhà cung cấp. Kiểm thử mặc định dùng fake/contract, không gọi OpenAI thật.

Tổng quan hỗ trợ tìm theo tiêu đề có/không dấu và lọc môn, ưu tiên, trạng thái. Bộ lọc không thay đổi số tổng. WorkManager nhắc trước 1 giờ hoặc 24 giờ; thời điểm thực thi chịu điều phối pin/mạng của Android, không đảm bảo đúng từng phút. Android 13 trở lên cần quyền `POST_NOTIFICATIONS`.

## Kiểm thử

Chạy từ thư mục gốc:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug
server/.venv/bin/python -m unittest discover -s server -p 'test_*.py' -v
```

Firestore integration dùng Emulator, không dùng project production:

```sh
FIREBASE_CLI_DISABLE_UPDATE_CHECK=1 firebase emulators:exec --only firestore --project demo-study-sync \
  "env FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 GCLOUD_PROJECT=demo-study-sync server/.venv/bin/python -m unittest discover -s server -p 'test_sync_emulator.py' -v"
```

Auth Emulator test UI kiểm tra đăng ký, sai/đúng mật khẩu, đăng xuất, yêu cầu đặt lại mật khẩu, giữ dữ liệu khách và tách UID. Cách cấu hình máy ảo/Auth Emulator được ghi tại [docs/firebase-auth.md](docs/firebase-auth.md). Instrumentation `AiLiveIntegrationTest` mặc định bị bỏ qua; chỉ truyền `realAi=true` khi chủ động dùng backend/key thật và chấp nhận chi phí.

### Kết quả kiểm thử lần rà soát cuối

- Android build và lint: **BUILD SUCCESSFUL**; Pixel 6 API 35 emulator.
- Android unit test: **24 đạt, 0 lỗi, 0 bỏ qua**.
- Android instrumentation mặc định: **42 test, 40 đạt, 0 lỗi, 2 bỏ qua**. Hai ca bỏ qua là AI live và Auth Emulator (được bật riêng bên dưới).
- Auth Emulator UI test riêng: **1 đạt**, bao gồm đăng ký/đăng nhập/đăng xuất/đặt lại mật khẩu và cô lập dữ liệu khách/tài khoản.
- Backend unittest: **23 đạt, 0 lỗi**; 6 ca Firestore được bỏ qua khi chạy suite không bật emulator. Firestore Emulator integration riêng: **6 đạt, 0 lỗi**.
- Lint: **2 cảnh báo phiên bản cập nhật có sẵn** (Gradle Wrapper và Firebase BoM); không có lỗi lint.
- Không chạy OpenAI live hoặc Firebase production, và chưa có hai thiết bị Android thật trong lần rà soát này.

Báo cáo Gradle nằm tại `app/build/reports/tests/testDebugUnitTest/`, `app/build/reports/androidTests/connected/debug/` và `app/build/reports/lint-results-debug.html`.

## Checklist kiểm thử thủ công trước khi bảo vệ

1. Mở Trang chủ, xác nhận có đúng năm lựa chọn, các tên tiếng Việt nhất quán và không có tên/mã nhóm phát triển hay nút hộp thư/chức năng nhóm.
2. Tạo/sửa/xóa môn và nhiệm vụ; thử dữ liệu thiếu, ưu tiên, hạn nộp, đổi hạn, xác nhận xóa môn có nhiệm vụ.
3. Tạo bước bằng tay và bằng AI; sửa kết quả AI, xác nhận lưu, hủy đề xuất và thử mất mạng/API lỗi. Kiểm tra dữ liệu cũ vẫn nguyên khi hủy/lỗi.
4. Với ít nhất ba bước, kiểm tra tiến độ 0%, 33%, 66%, 100%; tích/bỏ tích, sắp xếp và xóa bước; thử hoàn thành thủ công khi không có bước.
5. Tạo kế hoạch AI, xem trước, hủy rồi lưu; kiểm tra đủ bước, giới hạn mỗi ngày, nhiệm vụ quá hạn/thiếu hạn và đề xuất cũ khi dữ liệu đổi.
6. Dùng tìm kiếm có dấu/không dấu, kết hợp môn/ưu tiên/trạng thái, không có kết quả và xóa bộ lọc; kiểm tra số liệu tổng không đổi theo bộ lọc.
7. Cấp và từ chối quyền thông báo; thử tắt channel, nhắc 1 giờ/24 giờ, sửa hạn, hoàn thành nhiệm vụ, chạm thông báo. Kiểm tra trên Android 13+ và một thiết bị thật; WorkManager không bảo đảm thời điểm tuyệt đối.
8. Với Auth project thử riêng, đăng ký email, mở link đặt lại mật khẩu, đăng nhập sai/đúng, đóng/mở app, đăng xuất và kiểm tra dữ liệu khách còn nguyên. Không dùng tài khoản sản xuất của lớp nếu chưa thống nhất.
9. Với hai thiết bị và cùng UID thử, đồng bộ môn/nhiệm vụ/bước/kế hoạch; tắt mạng, sửa ngoại tuyến, mở lại app, bật mạng và kiểm tra nhận đúng một bản. Chỉnh cùng đối tượng từ hai máy để quan sát xung đột và chọn bản xử lý.
10. Khôi phục trên thiết bị thử mới hai lần; so sánh môn, hạn, bước, tiến độ và kế hoạch. Đổi sang UID khác để xác nhận dữ liệu/outbox không lẫn. Thử cả nhập dữ liệu khách sau màn hình xác nhận.
11. Nâng cấp cài đặt cũ có dữ liệu thật lên APK mới bằng cùng chữ ký/application ID; không gỡ app hoặc xóa data. Đối chiếu trước/sau môn, nhiệm vụ, quan hệ, bước, kế hoạch và tùy chọn nhắc.
12. Nếu kiểm tra AI thật, khởi động backend đã cấu hình key, dùng dữ liệu giả và chủ động chấp nhận phí API. Không chép key/token vào ảnh, terminal log hoặc báo cáo.
