package com.example.appbanhang;

import android.app.Activity;
import android.content.Intent;
import android.location.Address;
import android.location.Geocoder;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;

import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.MapStyleOptions;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * MapPickerActivity — chọn vị trí giao hàng trên Google Maps.
 * Nhận vào: lat, lng (double) qua Intent extras.
 * Trả về:   lat, lng, address_line (String) qua setResult RESULT_OK.
 */
public class MapPickerActivity extends FragmentActivity implements OnMapReadyCallback {

    // Keys cho Intent extras (dùng chung với EditAddressActivity)
    public static final String EXTRA_LATITUDE  = "map_lat";
    public static final String EXTRA_LONGITUDE = "map_lng";
    public static final String EXTRA_ADDRESS   = "map_address";

    // Tọa độ mặc định: Hà Nội
    private static final double DEFAULT_LAT  = 21.0285;
    private static final double DEFAULT_LNG  = 105.8542;
    private static final float  DEFAULT_ZOOM = 16f;

    // UI
    private TextView    tvAddressPreview;
    private ProgressBar progressGeocoding;
    private Button      btnConfirm;
    private ImageView   btnBack;

    // Map
    private GoogleMap googleMap;
    private Marker    pinMarker;

    // State
    private double selectedLat;
    private double selectedLng;
    private String selectedAddress = "";
    private volatile boolean isGeocoding = false;

    // ─────────────────────────────────────────────────────────────────
    //  LIFECYCLE
    // ─────────────────────────────────────────────────────────────────

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_map_picker);

        // Lấy tọa độ ban đầu từ Intent
        double initLat = getIntent().getDoubleExtra(EXTRA_LATITUDE, 0.0);
        double initLng = getIntent().getDoubleExtra(EXTRA_LONGITUDE, 0.0);

        // Dùng Hà Nội nếu chưa có tọa độ
        selectedLat = (initLat == 0.0 && initLng == 0.0) ? DEFAULT_LAT : initLat;
        selectedLng = (initLat == 0.0 && initLng == 0.0) ? DEFAULT_LNG : initLng;

        initViews();
        initMap();
    }

    // ─────────────────────────────────────────────────────────────────
    //  KHỞI TẠO
    // ─────────────────────────────────────────────────────────────────

    private void initViews() {
        tvAddressPreview  = findViewById(R.id.tv_address_preview);
        progressGeocoding = findViewById(R.id.progress_geocoding);
        btnConfirm        = findViewById(R.id.btn_confirm_location);
        btnBack           = findViewById(R.id.btn_map_back);

        btnBack.setOnClickListener(v -> finish());

        btnConfirm.setOnClickListener(v ->
                returnResult(selectedAddress, selectedLat, selectedLng));
    }

    private void initMap() {
        SupportMapFragment mapFragment =
                (SupportMapFragment) getSupportFragmentManager().findFragmentById(R.id.map_fragment);
        if (mapFragment != null) {
            mapFragment.getMapAsync(this);
        }
    }

    // ─────────────────────────────────────────────────────────────────
    //  GOOGLE MAPS CALLBACK
    // ─────────────────────────────────────────────────────────────────

    @Override
    public void onMapReady(GoogleMap map) {
        googleMap = map;

        // Áp dụng style tùy chỉnh từ mapstyle.withgoogle.com
        try {
            MapStyleOptions style = MapStyleOptions.loadRawResourceStyle(this, R.raw.map_style);
            googleMap.setMapStyle(style);
        } catch (Exception e) {
            // Nếu lỗi load style → bản đồ vẫn hoạt động bình thường (style mặc định)
        }

        // Tắt nút "My Location" mặc định của Google (mình tự xử lý GPS ở EditAddressActivity)
        googleMap.getUiSettings().setMyLocationButtonEnabled(false);
        googleMap.getUiSettings().setZoomControlsEnabled(true);
        googleMap.getUiSettings().setCompassEnabled(true);

        // Di chuyển camera đến vị trí ban đầu
        LatLng startLatLng = new LatLng(selectedLat, selectedLng);
        googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(startLatLng, DEFAULT_ZOOM));

        // Đặt pin marker có thể kéo
        pinMarker = googleMap.addMarker(new MarkerOptions()
                .position(startLatLng)
                .title("Vị trí giao hàng")
                .draggable(true)
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED)));

        // Decode địa chỉ ban đầu
        decodeToAddress(selectedLat, selectedLng);

        // ── SỰ KIỆN TAP trên bản đồ → dịch pin đến chỗ tap ──
        googleMap.setOnMapClickListener(latLng -> {
            selectedLat = latLng.latitude;
            selectedLng = latLng.longitude;
            if (pinMarker != null) pinMarker.setPosition(latLng);
            decodeToAddress(selectedLat, selectedLng);
        });

        // ── SỰ KIỆN KÉO PIN xong → decode địa chỉ mới ──
        googleMap.setOnMarkerDragListener(new GoogleMap.OnMarkerDragListener() {
            @Override
            public void onMarkerDragStart(Marker marker) {
                tvAddressPreview.setText(getString(R.string.map_dragging));
            }

            @Override
            public void onMarkerDrag(Marker marker) {
                // Đang kéo — không cần làm gì
            }

            @Override
            public void onMarkerDragEnd(Marker marker) {
                selectedLat = marker.getPosition().latitude;
                selectedLng = marker.getPosition().longitude;
                decodeToAddress(selectedLat, selectedLng);
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────
    //  GEOCODING — tọa độ → địa chỉ text
    // ─────────────────────────────────────────────────────────────────

    private void decodeToAddress(double lat, double lng) {
        if (isGeocoding) return;

        showGeocodingProgress(true);
        isGeocoding = true;

        Geocoder geocoder = new Geocoder(this, new Locale("vi", "VN"));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+ — callback bất đồng bộ
            try {
                geocoder.getFromLocation(lat, lng, 1, new Geocoder.GeocodeListener() {
                    @Override
                    public void onGeocode(List<Address> addresses) {
                        runOnUiThread(() -> {
                            isGeocoding = false;
                            showGeocodingProgress(false);
                            handleAddressResult(addresses);
                        });
                    }

                    @Override
                    public void onError(String errorMessage) {
                        runOnUiThread(() -> {
                            isGeocoding = false;
                            showGeocodingProgress(false);
                            tvAddressPreview.setText(getString(R.string.map_geocode_error));
                            btnConfirm.setEnabled(true);
                        });
                    }
                });
            } catch (Exception e) {
                isGeocoding = false;
                showGeocodingProgress(false);
                tvAddressPreview.setText(getString(R.string.map_geocode_error));
                btnConfirm.setEnabled(true);
            }
        } else {
            // Android < 13 — chạy trên thread riêng
            new Thread(() -> {
                List<Address> addresses = null;
                try {
                    addresses = geocoder.getFromLocation(lat, lng, 1);
                } catch (IOException ignored) { }
                final List<Address> result = addresses;
                runOnUiThread(() -> {
                    isGeocoding = false;
                    showGeocodingProgress(false);
                    handleAddressResult(result);
                });
            }).start();
        }
    }

    private void handleAddressResult(List<Address> addresses) {
        if (addresses != null && !addresses.isEmpty()) {
            String line = addresses.get(0).getAddressLine(0);
            if (line != null && !line.isEmpty()) {
                selectedAddress = line;
                tvAddressPreview.setText(line);
            } else {
                selectedAddress = "";
                tvAddressPreview.setText(getString(R.string.map_address_unknown));
            }
        } else {
            selectedAddress = "";
            tvAddressPreview.setText(getString(R.string.map_address_not_found));
        }
        btnConfirm.setEnabled(true);
    }

    private void showGeocodingProgress(boolean show) {
        progressGeocoding.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            tvAddressPreview.setText(getString(R.string.map_finding_address));
            btnConfirm.setEnabled(false);
        }
    }

    // ─────────────────────────────────────────────────────────────────
    //  TRẢ KẾT QUẢ VỀ EditAddressActivity
    // ─────────────────────────────────────────────────────────────────

    private void returnResult(String address, double lat, double lng) {
        Intent result = new Intent();
        result.putExtra(EXTRA_LATITUDE,  lat);
        result.putExtra(EXTRA_LONGITUDE, lng);
        result.putExtra(EXTRA_ADDRESS,   address);
        setResult(Activity.RESULT_OK, result);
        finish();
    }
}
