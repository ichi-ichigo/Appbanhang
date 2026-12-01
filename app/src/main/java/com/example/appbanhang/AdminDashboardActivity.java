package com.example.appbanhang;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.managers.AdminAccessManager;
import com.google.firebase.functions.HttpsCallableResult;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.Map;

/**
 * Native entry point for the administrative area. This Activity is not
 * exported and verifies Firebase Auth custom claims on every entry, so a
 * customer cannot gain access by manually starting the Activity.
 */
public class AdminDashboardActivity extends BaseActivity {

    private View adminContent;
    private ProgressBar progressAccess;
    private TextView tvRole;
    private TextView tvPendingOrders;
    private TextView tvProcessingOrders;
    private TextView tvRevenue;
    private TextView tvLowStock;
    private ImageButton btnBack;
    private Button btnGoOrders;
    private final AdminAccessManager adminAccessManager = AdminAccessManager.getInstance();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_dashboard);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (view, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        adminContent = findViewById(R.id.admin_content);
        progressAccess = findViewById(R.id.admin_access_progress);
        tvRole = findViewById(R.id.txt_admin_role);
        tvPendingOrders = findViewById(R.id.txt_admin_pending_orders);
        tvProcessingOrders = findViewById(R.id.txt_admin_processing_orders);
        tvRevenue = findViewById(R.id.txt_admin_revenue);
        tvLowStock = findViewById(R.id.txt_admin_low_stock);
        btnBack = findViewById(R.id.btn_admin_back);
        btnBack.setOnClickListener(view -> finish());

        btnGoOrders = findViewById(R.id.btn_admin_go_orders);

        Button btnGoUsers = findViewById(R.id.btn_admin_go_users);
        if (btnGoUsers != null) {
            btnGoUsers.setOnClickListener(view ->
                    startActivity(new Intent(AdminDashboardActivity.this, AdminUserListActivity.class)));
        }
        if (btnGoOrders != null) {
            btnGoOrders.setOnClickListener(view ->
                    startActivity(new Intent(AdminDashboardActivity.this, AdminOrderListActivity.class)));
        }

        Button btnGoProducts = findViewById(R.id.btn_admin_go_products);
        if (btnGoProducts != null) {
            btnGoProducts.setOnClickListener(view ->
                    startActivity(new Intent(AdminDashboardActivity.this, AdminProductListActivity.class)));
        }

        Button btnGoVouchers = findViewById(R.id.btn_admin_go_vouchers);
        if (btnGoVouchers != null) {
            btnGoVouchers.setOnClickListener(view ->
                    startActivity(new Intent(AdminDashboardActivity.this, AdminVoucherListActivity.class)));
        }

        Button btnGoAuditLogs = findViewById(R.id.btn_admin_go_audit_logs);
        if (btnGoAuditLogs != null) {
            btnGoAuditLogs.setOnClickListener(view ->
                    startActivity(new Intent(AdminDashboardActivity.this, AdminAuditLogListActivity.class)));
        }

                Button btnGoCards = findViewById(R.id.btn_admin_go_cards);
        if (btnGoCards != null) {
            btnGoCards.setOnClickListener(view ->
                    startActivity(new Intent(AdminDashboardActivity.this, com.example.appbanhang.smartcard.ui.AdminVirtualCardListActivity.class)));
        }

        verifyAccessAndLoad();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (adminContent != null && adminContent.getVisibility() == View.VISIBLE) {
            // The token can have changed while the app was in the background.
            verifyAccessAndLoad();
        }
    }

    private void verifyAccessAndLoad() {
        adminContent.setVisibility(View.GONE);
        progressAccess.setVisibility(View.VISIBLE);

        adminAccessManager.resolveCurrentRole(true, new AdminAccessManager.RoleCallback() {
            @Override
            public void onSuccess(String role) {
                if (!adminAccessManager.isAdminRole(role)) {
                    Toast.makeText(AdminDashboardActivity.this,
                            "Tài khoản này không có quyền quản trị.", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }

                tvRole.setText(adminAccessManager.getRoleLabel(role));
                adminContent.setVisibility(View.VISIBLE);
                progressAccess.setVisibility(View.GONE);
                loadDashboardMetrics(role);
            }

            @Override
            public void onError(String message) {
                Toast.makeText(AdminDashboardActivity.this, message, Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    private void loadDashboardMetrics(String role) {
        tvPendingOrders.setText("Đang tải...");
        tvProcessingOrders.setText("Đang tải...");
        tvRevenue.setText("Đang tải...");
        tvLowStock.setText("Đang tải...");

        // Tính toán thống kê đơn hàng và doanh thu
        FirebaseHelper.getFirestore().collection("orders").get()
            .addOnSuccessListener(querySnapshot -> {
                long pending = 0;
                long processing = 0;
                long revenue = 0;

                for (com.google.firebase.firestore.DocumentSnapshot doc : querySnapshot.getDocuments()) {
                    String status = doc.getString("status");
                    if (status == null || status.isEmpty()) {
                        status = com.example.appbanhang.models.OrderStatus.PENDING_PAYMENT.name();
                    }
                    status = status.toUpperCase();
                    
                    if (status.equals(com.example.appbanhang.models.OrderStatus.PENDING_PAYMENT.name())) {
                        pending++;
                    } else if (status.equals(com.example.appbanhang.models.OrderStatus.CONFIRMED.name()) || 
                               status.equals(com.example.appbanhang.models.OrderStatus.PACKING.name()) ||
                               status.equals(com.example.appbanhang.models.OrderStatus.SHIPPED.name())) {
                        processing++;
                    }

                    if (!status.equals(com.example.appbanhang.models.OrderStatus.CANCELLED.name())) {
                        Object totalVnd = doc.get("totalVnd");
                        Object totalAmount = doc.get("totalAmount"); // Fallback
                        if (totalVnd instanceof Number) {
                            revenue += ((Number) totalVnd).longValue();
                        } else if (totalAmount instanceof Number) {
                            revenue += ((Number) totalAmount).longValue();
                        }
                    }
                }
                tvPendingOrders.setText(String.valueOf(pending));
                tvProcessingOrders.setText(String.valueOf(processing));
                tvRevenue.setText(formatVnd(revenue));
            })
            .addOnFailureListener(e -> showMetricsError());

        // Tính toán sản phẩm tồn kho thấp (đơn giản hoá vì app không có collection skus rõ ràng)
        // Mặc định hiện 0
        tvLowStock.setText("0");
    }

    @SuppressWarnings("unchecked")
    private void bindDashboardMetrics(HttpsCallableResult result) {
        if (!(result.getData() instanceof Map)) {
            showMetricsError();
            return;
        }

        Map<String, Object> metrics = (Map<String, Object>) result.getData();
        tvPendingOrders.setText(metricText(metrics.get("pendingOrders")));
        tvProcessingOrders.setText(metricText(metrics.get("processingOrders")));

        Object revenue = metrics.get("estimatedRevenue");
        tvRevenue.setText(revenue instanceof Number
                ? formatVnd(((Number) revenue).longValue())
                : "Không có quyền");

        tvLowStock.setText(metricText(metrics.get("lowStockProducts")));
    }

    private String metricText(Object value) {
        return value instanceof Number ? String.valueOf(((Number) value).longValue()) : "Không có quyền";
    }

    private void showMetricsError() {
        tvPendingOrders.setText("Không tải được");
        tvProcessingOrders.setText("Không tải được");
        tvRevenue.setText("Không tải được");
        tvLowStock.setText("Không tải được");
    }

    private String formatVnd(long amount) {
        return NumberFormat.getNumberInstance(new Locale("vi", "VN")).format(amount) + " đ";
    }
}
