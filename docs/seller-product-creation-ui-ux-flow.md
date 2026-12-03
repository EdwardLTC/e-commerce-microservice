# UI/UX & API Flow: Tạo Product kèm Variants và Khởi tạo Inventory

Tài liệu này mô tả luồng UI/UX cho **Seller Portal (Frontend)** khi tạo mới một sản phẩm có nhiều biến thể (variants) và quản lý tồn kho thông qua **Rust API Gateway (BFF)** (`http://localhost:3000`, Swagger UI tại `/swagger-ui`).

> **Authentication:** Tất cả các endpoint tạo/cập nhật dưới đây yêu cầu header `Authorization: Bearer <access_token>` (lấy từ `POST /auth/login` hoặc `POST /auth/refresh`).

---

## 1. Tổng quan trải nghiệm UI/UX (Seller Flow)

Thay vì bắt người dùng gọi rời rạc từng API, giao diện Seller nên thiết kế theo dạng **Stepper / Multi-step Form** (hoặc **Single-page Form** lưu nháp ở client rồi submit tuần tự):

1. **Bước 1 — Thông tin sản phẩm (Product Info):** Tên, mô tả, thương hiệu, ảnh đại diện.
2. **Bước 2 — Nhóm phân loại & Giá trị (Option Types & Values):** Ví dụ `Màu sắc` (`Đen`, `Trắng`), `Kích thước` (`M`, `L`).
3. **Bước 3 — Bảng biến thể (Variants Matrix):** Tự động sinh tổ hợp (Cartesian product) từ các Option Values ở Bước 2 để seller điền `SKU`, `Giá bán`, `Ảnh variant` (và tùy chọn nhập số lượng tồn kho ban đầu để gửi sang Inventory).
4. **Bước 4 — Nhập tồn kho & Hoàn tất:** Nếu seller có nhập tồn kho ban đầu, UI gọi `POST /inventory/adjust` (tự động upsert nếu variant chưa có record tồn kho), sau đó hiển thị trang chi tiết sản phẩm (`GET /products/{id}`).

### Luồng gọi API tổng thể (BFF Orchestration)

```mermaid
sequenceDiagram
    autonumber
    actor Seller as Seller UI (FE)
    participant BFF as Rust API Gateway (BFF)
    participant Product as Spring Boot Product
    participant Inventory as Rust Inventory (Loco)

    Seller->>BFF: POST /products
    BFF->>Product: CreateProduct (gRPC)
    Product-->>BFF: product_id
    BFF-->>Seller: 201 { id: product_id }

    loop Mỗi Option Type (vd: Màu, Size)
        Seller->>BFF: POST /products/{product_id}/option-types
        BFF->>Product: CreateOptionType (gRPC)
        Product-->>BFF: option_type_id
        BFF-->>Seller: 201 { id: option_type_id }

        loop Mỗi Option Value (vd: Đen, Trắng)
            Seller->>BFF: POST /products/option-types/{option_type_id}/option-values
            BFF->>Product: CreateOptionValue (gRPC)
            Product-->>BFF: option_value_id
            BFF-->>Seller: 201 { id: option_value_id }
        end
    end

    loop Mỗi Variant trong bảng tổ hợp
        Seller->>BFF: POST /products/{product_id}/variants
        BFF->>Product: CreateVariant (gRPC - chỉ lưu catalog)
        Product-->>BFF: variant_id
        BFF-->>Seller: 201 { id: variant_id }

        opt Nếu seller nhập tồn kho ban đầu > 0
            Seller->>BFF: POST /inventory/adjust (quantity_delta)
            BFF->>Inventory: AdjustStock (gRPC - tự động upsert + OCC version)
            Inventory-->>BFF: AdjustStockResponse
            BFF-->>Seller: 200 { variant_id, available_quantity, reserved_quantity }
        end
    end

    Seller->>BFF: GET /products/{product_id}
    par BFF gộp dữ liệu đọc
        BFF->>Product: GetProductDetail (gRPC)
    and
        BFF->>Inventory: GetStockByVariantIds (gRPC)
    end
    BFF-->>Seller: 200 Product detail + live stock
```

---

## 2. Chi tiết từng bước & API Contract

### Bước 1: Tạo Product (Catalog gốc)

- **UI fields:**
  - `name` (Bắt buộc)
  - `description` (Bắt buộc / textarea)
  - `brand` (Bắt buộc)
  - `media_urls` (Danh sách URL ảnh sau khi upload lên object storage)
- **UX note:** Nên khóa nút "Tiếp tục" hoặc chỉ submit API khi người dùng bấm "Lưu & Tiếp tục sang phân loại". Lưu `product_id` vào state của wizard (hoặc URL query `?productId=...`) để reload trang không bị mất bước.

**Endpoint:** `POST /products`

```json
// Request
{
  "name": "Áo Thun Cotton Basic",
  "description": "Chất liệu 100% cotton co giãn 4 chiều",
  "brand": "LocalBrand",
  "media_urls": [
    "https://cdn.example.com/products/ao-thun-1.jpg"
  ]
}

// Response: 201 Created
{
  "id": "a1b2c3d4-1111-2222-3333-444455556666"
}
```

---

### Bước 2: Tạo Option Types & Option Values

- **UI fields:**
  - Cho phép thêm tối đa 2–3 nhóm phân loại (ví dụ: `Màu sắc`, `Kích thước`).
  - Trong mỗi nhóm, cho phép nhập tag/chip các giá trị (ví dụ: `Đen`, `Trắng`; `M`, `L`) và tùy chọn ảnh riêng cho từng giá trị (`media_url`).
- **UX note:**
  - Có thể gửi song song các request `CreateOptionType` (`Promise.all`), sau đó với mỗi `optionTypeId` trả về thì gọi song song `CreateOptionValue`.
  - Nếu user quay lại sửa tên option ở UI trước khi sang Bước 3, kiểm tra xem nhóm nào chưa có ID thì mới gọi `POST`.

#### 2a. Tạo Option Type

**Endpoint:** `POST /products/{id}/option-types` (với `{id}` là `product_id`)

```json
// Request
{
  "name": "Màu sắc",
  "display_order": 1
}

// Response: 201 Created
{
  "id": "b2c3d4e5-1111-2222-3333-444455556666"
}
```

#### 2b. Tạo Option Value

**Endpoint:** `POST /products/option-types/{optionTypeId}/option-values`

```json
// Request
{
  "value": "Đen",
  "media_url": "https://cdn.example.com/products/ao-den.jpg",
  "display_order": 1
}

// Response: 201 Created
{
  "id": "c3d4e5f6-1111-2222-3333-444455556666"
}
```

*(Có thể dùng `GET /products/{id}/option-types` và `GET /products/option-types/{optionTypeId}/option-values` khi load lại trang nháp.)*

---

### Bước 3: Sinh bảng Variants & Khởi tạo tồn kho

- **UI logic (Frontend):**
  - Từ danh sách `OptionValue` ở Bước 2, FE tự tính tích Đề-các (Cartesian product) để tạo sẵn các dòng variant. Ví dụ: `2 màu × 2 size = 4 variants`.
  - Mỗi dòng hiển thị tổ hợp (ví dụ: `Đen / M`) và các ô nhập:
    - `sku` (text, ví dụ `AT-DEN-M`)
    - `price` (number, `>= 1000` theo validation của Product Service)
    - `stock` (integer `>= 0` — tồn kho ban đầu)
    - `media_url` (optional, mặc định kế thừa ảnh của Option Value hoặc Product)
  - Hỗ trợ nút **"Áp dụng giá / tồn kho cho tất cả"** để seller nhập nhanh khi có nhiều biến thể.
- **UX note khi submit:**
  - Hiển thị progress bar (`Đang tạo biến thể 2/4...`) và disable nút submit để tránh double-click.
  - Nếu một variant tạo thành công nhưng biến thể khác lỗi validation, giữ nguyên trạng thái các dòng đã tạo thành công (đánh dấu tick xanh) và chỉ cho phép sửa/retry các dòng lỗi.

**Endpoint:** `POST /products/{id}/variants` (với `{id}` là `product_id`)

```json
// Request
{
  "sku": "AT-DEN-M",
  "price": 199000,
  "media_url": "https://cdn.example.com/products/ao-den.jpg",
  "options": [
    "c3d4e5f6-1111-2222-3333-444455556666",
    "d4e5f6a7-1111-2222-3333-444455556666"
  ]
}

// Response: 201 Created
{
  "id": "e5f6a7b8-1111-2222-3333-444455556666"
}
```

> **Tách biệt hoàn toàn Catalog & Inventory:** `POST /products/{id}/variants` chỉ gọi 1 RPC xuống `spring-boot-product` để tránh partial failure giữa 2 service. Khi có `variant_id` (và seller nhập tồn kho ban đầu > 0), FE gọi tiếp `POST /inventory/adjust` — endpoint này sẽ **tự động upsert** record tồn kho nếu chưa tồn tại.

---

### Bước 4: Xem chi tiết Product & Quản lý tồn kho sau khi tạo

#### 4a. Trang chi tiết Product (Buyer & Seller View)

**Endpoint:** `GET /products/{id}`

- BFF tự động gọi song song `ProductService.GetProductDetail` và `InventoryService.GetStockByVariantIds`.
- Nếu `status == "ACTIVE"` và `available_quantity <= 0`, BFF tự trả `"status": "OUT_OF_STOCK"`.

```json
// Response: 200 OK
{
  "id": "a1b2c3d4-1111-2222-3333-444455556666",
  "name": "Áo Thun Cotton Basic",
  "description": "Chất liệu 100% cotton co giãn 4 chiều",
  "brand": "LocalBrand",
  "totalSaleCount": 0,
  "averageRating": 0.0,
  "mediaUrls": ["https://cdn.example.com/products/ao-thun-1.jpg"],
  "optionTypes": [...],
  "variants": [
    {
      "id": "e5f6a7b8-1111-2222-3333-444455556666",
      "sku": "AT-DEN-M",
      "price": 199000.0,
      "salePrice": 0.0,
      "stock": 50,
      "status": "ACTIVE",
      "mediaUrl": "https://cdn.example.com/products/ao-den.jpg",
      "selectedOptions": [
        {
          "optionTypeId": "b2c3d4e5-1111-2222-3333-444455556666",
          "optionValueId": "c3d4e5f6-1111-2222-3333-444455556666"
        }
      ]
    }
  ]
}
```

#### 4b. Xem chi tiết tồn kho (Available vs Reserved) cho Seller

**Endpoint:** `GET /inventory/{variant_id}`

- Dùng ở màn hình **Quản lý kho của Seller** để biết bao nhiêu hàng đang có sẵn (`available_quantity`) và bao nhiêu hàng đang được giữ chỗ cho các đơn chờ thanh toán (`reserved_quantity`).

```json
// Response: 200 OK
{
  "variant_id": "e5f6a7b8-1111-2222-3333-444455556666",
  "available_quantity": 45,
  "reserved_quantity": 5
}
```

#### 4c. Nhập thêm hàng / Điều chỉnh tồn kho

**Endpoint:** `POST /inventory/adjust`

- `quantity_delta` dương (`+20`) khi nhập thêm hàng; âm (`-5`) khi hủy hàng hỏng/kiểm kê.
- Hệ thống kiểm tra không cho `available_quantity` xuống âm (`409 Conflict` / `FAILED_PRECONDITION`) và tự ghi audit log vào bảng `inventory.inventory_movements`.

```json
// Request
{
  "variant_id": "e5f6a7b8-1111-2222-3333-444455556666",
  "quantity_delta": 20,
  "reason": "Nhập bổ sung lô hàng tháng 12"
}

// Response: 200 OK
{
  "variant_id": "e5f6a7b8-1111-2222-3333-444455556666",
  "available_quantity": 65,
  "reserved_quantity": 5
}
```
