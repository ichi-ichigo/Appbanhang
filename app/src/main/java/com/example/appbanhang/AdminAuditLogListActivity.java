package com.example.appbanhang;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ProgressBar;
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
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.List;

/**
 * Màn hình xem Audit Log dành riêng cho Super Admin hoặc Admin.
 */
public class AdminAuditLogListActivity extends BaseActivity {

    private static final int PAGE_SIZE = 30;

    private ProgressBar progressAccess;
    private View contentLayout;
    private TextView tvEmptyLogs;
    private RecyclerView recyclerLogs;
    private ImageButton btnBack;
    private ProgressBar progressLogs;

    private final AdminAccessManager adminAccessManager = AdminAccessManager.getInstance();
    private final List<DocumentSnapshot> logDocs = new ArrayList<>();
    private AdminAuditLogAdapter adapter;
    private DocumentSnapshot lastVisible;
    private boolean isLoading = false;
    private boolean hasMore = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_audit_log_list);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        initViews();
        verifyAccessThenLoad();
    }

    private void initViews() {
        progressAccess = findViewById(R.id.progress_admin_audit_log_access);
        contentLayout = findViewById(R.id.admin_audit_log_content);
        tvEmptyLogs = findViewById(R.id.tv_empty_audit_logs);
        recyclerLogs = findViewById(R.id.recycler_admin_audit_logs);
        btnBack = findViewById(R.id.btn_admin_audit_log_back);
        progressLogs = findViewById(R.id.progress_audit_logs_loading);

        btnBack.setOnClickListener(v -> finish());

        adapter = new AdminAuditLogAdapter(logDocs);
        recyclerLogs.setLayoutManager(new LinearLayoutManager(this));
        recyclerLogs.setAdapter(adapter);
        recyclerLogs.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView rv, int dx, int dy) {
                if (!rv.canScrollVertically(1) && !isLoading && hasMore) {
                    loadNextPage();
                }
            }
        });
    }

    private void verifyAccessThenLoad() {
        progressAccess.setVisibility(View.VISIBLE);
        contentLayout.setVisibility(View.GONE);

        adminAccessManager.resolveCurrentRole(true, new AdminAccessManager.RoleCallback() {
            @Override
            public void onSuccess(String role) {
                if (!AdminAccessManager.ROLE_SUPER_ADMIN.equals(role)
                        && !AdminAccessManager.ROLE_ADMIN.equals(role)) {
                    Toast.makeText(AdminAuditLogListActivity.this,
                            "Chỉ Admin hoặc Super Admin mới có quyền xem Audit Logs.", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                progressAccess.setVisibility(View.GONE);
                contentLayout.setVisibility(View.VISIBLE);
                loadNextPage();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(AdminAuditLogListActivity.this, message, Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    private void loadNextPage() {
        if (isLoading || !hasMore) return;
        isLoading = true;
        progressLogs.setVisibility(View.VISIBLE);

        Query query = FirebaseHelper.getFirestore()
                .collection("auditLogs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(PAGE_SIZE);

        if (lastVisible != null) {
            query = query.startAfter(lastVisible);
        }

        query.get()
                .addOnSuccessListener(snapshots -> {
                    isLoading = false;
                    progressLogs.setVisibility(View.GONE);

                    List<DocumentSnapshot> page = snapshots.getDocuments();
                    hasMore = page.size() == PAGE_SIZE;
                    if (!page.isEmpty()) {
                        lastVisible = page.get(page.size() - 1);
                    }

                    logDocs.addAll(page);
                    adapter.notifyDataSetChanged();
                    
                    tvEmptyLogs.setVisibility(logDocs.isEmpty() ? View.VISIBLE : View.GONE);
                })
                .addOnFailureListener(e -> {
                    isLoading = false;
                    progressLogs.setVisibility(View.GONE);
                    Toast.makeText(this, "Lỗi tải log: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }
}
