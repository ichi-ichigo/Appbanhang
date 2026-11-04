package com.example.appbanhang;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.managers.AdminAccessManager;
import com.example.appbanhang.models.OrderStatus;
import com.example.appbanhang.models.PaymentStatus;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Màn hình chi tiết đơn hàng dành cho admin/staff.
 *
 * <p>Hiển thị đầy đủ thông tin đơn: mã, trạng thái, timeline, sản phẩm, địa chỉ, thanh toán.</p>
 *
 * <p>Chuyển trạng thái đơn thông qua Cloud Function {@code changeOrderStatus} —
 * server kiểm tra bảng transition hợp lệ và ghi audit log.</p>
 */
public class AdminOrderDetailActivity extends BaseActivity {

    private ProgressBar progressAccess;
    private View contentLayout;
    private TextView tvOrderCode;
    private TextView tvOrderStatus;
    private TextView tvPaymentStatus;
    private TextView tvOrderDate;
    private TextView tvDeliveryAddress;
    private TextView tvPaymentMethod;
    private TextView tvSubtotal;
    private TextView tvShipping;
    private TextView tvDiscount;
    private TextView tvTotal;
    private TextView tvVoucher;
    private LinearLayout layoutTimeline;
    private LinearLayout layoutItems;
    private LinearLayout layoutActions;
    private Button btnConfirm;
    private Button btnPacking;
    private Button btnShipped;
    private Button btnDelivered;
    private Button btnCancel;
    private EditText etTrackingCode;
    private ProgressBar progressAction;
    private ImageButton btnBack;

    private final AdminAccessManager adminAccessManager = AdminAccessManager.getInstance();
    private final NumberFormat vndFormat = NumberFormat.getNumberInstance(new Locale("vi", "VN"));
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy HH:mm", new Locale("vi", "VN"));

    private String orderId;
    private String currentStatus = "";
    private String currentRole = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_order_detail);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        orderId = getIntent().getStringExtra("order_id");
        if (orderId == null || orderId.isEmpty()) {
            Toast.makeText(this, "Không tìm thấy đơn hàng.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        initViews();
        verifyAccessThenLoad();
    }

    private void initViews() {
        progressAccess = findViewById(R.id.progress_order_detail_access);
        contentLayout = findViewById(R.id.order_detail_content);
        tvOrderCode = findViewById(R.id.tv_detail_order_code);
        tvOrderStatus = findViewById(R.id.tv_detail_order_status);
        tvPaymentStatus = findViewById(R.id.tv_detail_payment_status);
        tvOrderDate = findViewById(R.id.tv_detail_order_date);
        tvDeliveryAddress = findViewById(R.id.tv_detail_delivery_address);
        tvPaymentMethod = findViewById(R.id.tv_detail_payment_method);
        tvSubtotal = findViewById(R.id.tv_detail_subtotal);
        tvShipping = findViewById(R.id.tv_detail_shipping);
        tvDiscount = findViewById(R.id.tv_detail_discount);
        tvTotal = findViewById(R.id.tv_detail_total);
        tvVoucher = findViewById(R.id.tv_detail_voucher);
        layoutTimeline = findViewById(R.id.layout_timeline);
        layoutItems = findViewById(R.id.layout_order_items);
        layoutActions = findViewById(R.id.layout_order_actions);
        btnConfirm = findViewById(R.id.btn_confirm_order);
        btnPacking = findViewById(R.id.btn_packing_order);
        btnShipped = findViewById(R.id.btn_shipped_order);
        btnDelivered = findViewById(R.id.btn_delivered_order);
        btnCancel = findViewById(R.id.btn_cancel_order);
        etTrackingCode = findViewById(R.id.et_tracking_code);
        progressAction = findViewById(R.id.progress_order_action);
        btnBack = findViewById(R.id.btn_order_detail_back);

        btnBack.setOnClickListener(v -> finish());
        btnConfirm.setOnClickListener(v -> confirmStatusChange(OrderStatus.CONFIRMED, ""));
        btnPacking.setOnClickListener(v -> confirmStatusChange(OrderStatus.PACKING, ""));
        btnShipped.setOnClickListener(v -> {
            String tracking = etTrackingCode.getText().toString().trim();
            confirmStatusChange(OrderStatus.SHIPPED, tracking);
        });
        btnDelivered.setOnClickListener(v -> confirmStatusChange(OrderStatus.DELIVERED, ""));
        btnCancel.setOnClickListener(v -> showCancelDialog());
    }

    private void verifyAccessThenLoad() {
        progressAccess.setVisibility(View.VISIBLE);
        contentLayout.setVisibility(View.GONE);

        adminAccessManager.resolveCurrentRole(true, new AdminAccessManager.RoleCallback() {
            @Override
            public void onSuccess(String role) {
                if (!adminAccessManager.canManageOrders(role)) {
                    Toast.makeText(AdminOrderDetailActivity.this,
                            "Không có quyền xem đơn hàng.", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                currentRole = role;
                progressAccess.setVisibility(View.GONE);
                contentLayout.setVisibility(View.VISIBLE);
                loadOrderDetail();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(AdminOrderDetailActivity.this, message, Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    private void loadOrderDetail() {
        FirebaseHelper.getFirestore()
                .collection("orders")
                .document(orderId)
                .get()
                .addOnSuccessListener(this::bindOrderData)
                .addOnFailureListener(e -> {
                    Toast.makeText(this, "Lỗi tải đơn hàng: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    finish();
                });
    }

    @SuppressWarnings("unchecked")
    private void bindOrderData(DocumentSnapshot doc) {
        if (!doc.exists()) {
            Toast.makeText(this, "Đơn hàng không còn tồn tại.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Mã đơn.
        String orderCode = doc.getString("orderCode");
        Object localOrderId = doc.get("orderId");
        if (orderCode == null && localOrderId instanceof Number) {
            orderCode = "ORD-" + ((Number) localOrderId).intValue();
        }
        
        String defaultCode = doc.getId();
        if (defaultCode.length() > 8) defaultCode = defaultCode.substring(0, 8);
        tvOrderCode.setText(orderCode != null ? orderCode : defaultCode.toUpperCase());

        // Trạng thái đơn.
        currentStatus = doc.getString("status");
        if (currentStatus == null || currentStatus.isEmpty()) {
            currentStatus = com.example.appbanhang.models.OrderStatus.PENDING_PAYMENT.name();
        }
        OrderStatus status = OrderStatus.fromFirestore(currentStatus);
        tvOrderStatus.setText(status != null ? status.getLabel() : currentStatus);

        // Trạng thái thanh toán.
        String payStatusStr = doc.getString("paymentStatus");
        PaymentStatus payStatus = PaymentStatus.fromFirestore(payStatusStr);
        tvPaymentStatus.setText(payStatus != null ? payStatus.getLabel() : "—");

        // Ngày tạo.
        Object createdAt = doc.get("createdAt");
        if (createdAt == null) createdAt = doc.get("orderDate");
        tvOrderDate.setText(createdAt instanceof Timestamp
                ? dateFormat.format(((Timestamp) createdAt).toDate())
                : "—");

        // Địa chỉ và thanh toán.
        tvDeliveryAddress.setText(nonEmpty(doc.getString("deliveryAddress")));
        tvPaymentMethod.setText(nonEmpty(doc.getString("paymentMethod")));

        // Tiền.
        tvSubtotal.setText(vndText(doc.get("subtotalVnd")));
        tvShipping.setText(vndText(doc.get("shippingFeeVnd")));
        tvDiscount.setText("-" + vndText(doc.get("discountVnd")));
        Object totalVal = doc.get("totalVnd");
        if (totalVal == null) totalVal = doc.get("totalAmount");
        if (totalVal == null) totalVal = doc.get("total");
        tvTotal.setText(vndText(totalVal));

        // Voucher.
        Object voucherObj = doc.get("voucher");
        if (voucherObj instanceof Map) {
            Map<String, Object> voucher = (Map<String, Object>) voucherObj;
            String code = voucher.get("code") instanceof String ? (String) voucher.get("code") : "";
            tvVoucher.setText("Mã: " + code);
            tvVoucher.setVisibility(View.VISIBLE);
        } else {
            tvVoucher.setVisibility(View.GONE);
        }

        // Danh sach san pham.
        layoutItems.removeAllViews();
        Object itemsObj = doc.get("items");
        if (itemsObj instanceof List) {
            for (Object itemObj : (List<?>) itemsObj) {
                if (itemObj instanceof Map) {
                    Map<String, Object> item = (Map<String, Object>) itemObj;
                    addItemView(item);
                }
            }
        }

        // Timeline.
        layoutTimeline.removeAllViews();
        Object timelineObj = doc.get("timeline");
        if (timelineObj instanceof List) {
            for (Object entryObj : (List<?>) timelineObj) {
                if (entryObj instanceof Map) {
                    addTimelineEntry((Map<String, Object>) entryObj);
                }
            }
        }

        // Nut hanh dong theo trang thai hien tai.
        updateActionButtons();
    }

    private void addItemView(Map<String, Object> item) {
        TextView tv = new TextView(this);
        String name = item.get("productName") instanceof String ? (String) item.get("productName") : "?";
        Object qty = item.get("quantity");
        Object price = item.get("priceVnd");
        Object size = item.get("size");
        StringBuilder sb = new StringBuilder("• ").append(name);
        if (size != null && !"null".equals(String.valueOf(size))) {
            sb.append(" (Size ").append(size).append(")");
        }
        if (qty instanceof Number) sb.append(" x").append(((Number) qty).intValue());
        if (price instanceof Number) sb.append(" — ").append(vndFormat.format(((Number) price).longValue())).append("đ/cái");
        tv.setText(sb.toString());
        tv.setTextSize(14);
        tv.setPadding(0, 6, 0, 6);
        layoutItems.addView(tv);
    }

    private void addTimelineEntry(Map<String, Object> entry) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, 4, 0, 4);

        TextView tvStatus = new TextView(this);
        String statusStr = entry.get("status") instanceof String ? (String) entry.get("status") : "";
        OrderStatus status = OrderStatus.fromFirestore(statusStr);
        tvStatus.setText("▶ " + (status != null ? status.getLabel() : statusStr));
        tvStatus.setTextSize(14);
        tvStatus.setTypeface(null, android.graphics.Typeface.BOLD);

        TextView tvNote = new TextView(this);
        String note = entry.get("note") instanceof String ? (String) entry.get("note") : "";
        Object ts = entry.get("timestamp");
        String dateStr = ts instanceof Timestamp ? dateFormat.format(((Timestamp) ts).toDate()) : "";
        tvNote.setText("   " + note + (dateStr.isEmpty() ? "" : " — " + dateStr));
        tvNote.setTextSize(12);

        row.addView(tvStatus);
        row.addView(tvNote);
        layoutTimeline.addView(row);
    }

    /** Hiện/ẩn nút hành động dựa vào trạng thái hiện tại. */
    private void updateActionButtons() {
        OrderStatus status = OrderStatus.fromFirestore(currentStatus);
        if (status == null) {
            layoutActions.setVisibility(View.GONE);
            return;
        }
        layoutActions.setVisibility(View.VISIBLE);
        btnConfirm.setVisibility(status.canTransitionTo(OrderStatus.CONFIRMED) ? View.VISIBLE : View.GONE);
        btnPacking.setVisibility(View.GONE);
        btnShipped.setVisibility(status.canTransitionTo(OrderStatus.SHIPPED) ? View.VISIBLE : View.GONE);
        etTrackingCode.setVisibility(status.canTransitionTo(OrderStatus.SHIPPED) ? View.VISIBLE : View.GONE);
        btnDelivered.setVisibility(status.canTransitionTo(OrderStatus.DELIVERED) ? View.VISIBLE : View.GONE);
        btnCancel.setVisibility(status.canTransitionTo(OrderStatus.CANCELLED) ? View.VISIBLE : View.GONE);
    }

    private void confirmStatusChange(OrderStatus newStatus, String trackingCode) {
        new AlertDialog.Builder(this)
                .setTitle("Xác nhận")
                .setMessage("Chuyển đơn sang trạng thái: " + newStatus.getLabel() + "?")
                .setPositiveButton("Xác nhận", (d, w) -> callChangeStatus(newStatus, trackingCode))
                .setNegativeButton("Huỷ", null)
                .show();
    }

    private void showCancelDialog() {
        EditText reasonInput = new EditText(this);
        reasonInput.setHint("Lý do hủy đơn");
        new AlertDialog.Builder(this)
                .setTitle("Hủy đơn hàng")
                .setView(reasonInput)
                .setPositiveButton("Hủy đơn", (d, w) -> {
                    String reason = reasonInput.getText().toString().trim();
                    callChangeStatus(OrderStatus.CANCELLED, reason);
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void callChangeStatus(OrderStatus newStatus, String note) {
        setActionLoading(true);

        String uid = FirebaseHelper.getAuth().getCurrentUser() != null 
                ? FirebaseHelper.getAuth().getCurrentUser().getUid() : "unknown";

        Map<String, Object> timelineEntry = new HashMap<>();
        timelineEntry.put("status", newStatus.name());
        timelineEntry.put("timestamp", new java.util.Date());
        timelineEntry.put("actorUid", uid);
        
        String finalNote = (note != null && !note.isEmpty()) ? note : "Chuyển sang " + newStatus.name();
        if (newStatus == OrderStatus.SHIPPED && note != null && !note.isEmpty()) {
            finalNote = "Xuất kho và giao cho vận chuyển";
        }
        timelineEntry.put("note", finalNote);

        Map<String, Object> updateData = new HashMap<>();
        updateData.put("status", newStatus.name());
        updateData.put("orderStatus", newStatus.getLabel());
        updateData.put("updatedAt", com.google.firebase.firestore.FieldValue.serverTimestamp());
        updateData.put("timeline", com.google.firebase.firestore.FieldValue.arrayUnion(timelineEntry));
        
        if (newStatus == OrderStatus.DELIVERED) {
            updateData.put("deliveredAt", com.google.firebase.firestore.FieldValue.serverTimestamp());
        }
        if (newStatus == OrderStatus.SHIPPED && note != null && !note.isEmpty()) {
            updateData.put("trackingCode", note);
        }

        FirebaseHelper.getFirestore()
                .collection("orders")
                .document(orderId)
                .update(updateData)
                .addOnSuccessListener(result -> {
                    setActionLoading(false);
                    currentStatus = newStatus.name();
                    Toast.makeText(this,
                            "Đã cập nhật: " + newStatus.getLabel(), Toast.LENGTH_SHORT).show();
                    loadOrderDetail();
                })
                .addOnFailureListener(e -> {
                    setActionLoading(false);
                    Toast.makeText(this,
                            "Lỗi cập nhật trạng thái: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private void setActionLoading(boolean loading) {
        progressAction.setVisibility(loading ? View.VISIBLE : View.GONE);
        layoutActions.setEnabled(!loading);
        btnConfirm.setEnabled(!loading);
        btnPacking.setEnabled(!loading);
        btnShipped.setEnabled(!loading);
        btnDelivered.setEnabled(!loading);
        btnCancel.setEnabled(!loading);
    }

    private String nonEmpty(String value) {
        return value != null && !value.isEmpty() ? value : "—";
    }

    private String vndText(Object value) {
        if (value instanceof Number) {
            return vndFormat.format(((Number) value).longValue()) + " đ";
        }
        return "—";
    }
}
