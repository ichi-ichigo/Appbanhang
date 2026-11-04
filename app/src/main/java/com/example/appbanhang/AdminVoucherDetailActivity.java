package com.example.appbanhang;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.managers.AdminAccessManager;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.SetOptions;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Man hinh them/sua Voucher.
 */
public class AdminVoucherDetailActivity extends BaseActivity {

    private ProgressBar progressAccess;
    private View contentLayout;
    private TextView tvTitle;
    private ImageButton btnBack;

    private EditText etCode;
    private Spinner spinnerStatus;
    private Spinner spinnerType;
    private EditText etValue;
    private EditText etMaxDiscount;
    private LinearLayout layoutMaxDiscount;
    private EditText etMinOrder;
    private EditText etMaxUsage;
    private Button btnValidFrom;
    private Button btnValidUntil;
    private Button btnSave;

    private final AdminAccessManager adminAccessManager = AdminAccessManager.getInstance();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy", new Locale("vi", "VN"));

    private String voucherId;
    private Date selectedValidFrom = null;
    private Date selectedValidUntil = null;
    private boolean isSaving = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_voucher_detail);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        voucherId = getIntent().getStringExtra("voucher_id");

        initViews();
        verifyAccessThenLoad();
    }

    private void initViews() {
        progressAccess = findViewById(R.id.progress_voucher_detail_access);
        contentLayout = findViewById(R.id.voucher_detail_content);
        tvTitle = findViewById(R.id.tv_admin_voucher_title);
        btnBack = findViewById(R.id.btn_admin_voucher_detail_back);

        etCode = findViewById(R.id.et_voucher_code);
        spinnerStatus = findViewById(R.id.spinner_edit_voucher_status);
        spinnerType = findViewById(R.id.spinner_voucher_type);
        etValue = findViewById(R.id.et_voucher_value);
        etMaxDiscount = findViewById(R.id.et_voucher_max_discount);
        layoutMaxDiscount = findViewById(R.id.layout_max_discount);
        etMinOrder = findViewById(R.id.et_voucher_min_order);
        etMaxUsage = findViewById(R.id.et_voucher_max_usage);
        btnValidFrom = findViewById(R.id.btn_valid_from);
        btnValidUntil = findViewById(R.id.btn_valid_until);
        btnSave = findViewById(R.id.btn_save_voucher);

        btnBack.setOnClickListener(v -> finish());
        btnSave.setOnClickListener(v -> saveVoucher());

        btnValidFrom.setOnClickListener(v -> pickDate(true));
        btnValidUntil.setOnClickListener(v -> pickDate(false));

        // Spinners
        String[] statusOptions = {"DRAFT", "ACTIVE", "EXPIRED"};
        ArrayAdapter<String> statusAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, statusOptions);
        statusAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerStatus.setAdapter(statusAdapter);

        String[] typeOptions = {"Cố định (FIXED)", "Phần trăm (PERCENT)"};
        ArrayAdapter<String> typeAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, typeOptions);
        typeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerType.setAdapter(typeAdapter);
        spinnerType.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                // Hien thi Max Discount chi khi chon PERCENT
                layoutMaxDiscount.setVisibility(position == 1 ? View.VISIBLE : View.GONE);
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        if (voucherId == null) {
            tvTitle.setText("Them Voucher moi");
        } else {
            tvTitle.setText("Sua thong tin Voucher");
        }
    }

    private void verifyAccessThenLoad() {
        progressAccess.setVisibility(View.VISIBLE);
        contentLayout.setVisibility(View.GONE);

        adminAccessManager.resolveCurrentRole(true, new AdminAccessManager.RoleCallback() {
            @Override
            public void onSuccess(String role) {
                if (!AdminAccessManager.ROLE_SUPER_ADMIN.equals(role)
                        && !AdminAccessManager.ROLE_ADMIN.equals(role)
                        && !"marketing".equals(role)) {
                    Toast.makeText(AdminVoucherDetailActivity.this, "Khong co quyen.", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                progressAccess.setVisibility(View.GONE);
                contentLayout.setVisibility(View.VISIBLE);

                if (voucherId != null) {
                    loadVoucherData();
                }
            }
            @Override
            public void onError(String message) {
                Toast.makeText(AdminVoucherDetailActivity.this, message, Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    private void loadVoucherData() {
        FirebaseHelper.getFirestore().collection("vouchers").document(voucherId).get()
                .addOnSuccessListener(doc -> {
                    if (!doc.exists()) {
                        Toast.makeText(this, "Voucher khong ton tai.", Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }

                    etCode.setText(doc.getString("code"));
                    etCode.setEnabled(false); // Code tao roi khong the sua

                    String status = doc.getString("status");
                    if ("ACTIVE".equals(status)) spinnerStatus.setSelection(1);
                    else if ("EXPIRED".equals(status)) spinnerStatus.setSelection(2);
                    else spinnerStatus.setSelection(0);

                    String type = doc.getString("discountType");
                    if ("PERCENT".equals(type)) spinnerType.setSelection(1);
                    else spinnerType.setSelection(0);

                    Object val = doc.get("discountValue");
                    if (val instanceof Number) etValue.setText(String.valueOf(((Number) val).longValue()));

                    Object maxDiscount = doc.get("maxDiscount");
                    if (maxDiscount instanceof Number) etMaxDiscount.setText(String.valueOf(((Number) maxDiscount).longValue()));

                    Object minOrder = doc.get("minOrderAmount");
                    if (minOrder instanceof Number) etMinOrder.setText(String.valueOf(((Number) minOrder).longValue()));

                    Object maxUsage = doc.get("maxUsage");
                    if (maxUsage instanceof Number) etMaxUsage.setText(String.valueOf(((Number) maxUsage).longValue()));

                    Object validFrom = doc.get("validFrom");
                    if (validFrom instanceof Timestamp) {
                        selectedValidFrom = ((Timestamp) validFrom).toDate();
                        btnValidFrom.setText(dateFormat.format(selectedValidFrom));
                    }

                    Object validUntil = doc.get("validUntil");
                    if (validUntil instanceof Timestamp) {
                        selectedValidUntil = ((Timestamp) validUntil).toDate();
                        btnValidUntil.setText(dateFormat.format(selectedValidUntil));
                    }
                })
                .addOnFailureListener(e -> Toast.makeText(this, "Loi: " + e.getMessage(), Toast.LENGTH_SHORT).show());
    }

    private void pickDate(boolean isFrom) {
        Calendar c = Calendar.getInstance();
        Date currentDate = isFrom ? selectedValidFrom : selectedValidUntil;
        if (currentDate != null) {
            c.setTime(currentDate);
        }

        new DatePickerDialog(this, (view, year, month, dayOfMonth) -> {
            Calendar selected = Calendar.getInstance();
            selected.set(year, month, dayOfMonth, 0, 0, 0);
            selected.set(Calendar.MILLISECOND, 0);
            
            if (isFrom) {
                selectedValidFrom = selected.getTime();
                btnValidFrom.setText(dateFormat.format(selectedValidFrom));
            } else {
                // Het han thi tinh vao cuoi ngay 23:59:59
                selected.set(Calendar.HOUR_OF_DAY, 23);
                selected.set(Calendar.MINUTE, 59);
                selected.set(Calendar.SECOND, 59);
                selectedValidUntil = selected.getTime();
                btnValidUntil.setText(dateFormat.format(selectedValidUntil));
            }
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void saveVoucher() {
        if (isSaving) return;

        String code = etCode.getText().toString().trim().toUpperCase();
        String valStr = etValue.getText().toString().trim();

        if (code.isEmpty() || valStr.isEmpty()) {
            Toast.makeText(this, "Vui long nhap Code va Gia tri giam.", Toast.LENGTH_SHORT).show();
            return;
        }

        long val = Long.parseLong(valStr);
        String type = spinnerType.getSelectedItemPosition() == 0 ? "FIXED" : "PERCENT";
        
        if (type.equals("PERCENT") && (val <= 0 || val > 100)) {
            Toast.makeText(this, "Phan tram giam phai tu 1-100.", Toast.LENGTH_SHORT).show();
            return;
        }

        String status = "DRAFT";
        if (spinnerStatus.getSelectedItemPosition() == 1) status = "ACTIVE";
        else if (spinnerStatus.getSelectedItemPosition() == 2) status = "EXPIRED";

        long minOrder = etMinOrder.getText().toString().trim().isEmpty() ? 0 : Long.parseLong(etMinOrder.getText().toString().trim());
        long maxUsage = etMaxUsage.getText().toString().trim().isEmpty() ? 0 : Long.parseLong(etMaxUsage.getText().toString().trim());
        
        Long maxDiscount = null;
        if (type.equals("PERCENT") && !etMaxDiscount.getText().toString().trim().isEmpty()) {
            maxDiscount = Long.parseLong(etMaxDiscount.getText().toString().trim());
        }

        setSavingState(true);

        Map<String, Object> data = new HashMap<>();
        data.put("code", code);
        data.put("status", status);
        data.put("discountType", type);
        data.put("discountValue", val);
        data.put("minOrderAmount", minOrder);
        data.put("maxUsage", maxUsage);
        if (maxDiscount != null) data.put("maxDiscount", maxDiscount);
        
        if (selectedValidFrom != null) data.put("validFrom", new Timestamp(selectedValidFrom));
        else data.put("validFrom", null);
        
        if (selectedValidUntil != null) data.put("validUntil", new Timestamp(selectedValidUntil));
        else data.put("validUntil", null);

        DocumentReference ref;
        if (voucherId == null) {
            // Khi tao moi, lay id la code luon (cho de query validation sau nay)
            ref = FirebaseHelper.getFirestore().collection("vouchers").document(code);
            data.put("usageCount", 0);
            data.put("createdAt", FieldValue.serverTimestamp());
        } else {
            ref = FirebaseHelper.getFirestore().collection("vouchers").document(voucherId);
        }

        ref.set(data, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    setSavingState(false);
                    Toast.makeText(this, "Da luu Voucher thanh cong!", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .addOnFailureListener(e -> {
                    setSavingState(false);
                    Toast.makeText(this, "Loi: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void setSavingState(boolean saving) {
        isSaving = saving;
        btnSave.setEnabled(!saving);
        btnSave.setText(saving ? "Đang lưu..." : "Lưu Voucher");
    }
}

