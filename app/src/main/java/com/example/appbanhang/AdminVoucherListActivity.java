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

import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.managers.AdminAccessManager;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.List;

/**
 * Màn hình danh sách voucher cho Admin (Role Marketing hoặc Super Admin).
 */
public class AdminVoucherListActivity extends BaseActivity {

    private static final int PAGE_SIZE = 20;

    private ProgressBar progressAccess;
    private View contentLayout;
    private TextView tvEmptyVouchers;
    private RecyclerView recyclerVouchers;
    private Spinner spinnerStatus;
    private EditText etSearch;
    private ImageButton btnBack;
    private ProgressBar progressVouchers;
    private FloatingActionButton fabAdd;

    private final AdminAccessManager adminAccessManager = AdminAccessManager.getInstance();
    private final List<DocumentSnapshot> voucherDocs = new ArrayList<>();
    private AdminVoucherAdapter adapter;
    private DocumentSnapshot lastVisible;
    private boolean isLoading = false;
    private boolean hasMore = true;
    private String selectedStatus = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_voucher_list);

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
        if (contentLayout != null && contentLayout.getVisibility() == View.VISIBLE) {
            refreshList();
        }
    }

    private void initViews() {
        progressAccess = findViewById(R.id.progress_admin_voucher_access);
        contentLayout = findViewById(R.id.admin_voucher_content);
        tvEmptyVouchers = findViewById(R.id.tv_empty_vouchers);
        recyclerVouchers = findViewById(R.id.recycler_admin_vouchers);
        spinnerStatus = findViewById(R.id.spinner_voucher_status);
        etSearch = findViewById(R.id.et_search_voucher);
        btnBack = findViewById(R.id.btn_admin_voucher_back);
        progressVouchers = findViewById(R.id.progress_vouchers_loading);
        fabAdd = findViewById(R.id.fab_add_voucher);

        btnBack.setOnClickListener(v -> finish());
        fabAdd.setOnClickListener(v -> openVoucherDetail(null));

        adapter = new AdminVoucherAdapter(voucherDocs, this::openVoucherDetail);
        recyclerVouchers.setLayoutManager(new LinearLayoutManager(this));
        recyclerVouchers.setAdapter(adapter);
        recyclerVouchers.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView rv, int dx, int dy) {
                if (!rv.canScrollVertically(1) && !isLoading && hasMore) {
                    loadNextPage();
                }
            }
        });

        String[] statusOptions = {"Tất cả trạng thái", "ACTIVE", "EXPIRED", "DRAFT"};
        ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, statusOptions);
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

        etSearch.addTextChangedListener(new TextWatcher() {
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
                // Tạm thời cho phép admin/super_admin hoặc role marketing quản lý voucher
                if (!AdminAccessManager.ROLE_SUPER_ADMIN.equals(role)
                        && !AdminAccessManager.ROLE_ADMIN.equals(role)
                        && !"marketing".equals(role)) {
                    Toast.makeText(AdminVoucherListActivity.this,
                            "Không có quyền quản lý khuyến mãi.", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                progressAccess.setVisibility(View.GONE);
                contentLayout.setVisibility(View.VISIBLE);
                refreshList();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(AdminVoucherListActivity.this, message, Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    private void refreshList() {
        voucherDocs.clear();
        adapter.notifyDataSetChanged();
        lastVisible = null;
        hasMore = true;
        loadNextPage();
    }

    private void loadNextPage() {
        if (isLoading || !hasMore) return;
        isLoading = true;
        progressVouchers.setVisibility(View.VISIBLE);

        Query query = FirebaseHelper.getFirestore()
                .collection("vouchers")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(PAGE_SIZE);

        if (!selectedStatus.isEmpty()) {
            query = FirebaseHelper.getFirestore()
                    .collection("vouchers")
                    .whereEqualTo("status", selectedStatus)
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(PAGE_SIZE);
        }

        if (lastVisible != null) {
            query = query.startAfter(lastVisible);
        }

        final String searchKeyword = etSearch.getText().toString().trim().toUpperCase();

        query.get()
                .addOnSuccessListener(snapshots -> {
                    isLoading = false;
                    progressVouchers.setVisibility(View.GONE);

                    List<DocumentSnapshot> page = snapshots.getDocuments();
                    hasMore = page.size() == PAGE_SIZE;
                    if (!page.isEmpty()) {
                        lastVisible = page.get(page.size() - 1);
                    }

                    for (DocumentSnapshot doc : page) {
                        if (!searchKeyword.isEmpty()) {
                            String code = doc.getString("code");
                            if (code == null || !code.toUpperCase().contains(searchKeyword)) {
                                continue;
                            }
                        }
                        voucherDocs.add(doc);
                    }

                    adapter.notifyDataSetChanged();
                    tvEmptyVouchers.setVisibility(voucherDocs.isEmpty() ? View.VISIBLE : View.GONE);
                })
                .addOnFailureListener(e -> {
                    isLoading = false;
                    progressVouchers.setVisibility(View.GONE);
                    Toast.makeText(this, "Lỗi tải dữ liệu: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void openVoucherDetail(String voucherId) {
        Intent intent = new Intent(this, AdminVoucherDetailActivity.class);
        if (voucherId != null) {
            intent.putExtra("voucher_id", voucherId);
        }
        startActivity(intent);
    }
}
