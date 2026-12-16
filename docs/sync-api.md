# API đồng bộ cá nhân (P03–P05)

FastAPI là đường truy cập duy nhất tới dữ liệu cá nhân trên Firestore. Các route dưới đây lấy UID từ Firebase ID token đã xác minh; UID, `syncId` hay `baseVersion` trong body không thể đổi tài khoản đích. Android ghi dữ liệu tài khoản vào Room/outbox, rồi đồng bộ và khôi phục qua FastAPI theo P04–P05. App Android không dùng Firestore SDK. Phạm vi chỉ gồm dữ liệu cá nhân; không có nhóm hoặc thông báo server.

## Cấu hình và quyền

Tạo Cloud Firestore ở chế độ Production trong Firebase Console trước khi dùng dịch vụ thật. Quy tắc [firestore.rules](../firestore.rules) từ chối mọi thao tác đọc/ghi trực tiếp của client; backend dùng Admin SDK và vì vậy bỏ qua Security Rules. Không deploy rules tự động.

Service account của FastAPI phải thuộc đúng Firebase project. Dùng role IAM `Cloud Datastore User` (`roles/datastore.user`) để cấp quyền đọc/ghi dữ liệu Firestore; không dùng Owner, Editor hoặc Firebase Admin cho tác vụ đồng bộ. Role này cần gán ở project. Tài liệu role: [Firestore IAM roles](https://docs.cloud.google.com/iam/docs/roles-permissions/firestore). Giữ file service-account ngoài repository và đặt `GOOGLE_APPLICATION_CREDENTIALS` như hướng dẫn trong README. Bật Firestore API nếu project chưa bật.

Khi chạy local, `firebase.json` cấu hình Firestore Emulator ở cổng 8080. Test emulator dùng project ID `demo-study-sync`, credential giả không có quyền production và hai UID thử. Chạy tại thư mục gốc:

```sh
firebase emulators:exec --only firestore --project demo-study-sync \
  "env FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 GCLOUD_PROJECT=demo-study-sync server/.venv/bin/python -m unittest discover -s server -p 'test_sync_emulator.py' -v"
```

Firebase Admin SDK tự kết nối emulator khi `FIRESTORE_EMULATOR_HOST` được đặt. Không thêm `http://` vào giá trị biến này. Dùng project ID có tiền tố `demo-` để lệnh không thể trỏ nhầm vào resource Firebase thật. Xem [kết nối Admin SDK với Firestore Emulator](https://firebase.google.com/docs/emulator-suite/connect_firestore?hl=en).

## Dữ liệu và giới hạn

- Firestore lưu theo tài khoản tại `syncUsers/{uid}/subjects`, `syncUsers/{uid}/tasks` và `syncUsers/{uid}/operations`. UID được mã hóa an toàn khi tạo document path.
- `subjects` là các môn. `tasks` là một aggregate có phiên bản chung cho nhiệm vụ, các bước và kế hoạch. ID `Long` của Room không gửi lên server; `syncId` UUID là định danh ổn định.
- Nhiệm vụ lưu `subjectId`, tiêu đề, mô tả, `dueAtMillis` tùy chọn, ưu tiên 0–2, trạng thái `TODO`/`IN_PROGRESS`/`COMPLETED`, `reminderMinutes`, các bước có thứ tự và kế hoạch. Khi có bước, backend kiểm tra trạng thái được suy ra đúng từ tiến độ; khi không có bước, trạng thái hỗ trợ hoàn thành thủ công. `stepSyncId: null` được giữ cho mục kế hoạch lịch sử. `notifiedReminderKey`, quyền thông báo, token và thông tin thiết bị không được đồng bộ.
- Backend kiểm tra tiêu đề không rỗng, độ dài, ưu tiên, nhắc 1 giờ/24 giờ, UUID không trùng, vị trí bước không trùng, tiến độ khớp trạng thái, quan hệ kế hoạch–bước và quan hệ nhiệm vụ–môn. Một plan entry chỉ được trỏ tới một bước của chính aggregate đó.
- Push nhận 1–20 thao tác mỗi request. Một môn/tác vụ tối đa 750 KiB; pull trả snapshot đầy đủ tối đa 10 MiB. Server trả `413` khi vượt giới hạn, không cắt dữ liệu. Giới hạn 750 KiB thấp hơn trần 1 MiB của Firestore để còn chỗ cho metadata. [Giới hạn Firestore](https://firebase.google.com/docs/firestore/quotas).
- Pull không phân trang: mỗi lần trả toàn bộ môn, task và tombstone trong một Firestore read transaction nhất quán. Client yêu cầu đúng `schemaVersion` và đủ cả hai mảng `subjects`/`tasks`; mảng rỗng là snapshot hợp lệ của tài khoản chưa có dữ liệu, còn thiếu trường, quan hệ sai hoặc payload bị cắt thì bị từ chối trước khi ghi Room. App xác minh UUID, số lượng và quan hệ môn–nhiệm vụ–bước–kế hoạch, rồi áp dụng toàn snapshot trong một giao dịch trên database của UID. Nếu tải lỗi hoặc bị ngắt trước khi nhận đủ phản hồi, không có phần snapshot nào được áp dụng. Client chỉ xóa dữ liệu theo tombstone, không suy ra xóa từ lỗi hay một trang bị thiếu.
- Khôi phục không xóa trắng database. Các bản ghi được ghép theo UUID; ID Long và quan hệ Room được tạo/giữ cục bộ. Outbox chưa gửi, lỗi và xung đột được bảo toàn theo quy tắc P04. Nếu snapshot hợp lệ nhưng có 0 môn và 0 nhiệm vụ đang hoạt động, đó là tài khoản chưa có dữ liệu hiện hành trên máy chủ, không phải lỗi mạng. Thời điểm đồng bộ và hàng chờ hiển thị trong Tài khoản; nhắc việc được lên lịch lại trên thiết bị hiện tại, không nhập `notifiedReminderKey` hay lịch của máy cũ.

## Xác thực

Mọi route yêu cầu:

```http
Authorization: Bearer FIREBASE_ID_TOKEN
```

Thiếu/sai token trả `401`; Admin SDK chưa cấu hình trả `503`. Các route sync không nhận truy cập khách loopback.

## `POST /v1/sync/push`

Mỗi thao tác có UUID `operationId` sinh một lần ở máy gửi, `type`, UUID bản ghi `syncId`, `baseVersion` cuối cùng máy đã đọc và `content`. `baseVersion` của bản ghi mới là `0`. Server quản lý version, bắt đầu ở `1` và tăng đúng một lần cho mỗi thay đổi được áp dụng.

Ví dụ tạo môn:

```json
{
  "operations": [
    {
      "operationId": "8548b18e-66bd-4f31-a577-7c60604990b6",
      "type": "subject.upsert",
      "syncId": "95e3cbb4-4624-4df6-9ead-47b2cbc28b4c",
      "baseVersion": 0,
      "content": {
        "subjectName": "Lập trình Android",
        "colorHex": "#5146E5"
      }
    }
  ]
}
```

Ví dụ tạo task aggregate:

```json
{
  "operations": [
    {
      "operationId": "dfb2d772-b2db-4758-945b-117c20434c91",
      "type": "task.upsert",
      "syncId": "557e3a09-1d34-4ac9-a262-a5be83064f01",
      "baseVersion": 0,
      "content": {
        "subjectId": "95e3cbb4-4624-4df6-9ead-47b2cbc28b4c",
        "title": "Bài tập Room",
        "description": "Hoàn thành bài lớn",
        "dueAtMillis": 1797354000000,
        "priority": 2,
        "status": "TODO",
        "reminderMinutes": 1440,
        "steps": [
          {
            "syncId": "f1fb8fa4-a8f0-47de-b7cc-da8e74d6386d",
            "title": "Thiết kế schema",
            "position": 0,
            "isCompleted": false
          }
        ],
        "planEntries": [
          {
            "syncId": "76ef80df-dc4e-4668-bf15-09d9174d61db",
            "stepSyncId": "f1fb8fa4-a8f0-47de-b7cc-da8e74d6386d",
            "plannedStartMillis": 1797181200000,
            "plannedEndMillis": 1797267600000,
            "note": ""
          }
        ]
      }
    }
  ]
}
```

Các loại thao tác là `subject.upsert`, `subject.delete`, `task.upsert` và `task.delete`. Xóa môn gửi `content: {}`; xóa task gửi `content: {"subjectId":"..."}`. Mỗi thao tác chạy trong transaction riêng: thay entity và ghi receipt idempotency cùng commit. Nếu request có xung đột, các thao tác đã thành công vẫn được giữ và response `409` bao gồm `results` đã áp dụng cùng `conflicts`. Retry cả batch bằng cùng operation IDs là an toàn.

Thành công trả receipt:

```json
{
  "results": [
    {
      "operationId": "8548b18e-66bd-4f31-a577-7c60604990b6",
      "syncId": "95e3cbb4-4624-4df6-9ead-47b2cbc28b4c",
      "version": 1,
      "deleted": false,
      "replayed": false
    }
  ]
}
```

Server lưu fingerprint của operation ID cùng receipt. Gửi lại cùng ID và cùng nội dung trả cùng version với `replayed: true`; dùng lại ID cho nội dung khác trả `409 operation_id_reused`. Giữ operation IDs ổn định qua retry.

Nếu `baseVersion` đã cũ, trả `409` với version và snapshot hiện tại mà UID đó được phép xem:

```json
{
  "detail": {
    "code": "sync_conflict",
    "results": [],
    "conflicts": [
      {
        "operationId": "dfb2d772-b2db-4758-945b-117c20434c91",
        "code": "version_conflict",
        "message": "The record changed on another device. Pull the current version before retrying.",
        "currentVersion": 2,
        "current": {
          "syncId": "557e3a09-1d34-4ac9-a262-a5be83064f01",
          "subjectId": "95e3cbb4-4624-4df6-9ead-47b2cbc28b4c",
          "version": 2,
          "deleted": false,
          "content": {}
        }
      }
    ]
  }
}
```

Các mã conflict khác: `entity_deleted`, `parent_deleted`, `relationship_mismatch`, `operation_id_reused`. Khi môn đã bị xóa, task con được trả như tombstone với version hiện tại + 1; đây là giá trị dẫn xuất ổn định vì mọi ghi task có parent đã xóa đều bị từ chối. Tombstone môn/task là terminal: cùng UUID không thể được tạo lại. Xóa một entity chưa từng lên server vẫn tạo tombstone ở version 1, ngăn một create cũ đến muộn làm sống lại dữ liệu.

## `GET /v1/sync/pull`

Trả snapshot đầy đủ cho UID trong token, bao gồm môn/task đang hoạt động và tombstone:

```json
{
  "schemaVersion": 1,
  "subjects": [
    {
      "syncId": "95e3cbb4-4624-4df6-9ead-47b2cbc28b4c",
      "version": 1,
      "deleted": false,
      "content": { "subjectName": "Lập trình Android", "colorHex": "#5146E5" }
    }
  ],
  "tasks": []
}
```

Client dùng `version` mới nhất làm `baseVersion` cho lần sửa kế tiếp. Môn/task đã xóa có `deleted: true`, `content: null`; task có `subjectId` để xác định quan hệ. Không có cursor vì pull trả toàn bộ trạng thái nhất quán mỗi lần.

## Mã lỗi

| HTTP | Ý nghĩa | Hành động client |
| --- | --- | --- |
| `401` | Thiếu hoặc token không hợp lệ | Làm mới Firebase ID token theo P02; không gửi lại vô hạn. |
| `409` | Version xung đột, ID thao tác bị dùng lại, tombstone hoặc parent/relationship không còn hợp lệ | Giữ thao tác chưa áp dụng, pull trạng thái được phép xem và yêu cầu xử lý xung đột. Không tự ghi đè. |
| `413` | Aggregate hoặc snapshot vượt giới hạn | Giữ dữ liệu; báo lỗi rõ. Không cắt payload hoặc suy ra xóa. |
| `422` | Body sai schema hoặc quan hệ nội bộ sai | Sửa dữ liệu/phiên bản client trước khi retry. |
| `503` | Firebase Admin/Firestore chưa cấu hình hoặc tạm không sẵn sàng | Giữ thao tác; retry cùng `operationId` khi dịch vụ hoạt động. |

`/health` và hai route AI của P02 giữ nguyên. Sync API không gọi OpenAI. Firestore transactions kiểm tra version, quan hệ cha và receipt idempotency trong cùng commit. Client/server phải xử lý retry vì Firestore có thể thực thi lại callback transaction khi có ghi đồng thời; callback không có side effect ngoài transaction. [Transaction behavior](https://firebase.google.com/docs/firestore/manage-data/transactions).
