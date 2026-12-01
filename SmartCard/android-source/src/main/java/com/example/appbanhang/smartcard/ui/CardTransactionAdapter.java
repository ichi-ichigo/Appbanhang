package com.example.appbanhang.smartcard.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.appbanhang.R;
import com.example.appbanhang.smartcard.model.CardTransaction;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class CardTransactionAdapter extends RecyclerView.Adapter<CardTransactionAdapter.ViewHolder> {

    private final Context context;
    private List<CardTransaction> list = new ArrayList<>();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());

    public CardTransactionAdapter(Context context) {
        this.context = context;
    }

    public void setTransactions(List<CardTransaction> transactions) {
        this.list = (transactions != null) ? transactions : new ArrayList<>();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_card_transaction, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        CardTransaction tx = list.get(position);

        boolean isTopUp = CardTransaction.TYPE_TOP_UP.equalsIgnoreCase(tx.getType());

        if (isTopUp) {
            holder.tvTxIcon.setText("💰");
            holder.tvTxType.setText("Nạp tiền vào ví");
            holder.tvTxAmount.setText(String.format(Locale.getDefault(), "+ %,d đ", tx.getAmount()));
            holder.tvTxAmount.setTextColor(ContextCompat.getColor(context, R.color.success));
        } else {
            holder.tvTxIcon.setText("🛍️");
            holder.tvTxType.setText("Thanh toán đơn hàng");
            holder.tvTxAmount.setText(String.format(Locale.getDefault(), "- %,d đ", tx.getAmount()));
            holder.tvTxAmount.setTextColor(ContextCompat.getColor(context, R.color.price));
        }

        String note = (tx.getNote() != null && !tx.getNote().isEmpty()) ? tx.getNote() : tx.getTransactionId();
        holder.tvTxNote.setText(note);
        holder.tvTxTime.setText(dateFormat.format(new Date(tx.getTimestamp())));
    }

    @Override
    public int getItemCount() {
        return list.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvTxIcon, tvTxType, tvTxNote, tvTxTime, tvTxAmount;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTxIcon = itemView.findViewById(R.id.tvTxIcon);
            tvTxType = itemView.findViewById(R.id.tvTxType);
            tvTxNote = itemView.findViewById(R.id.tvTxNote);
            tvTxTime = itemView.findViewById(R.id.tvTxTime);
            tvTxAmount = itemView.findViewById(R.id.tvTxAmount);
        }
    }
}

