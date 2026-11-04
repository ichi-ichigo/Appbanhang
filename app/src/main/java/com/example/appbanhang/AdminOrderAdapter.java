package com.example.appbanhang;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.appbanhang.models.OrderStatus;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * RecyclerView Adapter để hiển thị danh sách đơn hàng trong khu quản trị.
 */
public class AdminOrderAdapter extends RecyclerView.Adapter<AdminOrderAdapter.OrderViewHolder> {

    public interface OnOrderClickListener {
        void onClick(String orderId);
    }

    private final List<DocumentSnapshot> docs;
    private final OnOrderClickListener listener;
    private final NumberFormat vndFormat = NumberFormat.getNumberInstance(new Locale("vi", "VN"));
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy HH:mm", new Locale("vi", "VN"));

    public AdminOrderAdapter(List<DocumentSnapshot> docs, OnOrderClickListener listener) {
        this.docs = docs;
        this.listener = listener;
    }

    @NonNull
    @Override
    public OrderViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_admin_order, parent, false);
        return new OrderViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull OrderViewHolder holder, int position) {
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

    class OrderViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvOrderCode;
        private final TextView tvOrderStatus;
        private final TextView tvOrderTotal;
        private final TextView tvOrderDate;
        private final TextView tvCustomerInfo;

        OrderViewHolder(View itemView) {
            super(itemView);
            tvOrderCode = itemView.findViewById(R.id.tv_admin_order_code);
            tvOrderStatus = itemView.findViewById(R.id.tv_admin_order_status);
            tvOrderTotal = itemView.findViewById(R.id.tv_admin_order_total);
            tvOrderDate = itemView.findViewById(R.id.tv_admin_order_date);
            tvCustomerInfo = itemView.findViewById(R.id.tv_admin_order_customer);
        }

        void bind(DocumentSnapshot doc) {
            // Mã đơn.
            String orderCode = doc.getString("orderCode");
            Object localOrderId = doc.get("orderId");
            if (orderCode == null && localOrderId instanceof Number) {
                orderCode = "ORD-" + ((Number) localOrderId).intValue();
            }
            
            String defaultCode = doc.getId();
            if (defaultCode.length() > 8) defaultCode = defaultCode.substring(0, 8);
            tvOrderCode.setText(orderCode != null ? orderCode : defaultCode.toUpperCase());

            // Trạng thái.
            String statusStr = doc.getString("status");
            OrderStatus status = OrderStatus.fromFirestore(statusStr);
            tvOrderStatus.setText(status != null ? status.getLabel() : (statusStr != null ? statusStr : "—"));

            // Tổng tiền.
            Object totalObj = doc.get("totalVnd");
            if (totalObj instanceof Number) {
                tvOrderTotal.setText(vndFormat.format(((Number) totalObj).longValue()) + " đ");
            } else {
                // Fallback cho đơn cũ dùng field totalAmount.
                Object legacyTotal = doc.get("totalAmount");
                tvOrderTotal.setText(legacyTotal instanceof Number
                        ? vndFormat.format(((Number) legacyTotal).longValue()) + " đ"
                        : "—");
            }

            // Ngày tạo.
            Object createdAt = doc.get("createdAt");
            if (createdAt instanceof Timestamp) {
                Date date = ((Timestamp) createdAt).toDate();
                tvOrderDate.setText(dateFormat.format(date));
            } else {
                tvOrderDate.setText("—");
            }

            // Thông tin khách (email hoặc địa chỉ).
            String address = doc.getString("deliveryAddress");
            tvCustomerInfo.setText(address != null && !address.isEmpty()
                    ? address
                    : doc.getString("customerUid") != null ? doc.getString("customerUid") : "—");
        }
    }
}
