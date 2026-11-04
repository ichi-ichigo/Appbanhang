package com.example.appbanhang;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.example.appbanhang.database.DatabaseHelper;
import com.example.appbanhang.fragments.AccountFragment;
import com.example.appbanhang.fragments.CartFragment;
import com.example.appbanhang.fragments.HomeFragment;
import com.example.appbanhang.fragments.SearchFragment;
import com.example.appbanhang.fragments.WishlistFragment;
import com.example.appbanhang.managers.AuthManager;
import com.example.appbanhang.managers.CartManager;
import com.example.appbanhang.managers.ImageManager;
import com.example.appbanhang.managers.WishlistManager;
import com.example.appbanhang.models.User;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends BaseActivity {

    public static final int TAB_HOME = 0;
    public static final int TAB_SEARCH = 1;
    public static final int TAB_CART = 2;
    public static final int TAB_WISHLIST = 3;
    public static final int TAB_ACCOUNT = 4;

    private static final String NOTIFICATION_PREFS = "order_notification_prefs";
    private static final String READ_ORDER_NOTIFICATION_KEYS = "read_order_notification_keys";

    private View layoutTopBar;
    private ImageButton btnHome, btnSearch, btnCart, btnWishlist, btnAccount, btnNotifications;
    private ImageView imgHomeAvatar;
    private TextView txtNotificationBadge;

    private AuthManager authManager;
    private int currentTab = -1;

    private ListenerRegistration orderNotificationRegistration;
    private final List<String> orderNotifications = new ArrayList<>();
    private final List<String> orderNotificationKeys = new ArrayList<>();
    private final List<Boolean> orderNotificationReadStates = new ArrayList<>();
    private boolean orderNotificationsInitialized = false;
    private int unreadOrderNotificationCount = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        initializeManagers();
        initializeViews();
        bindCurrentUserAvatar();
        setupNavigationButtons();
        startOrderNotificationListener();

        // Mặc định nạp tab Trang chủ
        navigateToTab(TAB_HOME);
    }

    private void initializeManagers() {
        DatabaseHelper dbHelper = new DatabaseHelper(this);
        authManager = AuthManager.getInstance();
        CartManager.initialize(dbHelper, authManager);
        CartManager.getInstance().syncCart();
        WishlistManager.initialize(dbHelper, authManager);
    }

    private void initializeViews() {
        layoutTopBar = findViewById(R.id.layout_top_bar);
        btnHome = findViewById(R.id.btn_home);
        btnSearch = findViewById(R.id.btn_search);
        btnCart = findViewById(R.id.btn_cart);
        btnWishlist = findViewById(R.id.btn_wishlist);
        btnAccount = findViewById(R.id.btn_account);
        btnNotifications = findViewById(R.id.btn_notifications);
        txtNotificationBadge = findViewById(R.id.txt_notification_badge);
        imgHomeAvatar = findViewById(R.id.img_home_avatar);

        if (imgHomeAvatar != null) {
            imgHomeAvatar.setOnClickListener(v -> {
                if (authManager.isLoggedIn()) {
                    navigateToTab(TAB_ACCOUNT);
                } else {
                    startActivity(new Intent(this, LoginActivity.class));
                }
            });
        }
    }

    public void navigateToTab(int tab) {
        if (currentTab == tab) return;
        currentTab = tab;

        Fragment targetFragment;
        switch (tab) {
            case TAB_SEARCH:
                targetFragment = new SearchFragment();
                break;
            case TAB_CART:
                targetFragment = new CartFragment();
                break;
            case TAB_WISHLIST:
                targetFragment = new WishlistFragment();
                break;
            case TAB_ACCOUNT:
                targetFragment = new AccountFragment();
                break;
            case TAB_HOME:
            default:
                targetFragment = new HomeFragment();
                break;
        }

        getSupportFragmentManager().beginTransaction()
                .replace(R.id.fragment_container, targetFragment)
                .commit();

        updateBottomNavState(tab);

        if (layoutTopBar != null) {
            layoutTopBar.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        }
    }

    public void navigateToHome() {
        navigateToTab(TAB_HOME);
    }

    private void updateBottomNavState(int tab) {
        int activeColor = ContextCompat.getColor(this, R.color.primary);
        int normalColor = ContextCompat.getColor(this, R.color.text_secondary);

        if (btnHome != null) btnHome.setColorFilter(tab == TAB_HOME ? activeColor : normalColor);
        if (btnSearch != null) btnSearch.setColorFilter(tab == TAB_SEARCH ? activeColor : normalColor);
        if (btnCart != null) btnCart.setColorFilter(tab == TAB_CART ? activeColor : normalColor);
        if (btnWishlist != null) btnWishlist.setColorFilter(tab == TAB_WISHLIST ? activeColor : normalColor);
        if (btnAccount != null) btnAccount.setColorFilter(tab == TAB_ACCOUNT ? activeColor : normalColor);
    }

    private void setupNavigationButtons() {
        btnHome.setOnClickListener(v -> navigateToTab(TAB_HOME));
        btnSearch.setOnClickListener(v -> navigateToTab(TAB_SEARCH));
        btnCart.setOnClickListener(v -> navigateToTab(TAB_CART));
        btnWishlist.setOnClickListener(v -> navigateToTab(TAB_WISHLIST));
        btnNotifications.setOnClickListener(v -> showOrderNotifications());
        btnAccount.setOnClickListener(v -> {
            if (authManager.isLoggedIn()) {
                navigateToTab(TAB_ACCOUNT);
            } else {
                Toast.makeText(this, "Vui lòng đăng nhập", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void bindCurrentUserAvatar() {
        if (!authManager.isLoggedIn()) {
            if (imgHomeAvatar != null) {
                imgHomeAvatar.setImageResource(R.drawable.ic_user_avatar);
            }
            return;
        }

        authManager.ensureCurrentUser(new AuthManager.AuthCallback() {
            @Override
            public void onSuccess(User user) {
                if (imgHomeAvatar != null) {
                    ImageManager.getInstance().loadAvatar(user.getAvatar(), imgHomeAvatar);
                }
            }

            @Override
            public void onError(String message) {
                if (imgHomeAvatar != null) {
                    imgHomeAvatar.setImageResource(R.drawable.ic_user_avatar);
                }
            }
        });
    }

    private void startOrderNotificationListener() {
        if (orderNotificationRegistration != null) {
            orderNotificationRegistration.remove();
            orderNotificationRegistration = null;
        }

        FirebaseUser firebaseUser = com.example.appbanhang.firebase.FirebaseHelper.getAuth().getCurrentUser();
        if (firebaseUser == null) {
            orderNotifications.clear();
            orderNotificationKeys.clear();
            orderNotificationReadStates.clear();
            unreadOrderNotificationCount = 0;
            updateNotificationBadge();
            return;
        }

        orderNotificationsInitialized = false;
        orderNotificationRegistration = com.example.appbanhang.firebase.FirebaseHelper.getFirestore()
                .collection("orders")
                .whereEqualTo("userUid", firebaseUser.getUid())
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null || snapshot == null) {
                        return;
                    }

                    if (orderNotificationsInitialized) {
                        for (DocumentChange change : snapshot.getDocumentChanges()) {
                            if (change.getType() == DocumentChange.Type.MODIFIED) {
                                String status = safeString(change.getDocument().getString("orderStatus"));
                                String notificationKey = buildOrderNotificationKey(change.getDocument());

                                Object oId = change.getDocument().get("orderId");
                                String orderIdStr = oId == null ? change.getDocument().getId() : String.valueOf(oId);
                                CartWidget.saveOrderStatus(MainActivity.this, orderIdStr, status);

                                if (isNotifiableOrderStatus(status) && !isNotificationRead(notificationKey)) {
                                    Toast.makeText(this,
                                            buildOrderNotification(change.getDocument()),
                                            Toast.LENGTH_LONG).show();
                                }
                            }
                        }
                    }

                    orderNotifications.clear();
                    orderNotificationKeys.clear();
                    orderNotificationReadStates.clear();
                    unreadOrderNotificationCount = 0;
                    DocumentSnapshot latestOrder = null;
                    java.util.Date latestDate = null;
                    for (DocumentSnapshot document : snapshot.getDocuments()) {
                        java.util.Date orderDate = document.getDate("orderDate");
                        if (orderDate != null) {
                            if (latestDate == null || orderDate.after(latestDate)) {
                                latestDate = orderDate;
                                latestOrder = document;
                            }
                        }
                    }
                    if (latestOrder != null) {
                        String status = safeString(latestOrder.getString("orderStatus"));
                        Object oId = latestOrder.get("orderId");
                        String orderIdStr = oId == null ? latestOrder.getId() : String.valueOf(oId);
                        CartWidget.saveOrderStatus(MainActivity.this, orderIdStr, status);
                    }

                    for (DocumentSnapshot document : snapshot.getDocuments()) {
                        String status = safeString(document.getString("orderStatus"));

                        if (isNotifiableOrderStatus(status)) {
                            orderNotifications.add(buildOrderNotification(document));
                            String notificationKey = buildOrderNotificationKey(document);
                            boolean read = isNotificationRead(notificationKey);
                            orderNotificationKeys.add(notificationKey);
                            orderNotificationReadStates.add(read);
                            if (!read) {
                                unreadOrderNotificationCount++;
                            }
                        }
                    }
                    orderNotificationsInitialized = true;
                    updateNotificationBadge();
                });
    }

    private void updateNotificationBadge() {
        if (txtNotificationBadge == null) {
            return;
        }
        int count = unreadOrderNotificationCount;
        if (count <= 0) {
            txtNotificationBadge.setVisibility(View.GONE);
            return;
        }
        txtNotificationBadge.setText(count > 9 ? "9+" : String.valueOf(count));
        txtNotificationBadge.setVisibility(View.VISIBLE);
    }

    private void showOrderNotifications() {
        if (!authManager.isLoggedIn()) {
            Toast.makeText(this, "Vui lòng đăng nhập để xem thông báo", Toast.LENGTH_SHORT).show();
            return;
        }
        if (orderNotifications.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Thông báo đơn hàng")
                    .setMessage("Chưa có cập nhật mới về đơn hàng.")
                    .setPositiveButton("Đóng", null)
                    .show();
            return;
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Thông báo đơn hàng")
                .setView(buildNotificationListView())
                .setPositiveButton("Đóng", null)
                .create();
        dialog.setOnDismissListener(d -> markCurrentNotificationsAsRead());
        dialog.show();
    }

    private View buildNotificationListView() {
        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(false);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int outerPadding = dpToPx(14);
        container.setPadding(outerPadding, dpToPx(4), outerPadding, dpToPx(6));

        for (int i = 0; i < orderNotifications.size(); i++) {
            boolean read = i < orderNotificationReadStates.size() && orderNotificationReadStates.get(i);
            container.addView(createNotificationRow(orderNotifications.get(i), read));
        }

        scrollView.addView(container);
        return scrollView;
    }

    private View createNotificationRow(String message, boolean read) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundResource(R.drawable.bg_card_soft);
        row.setPadding(dpToPx(12), dpToPx(10), dpToPx(12), dpToPx(10));

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rowParams.setMargins(0, dpToPx(6), 0, dpToPx(6));
        row.setLayoutParams(rowParams);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);

        TextView title = new TextView(this);
        title.setText(message);
        title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        title.setTextSize(14);
        title.setTypeface(Typeface.DEFAULT, read ? Typeface.NORMAL : Typeface.BOLD);
        title.setMaxLines(2);

        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1
        );
        header.addView(title, titleParams);

        TextView status = new TextView(this);
        status.setText(read ? "Đã đọc" : "Chưa đọc");
        status.setTextSize(11);
        status.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        status.setTextColor(ContextCompat.getColor(this, read ? R.color.text_secondary : R.color.white));
        status.setBackgroundResource(read ? R.drawable.bg_chip : R.drawable.bg_unread_pill);
        status.setPadding(dpToPx(8), dpToPx(4), dpToPx(8), dpToPx(4));
        header.addView(status);

        row.addView(header);

        TextView hint = new TextView(this);
        hint.setText(read ? "Bạn đã xem thông báo này" : "Thông báo mới từ cập nhật đơn hàng");
        hint.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        hint.setTextSize(12);
        hint.setPadding(0, dpToPx(6), 0, 0);
        row.addView(hint);

        return row;
    }

    private boolean isNotifiableOrderStatus(String status) {
        if (status == null || status.trim().isEmpty()) return false;
        String normalized = java.text.Normalizer.normalize(status.trim().toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd');

        return normalized.contains("xac nhan")
                || normalized.contains("dang giao")
                || normalized.contains("da giao")
                || normalized.contains("thanh cong")
                || normalized.contains("huy");
    }

    private String buildOrderNotification(DocumentSnapshot document) {
        Object orderId = document.get("orderId");
        String orderLabel = orderId == null ? document.getId() : String.valueOf(orderId);
        String status = safeString(document.getString("orderStatus"));
        if (status.isEmpty()) {
            status = "Đã cập nhật";
        }
        return "Đơn #" + orderLabel + ": " + status;
    }

    private String buildOrderNotificationKey(DocumentSnapshot document) {
        Object updatedAt = document.get("updatedAt");
        Object orderDate = document.get("orderDate");
        String version = updatedAt == null
                ? String.valueOf(orderDate == null ? "" : orderDate)
                : String.valueOf(updatedAt);
        return document.getId() + "_" + safeString(document.getString("orderStatus")) + "_" + version;
    }

    private boolean isNotificationRead(String notificationKey) {
        return getReadNotificationKeys().contains(notificationKey);
    }

    private void markCurrentNotificationsAsRead() {
        if (orderNotificationKeys.isEmpty()) {
            return;
        }
        Set<String> readKeys = new HashSet<>(getReadNotificationKeys());
        readKeys.addAll(orderNotificationKeys);
        getSharedPreferences(NOTIFICATION_PREFS, MODE_PRIVATE)
                .edit()
                .putStringSet(READ_ORDER_NOTIFICATION_KEYS, readKeys)
                .apply();
        orderNotificationReadStates.clear();
        for (int i = 0; i < orderNotificationKeys.size(); i++) {
            orderNotificationReadStates.add(true);
        }
        unreadOrderNotificationCount = 0;
        updateNotificationBadge();
    }

    private Set<String> getReadNotificationKeys() {
        SharedPreferences preferences = getSharedPreferences(NOTIFICATION_PREFS, MODE_PRIVATE);
        return new HashSet<>(preferences.getStringSet(READ_ORDER_NOTIFICATION_KEYS, new HashSet<>()));
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density + 0.5f);
    }

    private String safeString(String value) {
        return value == null ? "" : value.trim();
    }

    @Override
    protected void onResume() {
        super.onResume();
        bindCurrentUserAvatar();
        startOrderNotificationListener();
        CartWidget.notifyUpdate(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (orderNotificationRegistration != null) {
            orderNotificationRegistration.remove();
            orderNotificationRegistration = null;
        }
    }
}
