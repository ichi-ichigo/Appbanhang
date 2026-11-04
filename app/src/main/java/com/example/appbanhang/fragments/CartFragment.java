package com.example.appbanhang.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.appbanhang.BillingAddressActivity;
import com.example.appbanhang.R;
import com.example.appbanhang.adapters.CartAdapter;
import com.example.appbanhang.firebase.FirestoreRepository;
import com.example.appbanhang.managers.CartManager;
import com.example.appbanhang.models.CartItem;
import com.example.appbanhang.models.Voucher;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class CartFragment extends Fragment {

    private RecyclerView recyclerCart;
    private CartAdapter cartAdapter;
    private TextView tvSubtotal;
    private TextView tvShipping;
    private TextView tvTotal;
    private TextView tvVoucherStatus;
    private TextView txtCartEmpty;
    private EditText etPromoCode;
    private Button btnCheckout;
    private Button btnApplyPromo;
    private Button btnChooseVoucher;

    private CartManager cartManager;
    private FirestoreRepository firestoreRepository;
    private final List<Voucher> vouchers = new ArrayList<>();
    private boolean vouchersLoading = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_cart, container, false);

        initializeViews(view);
        initializeManagers();
        setupRecyclerView();
        updateTotals();
        setupListeners();
        loadVouchers();

        return view;
    }

    private void initializeViews(View view) {
        recyclerCart = view.findViewById(R.id.recycler_cart_items);
        txtCartEmpty = view.findViewById(R.id.txt_cart_empty);
        tvSubtotal = view.findViewById(R.id.txt_subtotal);
        tvShipping = view.findViewById(R.id.txt_shipping_fee);
        tvTotal = view.findViewById(R.id.txt_total);
        tvVoucherStatus = view.findViewById(R.id.txt_voucher_status);
        etPromoCode = view.findViewById(R.id.et_promo_code);
        btnCheckout = view.findViewById(R.id.btn_checkout);
        btnApplyPromo = view.findViewById(R.id.btn_apply_promo);
        btnChooseVoucher = view.findViewById(R.id.btn_choose_voucher);
    }

    private void initializeManagers() {
        cartManager = CartManager.getInstance();
        firestoreRepository = FirestoreRepository.getInstance();
        syncCartItems();
    }

    private void syncCartItems() {
        if (cartManager == null) return;
        cartManager.syncCart(new CartManager.CartSyncCallback() {
            @Override
            public void onSuccess() {
                if (!isAdded()) return;
                refreshCartUi();
            }

            @Override
            public void onError(String message) {
                if (!isAdded()) return;
                refreshCartUi();
            }
        });
    }

    private void refreshCartUi() {
        if (cartAdapter != null) {
            cartAdapter.notifyDataSetChanged();
        }
        updateTotals();
        refreshVoucherStatus();
    }

    private void setupRecyclerView() {
        if (recyclerCart == null || getContext() == null) return;
        recyclerCart.setLayoutManager(new LinearLayoutManager(getContext()));

        List<CartItem> cartItems = cartManager.getAllItems();
        cartAdapter = new CartAdapter(cartItems, getContext());
        cartAdapter.setOnCartItemListener(new CartAdapter.OnCartItemListener() {
            @Override
            public void onQuantityChanged(CartItem item, int newQuantity) {
                cartManager.updateQuantity(item, newQuantity);
                reapplyCurrentVoucher(false);
                updateTotals();
            }

            @Override
            public void onItemRemoved(CartItem item) {
                cartManager.removeFromCart(item);
                reapplyCurrentVoucher(false);
                updateTotals();
            }
        });
        recyclerCart.setAdapter(cartAdapter);
    }

    private void updateTotals() {
        if (cartManager == null) return;
        boolean empty = cartManager.isEmpty();
        if (txtCartEmpty != null && recyclerCart != null) {
            txtCartEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
            recyclerCart.setVisibility(empty ? View.GONE : View.VISIBLE);
        }

        double subtotal = cartManager.getTotalPrice();
        double shipping = empty ? 0 : cartManager.getShippingFee();
        double total = subtotal + shipping - cartManager.getDiscount();

        if (tvSubtotal != null) tvSubtotal.setText(formatCurrency(subtotal));
        if (tvShipping != null) tvShipping.setText(formatCurrency(shipping));
        if (tvTotal != null) tvTotal.setText(formatCurrency(total));
    }

    private void setupListeners() {
        if (btnApplyPromo != null) btnApplyPromo.setOnClickListener(v -> applyPromoCode());
        if (btnChooseVoucher != null) btnChooseVoucher.setOnClickListener(v -> showVoucherPicker());
        if (btnCheckout != null) {
            btnCheckout.setOnClickListener(v -> {
                if (cartManager.getAllItems().isEmpty()) {
                    if (getContext() != null) {
                        Toast.makeText(getContext(), "Giỏ hàng trống", Toast.LENGTH_SHORT).show();
                    }
                    return;
                }
                startActivity(new Intent(getContext(), BillingAddressActivity.class));
            });
        }
    }

    private void loadVouchers() {
        vouchersLoading = true;
        if (btnChooseVoucher != null) btnChooseVoucher.setEnabled(false);
        if (tvVoucherStatus != null) tvVoucherStatus.setText("Đang tải voucher...");

        firestoreRepository.fetchVouchers(new FirestoreRepository.VouchersCallback() {
            @Override
            public void onSuccess(List<Voucher> loadedVouchers) {
                if (!isAdded()) return;
                vouchersLoading = false;
                vouchers.clear();
                vouchers.addAll(loadedVouchers);
                if (btnChooseVoucher != null) {
                    btnChooseVoucher.setEnabled(!getActiveVouchers().isEmpty());
                }
                refreshVoucherStatus();
                reapplyCurrentVoucher(false);
                updateTotals();
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded()) return;
                vouchersLoading = false;
                vouchers.clear();
                if (btnChooseVoucher != null) btnChooseVoucher.setEnabled(false);
                if (tvVoucherStatus != null) tvVoucherStatus.setText("Không tải được voucher");
                if (getContext() != null) {
                    Toast.makeText(getContext(), errorMessage, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void showVoucherPicker() {
        if (getContext() == null) return;
        if (vouchersLoading) {
            Toast.makeText(getContext(), "Đang tải voucher", Toast.LENGTH_SHORT).show();
            return;
        }

        List<Voucher> activeVouchers = getActiveVouchers();
        if (activeVouchers.isEmpty()) {
            Toast.makeText(getContext(), "Chưa có voucher khả dụng", Toast.LENGTH_SHORT).show();
            return;
        }

        CharSequence[] items = new CharSequence[activeVouchers.size()];
        for (int i = 0; i < activeVouchers.size(); i++) {
            Voucher voucher = activeVouchers.get(i);
            items[i] = voucher.getCode() + " - " + safeText(voucher.getTitle())
                    + "\n" + buildVoucherSummary(voucher);
        }

        new AlertDialog.Builder(getContext())
                .setTitle("Chọn voucher")
                .setItems(items, (dialog, which) -> {
                    Voucher selectedVoucher = activeVouchers.get(which);
                    if (etPromoCode != null) etPromoCode.setText(selectedVoucher.getCode());
                    applyVoucher(selectedVoucher, true, true);
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void applyPromoCode() {
        if (etPromoCode == null) return;
        String code = etPromoCode.getText().toString().trim().toUpperCase(Locale.ROOT);
        if (code.isEmpty()) {
            if (getContext() != null) {
                Toast.makeText(getContext(), "Vui lòng nhập mã giảm giá", Toast.LENGTH_SHORT).show();
            }
            return;
        }

        Voucher voucher = findVoucherByCode(code);
        if (voucher == null) {
            removeAppliedVoucher("Mã voucher không tồn tại", true);
            return;
        }

        applyVoucher(voucher, true, true);
    }

    private void reapplyCurrentVoucher(boolean showToastWhenInvalid) {
        String appliedCode = cartManager.getAppliedPromoCode();
        if (appliedCode == null || appliedCode.trim().isEmpty() || vouchersLoading) {
            refreshVoucherStatus();
            return;
        }

        Voucher voucher = findVoucherByCode(appliedCode);
        if (voucher == null) {
            removeAppliedVoucher("Voucher không còn tồn tại", showToastWhenInvalid);
            return;
        }

        applyVoucher(voucher, false, showToastWhenInvalid);
    }

    private void applyVoucher(Voucher voucher, boolean showSuccessToast, boolean showInvalidToast) {
        String validationError = validateVoucher(voucher);
        if (validationError != null) {
            removeAppliedVoucher(validationError, showInvalidToast);
            return;
        }

        double discount = calculateDiscount(voucher);
        cartManager.applyPromoCode(voucher.getCode(), discount);
        if (etPromoCode != null) etPromoCode.setText(voucher.getCode());
        if (tvVoucherStatus != null) {
            tvVoucherStatus.setText("Đang dùng: " + voucher.getCode() + " - " + safeText(voucher.getTitle()));
        }
        updateTotals();

        if (showSuccessToast && getContext() != null) {
            Toast.makeText(getContext(), "Đã áp dụng voucher " + voucher.getCode(), Toast.LENGTH_SHORT).show();
        }
    }

    private void removeAppliedVoucher(String reason, boolean showToast) {
        cartManager.clearPromoCode();
        if (etPromoCode != null) etPromoCode.setText("");
        if (tvVoucherStatus != null) tvVoucherStatus.setText(reason);
        updateTotals();
        if (showToast && getContext() != null) {
            Toast.makeText(getContext(), reason, Toast.LENGTH_SHORT).show();
        }
    }

    private String validateVoucher(Voucher voucher) {
        if (voucher == null) return "Voucher không hợp lệ";
        if (!voucher.isActive()) return "Voucher đang tắt";
        if (voucher.getUsageLimit() > 0 && voucher.getUsedCount() >= voucher.getUsageLimit()) {
            return "Voucher đã hết lượt sử dụng";
        }
        String dateError = validateVoucherDate(voucher);
        if (dateError != null) return dateError;
        if (cartManager.getTotalPrice() < voucher.getMinOrder()) {
            return "Đơn hàng chưa đạt tối thiểu " + formatCurrency(voucher.getMinOrder());
        }
        if (calculateDiscount(voucher) <= 0) {
            return "Voucher không tạo được giảm giá hợp lệ";
        }
        return null;
    }

    private String validateVoucherDate(Voucher voucher) {
        Date today = stripTime(new Date());
        Date startDate = voucher.getStartDate() != null ? stripTime(voucher.getStartDate()) : null;
        Date endDate = voucher.getEndDate() != null ? stripTime(voucher.getEndDate()) : null;

        if (startDate != null && today.before(startDate)) {
            return "Voucher chưa đến ngày áp dụng";
        }
        if (endDate != null && today.after(endDate)) {
            return "Voucher đã hết hạn";
        }
        return null;
    }

    private double calculateDiscount(Voucher voucher) {
        double subtotal = cartManager.getTotalPrice();
        double discount;
        if ("fixed".equalsIgnoreCase(voucher.getType())) {
            discount = voucher.getValue();
        } else {
            discount = subtotal * voucher.getValue() / 100.0;
        }

        if (voucher.getMaxDiscount() > 0) {
            discount = Math.min(discount, voucher.getMaxDiscount());
        }
        return Math.min(Math.max(discount, 0), subtotal);
    }

    private Voucher findVoucherByCode(String code) {
        for (Voucher voucher : vouchers) {
            if (voucher.getCode() != null && voucher.getCode().equalsIgnoreCase(code)) {
                return voucher;
            }
        }
        return null;
    }

    private List<Voucher> getActiveVouchers() {
        List<Voucher> activeVouchers = new ArrayList<>();
        for (Voucher voucher : vouchers) {
            if (voucher != null && voucher.isActive()) {
                activeVouchers.add(voucher);
            }
        }
        return activeVouchers;
    }

    private void refreshVoucherStatus() {
        if (tvVoucherStatus == null) return;
        String appliedCode = cartManager.getAppliedPromoCode();
        if (appliedCode != null && !appliedCode.trim().isEmpty()) {
            Voucher appliedVoucher = findVoucherByCode(appliedCode);
            if (appliedVoucher != null) {
                tvVoucherStatus.setText("Đang dùng: " + appliedVoucher.getCode()
                        + " - " + safeText(appliedVoucher.getTitle()));
                return;
            }
        }

        int availableCount = getActiveVouchers().size();
        if (vouchersLoading) {
            tvVoucherStatus.setText("Đang tải voucher...");
        } else if (availableCount == 0) {
            tvVoucherStatus.setText("Chưa có voucher khả dụng từ Firebase");
        } else {
            tvVoucherStatus.setText(availableCount + " voucher từ Firebase");
        }
    }

    private String buildVoucherSummary(Voucher voucher) {
        String valueLabel;
        if ("fixed".equalsIgnoreCase(voucher.getType())) {
            valueLabel = "Giảm " + formatCurrency(voucher.getValue());
        } else {
            valueLabel = "Giảm " + String.format(new Locale("vi", "VN"), "%.0f%%", voucher.getValue());
        }

        if (voucher.getMinOrder() > 0) {
            valueLabel += ", đơn từ " + formatCurrency(voucher.getMinOrder());
        }
        if (voucher.getMaxDiscount() > 0) {
            valueLabel += ", tối đa " + formatCurrency(voucher.getMaxDiscount());
        }
        return valueLabel;
    }

    private String formatCurrency(double amount) {
        return String.format(new Locale("vi", "VN"), "%,.0f VND", amount);
    }

    private String safeText(String value) {
        return value == null ? "" : value.trim();
    }

    private Date stripTime(Date date) {
        if (date == null) return null;
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        try {
            return formatter.parse(formatter.format(date));
        } catch (ParseException ignored) {
            return date;
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        syncCartItems();
    }
}
