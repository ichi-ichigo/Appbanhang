package com.example.appbanhang;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AdminVoucherAdapter extends RecyclerView.Adapter<AdminVoucherAdapter.VoucherViewHolder> {

    public interface OnVoucherClickListener {
        void onClick(String voucherId);
    }

    private final List<DocumentSnapshot> docs;
    private final OnVoucherClickListener listener;
    private final NumberFormat vndFormat = NumberFormat.getNumberInstance(new Locale("vi", "VN"));
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy", new Locale("vi", "VN"));

    public AdminVoucherAdapter(List<DocumentSnapshot> docs, OnVoucherClickListener listener) {
        this.docs = docs;
        this.listener = listener;
    }

    @NonNull
    @Override
    public VoucherViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_admin_voucher, parent, false);
        return new VoucherViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull VoucherViewHolder holder, int position) {
        DocumentSnapshot doc = docs.get(position);
        holder.bind(doc);
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onClick(doc.getId());
        });
    }

    @Override
    public int getItemCount() {
        return docs.size();
    }

    class VoucherViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvCode;
        private final TextView tvStatus;
        private final TextView tvDesc;
        private final TextView tvUsage;
        private final TextView tvDates;

        VoucherViewHolder(View itemView) {
            super(itemView);
            tvCode = itemView.findViewById(R.id.tv_admin_voucher_code);
            tvStatus = itemView.findViewById(R.id.tv_admin_voucher_status);
            tvDesc = itemView.findViewById(R.id.tv_admin_voucher_desc);
            tvUsage = itemView.findViewById(R.id.tv_admin_voucher_usage);
            tvDates = itemView.findViewById(R.id.tv_admin_voucher_dates);
        }

        void bind(DocumentSnapshot doc) {
            String code = doc.getString("code");
            tvCode.setText(code != null ? code : doc.getId());

            String status = doc.getString("status");
            tvStatus.setText(status != null ? status : "DRAFT");
            if ("ACTIVE".equals(status)) {
                tvStatus.setTextColor(itemView.getContext().getResources().getColor(R.color.primary, null));
            } else {
                tvStatus.setTextColor(itemView.getContext().getResources().getColor(android.R.color.darker_gray, null));
            }

            String type = doc.getString("discountType");
            Object value = doc.get("discountValue");
            if ("PERCENT".equals(type) && value instanceof Number) {
                tvDesc.setText("Giảm " + ((Number) value).longValue() + "%");
            } else if ("FIXED".equals(type) && value instanceof Number) {
                tvDesc.setText("Giảm " + vndFormat.format(((Number) value).longValue()) + "đ");
            } else {
                tvDesc.setText("Không rõ loại giảm giá");
            }

            long usage = doc.get("usageCount") instanceof Number ? ((Number) doc.get("usageCount")).longValue() : 0;
            long maxUsage = doc.get("maxUsage") instanceof Number ? ((Number) doc.get("maxUsage")).longValue() : 0;
            tvUsage.setText("Đã dùng: " + usage + (maxUsage > 0 ? " / " + maxUsage : ""));

            Object validUntil = doc.get("validUntil");
            if (validUntil instanceof Timestamp) {
                Date date = ((Timestamp) validUntil).toDate();
                tvDates.setText("HSD: " + dateFormat.format(date));
            } else {
                tvDates.setText("HSD: Vô thời hạn");
            }
        }
    }
}
