package com.example.appbanhang.smartcard.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.example.appbanhang.R;

/**
 * Hộp thoại (Dialog) bàn phím số bảo mật dùng để nhập mã PIN 6 số.
 * Che ký tự dạng chấm tròn (●), chặn chụp màn hình thông thường.
 */
public class PinInputDialog extends Dialog {

    public interface OnPinListener {
        void onPinEntered(String pin, PinInputDialog dialog);
        default void onCancel() {}
    }

    private final StringBuilder pinBuilder = new StringBuilder();
    private final TextView[] dots = new TextView[6];
    private TextView tvTitle;
    private TextView tvSubtitle;
    private TextView tvWarning;
    private OnPinListener listener;
    private boolean submitting;

    public PinInputDialog(@NonNull Context context) {
        super(context);
        initView(context);
    }

    private void initView(Context context) {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_pin_input, null);
        view.setSaveEnabled(false);
        setContentView(view);

        if (getWindow() != null) {
            getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }

        tvTitle = view.findViewById(R.id.tvPinDialogTitle);
        tvSubtitle = view.findViewById(R.id.tvPinDialogSubtitle);
        tvWarning = view.findViewById(R.id.tvPinWarning);

        dots[0] = view.findViewById(R.id.dot1);
        dots[1] = view.findViewById(R.id.dot2);
        dots[2] = view.findViewById(R.id.dot3);
        dots[3] = view.findViewById(R.id.dot4);
        dots[4] = view.findViewById(R.id.dot5);
        dots[5] = view.findViewById(R.id.dot6);

        // Thiết lập sự kiện cho bàn phím số 0-9
        int[] buttonIds = {
                R.id.btnKey0, R.id.btnKey1, R.id.btnKey2, R.id.btnKey3, R.id.btnKey4,
                R.id.btnKey5, R.id.btnKey6, R.id.btnKey7, R.id.btnKey8, R.id.btnKey9
        };

        for (int id : buttonIds) {
            Button btn = view.findViewById(id);
            btn.setOnClickListener(v -> {
                if (!submitting && pinBuilder.length() < 6) {
                    pinBuilder.append(btn.getText());
                    updateDots();
                    if (pinBuilder.length() == 6 && listener != null) {
                        setSubmitting(true);
                        listener.onPinEntered(pinBuilder.toString(), this);
                    }
                }
            });
        }

        // Phím Xóa (Clear)
        Button btnClear = view.findViewById(R.id.btnKeyClear);
        btnClear.setOnClickListener(v -> {
            pinBuilder.setLength(0);
            updateDots();
            hideWarning();
        });

        // Phím Backspace
        Button btnBack = view.findViewById(R.id.btnKeyBack);
        btnBack.setOnClickListener(v -> {
            if (pinBuilder.length() > 0) {
                pinBuilder.deleteCharAt(pinBuilder.length() - 1);
                updateDots();
                hideWarning();
            }
        });

        // Nút Hủy
        Button btnCancel = view.findViewById(R.id.btnCancelPin);
        btnCancel.setOnClickListener(v -> {
            if (listener != null) {
                listener.onCancel();
            }
            dismiss();
        });

        setCancelable(false);
    }

    public PinInputDialog setTitleText(String title) {
        if (tvTitle != null && title != null) {
            tvTitle.setText(title);
        }
        return this;
    }

    public PinInputDialog setSubtitleText(String subtitle) {
        if (tvSubtitle != null && subtitle != null) {
            tvSubtitle.setText(subtitle);
        }
        return this;
    }

    public PinInputDialog setOnPinListener(OnPinListener listener) {
        this.listener = listener;
        return this;
    }

    public void showWarning(String warning) {
        setSubmitting(false);
        if (tvWarning != null) {
            tvWarning.setText(warning);
            tvWarning.setVisibility(View.VISIBLE);
        }
        // Xóa mã vừa nhập để người dùng nhập lại
        clearPin();
    }

    public void hideWarning() {
        if (tvWarning != null) {
            tvWarning.setVisibility(View.GONE);
        }
    }

    public void clearPin() {
        pinBuilder.setLength(0);
        updateDots();
    }

    private void setSubmitting(boolean submitting) {
        this.submitting = submitting;
        int[] ids = {R.id.btnKey0, R.id.btnKey1, R.id.btnKey2, R.id.btnKey3,
                R.id.btnKey4, R.id.btnKey5, R.id.btnKey6, R.id.btnKey7,
                R.id.btnKey8, R.id.btnKey9, R.id.btnKeyClear, R.id.btnKeyBack, R.id.btnCancelPin};
        for (int id : ids) findViewById(id).setEnabled(!submitting);
    }

    private void updateDots() {
        int length = pinBuilder.length();
        for (int i = 0; i < 6; i++) {
            if (i < length) {
                dots[i].setText("●");
                dots[i].setTextColor(getContext().getResources().getColor(R.color.primary));
            } else {
                dots[i].setText("○");
                dots[i].setTextColor(getContext().getResources().getColor(R.color.text_secondary));
            }
        }
    }
}
