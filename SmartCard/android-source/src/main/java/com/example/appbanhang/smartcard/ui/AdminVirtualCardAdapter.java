package com.example.appbanhang.smartcard.ui;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.appbanhang.R;
import com.example.appbanhang.smartcard.model.VirtualCard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AdminVirtualCardAdapter extends RecyclerView.Adapter<AdminVirtualCardAdapter.ViewHolder> {

    public interface OnCardActionListener {
        void onUnlock(VirtualCard card);
        void onLock(VirtualCard card);
        void onDetails(VirtualCard card);
    }

    private final Context context;
    private List<VirtualCard> cardList = new ArrayList<>();
    private OnCardActionListener listener;

    public AdminVirtualCardAdapter(Context context, OnCardActionListener listener) {
        this.context = context;
        this.listener = listener;
    }

    public void setCards(List<VirtualCard> list) {
        this.cardList = (list != null) ? list : new ArrayList<>();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_admin_virtual_card, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        VirtualCard card = cardList.get(position);

        holder.tvCardId.setText(card.getCardId());
        holder.tvHolderName.setText("Chủ thẻ: " + (card.getCustomerName() != null ? card.getCustomerName().toUpperCase() : "KHÁCH HÀNG"));
        holder.tvTierAndPoints.setText("Hạng: " + card.getMemberTier() + " (" + card.getRewardPoints() + " điểm)");
        holder.tvBalance.setText(String.format(Locale.getDefault(), "%,d đ", card.getBalance()));

        boolean isBlocked = card.isBlocked();

        if (isBlocked) {
            holder.tvStatus.setText("● ĐÃ BỊ KHÓA");
            holder.tvStatus.setBackgroundColor(Color.parseColor("#FEE2E2"));
            holder.tvStatus.setTextColor(Color.parseColor("#991B1B"));

            holder.tvFailedAttempts.setVisibility(View.VISIBLE);
            holder.tvFailedAttempts.setText(card.getFailedAttempts() >= card.getMaxAttempts()
                    ? String.format(Locale.getDefault(), "⚠️ Thẻ đã bị khóa do nhập sai PIN %d/%d lần!", card.getFailedAttempts(), card.getMaxAttempts())
                    : "Thẻ đang bị tạm khóa.");

            holder.btnUnlock.setVisibility(View.VISIBLE);
            holder.btnLock.setVisibility(View.GONE);
        } else if (card.isActive()) {
            holder.tvStatus.setText("● HOẠT ĐỘNG");
            holder.tvStatus.setBackgroundColor(Color.parseColor("#DCFCE7"));
            holder.tvStatus.setTextColor(Color.parseColor("#166534"));

            if (card.getFailedAttempts() > 0) {
                holder.tvFailedAttempts.setVisibility(View.VISIBLE);
                holder.tvFailedAttempts.setText(String.format(Locale.getDefault(),
                        "⚠️ Đã nhập sai PIN %d/%d lần (sắp bị khóa)", card.getFailedAttempts(), card.getMaxAttempts()));
            } else {
                holder.tvFailedAttempts.setVisibility(View.GONE);
            }

            holder.btnUnlock.setVisibility(View.GONE);
            holder.btnLock.setVisibility(View.VISIBLE);
        } else {
            holder.tvStatus.setText("● KHÔNG HOẠT ĐỘNG");
            holder.tvStatus.setBackgroundColor(Color.parseColor("#E3EAED"));
            holder.tvStatus.setTextColor(Color.parseColor("#6E7A80"));
            holder.tvFailedAttempts.setVisibility(View.GONE);
            holder.btnUnlock.setVisibility(View.GONE);
            holder.btnLock.setVisibility(View.GONE);
        }

        holder.btnUnlock.setOnClickListener(v -> {
            if (listener != null) listener.onUnlock(card);
        });

        holder.btnLock.setOnClickListener(v -> {
            if (listener != null) listener.onLock(card);
        });

        holder.btnDetails.setOnClickListener(v -> {
            if (listener != null) listener.onDetails(card);
        });
    }

    @Override
    public int getItemCount() {
        return cardList.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvCardId, tvStatus, tvHolderName, tvTierAndPoints, tvBalance, tvFailedAttempts;
        Button btnUnlock, btnLock, btnDetails;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvCardId = itemView.findViewById(R.id.tvAdminCardId);
            tvStatus = itemView.findViewById(R.id.tvAdminCardStatus);
            tvHolderName = itemView.findViewById(R.id.tvAdminHolderName);
            tvTierAndPoints = itemView.findViewById(R.id.tvAdminTierAndPoints);
            tvBalance = itemView.findViewById(R.id.tvAdminBalance);
            tvFailedAttempts = itemView.findViewById(R.id.tvAdminFailedAttempts);

            btnUnlock = itemView.findViewById(R.id.btnAdminUnlockCard);
            btnLock = itemView.findViewById(R.id.btnAdminLockCard);
            btnDetails = itemView.findViewById(R.id.btnAdminCardDetails);
        }
    }
}
