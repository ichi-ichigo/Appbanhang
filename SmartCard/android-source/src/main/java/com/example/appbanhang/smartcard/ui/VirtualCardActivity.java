package com.example.appbanhang.smartcard.ui;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.appbanhang.R;
import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.smartcard.model.PinVerificationResult;
import com.example.appbanhang.smartcard.model.CardTransaction;
import com.example.appbanhang.smartcard.model.VirtualCard;
import com.example.appbanhang.smartcard.service.VirtualCardManager;
import com.example.appbanhang.smartcard.util.QrCodeHelper;
import com.google.firebase.auth.FirebaseUser;

import java.util.List;
import java.util.Locale;

public class VirtualCardActivity extends AppCompatActivity {

    private ProgressBar progressBar;
    private LinearLayout layoutNoCard;
    private View layoutCardLoadError;
    private TextView tvCardLoadError;
    private View layoutCardContent;
    private LinearLayout layoutBlockedAlert;

    private TextView tvMemberTier, tvCardStatusBadge, tvCardNumber, tvCardHolderName, tvCardBalance, tvQrCardId;
    private ImageView ivCardQrCode;
    private Button btnIssueCard, btnTopUp, btnChangePin, btnSecurityInfo;
    private TextView tvNoTransactions;
    private RecyclerView rvTransactions;
    private CardTransactionAdapter transactionAdapter;

    private VirtualCard currentCard;
    private final ActivityResultLauncher<Intent> profileLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> loadCardData());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_virtual_card);

        initViews();
        setupEvents();
        loadCardData();
    }

    private void initViews() {
        ImageButton btnBack = findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> finish());

        progressBar = findViewById(R.id.progressBarCard);
        layoutNoCard = findViewById(R.id.layoutNoCard);
        layoutCardLoadError = findViewById(R.id.layoutCardLoadError);
        tvCardLoadError = findViewById(R.id.tvCardLoadError);
        findViewById(R.id.btnRetryLoadCard).setOnClickListener(v -> loadCardData());
        layoutCardContent = findViewById(R.id.layoutCardContent);
        layoutBlockedAlert = findViewById(R.id.layoutBlockedAlert);

        tvMemberTier = findViewById(R.id.tvMemberTier);
        tvCardStatusBadge = findViewById(R.id.tvCardStatusBadge);
        tvCardNumber = findViewById(R.id.tvCardNumber);
        tvCardHolderName = findViewById(R.id.tvCardHolderName);
        tvCardBalance = findViewById(R.id.tvCardBalance);
        tvQrCardId = findViewById(R.id.tvQrCardId);
        ivCardQrCode = findViewById(R.id.ivCardQrCode);

        btnIssueCard = findViewById(R.id.btnIssueCard);
        btnTopUp = findViewById(R.id.btnTopUp);
        btnChangePin = findViewById(R.id.btnChangePin);
        btnSecurityInfo = findViewById(R.id.btnSecurityInfo);

        tvNoTransactions = findViewById(R.id.tvNoTransactions);
        rvTransactions = findViewById(R.id.rvTransactions);
        rvTransactions.setLayoutManager(new LinearLayoutManager(this));
        transactionAdapter = new CardTransactionAdapter(this);
        rvTransactions.setAdapter(transactionAdapter);
    }

    private void setupEvents() {
        findViewById(R.id.btnSimulatorConnection).setOnClickListener(v->profileLauncher.launch(new Intent(this,JavaCardConnectionActivity.class)));
        findViewById(R.id.btnCardProfile).setOnClickListener(v -> {
            if (currentCard != null) profileLauncher.launch(new Intent(this, CardProfileActivity.class)
                    .putExtra(CardProfileActivity.EXTRA_CARD_ID, currentCard.getCardId()));
        });
        findViewById(R.id.btnOpenCardQrLookup).setOnClickListener(v ->
                startActivity(new Intent(this, CardQrLookupActivity.class)));
        // Nút phát hành thẻ mới
        btnIssueCard.setOnClickListener(v -> showIssueCardPinDialog());

        // Nút nạp tiền vào ví thẻ
        btnTopUp.setOnClickListener(v -> {
            if (currentCard == null) return;
            if (currentCard.isBlocked()) {
                Toast.makeText(this, "Thẻ đang bị khóa, không thể nạp tiền!", Toast.LENGTH_SHORT).show();
                return;
            }
            showTopUpDialog();
        });

        // Nút đổi mã PIN
        btnChangePin.setOnClickListener(v -> {
            if (currentCard == null) return;
            if (currentCard.isBlocked()) {
                Toast.makeText(this, "Thẻ đang bị khóa, không thể đổi PIN!", Toast.LENGTH_SHORT).show();
                return;
            }
            showChangePinDialog();
        });

        // Nút xem chi tiết bảo mật & mô phỏng APDU
        if (btnSecurityInfo != null) {
            btnSecurityInfo.setOnClickListener(v -> showSecurityDemoDialog());
        }
    }

    private void loadCardData() {
        progressBar.setVisibility(View.VISIBLE);
        layoutNoCard.setVisibility(View.GONE);
        layoutCardContent.setVisibility(View.GONE);
        layoutCardLoadError.setVisibility(View.GONE);
        currentCard = null;

        VirtualCardManager.getInstance().getCardForCurrentUser(new VirtualCardManager.CardCallback() {
            @Override
            public void onSuccess(VirtualCard card) {
                progressBar.setVisibility(View.GONE);
                currentCard = card;
                displayCardDetails(card);
                loadTransactions(card.getCardId());
            }

            @Override
            public void onNotFound() {
                progressBar.setVisibility(View.GONE);
                layoutNoCard.setVisibility(View.VISIBLE);
                layoutCardContent.setVisibility(View.GONE);
            }

            @Override
            public void onError(String errorMessage) {
                progressBar.setVisibility(View.GONE);
                tvCardLoadError.setText(errorMessage);
                layoutCardLoadError.setVisibility(View.VISIBLE);
            }
        });
    }

    private void displayCardDetails(VirtualCard card) {
        layoutNoCard.setVisibility(View.GONE);
        layoutCardLoadError.setVisibility(View.GONE);
        layoutCardContent.setVisibility(View.VISIBLE);
        btnTopUp.setEnabled(card.isActive());
        btnChangePin.setEnabled(card.isActive());

        tvMemberTier.setText(card.getMemberTier());
        tvCardNumber.setText(formatCardNumber(card.getCardId()));
        tvCardHolderName.setText(card.getCustomerName() != null ? card.getCustomerName().toUpperCase() : "KHÁCH HÀNG");
        tvCardBalance.setText(String.format(Locale.getDefault(), "%,d đ", card.getBalance()));
        tvQrCardId.setText(card.getCardId());

        // Kiểm tra trạng thái thẻ
        if (card.isBlocked()) {
            tvCardStatusBadge.setText("● ĐÃ BỊ KHÓA");
            tvCardStatusBadge.setBackgroundColor(Color.parseColor("#991B1B"));
            tvCardStatusBadge.setTextColor(Color.parseColor("#FCA5A5"));
            layoutBlockedAlert.setVisibility(View.VISIBLE);
        } else if (!card.isActive()) {
            tvCardStatusBadge.setText("● ĐÃ THU HỒI");
            layoutBlockedAlert.setVisibility(View.VISIBLE);
        } else {
            tvCardStatusBadge.setText("● HOẠT ĐỘNG");
            tvCardStatusBadge.setBackgroundColor(Color.parseColor("#166534"));
            tvCardStatusBadge.setTextColor(Color.parseColor("#86EFAC"));
            layoutBlockedAlert.setVisibility(View.GONE);
        }

        // Tạo mã QR Code
        try {
            Bitmap qrBitmap = QrCodeHelper.generateQrBitmap(card.getCardId(), 320);
            ivCardQrCode.setImageBitmap(qrBitmap);
            ivCardQrCode.setVisibility(View.VISIBLE);
        } catch (IllegalArgumentException | IllegalStateException error) {
            ivCardQrCode.setImageDrawable(null);
            ivCardQrCode.setVisibility(View.GONE);
            Toast.makeText(this, R.string.smartcard_qr_generation_error, Toast.LENGTH_LONG).show();
        }
    }

    private void loadTransactions(String cardId) {
        VirtualCardManager.getInstance().getTransactions(cardId, new VirtualCardManager.TransactionListCallback() {
            @Override
            public void onSuccess(List<CardTransaction> transactions) {
                if (transactions == null || transactions.isEmpty()) {
                    tvNoTransactions.setVisibility(View.VISIBLE);
                    rvTransactions.setVisibility(View.GONE);
                } else {
                    tvNoTransactions.setVisibility(View.GONE);
                    rvTransactions.setVisibility(View.VISIBLE);
                    transactionAdapter.setTransactions(transactions);
                }
            }

            @Override
            public void onError(String errorMessage) {
                tvNoTransactions.setVisibility(View.VISIBLE);
                tvNoTransactions.setText("Không thể tải lịch sử giao dịch: " + errorMessage);
            }
        });
    }

    // Hiển thị dialog thiết lập PIN khi phát hành thẻ mới
    private void showIssueCardPinDialog() {
        FirebaseUser user = FirebaseHelper.getAuth().getCurrentUser();
        String holderName = (user != null && user.getDisplayName() != null && !user.getDisplayName().isEmpty())
                ? user.getDisplayName()
                : "Khách hàng thân thiết";

        new PinInputDialog(this)
                .setTitleText("Thiết lập mã PIN thẻ")
                .setSubtitleText("Nhập mã PIN 6 số để bảo vệ thẻ của bạn")
                .setOnPinListener((pin, dialog) -> {
                    dialog.dismiss();
                    // Xác nhận lại mã PIN
                    new PinInputDialog(VirtualCardActivity.this)
                            .setTitleText("Xác nhận lại mã PIN")
                            .setSubtitleText("Vui lòng nhập lại đúng mã PIN 6 số vừa đặt")
                            .setOnPinListener((confirmPin, confirmDialog) -> {
                                if (!pin.equals(confirmPin)) {
                                    confirmDialog.showWarning("Mã PIN xác nhận không khớp! Vui lòng thử lại.");
                                    return;
                                }
                                confirmDialog.dismiss();
                                progressBar.setVisibility(View.VISIBLE);
                                btnIssueCard.setEnabled(false);

                                VirtualCardManager.getInstance().issueCard(VirtualCardActivity.this, holderName, pin, new VirtualCardManager.CardCallback() {
                                    @Override
                                    public void onSuccess(VirtualCard card) {
                                        progressBar.setVisibility(View.GONE);
                                        btnIssueCard.setEnabled(true);
                                        currentCard = card;
                                        Toast.makeText(VirtualCardActivity.this, "Phát hành thẻ thành công!", Toast.LENGTH_SHORT).show();
                                        displayCardDetails(card);
                                        loadTransactions(card.getCardId());
                                    }

                                    @Override
                                    public void onNotFound() {}

                                    @Override
                                    public void onError(String errorMessage) {
                                        progressBar.setVisibility(View.GONE);
                                        btnIssueCard.setEnabled(true);
                                        Toast.makeText(VirtualCardActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                                    }
                                });
                            })
                            .show();
                })
                .show();
    }

    // Hiển thị Dialog chọn số tiền nạp
    private void showTopUpDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_top_up);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        EditText edtCustomAmount = dialog.findViewById(R.id.edtCustomAmount);
        Button btn50k = dialog.findViewById(R.id.btnAmount50k);
        Button btn100k = dialog.findViewById(R.id.btnAmount100k);
        Button btn200k = dialog.findViewById(R.id.btnAmount200k);
        Button btn500k = dialog.findViewById(R.id.btnAmount500k);
        Button btnCancel = dialog.findViewById(R.id.btnCancelTopUp);
        Button btnConfirm = dialog.findViewById(R.id.btnConfirmTopUp);

        btn50k.setOnClickListener(v -> edtCustomAmount.setText("50000"));
        btn100k.setOnClickListener(v -> edtCustomAmount.setText("100000"));
        btn200k.setOnClickListener(v -> edtCustomAmount.setText("200000"));
        btn500k.setOnClickListener(v -> edtCustomAmount.setText("500000"));

        btnCancel.setOnClickListener(v -> dialog.dismiss());

        btnConfirm.setOnClickListener(v -> {
            String str = edtCustomAmount.getText().toString().trim();
            if (str.isEmpty()) {
                Toast.makeText(this, "Vui lòng chọn hoặc nhập số tiền nạp", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                long amount = Long.parseLong(str);
                if (amount <= 0) {
                    Toast.makeText(this, "Số tiền phải lớn hơn 0đ", Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();

                // Xác thực PIN trước khi nạp tiền
                new PinInputDialog(VirtualCardActivity.this)
                        .setTitleText("Xác thực PIN nạp tiền")
                        .setSubtitleText("Nhập mã PIN để nạp " + String.format(Locale.getDefault(), "%,d đ", amount) + " vào ví")
                        .setOnPinListener((pin, pinDialog) -> {
                            VirtualCardManager.getInstance().topUpBalance(VirtualCardActivity.this, currentCard, pin, amount, new VirtualCardManager.TransactionCallback() {
                                @Override
                                public void onSuccess(CardTransaction transaction, VirtualCard updatedCard) {
                                    pinDialog.dismiss();
                                    currentCard = updatedCard;
                                    displayCardDetails(updatedCard);
                                    loadTransactions(updatedCard.getCardId());
                                    Toast.makeText(VirtualCardActivity.this, "Nạp tiền thành công!", Toast.LENGTH_SHORT).show();
                                }

                                @Override
                                public void onError(String errorMessage) {
                                    if (currentCard.isBlocked()) {
                                        pinDialog.dismiss();
                                        displayCardDetails(currentCard);
                                    } else {
                                        pinDialog.showWarning(errorMessage);
                                    }
                                }
                            });
                        })
                        .show();

            } catch (NumberFormatException e) {
                Toast.makeText(this, "Số tiền không hợp lệ", Toast.LENGTH_SHORT).show();
            }
        });

        dialog.show();
    }

    // Đổi mã PIN
    private void showChangePinDialog() {
        new PinInputDialog(this)
                .setTitleText("Xác thực PIN hiện tại")
                .setSubtitleText("Vui lòng nhập mã PIN hiện tại của bạn")
                .setOnPinListener((oldPin, oldDialog) -> {
                    // Applet verifies the old PIN when committing the PIN change.
                    oldDialog.dismiss();

                    // Nhập PIN mới
                    new PinInputDialog(VirtualCardActivity.this)
                            .setTitleText("Nhập mã PIN mới")
                            .setSubtitleText("Mã PIN mới gồm 6 chữ số khác mã cũ")
                            .setOnPinListener((newPin, newDialog) -> {
                                if (oldPin.equals(newPin)) {
                                    newDialog.showWarning("Mã PIN mới không được trùng mã cũ!");
                                    return;
                                }
                                newDialog.dismiss();

                                // Xác nhận lại PIN mới
                                new PinInputDialog(VirtualCardActivity.this)
                                        .setTitleText("Xác nhận mã PIN mới")
                                        .setSubtitleText("Nhập lại mã PIN mới để hoàn tất")
                                        .setOnPinListener((confirmNewPin, confirmDialog) -> {
                                            if (!newPin.equals(confirmNewPin)) {
                                                confirmDialog.showWarning("Mã xác nhận không khớp!");
                                                return;
                                            }

                                            VirtualCardManager.getInstance().changePinAndSync(currentCard, oldPin, newPin, new VirtualCardManager.VerifyCallback() {
                                                @Override
                                                public void onResult(PinVerificationResult result) {
                                                    confirmDialog.dismiss();
                                                    displayCardDetails(currentCard);
                                                    if (result.isSuccess()) {
                                                        Toast.makeText(VirtualCardActivity.this, "Đổi mã PIN thành công!", Toast.LENGTH_SHORT).show();
                                                    } else {
                                                        Toast.makeText(VirtualCardActivity.this, result.getMessage(), Toast.LENGTH_LONG).show();
                                                    }
                                                }

                                                @Override
                                                public void onError(String errorMessage) {
                                                    confirmDialog.dismiss();
                                                    Toast.makeText(VirtualCardActivity.this, errorMessage, Toast.LENGTH_SHORT).show();
                                                }
                                            });
                                        })
                                        .show();
                            })
                            .show();
                })
                .show();
    }

    // Hiển thị dialog demo Kỹ thuật Bảo mật & APDU
    private void showSecurityDemoDialog() {
        if(currentCard==null)return;
        if(!currentCard.isJavaCard()){
            new PinInputDialog(this).setTitleText("Xác thực thẻ").setOnPinListener((pin,popup)->VirtualCardManager.getInstance().verifyPinAndSync(currentCard,pin,new VirtualCardManager.VerifyCallback(){
                public void onResult(PinVerificationResult result){if(result.isSuccess()){popup.dismiss();displayCardDetails(currentCard);AppletSecurityDialog.show(VirtualCardActivity.this,currentCard,()->displayCardDetails(currentCard));}else popup.showWarning(result.getMessage());}
                public void onError(String message){popup.showWarning(message);}
            })).show();return;
        }
        AppletSecurityDialog.show(this,currentCard,()->displayCardDetails(currentCard));
    }


    private String formatCardNumber(String cardId) {
        if (cardId == null || cardId.length() < 8) return cardId;
        return cardId.substring(0, 4) + " •••• •••• " + cardId.substring(cardId.length() - 4);
    }
}
