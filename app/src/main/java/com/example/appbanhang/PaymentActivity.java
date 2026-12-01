package com.example.appbanhang;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.appbanhang.database.DatabaseHelper;
import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.managers.AuthManager;
import com.example.appbanhang.managers.CartManager;
import com.example.appbanhang.models.CartItem;
import com.example.appbanhang.models.Product;
import com.example.appbanhang.models.User;
import com.example.appbanhang.smartcard.model.CardTransaction;
import com.example.appbanhang.smartcard.model.VirtualCard;
import com.example.appbanhang.smartcard.service.VirtualCardManager;
import com.example.appbanhang.smartcard.service.CardCheckout;
import com.example.appbanhang.smartcard.ui.PinInputDialog;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FieldValue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class PaymentActivity extends BaseActivity {

    public static final int METHOD_QR = 0;
    public static final int METHOD_COD = 1;
    public static final int METHOD_SMART_CARD = 2;

    private int currentPaymentMethod = METHOD_QR;

    private RadioButton rbOnlinePayment;
    private RadioButton rbCashOnDelivery;
    private RadioButton rbSmartCard;
    private LinearLayout paymentOnline;
    private LinearLayout paymentCashOnDelivery;
    private LinearLayout paymentSmartCard;
    private LinearLayout paymentQrContainer;
    private TextView txtQrInfo;
    private TextView tvSubtotal;
    private TextView tvShipping;
    private TextView tvTotal;
    private Button btnPay;
    private ImageButton btnBack;
    private CartManager cartManager;
    private AuthManager authManager;
    private DatabaseHelper dbHelper;
    private boolean cardPaymentInProgress;
    private String pendingCheckoutKey;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_payment);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        initializeViews();
        initializeManagers();
        displayTotal();
        setupListeners();
    }

    // Anh xa view.
    private void initializeViews() {
        rbOnlinePayment = findViewById(R.id.radio_online_payment);
        rbCashOnDelivery = findViewById(R.id.radio_cash_on_delivery);
        rbSmartCard = findViewById(R.id.radio_smart_card);

        paymentOnline = findViewById(R.id.payment_online);
        paymentCashOnDelivery = findViewById(R.id.payment_cash_on_delivery);
        paymentSmartCard = findViewById(R.id.payment_smart_card);
        paymentQrContainer = findViewById(R.id.payment_qr_container);

        txtQrInfo = findViewById(R.id.txt_qr_info);
        tvSubtotal = findViewById(R.id.txt_subtotal);
        tvShipping = findViewById(R.id.txt_shipping);
        tvTotal = findViewById(R.id.txt_total_payment);
        btnPay = findViewById(R.id.btn_place_order);
        btnBack = findViewById(R.id.btn_back);

        selectPaymentMethod(METHOD_QR);
    }

    // Khoi tao manager.
    private void initializeManagers() {
        dbHelper = new DatabaseHelper(this);
        authManager = AuthManager.getInstance();
        CartManager.initialize(dbHelper, authManager);
        cartManager = CartManager.getInstance();
        cartManager.syncCart(new CartManager.CartSyncCallback() {
            @Override
            public void onSuccess() {
                displayTotal();
            }

            @Override
            public void onError(String message) {
                displayTotal();
            }
        });
    }

    // Hien tong tien.
    private void displayTotal() {
        double subtotal = cartManager.getTotalPrice();
        double shipping = cartManager.isEmpty() ? 0 : cartManager.getShippingFee();
        double total = subtotal + shipping - cartManager.getDiscount();
        tvSubtotal.setText(String.format(new Locale("vi", "VN"), "%,.0f VND", subtotal));
        tvShipping.setText(String.format(new Locale("vi", "VN"), "%,.0f VND", shipping));
        tvTotal.setText(String.format(new Locale("vi", "VN"), "%,.0f VND", total));
        updateQrInfo(total);
    }

    // Gan su kien nut.
    private void setupListeners() {
        btnPay.setOnClickListener(v -> handlePayment());
        btnBack.setOnClickListener(v -> finish());

        rbOnlinePayment.setOnClickListener(v -> selectPaymentMethod(METHOD_QR));
        rbCashOnDelivery.setOnClickListener(v -> selectPaymentMethod(METHOD_COD));
        paymentOnline.setOnClickListener(v -> selectPaymentMethod(METHOD_QR));
        paymentCashOnDelivery.setOnClickListener(v -> selectPaymentMethod(METHOD_COD));

        if (rbSmartCard != null) {
            rbSmartCard.setOnClickListener(v -> selectPaymentMethod(METHOD_SMART_CARD));
        }
        if (paymentSmartCard != null) {
            paymentSmartCard.setOnClickListener(v -> selectPaymentMethod(METHOD_SMART_CARD));
        }
    }

    // Xu ly thanh toan.
    private void handlePayment() {
        if (cartManager.isEmpty()) {
            Toast.makeText(this, "Gio hang trong", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        double subtotal = cartManager.getTotalPrice();
        double shippingFee = cartManager.getShippingFee();
        double discount = cartManager.getDiscount();
        double total = subtotal + shippingFee - discount;

        if (currentPaymentMethod == METHOD_SMART_CARD) {
            // Thanh toan bang The Smart Card
            handleSmartCardPayment(total);
        } else {
            String paymentMethod = (currentPaymentMethod == METHOD_QR)
                    ? "Thanh toan bang ma QR"
                    : "Thanh toan khi nhan hang";
            proceedOrderPlacement(paymentMethod, total);
        }
    }

    private void handleSmartCardPayment(double total) {
        if (cardPaymentInProgress) return;
        FirebaseUser firebaseUser = FirebaseHelper.getAuth().getCurrentUser();
        if (firebaseUser == null) {
            Toast.makeText(this, "Vui lòng đăng nhập để thanh toán thẻ.", Toast.LENGTH_LONG).show();
            return;
        }
        final Map<String, Object> order = buildSmartCardOrder(firebaseUser, total);
        final String orderId;
        try {
            CardCheckout.amount(order);
            pendingCheckoutKey = firebaseUser.getUid() + "_" + CardCheckout.fingerprint(order);
            SharedPreferences drafts = getSharedPreferences("smart_card_checkout", MODE_PRIVATE);
            String existing = drafts.getString(pendingCheckoutKey, null);
            if (existing == null) {
                existing = FirebaseHelper.getFirestore().collection("orders").document().getId();
                if (!drafts.edit().putString(pendingCheckoutKey, existing).commit()) {
                    throw new IllegalStateException("Không lưu được mã yêu cầu thanh toán.");
                }
            }
            orderId = existing;
        } catch (RuntimeException error) {
            Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        setCardPaymentBusy(true);
        VirtualCardManager.getInstance().getCardForCurrentUser(new VirtualCardManager.CardCallback() {
            public void onSuccess(VirtualCard card) {
                if (isFinishing() || isDestroyed()) return;
                if (!card.isActive()) {
                    setCardPaymentBusy(false);
                    Toast.makeText(PaymentActivity.this, "Thẻ không hoạt động. Vui lòng liên hệ quản trị viên.", Toast.LENGTH_LONG).show();
                    return;
                }
                new PinInputDialog(PaymentActivity.this)
                        .setTitleText("Xác thực PIN thanh toán")
                        .setSubtitleText("Đơn hàng và giao dịch thẻ sẽ được lưu cùng lúc")
                        .setOnPinListener(new PinInputDialog.OnPinListener() {
                            public void onPinEntered(String pin, PinInputDialog dialog) {
                                VirtualCardManager.getInstance().payOrder(card, pin, orderId, order,
                                        new VirtualCardManager.TransactionCallback() {
                                            public void onSuccess(CardTransaction transaction, VirtualCard updated) {
                                                if (isFinishing() || isDestroyed()) return;
                                                dialog.dismiss();
                                                // The order, balance, ledger and voucher usage are already committed.
                                                finishPayment();
                                            }
                                            public void onError(String message) {
                                                if (isFinishing() || isDestroyed()) return;
                                                if (!card.isActive()) {
                                                    dialog.dismiss();
                                                    setCardPaymentBusy(false);
                                                    Toast.makeText(PaymentActivity.this, message, Toast.LENGTH_LONG).show();
                                                } else dialog.showWarning(message);
                                            }
                                        });
                            }
                            public void onCancel() { setCardPaymentBusy(false); }
                        }).show();
            }
            public void onNotFound() {
                setCardPaymentBusy(false);
                Toast.makeText(PaymentActivity.this, "Bạn chưa có thẻ thành viên.", Toast.LENGTH_LONG).show();
            }
            public void onError(String message) {
                setCardPaymentBusy(false);
                Toast.makeText(PaymentActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void setCardPaymentBusy(boolean busy) {
        cardPaymentInProgress = busy;
        btnPay.setEnabled(!busy);
        btnBack.setEnabled(!busy);
        rbOnlinePayment.setEnabled(!busy);
        rbCashOnDelivery.setEnabled(!busy);
        rbSmartCard.setEnabled(!busy);
        paymentOnline.setEnabled(!busy);
        paymentCashOnDelivery.setEnabled(!busy);
        paymentSmartCard.setEnabled(!busy);
    }

    private Map<String, Object> buildSmartCardOrder(FirebaseUser firebaseUser, double total) {
        User current = authManager.getCurrentUser();
        Map<String, Object> order = new HashMap<>();
        order.put("userUid", firebaseUser.getUid());
        order.put("userId", current == null ? 0 : current.getId());
        order.put("userEmail", firebaseUser.getEmail() == null ? "" : firebaseUser.getEmail());
        order.put("subtotal", cartManager.getTotalPrice());
        order.put("shippingFee", cartManager.getShippingFee());
        order.put("discount", cartManager.getDiscount());
        order.put("totalAmount", total);
        order.put("promoCode", cartManager.getAppliedPromoCode() == null ? "" : cartManager.getAppliedPromoCode());
        order.put("deliveryAddress", getIntent().getStringExtra("delivery_address") == null
                ? "" : getIntent().getStringExtra("delivery_address"));
        order.put("items", buildOrderItems());
        order.put("orderStatus", "Dang xu ly");
        order.put("paymentMethod", "Thẻ thành viên thông minh (Smart Card)");
        return order;
    }

    private void proceedOrderPlacement(String paymentMethod, double total) {
        Toast.makeText(this, "Dang xu ly " + paymentMethod, Toast.LENGTH_SHORT).show();

        User currentUser = authManager.getCurrentUser();
        int userId = currentUser == null ? 0 : currentUser.getId();
        double subtotal = cartManager.getTotalPrice();
        double shippingFee = cartManager.getShippingFee();
        double discount = cartManager.getDiscount();
        String promoCode = cartManager.getAppliedPromoCode();
        String deliveryAddress = getIntent().getStringExtra("delivery_address");

        long localOrderId = dbHelper.addOrder(
                userId,
                total,
                paymentMethod,
                "Dang xu ly",
                deliveryAddress == null ? "" : deliveryAddress
        );

        saveOrderToFirestore(
                localOrderId,
                currentUser,
                subtotal,
                shippingFee,
                discount,
                promoCode,
                total,
                paymentMethod,
                deliveryAddress == null ? "" : deliveryAddress
        );
    }

    // Luu don len Firestore.
    private void saveOrderToFirestore(long localOrderId,
                                      User currentUser,
                                      double subtotal,
                                      double shippingFee,
                                      double discount,
                                      String promoCode,
                                      double total,
                                      String paymentMethod,
                                      String deliveryAddress) {
        FirebaseUser firebaseUser = FirebaseHelper.getAuth().getCurrentUser();
        String orderDocumentId = firebaseUser == null
                ? String.valueOf(localOrderId)
                : firebaseUser.getUid() + "_" + localOrderId;
        Map<String, Object> order = new HashMap<>();
        order.put("orderId", localOrderId);
        order.put("orderDocId", orderDocumentId);
        order.put("userId", currentUser == null ? 0 : currentUser.getId());
        order.put("userUid", firebaseUser == null ? "" : firebaseUser.getUid());
        order.put("userEmail", currentUser == null ? "" : currentUser.getEmail());
        order.put("subtotal", subtotal);
        order.put("shippingFee", shippingFee);
        order.put("discount", discount);
        order.put("promoCode", promoCode == null ? "" : promoCode);
        order.put("totalAmount", total);
        order.put("paymentMethod", paymentMethod);
        order.put("deliveryAddress", deliveryAddress);
        order.put("orderStatus", "Dang xu ly");
        order.put("items", buildOrderItems());
        order.put("orderDate", FieldValue.serverTimestamp());
        order.put("createdAt", FieldValue.serverTimestamp());
        order.put("updatedAt", FieldValue.serverTimestamp());

        FirebaseHelper.getFirestore()
                .collection("orders")
                .document(orderDocumentId)
                .set(order)
                .addOnSuccessListener(unused -> incrementVoucherUsageAndFinish(promoCode))
                .addOnFailureListener(error ->
                        Toast.makeText(this,
                                "Loi luu don hang Firebase: " + error.getMessage(),
                                Toast.LENGTH_LONG).show());
    }

    // Tang luot dung voucher.
    private void incrementVoucherUsageAndFinish(String promoCode) {
        if (promoCode == null || promoCode.trim().isEmpty()) {
            finishPayment();
            return;
        }

        FirebaseHelper.getFirestore()
                .collection("vouchers")
                .document(promoCode.trim().toUpperCase(Locale.ROOT))
                .update("usedCount", FieldValue.increment(1))
                .addOnSuccessListener(unused -> finishPayment())
                .addOnFailureListener(error -> {
                    Toast.makeText(this,
                            "Don hang da luu nhung chua cap nhat luot dung voucher",
                            Toast.LENGTH_SHORT).show();
                    finishPayment();
                });
    }

    // Tao danh sach san pham don.
    private List<Map<String, Object>> buildOrderItems() {
        List<Map<String, Object>> items = new ArrayList<>();
        for (CartItem cartItem : cartManager.getCartItems()) {
            Product product = cartItem.getProduct();
            Map<String, Object> item = new HashMap<>();
            item.put("productId", product.getId());
            item.put("productName", product.getName());
            item.put("category", product.getCategory());
            item.put("brand", product.getBrand());
            item.put("price", product.getPrice());
            item.put("quantity", cartItem.getQuantity());
            item.put("selectedSize", cartItem.getSelectedSize());
            item.put("imageUrl", product.getImageUrl());
            item.put("totalPrice", cartItem.getTotalPrice());
            items.add(item);
        }
        return items;
    }

    // Ket thuc thanh toan.
    private void finishPayment() {
        cartManager.clearCart();
        if (currentPaymentMethod == METHOD_SMART_CARD && pendingCheckoutKey != null) {
            getSharedPreferences("smart_card_checkout", MODE_PRIVATE).edit().remove(pendingCheckoutKey).apply();
        }
        startActivity(new Intent(PaymentActivity.this, OrderSuccessActivity.class));
        finish();
    }

    // Chon cach thanh toan.
    private void selectPaymentMethod(int method) {
        this.currentPaymentMethod = method;
        rbOnlinePayment.setChecked(method == METHOD_QR);
        rbCashOnDelivery.setChecked(method == METHOD_COD);
        if (rbSmartCard != null) {
            rbSmartCard.setChecked(method == METHOD_SMART_CARD);
        }

        paymentQrContainer.setVisibility(method == METHOD_QR ? View.VISIBLE : View.GONE);

        if (method == METHOD_QR) {
            btnPay.setText("Xác nhận đã chuyển khoản");
        } else if (method == METHOD_SMART_CARD) {
            btnPay.setText("Thanh toán bằng Thẻ Smart Card");
        } else {
            btnPay.setText("Đặt hàng");
        }
        updateQrInfo(getCurrentTotal());
    }

    // Lay tong tien hien tai.
    private double getCurrentTotal() {
        if (cartManager == null) {
            return 0;
        }
        double shipping = cartManager.isEmpty() ? 0 : cartManager.getShippingFee();
        return cartManager.getTotalPrice() + shipping - cartManager.getDiscount();
    }

    // Cap nhat thong tin QR.
    private void updateQrInfo(double total) {
        if (txtQrInfo == null || rbOnlinePayment == null || !rbOnlinePayment.isChecked()) {
            return;
        }

        String amountText = String.format(new Locale("vi", "VN"), "%,.0f VND", total);
        txtQrInfo.setText("Quét mã QR của shop để chuyển khoản " + amountText + ". Bấm xác nhận sau khi chuyển khoản.");
    }
}
