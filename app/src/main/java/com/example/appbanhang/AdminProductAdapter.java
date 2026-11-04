package com.example.appbanhang;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.appbanhang.models.ProductStatus;
import com.google.firebase.firestore.DocumentSnapshot;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

/**
 * Adapter cho danh sách sản phẩm trong khu vực quản trị.
 */
public class AdminProductAdapter extends RecyclerView.Adapter<AdminProductAdapter.ProductViewHolder> {

    public interface OnProductClickListener {
        void onClick(String productId);
    }

    private final List<DocumentSnapshot> docs;
    private final OnProductClickListener listener;
    private final NumberFormat vndFormat = NumberFormat.getNumberInstance(new Locale("vi", "VN"));

    public AdminProductAdapter(List<DocumentSnapshot> docs, OnProductClickListener listener) {
        this.docs = docs;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ProductViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_admin_product, parent, false);
        return new ProductViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ProductViewHolder holder, int position) {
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

    class ProductViewHolder extends RecyclerView.ViewHolder {
        private final ImageView ivImage;
        private final TextView tvName;
        private final TextView tvStatus;
        private final TextView tvPrice;
        private final TextView tvStock;

        ProductViewHolder(View itemView) {
            super(itemView);
            ivImage = itemView.findViewById(R.id.iv_admin_product_image);
            tvName = itemView.findViewById(R.id.tv_admin_product_name);
            tvStatus = itemView.findViewById(R.id.tv_admin_product_status);
            tvPrice = itemView.findViewById(R.id.tv_admin_product_price);
            tvStock = itemView.findViewById(R.id.tv_admin_product_stock);
        }

        void bind(DocumentSnapshot doc) {
            // Tên
            String name = doc.getString("name");
            tvName.setText(name != null ? name : "Sản phẩm chưa có tên");

            // Ảnh
            String imageUrl = doc.getString("imageUrl");
            if (imageUrl != null && !imageUrl.isEmpty()) {
                Glide.with(itemView.getContext())
                        .load(imageUrl)
                        .placeholder(android.R.color.darker_gray)
                        .into(ivImage);
            } else {
                ivImage.setImageResource(android.R.color.darker_gray);
            }

            // Trạng thái
            String statusStr = doc.getString("status");
            ProductStatus status = ProductStatus.fromFirestore(statusStr);
            tvStatus.setText(status != null ? status.getLabel() : (statusStr != null ? statusStr : "—"));
            
            // Màu sắc trạng thái
            if (status == ProductStatus.ACTIVE) {
                tvStatus.setTextColor(itemView.getContext().getResources().getColor(R.color.primary, null));
            } else if (status == ProductStatus.ARCHIVED) {
                tvStatus.setTextColor(itemView.getContext().getResources().getColor(android.R.color.holo_red_dark, null));
            } else {
                tvStatus.setTextColor(itemView.getContext().getResources().getColor(android.R.color.darker_gray, null));
            }

            // Giá
            Object priceObj = doc.get("price");
            if (priceObj instanceof Number) {
                tvPrice.setText(vndFormat.format(((Number) priceObj).longValue()) + " đ");
            } else {
                tvPrice.setText("—");
            }

            // Tồn kho (tổng)
            Object stockObj = doc.get("stock");
            if (stockObj instanceof Number) {
                tvStock.setText("Tổng tồn kho: " + ((Number) stockObj).longValue());
            } else {
                tvStock.setText("Tổng tồn kho: 0");
            }
        }
    }
}
