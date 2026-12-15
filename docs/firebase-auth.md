# Firebase Authentication (P02)

## Cấu hình Android

1. Trong Firebase Console, đăng ký Android app với application ID `com.example.quanlycongviechoctap`.
2. Tải cấu hình Android và đặt đúng tại `app/google-services.json`.
3. Vào **Authentication → Sign-in method**, bật **Email/Password**.
4. Không đặt service-account JSON vào app. Service account chỉ dành cho backend qua `GOOGLE_APPLICATION_CREDENTIALS`.

App vẫn cho dùng hồ sơ khách. Firebase khôi phục phiên trước khi nội dung Room hiện ra. Hồ sơ khách tiếp tục ở `study_planner.db`; mỗi UID Firebase có database cục bộ riêng. Đăng nhập lần đầu không chuyển hoặc tải dữ liệu khách lên máy chủ. Đăng xuất không xóa database khách/tài khoản; lịch thông báo và WorkManager của hồ sơ khác được hủy khi đổi hồ sơ.

## Backend và endpoint xác thực

Trong `server/.env`, đặt `GOOGLE_APPLICATION_CREDENTIALS` thành đường dẫn service-account JSON của đúng Firebase project. Có thể dùng đường dẫn đã nêu trong `.env.example`; file khóa phải ở ngoài repository. Khởi động backend như README. Khi credentials chưa được cấu hình, backend vẫn khởi động và `/health` báo `firebase_admin_initialized: false`; route cần xác thực trả `503` cùng hướng dẫn đặt biến. Xác thực không bị bỏ qua.

Gửi token do Firebase Android SDK cấp dưới `Authorization: Bearer <Firebase ID token>`. `GET /v1/me` chỉ trả `uid` lấy từ claims đã xác minh. Token thiếu/sai/hết hạn/thu hồi trả `401`; tài khoản bị vô hiệu hóa trả `403`. Hai route `/ai/task-breakdown` và `/ai/study-plan` cũng yêu cầu token, trừ chế độ khách demo loopback mô tả dưới đây.

## Kiểm thử bằng Firebase Authentication Emulator

Firebase CLI cần được cài và đăng nhập/khởi tạo theo hướng dẫn Firebase Local Emulator Suite. Repository có `firebase.json` cấu hình Auth Emulator ở cổng `9099`.

1. Dùng Firebase project ID đang có trong `app/google-services.json` và chạy từ thư mục gốc:

   ```sh
   firebase emulators:start --only auth --project YOUR_FIREBASE_PROJECT_ID
   ```

2. Build debug để Android Emulator kết nối Auth Emulator qua địa chỉ host `10.0.2.2`:

   ```sh
   ./gradlew :app:assembleDebug -PfirebaseAuthEmulatorHost=10.0.2.2 -PfirebaseAuthEmulatorPort=9099
   ```

   Emulator property chỉ được áp dụng cho build debug; release không có đường dẫn này.

3. Với backend đang chạy trên cùng máy, cấu hình môi trường server:

   ```sh
   export GOOGLE_APPLICATION_CREDENTIALS="$HOME/firebase-secrets/firebase-admin-key.json"
   export FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099
   export ALLOW_LOOPBACK_GUEST_AI=false
   ```

   Khởi động FastAPI sau khi đặt biến trên. Admin SDK chấp nhận token giả lập chỉ khi `FIREBASE_AUTH_EMULATOR_HOST` trỏ tới Auth Emulator. Biến này không được đặt ở production. Dùng service-account thuộc cùng Firebase project; không đưa file đó vào Git.

4. Mở app, chọn **Tài khoản**, đăng ký email thử trong Auth Emulator UI, đăng xuất, đăng nhập, thử sai mật khẩu và gửi email đặt lại. Emulator không gửi email thật; link đặt lại được ghi trong terminal của emulator. Tài khoản và token giả lập không chạm vào Auth production.
5. Khi app/backend cùng chạy trên máy local, kiểm tra token:

   ```sh
   curl -H "Authorization: Bearer FIREBASE_ID_TOKEN" http://127.0.0.1:8000/v1/me
   curl -i http://127.0.0.1:8000/v1/me
   ```

   Lệnh đầu phải trả UID của tài khoản thử; lệnh sau phải trả `401`. Không lưu token vào script, Git hay log.

Để demo AI trong chế độ khách, chỉ trên backend bind loopback, đặt `ALLOW_LOOPBACK_GUEST_AI=true`. Token vẫn bắt buộc khi request đến từ địa chỉ không phải loopback. Không dùng cờ này với backend public.

## HTTP debug và HTTPS release

Manifest debug cho phép cleartext để gọi backend local. Release đặt `usesCleartextTraffic=false`; Gradle từ chối URL release không dùng HTTPS. Cấu hình URL release bằng:

```sh
./gradlew :app:assembleRelease -PreleaseAiBaseUrl=https://your-api.example
```

Không đặt Firebase Admin service account, ID token, password hoặc OpenAI key vào `BuildConfig`, `google-services.json`, APK hay log.
