package com.example.appbanhang.smartcard.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.example.appbanhang.BaseActivity;
import com.example.appbanhang.R;
import com.example.appbanhang.smartcard.model.CardProfile;
import com.example.appbanhang.smartcard.model.VirtualCard;
import com.example.appbanhang.smartcard.service.VirtualCardManager;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Base64;

/** The plaintext profile is shown only after PIN and is never stored in instance state. */
public final class CardProfileActivity extends BaseActivity {
    public static final String EXTRA_CARD_ID = "card_id";
    private EditText name, birth, town, phone, email, address;
    private ImageView photo;
    private Button save, choosePhoto, removePhoto;
    private ProgressBar progress;
    private VirtualCard card;
    private CardProfile profile;
    private boolean loaded;
    private final ActivityResultLauncher<String> picker = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> {
                if (uri == null || profile == null) return;
                try {
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inJustDecodeBounds = true;
                    try (InputStream input = getContentResolver().openInputStream(uri)) {
                        BitmapFactory.decodeStream(input, null, options);
                    }
                    if (options.outWidth <= 0 || options.outHeight <= 0) throw new IllegalArgumentException();
                    options.inSampleSize = 1;
                    while (options.outWidth / options.inSampleSize > 256 || options.outHeight / options.inSampleSize > 256) {
                        options.inSampleSize *= 2;
                    }
                    options.inJustDecodeBounds = false;
                    Bitmap decoded;
                    try (InputStream input = getContentResolver().openInputStream(uri)) {
                        decoded = BitmapFactory.decodeStream(input, null, options);
                    }
                    if (decoded == null) throw new IllegalArgumentException();
                    float scale = Math.min(1f, 96f / Math.max(decoded.getWidth(), decoded.getHeight()));
                    Bitmap thumbnail = Bitmap.createScaledBitmap(decoded,
                            Math.max(1, Math.round(decoded.getWidth() * scale)),
                            Math.max(1, Math.round(decoded.getHeight() * scale)), true);
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    thumbnail.compress(Bitmap.CompressFormat.JPEG, 70, bytes);
                    if (bytes.size() > CardProfile.MAX_PHOTO_BYTES) throw new IllegalArgumentException();
                    profile.photoBase64 = Base64.getEncoder().encodeToString(bytes.toByteArray());
                    photo.setImageBitmap(thumbnail);
                } catch (Exception error) {
                    toast("Không đọc được ảnh. Vui lòng chọn ảnh nhỏ hơn.");
                }
            });

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.activity_card_profile);
        findViewById(R.id.btnProfileBack).setOnClickListener(v -> finish());
        name = findViewById(R.id.edtCardProfileName);
        birth = findViewById(R.id.edtCardProfileBirth);
        town = findViewById(R.id.edtCardProfileTown);
        phone = findViewById(R.id.edtCardProfilePhone);
        email = findViewById(R.id.edtCardProfileEmail);
        address = findViewById(R.id.edtCardProfileAddress);
        photo = findViewById(R.id.ivCardProfilePhoto);
        save = findViewById(R.id.btnSaveCardProfile);
        choosePhoto = findViewById(R.id.btnChooseCardProfilePhoto);
        removePhoto = findViewById(R.id.btnRemoveCardProfilePhoto);
        progress = findViewById(R.id.progressCardProfile);
        for (EditText input : fields()) input.setSaveEnabled(false);
        save.setOnClickListener(v -> {
            try {
                profile.fullName = name.getText().toString();
                profile.dateOfBirth = birth.getText().toString();
                profile.homeTown = town.getText().toString();
                profile.phone = phone.getText().toString();
                profile.email = email.getText().toString();
                profile.address = address.getText().toString();
                profile.validate();
                askPin(true);
            } catch (IllegalArgumentException error) { toast(error.getMessage()); }
        });
        choosePhoto.setOnClickListener(v -> picker.launch("image/*"));
        removePhoto.setOnClickListener(v -> { profile.photoBase64 = ""; photo.setImageDrawable(null); });
        busy(true);
        VirtualCardManager.getInstance().getCardById(getIntent().getStringExtra(EXTRA_CARD_ID), new VirtualCardManager.CardCallback() {
            public void onSuccess(VirtualCard value) {
                if (isFinishing() || isDestroyed()) return;
                card = value;
                busy(false);
                askPin(false);
            }
            public void onNotFound() { toast("Không tìm thấy thẻ."); finish(); }
            public void onError(String message) { toast(message); finish(); }
        });
    }

    private EditText[] fields() { return new EditText[]{name, birth, town, phone, email, address}; }
    private void askPin(boolean writing) {
        new PinInputDialog(this).setTitleText(writing ? "Xác nhận PIN để lưu hồ sơ" : "Nhập PIN để mở hồ sơ")
                .setSubtitleText("Thông tin cá nhân được mã hóa bằng AES")
                .setOnPinListener(new PinInputDialog.OnPinListener() {
                    public void onPinEntered(String pin, PinInputDialog dialog) {
                        busy(true);
                        VirtualCardManager.ProfileCallback callback = new VirtualCardManager.ProfileCallback() {
                            public void onSuccess(CardProfile value) {
                                if (isFinishing() || isDestroyed()) return;
                                dialog.dismiss();
                                profile = value;
                                loaded = true;
                                showProfile();
                                busy(false);
                                setResult(RESULT_OK);
                                if (writing) toast("Đã mã hóa và lưu hồ sơ thẻ.");
                            }
                            public void onError(String message) {
                                if (isFinishing() || isDestroyed()) return;
                                busy(false);
                                if (!card.isActive()) {
                                    dialog.dismiss(); setResult(RESULT_OK); toast(message); finish();
                                } else dialog.showWarning(message);
                            }
                        };
                        if (writing) VirtualCardManager.getInstance().saveProfile(card, pin, profile, callback);
                        else VirtualCardManager.getInstance().loadProfile(card, pin, callback);
                    }
                    public void onCancel() { if (!loaded) finish(); }
                }).show();
    }
    private void showProfile() {
        name.setText(profile.fullName);
        birth.setText(profile.dateOfBirth);
        town.setText(profile.homeTown);
        phone.setText(profile.phone);
        email.setText(profile.email);
        address.setText(profile.address);
        photo.setImageDrawable(null);
        if (!profile.photoBase64.isEmpty()) {
            byte[] bytes = Base64.getDecoder().decode(profile.photoBase64);
            photo.setImageBitmap(BitmapFactory.decodeByteArray(bytes, 0, bytes.length));
        }
    }
    private void busy(boolean value) {
        progress.setVisibility(value ? View.VISIBLE : View.GONE);
        save.setEnabled(!value && loaded);
        choosePhoto.setEnabled(!value && loaded);
        removePhoto.setEnabled(!value && loaded);
        for (EditText input : fields()) input.setEnabled(!value && loaded);
    }
    private void toast(String text) {
        if (!isFinishing() && !isDestroyed()) Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
