package com.example.appbanhang.smartcard.ui;

import com.example.appbanhang.smartcard.model.VirtualCard;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Management fields only; cryptographic metadata belongs to the separate security demo. */
final class AdminCardDetails {
    private AdminCardDetails() {}
    static String describe(VirtualCard card) {
        SimpleDateFormat dates = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault());
        String issued = card.getIssuedAt() > 0 ? dates.format(new Date(card.getIssuedAt())) : "Chưa cập nhật";
        String updated = card.getUpdatedAt() > 0 ? dates.format(new Date(card.getUpdatedAt())) : "Chưa cập nhật";
        String status = card.isActive() ? "Hoạt động" : card.isBlocked() ? "Đã khóa" : "Không hoạt động";
        return "Mã thẻ: " + card.getCardId() + "\n"
                + "Chủ thẻ: " + card.getCustomerName() + "\n"
                + "Trạng thái: " + status + "\n"
                + "Hạng: " + card.getMemberTier() + " | Điểm: " + card.getRewardPoints() + "\n"
                + "Số dư ví: " + String.format(Locale.getDefault(), "%,d đ", card.getBalance()) + "\n"
                + "Ngày phát hành: " + issued + "\n"
                + "Cập nhật gần nhất: " + updated + "\n"
                + "Số lần sai PIN: " + card.getFailedAttempts() + "/" + card.getMaxAttempts();
    }
}
