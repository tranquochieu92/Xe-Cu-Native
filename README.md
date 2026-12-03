# Salon Xe Cũ Native Android (Kotlin + Jetpack Compose)

Bộ mã nguồn ứng dụng Android thuần cho **Salon Xe Cũ (v2.3.5.5)** và workflow tự động biên dịch APK qua **GitHub Actions**.

## Cách dùng nhanh trên GitHub (không cần cài nặng máy)

1. Tạo một **Repository** mới trên GitHub (ví dụ: `salon-xe-cu-android`).
2. Giải nén tệp zip này, đẩy toàn bộ thư mục bên trong `SalonXeCu_Android_Native_v2.3.5.5` lên nhánh `main` của repository (bao gồm thư mục `.github/workflows/build-android-apk.yml`).
3. Vào tab **Actions** trên GitHub -> chọn workflow **Build Salon Xe Cu Android APK** -> bấm **Run workflow** (hoặc push code lên là tự chạy).
4. Khi chạy xong (dấu tích xanh), mở bản chạy đó -> kéo xuống phần **Artifacts** -> tải tệp `SalonXeCu-v2.3.5.5-debug-apk` về điện thoại Android và cài đặt.
