package com.example.appbanhang;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.bumptech.glide.Glide;
import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.managers.AdminAccessManager;
import com.example.appbanhang.models.ProductStatus;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.text.NumberFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Màn hình chi tiết (thêm/sửa) Sản phẩm và SKU dành cho admin.
 *
 * <p>Kiểm tra quyền qua {@link AdminAccessManager}.</p>
 */
public class AdminProductDetailActivity extends BaseActivity {

    private ProgressBar progressAccess;
    private View contentLayout;
    private TextView tvTitle;
    private ImageButton btnBack;

    private EditText etName;
    private EditText etCategory;
    private EditText etBrand;
    private EditText etPrice;
    private EditText etDesc;
    private Spinner spinnerStatus;
    private Button btnSave;

    private ImageView ivImage;
    private Button btnUploadImage;
    private ProgressBar progressImage;

    private LinearLayout layoutSkuSection;
    private LinearLayout layoutSkuList;
    private TextView tvEmptySkus;
    private Button btnAddSku;

    private final AdminAccessManager adminAccessManager = AdminAccessManager.getInstance();
    private final NumberFormat vndFormat = NumberFormat.getNumberInstance(new Locale("vi", "VN"));

    private String productId;
    private String currentImageUrl = "";
    private Uri selectedImageUri = null;
    private boolean isSaving = false;
    private String currentUid = "";

    private final ActivityResultLauncher<String> imagePickerLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri != null) {
                    selectedImageUri = uri;
                    ivImage.setImageURI(uri);
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_product_detail);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        productId = getIntent().getStringExtra("product_id");

        initViews();
        verifyAccessThenLoad();
    }

    private void initViews() {
        progressAccess = findViewById(R.id.progress_product_detail_access);
        contentLayout = findViewById(R.id.product_detail_content);
        tvTitle = findViewById(R.id.tv_admin_product_title);
        btnBack = findViewById(R.id.btn_admin_product_detail_back);

        etName = findViewById(R.id.et_product_name);
        etCategory = findViewById(R.id.et_product_category);
        etBrand = findViewById(R.id.et_product_brand);
        etPrice = findViewById(R.id.et_product_price);
        etDesc = findViewById(R.id.et_product_desc);
        spinnerStatus = findViewById(R.id.spinner_edit_product_status);
        btnSave = findViewById(R.id.btn_save_product);

        ivImage = findViewById(R.id.iv_product_edit_image);
        btnUploadImage = findViewById(R.id.btn_upload_image);
        progressImage = findViewById(R.id.progress_image_upload);

        layoutSkuSection = findViewById(R.id.layout_sku_section);
        layoutSkuList = findViewById(R.id.layout_sku_list);
        tvEmptySkus = findViewById(R.id.tv_empty_skus);
        btnAddSku = findViewById(R.id.btn_add_sku);

        btnBack.setOnClickListener(v -> finish());
        btnUploadImage.setOnClickListener(v -> imagePickerLauncher.launch("image/*"));
        btnSave.setOnClickListener(v -> saveProductData());
        btnAddSku.setOnClickListener(v -> showSkuDialog(null, null)); // them moi SKU

        // Setup Spinner Status
        String[] statusLabels = {
                ProductStatus.DRAFT.getLabel(),
                ProductStatus.ACTIVE.getLabel(),
                ProductStatus.HIDDEN.getLabel(),
                ProductStatus.ARCHIVED.getLabel()
        };
        ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, statusLabels);
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerStatus.setAdapter(spinnerAdapter);

        if (productId == null) {
            tvTitle.setText("Thêm Sản phẩm mới");
            layoutSkuSection.setVisibility(View.GONE); // Khong cho them SKU khi chua co san pham
        } else {
            tvTitle.setText("Chỉnh sửa Sản phẩm");
            layoutSkuSection.setVisibility(View.VISIBLE);
        }
    }

    private void verifyAccessThenLoad() {
        progressAccess.setVisibility(View.VISIBLE);
        contentLayout.setVisibility(View.GONE);

        adminAccessManager.resolveCurrentRole(true, new AdminAccessManager.RoleCallback() {
            @Override
            public void onSuccess(String role) {
                if (!adminAccessManager.canManageInventory(role)) {
                    Toast.makeText(AdminProductDetailActivity.this,
                            "Không có quyền quản lý sản phẩm.", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                currentUid = FirebaseHelper.getAuth().getUid();
                progressAccess.setVisibility(View.GONE);
                contentLayout.setVisibility(View.VISIBLE);

                if (productId != null) {
                    loadProductData();
                    loadSkus();
                }
            }

            @Override
            public void onError(String message) {
                Toast.makeText(AdminProductDetailActivity.this, message, Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    private void loadProductData() {
        FirebaseHelper.getFirestore().collection("products").document(productId).get()
                .addOnSuccessListener(doc -> {
                    if (!doc.exists()) {
                        Toast.makeText(this, "Sản phẩm không tồn tại.", Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }

                    etName.setText(doc.getString("name"));
                    etCategory.setText(doc.getString("category"));
                    etBrand.setText(doc.getString("brand"));
                    etDesc.setText(doc.getString("description"));

                    Object priceObj = doc.get("price");
                    if (priceObj instanceof Number) {
                        etPrice.setText(String.valueOf(((Number) priceObj).longValue()));
                    }

                    ProductStatus status = ProductStatus.fromFirestore(doc.getString("status"));
                    int statusIndex = 0;
                    if (status == ProductStatus.ACTIVE) statusIndex = 1;
                    else if (status == ProductStatus.HIDDEN) statusIndex = 2;
                    else if (status == ProductStatus.ARCHIVED) statusIndex = 3;
                    spinnerStatus.setSelection(statusIndex);

                    currentImageUrl = doc.getString("imageUrl");
                    if (currentImageUrl != null && !currentImageUrl.isEmpty()) {
                        Glide.with(this).load(currentImageUrl).into(ivImage);
                    }
                })
                .addOnFailureListener(e -> Toast.makeText(this, "Lỗi tải SP: " + e.getMessage(), Toast.LENGTH_SHORT).show());
    }

    private void loadSkus() {
        FirebaseHelper.getFirestore().collection("products").document(productId).collection("skus")
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    layoutSkuList.removeAllViews();
                    if (queryDocumentSnapshots.isEmpty()) {
                        layoutSkuList.addView(tvEmptySkus);
                        tvEmptySkus.setVisibility(View.VISIBLE);
                        return;
                    }
                    tvEmptySkus.setVisibility(View.GONE);

                    for (DocumentSnapshot skuDoc : queryDocumentSnapshots) {
                        View skuView = buildSkuView(skuDoc);
                        layoutSkuList.addView(skuView);
                    }
                });
    }

    private View buildSkuView(DocumentSnapshot skuDoc) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 16, 0, 16);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        LinearLayout infoLayout = new LinearLayout(this);
        infoLayout.setOrientation(LinearLayout.VERTICAL);
        infoLayout.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        String size = skuDoc.getString("size");
        String color = skuDoc.getString("color");
        Object price = skuDoc.get("price");
        Object stock = skuDoc.get("stockOnHand");

        TextView tvName = new TextView(this);
        tvName.setText((size != null ? "Size: " + size : "") + (color != null ? " | Màu: " + color : ""));
        tvName.setTypeface(null, android.graphics.Typeface.BOLD);
        tvName.setTextColor(getResources().getColor(R.color.text_primary, null));

        TextView tvDetails = new TextView(this);
        long priceVal = price instanceof Number ? ((Number) price).longValue() : 0;
        long stockVal = stock instanceof Number ? ((Number) stock).longValue() : 0;
        tvDetails.setText("Giá: " + vndFormat.format(priceVal) + " đ | Tồn: " + stockVal);
        tvDetails.setTextSize(12);
        tvDetails.setTextColor(getResources().getColor(R.color.text_secondary, null));

        infoLayout.addView(tvName);
        infoLayout.addView(tvDetails);

        Button btnEdit = new Button(this);
        btnEdit.setText("Sửa");
        btnEdit.setAllCaps(false);
        btnEdit.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        btnEdit.setOnClickListener(v -> showSkuDialog(skuDoc.getId(), skuDoc.getData()));

        Button btnStock = new Button(this);
        btnStock.setText("Nhập/Xuất");
        btnStock.setAllCaps(false);
        btnStock.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        btnStock.setBackgroundTintList(android.content.res.ColorStateList.valueOf(getResources().getColor(R.color.price, null)));
        btnStock.setOnClickListener(v -> showInventoryAdjustDialog(skuDoc.getId()));

        row.addView(infoLayout);
        row.addView(btnEdit);
        row.addView(btnStock);

        View divider = new View(this);
        divider.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        divider.setBackgroundColor(getResources().getColor(R.color.text_secondary, null));

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.addView(row);
        wrapper.addView(divider);

        return wrapper;
    }

    private void saveProductData() {
        if (isSaving) return;

        String name = etName.getText().toString().trim();
        String priceStr = etPrice.getText().toString().trim();
        if (name.isEmpty() || priceStr.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập tên và giá.", Toast.LENGTH_SHORT).show();
            return;
        }

        long price = Long.parseLong(priceStr);

        int statusPos = spinnerStatus.getSelectedItemPosition();
        ProductStatus status = ProductStatus.DRAFT;
        if (statusPos == 1) status = ProductStatus.ACTIVE;
        else if (statusPos == 2) status = ProductStatus.HIDDEN;
        else if (statusPos == 3) status = ProductStatus.ARCHIVED;

        setSavingState(true);

        // Capture variables as final for use in lambdas
        final String finalName = name;
        final long finalPrice = price;
        final String finalStatus = status.name();

        // Upload anh neu co
        if (selectedImageUri != null) {
            String filename = "product_" + UUID.randomUUID().toString() + ".jpg";
            StorageReference ref = FirebaseStorage.getInstance().getReference().child("products/" + filename);
            ref.putFile(selectedImageUri)
                    .addOnProgressListener(snapshot -> {
                        int progress = (int) (100.0 * snapshot.getBytesTransferred() / snapshot.getTotalByteCount());
                        progressImage.setProgress(progress);
                        progressImage.setVisibility(View.VISIBLE);
                    })
                    .continueWithTask(task -> {
                        if (!task.isSuccessful() && task.getException() != null) {
                            throw task.getException();
                        }
                        return ref.getDownloadUrl();
                    })
                    .addOnCompleteListener(task -> {
                        progressImage.setVisibility(View.GONE);
                        if (task.isSuccessful() && task.getResult() != null) {
                            currentImageUrl = task.getResult().toString();
                            saveToFirestore(finalName, finalPrice, finalStatus);
                        } else {
                            setSavingState(false);
                            Toast.makeText(this, "Lỗi tải ảnh: " + (task.getException() != null ? task.getException().getMessage() : ""), Toast.LENGTH_LONG).show();
                        }
                    });
        } else {
            saveToFirestore(finalName, finalPrice, finalStatus);
        }
    }

    private void saveToFirestore(String name, long price, String status) {
        Map<String, Object> data = new HashMap<>();
        data.put("name", name);
        data.put("price", price);
        data.put("status", status);
        data.put("category", etCategory.getText().toString().trim());
        data.put("brand", etBrand.getText().toString().trim());
        data.put("description", etDesc.getText().toString().trim());
        if (!currentImageUrl.isEmpty()) {
            data.put("imageUrl", currentImageUrl);
        }
        data.put("updatedAt", FieldValue.serverTimestamp());

        DocumentReference docRef;
        if (productId == null) {
            docRef = FirebaseHelper.getFirestore().collection("products").document();
            productId = docRef.getId();
            data.put("createdAt", FieldValue.serverTimestamp());
            // Khoi tao tong ton = 0 cho SP moi
            data.put("stock", 0);
        } else {
            docRef = FirebaseHelper.getFirestore().collection("products").document(productId);
        }

        docRef.set(data, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    setSavingState(false);
                    Toast.makeText(this, "Đã lưu sản phẩm.", Toast.LENGTH_SHORT).show();
                    if (layoutSkuSection.getVisibility() == View.GONE) {
                        layoutSkuSection.setVisibility(View.VISIBLE);
                        tvTitle.setText("Chỉnh sửa Sản phẩm");
                    }
                })
                .addOnFailureListener(e -> {
                    setSavingState(false);
                    Toast.makeText(this, "Lỗi lưu SP: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void setSavingState(boolean saving) {
        isSaving = saving;
        btnSave.setEnabled(!saving);
        btnSave.setText(saving ? "Đang lưu..." : "Lưu sản phẩm");
    }

    // ==================== SKU MANAGEMENT ====================

    private void showSkuDialog(String skuId, Map<String, Object> existingData) {
        View view = LayoutInflater.from(this).inflate(R.layout.activity_account_info, null); // Muon tam layout co san (LinearLayout dọc)
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 20, 40, 20);

        EditText etSize = new EditText(this);
        etSize.setHint("Size (vd: S, M, L, XL)");
        if (existingData != null) etSize.setText((String) existingData.get("size"));

        EditText etColor = new EditText(this);
        etColor.setHint("Màu sắc (tùy chọn)");
        if (existingData != null) etColor.setText((String) existingData.get("color"));

        EditText etPriceSku = new EditText(this);
        etPriceSku.setHint("Giá (VND)");
        etPriceSku.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (existingData != null && existingData.get("price") instanceof Number) {
            etPriceSku.setText(String.valueOf(((Number) existingData.get("price")).longValue()));
        } else {
            etPriceSku.setText(etPrice.getText().toString()); // Mac dinh bang gia SP
        }

        layout.addView(etSize);
        layout.addView(etColor);
        layout.addView(etPriceSku);

        new AlertDialog.Builder(this)
                .setTitle(skuId == null ? "Thêm SKU" : "Sửa thông tin SKU")
                .setView(layout)
                .setPositiveButton("Lưu", (d, w) -> {
                    String size = etSize.getText().toString().trim();
                    String priceStr = etPriceSku.getText().toString().trim();
                    if (size.isEmpty() || priceStr.isEmpty()) {
                        Toast.makeText(this, "Thiếu Size hoặc Giá", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    Map<String, Object> skuData = new HashMap<>();
                    skuData.put("size", size);
                    skuData.put("color", etColor.getText().toString().trim());
                    skuData.put("price", Long.parseLong(priceStr));
                    skuData.put("updatedAt", FieldValue.serverTimestamp());

                    DocumentReference skuRef;
                    if (skuId == null) {
                        skuRef = FirebaseHelper.getFirestore().collection("products").document(productId).collection("skus").document();
                        skuData.put("createdAt", FieldValue.serverTimestamp());
                        skuData.put("stockOnHand", 0);
                        skuData.put("reservedQuantity", 0);
                    } else {
                        skuRef = FirebaseHelper.getFirestore().collection("products").document(productId).collection("skus").document(skuId);
                    }

                    skuRef.set(skuData, SetOptions.merge())
                            .addOnSuccessListener(unused -> loadSkus())
                            .addOnFailureListener(e -> Toast.makeText(this, "Lỗi lưu SKU: " + e.getMessage(), Toast.LENGTH_SHORT).show());
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    /** Mở dialog gọi Cloud Function điều chỉnh kho. */
    private void showInventoryAdjustDialog(String skuId) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 20, 40, 20);

        Spinner spinnerType = new Spinner(this);
        String[] types = {"Nhập kho (IN)", "Xuất kho (OUT)", "Điều chỉnh (ADJUSTMENT)"};
        spinnerType.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, types));

        EditText etQty = new EditText(this);
        etQty.setHint("Số lượng (vd: Nhập 10, Xuất -5)");
        etQty.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);

        EditText etReason = new EditText(this);
        etReason.setHint("Lý do (Bắt buộc)");

        layout.addView(spinnerType);
        layout.addView(etQty);
        layout.addView(etReason);

        new AlertDialog.Builder(this)
                .setTitle("Điều chỉnh tồn kho")
                .setView(layout)
                .setPositiveButton("Thực hiện", (d, w) -> {
                    String qtyStr = etQty.getText().toString().trim();
                    String reason = etReason.getText().toString().trim();
                    if (qtyStr.isEmpty() || reason.isEmpty()) {
                        Toast.makeText(this, "Vui lòng điền đủ số lượng và lý do", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    int qty = Integer.parseInt(qtyStr);
                    int typeIdx = spinnerType.getSelectedItemPosition();
                    String type = typeIdx == 0 ? "IN" : (typeIdx == 1 ? "OUT" : "ADJUSTMENT");

                    if (type.equals("OUT") && qty > 0) qty = -qty; // Dam bao xuat la so am

                    Map<String, Object> payload = new HashMap<>();
                    payload.put("productId", productId);
                    payload.put("skuId", skuId);
                    payload.put("type", type);
                    payload.put("quantityDelta", qty);
                    payload.put("reason", reason);

                    progressAccess.setVisibility(View.VISIBLE);
                    FirebaseHelper.getFunctions().getHttpsCallable("adjustInventory").call(payload)
                            .addOnSuccessListener(res -> {
                                progressAccess.setVisibility(View.GONE);
                                Toast.makeText(this, "Điều chỉnh thành công!", Toast.LENGTH_SHORT).show();
                                loadSkus();
                            })
                            .addOnFailureListener(e -> {
                                progressAccess.setVisibility(View.GONE);
                                Toast.makeText(this, "Lỗi: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            });
                })
                .setNegativeButton("Hủy", null)
                .show();
    }
}
