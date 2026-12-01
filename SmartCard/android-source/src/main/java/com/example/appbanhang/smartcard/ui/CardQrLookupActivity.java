package com.example.appbanhang.smartcard.ui;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;

import com.example.appbanhang.BaseActivity;
import com.example.appbanhang.R;
import com.example.appbanhang.smartcard.model.VirtualCard;
import com.example.appbanhang.smartcard.service.VirtualCardManager;
import com.example.appbanhang.smartcard.util.CardQrCode;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

/** Read-only card lookup shared by customers and admins, without changing Rules. */
public final class CardQrLookupActivity extends BaseActivity {
    private static final String STATE_CARD_ID = "lookup_card_id";
    private EditText cardIdInput;
    private Button scanButton, lookupButton;
    private ProgressBar progress;
    private TextView message, resultId, resultHolder, resultStatus, resultTier;
    private View result;
    private boolean loading;
    private String lastCardId;

    private final ActivityResultLauncher<ScanOptions> scanner = registerForActivityResult(
            new ScanContract(), scanned -> {
                if (scanned.getContents() == null) {
                    showMessage(getString(R.string.smartcard_qr_cancelled), false);
                } else {
                    lookupCard(scanned.getContents());
                }
            });

    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) launchScanner();
                else showMessage(getString(R.string.smartcard_qr_camera_denied), true);
            });

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_card_qr_lookup);
        findViewById(R.id.btnQrLookupBack).setOnClickListener(v -> finish());
        cardIdInput = findViewById(R.id.edtQrLookupCardId);
        cardIdInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(128), new InputFilter.AllCaps()});
        scanButton = findViewById(R.id.btnScanMemberQr);
        lookupButton = findViewById(R.id.btnLookupMemberCard);
        progress = findViewById(R.id.progressQrLookup);
        message = findViewById(R.id.tvQrLookupMessage);
        result = findViewById(R.id.layoutQrLookupResult);
        resultId = findViewById(R.id.tvQrLookupCardId);
        resultHolder = findViewById(R.id.tvQrLookupHolder);
        resultStatus = findViewById(R.id.tvQrLookupStatus);
        resultTier = findViewById(R.id.tvQrLookupTier);
        scanButton.setOnClickListener(v -> startScan());
        lookupButton.setOnClickListener(v -> lookupCard(cardIdInput.getText().toString()));
        cardIdInput.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            lookupCard(cardIdInput.getText().toString());
            return true;
        });
        if (savedInstanceState != null) {
            String restored = savedInstanceState.getString(STATE_CARD_ID);
            if (restored != null) lookupCard(restored);
        }
    }

    private void startScan() {
        if (loading) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            launchScanner();
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    private void launchScanner() {
        if (isFinishing() || isDestroyed()) return;
        // Discard old card details before scanning another card.
        result.setVisibility(View.GONE);
        message.setVisibility(View.GONE);
        lastCardId = null;
        ScanOptions options = new ScanOptions();
        options.setDesiredBarcodeFormats(ScanOptions.QR_CODE);
        options.setCaptureActivity(CardQrCaptureActivity.class);
        options.setPrompt(getString(R.string.smartcard_qr_scan_prompt));
        options.setBeepEnabled(false);
        options.setBarcodeImageEnabled(false);
        options.setOrientationLocked(true);
        scanner.launch(options);
    }

    private void lookupCard(String payload) {
        if (loading) return;
        result.setVisibility(View.GONE);
        lastCardId = null;
        final String cardId;
        try {
            cardId = CardQrCode.parseCardId(payload);
        } catch (IllegalArgumentException error) {
            showMessage(getString(R.string.smartcard_qr_invalid), true);
            return;
        }
        lastCardId = cardId;
        cardIdInput.setText(cardId);
        setLoading(true);
        message.setVisibility(View.GONE);
        VirtualCardManager.getInstance().getCardById(cardId, new VirtualCardManager.CardCallback() {
            @Override public void onSuccess(VirtualCard card) {
                if (isFinishing() || isDestroyed()) return;
                setLoading(false);
                resultId.setText(card.getCardId());
                resultHolder.setText(getString(R.string.smartcard_qr_holder,
                        card.getCustomerName() == null ? getString(R.string.smartcard_qr_unknown) : card.getCustomerName()));
                int status = card.isActive() ? R.string.smartcard_qr_active
                        : card.isBlocked() ? R.string.smartcard_qr_blocked : R.string.smartcard_qr_revoked;
                resultStatus.setText(getString(R.string.smartcard_qr_status, getString(status)));
                resultStatus.setTextColor(ContextCompat.getColor(CardQrLookupActivity.this,
                        card.isActive() ? R.color.success : R.color.error));
                resultTier.setText(getString(R.string.smartcard_qr_tier,
                        card.getMemberTier() == null ? getString(R.string.smartcard_qr_unknown) : card.getMemberTier()));
                result.setVisibility(View.VISIBLE);
            }
            @Override public void onNotFound() {
                if (isFinishing() || isDestroyed()) return;
                setLoading(false);
                showMessage(getString(R.string.smartcard_qr_not_found), true);
            }
            @Override public void onError(String errorMessage) {
                if (isFinishing() || isDestroyed()) return;
                setLoading(false);
                showMessage(errorMessage, true);
            }
        });
    }

    private void setLoading(boolean loading) {
        this.loading = loading;
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        scanButton.setEnabled(!loading);
        lookupButton.setEnabled(!loading);
        cardIdInput.setEnabled(!loading);
    }
    private void showMessage(String text, boolean error) {
        if (isFinishing() || isDestroyed()) return;
        message.setText(text);
        message.setTextColor(ContextCompat.getColor(this, error ? R.color.error : R.color.text_secondary));
        message.setVisibility(View.VISIBLE);
    }
    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (lastCardId != null) outState.putString(STATE_CARD_ID, lastCardId);
    }
}
