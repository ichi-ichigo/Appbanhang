package com.example.appbanhang;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.appbanhang.managers.AdminAccessManager;
import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.models.OrderStatus;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.List;

/**
 * Màn hình danh sách đơn hàng dành cho admin/staff.
 *
 * <p>Đọc đơn từ Firestore với Firestore rules đã kiểm tra role từ custom claim.
 * Activity không exported và kiểm tra role lại ở onCreate.</p>
 *
 * <p>Hỗ trợ:</p>
 * <ul>
 *   <li>Lọc theo trạng thái đơn (Spinner).</li>
 *   <li>Tìm kiếm theo mã đơn (EditText prefix match).</li>
 *   <li>Phân trang lazy-load thêm khi cuộn xuống cuối.</li>
 * </ul>
 */
public class AdminOrderListActivity extends BaseActivity {

    private static final int PAGE_SIZE = 20;

    private ProgressBar progressAccess;
    private View contentLayout;
    private TextView tvEmptyOrders;
    private RecyclerView recyclerOrders;
    private Spinner spinnerStatus;
    private EditText etSearchCode;
    private ImageButton btnBack;
    private ProgressBar progressOrders;

    private final AdminAccessManager adminAccessManager = AdminAccessManager.getInstance();
    private final List<DocumentSnapshot> orderDocs = new ArrayList<>();
    private AdminOrderAdapter adapter;
    private DocumentSnapshot lastVisible;
    private boolean isLoading = false;
    private boolean hasMore = true;
    private String selectedStatus = ""; // Trống = tất cả.

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_order_list);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        initViews();
        verifyAccessThenLoad();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Refresh khi quay lại từ chi tiết (có thể vừa đổi trạng thái).
        if (contentLayout != null && contentLayout.getVisibility() == View.VISIBLE) {
            refreshList();
        }
    }

    private void initViews() {
        progressAccess = findViewById(R.id.progress_admin_order_access);
        contentLayout = findViewById(R.id.admin_order_content);
        tvEmptyOrders = findViewById(R.id.tv_empty_orders);
        recyclerOrders = findViewById(R.id.recycler_admin_orders);
        spinnerStatus = findViewById(R.id.spinner_order_status);
        etSearchCode = findViewById(R.id.et_search_order_code);
        btnBack = findViewById(R.id.btn_admin_order_back);
        progressOrders = findViewById(R.id.progress_orders_loading);

        btnBack.setOnClickListener(v -> finish());

        // Setup RecyclerView.
        adapter = new AdminOrderAdapter(orderDocs, this::openOrderDetail);
        recyclerOrders.setLayoutManager(new LinearLayoutManager(this));
        recyclerOrders.setAdapter(adapter);

        // Lazy load khi cuon den cuoi.
        recyclerOrders.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView rv, int dx, int dy) {
                if (!rv.canScrollVertically(1) && !isLoading && hasMore) {
                    loadNextPage();
                }
            }
        });

        // Setup Spinner trang thai.
        String[] statusOptions = {
                "Tất cả trạng thái",
                OrderStatus.PENDING.name(),
                OrderStatus.CONFIRMED.name(),
                OrderStatus.SHIPPED.name(),
                OrderStatus.DELIVERED.name(),
                OrderStatus.CANCELLED.name(),
        };
        String[] statusLabels = {
                "Tất cả trạng thái",
                OrderStatus.PENDING.getLabel(),
                OrderStatus.CONFIRMED.getLabel(),
                OrderStatus.SHIPPED.getLabel(),
                OrderStatus.DELIVERED.getLabel(),
                OrderStatus.CANCELLED.getLabel(),
        };
        ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, statusLabels);
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerStatus.setAdapter(spinnerAdapter);
        spinnerStatus.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectedStatus = position == 0 ? "" : statusOptions[position];
                refreshList();
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        // Tim kiem theo ma don.
        etSearchCode.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                refreshList();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void verifyAccessThenLoad() {
        progressAccess.setVisibility(View.VISIBLE);
        contentLayout.setVisibility(View.GONE);

        adminAccessManager.resolveCurrentRole(true, new AdminAccessManager.RoleCallback() {
            @Override
            public void onSuccess(String role) {
                if (!adminAccessManager.canManageOrders(role)) {
                    Toast.makeText(AdminOrderListActivity.this,
                            "Không có quyền xem đơn hàng.", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                progressAccess.setVisibility(View.GONE);
                contentLayout.setVisibility(View.VISIBLE);
                refreshList();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(AdminOrderListActivity.this, message, Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    /** Reset về trang đầu và tải lại. */
    private void refreshList() {
        orderDocs.clear();
        adapter.notifyDataSetChanged();
        lastVisible = null;
        hasMore = true;
        loadNextPage();
    }

    private void loadNextPage() {
        if (isLoading || !hasMore) return;
        isLoading = true;
        progressOrders.setVisibility(View.VISIBLE);

        Query query = FirebaseHelper.getFirestore()
                .collection("orders")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(PAGE_SIZE);

        // Lọc theo trạng thái nếu có chọn.
        if (!selectedStatus.isEmpty()) {
            query = FirebaseHelper.getFirestore()
                    .collection("orders")
                    .whereEqualTo("status", selectedStatus)
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(PAGE_SIZE);
        }

        if (lastVisible != null) {
            query = query.startAfter(lastVisible);
        }

        // Lọc orderCode theo prefix tìm kiếm (client-side vì Firestore không có full-text).
        final String searchKeyword = etSearchCode.getText().toString().trim().toUpperCase();

        query.get()
                .addOnSuccessListener(snapshots -> {
                    isLoading = false;
                    progressOrders.setVisibility(View.GONE);

                    List<DocumentSnapshot> page = snapshots.getDocuments();
                    hasMore = page.size() == PAGE_SIZE;
                    if (!page.isEmpty()) {
                        lastVisible = page.get(page.size() - 1);
                    }

                    for (DocumentSnapshot doc : page) {
                        // Loc them theo ma don phia client neu co tu khoa tim kiem.
                        if (!searchKeyword.isEmpty()) {
                            String orderCode = doc.getString("orderCode");
                            if (orderCode == null || !orderCode.toUpperCase().contains(searchKeyword)) {
                                continue;
                            }
                        }
                        orderDocs.add(doc);
                    }

                    adapter.notifyDataSetChanged();
                    tvEmptyOrders.setVisibility(orderDocs.isEmpty() ? View.VISIBLE : View.GONE);
                })
                .addOnFailureListener(e -> {
                    isLoading = false;
                    progressOrders.setVisibility(View.GONE);
                    Toast.makeText(this, "Lỗi tải đơn hàng: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void openOrderDetail(String orderId) {
        Intent intent = new Intent(this, AdminOrderDetailActivity.class);
        intent.putExtra("order_id", orderId);
        startActivity(intent);
    }
}
