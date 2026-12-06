# 🎬 HB Cinema — Báo Cáo Kiến Trúc & Triển Khai Hệ Thống Điện Toán Đám Mây

> **Kiến trúc tổng quan (Decoupled Multi-Tier Architecture):**
> * **Lớp Mạng biên & Bảo mật (Edge Security / CDN / DNS):** `Cloudflare` (Origin Hiding, SSL Termination / Offloading, CDN Caching, WebSockets)
> * **Tầng Giao diện (Presentation Tier):** `VPS 2 (AWS EC2 Ubuntu + Nginx)` phục vụ bản build tĩnh ReactJS tại `https://hbcinema.fil.id.vn`
> * **Tầng Xử lý nghiệp vụ (Application Tier):** `VPS 1 (AWS EC2 Ubuntu + K3s Kubernetes)` điều phối container Spring Boot tại `https://api.fil.id.vn`
> * **Tầng Cơ sở dữ liệu (Data Tier):** `AWS RDS (MySQL)`
> * **Tự động hóa CI/CD (Monorepo):** `GitHub Actions` với 2 pipeline độc lập (`backend-deploy.yml` & `frontend-deploy.yml`) lọc theo đường dẫn (`paths` filter)

---

## 📐 Tổng Quan Kiến Trúc & Sơ Đồ Hệ Thống

Hệ thống **HB Cinema** được thiết kế theo mô hình **kiến trúc đa tầng tách rời (Decoupled Multi-Tier Architecture)** trên nền tảng điện toán đám mây, phân tách rõ ràng giữa lớp mạng biên (Edge Layer), tầng giao diện (Frontend), tầng xử lý nghiệp vụ (Backend) và tầng dữ liệu (Database). Cách tổ chức này cho phép từng thành phần vận hành, mở rộng (scaling), cập nhật và bảo trì hoàn toàn độc lập.

### Sơ đồ kiến trúc 3 lớp (ASCII)

```text
┌───────────────────────────────────────────────────────────────────────────┐
│                               NGƯỜI DÙNG (CLIENT)                         │
│     Truy cập Web: https://hbcinema.fil.id.vn  |  API: https://api.fil.id.vn│
└─────────────────────────────────────┬─────────────────────────────────────┘
                                      │ HTTPS (TLS 1.2 / 1.3)
                                      ▼
┌───────────────────────────────────────────────────────────────────────────┐
│                 LỚP MẠNG BIÊN & BẢO MẬT — CLOUDFLARE                      │
│  • Reverse Proxy & Origin Hiding (ẩn IP thật <VPS1_IP>, <VPS2_IP>)        │
│  • SSL Termination / Offloading (Always Use HTTPS miễn phí ở lớp biên)    │
│  • CDN Caching cho tài nguyên tĩnh & hỗ trợ WebSockets                    │
│  • DNS Routing:                                                           │
│      - hbcinema.fil.id.vn (A Record, Proxied) ──► <VPS2_IP>:80            │
│      - api.fil.id.vn      (A Record, Proxied) ──► <VPS1_IP>:80            │
└──────────────────┬──────────────────────────────────────┬─────────────────┘
                   │ HTTP (Port 80)                       │ HTTP (Port 80)
                   ▼                                      ▼
┌────────────────────────────────────┐   ┌──────────────────────────────────┐
│     TẦNG GIAO DIỆN — VPS 2         │   │  TẦNG XỬ LÝ NGHIỆP VỤ — VPS 1    │
│   AWS EC2 (Ubuntu Server + Nginx)  │   │  AWS EC2 (Ubuntu Server + K3s)   │
│   IP: <VPS2_IP>                    │   │  IP: <VPS1_IP>                   │
│                                    │   │                                  │
│  • Nginx Web Server (Port 80)      │   │  • K3s (Lightweight Kubernetes)  │
│  • Serve ReactJS Static Build      │   │  • Deployment: hb-cinema-backend │
│    tại /var/www/html/              │   │    (replicas: 1, Recreate, 512Mi)│
│  • SPA Routing (try_files)         │   │  • Port mapping: 80 → 8081       │
│  • Gọi API qua biến môi trường:    │   │  • Image: booooo226a/            │
│    REACT_APP_API_BASE_URL =        │   │           hb_cinema_backend      │
│    https://api.fil.id.vn/identity  │   │  • Secret: backend-env           │
└────────────────────────────────────┘   └─────────────────┬────────────────┘
                                                           │ JDBC / TCP 3306
                                                           ▼
                                         ┌──────────────────────────────────┐
                                         │   TẦNG CƠ SỞ DỮ LIỆU — AWS RDS   │
                                         │   MySQL 8.x (Managed Database)   │
                                         │   Endpoint: <RDS_ENDPOINT>       │
                                         └──────────────────────────────────┘
```

### Sơ đồ luồng hệ thống & CI/CD (Mermaid)

```mermaid
flowchart TD
    User["Người dùng (Browser)"] -->|"HTTPS (Web & REST API)"| CF["Cloudflare Edge Proxy\nDNS / CDN / SSL Offloading / Origin Hiding"]

    CF -->|"hbcinema.fil.id.vn (Port 80)"| VPS2["VPS 2 - AWS EC2 Ubuntu\nNginx Web Server (/var/www/html)\nReactJS Static Build"]
    CF -->|"api.fil.id.vn (Port 80)"| VPS1["VPS 1 - AWS EC2 Ubuntu\nK3s Kubernetes Cluster\nhb-cinema-backend (80 -> 8081)"]

    VPS1 -->|"JDBC / TCP 3306"| RDS[("AWS RDS MySQL\nhb_cinema_db")]
    VPS1 <-->|"Payment & Return URL\nhbcinema.fil.id.vn"| VNPay["Cổng thanh toán VNPay"]

    Dev["Developer (Git Push -> main)"] --> Repo["GitHub Monorepo\nBackend_Spring & FrontEnd_ReactJs"]
    Repo -->|"paths: Backend_Spring/**"| GHA_BE["GitHub Actions\nbackend-deploy.yml"]
    Repo -->|"paths: FrontEnd_ReactJs/**"| GHA_FE["GitHub Actions\nfrontend-deploy.yml"]

    GHA_BE -->|"Build & Push linux/amd64"| Hub["Docker Hub\nbooooo226a/hb_cinema_backend"]
    GHA_BE -->|"SSH + kubectl rollout restart"| VPS1
    Hub -->|"K3s Pull Image"| VPS1

    GHA_FE -->|"Node.js 20 Build + SCP"| VPS2
```

---

## PHẦN 1: CÀI ĐẶT TẦNG CƠ SỞ DỮ LIỆU — AWS RDS (MYSQL)

### 1.1 Khởi tạo RDS MySQL trên AWS Console
1. Truy cập **AWS Management Console** → dịch vụ **RDS** → chọn **Create database**.
2. Thiết lập các thông số chính:
   - **Engine:** MySQL (phiên bản 8.x)
   - **Template:** Free tier
   - **DB Instance Identifier:** `hb-cinema-db`
   - **Master Username:** `admin`
   - **Master Password:** `<DB_PASSWORD>` (lưu trữ bảo mật, không ghi cứng trong mã nguồn)
   - **Instance Class:** `db.t3.micro`
   - **Public Access:** `Yes` (phục vụ kết nối quản trị từ xa và kết nối từ VPS 1)
3. Sau khi trạng thái chuyển sang **Available**, lưu lại **Endpoint** (dạng `<RDS_ENDPOINT>`, ví dụ: `hb-cinema-db.<id>.<region>.rds.amazonaws.com`).

### 1.2 Cấu hình Security Group cho RDS
- Tại **Inbound rules** của Security Group gắn với RDS, chỉ cho phép lưu lượng TCP cổng **3306** từ địa chỉ IP của **VPS 1 (`<VPS1_IP>/32`)** (và IP máy quản trị khi cần bảo trì) nhằm giảm thiểu bề mặt tấn công.

### 1.3 Kết nối và khởi tạo Database
```bash
# Kết nối tới AWS RDS từ máy quản trị hoặc VPS 1
mysql -h <RDS_ENDPOINT> -u admin -p

# Khởi tạo cơ sở dữ liệu với bảng mã UTF-8 đầy đủ
CREATE DATABASE hb_cinema_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

---

## PHẦN 2: CÀI ĐẶT HẠ TẦNG AWS EC2 (VPS 1 BACKEND & VPS 2 FRONTEND)

Thay vì gộp chung hạ tầng trên một máy chủ đơn lẻ hay phụ thuộc nền tảng tĩnh bên thứ ba, hệ thống tách thành **2 máy chủ AWS EC2 độc lập** nhằm đạt chuẩn **Decoupled Architecture**:
* **VPS 1 (`<VPS1_IP>`):** Chạy cụm điều phối container **K3s (Lightweight Kubernetes)** cho tầng Backend Spring Boot.
* **VPS 2 (`<VPS2_IP>`):** Chạy **Nginx Web Server** phục vụ tầng Frontend ReactJS.

### 2.1 Khởi tạo 2 EC2 Instances
1. Truy cập **AWS Console** → **EC2** → **Launch Instance** và tạo lần lượt 2 máy chủ:
   - **Hệ điều hành (AMI):** Ubuntu Server 22.04 LTS
   - **Key pair:** Sử dụng chung hoặc tách riêng khóa SSH (`.pem`) bảo mật, lưu tại máy cục bộ.
   - **Security Group:**
     - **VPS 1 (Backend - K3s):** Mở cổng **22** (SSH), **80** (HTTP — nhận lưu lượng từ Cloudflare Edge Proxy ánh xạ tới `hostPort: 80` của Pod), **443** (HTTPS). Không cần mở trực tiếp cổng `8081` ra Internet công cộng.
     - **VPS 2 (Frontend - Nginx):** Mở cổng **22** (SSH), **80** (HTTP — nhận lưu lượng từ Cloudflare Edge Proxy tới Nginx), **443** (HTTPS).
2. Ghi nhận địa chỉ Public IPv4 của từng máy chủ: `<VPS1_IP>` và `<VPS2_IP>`.

### 2.2 Kết nối SSH vào VPS 1 và VPS 2
```bash
# Phân quyền chỉ đọc cho khóa riêng tư SSH (thực hiện 1 lần)
chmod 400 ~/Downloads/<key-pair>.pem

# SSH vào VPS 1 (Backend - K3s)
ssh -i ~/Downloads/<key-pair>.pem ubuntu@<VPS1_IP>

# SSH vào VPS 2 (Frontend - Nginx)
ssh -i ~/Downloads/<key-pair>.pem ubuntu@<VPS2_IP>
```

### 2.3 Cài đặt K3s (Lightweight Kubernetes) trên VPS 1
K3s là bản phân phối Kubernetes gọn nhẹ (chỉ gồm một tệp nhị phân, tối ưu RAM/CPU cho môi trường VPS đám mây), cung cấp đầy đủ cơ chế **Container Orchestration** như tự động phục hồi container (self-healing), quản lý bí mật tập trung (Kubernetes Secrets) và cập nhật không lỗi xung đột cổng.

```bash
# Cập nhật hệ điều hành trên VPS 1
sudo apt-get update && sudo apt-get upgrade -y

# Cài đặt K3s (tắt Traefik mặc định nếu ánh xạ trực tiếp hostPort: 80)
curl -sfL https://get.k3s.io | INSTALL_K3S_EXEC="--disable traefik" sh -

# Cấp quyền đọc kubeconfig cho user ubuntu (tùy chọn để chạy kubectl không cần sudo)
mkdir -p ~/.kube
sudo cp /etc/rancher/k3s/k3s.yaml ~/.kube/config
sudo chown ubuntu:ubuntu ~/.kube/config

# Kiểm tra trạng thái Node trong cụm K3s
kubectl get nodes
```

### 2.4 Quản lý biến môi trường nhạy cảm bằng Kubernetes Secret (`backend-env`)
Thay vì lưu trực tiếp thông tin nhạy cảm dạng file `.env` rời rạc như mô hình `docker-compose` cũ, toàn bộ thông tin cấu hình bảo mật được nạp tập trung vào **Kubernetes Secret** mang tên `backend-env` trong cụm K3s trên VPS 1:

```bash
kubectl create secret generic backend-env \
  --from-literal=DB_URL="jdbc:mysql://<RDS_ENDPOINT>:3306/hb_cinema_db" \
  --from-literal=DB_USERNAME="admin" \
  --from-literal=DB_PASSWORD="<DB_PASSWORD>" \
  --from-literal=JWT_SIGNER_KEY="<JWT_SIGNER_KEY>" \
  --from-literal=VNPAY_TMN_CODE="<VNPAY_TMN_CODE>" \
  --from-literal=VNPAY_SECRET_KEY="<VNPAY_SECRET_KEY>" \
  --from-literal=VNPAY_RETURN_URL="https://hbcinema.fil.id.vn/identity/payment/vn-pay-callback" \
  --from-literal=MAIL_HOST="smtp.gmail.com" \
  --from-literal=MAIL_PORT="587" \
  --from-literal=MAIL_USERNAME="<GMAIL_ADDRESS>" \
  --from-literal=MAIL_PASSWORD="<GMAIL_APP_PASSWORD>" \
  --from-literal=TZ="Asia/Ho_Chi_Minh" \
  --dry-run=client -o yaml | kubectl apply -f -
```

> **Lưu ý bảo mật:** Biến `VNPAY_RETURN_URL` được cấu hình đồng bộ tuyệt đối với tên miền Frontend chính thức `https://hbcinema.fil.id.vn/identity/payment/vn-pay-callback` (chi tiết phân tích tại Phần 8).

---

## PHẦN 3: BUILD & PUSH DOCKER IMAGE LÊN DOCKER HUB

### 3.1 Vai trò của Container Registry (Docker Hub)
Máy trạm phát triển (Apple Silicon ARM64) có kiến trúc tập lệnh khác với máy chủ AWS EC2 (x86_64 / AMD64). Do đó, mã nguồn Backend được đóng gói thành Docker Image chuẩn `linux/amd64` và lưu trữ trung gian tại **Docker Hub**, giúp cụm K3s trên VPS 1 có thể kéo (pull) bản dựng đồng nhất và tái lập nhanh chóng.

### 3.2 Build Image đa kiến trúc (Cross-Platform Build)
```bash
# Di chuyển vào thư mục Backend trong Monorepo
cd Backend_Spring

# Khởi tạo Docker Buildx builder (chỉ thực hiện lần đầu)
docker buildx create --use

# Build image chuẩn linux/amd64 và đẩy trực tiếp lên Docker Hub
docker buildx build \
  --platform linux/amd64 \
  -t booooo226a/hb_cinema_backend:latest \
  --push \
  .
```

> ⚠️ **Lưu ý kỹ thuật:** Bắt buộc chỉ định `--platform linux/amd64`. Nếu build nhầm kiến trúc ARM64, container khi chạy trên AWS EC2 sẽ dừng ngay với lỗi `exec /usr/bin/java: exec format error`.

### 3.3 Kiểm tra Image trên Docker Hub
Truy cập [hub.docker.com](https://hub.docker.com) → Repository `booooo226a/hb_cinema_backend` → xác nhận thẻ `latest` đã cập nhật digest mới nhất và kiến trúc `linux/amd64`.

---

## PHẦN 4: TRIỂN KHAI BACKEND TRÊN K3S KUBERNETES (VPS 1)

Hệ thống nâng cấp tầng Backend từ `docker-compose` đơn lẻ sang điều phối bằng **K3s (Lightweight Kubernetes)** với **Deployment** mang tên `hb-cinema-backend`.

### 4.1 Cấu hình Kubernetes Deployment (`hb-cinema-backend`)
Tệp manifest mô tả trạng thái mong muốn (Desired State) của dịch vụ Backend trên VPS 1:

```yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: hb-cinema-backend
  labels:
    app: hb-cinema-backend
spec:
  replicas: 1
  strategy:
    type: Recreate # Dừng Pod cũ trước khi tạo Pod mới để tránh xung đột hostPort 80
  selector:
    matchLabels:
      app: hb-cinema-backend
  template:
    metadata:
      labels:
        app: hb-cinema-backend
    spec:
      containers:
        - name: hb-cinema-backend
          image: booooo226a/hb_cinema_backend:latest
          imagePullPolicy: Always
          ports:
            - containerPort: 8081
              hostPort: 80 # Ánh xạ trực tiếp cổng 80 của VPS 1 vào cổng 8081 của Spring Boot
          envFrom:
            - secretRef:
                name: backend-env
          resources:
            limits:
              memory: "512Mi" # Giới hạn RAM tối đa chống tràn bộ nhớ (OOM) cho toàn node
```

**Phân tích các thiết kế kỹ thuật quan trọng:**
* **`replicas: 1` kết hợp `strategy: Recreate`:** Phù hợp với tài nguyên VPS và cơ chế `hostPort: 80`. Khi triển khai phiên bản mới, Kubernetes chủ động kết thúc Pod cũ (giải phóng cổng 80 và RAM) rồi mới khởi tạo Pod mới, tránh tình trạng treo ở trạng thái `Pending` do đụng cổng hoặc thiếu RAM.
* **`limits.memory: 512Mi`:** Đảm bảo container Spring Boot không chiếm dụng vượt ngưỡng bộ nhớ, bảo vệ sự ổn định của hệ điều hành và control plane K3s.
* **`containerPort: 8081` → `hostPort: 80`:** Cho phép Cloudflare Proxy giao tiếp trực tiếp qua chuẩn HTTP cổng 80 mà không cần mở cổng 8081 ra Internet hay cài thêm Reverse Proxy trung gian trên VPS 1.
* **`envFrom.secretRef: backend-env`:** Tách biệt hoàn toàn cấu hình nhạy cảm khỏi Docker image (tuân thủ nguyên tắc *Twelve-Factor App*).

### 4.2 Triển khai lần đầu và cập nhật phiên bản mới
```bash
# Áp dụng manifest Deployment lên cụm K3s
kubectl apply -f deployment.yaml

# Khi có Docker image mới trên Docker Hub: kéo image mới và khởi động lại Pod
sudo k3s crictl pull booooo226a/hb_cinema_backend:latest
kubectl rollout restart deployment/hb-cinema-backend

# Theo dõi tiến trình cập nhật cho đến khi Pod mới sẵn sàng
kubectl rollout status deployment/hb-cinema-backend
```

### 4.3 Các lệnh quản trị và giám sát K3s thường dùng
```bash
# Kiểm tra trạng thái Deployment và Pod
kubectl get deployments,pods -o wide

# Xem log thời gian thực của ứng dụng Spring Boot
kubectl logs -l app=hb-cinema-backend -f --tail=100

# Kiểm tra chi tiết sự kiện (hữu ích khi debug CrashLoopBackOff / OOMKilled)
kubectl describe deployment hb-cinema-backend
kubectl describe pod -l app=hb-cinema-backend

# Kiểm tra danh sách biến môi trường nạp từ Secret (không lộ ra log công khai)
kubectl get secret backend-env

# Dọn dẹp các image containerd cũ không còn sử dụng để tiết kiệm ổ đĩa
sudo k3s crictl rmi --prune
```

---

## PHẦN 5: LỚP MẠNG BIÊN & BẢO MẬT — CLOUDFLARE (EDGE PROXY / CDN / DNS)

### 5.1 Vai trò kiến trúc của Cloudflare ở lớp biên
Cloudflare được đặt làm **Edge Reverse Proxy** đứng trước đồng thời cả 2 máy chủ AWS EC2, cung cấp các năng lực cốt lõi của Điện toán đám mây hiện đại:
1. **Origin Hiding (Ẩn máy chủ gốc):** Toàn bộ lưu lượng từ người dùng chỉ nhìn thấy địa chỉ IP Anycast của mạng biên Cloudflare; IP thật `<VPS1_IP>` và `<VPS2_IP>` được ẩn hoàn toàn khỏi công chúng, hạn chế tấn công trực tiếp (Direct-to-Origin DDoS).
2. **SSL Termination / Offloading:** Cloudflare quản lý chứng chỉ số và thực hiện mã hóa/giải mã HTTPS tại các điểm hiện diện (Edge PoPs), đồng thời bật **Always Use HTTPS** để tự động chuyển hướng mọi truy cập HTTP sang HTTPS miễn phí, giảm tải xử lý mã hóa cho CPU của VPS.
3. **CDN Caching:** Lưu đệm (cache) tài nguyên tĩnh (JS, CSS, hình ảnh) của tầng Frontend gần vị trí địa lý người dùng để giảm độ trễ tải trang.
4. **Hỗ trợ sẵn WebSockets:** Đảm bảo khả năng mở rộng các tính năng thời gian thực (như đồng bộ trạng thái giữ ghế trực tiếp) trong tương lai mà không cần thay đổi hạ tầng mạng biên.

### 5.2 Cấu hình DNS phân giải 2 Subdomain độc lập
Tại **Cloudflare Dashboard** → chọn tên miền gốc `fil.id.vn` → **DNS** → **Records**, khai báo 2 bản ghi `A` độc lập đều bật trạng thái **Proxied** (đám mây cam):

| Type | Name | Content (Origin IP) | Proxy Status | Miền truy cập chính thức | Tầng đích |
| :--- | :--- | :--- | :---: | :--- | :--- |
| `A` | `hbcinema` | `<VPS2_IP>` | Proxied (Bật) | `https://hbcinema.fil.id.vn` | VPS 2 — Frontend (Nginx ReactJS) |
| `A` | `api` | `<VPS1_IP>` | Proxied (Bật) | `https://api.fil.id.vn` | VPS 1 — Backend (K3s Spring Boot) |

### 5.3 Thiết lập SSL/TLS Offloading & Always Use HTTPS
1. Vào **Cloudflare Dashboard** → **SSL/TLS** → **Overview**: chọn chế độ mã hóa phù hợp (`Flexible` khi VPS chỉ lắng nghe cổng HTTP 80, hoặc nâng cấp lên `Full (Strict)` nếu cài thêm Cloudflare Origin Certificate trên máy chủ gốc).
2. Vào **SSL/TLS** → **Edge Certificates**:
   - Bật **Always Use HTTPS** (ép toàn bộ kết nối HTTP tự chuyển hướng sang HTTPS).
   - Bật **Automatic HTTPS Rewrites**.
3. Vào **Network**: xác nhận tùy chọn **WebSockets** đang ở trạng thái bật (mặc định).

### 5.4 Luồng định tuyến thực tế qua lớp biên
```text
• Luồng giao diện:
  Người dùng → https://hbcinema.fil.id.vn (Cloudflare Edge SSL/CDN)
             → http://<VPS2_IP>:80 (VPS 2 - Nginx phục vụ /var/www/html/)

• Luồng API nghiệp vụ:
  Trình duyệt → https://api.fil.id.vn/identity/... (Cloudflare Edge SSL/Proxy)
              → http://<VPS1_IP>:80 (VPS 1 - K3s hostPort: 80 → containerPort: 8081)
```

---

## PHẦN 6: TRIỂN KHAI TẦNG GIAO DIỆN — VPS 2 (AWS EC2 UBUNTU + NGINX)

Tầng giao diện được vận hành hoàn toàn độc lập trên **VPS 2** sử dụng **Nginx** làm Web Server hiệu năng cao để phục vụ bản build tĩnh của ứng dụng **ReactJS**.

### 6.1 Cài đặt Nginx và chuẩn bị thư mục triển khai trên VPS 2
```bash
# Cập nhật hệ thống và cài đặt Nginx trên VPS 2
sudo apt-get update && sudo apt-get upgrade -y
sudo apt-get install -y nginx

# Khởi động và kích hoạt Nginx tự chạy cùng hệ thống
sudo systemctl start nginx
sudo systemctl enable nginx

# Cấp quyền sở hữu thư mục /var/www/html cho user ubuntu để CI/CD đẩy file qua SCP
sudo chown -R ubuntu:ubuntu /var/www/html
sudo chmod -R 755 /var/www/html
```

### 6.2 Cấu hình Nginx cho Single Page Application (SPA Routing)
Ứng dụng ReactJS sử dụng định tuyến phía trình duyệt (`react-router-dom`). Nếu người dùng tải lại trang (F5) tại các đường dẫn con (ví dụ: `https://hbcinema.fil.id.vn/profile` hoặc `https://hbcinema.fil.id.vn/identity/payment/vn-pay-callback`), Nginx cần chuyển hướng fallback về `index.html` thay vì trả mã lỗi `404 Not Found`.

Chỉnh sửa tệp cấu hình `/etc/nginx/sites-available/default`:

```nginx
server {
    listen 80 default_server;
    listen [::]:80 default_server;

    server_name hbcinema.fil.id.vn _;

    root /var/www/html;
    index index.html;

    # Hỗ trợ SPA Routing: mọi đường dẫn không trùng file tĩnh sẽ trả về index.html
    location / {
        try_files $uri $uri/ /index.html;
    }

    # Nén Gzip giúp giảm băng thông và tăng tốc tải bundle ReactJS
    gzip on;
    gzip_types text/plain text/css application/json application/javascript text/xml application/xml text/javascript image/svg+xml;
}
```

Kiểm tra cú pháp và tải lại cấu hình Nginx:
```bash
sudo nginx -t
sudo systemctl reload nginx
```

### 6.3 Kết nối Frontend với tầng Backend qua biến môi trường
Ứng dụng ReactJS đọc địa chỉ máy chủ API thông qua biến môi trường lúc biên dịch (`build-time environment variable`):
```env
REACT_APP_API_BASE_URL=https://api.fil.id.vn/identity
REACT_APP_TMDB_TOKEN=<TMDB_API_TOKEN>
```
Bản build tĩnh (`FrontEnd_ReactJs/build/*`) sau khi biên dịch sẽ gọi trực tiếp toàn bộ yêu cầu nghiệp vụ sang `https://api.fil.id.vn/identity`, đảm bảo tách rời hoàn toàn vòng đời triển khai giữa Frontend và Backend.

---

## PHẦN 7: TỰ ĐỘNG HÓA CI/CD MONOREPO VỚI GITHUB ACTIONS

### 7.1 Kiến trúc Monorepo và cơ chế tách Pipeline bằng `paths` Filter
Toàn bộ mã nguồn dự án được tổ chức theo mô hình **Monorepo** (chứa cả `Backend_Spring/` và `FrontEnd_ReactJs/` trong cùng một kho lưu trữ GitHub). Để tránh việc chỉnh sửa giao diện gây biên dịch lại máy chủ Java (và ngược lại), thư mục `.github/workflows/` được thiết kế gồm **2 CI/CD Pipeline hoạt động hoàn toàn độc lập** nhờ bộ lọc đường dẫn (`paths` filter):

```text
Git push lên nhánh main
 ├── Thay đổi trong Backend_Spring/**   ──► Kích hoạt backend-deploy.yml  ──► Docker Hub ──► VPS 1 (K3s)
 └── Thay đổi trong FrontEnd_ReactJs/** ──► Kích hoạt frontend-deploy.yml ──► Build React ──► VPS 2 (Nginx)
```

### 7.2 Pipeline 1 — Backend CI/CD (`.github/workflows/backend-deploy.yml`)
**Luồng thực thi tự động:**
1. Kích hoạt khi có thay đổi tại `Backend_Spring/**` trên nhánh `main` (hoặc kích hoạt thủ công qua `workflow_dispatch`).
2. Checkout mã nguồn, cài đặt JDK 21 (Amazon Corretto) kèm bộ nhớ đệm Maven.
3. Đóng gói ứng dụng Spring Boot (`mvn clean package -DskipTests`).
4. Thiết lập Docker Buildx, đăng nhập Docker Hub, build và đẩy image kiến trúc `linux/amd64` lên `booooo226a/hb_cinema_backend:latest`.
5. Kết nối SSH tới **VPS 1 (`EC2_HOST`)**, kéo image mới nhất vào container runtime của K3s và thực hiện khởi động lại Deployment (`kubectl rollout restart deployment/hb-cinema-backend`).

```yaml
name: Backend CI/CD Pipeline

on:
  push:
    branches:
      - main
    paths:
      - 'Backend_Spring/**'
  workflow_dispatch:

jobs:
  build-and-deploy:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout Code
        uses: actions/checkout@v4

      - name: Set up JDK 21
        uses: actions/setup-java@v4
        with:
          java-version: '21'
          distribution: 'corretto'
          cache: 'maven'

      - name: Build with Maven
        run: |
          cd Backend_Spring
          mvn clean package -DskipTests

      - name: Set up Docker Buildx
        uses: docker/setup-buildx-action@v3

      - name: Login to Docker Hub
        uses: docker/login-action@v3
        with:
          username: ${{ secrets.DOCKER_USERNAME }}
          password: ${{ secrets.DOCKER_PASSWORD }}

      - name: Build and Push Docker Image
        run: |
          cd Backend_Spring
          docker buildx build --platform linux/amd64 \
            -t booooo226a/hb_cinema_backend:latest --push .

      - name: Deploy to VPS 1 (K3s)
        uses: appleboy/ssh-action@v1.0.3
        with:
          host: ${{ secrets.EC2_HOST }}
          username: ${{ secrets.EC2_USERNAME }}
          key: ${{ secrets.EC2_SSH_KEY }}
          script: |
            sudo k3s crictl pull booooo226a/hb_cinema_backend:latest
            sudo k3s kubectl rollout restart deployment/hb-cinema-backend
            sudo k3s kubectl rollout status deployment/hb-cinema-backend --timeout=120s
```

### 7.3 Pipeline 2 — Frontend CI/CD (`.github/workflows/frontend-deploy.yml`)
**Luồng thực thi tự động:**
1. Kích hoạt khi có thay đổi tại `FrontEnd_ReactJs/**` hoặc `.github/workflows/frontend-deploy.yml` trên nhánh `main`.
2. Checkout mã nguồn và thiết lập **Node.js 20** (có cache `package-lock.json`).
3. Cài đặt gói phụ thuộc sạch (`npm ci`) và biên dịch bản tĩnh (`CI=false npm run build`) kèm các biến môi trường `REACT_APP_API_BASE_URL` và `REACT_APP_TMDB_TOKEN` lấy từ GitHub Secrets.
4. Thiết lập khóa SSH tạm thời trên runner, chạy lệnh SSH dọn sạch thư mục `/var/www/html/*` trên **VPS 2 (`EC2_FE_HOST`)**, sau đó sao chép toàn bộ thư mục `build/*` lên `/var/www/html/` qua giao thức `scp`.

```yaml
name: Frontend CI/CD Pipeline

on:
  push:
    branches: [ "main" ]
    paths:
      - 'FrontEnd_ReactJs/**'
      - '.github/workflows/frontend-deploy.yml'

jobs:
  build-and-deploy:
    runs-on: ubuntu-latest
    defaults:
      run:
        working-directory: FrontEnd_ReactJs

    steps:
      - name: Checkout code
        uses: actions/checkout@v4

      - name: Setup Node.js
        uses: actions/setup-node@v4
        with:
          node-version: '20'
          cache: 'npm'
          cache-dependency-path: FrontEnd_ReactJs/package-lock.json

      - name: Install and Build
        run: |
          npm ci
          CI=false npm run build
        env:
          REACT_APP_API_BASE_URL: ${{ secrets.REACT_APP_API_BASE_URL }}
          REACT_APP_TMDB_TOKEN: ${{ secrets.REACT_APP_TMDB_TOKEN }}

      - name: Deploy build to VPS 2
        run: |
          mkdir -p ~/.ssh
          echo "${{ secrets.EC2_SSH_KEY }}" > ~/.ssh/id_rsa
          chmod 600 ~/.ssh/id_rsa
          ssh -o StrictHostKeyChecking=no ${{ secrets.EC2_USERNAME }}@${{ secrets.EC2_FE_HOST }} "rm -rf /var/www/html/*"
          scp -o StrictHostKeyChecking=no -r build/* ${{ secrets.EC2_USERNAME }}@${{ secrets.EC2_FE_HOST }}:/var/www/html/
```

### 7.4 Quản lý biến bí mật qua GitHub Secrets
Truy cập kho lưu trữ GitHub → **Settings** → **Secrets and variables** → **Actions** → **New repository secret** và khai báo đầy đủ 8 biến bí mật:

| Tên Secret | Vai trò sử dụng | Giá trị / Mô tả (Ẩn thông tin thật) | Pipeline sử dụng |
| :--- | :--- | :--- | :---: |
| `DOCKER_USERNAME` | Tên tài khoản Docker Hub | `booooo226a` | Backend |
| `DOCKER_PASSWORD` | Mã xác thực đẩy image | `<DOCKER_ACCESS_TOKEN>` | Backend |
| `EC2_HOST` | Địa chỉ IP của VPS 1 (Backend K3s) | `<VPS1_IP>` | Backend |
| `EC2_FE_HOST` | Địa chỉ IP của VPS 2 (Frontend Nginx) | `<VPS2_IP>` | Frontend |
| `EC2_USERNAME` | Tài khoản đăng nhập SSH trên EC2 | `ubuntu` | Backend & Frontend |
| `EC2_SSH_KEY` | Nội dung khóa riêng tư SSH (`.pem`) | `<SSH_PRIVATE_KEY_CONTENT>` | Backend & Frontend |
| `REACT_APP_API_BASE_URL` | Endpoint API tầng Backend | `https://api.fil.id.vn/identity` | Frontend |
| `REACT_APP_TMDB_TOKEN` | Token truy cập dữ liệu phim TMDB | `<TMDB_API_TOKEN>` | Frontend |

### 7.5 Kiểm chứng và vận hành thủ công
1. Mở tab **Actions** trên GitHub để theo dõi nhật ký chạy riêng của **Backend CI/CD Pipeline** và **Frontend CI/CD Pipeline**.
2. Đối với workflow có khai báo `workflow_dispatch`, có thể chọn **Run workflow** để kích hoạt triển khai thủ công bất kỳ lúc nào mà không cần tạo commit mới.

---

## PHẦN 8: ĐỒNG BỘ TÊN MIỀN, CORS & CẤU HÌNH THANH TOÁN VNPAY

Khi chuyển đổi sang kiến trúc đa tầng sử dụng 2 subdomain độc lập (`https://hbcinema.fil.id.vn` và `https://api.fil.id.vn`), việc đồng bộ cấu hình bảo mật CORS và địa chỉ trả về (Return URL) của cổng thanh toán VNPay là yêu cầu bắt buộc.

### 8.1 Cập nhật `VNPAY_RETURN_URL` trong Kubernetes Secret trên VPS 1
Cập nhật biến môi trường `VNPAY_RETURN_URL` trong Secret `backend-env` sang đúng tên miền Frontend chính thức `https://hbcinema.fil.id.vn/identity/payment/vn-pay-callback`, sau đó khởi động lại Deployment để Pod nạp cấu hình mới:

```bash
kubectl patch secret backend-env -p \
  "{\"data\":{\"VNPAY_RETURN_URL\":\"$(echo -n 'https://hbcinema.fil.id.vn/identity/payment/vn-pay-callback' | base64 -w 0)\"}}"

kubectl rollout restart deployment/hb-cinema-backend
```

### 8.2 Cập nhật URL Callback trên Dashboard VNPay Sandbox
1. Truy cập [sandbox.vnpayment.vn/merchantv2](https://sandbox.vnpayment.vn/merchantv2/).
2. Chọn **Quản lý website** → chọn cấu hình website dự án → nhấn **Sửa**.
3. Cập nhật **URL Callback / Return URL** thành:
   `https://hbcinema.fil.id.vn/identity/payment/vn-pay-callback`
4. Lưu thay đổi.

### 8.3 Cấu hình CORS & Bài học thực tế về `localStorage` (`bookingData`)
* **Cấu hình CORS trên Spring Boot (`SecurityConfig.java`):** Vì giao diện (`https://hbcinema.fil.id.vn`) và API (`https://api.fil.id.vn`) nằm trên 2 subdomain khác nhau, trình duyệt áp dụng chính sách *Same-Origin Policy*. Tầng Backend cần khai báo rõ nguồn hợp lệ `https://hbcinema.fil.id.vn` (hoặc mẫu `https://*.fil.id.vn`) cùng `allowCredentials = true` để các yêu cầu có JWT Token được chấp nhận.
* **Đồng bộ tên miền tránh mất dữ liệu `localStorage` (`bookingData` rỗng):** Trong luồng đặt vé, Frontend lưu tạm thông tin ghế và combo (`bookingData`) vào `localStorage` của trình duyệt trước khi chuyển hướng người dùng sang cổng thanh toán VNPay. Do `localStorage` bị cô lập hoàn toàn theo từng Origin (giao thức + tên miền), nếu người dùng đặt vé từ `https://hbcinema.fil.id.vn` nhưng `VNPAY_RETURN_URL` trong Kubernetes Secret chưa được đồng bộ (trả về miền khác), trang kết quả thanh toán sẽ không đọc được `bookingData` và phát sinh lỗi không chốt được vé dù đã trừ tiền. Việc chuẩn hóa tập trung `VNPAY_RETURN_URL` trong Secret `backend-env` giải quyết triệt để sự cố này.

### 8.4 Thông tin thẻ kiểm thử VNPay Sandbox (NCB)
```text
Số thẻ:   9704198526191432198
Tên chủ:  NGUYEN VAN A
Ngày hết: 07/15
Mã OTP:   123456
```

---

## PHẦN 9: CẤU HÌNH GMAIL APP PASSWORD (SMTP EMAIL)

Dịch vụ Spring Boot gửi hóa đơn và mã QR vé xem phim qua Gmail SMTP. Để xác thực an toàn với tài khoản Google đã bật **Xác minh 2 bước (2FA)**, hệ thống sử dụng **App Password**:

1. Truy cập [myaccount.google.com/apppasswords](https://myaccount.google.com/apppasswords).
2. Khởi tạo ứng dụng mới (ví dụ: `HB Cinema`) và lưu chuỗi App Password 16 ký tự (bỏ khoảng trắng).
3. Cập nhật khóa `MAIL_PASSWORD` trực tiếp vào **Kubernetes Secret (`backend-env`)** trên VPS 1 và khởi động lại Deployment:

```bash
kubectl patch secret backend-env -p \
  "{\"data\":{\"MAIL_PASSWORD\":\"$(echo -n '<GMAIL_APP_PASSWORD>' | base64 -w 0)\"}}"

kubectl rollout restart deployment/hb-cinema-backend
```

---

## PHẦN 10: BÀI HỌC THỰC TẾ, BẢO MẬT & XỬ LÝ SỰ CỐ (TROUBLESHOOTING)

### 10.1 Lợi ích đạt được từ kiến trúc đa tầng tách rời (Decoupled Architecture)
* **Mở rộng và bảo trì độc lập:** Nâng cấp giao diện ReactJS trên VPS 2 không làm gián đoạn API xử lý đặt vé/thanh toán trên VPS 1; ngược lại, cập nhật hoặc khởi động lại Pod Spring Boot trên K3s không ảnh hưởng đến khả năng truy cập trang tĩnh của người dùng.
* **Tăng cường bảo mật theo chiều sâu (Defense in Depth):** Kết hợp **Edge Security** trên Cloudflare (Origin Hiding, SSL Offloading), tường lửa AWS Security Group và **Kubernetes Secret** giúp cô lập dữ liệu nhạy cảm khỏi mã nguồn và che giấu hạ tầng máy chủ gốc.
* **Chuẩn hóa vận hành đám mây:** Chuyển đổi từ `docker-compose` sang **K3s** giúp hệ thống thừa hưởng cơ chế tự phục hồi container, kiểm soát giới hạn tài nguyên (`512Mi`) và sẵn sàng mở rộng lên mô hình đa nút (Multi-Node Cluster) khi lưu lượng tăng trưởng.

### 10.2 Bảng tổng hợp xử lý sự cố thực tế (Troubleshooting)

| Sự cố / Lỗi gặp phải | Nguyên nhân gốc rễ | Giải pháp khắc phục |
| :--- | :--- | :--- |
| `exec /usr/bin/java: exec format error` | Build Docker image sai kiến trúc (ARM64 trên Mac thay vì AMD64 trên EC2) | Sử dụng `docker buildx build --platform linux/amd64` |
| Lỗi `bookingData trống` sau khi thanh toán VNPay | Tên miền lúc đặt vé (`hbcinema.fil.id.vn`) không khớp với `VNPAY_RETURN_URL` khiến trình duyệt không đọc được `localStorage` | Đồng bộ `VNPAY_RETURN_URL=https://hbcinema.fil.id.vn/identity/payment/vn-pay-callback` trong Kubernetes Secret `backend-env` và VNPay Dashboard |
| Lỗi CORS khi Frontend gọi API | `SecurityConfig.java` chưa cho phép nguồn `https://hbcinema.fil.id.vn` | Bổ sung `https://hbcinema.fil.id.vn` / `https://*.fil.id.vn` vào cấu hình CORS của Spring Boot |
| Lỗi `404 Not Found` khi F5 trên ReactJS | Nginx trên VPS 2 tìm tệp vật lý theo URL con thay vì định tuyến SPA | Thêm `try_files $uri $uri/ /index.html;` trong khối `location /` của Nginx |
| Pod K3s treo `Pending` khi rollout bản mới | Chiến lược `RollingUpdate` mặc định cố giữ Pod cũ khiến Pod mới đụng `hostPort: 80` | Đặt `strategy.type: Recreate` trong Deployment `hb-cinema-backend` |
| Pod bị dừng do `OOMKilled` hoặc VPS đầy ổ đĩa | Ứng dụng vượt mức RAM cấp phát hoặc tích tụ nhiều layer image cũ | Giới hạn `limits.memory: 512Mi` và dọn image cũ bằng `sudo k3s crictl rmi --prune` |
| Lỗi `Permission denied` khi CI/CD SCP lên VPS 2 | Thư mục `/var/www/html` thuộc quyền sở hữu của `root` thay vì `ubuntu` | Chạy `sudo chown -R ubuntu:ubuntu /var/www/html` trên VPS 2 |
| `535 Username and Password not accepted` | Gmail App Password không hợp lệ hoặc bị thu hồi | Tạo App Password mới, cập nhật Secret `backend-env` và chạy `kubectl rollout restart` |

---

## 📋 CHECKLIST TRIỂN KHAI HỆ THỐNG

- [ ] Khởi tạo cơ sở dữ liệu **AWS RDS (MySQL)** và mở cổng `3306` cho `<VPS1_IP>`
- [ ] Khởi tạo **VPS 1 (Backend)** và **VPS 2 (Frontend)** trên AWS EC2 Ubuntu, cấu hình Security Group (cổng 22, 80, 443)
- [ ] Cài đặt **K3s (Lightweight Kubernetes)** trên VPS 1 và tạo Kubernetes Secret `backend-env`
- [ ] Build Docker image `booooo226a/hb_cinema_backend:latest` chuẩn `linux/amd64` và đẩy lên Docker Hub
- [ ] Triển khai Deployment `hb-cinema-backend` (`replicas: 1`, `Recreate`, `512Mi`, `80 → 8081`) trên K3s
- [ ] Cài đặt **Nginx** trên VPS 2, cấu hình SPA routing (`try_files`) và cấp quyền thư mục `/var/www/html`
- [ ] Cấu hình **Cloudflare DNS** (`hbcinema.fil.id.vn` → `<VPS2_IP>`, `api.fil.id.vn` → `<VPS1_IP>`), bật Proxy (Origin Hiding) và **Always Use HTTPS** (SSL Offloading)
- [ ] Khai báo đủ **8 GitHub Secrets** (`EC2_HOST`, `EC2_FE_HOST`, `EC2_SSH_KEY`, `EC2_USERNAME`, `DOCKER_USERNAME`, `DOCKER_PASSWORD`, `REACT_APP_API_BASE_URL`, `REACT_APP_TMDB_TOKEN`)
- [ ] Kiểm thử độc lập 2 workflow Monorepo (`backend-deploy.yml` và `frontend-deploy.yml`) trên GitHub Actions
- [ ] Đồng bộ CORS trên Spring Boot và `VNPAY_RETURN_URL=https://hbcinema.fil.id.vn/identity/payment/vn-pay-callback` tại Secret `backend-env` & VNPay Sandbox

---

*Tài liệu báo cáo kiến trúc & triển khai Cloud Computing | Dự án: HB Cinema Web*
