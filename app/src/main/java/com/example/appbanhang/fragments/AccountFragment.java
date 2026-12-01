package com.example.appbanhang.fragments;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.example.appbanhang.AccountInfoActivity;
import com.example.appbanhang.AddressListActivity;
import com.example.appbanhang.AdminDashboardActivity;
import com.example.appbanhang.EditProfileActivity;
import com.example.appbanhang.LoginActivity;
import com.example.appbanhang.MainActivity;
import com.example.appbanhang.OrderHistoryActivity;
import com.example.appbanhang.smartcard.ui.VirtualCardActivity;
import com.example.appbanhang.R;
import com.example.appbanhang.SplashActivity;
import com.example.appbanhang.database.DatabaseHelper;
import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.managers.AdminAccessManager;
import com.example.appbanhang.managers.AuthManager;
import com.example.appbanhang.managers.ImageManager;
import com.example.appbanhang.models.User;
import com.example.appbanhang.utils.LocaleHelper;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;

import java.text.Normalizer;
import java.util.Locale;

public class AccountFragment extends Fragment {

    private ImageView btnEditProfile;
    private Button btnLogout;
    private LinearLayout menuMyOrders;
    private LinearLayout menuVirtualCard;
    private LinearLayout menuVoucher;
    private LinearLayout menuShippingAddress;
    private LinearLayout menuFaq;
    private LinearLayout menuCustomerService;
    private LinearLayout menuSettings;
    private LinearLayout menuAdmin;
    private TextView tvAccountName;
    private TextView tvAccountEmail;
    private TextView tvOrdersCount;
    private TextView tvDeliveredCount;
    private TextView tvReadyCount;

    private AuthManager authManager;
    private DatabaseHelper dbHelper;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_account, container, false);

        initializeViews(view);
        initializeManagers();
        displayUserInfo();
        checkAdminAccess();
        setupListeners();

        return view;
    }

    private void initializeViews(View view) {
        btnEditProfile = view.findViewById(R.id.btn_edit_profile);
        btnLogout = view.findViewById(R.id.btn_logout);
        menuMyOrders = view.findViewById(R.id.menu_my_orders);
        menuVirtualCard = view.findViewById(R.id.menu_virtual_card);
        menuVoucher = view.findViewById(R.id.menu_voucher);
        menuShippingAddress = view.findViewById(R.id.menu_shipping_address);
        menuFaq = view.findViewById(R.id.menu_faq);
        menuCustomerService = view.findViewById(R.id.menu_customer_service);
        menuSettings = view.findViewById(R.id.menu_settings);
        menuAdmin = view.findViewById(R.id.menu_admin);
        tvAccountName = view.findViewById(R.id.txt_account_name);
        tvAccountEmail = view.findViewById(R.id.txt_account_email);
        tvOrdersCount = view.findViewById(R.id.txt_orders_count);
        tvDeliveredCount = view.findViewById(R.id.txt_delivered_count);
        tvReadyCount = view.findViewById(R.id.txt_ready_count);
    }

    private void initializeManagers() {
        if (getContext() != null) {
            dbHelper = new DatabaseHelper(getContext());
        }
        authManager = AuthManager.getInstance();
    }

    private void displayUserInfo() {
        if (!authManager.isLoggedIn()) {
            if (getContext() != null) {
                Toast.makeText(getContext(), "Vui lòng đăng nhập", Toast.LENGTH_SHORT).show();
            }
            return;
        }

        authManager.ensureCurrentUser(new AuthManager.AuthCallback() {
            @Override
            public void onSuccess(User currentUser) {
                if (!isAdded()) return;
                if (tvAccountName != null) tvAccountName.setText(currentUser.getFullName());
                if (tvAccountEmail != null) tvAccountEmail.setText(currentUser.getEmail());
                if (btnEditProfile != null) {
                    ImageManager.getInstance().loadAvatar(currentUser.getAvatar(), btnEditProfile);
                }
                loadOrderStats(currentUser);
            }

            @Override
            public void onError(String message) {
                if (!isAdded()) return;
                if (getContext() != null) {
                    Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void setupListeners() {
        if (btnEditProfile != null) {
            btnEditProfile.setOnClickListener(v ->
                    startActivity(new Intent(getContext(), EditProfileActivity.class)));
        }

        if (menuVirtualCard != null) {
            menuVirtualCard.setOnClickListener(v -> startActivity(new Intent(getContext(), VirtualCardActivity.class)));
        }

        if (menuMyOrders != null) {
            menuMyOrders.setOnClickListener(v ->
                    startActivity(new Intent(getContext(), OrderHistoryActivity.class)));
        }
        if (menuVoucher != null) {
            menuVoucher.setOnClickListener(v -> openInfoScreen("voucher"));
        }
        if (menuShippingAddress != null) {
            menuShippingAddress.setOnClickListener(v ->
                    startActivity(new Intent(getContext(), AddressListActivity.class)));
        }
        if (menuFaq != null) {
            menuFaq.setOnClickListener(v -> openInfoScreen("faq"));
        }
        if (menuCustomerService != null) {
            menuCustomerService.setOnClickListener(v -> openInfoScreen("support"));
        }
        if (menuSettings != null) {
            menuSettings.setOnClickListener(v -> showLanguageDialog());
        }
        if (menuAdmin != null) {
            menuAdmin.setOnClickListener(v ->
                    startActivity(new Intent(getContext(), AdminDashboardActivity.class)));
        }
        if (btnLogout != null) {
            btnLogout.setOnClickListener(v -> handleLogout());
        }
    }

    private void openInfoScreen(String screen) {
        Intent intent = new Intent(getContext(), AccountInfoActivity.class);
        intent.putExtra("screen", screen);
        startActivity(intent);
    }

    private void loadOrderStats(User currentUser) {
        FirebaseUser firebaseUser = FirebaseHelper.getAuth().getCurrentUser();
        if (firebaseUser == null) {
            showLocalOrderStats(currentUser);
            return;
        }

        if (tvOrdersCount != null) tvOrdersCount.setText("...");
        if (tvDeliveredCount != null) tvDeliveredCount.setText("...");
        if (tvReadyCount != null) tvReadyCount.setText("...");

        FirebaseHelper.getFirestore()
                .collection("orders")
                .whereEqualTo("userUid", firebaseUser.getUid())
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (!isAdded()) return;
                    int total = querySnapshot.size();
                    int delivered = 0;
                    int processing = 0;

                    for (DocumentSnapshot document : querySnapshot.getDocuments()) {
                        String status = getOrderStatus(document);
                        if (isDelivered(status)) {
                            delivered++;
                        } else if (!isCancelled(status)) {
                            processing++;
                        }
                    }

                    if (tvOrdersCount != null) tvOrdersCount.setText(String.valueOf(total));
                    if (tvDeliveredCount != null) tvDeliveredCount.setText(String.valueOf(delivered));
                    if (tvReadyCount != null) tvReadyCount.setText(String.valueOf(processing));
                })
                .addOnFailureListener(error -> {
                    if (!isAdded()) return;
                    showLocalOrderStats(currentUser);
                });
    }

    private void showLocalOrderStats(User currentUser) {
        int orderCount = (currentUser != null && currentUser.getId() > 0 && dbHelper != null)
                ? dbHelper.getOrderCount(currentUser.getId())
                : 0;
        if (tvOrdersCount != null) tvOrdersCount.setText(String.valueOf(orderCount));
        if (tvDeliveredCount != null) tvDeliveredCount.setText("0");
        if (tvReadyCount != null) tvReadyCount.setText(String.valueOf(orderCount));
    }

    private String getOrderStatus(DocumentSnapshot document) {
        String status = document.getString("orderStatus");
        return status == null || status.trim().isEmpty() ? "Dang xu ly" : status.trim();
    }

    private boolean isDelivered(String status) {
        String normalized = normalizeStatus(status);
        return normalized.contains("da giao") || normalized.contains("hoan thanh");
    }

    private boolean isCancelled(String status) {
        return normalizeStatus(status).contains("huy");
    }

    private String normalizeStatus(String status) {
        String value = status == null ? "" : status.trim().toLowerCase(Locale.ROOT);
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd');
    }

    private void handleLogout() {
        if (getContext() != null) {
            SharedPreferences.Editor editor = getContext().getSharedPreferences(SplashActivity.PREFS_NAME, Context.MODE_PRIVATE).edit();
            editor.remove(SplashActivity.KEY_REMEMBERED_EMAIL);
            editor.apply();
            com.example.appbanhang.CartWidget.clearWidget(getContext());
        }

        authManager.logout();
        com.example.appbanhang.managers.CartManager.getInstance().clearCart();

        Intent intent = new Intent(getContext(), LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        if (getActivity() != null) {
            getActivity().finish();
        }
    }

    private void checkAdminAccess() {
        AdminAccessManager.checkAdminAccess(isAdmin -> {
            if (!isAdded()) return;
            if (isAdmin && menuAdmin != null) {
                menuAdmin.setVisibility(View.VISIBLE);
            }
        });
    }

    private void showLanguageDialog() {
        if (getContext() == null) return;
        String[] languages = {"Tiếng Việt", "English"};
        String currentLang = LocaleHelper.getLanguage(getContext());
        int checkedItem = "en".equals(currentLang) ? 1 : 0;

        new AlertDialog.Builder(getContext())
                .setTitle(R.string.settings_language)
                .setSingleChoiceItems(languages, checkedItem, (dialog, which) -> {
                    String selectedLang = which == 0 ? "vi" : "en";
                    if (!selectedLang.equals(currentLang)) {
                        LocaleHelper.setLocale(getContext(), selectedLang);
                        Intent intent = new Intent(getContext(), MainActivity.class);
                        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(intent);
                        if (getActivity() != null) {
                            getActivity().finish();
                        }
                    }
                    dialog.dismiss();
                })
                .create()
                .show();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (authManager != null && authManager.isLoggedIn()) {
            displayUserInfo();
            checkAdminAccess();
        }
    }
}
