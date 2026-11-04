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
import com.example.appbanhang.models.ProductStatus;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.List;

/**
 * Màn hình danh sách sản phẩm dành cho admin/staff quản lý kho.
 *
 * <p>Kiểm tra quyền `canManageInventory` qua {@link AdminAccessManager}.</p>
 */
public class AdminProductListActivity extends BaseActivity {

    private static final int PAGE_SIZE = 20;

    private ProgressBar progressAccess;
    private View contentLayout;
    private TextView tvEmptyProducts;
    private RecyclerView recyclerProducts;
    private Spinner spinnerStatus;
    private EditText etSearch;
    private ImageButton btnBack;
    private ProgressBar progressProducts;
    private FloatingActionButton fabAdd;

    private final AdminAccessManager adminAccessManager = AdminAccessManager.getInstance();
    private final List<DocumentSnapshot> productDocs = new ArrayList<>();
    private AdminProductAdapter adapter;
    private DocumentSnapshot lastVisible;
    private boolean isLoading = false;
    private boolean hasMore = true;
    private String selectedStatus = ""; // Rỗng = tất cả

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_product_list);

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
        progressAccess = findViewById(R.id.progress_admin_product_access);
        contentLayout = findViewById(R.id.admin_product_content);
        tvEmptyProducts = findViewById(R.id.tv_empty_products);
        recyclerProducts = findViewById(R.id.recycler_admin_products);
        spinnerStatus = findViewById(R.id.spinner_product_status);
        etSearch = findViewById(R.id.et_search_product);
        btnBack = findViewById(R.id.btn_admin_product_back);
        progressProducts = findViewById(R.id.progress_products_loading);
        fabAdd = findViewById(R.id.fab_add_product);

        btnBack.setOnClickListener(v -> finish());
        fabAdd.setOnClickListener(v -> openProductDetail(null)); // null = tao moi

        // Adapter & RecyclerView
        adapter = new AdminProductAdapter(productDocs, this::openProductDetail);
        recyclerProducts.setLayoutManager(new LinearLayoutManager(this));
        recyclerProducts.setAdapter(adapter);
        recyclerProducts.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView rv, int dx, int dy) {
                if (!rv.canScrollVertically(1) && !isLoading && hasMore) {
                    loadNextPage();
                }
            }
        });

        // Spinner trang thai
        String[] statusOptions = {
                "Tất cả trạng thái",
                ProductStatus.DRAFT.name(),
                ProductStatus.ACTIVE.name(),
                ProductStatus.HIDDEN.name(),
                ProductStatus.ARCHIVED.name()
        };
        String[] statusLabels = {
                "Tất cả trạng thái",
                ProductStatus.DRAFT.getLabel(),
                ProductStatus.ACTIVE.getLabel(),
                ProductStatus.HIDDEN.getLabel(),
                ProductStatus.ARCHIVED.getLabel()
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

        // Search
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
                if (!adminAccessManager.canManageInventory(role)) {
                    Toast.makeText(AdminProductListActivity.this,
                            "Không có quyền quản lý sản phẩm.", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                progressAccess.setVisibility(View.GONE);
                contentLayout.setVisibility(View.VISIBLE);
                refreshList();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(AdminProductListActivity.this, message, Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    private void refreshList() {
        productDocs.clear();
        adapter.notifyDataSetChanged();
        lastVisible = null;
        hasMore = true;
        loadNextPage();
    }

    private void loadNextPage() {
        if (isLoading || !hasMore) return;
        isLoading = true;
        progressProducts.setVisibility(View.VISIBLE);

        Query query = FirebaseHelper.getFirestore()
                .collection("products")
                .orderBy("id", Query.Direction.ASCENDING)
                .limit(PAGE_SIZE);

        if (!selectedStatus.isEmpty()) {
            query = FirebaseHelper.getFirestore()
                    .collection("products")
                    .whereEqualTo("status", selectedStatus)
                    .orderBy("id", Query.Direction.ASCENDING)
                    .limit(PAGE_SIZE);
        }

        if (lastVisible != null) {
            query = query.startAfter(lastVisible);
        }

        // Search client-side do Firestore không có full text search tốt.
        final String searchKeyword = etSearch.getText().toString().trim().toLowerCase();

        query.get()
                .addOnSuccessListener(snapshots -> {
                    isLoading = false;
                    progressProducts.setVisibility(View.GONE);

                    List<DocumentSnapshot> page = snapshots.getDocuments();
                    hasMore = page.size() == PAGE_SIZE;
                    if (!page.isEmpty()) {
                        lastVisible = page.get(page.size() - 1);
                    }

                    for (DocumentSnapshot doc : page) {
                        if (!searchKeyword.isEmpty()) {
                            String name = doc.getString("name");
                            if (name == null || !name.toLowerCase().contains(searchKeyword)) {
                                continue;
                            }
                        }
                        productDocs.add(doc);
                    }

                    adapter.notifyDataSetChanged();
                    tvEmptyProducts.setVisibility(productDocs.isEmpty() ? View.VISIBLE : View.GONE);
                })
                .addOnFailureListener(e -> {
                    isLoading = false;
                    progressProducts.setVisibility(View.GONE);
                    Toast.makeText(this, "Lỗi tải dữ liệu: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void openProductDetail(String productId) {
        Intent intent = new Intent(this, AdminProductDetailActivity.class);
        if (productId != null) {
            intent.putExtra("product_id", productId);
        }
        startActivity(intent);
    }
}
