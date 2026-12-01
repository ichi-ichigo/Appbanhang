package com.example.appbanhang.smartcard.ui;

import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.appbanhang.BaseActivity;
import com.example.appbanhang.R;
import com.example.appbanhang.smartcard.model.VirtualCard;
import com.example.appbanhang.smartcard.service.VirtualCardManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AdminVirtualCardListActivity extends BaseActivity implements AdminVirtualCardAdapter.OnCardActionListener {

    private static final int FILTER_ALL = 0;
    private static final int FILTER_ACTIVE = 1;
    private static final int FILTER_BLOCKED = 2;

    private int currentFilter = FILTER_ALL;
    private String currentSearchKeyword = "";

    private TextView tvStatTotal, tvStatActive, tvStatBlocked;
    private EditText edtSearch;
    private Button btnFilterAll, btnFilterActive, btnFilterBlocked;
    private ProgressBar progressBar;
    private TextView tvEmpty;
    private RecyclerView rvCards;
    private AdminVirtualCardAdapter adapter;

    private List<VirtualCard> allCards = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_virtual_card_list);

        initViews();
        setupEvents();
        switchFilter(currentFilter);
        loadAllCards();
    }

    private void initViews() {
        ImageButton btnBack = findViewById(R.id.btnAdminCardBack);
        btnBack.setOnClickListener(v -> finish());

        tvStatTotal = findViewById(R.id.tvStatTotalCards);
        tvStatActive = findViewById(R.id.tvStatActiveCards);
        tvStatBlocked = findViewById(R.id.tvStatBlockedCards);

        edtSearch = findViewById(R.id.edtSearchCard);
        btnFilterAll = findViewById(R.id.btnFilterAll);
        btnFilterActive = findViewById(R.id.btnFilterActive);
        btnFilterBlocked = findViewById(R.id.btnFilterBlocked);

        progressBar = findViewById(R.id.progressBarAdminCards);
        tvEmpty = findViewById(R.id.tvEmptyAdminCards);
        rvCards = findViewById(R.id.rvAdminCards);

        rvCards.setLayoutManager(new LinearLayoutManager(this));
        adapter = new AdminVirtualCardAdapter(this, this);
        rvCards.setAdapter(adapter);
    }

    private void setupEvents() {
        findViewById(R.id.btnOpenAdminCardQrLookup).setOnClickListener(v ->
                startActivity(new Intent(this, CardQrLookupActivity.class)));
        // Tìm kiếm
        edtSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                currentSearchKeyword = s.toString().trim().toLowerCase(Locale.getDefault());
                applyFilterAndSearch();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        // Bộ lọc tab
        btnFilterAll.setOnClickListener(v -> switchFilter(FILTER_ALL));
        btnFilterActive.setOnClickListener(v -> switchFilter(FILTER_ACTIVE));
        btnFilterBlocked.setOnClickListener(v -> switchFilter(FILTER_BLOCKED));
    }

    private void switchFilter(int filter) {
        this.currentFilter = filter;

        btnFilterAll.setSelected(filter == FILTER_ALL);
        btnFilterActive.setSelected(filter == FILTER_ACTIVE);
        btnFilterBlocked.setSelected(filter == FILTER_BLOCKED);

        applyFilterAndSearch();
    }

    private void loadAllCards() {
        progressBar.setVisibility(View.VISIBLE);
        tvEmpty.setVisibility(View.GONE);

        VirtualCardManager.getInstance().getAllCards(new VirtualCardManager.CardListCallback() {
            @Override
            public void onSuccess(List<VirtualCard> cards) {
                progressBar.setVisibility(View.GONE);
                allCards = (cards != null) ? cards : new ArrayList<>();
                updateStatistics();
                applyFilterAndSearch();
            }

            @Override
            public void onError(String errorMessage) {
                progressBar.setVisibility(View.GONE);
                Toast.makeText(AdminVirtualCardListActivity.this, errorMessage, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updateStatistics() {
        int total = allCards.size();
        int active = 0;
        int blocked = 0;

        for (VirtualCard c : allCards) {
            if (c.isBlocked()) {
                blocked++;
            } else if (c.isActive()) {
                active++;
            }
        }

        tvStatTotal.setText(String.valueOf(total));
        tvStatActive.setText(String.valueOf(active));
        tvStatBlocked.setText(String.valueOf(blocked));
    }

    private void applyFilterAndSearch() {
        List<VirtualCard> filtered = new ArrayList<>();

        for (VirtualCard card : allCards) {
            // Kiểm tra trạng thái
            if (currentFilter == FILTER_ACTIVE && !card.isActive()) continue;
            if (currentFilter == FILTER_BLOCKED && !card.isBlocked()) continue;

            // Kiểm tra từ khóa tìm kiếm
            if (!currentSearchKeyword.isEmpty()) {
                String cardId = card.getCardId() != null ? card.getCardId().toLowerCase(Locale.getDefault()) : "";
                String name = card.getCustomerName() != null ? card.getCustomerName().toLowerCase(Locale.getDefault()) : "";
                if (!cardId.contains(currentSearchKeyword) && !name.contains(currentSearchKeyword)) {
                    continue;
                }
            }

            filtered.add(card);
        }

        adapter.setCards(filtered);
        tvEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onUnlock(VirtualCard card) {
        new AlertDialog.Builder(this)
                .setTitle("🔓 Mở khóa thẻ thành viên")
                .setMessage("Bạn có chắc chắn muốn mở khóa cho thẻ " + card.getCardId() + " (" + card.getCustomerName() + ")?\n\nSố lần nhập sai PIN sẽ được đặt lại về 0 và thẻ sẽ hoạt động bình thường.")
                .setPositiveButton("Mở khóa ngay", (dialog, which) -> {
                    progressBar.setVisibility(View.VISIBLE);
                    VirtualCardManager.getInstance().unlockCard(card.getCardId(), new VirtualCardManager.SimpleCallback() {
                        @Override
                        public void onSuccess() {
                            progressBar.setVisibility(View.GONE);
                            Toast.makeText(AdminVirtualCardListActivity.this, "Đã mở khóa thẻ thành công!", Toast.LENGTH_SHORT).show();
                            loadAllCards();
                        }

                        @Override
                        public void onError(String errorMessage) {
                            progressBar.setVisibility(View.GONE);
                            Toast.makeText(AdminVirtualCardListActivity.this, errorMessage, Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    @Override
    public void onLock(VirtualCard card) {
        new AlertDialog.Builder(this)
                .setTitle("🔒 Tạm khóa thẻ")
                .setMessage("Bạn có chắc muốn tạm khóa thẻ " + card.getCardId() + " (" + card.getCustomerName() + ")?\n\nKhách hàng sẽ không thể nạp tiền hoặc thanh toán cho đến khi được Admin mở lại.")
                .setPositiveButton("Khóa thẻ", (dialog, which) -> {
                    progressBar.setVisibility(View.VISIBLE);
                    VirtualCardManager.getInstance().lockCard(card.getCardId(), new VirtualCardManager.SimpleCallback() {
                        @Override
                        public void onSuccess() {
                            progressBar.setVisibility(View.GONE);
                            Toast.makeText(AdminVirtualCardListActivity.this, "Đã tạm khóa thẻ an toàn!", Toast.LENGTH_SHORT).show();
                            loadAllCards();
                        }

                        @Override
                        public void onError(String errorMessage) {
                            progressBar.setVisibility(View.GONE);
                            Toast.makeText(AdminVirtualCardListActivity.this, errorMessage, Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    @Override
    public void onDetails(VirtualCard card) {
        new AlertDialog.Builder(this)
                .setTitle("Chi tiết thẻ thành viên")
                .setMessage(AdminCardDetails.describe(card))
                .setPositiveButton("Đóng", null)
                .show();
    }
}
