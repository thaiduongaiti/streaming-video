# 🎬 HLS Video Streaming Platform

Hệ thống demo upload và phát video theo mô hình streaming với Adaptive Bitrate Streaming (ABR). Hệ thống tự động chuyển đổi video sang 4 độ phân giải (1080p, 720p, 480p, 240p) sử dụng FFmpeg và phát qua giao thức HLS.

## 📋 Mục lục

- [Tính năng](#-tính-năng)
- [Công nghệ sử dụng](#-công-nghệ-sử-dụng)
- [Yêu cầu hệ thống](#-yêu-cầu-hệ-thống)
- [Cài đặt](#-cài-đặt)
- [Cấu hình](#-cấu-hình)
- [Chạy ứng dụng](#-chạy-ứng-dụng)
- [Cách sử dụng](#-cách-sử-dụng)
- [Cấu trúc thư mục](#-cấu-trúc-thư-mục)
- [API Endpoints](#-api-endpoints)
- [Cơ chế hoạt động](#-cơ-chế-hoạt-động)
- [Xử lý lỗi thường gặp](#-xử-lý-lỗi-thường-gặp)

## ✨ Tính năng

- ✅ **Upload video** qua giao diện web đẹp mắt, hiện đại
- ✅ **Tự động chuyển đổi** video sang 4 độ phân giải:
  - 1080p (1920x1080) @ 5000 kbps
  - 720p (1280x720) @ 3000 kbps
  - 480p (854x480) @ 1200 kbps
  - 240p (426x240) @ 600 kbps
- ✅ **HLS (HTTP Live Streaming)** với master playlist
- ✅ **Adaptive Bitrate Streaming** - tự động chuyển chất lượng theo băng thông
- ✅ **Xử lý bất đồng bộ** - không block server khi encoding
- ✅ **Real-time status tracking** - theo dõi tiến trình xử lý
- ✅ **Hỗ trợ mọi trình duyệt** - sử dụng hls.js cho Chrome/Firefox, native HLS cho Safari
- ✅ **Responsive design** - giao diện tương thích mobile

## 🛠 Công nghệ sử dụng

- **Spring Boot 3.x** - Framework Java
- **FFmpeg** - Xử lý và chuyển đổi video
- **Java 17+** - Ngôn ngữ lập trình

## 📦 Yêu cầu hệ thống

### Bắt buộc

1. **Java Development Kit (JDK) 17 trở lên**
   - Download: https://www.oracle.com/java/technologies/downloads/
   - Kiểm tra: `java -version`

2. **Maven 3.6+**
   - Download: https://maven.apache.org/download.cgi
   - Kiểm tra: `mvn -version`

3. **FFmpeg**
   - **Windows**: 
     - Download từ https://www.gyan.dev/ffmpeg/builds/
     - Giải nén và thêm vào PATH
     - Hoặc đặt đường dẫn trong `VideoController.java` (dòng 20)
   - **Linux**: `sudo apt install ffmpeg`
   - **macOS**: `brew install ffmpeg`
   - Kiểm tra: `ffmpeg -version`

### Khuyến nghị

- RAM: 4GB+ (8GB+ cho video lớn)
- CPU: Multi-core (encoding sử dụng nhiều CPU)
- Disk: 10GB+ dung lượng trống
- Network: Băng thông ổn định cho streaming

## 🚀 Cài đặt

### Bước 1: Clone hoặc tải project

```bash
# Nếu dùng Git
git clone <repository-url>
cd demo

# Hoặc giải nén file zip vào thư mục demo
```

### Bước 2: Cài đặt FFmpeg

#### Windows:

1. Tải FFmpeg từ: https://www.gyan.dev/ffmpeg/builds/
2. Chọn bản "ffmpeg-release-full.7z"
3. Giải nén vào `C:\ffmpeg`
4. Thêm `C:\ffmpeg\bin` vào biến môi trường PATH:
   - Mở "System Properties" → "Environment Variables"
   - Tìm biến "Path" trong "System variables"
   - Thêm đường dẫn `C:\ffmpeg\bin`
   - Khởi động lại terminal/IDE

**Hoặc** chỉnh sửa file `VideoController.java` dòng 20:

```java
private static final String FFMPEG = "C:\\ffmpeg\\bin\\ffmpeg.exe";
```

#### Linux:

```bash
sudo apt update
sudo apt install ffmpeg
```

#### macOS:

```bash
brew install ffmpeg
```

### Bước 3: Kiểm tra cài đặt

```bash
# Kiểm tra Java
java -version
# Kết quả mong đợi: java version "17.x.x" hoặc cao hơn

# Kiểm tra Maven
mvn -version
# Kết quả mong đợi: Apache Maven 3.x.x

# Kiểm tra FFmpeg
ffmpeg -version
# Kết quả mong đợi: ffmpeg version x.x.x
```

## ⚙️ Cấu hình

### File `application.properties`

```properties
# Port server
server.port=8080

# Cấu hình upload file lớn
spring.servlet.multipart.enabled=true
spring.servlet.multipart.max-file-size=2GB
spring.servlet.multipart.max-request-size=2GB

# Timeout cho upload/processing lâu
server.tomcat.connection-timeout=300000
server.tomcat.max-swallow-size=-1
```

### Tùy chỉnh độ phân giải

Mở file `VideoController.java`, tìm method `runFfmpegHls4Renditions()` (dòng 106):

```java
// Thay đổi độ phân giải
"[v1]scale=1920:1080[v1out];" +  // 1080p
"[v2]scale=1280:720[v2out];" +   // 720p
"[v3]scale=854:480[v3out];" +    // 480p
"[v4]scale=426:240[v4out]";      // 240p

// Thay đổi bitrate
cmd.add("-b:v:0"); cmd.add("5000k");  // 1080p
cmd.add("-b:v:1"); cmd.add("3000k");  // 720p
cmd.add("-b:v:2"); cmd.add("1200k");  // 480p
cmd.add("-b:v:3"); cmd.add("600k");   // 240p

// Thay đổi độ dài mỗi segment (mặc định 6 giây)
cmd.add("-hls_time"); cmd.add("6");
```

### Tùy chỉnh số worker threads

Trong method `init()` (dòng 38):

```java
// Tăng số worker threads nếu máy mạnh
executor = Executors.newFixedThreadPool(4); // Mặc định là 2
```

## 🎯 Chạy ứng dụng

### Cách 1: Sử dụng Maven (Khuyến nghị)

```bash
# Mở terminal tại thư mục project
cd d:\Springboot\demo

# Chạy ứng dụng
mvn spring-boot:run
```

### Cách 2: Build và chạy JAR

```bash
# Build project
mvn clean package

# Chạy file JAR
java -jar target/demo-0.0.1-SNAPSHOT.jar
```

### Cách 3: Chạy từ IDE (IntelliJ IDEA / Eclipse)

1. Mở project trong IDE
2. Tìm file `VideoDemoApplication.java`
3. Click chuột phải → Run 'VideoDemoApplication'

### Kiểm tra server đã chạy

Mở trình duyệt và truy cập: **http://localhost:8080**

Bạn sẽ thấy giao diện upload video.

## 📖 Cách sử dụng

### Upload và phát video

1. **Mở trình duyệt**: Truy cập http://localhost:8080

2. **Nhập tên video**: Điền tên mô tả cho video (ví dụ: "demo-video")

3. **Chọn file video**: 
   - Click vào vùng "Click để chọn video"
   - Chọn file video từ máy tính (hỗ trợ: MP4, AVI, MOV, MKV...)

4. **Bắt đầu upload**: 
   - Click nút "🚀 Bắt đầu Upload & Xử lý"
   - Theo dõi tiến trình trong phần Log

5. **Đợi xử lý**: 
   - Server sẽ upload file
   - FFmpeg tự động chuyển đổi sang 4 độ phân giải
   - Thời gian xử lý phụ thuộc vào kích thước video (1-5 phút cho video vài trăm MB)

6. **Xem video**: 
   - Video sẽ tự động phát khi hoàn tất
   - Hệ thống tự động chọn chất lượng phù hợp với băng thông
   - Bạn có thể thấy chất lượng hiện tại trong status bar

### Kiểm tra chất lượng video

- Trong phần **Status**, bạn sẽ thấy độ phân giải đang phát (ví dụ: "1080p - 5000 kbps")
- Hệ thống tự động chuyển đổi chất lượng khi băng thông thay đổi
- Kiểm tra Log để xem tất cả các chất lượng có sẵn

## 📁 Cấu trúc thư mục

```
demo/
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── com/example/demo/
│   │   │       ├── VideoDemoApplication.java    # Main application
│   │   │       └── VideoController.java         # REST API controller
│   │   └── resources/
│   │       ├── application.properties           # Cấu hình Spring Boot
│   │       └── static/
│   │           └── index.html                   # Giao diện web
│   └── test/
├── pom.xml                                      # Maven dependencies
└── README.md                                    # File này

## 📁 Thư mục lưu trữ video (Ngoài project - Ổ D)

Video được lưu tại **D:/VideoData/** (tự động tạo khi chạy):
- **D:/VideoData/originals/** - Video gốc đã upload
- **D:/VideoData/hls/** - Video HLS đã xử lý
│       └── {videoId}/
│           ├── master.m3u8                      # Master playlist
│           ├── stream_0/                        # 1080p
│           │   ├── index.m3u8
│           │   ├── data000.ts
│           │   ├── data001.ts
│           │   └── ...
│           ├── stream_1/                        # 720p
│           ├── stream_2/                        # 480p
│           └── stream_3/                        # 240p
```

### Giải thích cấu trúc HLS

- **master.m3u8**: Playlist chính, chứa danh sách các chất lượng
- **stream_X/index.m3u8**: Playlist cho từng chất lượng
- **data*.ts**: Các segment video (mỗi segment ~6 giây)

## 🔌 API Endpoints

### 1. Upload Video

**POST** `/api/upload`

Upload video và bắt đầu xử lý.

**Request:**
- Content-Type: `multipart/form-data`
- Parameters:
  - `name` (string): Tên video
  - `file` (file): File video

**Response:**
```json
{
  "videoId": "demo-video_abc12345",
  "status": "PROCESSING"
}
```

**Ví dụ curl:**
```bash
curl -X POST http://localhost:8080/api/upload \
  -F "name=test-video" \
  -F "file=@video.mp4"
```

### 2. Kiểm tra trạng thái

**GET** `/api/status/{videoId}`

Kiểm tra trạng thái xử lý video.

**Response khi đang xử lý:**
```json
{
  "videoId": "demo-video_abc12345",
  "status": "PROCESSING"
}
```

**Response khi hoàn tất:**
```json
{
  "videoId": "demo-video_abc12345",
  "status": "READY",
  "masterUrl": "/hls/demo-video_abc12345/master.m3u8"
}
```

**Response khi lỗi:**
```json
{
  "videoId": "demo-video_abc12345",
  "status": "FAILED",
  "error": "FFmpeg failed, exit=1"
}
```

### 3. Serve HLS files

**GET** `/hls/{videoId}/{path}`

Phục vụ các file HLS (master.m3u8, index.m3u8, *.ts)

**Ví dụ:**
- `/hls/demo-video_abc12345/master.m3u8` - Master playlist
- `/hls/demo-video_abc12345/stream_0/index.m3u8` - Playlist 1080p
- `/hls/demo-video_abc12345/stream_0/data000.ts` - Segment video

## ⚙️ Cơ chế hoạt động

### 1. Upload Flow

```
Client                    Server                    FFmpeg
  |                         |                          |
  |------ Upload video ---->|                          |
  |                         |                          |
  |<---- videoId + PROCESSING|                         |
  |                         |                          |
  |                         |--- Save to originals --->|
  |                         |                          |
  |                         |--- Submit async task --->|
  |                         |                          |
  |--- Poll status -------->|                          |
  |<--- PROCESSING ---------|                          |
  |                         |                          |
  |                         |                    [Converting]
  |                         |                          |
  |--- Poll status -------->|                          |
  |<--- PROCESSING ---------|                          |
  |                         |                          |
  |                         |<--- Done (4 renditions)--|
  |                         |                          |
  |--- Poll status -------->|                          |
  |<--- READY + masterUrl --|                          |
  |                         |                          |
  |--- Request master.m3u8->|                          |
  |<--- master.m3u8 --------|                          |
  |                         |                          |
  |--- Request segments --->|                          |
  |<--- *.ts files ---------|                          |
  |                         |                          |
  [Playing video]
```

### 2. FFmpeg Command

Lệnh FFmpeg được sử dụng (tương đương):

```bash
ffmpeg -y -i input.mp4 \
  -filter_complex "[0:v]split=4[v1][v2][v3][v4]; \
                   [v1]scale=1920:1080[v1out]; \
                   [v2]scale=1280:720[v2out]; \
                   [v3]scale=854:480[v3out]; \
                   [v4]scale=426:240[v4out]" \
  -map "[v1out]" -map "0:a?" \
  -map "[v2out]" -map "0:a?" \
  -map "[v3out]" -map "0:a?" \
  -map "[v4out]" -map "0:a?" \
  -c:v libx264 -c:a aac \
  -b:v:0 5000k -b:v:1 3000k -b:v:2 1200k -b:v:3 600k \
  -var_stream_map "v:0,a:0 v:1,a:1 v:2,a:2 v:3,a:3" \
  -master_pl_name master.m3u8 \
  -f hls -hls_time 6 -hls_playlist_type vod \
  -hls_segment_filename "stream_%v/data%03d.ts" \
  "stream_%v/index.m3u8"
```

**Giải thích:**
- `split=4`: Chia video thành 4 stream
- `scale=WxH`: Thay đổi độ phân giải
- `-map`: Map video và audio streams
- `-c:v libx264`: Codec video H.264
- `-c:a aac`: Codec audio AAC
- `-b:v:X`: Bitrate cho từng stream
- `-var_stream_map`: Map các stream vào variant
- `-hls_time 6`: Mỗi segment dài 6 giây
- `-hls_playlist_type vod`: Video on demand (không phải live)

### 3. HLS Adaptive Bitrate Streaming

```
Client bandwidth detection
         |
         v
    [High bandwidth]  --> Select 1080p stream
         |
    [Medium bandwidth] --> Select 720p stream
         |
    [Low bandwidth]   --> Select 480p/240p stream
         |
         v
    Download segments (.ts files)
         |
         v
    Play video smoothly
```

**hls.js** tự động:
- Đo băng thông của client
- Chọn chất lượng phù hợp
- Chuyển đổi giữa các chất lượng mượt mà
- Buffer segments để tránh giật lag

## 🐛 Xử lý lỗi thường gặp

### 1. Lỗi 404 khi upload

**Triệu chứng:**
```
ERROR: Error: Upload failed: 404
```

**Nguyên nhân:**
- Package name không khớp với cấu trúc thư mục
- Controller không được Spring Boot scan

**Giải pháp:**
- Kiểm tra `package` trong `VideoController.java` phải là `com.example.demo`
- Kiểm tra `@RestController` annotation có đúng không
- Restart server

### 2. FFmpeg not found

**Triệu chứng:**
```
java.io.IOException: Cannot run program "ffmpeg"
```

**Giải pháp:**
- **Windows**: Thêm FFmpeg vào PATH hoặc set đường dẫn tuyệt đối trong code
- **Linux/Mac**: Cài đặt FFmpeg: `sudo apt install ffmpeg` hoặc `brew install ffmpeg`
- Kiểm tra: `ffmpeg -version`

### 3. File quá lớn (413 Payload Too Large)

**Triệu chứng:**
```
413 Payload Too Large
```

**Giải pháp:**
Tăng giới hạn trong `application.properties`:
```properties
spring.servlet.multipart.max-file-size=5GB
spring.servlet.multipart.max-request-size=5GB
```

### 4. Timeout khi upload

**Triệu chứng:**
- Upload bị ngắt giữa chừng
- Connection reset

**Giải pháp:**
Tăng timeout trong `application.properties`:
```properties
server.tomcat.connection-timeout=600000
spring.servlet.multipart.file-size-threshold=10MB
```

### 5. Video không phát (HLS error)

**Triệu chứng:**
- Console log: "HLS ERROR"
- Video player không load

**Giải pháp:**
- Kiểm tra Console log trong browser (F12)
- Kiểm tra file master.m3u8 có tồn tại không: `D:/VideoData/hls/{videoId}/master.m3u8`
- Kiểm tra CORS headers (đã có trong code)
- Thử video khác để xác định lỗi ở file hay hệ thống

### 6. FFmpeg encoding failed

**Triệu chứng:**
```
Status: FAILED
error: "FFmpeg failed, exit=1"
```

**Giải pháp:**
- Kiểm tra log server để xem chi tiết lỗi FFmpeg
- Video input có thể bị corrupt
- Codec không được hỗ trợ
- Thử video khác (MP4 với H.264 thường ổn nhất)

### 7. Port 8080 đã được sử dụng

**Triệu chứng:**
```
Port 8080 was already in use
```

**Giải pháp:**
- Đổi port trong `application.properties`: `server.port=8081`
- Hoặc kill process đang dùng port 8080:
  - Windows: `netstat -ano | findstr :8080` → `taskkill /PID <PID> /F`
  - Linux/Mac: `lsof -ti:8080 | xargs kill -9`

### 8. Out of Memory khi xử lý video lớn

**Triệu chứng:**
```
java.lang.OutOfMemoryError: Java heap space
```

**Giải pháp:**
Tăng heap size khi chạy:
```bash
java -Xmx4G -jar target/demo-0.0.1-SNAPSHOT.jar
```

Hoặc với Maven:
```bash
export MAVEN_OPTS="-Xmx4G"
mvn spring-boot:run
```

## 📊 Performance Tips

### Tối ưu encoding speed

Trong `VideoController.java`, thêm preset vào FFmpeg command:

```java
cmd.add("-preset"); cmd.add("faster");  // faster, fast, medium, slow, slower
```

Trade-off:
- `ultrafast`, `faster`: Nhanh nhưng file lớn hơn
- `medium`: Cân bằng (mặc định)
- `slow`, `slower`: Chậm nhưng file nhỏ hơn, chất lượng tốt hơn

### Giảm số độ phân giải

Nếu không cần 4 độ phân giải, có thể giảm xuống 2-3 để xử lý nhanh hơn.

### Sử dụng hardware encoding

Nếu có GPU hỗ trợ:

```java
// NVIDIA
cmd.add("-c:v"); cmd.add("h264_nvenc");

// Intel Quick Sync
cmd.add("-c:v"); cmd.add("h264_qsv");

// AMD
cmd.add("-c:v"); cmd.add("h264_amf");
```

## 🔒 Security Notes

⚠️ **Lưu ý**: Đây là demo project, KHÔNG dùng trực tiếp cho production!

Cần bổ sung cho production:
- ✅ Authentication/Authorization
- ✅ Input validation (file type, size, malicious content)
- ✅ Rate limiting
- ✅ Lưu metadata vào database thay vì in-memory
- ✅ CDN cho serving HLS files
- ✅ Cleanup old files
- ✅ Virus scanning cho uploaded files
- ✅ HTTPS

## 📚 Tài liệu tham khảo

- [HLS Specification](https://datatracker.ietf.org/doc/html/rfc8216)
- [FFmpeg Documentation](https://ffmpeg.org/documentation.html)
- [hls.js Documentation](https://github.com/video-dev/hls.js/)
- [Spring Boot Documentation](https://spring.io/projects/spring-boot)
- [Adaptive Bitrate Streaming](https://en.wikipedia.org/wiki/Adaptive_bitrate_streaming)

## 🤝 Hỗ trợ

Nếu gặp vấn đề:
1. Kiểm tra phần [Xử lý lỗi thường gặp](#-xử-lý-lỗi-thường-gặp)
2. Xem log trong terminal và browser console (F12)
3. Kiểm tra FFmpeg có hoạt động: `ffmpeg -version`
4. Thử với video khác (file MP4 nhỏ ~50MB để test)

## 📝 License

Demo project for educational purposes.

---

**Chúc bạn thành công! 🚀**

Nếu có câu hỏi, hãy kiểm tra log và error messages cẩn thận - chúng thường chứa đủ thông tin để debug!
