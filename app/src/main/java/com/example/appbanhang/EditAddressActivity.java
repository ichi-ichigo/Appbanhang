package com.example.appbanhang;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;

import com.example.appbanhang.firebase.FirestoreRepository;
import com.example.appbanhang.managers.AuthManager;
import com.example.appbanhang.models.User;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class EditAddressActivity extends BaseActivity {
    private EditText etFullName, etPhone, etStreet, etProvince, etPostalCode, etCountry;
    private CheckBox cbIsDefault;
    private Button btnGetLocation, btnOpenMap, btnSaveAddress;
    private ImageView btnBack;
    private ProgressBar progressLocation;
    private TextView tvLocationStatus;

    private FusedLocationProviderClient fusedLocationClient;
    private double currentLat = 0.0;
    private double currentLng = 0.0;

    private com.example.appbanhang.models.Address editingAddress = null;
    private User currentUser;

    // ── LAUNCHER: xin quyền vị trí ──
    private final ActivityResultLauncher<String> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    fetchLocationThenOpenMap();
                } else {
                    Toast.makeText(this, "Quyền vị trí bị từ chối. Bạn có thể nhập địa chỉ thủ công.", Toast.LENGTH_LONG).show();
                }
            });

    // ── LAUNCHER: nhận kết quả từ MapPickerActivity ──
    private final ActivityResultLauncher<Intent> mapPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    Intent data = result.getData();
                    double lat = data.getDoubleExtra(MapPickerActivity.EXTRA_LATITUDE, 0.0);
                    double lng = data.getDoubleExtra(MapPickerActivity.EXTRA_LONGITUDE, 0.0);
                    String addressLine = data.getStringExtra(MapPickerActivity.EXTRA_ADDRESS);

                    currentLat = lat;
                    currentLng = lng;

                    // Điền địa chỉ vào form nếu decode được
                    if (addressLine != null && !addressLine.isEmpty()) {
                        etStreet.setText(addressLine);
                        // Thử decode thêm tỉnh/thành từ tọa độ nếu ô tỉnh đang trống
                        if (etProvince.getText().toString().trim().isEmpty()) {
                            decodeProvinceFromCoords(lat, lng);
                        }
                        showLocationStatus(getString(R.string.billing_location_success));
                    } else {
                        showLocationStatus(getString(R.string.billing_address_not_found));
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_edit_address);

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        currentUser = AuthManager.getInstance().getCurrentUser();

        initViews();

        editingAddress = (com.example.appbanhang.models.Address) getIntent().getSerializableExtra("address_to_edit");
        if (editingAddress != null) {
            populateData();
        } else {
            // Địa chỉ mới — điền sẵn thông tin user nếu có
            if (currentUser != null) {
                etFullName.setText(currentUser.getFullName());
                etPhone.setText(currentUser.getPhoneNumber());
            }
        }

        btnBack.setOnClickListener(v -> finish());

        // Nút GPS: xin quyền → lấy vị trí → mở bản đồ
        btnGetLocation.setOnClickListener(v -> checkPermissionAndOpenMap());

        // Nút mở thẳng bản đồ (không cần GPS, dùng tọa độ hiện tại hoặc mặc định HN)
        btnOpenMap.setOnClickListener(v -> openMapPicker());

        btnSaveAddress.setOnClickListener(v -> saveAddress());
    }

    // ─────────────────────────────────────────────────────────────────
    //  KHỞI TẠO VIEWS
    // ─────────────────────────────────────────────────────────────────

    private void initViews() {
        etFullName   = findViewById(R.id.edt_full_name);
        etPhone      = findViewById(R.id.edt_phone);
        etStreet     = findViewById(R.id.edt_street);
        etProvince   = findViewById(R.id.edt_province);
        etPostalCode = findViewById(R.id.edt_postal_code);
        etCountry    = findViewById(R.id.edt_country);
        cbIsDefault  = findViewById(R.id.cb_is_default);
        btnGetLocation = findViewById(R.id.btn_get_location);
        btnOpenMap   = findViewById(R.id.btn_open_map);
        btnSaveAddress = findViewById(R.id.btn_save_address);
        btnBack      = findViewById(R.id.btn_back);
        progressLocation = findViewById(R.id.progress_location);
        tvLocationStatus = findViewById(R.id.tv_location_status);

        if (etCountry.getText().toString().isEmpty()) {
            etCountry.setText("Việt Nam");
        }
    }

    private void populateData() {
        etFullName.setText(editingAddress.getFullName());
        etPhone.setText(editingAddress.getPhoneNumber());
        etStreet.setText(editingAddress.getStreet());
        etProvince.setText(editingAddress.getProvince());
        etPostalCode.setText(editingAddress.getPostalCode());
        etCountry.setText(editingAddress.getCountry());
        cbIsDefault.setChecked(editingAddress.isDefault());
        currentLat = editingAddress.getLatitude();
        currentLng = editingAddress.getLongitude();
    }

    // ─────────────────────────────────────────────────────────────────
    //  GPS → MỞ BẢN ĐỒ
    // ─────────────────────────────────────────────────────────────────

    /** Kiểm tra quyền GPS rồi lấy vị trí trước khi mở bản đồ */
    private void checkPermissionAndOpenMap() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            fetchLocationThenOpenMap();
        } else {
            requestPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION);
        }
    }

    /** Lấy vị trí GPS hiện tại → truyền vào MapPickerActivity làm điểm xuất phát */
    private void fetchLocationThenOpenMap() {
        if (progressLocation != null) progressLocation.setVisibility(View.VISIBLE);
        showLocationStatus(getString(R.string.billing_getting_location));

        try {
            fusedLocationClient.getLastLocation().addOnSuccessListener(this, location -> {
                if (progressLocation != null) progressLocation.setVisibility(View.GONE);
                if (location != null) {
                    currentLat = location.getLatitude();
                    currentLng = location.getLongitude();
                }
                // Dù GPS có hay không → vẫn mở bản đồ (với tọa độ hiện tại hoặc mặc định)
                openMapPicker();
            }).addOnFailureListener(e -> {
                if (progressLocation != null) progressLocation.setVisibility(View.GONE);
                showLocationStatus(getString(R.string.billing_address_not_found));
                openMapPicker(); // Mở bản đồ dù thất bại, dùng tọa độ mặc định
            });
        } catch (SecurityException e) {
            if (progressLocation != null) progressLocation.setVisibility(View.GONE);
            openMapPicker();
        }
    }

    /** Mở MapPickerActivity với tọa độ hiện tại */
    private void openMapPicker() {
        Intent intent = new Intent(this, MapPickerActivity.class);
        intent.putExtra(MapPickerActivity.EXTRA_LATITUDE,  currentLat);
        intent.putExtra(MapPickerActivity.EXTRA_LONGITUDE, currentLng);
        mapPickerLauncher.launch(intent);
    }

    // ─────────────────────────────────────────────────────────────────
    //  DECODE TỈNH/THÀNH từ tọa độ (chạy nền, không chặn UI)
    // ─────────────────────────────────────────────────────────────────

    private void decodeProvinceFromCoords(double lat, double lng) {
        Geocoder geocoder = new Geocoder(this, new Locale("vi", "VN"));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                geocoder.getFromLocation(lat, lng, 1, new Geocoder.GeocodeListener() {
                    @Override
                    public void onGeocode(List<Address> addresses) {
                        runOnUiThread(() -> applyProvinceFromAddresses(addresses));
                    }
                    @Override
                    public void onError(String errorMessage) { /* Bỏ qua lỗi tỉnh */ }
                });
            } catch (Exception ignored) { }
        } else {
            new Thread(() -> {
                List<Address> addresses = null;
                try {
                    addresses = geocoder.getFromLocation(lat, lng, 1);
                } catch (IOException ignored) { }
                final List<Address> result = addresses;
                runOnUiThread(() -> applyProvinceFromAddresses(result));
            }).start();
        }
    }

    private void applyProvinceFromAddresses(List<Address> addresses) {
        if (addresses != null && !addresses.isEmpty()) {
            Address addr = addresses.get(0);
            String province = addr.getAdminArea();
            String postalCode = addr.getPostalCode();
            if (province != null && !province.isEmpty() && etProvince.getText().toString().trim().isEmpty()) {
                etProvince.setText(province);
            }
            if (postalCode != null && !postalCode.isEmpty() && etPostalCode.getText().toString().trim().isEmpty()) {
                etPostalCode.setText(postalCode);
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────
    //  HELPER UI
    // ─────────────────────────────────────────────────────────────────

    private void showLocationStatus(String message) {
        if (tvLocationStatus != null) tvLocationStatus.setText(message);
    }

    // ─────────────────────────────────────────────────────────────────
    //  LƯU ĐỊA CHỈ
    // ─────────────────────────────────────────────────────────────────

    private void saveAddress() {
        String fullName = etFullName.getText().toString().trim();
        String phone    = etPhone.getText().toString().trim();
        String street   = etStreet.getText().toString().trim();

        if (fullName.isEmpty() || phone.isEmpty() || street.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập đủ thông tin bắt buộc", Toast.LENGTH_SHORT).show();
            return;
        }

        if (currentUser == null) return;

        List<com.example.appbanhang.models.Address> saved = currentUser.getSavedAddresses();
        if (saved == null) {
            saved = new ArrayList<>();
            currentUser.setSavedAddresses(saved);
        }

        boolean setAsDefault = cbIsDefault.isChecked();
        if (saved.isEmpty()) {
            setAsDefault = true; // Địa chỉ đầu tiên luôn là mặc định
        }

        if (setAsDefault) {
            for (com.example.appbanhang.models.Address a : saved) {
                a.setDefault(false);
            }
        }

        if (editingAddress == null) {
            editingAddress = new com.example.appbanhang.models.Address();
            saved.add(editingAddress);
        } else {
            for (int i = 0; i < saved.size(); i++) {
                if (saved.get(i).getId().equals(editingAddress.getId())) {
                    saved.set(i, editingAddress);
                    break;
                }
            }
        }

        editingAddress.setFullName(fullName);
        editingAddress.setPhoneNumber(phone);
        editingAddress.setStreet(street);
        editingAddress.setProvince(etProvince.getText().toString().trim());
        editingAddress.setPostalCode(etPostalCode.getText().toString().trim());
        editingAddress.setCountry(etCountry.getText().toString().trim());
        editingAddress.setDefault(setAsDefault);
        editingAddress.setLatitude(currentLat);
        editingAddress.setLongitude(currentLng);

        AuthManager.getInstance().updateCurrentUser(new AuthManager.AuthCallback() {
            @Override
            public void onSuccess(User result) {
                Toast.makeText(EditAddressActivity.this, "Lưu thành công", Toast.LENGTH_SHORT).show();
                finish();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(EditAddressActivity.this, "Lỗi khi lưu địa chỉ", Toast.LENGTH_SHORT).show();
            }
        });
    }
}
