package com.example.appbanhang;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.models.OrderStatus;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Màn hình chi tiết đơn hàng cho KHÁCH HÀNG.
 * Hiển thị realtime bằng Firestore snapshot listener.
 * Cho phép hủy đơn nếu đơn đang ở trạng thái PENDING hoặc CONFIRMED.
 */
public class MyOrderDetailActivity extends BaseActivity {

    public static final String EXTRA_ORDER_ID = "order_id";

    private ProgressBar progressOrderDetail;
    private ScrollView scrollOrderDetail;
    private TextView tvOrderId;
    private TextView tvOrderStatusBadge;
    private TextView tvOrderDate;
    private LinearLayout layoutOrderTimeline;
    private LinearLayout layoutOrderItems;
    private TextView tvOrderSubtotal;
    private TextView tvOrderShipping;
    private LinearLayout layoutDiscountRow;
    private TextView tvOrderDiscount;
    private TextView tvOrderTotal;
    private TextView tvOrderPayment;
    private TextView tvOrderAddress;
    private Button btnCancelOrder;
    private ImageButton btnBack;

    private final NumberFormat vndFormat = NumberFormat.getNumberInstance(new Locale("vi", "VN"));
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy HH:mm", new Locale("vi", "VN"));

    private String orderId;
    private ListenerRegistration snapshotListener;
    private String currentStatus = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_my_order_detail);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        orderId = getIntent().getStringExtra(EXTRA_ORDER_ID);
        if (orderId == null || orderId.isEmpty()) {
            Toast.makeText(this, "Không tìm thấy mã đơn hàng.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        initViews();
        startRealtimeListener();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (snapshotListener != null) {
            snapshotListener.remove();
        }
    }

    private void initViews() {
        progressOrderDetail = findViewById(R.id.progress_order_detail);
        scrollOrderDetail = findViewById(R.id.scroll_order_detail);
        tvOrderId = findViewById(R.id.tv_order_id);
        tvOrderStatusBadge = findViewById(R.id.tv_order_status_badge);
        tvOrderDate = findViewById(R.id.tv_order_date);
        layoutOrderTimeline = findViewById(R.id.layout_order_timeline);
        layoutOrderItems = findViewById(R.id.layout_order_items);
        tvOrderSubtotal = findViewById(R.id.tv_order_subtotal);
        tvOrderShipping = findViewById(R.id.tv_order_shipping);
        layoutDiscountRow = findViewById(R.id.layout_discount_row);
        tvOrderDiscount = findViewById(R.id.tv_order_discount);
        tvOrderTotal = findViewById(R.id.tv_order_total);
        tvOrderPayment = findViewById(R.id.tv_order_payment);
        tvOrderAddress = findViewById(R.id.tv_order_address);
        btnCancelOrder = findViewById(R.id.btn_cancel_order);
        btnBack = findViewById(R.id.btn_order_detail_back);

        btnBack.setOnClickListener(v -> finish());
        btnCancelOrder.setOnClickListener(v -> confirmCancelOrder());

        progressOrderDetail.setVisibility(View.VISIBLE);
        scrollOrderDetail.setVisibility(View.GONE);
    }

    /** Lắng nghe realtime — tự cập nhật khi admin thay đổi trạng thái */
    private void startRealtimeListener() {
        snapshotListener = FirebaseHelper.getFirestore()
                .collection("orders")
                .document(orderId)
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        progressOrderDetail.setVisibility(View.GONE);
                        Toast.makeText(this, "Lỗi tải đơn hàng: " + error.getMessage(), Toast.LENGTH_SHORT).show();
                        return;
                    }

                    if (snapshot == null || !snapshot.exists()) {
                        progressOrderDetail.setVisibility(View.GONE);
                        Toast.makeText(this, "Đơn hàng không tồn tại.", Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }

                    progressOrderDetail.setVisibility(View.GONE);
                    scrollOrderDetail.setVisibility(View.VISIBLE);
                    bindOrderData(snapshot);
                });
    }

    private void bindOrderData(DocumentSnapshot doc) {
        // Mã đơn
        tvOrderId.setText("#" + orderId.substring(0, Math.min(8, orderId.length())).toUpperCase());

        // Trạng thái
        currentStatus = doc.getString("status");
        if (currentStatus == null) currentStatus = "PENDING";
        OrderStatus status = OrderStatus.fromFirestore(currentStatus);
        String statusLabel = status != null ? status.getLabel() : currentStatus;
        tvOrderStatusBadge.setText(statusLabel);
        tvOrderStatusBadge.setBackgroundColor(getStatusColor(currentStatus));
        tvOrderStatusBadge.setTextColor(Color.WHITE);

        // Ngày đặt
        Object createdAtObj = doc.get("createdAt");
        if (createdAtObj instanceof Timestamp) {
            Date date = ((Timestamp) createdAtObj).toDate();
            tvOrderDate.setText(dateFormat.format(date));
        } else {
            tvOrderDate.setText("—");
        }

        // Timeline
        buildTimeline(doc);

        // Sản phẩm
        buildItemsList(doc);

        // Thanh toán
        Object subtotalObj = doc.get("subtotal");
        long subtotal = subtotalObj instanceof Number ? ((Number) subtotalObj).longValue() : 0;
        tvOrderSubtotal.setText(vndFormat.format(subtotal) + " đ");

        Object shippingObj = doc.get("shippingFee");
        long shipping = shippingObj instanceof Number ? ((Number) shippingObj).longValue() : 0;
        tvOrderShipping.setText(vndFormat.format(shipping) + " đ");

        Object discountObj = doc.get("discountAmount");
        long discount = discountObj instanceof Number ? ((Number) discountObj).longValue() : 0;
        if (discount > 0) {
            layoutDiscountRow.setVisibility(View.VISIBLE);
            tvOrderDiscount.setText("- " + vndFormat.format(discount) + " đ");
        } else {
            layoutDiscountRow.setVisibility(View.GONE);
        }

        Object totalObj = doc.get("total");
        long total = totalObj instanceof Number ? ((Number) totalObj).longValue() : (subtotal + shipping - discount);
        tvOrderTotal.setText(vndFormat.format(total) + " đ");

        String payment = doc.getString("paymentMethod");
        tvOrderPayment.setText(payment != null ? payment : "—");

        // Địa chỉ
        String address = doc.getString("deliveryAddress");
        tvOrderAddress.setText(address != null && !address.isEmpty() ? address : "Không có thông tin");

        // Nút hủy: chỉ hiện nếu đơn đang PENDING hoặc CONFIRMED
        boolean canCancel = "PENDING".equals(currentStatus) || "CONFIRMED".equals(currentStatus);
        btnCancelOrder.setVisibility(canCancel ? View.VISIBLE : View.GONE);
    }

    private void buildTimeline(DocumentSnapshot doc) {
        layoutOrderTimeline.removeAllViews();

        // Danh sách mốc trạng thái theo thứ tự
        String[][] stages = {
                {"PENDING",   "⏳", "Chờ xác nhận"},
                {"CONFIRMED", "✅", "Đã xác nhận"},
                {"PROCESSING","📦", "Đang chuẩn bị"},
                {"SHIPPED",   "🚚", "Đang giao hàng"},
                {"DELIVERED", "🎉", "Đã giao hàng"},
        };

        int currentIndex = -1;
        for (int i = 0; i < stages.length; i++) {
            if (stages[i][0].equals(currentStatus)) {
                currentIndex = i;
                break;
            }
        }

        // Nếu đã hủy
        if ("CANCELLED".equals(currentStatus)) {
            addTimelineRow("❌", "Đơn hàng đã bị hủy", true, true);
            return;
        }

        for (int i = 0; i < stages.length; i++) {
            boolean isDone = i <= currentIndex;
            boolean isCurrent = i == currentIndex;
            addTimelineRow(stages[i][1], stages[i][2], isDone, isCurrent);
        }
    }

    private void addTimelineRow(String icon, String label, boolean isDone, boolean isCurrent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 8, 0, 8);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView tvIcon = new TextView(this);
        tvIcon.setText(icon);
        tvIcon.setTextSize(18);
        tvIcon.setMinWidth(48);

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextSize(isCurrent ? 14 : 13);
        tvLabel.setTypeface(null, isCurrent ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        tvLabel.setTextColor(isDone
                ? getResources().getColor(R.color.primary, null)
                : getResources().getColor(R.color.text_secondary, null));

        row.addView(tvIcon);
        row.addView(tvLabel);
        layoutOrderTimeline.addView(row);
    }

    private void buildItemsList(DocumentSnapshot doc) {
        layoutOrderItems.removeAllViews();
        Object rawItems = doc.get("items");
        if (!(rawItems instanceof List<?>)) {
            addEmptyItemsNote();
            return;
        }

        List<?> items = (List<?>) rawItems;
        if (items.isEmpty()) {
            addEmptyItemsNote();
            return;
        }

        for (Object rawItem : items) {
            if (!(rawItem instanceof Map<?, ?>)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> item = (Map<String, Object>) rawItem;

            String name = item.get("name") instanceof String ? (String) item.get("name") : "Sản phẩm";
            long qty = item.get("quantity") instanceof Number ? ((Number) item.get("quantity")).longValue() : 1;
            long price = item.get("price") instanceof Number ? ((Number) item.get("price")).longValue() : 0;

            LinearLayout itemRow = new LinearLayout(this);
            itemRow.setOrientation(LinearLayout.HORIZONTAL);
            itemRow.setPadding(0, 8, 0, 8);

            TextView tvName = new TextView(this);
            tvName.setText(name + " × " + qty);
            tvName.setTextSize(13);
            tvName.setTextColor(getResources().getColor(R.color.text_primary, null));
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tvName.setLayoutParams(nameParams);

            TextView tvPrice = new TextView(this);
            tvPrice.setText(vndFormat.format(price * qty) + " đ");
            tvPrice.setTextSize(13);
            tvPrice.setTextColor(getResources().getColor(R.color.price, null));

            itemRow.addView(tvName);
            itemRow.addView(tvPrice);
            layoutOrderItems.addView(itemRow);

            // Divider
            View divider = new View(this);
            divider.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
            divider.setBackgroundColor(getResources().getColor(R.color.line, null));
            layoutOrderItems.addView(divider);
        }
    }

    private void addEmptyItemsNote() {
        TextView tvEmpty = new TextView(this);
        tvEmpty.setText("Không có thông tin sản phẩm");
        tvEmpty.setTextColor(getResources().getColor(R.color.text_secondary, null));
        tvEmpty.setPadding(0, 8, 0, 8);
        layoutOrderItems.addView(tvEmpty);
    }

    private void confirmCancelOrder() {
        new AlertDialog.Builder(this)
                .setTitle("Xác nhận hủy đơn")
                .setMessage("Bạn có chắc muốn hủy đơn hàng này không? Thao tác này không thể hoàn tác.")
                .setPositiveButton("Hủy đơn", (d, w) -> callCancelOrder())
                .setNegativeButton("Không", null)
                .show();
    }

    private void callCancelOrder() {
        btnCancelOrder.setEnabled(false);
        btnCancelOrder.setText("Đang hủy...");
        progressOrderDetail.setVisibility(View.VISIBLE);

        Map<String, Object> payload = new HashMap<>();
        payload.put("orderId", orderId);
        payload.put("reason", "Khách hàng tự hủy từ ứng dụng");

        FirebaseHelper.getFunctions().getHttpsCallable("cancelOrder").call(payload)
                .addOnSuccessListener(result -> {
                    progressOrderDetail.setVisibility(View.GONE);
                    Toast.makeText(this, "Đã hủy đơn hàng thành công.", Toast.LENGTH_SHORT).show();
                    // Snapshot listener sẽ tự cập nhật UI
                })
                .addOnFailureListener(e -> {
                    progressOrderDetail.setVisibility(View.GONE);
                    btnCancelOrder.setEnabled(true);
                    btnCancelOrder.setText("Hủy đơn hàng");
                    Toast.makeText(this, "Lỗi hủy đơn: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private int getStatusColor(String status) {
        if (status == null) return getResources().getColor(R.color.text_secondary, null);
        switch (status) {
            case "PENDING":    return Color.parseColor("#FF9800");
            case "CONFIRMED":  return Color.parseColor("#2196F3");
            case "PROCESSING": return Color.parseColor("#9C27B0");
            case "SHIPPED":    return Color.parseColor("#00BCD4");
            case "DELIVERED":  return Color.parseColor("#4CAF50");
            case "CANCELLED":  return Color.parseColor("#F44336");
            default:           return Color.parseColor("#607D8B");
        }
    }
}
