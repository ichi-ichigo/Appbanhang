package com.example.appbanhang;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.appbanhang.models.Address;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;

public class BillingAddressActivity extends BaseActivity {

    private TextView tvName, tvPhone, tvStreet, tvLocation, tvNoAddress;
    private View layoutAddressContent;
    private Button btnChangeAddress, btnContinue;
    private ImageView btnBack;

    private Address selectedAddress = null;

    private final ActivityResultLauncher<Intent> addressLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Address addr = (Address) result.getData().getSerializableExtra("selected_address");
                    if (addr != null) {
                        selectedAddress = addr;
                        updateAddressUI();
                    }
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_billing_address);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        initViews();
        setupListeners();
        loadDefaultAddress();
    }

    private void initViews() {
        tvName = findViewById(R.id.tv_selected_name);
        tvPhone = findViewById(R.id.tv_selected_phone);
        tvStreet = findViewById(R.id.tv_selected_street);
        tvLocation = findViewById(R.id.tv_selected_location);
        tvNoAddress = findViewById(R.id.tv_no_address_message);
        layoutAddressContent = findViewById(R.id.layout_address_content);
        btnChangeAddress = findViewById(R.id.btn_change_address);
        btnContinue = findViewById(R.id.btn_continue);
        btnBack = findViewById(R.id.btn_back);
    }

    private void setupListeners() {
        btnBack.setOnClickListener(v -> finish());

        btnChangeAddress.setOnClickListener(v -> {
            Intent intent = new Intent(this, AddressListActivity.class);
            intent.putExtra("is_selecting", true);
            addressLauncher.launch(intent);
        });

        btnContinue.setOnClickListener(v -> {
            if (selectedAddress == null) {
                Toast.makeText(this, "Vui lòng chọn địa chỉ giao hàng", Toast.LENGTH_SHORT).show();
                return;
            }
            
            android.widget.RadioGroup rgShipping = findViewById(R.id.rg_shipping);
            String shippingMethod = "Tiêu chuẩn";
            if (rgShipping != null && rgShipping.getCheckedRadioButtonId() == R.id.rb_express) {
                shippingMethod = "Hoả tốc";
            }
            
            Intent intent = new Intent(this, PaymentActivity.class);
            intent.putExtra("delivery_address", selectedAddress.getStreet() + ", " + selectedAddress.getWard() + ", " + selectedAddress.getDistrict() + ", " + selectedAddress.getCity());
            intent.putExtra("shipping_method", shippingMethod);
            startActivity(intent);
        });
    }

    private void loadDefaultAddress() {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) return;
        String uid = FirebaseAuth.getInstance().getCurrentUser().getUid();

        FirebaseFirestore.getInstance().collection("users").document(uid)
                .get()
                .addOnSuccessListener(doc -> {
                    com.example.appbanhang.models.User user = doc.toObject(com.example.appbanhang.models.User.class);
                    if (user != null && user.getDefaultAddress() != null) {
                        selectedAddress = user.getDefaultAddress();
                        updateAddressUI();
                    } else {
                        layoutAddressContent.setVisibility(View.GONE);
                        tvNoAddress.setVisibility(View.VISIBLE);
                    }
                })
                .addOnFailureListener(e -> {
                    layoutAddressContent.setVisibility(View.GONE);
                    tvNoAddress.setVisibility(View.VISIBLE);
                });
    }

    private void updateAddressUI() {
        if (selectedAddress != null) {
            layoutAddressContent.setVisibility(View.VISIBLE);
            tvNoAddress.setVisibility(View.GONE);
            tvName.setText(selectedAddress.getReceiverName());
            tvPhone.setText(selectedAddress.getPhoneNumber());
            tvStreet.setText(selectedAddress.getStreet());
            tvLocation.setText(selectedAddress.getWard() + ", " + selectedAddress.getDistrict() + ", " + selectedAddress.getCity());
        }
    }
}
