package com.example.demo;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.*;

@RestController
public class VideoController {

    // Nếu Windows không có ffmpeg trong PATH → set path ffmpeg.exe
    // ví dụ: "C:\\ffmpeg\\bin\\ffmpeg.exe"
    private static final String FFMPEG = "ffmpeg";

    // Lưu video ở ổ D (ngoài project) để tránh IntelliJ index lag
    private static final Path DATA_DIR = Paths.get("D:/VideoData");
    private static final Path ORIGINALS_DIR = DATA_DIR.resolve("originals");
    private static final Path HLS_DIR = DATA_DIR.resolve("hls");

    // Lưu trạng thái in-memory cho demo (production: DB)
    private final ConcurrentHashMap<String, JobStatus> statusMap = new ConcurrentHashMap<>();

    // Chạy FFmpeg async
    private ExecutorService executor;

    /**
     * Khởi tạo thư mục và thread pool khi application khởi động
     */
    @PostConstruct
    public void init() throws IOException {
        Files.createDirectories(ORIGINALS_DIR);
        Files.createDirectories(HLS_DIR);

        // 2 worker threads (tùy máy bạn chỉnh)
        executor = Executors.newFixedThreadPool(2);
    }

    /**
     * API upload video: nhận file từ client, lưu vào originals, 
     * sau đó submit task async để chuyển đổi sang HLS với 4 độ phân giải
     */
    @PostMapping("/api/upload")
    public ResponseEntity<Map<String, Object>> upload(
            @RequestParam("name") String videoName,
            @RequestParam("file") MultipartFile file
    ) throws IOException {

        System.out.println(">>> Upload called");
        System.out.println(">>> name = " + videoName);
        System.out.println(">>> file = " + file.getOriginalFilename());
        System.out.println(">>> size = " + file.getSize());

        // Kiểm tra file có rỗng không
        if (file.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "File không được để trống"));
        }

        // Tạo videoId duy nhất từ tên + UUID ngắn
        String slug = slugify(videoName);
        String videoId = slug + "_" + shortId();

        // Lưu file gốc vào thư mục originals
        String originalFileName = file.getOriginalFilename();
        String extension = "";
        if (originalFileName != null && originalFileName.contains(".")) {
            extension = originalFileName.substring(originalFileName.lastIndexOf("."));
        }
        Path originalPath = ORIGINALS_DIR.resolve(videoId + extension);
        file.transferTo(originalPath);

        System.out.println(">>> Saved to: " + originalPath);

        // Đánh dấu trạng thái là PROCESSING
        statusMap.put(videoId, JobStatus.processing(0, "Bắt đầu xử lý..."));

        // Submit task async để chuyển đổi video (encode từng độ phân giải một)
        String finalVideoId = videoId;
        executor.submit(() -> {
            try {
                System.out.println(">>> Bắt đầu xử lý video: " + finalVideoId);

                // Tạo thư mục output cho HLS
                Path hlsOut = HLS_DIR.resolve(finalVideoId);
                Files.createDirectories(hlsOut);

                // Tạo 4 thư mục con cho 4 độ phân giải
                for (int i = 0; i < 4; i++) {
                    Files.createDirectories(hlsOut.resolve("stream_" + i));
                }

                // ===== ENCODE 2 ĐỘ PHÂN GIẢI MỘT LẦN (tối ưu CPU ~70-80%) =====
                
                // Bước 1: Encode 480p và 240p cùng lúc (nhanh nhất, CPU ~70-80%)
                statusMap.put(finalVideoId, JobStatus.processing(0, "Đang encode 480p & 240p (1/2)"));
                runFfmpegSingleRendition(originalPath, hlsOut, 2, 3); // stream_2 (480p) và stream_3 (240p)
                
                // Tạo master playlist tạm với 2 độ phân giải - user có thể xem ngay
                createMasterPlaylist(hlsOut, 2, 3);
                String masterUrl = "/hls/" + finalVideoId + "/master.m3u8";
                statusMap.put(finalVideoId, JobStatus.partialReady(masterUrl, 2, "480p & 240p sẵn sàng - Xem ngay!"));
                System.out.println(">>> [1/2] Hoàn thành 480p & 240p, có thể xem được!");

                // Bước 2: Encode 720p và 1080p cùng lúc (CPU ~70-80%)
                statusMap.put(finalVideoId, JobStatus.processing(2, "Đang encode 720p & 1080p (2/2)"));
                runFfmpegSingleRendition(originalPath, hlsOut, 0, 1); // stream_0 (1080p) và stream_1 (720p)
                
                // Tạo master playlist đầy đủ với 4 độ phân giải
                createMasterPlaylist(hlsOut, 0, 1, 2, 3);
                statusMap.put(finalVideoId, JobStatus.ready(masterUrl));
                System.out.println(">>> [2/2] Hoàn thành tất cả! 1080p, 720p, 480p, 240p");

            } catch (Exception e) {
                e.printStackTrace();
                statusMap.put(finalVideoId, JobStatus.failed(e.getMessage()));
                System.err.println(">>> Lỗi xử lý video: " + finalVideoId + " - " + e.getMessage());
            }
        });

        return ResponseEntity.ok(Map.of(
                "videoId", videoId,
                "status", "PROCESSING"
        ));
    }


    /**
     * Kiểm tra trạng thái xử lý video
     */
    @GetMapping("/api/status/{videoId}")
    public ResponseEntity<Map<String, Object>> status(@PathVariable String videoId) {
        JobStatus st = statusMap.get(videoId);
        if (st == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("status", "NOT_FOUND"));
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("videoId", videoId);
        resp.put("status", st.state);
        resp.put("completedRenditions", st.completedRenditions);
        if (st.progress != null) resp.put("progress", st.progress);
        if (st.masterUrl != null) resp.put("masterUrl", st.masterUrl);
        if (st.error != null) resp.put("error", st.error);
        return ResponseEntity.ok(resp);
    }

    /**
     * Lấy danh sách tất cả video đã upload
     */
    @GetMapping("/api/videos")
    public ResponseEntity<List<Map<String, Object>>> listVideos() throws IOException {
        List<Map<String, Object>> videos = new ArrayList<>();
        
        if (!Files.exists(HLS_DIR)) {
            return ResponseEntity.ok(videos);
        }
        
        // Scan thư mục hls để lấy danh sách video
        try (var stream = Files.list(HLS_DIR)) {
            stream.filter(Files::isDirectory)
                  .forEach(videoDir -> {
                      try {
                          String videoId = videoDir.getFileName().toString();
                          Path masterFile = videoDir.resolve("master.m3u8");
                          
                          if (Files.exists(masterFile)) {
                              Map<String, Object> info = new LinkedHashMap<>();
                              info.put("videoId", videoId);
                              info.put("masterUrl", "/hls/" + videoId + "/master.m3u8");
                              
                              // Đếm số độ phân giải có sẵn
                              List<String> qualities = new ArrayList<>();
                              for (int i = 0; i < 4; i++) {
                                  Path streamDir = videoDir.resolve("stream_" + i);
                                  Path indexFile = streamDir.resolve("index.m3u8");
                                  if (Files.exists(indexFile)) {
                                      String quality = switch(i) {
                                          case 0 -> "1080p";
                                          case 1 -> "720p";
                                          case 2 -> "480p";
                                          case 3 -> "240p";
                                          default -> i + "p";
                                      };
                                      qualities.add(quality);
                                  }
                              }
                              info.put("qualities", qualities);
                              
                              // Thời gian tạo file
                              info.put("createdAt", Files.getLastModifiedTime(masterFile).toMillis());
                              
                              // Kiểm tra status hiện tại
                              JobStatus st = statusMap.get(videoId);
                              if (st != null) {
                                  info.put("status", st.state);
                                  info.put("progress", st.progress);
                              } else {
                                  info.put("status", "READY");
                              }
                              
                              videos.add(info);
                          }
                      } catch (IOException e) {
                          System.err.println("Error reading video: " + e.getMessage());
                      }
                  });
        }
        
        // Sort theo thời gian mới nhất
        videos.sort((a, b) -> {
            long timeA = (long) a.getOrDefault("createdAt", 0L);
            long timeB = (long) b.getOrDefault("createdAt", 0L);
            return Long.compare(timeB, timeA);
        });
        
        return ResponseEntity.ok(videos);
    }

    /**
     * Xóa video
     */
    @DeleteMapping("/api/videos/{videoId}")
    public ResponseEntity<Map<String, String>> deleteVideo(@PathVariable String videoId) throws IOException {
        Path hlsDir = HLS_DIR.resolve(videoId);
        
        if (!Files.exists(hlsDir)) {
            return ResponseEntity.notFound().build();
        }
        
        // Xóa thư mục HLS
        deleteDirectory(hlsDir);
        
        // Xóa file gốc (tìm trong originals)
        try (var stream = Files.list(ORIGINALS_DIR)) {
            stream.filter(f -> f.getFileName().toString().startsWith(videoId))
                  .forEach(f -> {
                      try {
                          Files.delete(f);
                      } catch (IOException e) {
                          System.err.println("Error deleting original: " + e.getMessage());
                      }
                  });
        }
        
        // Xóa status khỏi map
        statusMap.remove(videoId);
        
        return ResponseEntity.ok(Map.of("message", "Video deleted successfully"));
    }

    /**
     * Xóa thư mục đệ quy
     */
    private static void deleteDirectory(Path directory) throws IOException {
        if (Files.exists(directory)) {
            try (var stream = Files.walk(directory)) {
                stream.sorted(Comparator.reverseOrder())
                      .forEach(path -> {
                          try {
                              Files.delete(path);
                          } catch (IOException e) {
                              System.err.println("Error deleting: " + path + " - " + e.getMessage());
                          }
                      });
            }
        }
    }

    /**
     * Serve HLS files: master.m3u8, stream_X/index.m3u8, stream_X/dataXXX.ts
     * Sử dụng wildcard ** để match nested paths
     */
    @GetMapping("/hls/{videoId}/**")
    public ResponseEntity<byte[]> serveHls(
            @PathVariable String videoId,
            HttpServletRequest request
    ) throws IOException {

        // Lấy path từ request URI (sau /hls/{videoId}/)
        String fullPath = request.getRequestURI();
        String prefix = "/hls/" + videoId + "/";
        String path = fullPath.substring(fullPath.indexOf(prefix) + prefix.length());
        
        System.out.println(">>> Serving HLS file: " + path);
        
        Path base = HLS_DIR.resolve(videoId);
        Path file = base.resolve(path).normalize();

        // Chặn path traversal
        if (!file.startsWith(base)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        if (!Files.exists(file) || Files.isDirectory(file)) return ResponseEntity.notFound().build();

        byte[] bytes = Files.readAllBytes(file);
        HttpHeaders headers = new HttpHeaders();

        if (path.endsWith(".m3u8")) {
            headers.setContentType(MediaType.parseMediaType("application/vnd.apple.mpegurl"));
        } else if (path.endsWith(".ts")) {
            headers.setContentType(MediaType.parseMediaType("video/mp2t"));
        } else {
            headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        }

        headers.add("Access-Control-Allow-Origin", "*");
        return new ResponseEntity<>(bytes, headers, HttpStatus.OK);
    }

    /**
     * Encode 1 hoặc nhiều độ phân giải cùng lúc
     * @param inputMp4 Video gốc
     * @param outDir Thư mục output
     * @param streamIndices Các index của stream cần encode (0=1080p, 1=720p, 2=480p, 3=240p)
     */
    private static void runFfmpegSingleRendition(Path inputMp4, Path outDir, int... streamIndices) 
            throws IOException, InterruptedException {
        
        // Cấu hình cho từng độ phân giải
        String[][] configs = {
            {"1920", "1080", "5000k", "5500k", "10000k"},  // 0: 1080p
            {"1280", "720",  "3000k", "3300k", "6000k"},   // 1: 720p
            {"854",  "480",  "1200k", "1300k", "2400k"},   // 2: 480p
            {"426",  "240",  "600k",  "650k",  "1200k"}    // 3: 240p
        };

        List<String> cmd = new ArrayList<>();
        cmd.add(FFMPEG);
        cmd.add("-y");
        
        // ===== TỐI ƯU CPU: Giới hạn threads CHẶT =====
        // Chỉ dùng 2 threads → CPU ~50-75% (KHÔNG vượt 80%)
        cmd.add("-threads"); cmd.add("2");
        
        cmd.add("-i"); cmd.add(inputMp4.toString());

        // Tạo filter complex cho các stream được chọn
        StringBuilder filterComplex = new StringBuilder();
        if (streamIndices.length > 1) {
            filterComplex.append("[0:v]split=").append(streamIndices.length);
            for (int i = 0; i < streamIndices.length; i++) {
                filterComplex.append("[v").append(i).append("]");
            }
            filterComplex.append(";");
        }
        
        for (int i = 0; i < streamIndices.length; i++) {
            int idx = streamIndices[i];
            String width = configs[idx][0];
            String height = configs[idx][1];
            
            if (streamIndices.length > 1) {
                filterComplex.append("[v").append(i).append("]scale=")
                    .append(width).append(":").append(height)
                    .append("[v").append(i).append("out];");
            } else {
                filterComplex.append("[0:v]scale=")
                    .append(width).append(":").append(height)
                    .append("[v0out]");
            }
        }
        
        cmd.add("-filter_complex"); cmd.add(filterComplex.toString());

        // Map video + audio
        for (int i = 0; i < streamIndices.length; i++) {
            cmd.add("-map"); cmd.add("[v" + i + "out]");
            cmd.add("-map"); cmd.add("0:a?");
        }

        // Encoding settings - TỐI ƯU CPU
        cmd.add("-c:v"); cmd.add("libx264");
        
        // Preset veryfast = nhanh hơn, CPU thấp hơn (~50-70% thay vì 80-100%)
        cmd.add("-preset"); cmd.add("veryfast");
        
        cmd.add("-tune"); cmd.add("zerolatency");
        cmd.add("-profile:v"); cmd.add("main");
        cmd.add("-level"); cmd.add("4.0");
        cmd.add("-c:a"); cmd.add("aac");
        cmd.add("-b:a"); cmd.add("128k");

        // Bitrate cho từng stream
        for (int i = 0; i < streamIndices.length; i++) {
            int idx = streamIndices[i];
            cmd.add("-b:v:" + i); cmd.add(configs[idx][2]);
            cmd.add("-maxrate:v:" + i); cmd.add(configs[idx][3]);
            cmd.add("-bufsize:v:" + i); cmd.add(configs[idx][4]);
        }

        // HLS settings - encode vào đúng thư mục stream_X
        cmd.add("-f"); cmd.add("hls");
        cmd.add("-hls_time"); cmd.add("6");
        cmd.add("-hls_playlist_type"); cmd.add("vod");
        
        // Segment filename pattern cho từng stream
        StringBuilder segmentPattern = new StringBuilder();
        StringBuilder varStreamMap = new StringBuilder();
        
        for (int i = 0; i < streamIndices.length; i++) {
            int idx = streamIndices[i];
            if (i > 0) varStreamMap.append(" ");
            varStreamMap.append("v:").append(i).append(",a:").append(i);
        }
        
        cmd.add("-var_stream_map"); cmd.add(varStreamMap.toString());
        
        // Segment filename
        String segPattern = outDir.resolve("stream_%v").resolve("data%03d.ts").toString();
        cmd.add("-hls_segment_filename"); cmd.add(segPattern);
        
        // Output file - sẽ tạo stream_0/index.m3u8, stream_1/index.m3u8, etc
        String outputPattern = outDir.resolve("stream_%v").resolve("index.m3u8").toString();
        cmd.add(outputPattern);

        System.out.println(">>> FFmpeg command: " + String.join(" ", cmd));

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process p = pb.start();

        // Log ffmpeg output
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                System.out.println("[ffmpeg] " + line);
            }
        }

        int exit = p.waitFor();
        if (exit != 0) throw new RuntimeException("FFmpeg failed, exit=" + exit);
        
        // ===== POST-PROCESSING: Rename thư mục về đúng stream index =====
        // FFmpeg tạo stream_0, stream_1, ... nhưng ta muốn stream_2, stream_3, ...
        for (int i = 0; i < streamIndices.length; i++) {
            int actualIdx = streamIndices[i]; // Index thật: 0,1,2,3
            int ffmpegIdx = i; // Index FFmpeg tạo: 0,1,...
            
            if (actualIdx != ffmpegIdx) {
                Path ffmpegDir = outDir.resolve("stream_" + ffmpegIdx);
                Path targetDir = outDir.resolve("stream_" + actualIdx);
                
                // Xóa thư mục target nếu tồn tại (rỗng)
                if (Files.exists(targetDir) && Files.isDirectory(targetDir)) {
                    try (var stream = Files.list(targetDir)) {
                        if (stream.findAny().isEmpty()) {
                            Files.delete(targetDir);
                        }
                    }
                }
                
                // Di chuyển thư mục FFmpeg tạo ra về vị trí đúng
                if (Files.exists(ffmpegDir)) {
                    Files.move(ffmpegDir, targetDir, StandardCopyOption.REPLACE_EXISTING);
                    System.out.println(">>> Renamed: stream_" + ffmpegIdx + " → stream_" + actualIdx);
                }
            }
        }
    }

    /**
     * Tạo master playlist cho các độ phân giải đã encode xong
     * @param outDir Thư mục output
     * @param streamIndices Các stream index đã sẵn sàng (0=1080p, 1=720p, 2=480p, 3=240p)
     */
    private static void createMasterPlaylist(Path outDir, int... streamIndices) throws IOException {
        // Thông tin cho từng độ phân giải
        String[][] configs = {
            {"1920", "1080", "5000000"},  // 0: 1080p, bandwidth
            {"1280", "720",  "3000000"},  // 1: 720p
            {"854",  "480",  "1200000"},  // 2: 480p
            {"426",  "240",  "600000"}    // 3: 240p
        };

        StringBuilder content = new StringBuilder();
        content.append("#EXTM3U\n");
        content.append("#EXT-X-VERSION:3\n\n");

        for (int idx : streamIndices) {
            String width = configs[idx][0];
            String height = configs[idx][1];
            String bandwidth = configs[idx][2];
            
            content.append("#EXT-X-STREAM-INF:BANDWIDTH=").append(bandwidth)
                   .append(",RESOLUTION=").append(width).append("x").append(height)
                   .append("\n");
            content.append("stream_").append(idx).append("/index.m3u8\n");
        }

        Path masterFile = outDir.resolve("master.m3u8");
        Files.writeString(masterFile, content.toString(), StandardCharsets.UTF_8);
        System.out.println(">>> Tạo master playlist: " + masterFile);
    }

    private static String slugify(String name) {
        if (name == null) return "video";
        String s = Normalizer.normalize(name.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        s = s.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return s.isEmpty() ? "video" : s;
    }

    private static String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static final class JobStatus {
        final String state;     // PROCESSING / READY / FAILED / PARTIAL_READY
        final String masterUrl; // khi READY hoặc PARTIAL_READY
        final String error;     // khi FAILED
        final int completedRenditions; // Số độ phân giải đã hoàn thành (0-4)
        final String progress; // Mô tả tiến trình: "Đang encode 720p (2/4)"

        private JobStatus(String state, String masterUrl, String error, int completedRenditions, String progress) {
            this.state = state;
            this.masterUrl = masterUrl;
            this.error = error;
            this.completedRenditions = completedRenditions;
            this.progress = progress;
        }

        static JobStatus processing(int completed, String progress) { 
            return new JobStatus("PROCESSING", null, null, completed, progress); 
        }
        static JobStatus partialReady(String masterUrl, int completed, String progress) { 
            return new JobStatus("PARTIAL_READY", masterUrl, null, completed, progress); 
        }
        static JobStatus ready(String masterUrl) { 
            return new JobStatus("READY", masterUrl, null, 4, "Hoàn thành 4/4"); 
        }
        static JobStatus failed(String error) { 
            return new JobStatus("FAILED", null, error, 0, null); 
        }
    }
}
