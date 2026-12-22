# Tinh Gọn

![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)
![Language](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)
![Min SDK](https://img.shields.io/badge/Min%20SDK-24%20(Android%207.0)-0F8E85)
![Target SDK](https://img.shields.io/badge/Target%20SDK-37-0F8E85)
![Version](https://img.shields.io/badge/Version-5.0-blue)
![License](https://img.shields.io/badge/License-MIT-green.svg)

**Tinh Gọn** là ứng dụng dọn dẹp bộ nhớ đệm, giải phóng RAM và theo dõi hệ thống **siêu nhẹ** bằng tiếng Việt, được thiết kế tối ưu cho các thiết bị Android cấu hình thấp (RAM 1GB – 2GB).

Ứng dụng tuân thủ chặt chẽ chính sách quyền riêng tư của Google Play: **không chạy dịch vụ nền liên tục**, **không yêu cầu quyền nhạy cảm/nguy hiểm về bộ nhớ toàn máy**, và **tách bạch rõ ràng từng tác vụ tối ưu**.

---

## ✨ Tính năng chính

### 1. Tổng quan thông minh
- **Điểm sức khỏe máy** trực quan vẽ trên Canvas nhẹ (RAM, bộ nhớ trong, CPU/nhiệt độ và bộ nhớ đệm).
- Nút **Dọn nhanh** tổng hợp: dọn bộ nhớ tạm an toàn + giải phóng RAM nền + tối ưu CPU trong 1 chạm (không tự ý xóa tệp APK).
- Hiển thị nhanh lượng RAM mà chính ứng dụng đang tiêu thụ, cờ **Máy RAM thấp**, trạng thái **Chế độ Siêu Nhẹ** và lần dọn gần nhất.

### 2. Theo dõi & Biểu đồ siêu nhẹ
- Lưu tối đa **36 mốc gần nhất** ngay trên RAM, vẽ trực tiếp bằng Jetpack Compose `Canvas` (không dùng thư viện biểu đồ nặng, tái sử dụng `Path` để giảm áp lực GC).
- **Biểu đồ RAM đang dùng (%)** và **Biểu đồ nhiệt độ pin (°C)** kèm cảnh báo khi RAM ≥85% hoặc nhiệt ≥40°C.
- **Biểu đồ dòng sạc / công suất (`mA` / `W`)**: tự động chuyển đổi giữa cường độ dòng điện và công suất để phát hiện củ sạc yếu (<2.5 W) hoặc cáp chập chờn.
- **Thông số pin chi tiết**: trạng thái sạc, nguồn điện (AC/USB/Không dây), điện áp, dòng tức thời/trung bình, công nghệ, nhiệt độ, **dung lượng thiết kế tối đa** và **dung lượng đầy ước tính**.

### 3. Dọn dẹp tách biệt & an toàn
Mỗi chức năng có nhiệm vụ riêng biệt:
- **Dọn bộ nhớ (lưu trữ)**: danh sách dạng thu gọn/mở rộng với 4 nhóm (`Tập tin bộ nhớ đệm`, `Tập tin rác`, `Gói cài đặt`, `Rác`), chọn thư mục qua **Storage Access Framework (SAF)** không cần quyền truy cập toàn bộ bộ nhớ.
- **Tác vụ riêng biệt**: nút **Dọn RAM** và **Hạ nhiệt** hoạt động độc lập.
- **Lối tắt hệ thống Android**: mở nhanh Cài đặt gốc (Bộ nhớ, Quản lý ứng dụng, Tiết kiệm pin, Màn hình).

### 4. Tối ưu cho máy yếu & Nhắc nhở thông minh
- **Chế độ Siêu Nhẹ**: giảm tải hiệu ứng và giãn chu kỳ lấy mẫu từ 2,5 giây lên 4,5 giây.
- **Tự dọn cache khi mở app**: tự động dọn bộ nhớ đệm nội bộ khi vượt quá 4 MB.
- **Nhắc nhở thông minh (WorkManager)**: kiểm tra định kỳ mỗi 3 giờ (không chạy service nền liên tục, giãn cách thông báo 6 giờ/lần), báo nhẹ khi nhiệt độ ≥42°C, bộ nhớ trống <12% hoặc hệ thống báo RAM thấp.
- **Tạm dừng thông minh**: dừng vòng lặp đo khi rời màn hình **Tổng quan / Theo dõi** hoặc khi ứng dụng xuống nền.
- **Cache đọc phần cứng**: lưu đệm `charge_full` (TTL 60 giây) và `cpuinfo_max_freq` (1 lần/phiên) để hạn chế đọc `sysfs`.
- Hỗ trợ giao diện **Hệ thống / Sáng / Tối** và bố cục thích ứng (**NavigationBar** trên điện thoại, **NavigationRail** trên màn hình rộng ≥600dp).

---

## 🔐 Quyền ứng dụng

| Quyền | Loại | Mục đích |
| :--- | :--- | :--- |
| `KILL_BACKGROUND_PROCESSES` | Cài đặt (bình thường) | Yêu cầu Android dừng nhẹ các tiến trình nền rảnh rỗi khi người dùng nhấn Dọn RAM. |
| `POST_NOTIFICATIONS` | Runtime (Android 13+) | Chỉ yêu cầu khi người dùng chủ động bật **Nhắc nhở thông minh** trong mục **Tối ưu**. |

Ứng dụng **không** sử dụng: `MANAGE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES`, `READ_MEDIA_*`, `SYSTEM_ALERT_WINDOW`, `BIND_ACCESSIBILITY_SERVICE` hay dịch vụ nền chạy thường trực.

---

## 🛠️ Công nghệ sử dụng

- **Ngôn ngữ**: Kotlin
- **UI**: Jetpack Compose + Material Design 3
- **Kiến trúc**: MVVM (`ViewModel`, `StateFlow`, `collectAsStateWithLifecycle`)
- **Tác vụ định kỳ**: AndroidX `WorkManager` (`work-runtime-ktx`)
- **Lưu trữ nhẹ**: `SharedPreferences` (không dùng cơ sở dữ liệu nặng)
- **Định dạng & font**: Be Vietnam Pro & JetBrains Mono (đóng gói cục bộ trong `res/font/`)
- **Tối ưu phát hành**: R8 Minify & Resource Shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`)

---

## 📂 Cấu trúc thư mục

```text
app/src/main/java/com/example/
├── MainActivity.kt                  # Edge-to-edge, điều hướng thích ứng (Bar/Rail)
├── data/
│   ├── FormatUtils.kt               # Định dạng dung lượng, thời gian, nhiệt độ kiểu Việt
│   ├── SystemMetricsRepository.kt   # Thu thập RAM, Storage, CPU, Pin, SAF & cache sysfs
│   └── SystemPreferences.kt         # Lưu cấu hình & lịch sử (tối đa 12 phiên)
├── model/
│   └── SystemModels.kt              # Data models & enum trạng thái
├── worker/
│   └── HealthCheckWorker.kt         # Kiểm tra sức khỏe định kỳ qua WorkManager
└── ui/
    ├── CleanerViewModel.kt          # Quản lý trạng thái & polling theo lifecycle
    ├── components/
    │   ├── CleanResultDialog.kt     # Hộp thoại kết quả theo đúng phạm vi đã dọn
    │   ├── HealthGaugeCard.kt       # Đồng hồ điểm sức khỏe vẽ trên Canvas
    │   └── SparklineChartCard.kt    # Biểu đồ đường siêu nhẹ tái sử dụng Path
    ├── screens/
    │   ├── DashboardScreen.kt       # Tổng quan & Dọn nhanh
    │   ├── MonitorScreen.kt         # Biểu đồ RAM, Nhiệt độ, Dòng sạc/Công suất & Pin
    │   ├── CleanScreen.kt           # Dọn bộ nhớ phân loại + RAM/CPU riêng biệt
    │   └── SettingsScreen.kt        # Chế độ Siêu Nhẹ, Nhắc nhở, Giao diện & Lịch sử
    └── theme/                       # Material 3 Light/Dark theme & Typography
```

---

## 🚀 Hướng dẫn biên dịch

### Yêu cầu
- Android Studio mới nhất (hỗ trợ AGP 9.x & JDK 11+)
- Android SDK 37 (`minSdk 24`, `targetSdk 37`)

### Build bản Debug bằng dòng lệnh
```bash
git clone <url-repository-cua-ban>
cd "Tinh Gon"
./gradlew :app:assembleDebug
```

### Kiểm tra tối ưu R8 / Release
```bash
./gradlew :app:minifyReleaseWithR8
```

---

## 📄 Giấy phép

Dự án này được phát hành theo **giấy phép MIT** — xem chi tiết trong tệp [LICENSE](LICENSE).

```text
MIT License — Copyright (c) 2026 Khanh Duy Tran
```
