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

## Cài đặt và cấu hình Firebase

Dùng **cùng một dự án Firebase** cho Android, Authentication, Firestore và FastAPI. Nếu chỉ cần build ứng dụng hoặc thử đăng nhập, hoàn thành bước 1 rồi chuyển đến [Mở và chạy Android](#mở-và-chạy-android). Để đồng bộ và khôi phục dữ liệu, làm thêm bước 2 và 3 rồi [chạy backend](#chạy-backend).

### 1. Kết nối Android và bật đăng nhập bằng email

1. Mở [Firebase Console](https://console.firebase.google.com/), tạo project mới hoặc chọn project của nhóm. Ghi lại **Project ID** trong **Project settings → General** để đối chiếu khi cấu hình backend.
2. Chọn **Add app → Android**, nhập chính xác `com.example.quanlycongviechoctap` vào **Android package name** rồi chọn **Register app**. Giá trị này phải khớp với `applicationId` trong [app/build.gradle.kts](app/build.gradle.kts). Nếu ứng dụng đã đăng ký, chọn ứng dụng đó trong **Project settings → General → Your apps**.
3. Tải `google-services.json` và đặt tại **`app/google-services.json`**, cùng thư mục với `app/build.gradle.kts`. Git bỏ qua file này nên mỗi máy cần có bản riêng trước khi build, kể cả khi dùng chế độ khách.
4. Mở **Authentication**, nhấn **Get started** nếu đây là lần đầu thiết lập. Trong **Sign-in method**, chọn **Email/Password**, bật đăng nhập bằng email và mật khẩu rồi nhấn **Save**.

Dự án đã khai báo plugin Google Services, Firebase BoM và Firebase Authentication. Gradle sẽ tải các thư viện khi đồng bộ dự án. Xem [cấu hình Firebase cho Android](https://firebase.google.com/docs/android/setup) và [đăng nhập bằng mật khẩu](https://firebase.google.com/docs/auth/android/password-auth).

### 2. Tạo Cloud Firestore

1. Trong Firebase Console, mở **Firestore Database → Create database**. Chọn **Standard edition**, giữ ID `(default)`, chọn khu vực lưu dữ liệu và **Production mode**. Nếu project đã có cơ sở dữ liệu `(default)`, dùng lại cơ sở dữ liệu này.
2. Mở tab **Rules** và đối chiếu với [firestore.rules](firestore.rules). Với project dành riêng cho ứng dụng này, nếu cần cập nhật, dán nội dung file rồi chọn **Publish**. Dự án không tự triển khai rules.

Quy tắc này chặn mọi thao tác đọc/ghi trực tiếp từ ứng dụng khách. **Không ghi đè rules nếu có ứng dụng khác dùng chung project.** FastAPI xác minh UID rồi truy cập Firestore qua Admin SDK bằng quyền IAM. Firestore tự tạo các collection khi backend ghi dữ liệu lần đầu. Xem [hướng dẫn tạo Firestore](https://firebase.google.com/docs/firestore/quickstart) và [API đồng bộ](docs/sync-api.md).

### 3. Cấp quyền cho FastAPI

1. Mở [Google Cloud Console → IAM & Admin → Service Accounts](https://console.cloud.google.com/iam-admin/serviceaccounts), chọn đúng **Project ID** ở bước 1 và chọn **Create service account** để tạo tài khoản dịch vụ riêng cho FastAPI.
2. Cấp hai vai trò sau cho tài khoản dịch vụ ở cấp project.
   - [Firebase Authentication Viewer](https://docs.cloud.google.com/iam/docs/roles-permissions/firebaseauth) (`roles/firebaseauth.viewer`) cho phép [backend](server/firebase_services.py) đọc trạng thái tài khoản để kiểm tra xem token có bị thu hồi hay không (`check_revoked=True`).
   - [Cloud Datastore User](https://docs.cloud.google.com/iam/docs/roles-permissions/firestore) (`roles/datastore.user`) cho phép đọc và ghi dữ liệu đồng bộ trong Firestore.
3. Mở tài khoản vừa tạo, chọn **Keys → Add key → Create new key → JSON → Create**. Lưu [khóa JSON](https://docs.cloud.google.com/iam/docs/keys-create-delete) bên ngoài thư mục dự án, ví dụ `~/firebase-secrets/firebase-admin-key.json`. Ở phần [Chạy backend](#chạy-backend), dùng đường dẫn này cho `GOOGLE_APPLICATION_CREDENTIALS`.

**Chỉ dùng khóa riêng của tài khoản dịch vụ trên backend.** Không chép khóa vào `app/`, đóng gói trong APK hay commit lên Git. [Firebase API key](https://firebase.google.com/docs/projects/api-keys) trong `google-services.json` dùng để nhận diện project khi ứng dụng gọi Firebase. Giữ giới hạn API phù hợp và không commit cấu hình riêng của lớp.

### Firestore và giới hạn Spark

[Hạn mức miễn phí của Firestore](https://firebase.google.com/docs/firestore/quotas) áp dụng cho một cơ sở dữ liệu mỗi dự án, gồm 1 GiB lưu trữ, 50.000 lượt đọc/ngày, 20.000 lượt ghi/ngày, 20.000 lượt xóa/ngày và 10 GiB truyền dữ liệu ra/tháng. Khi vượt hạn mức ngày, Firestore có thể từ chối yêu cầu đến kỳ tiếp theo.

[Gói Spark](https://firebase.google.com/docs/projects/billing/firebase-pricing-plans) không bao gồm máy chủ FastAPI. Chi phí vận hành máy chủ và sử dụng OpenAI được tính riêng.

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

## Chạy backend

Yêu cầu Python 3.11 trở lên. Từ thư mục gốc:

```sh
cd server
python3 -m venv .venv
source .venv/bin/activate       # Windows: .venv\Scripts\activate
python -m pip install -r requirements.txt
cp -n .env.example .env         # Windows: nếu chưa có .env, chạy copy .env.example .env
```

Lệnh `pip install` ở trên đã cài Firebase Admin SDK từ [server/requirements.txt](server/requirements.txt). Trong `server/.env`, chỉnh đường dẫn cho khớp với nơi lưu khóa JSON ở bước 3.

```dotenv
GOOGLE_APPLICATION_CREDENTIALS=~/firebase-secrets/firebase-admin-key.json
```

Khi dùng Firebase thật, bỏ khai báo `FIREBASE_AUTH_EMULATOR_HOST` và `FIRESTORE_EMULATOR_HOST` trong cả `.env` và môi trường chạy FastAPI. Chỉ cần cấu hình `OPENAI_API_KEY` và `OPENAI_MODEL` khi dùng tính năng AI. Không đưa OpenAI key, Firebase ID token, mật khẩu hoặc khóa riêng vào Android, Git hay log.

Khởi chạy backend từ thư mục `server`:

```sh
set -a
source .env
set +a
uvicorn main:app --host 127.0.0.1 --port 8000
```

Bản debug mặc định gọi `http://127.0.0.1:8000`. Có thể đặt URL debug bằng `-PaiBaseUrl=http://127.0.0.1:8000`. Bản release bắt buộc HTTPS qua `-PreleaseAiBaseUrl=https://...`. Chỉ bật `ALLOW_LOOPBACK_GUEST_AI=true` cho backend demo bind vào loopback.

### Kiểm tra kết nối Firebase

Mở terminal khác trên máy chạy FastAPI. Khi Android Emulator đang chạy, kiểm tra backend và chuyển tiếp cổng cho ứng dụng debug.

```sh
curl http://127.0.0.1:8000/health
adb reverse tcp:8000 tcp:8000
```

1. Kiểm tra phản hồi có `"firebase_admin_initialized": true`. Nếu là `false`, kiểm tra đường dẫn và quyền đọc file khóa, nạp lại `.env` rồi khởi động lại FastAPI. Giá trị `true` chỉ xác nhận SDK đã khởi tạo.
2. Trong ứng dụng, mở **Tài khoản → Chưa có tài khoản? Đăng ký** và tạo tài khoản thử. Kiểm tra email vừa đăng ký trong **Authentication → Users** trên Firebase Console.
3. Khi đã đăng nhập, thêm một môn học rồi chọn **Tài khoản → Đồng bộ ngay**. Đợi số thay đổi chờ gửi về 0 và kiểm tra môn vừa tạo trong **Firestore Database → Data** tại `syncUsers/{uid}/subjects`. Nếu đăng nhập được nhưng đồng bộ lỗi, đối chiếu Project ID của hai file JSON và kiểm tra lại quyền IAM ở bước 3.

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

### Kiểm thử với Firebase Emulator

Nếu dùng Node.js và npm, cài [Firebase CLI](https://firebase.google.com/docs/cli) bằng `npm install -g firebase-tools` rồi kiểm tra bằng `firebase --version`. Dự án đã có [firebase.json](firebase.json) với cổng `9099` cho Authentication và `8080` cho Firestore. Không cần chạy lại `firebase init`.

Chạy kiểm thử tích hợp Firestore với project giả lập `demo-study-sync` từ thư mục gốc.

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
