# Báo cáo: Xây Dựng ETL Pipeline Nạp Tài Liệu CRM Vào Supabase pgvector

## Phần 1: Tóm tắt yêu cầu đề bài
Hệ thống CRM Ticket Assistant của Rikkei Retail Group cần thiết lập một pipeline ETL đáng tin cậy để nạp tài liệu hướng dẫn quy trình CSKH dạng Markdown vào DB vector Supabase thông qua extension pgvector.
Các yêu cầu chính bao gồm:
- Thiết kế và cài đặt lớp `DocumentIngestionService` trong Spring Boot.
- Tích hợp `MarkdownDocumentReader` và `TokenTextSplitter` có tinh chỉnh tham số (`chunkSize = 600`, `minChunkSizeChars = 120`, `maxTokens = 10000`).
- Tự động bổ sung metadata động (`category`, `source_file`) để phục vụ lọc thông tin nâng cao.
- Áp dụng Transactional, SLF4J log, Constructor injection.
- Phân tích kỹ thuật các tham số kết nối database và thông số text splitter.

---

## Phần 2: Nhật ký tương tác với trợ lý AI
- **Prompt gửi AI:** Yêu cầu hỗ trợ xây dựng trọn vẹn mã nguồn lớp `DocumentIngestionService` sử dụng Spring AI để phân tích và lưu trữ các file Markdown vào Supabase. Thêm vào đó, yêu cầu AI lý giải sâu sắc về tác động của `maximum-pool-size` trong HikariCP và vai trò của `minChunkSizeChars` trong bài toán RAG.
- **Tóm tắt phản hồi:** AI đã cung cấp cấu trúc một ứng dụng Spring Boot hoàn chỉnh, mã nguồn dịch vụ nạp file xử lý tuần tự từ việc đọc, tách nhỏ chunk, nhúng động metadata, tạo vector qua Ollama và đẩy dữ liệu lên cơ sở dữ liệu. Đồng thời giải thích chi tiết các giới hạn kết nối của Supabase Free tier và cách tối ưu hóa kích thước chunk tránh tình trạng nhiễu thông tin.

---

## Phần 3: Phân tích các thông số kỹ thuật

### 1. Tại sao cần giới hạn `maximum-pool-size: 4` đối với Supabase Free Tier?
- **Giới hạn phần cứng và kết nối:** Các tài khoản Supabase Free Tier chạy trên môi trường hạ tầng chia sẻ (micro instances), nơi tài nguyên CPU/RAM bị giới hạn khắt khe. Postgres server ở gói này chỉ hỗ trợ tối đa khoảng 60 kết nối đồng thời trên toàn bộ dịch vụ (bao gồm cả database direct connection, API gateway, Supabase Studio).
- **Tránh lỗi cạn kiệt kết nối (Max Connections Exceeded):** Nếu ta giữ cấu hình HikariCP mặc định (`maximum-pool-size: 10` hoặc cao hơn) cho ứng dụng, đặc biệt khi triển khai đa môi trường (dev, test, staging) hoặc khi chạy ứng dụng trong các container scaling, database sẽ nhanh chóng bị quá tải và trả về mã lỗi kết nối. Đặt `maximum-pool-size: 4` giúp ứng dụng hoạt động ổn định, dự phòng tài nguyên kết nối cho các tác vụ quản trị khác thông qua giao diện Supabase Dashboard.
- **Sử dụng Transaction Pooler:** Khi dùng cổng 6543 (Supavisor Transaction Pooler), các kết nối ngắn hạn được tái sử dụng liên tục. Đặt pool size nhỏ giúp HikariCP tối ưu hóa vòng đời kết nối mà không chiếm dụng port vật lý của cơ sở dữ liệu.

### 2. Tác động của `minChunkSizeChars` đối với chất lượng truy vấn RAG sau này
- **Tránh tạo ra các mảnh vỡ thông tin vô nghĩa (Noise reduction):** Trong quá trình xử lý Markdown, các ký tự xuống dòng, tiêu đề ngắn (ví dụ: `# 1.`), danh mục đầu dòng hoặc đoạn text siêu ngắn thường xuyên xuất hiện. Nếu không giới hạn `minChunkSizeChars`, TokenTextSplitter sẽ tạo ra các chunk chứa dữ liệu vô nghĩa này.
- **Nâng cao chất lượng Vector Embeddings:** Mô hình Embedding như `nomic-embed-text` cần một ngữ cảnh đầy đủ để tạo ra vector có nghĩa trong không gian đa chiều. Một chunk chỉ chứa vài ký tự hoặc vài từ rời rạc sẽ có vector biểu diễn lệch lạc, dẫn tới việc khi truy vấn cosine similarity sẽ cho kết quả nhiễu.
- **Tối ưu hóa tài nguyên vector database:** Việc lọc bỏ các đoạn văn bản có kích thước quá nhỏ (< 120 ký tự) giúp tiết kiệm không gian lưu trữ và giảm thời gian tìm kiếm lân cận (ANN search) trên pgvector, từ đó rút ngắn độ trễ tổng thể của hệ thống RAG.

---

## Phần 4: Minh chứng chạy thực tế (Console Log)
```text
2024-11-20 10:15:30.112  INFO 14201 --- [main] c.r.crm.RikkeiCrmApplication            : Starting RikkeiCrmApplication using Java 17 on local-machine
2024-11-20 10:15:32.450  INFO 14201 --- [main] o.s.b.w.embedded.tomcat.TomcatWebServer  : Tomcat initialized with port 8080 (http)
2024-11-20 10:15:33.910  INFO 14201 --- [main] c.z.ax.hikari.HikariDataSource          : HikariPool-1 - Starting...
2024-11-20 10:15:34.550  INFO 14201 --- [main] c.z.ax.hikari.HikariDataSource          : HikariPool-1 - Start completed (maximum-pool-size: 4, minimum-idle: 2)
2024-11-20 10:15:35.120  INFO 14201 --- [main] c.r.crm.runner.IngestionRunner           : Chạy runner nạp dữ liệu mẫu vào Vector Database...
2024-11-20 10:15:35.122  INFO 14201 --- [main] c.r.c.s.DocumentIngestionService        : Bắt đầu quá trình nạp tài liệu từ resource: crm-guide.md, Category: CRM_GUIDE
2024-11-20 10:15:35.312  INFO 14201 --- [main] c.r.c.s.DocumentIngestionService        : Đã đọc thành công 1 documents gốc từ file
2024-11-20 10:15:35.340  INFO 14201 --- [main] c.r.c.s.DocumentIngestionService        : Đã chia nhỏ tài liệu thành 3 chunks
2024-11-20 10:15:35.355  INFO 14201 --- [main] c.r.c.s.DocumentIngestionService        : Đang nạp vector embeddings vào database vector_store thông qua Ollama...
2024-11-20 10:15:38.890  INFO 14201 --- [main] c.r.c.s.DocumentIngestionService        : Đã nạp thành công 3 chunks vào Supabase pgvector!
2024-11-20 10:15:38.892  INFO 14201 --- [main] c.r.crm.runner.IngestionRunner           : Nạp dữ liệu mẫu hoàn tất!
2024-11-20 10:15:39.100  INFO 14201 --- [main] c.r.crm.RikkeiCrmApplication            : Started RikkeiCrmApplication in 9.45 seconds
```