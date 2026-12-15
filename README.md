# Quản lý công việc học tập

Ứng dụng Android bằng Kotlin, giao diện XML/Material, dữ liệu cục bộ Room và nhắc việc bằng WorkManager. Quản lý môn, nhiệm vụ, bước, tiến độ và hạn nộp chạy cục bộ; hai nút AI cần backend FastAPI và kết nối mạng. Khóa OpenAI chỉ được cấu hình trên backend, không đặt trong Android. Trang chủ là màn hình gốc duy nhất, có đúng 5 lựa chọn; giao diện không chứa tên hoặc mã thành viên.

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

### Firebase Authentication trên Android

Trong Firebase Console, đăng ký ứng dụng Android với application ID `com.example.quanlycongviechoctap`, tải `google-services.json` rồi đặt tại `app/google-services.json`. Bật **Authentication → Sign-in method → Email/Password**. File này là cấu hình client Firebase; tuyệt đối không đặt service-account private key vào đây hoặc vào APK. Bản cũ vẫn mở ở chế độ khách. Tài liệu cấu hình và kiểm thử Emulator nằm ở [docs/firebase-auth.md](docs/firebase-auth.md).

### Đồng bộ và khôi phục tài khoản (P03–P05)

Hợp đồng `/v1/sync/push` và `/v1/sync/pull`, giới hạn snapshot, quy tắc xung đột và cách chạy Firestore Emulator được ghi tại [docs/sync-api.md](docs/sync-api.md). Android lưu thay đổi ngoại tuyến trong Room và outbox riêng theo UID. Khi đăng nhập trên hồ sơ mới, app tự tải snapshot; trong **Tài khoản → Khôi phục từ tài khoản** có thể yêu cầu đồng bộ lại. Snapshot phải đầy đủ và hợp lệ trước khi áp dụng trong giao dịch Room. App ghép các hàng bằng UUID, giữ ID Long nội bộ, hàng chờ và xung đột; không xóa trắng database để khôi phục. Backend dùng Firebase Admin SDK. Quy tắc Firestore trong `firestore.rules` chặn app client đọc/ghi trực tiếp; không deploy rules tự động.

#### Đổi điện thoại

1. Trên máy cũ, mở **Tài khoản → Đồng bộ ngay**. Chờ lần đồng bộ gần nhất cập nhật, số thay đổi chờ gửi bằng 0 và xử lý hết xung đột trước khi đổi máy.
2. Cài app cùng Firebase project trên máy mới, đăng nhập đúng tài khoản. Lần tải đầu chạy tự động; Tài khoản hiển thị trạng thái, tiến độ, thời điểm đồng bộ gần nhất và hàng chờ. Nếu bị ngắt mạng, kết nối lại rồi chọn **Khôi phục từ tài khoản**.
3. Có thể bấm khôi phục lại; việc lặp lại ghép theo UUID nên không tạo bản sao. Quyền thông báo, lịch WorkManager và dấu đã nhắc được tạo theo thiết bị mới; hãy kiểm tra quyền thông báo trên máy đó.
4. Dữ liệu chỉ nằm trên máy cũ hoặc chưa đồng bộ lên máy chủ không thể được tải về máy mới. Khôi phục tài khoản tách biệt với việc nhập dữ liệu guest.

### Chạy backend AI

Yêu cầu Python 3.11 trở lên. Tạo môi trường một lần:

```sh
cd server
python3 -m venv .venv
source .venv/bin/activate       # Windows: .venv\Scripts\activate
python -m pip install -r requirements.txt
cp .env.example .env            # Windows: copy .env.example .env
```

Mở `server/.env`, đặt `OPENAI_API_KEY` của bạn và chọn `OPENAI_MODEL` đang dùng được cho tài khoản. `AI_TIMEOUT_SECONDS` mặc định 25 giây. Chạy backend tại thư mục `server`:

```sh
set -a
source .env
set +a
uvicorn main:app --host 127.0.0.1 --port 8000
```

`.env`, `.venv` và cache Python đã bị loại khỏi Git. `GOOGLE_APPLICATION_CREDENTIALS` trỏ tới service-account JSON nằm ngoài repository; không truyền khóa bằng Gradle, `BuildConfig`, Android Studio, APK hoặc log. Trên emulator/thiết bị nối USB, mở một terminal khác và chạy `adb reverse tcp:8000 tcp:8000`; bản debug mặc định gọi `http://127.0.0.1:8000`. Có thể đổi URL debug bằng `-PaiBaseUrl=http://127.0.0.1:8000`. Backend trả `GET /v1/me` cho Firebase ID token hợp lệ và bảo vệ hai route AI. Chỉ bật `ALLOW_LOOPBACK_GUEST_AI=true` cho demo cục bộ; khách chỉ được gọi AI khi kết nối đến backend từ địa chỉ loopback. Không mở backend demo ra mạng công cộng. Bản release tắt HTTP rõ và nhận URL backend qua `-PreleaseAiBaseUrl=https://...`.

Kiểm tra backend không gọi AI: `curl http://127.0.0.1:8000/health`. Trường `ai_configured` chỉ cho biết biến khóa có mặt, không xác minh khóa còn hạn mức. Chạy kiểm thử hợp đồng không dùng API key bằng `server/.venv/bin/python -m unittest discover -s server -p 'test_*.py' -v`. Muốn gọi AI khi đang dùng khách, đặt `ALLOW_LOOPBACK_GUEST_AI=true` trong `server/.env` và chỉ bind backend vào `127.0.0.1`. Để gọi AI thật cho cả hai chức năng, sau khi backend chạy:

```sh
server/.venv/bin/python server/integration_check.py
```

Để chạy luồng AI thật qua Android, bật emulator, `adb reverse tcp:8000 tcp:8000`, rồi:

```sh
./gradlew :app:connectedDebugAndroidTest \
  -PaiBaseUrl=http://127.0.0.1:8000 \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.quanlycongviechoctap.AiLiveIntegrationTest \
  -Pandroid.testInstrumentationRunnerArguments.realAi=true
```

Kiểm thử live gọi dịch vụ tính phí nếu nhà cung cấp tính phí. Không bật `realAi=true` nếu chưa chủ ý gọi API.

## Năm lựa chọn trên Trang chủ

| Lựa chọn | Chức năng |
| --- | --- |
| Quản lý môn học | Thêm, đổi tên, xóa môn; xác nhận xóa cả nhiệm vụ liên quan. |
| Quản lý nhiệm vụ | Chọn môn, tiêu đề, mô tả, ưu tiên, ngày/giờ hạn nộp; thêm/sửa/xóa, xem chi tiết và cấu hình nhắc. |
| Các bước và tiến độ | AI chia nhiệm vụ thành bước; người dùng chỉnh danh sách rồi lưu. Vẫn thêm/sửa/xóa/đổi thứ tự và tích/bỏ tích thủ công; hoàn thành thủ công khi không có bước. |
| Đề xuất kế hoạch, tổng quan | Mở Tổng quan với số đếm, tìm kiếm và bộ lọc; AI xếp các bước chưa xong theo ngày để xem trước, hủy hoặc xác nhận lưu. |
| Nhắc việc và hạn nộp | Danh sách nhiệm vụ chưa xong theo hạn, trạng thái quyền thông báo và nút mở cài đặt/xin quyền. |

Nút **Quay lại** trở về màn hình trước. Tổng quan và Đề xuất kế hoạch là màn hình con, không phải một Trang chủ thứ hai.

### Quy tắc tiến độ và kế hoạch

- Có bước: tiến độ = số bước hoàn thành / tổng số bước × 100, lấy phần nguyên; chỉ hoàn thành khi tất cả bước hoàn thành. Không cho đánh dấu hoàn thành thủ công khi còn bước.
- Không có bước: trạng thái thủ công tương ứng 0%/100%. Xóa bước cuối giữ trạng thái hoàn thành hiện tại. Thêm bước mới hoặc bỏ tích sẽ tính lại trạng thái.
- AI đề xuất ngày cho từng bước chưa xong. App/backend xác minh đủ mọi bước đúng một lần, ngày từ hôm nay đến hạn và không vượt giới hạn 1–5 bước/ngày. Đây là phân bổ **theo ngày**, không phải dự báo số giờ cần học.
- Không tạo kế hoạch nếu đã đến/quá hạn, thiếu hạn, hết bước cần làm hoặc không đủ số ngày. Khi dữ liệu đã thay đổi sau xem trước, từ chối lưu đề xuất cũ.
- Lưu kế hoạch mới thay kế hoạch trước của nhiệm vụ. Sửa tên bước và dấu hoàn thành phản ánh trong kế hoạch đã lưu. Xóa bước xóa mục kế hoạch liên quan. **Đổi hạn nộp xóa kế hoạch cũ**; người dùng cần tạo và lưu đề xuất lại.
- Xóa nhiệm vụ hoặc môn học xóa dây chuyền bước/kế hoạch; không ảnh hưởng môn khác. Hồ sơ khách tiếp tục dùng `study_planner.db`; schema hiện tại phiên bản 4, có migration 1→2→3→4. Mỗi tài khoản dùng một file database riêng có tên dẫn xuất an toàn từ UID. ID `Long` chỉ dùng trong file của hồ sơ; UUID ổn định dùng làm định danh đồng bộ. `syncVersion` của môn/nhiệm vụ khởi tạo ở 0 và tăng theo thay đổi có thể đồng bộ trong môn hoặc cụm nhiệm vụ.
- P02 nối UID Firebase với hồ sơ Room riêng; tên database dùng khóa dẫn xuất an toàn từ UID. App chờ Firebase khôi phục phiên trước khi hiện dữ liệu. Hồ sơ khách cũ `study_planner.db` vẫn nguyên vẹn; đăng nhập không tự tải dữ liệu lên máy chủ. Đổi hồ sơ làm mới các Flow, đưa điều hướng về Trang chủ và hủy lịch/notification của hồ sơ cũ; thông tin nhận dạng không được ghi vào log.
- Sao lưu Android chỉ mang theo database khách `study_planner.db`. File database từng tài khoản, lựa chọn hồ sơ, trạng thái nhắc cục bộ và dữ liệu WorkManager không được khôi phục sang thiết bị/hồ sơ khác. Sau khi cài lại, dữ liệu khách có thể được Android khôi phục; lịch nhắc được tạo lại từ Room khi app mở.

### AI và sử dụng khi offline

- **AI đề xuất các bước** gửi tiêu đề, môn, mô tả và bước hiện có lên backend; phản hồi hiện ở hộp thoại nhiều dòng để sửa. Hủy, lỗi mạng, lỗi API hoặc đầu ra không hợp lệ không ghi đè các bước đã lưu.
- **AI đề xuất kế hoạch** gửi các bước đang chờ, ngày hiện tại, hạn nộp và giới hạn mỗi ngày. Người dùng xem trước; hủy giữ lịch đã lưu. Nếu dữ liệu đổi trong lúc xem trước, không cho lưu đề xuất cũ.
- Hai nút AI cần backend/mạng. Thêm/sửa/xóa môn, nhiệm vụ, bước; tích tiến độ; xem hạn/nhắc và các chức năng tổng quan dùng Room cục bộ, không cần AI.
- Backend giới hạn mỗi lần gọi AI 25 giây, thử sửa kế hoạch không hợp lệ tối đa một lần. Android đặt timeout kết nối/đọc; lỗi được hiển thị gọn, không ghi nội dung khóa hoặc request vào log.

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
3. **AI chia bước:** vào Các bước và tiến độ → **AI đề xuất các bước**; sửa nội dung/dòng trong hộp thoại rồi lưu. Hủy ở một lần đề xuất khác và xác nhận số bước không đổi. Ban đầu 0%, sau khi lưu có các bước AI đã chỉnh.
4. **AI lập kế hoạch:** Trang chủ → Đề xuất kế hoạch, tổng quan → **AI đề xuất kế hoạch**; chọn nhiệm vụ, giới hạn 2 bước/ngày → xem trước → hủy để giữ lịch cũ, sau đó tạo lại và lưu. Không khẳng định lịch đều hoặc số giờ chính xác; kiểm tra đủ bước và đúng giới hạn.
5. **Tiến độ:** hoàn thành 1 trong 3 bước → 33%; 2 → 66%; 3 → 100%. Kiểm tra chi tiết nhiệm vụ, Tổng quan và dấu đã xong trong kế hoạch. Bỏ tích một bước → 66%, nhiệm vụ trở lại chưa xong.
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
| AI | Kiểm tra định dạng/đầu ra, bước rỗng/trùng, bao phủ từng bước đúng một lần, giới hạn ngày và timeout. Instrumentation fake chỉ kiểm tra UI; `AiLiveIntegrationTest` riêng dùng API thật khi truyền `realAi=true`. |
| Đề xuất | Ngày AI nằm trong hạn, đủ bước đúng một lần, giới hạn bước/ngày, thiếu ngày/hạn, quá hạn, dữ liệu thay đổi sau xem trước. |
| Room/quan hệ | Lưu/mở database, thay kế hoạch, đề xuất cũ bị từ chối, đổi hạn vô hiệu hóa kế hoạch, hoàn thành/sửa tên bước, xóa dây chuyền và chặn bước mồ côi. |
| Migration | Fixture schema v1 → v2 → v3 và v2 → v3, giữ môn/nhiệm vụ/bước/kế hoạch; nhắc mới mặc định tắt. |
| Tích hợp UI | Tạo môn/nhiệm vụ bằng form, chỉnh/lưu/hủy gợi ý bước, xử lý lỗi AI, chặn trùng, xem trước/lưu/hủy kế hoạch, hoàn thành bước, tìm kiếm và 5 lựa chọn. |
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

### Kết quả rà soát tích hợp — 12/12/2026

- `fix/ai-integration` bắt đầu tại cùng commit `59a14c7` với `develop`; không push hoặc merge.
- Android build, unit, instrumentation mặc định và lint: **BUILD SUCCESSFUL**.
- Android unit: **23 đạt**; Pixel 6 API 35 instrumentation mặc định: **21 đạt, 1 bỏ qua** (test live chỉ chạy khi bật `realAi=true`).
- Backend unittest: **6 đạt, 0 lỗi**. Lint: **0 lỗi, 37 cảnh báo**.
- Với API key đã cấu hình, OpenAI thật tạo 8 bước và lịch ngày 12–16/12 cho “Hoàn thành bài tập lớn Android”, giới hạn 2 bước/ngày. Luồng riêng từ Android qua backend thật cũng đạt: nhận/lưu bước, đề xuất/lưu kế hoạch, hoàn thành bước và mở Nhắc việc. Chi tiết ở [bảng đối chiếu](docs/doi-chieu-yeu-cau.md#kết-quả-ai-thật).
- Migration fixture v1→v2→v3 và v2→v3 giữ dữ liệu. Test lưu lặp không tạo bước/kế hoạch trùng. Rà khóa API trên APK, file Git đang theo dõi và build/log không tìm thấy kết quả.

Các báo cáo được tạo tại:

- Unit: `app/build/reports/tests/testDebugUnitTest/index.html`.
- Máy ảo: `app/build/reports/androidTests/connected/debug/index.html`.
- Lint: `app/build/reports/lint-results-debug.html`.
- XML máy ảo: `app/build/outputs/androidTest-results/connected/debug/`.

### Các bước vẫn cần thử thủ công

- Hộp thoại quyền lần đầu: Allow/Deny, từ chối nhiều lần rồi bật lại trong Settings; tắt riêng channel.
- Thông báo thật khi app nền, màn hình khóa/Doze, khởi động lại thiết bị, chạm thông báo. Kiểm thử scheduler không chứng minh thời gian giao thông báo thực tế.
- Giao diện trên màn hình nhỏ, font lớn, bàn phím, dark mode; thiết bị API 26–32 và thiết bị thật.
- Nâng APK từ các bản phát hành cũ thực tế; migration fixture không thay thế việc thử nâng cấp trên bản cài có dữ liệu người dùng thật.

## Tài liệu cần thu thập cho báo cáo

### Ảnh màn hình

Đặt ảnh riêng trong tài liệu báo cáo; dùng dữ liệu giả, tránh thông báo/tên cá nhân trên thanh hệ thống.

1. Trang chủ đủ 5 lựa chọn (có thể 2 ảnh khi cần cuộn).
2. Môn học và form nhiệm vụ hợp lệ; một ảnh lỗi nhập liệu.
3. Kết quả AI chia bước, danh sách đã chỉnh và các bước sau khi lưu.
4. Xem trước kế hoạch AI, kế hoạch đã lưu có bước đã xong, cảnh báo không đủ ngày/quá hạn.
5. Danh sách bước ở 0%, 33%/66% và 100%.
6. Tổng quan số đếm và 5 nhiệm vụ gần hạn; kết quả tìm có lọc và trường hợp không có kết quả.
7. Nhắc việc: sắp đến hạn/quá hạn; quyền bị từ chối nhưng danh sách vẫn hiện.
8. Hộp thoại xin quyền, thông báo thật và màn hình sau khi chạm thông báo.
9. Hủy gợi ý hoặc báo lỗi AI và xác nhận dữ liệu cũ còn nguyên.
10. Xác nhận xóa môn có nhiệm vụ và kết quả sau xóa; dữ liệu còn nguyên sau mở lại app.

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
