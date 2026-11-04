package com.example.appbanhang.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.appbanhang.AddToCartActivity;
import com.example.appbanhang.MainActivity;
import com.example.appbanhang.ProductDetailActivity;
import com.example.appbanhang.R;
import com.example.appbanhang.adapters.WishlistAdapter;
import com.example.appbanhang.firebase.FirestoreRepository;
import com.example.appbanhang.managers.WishlistManager;
import com.example.appbanhang.models.Product;

import java.util.List;

public class WishlistFragment extends Fragment {

    private RecyclerView recyclerWishlist;
    private WishlistAdapter wishlistAdapter;
    private Button btnContinueShopping;
    private LinearLayout emptyState;
    private WishlistManager wishlistManager;
    private FirestoreRepository firestoreRepository;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_wishlist, container, false);

        initializeManagers();
        initializeViews(view);
        setupRecyclerView();
        setupListeners();
        loadWishlistFromFirebase();

        return view;
    }

    private void initializeManagers() {
        wishlistManager = WishlistManager.getInstance();
        firestoreRepository = FirestoreRepository.getInstance();
    }

    private void initializeViews(View view) {
        recyclerWishlist = view.findViewById(R.id.recycler_wishlist);
        btnContinueShopping = view.findViewById(R.id.btn_continue_shopping);
        emptyState = view.findViewById(R.id.empty_state);
    }

    private void setupRecyclerView() {
        if (recyclerWishlist == null || getContext() == null) return;
        recyclerWishlist.setLayoutManager(new LinearLayoutManager(getContext()));

        List<Product> wishlistItems = wishlistManager.getWishlistItems();
        wishlistAdapter = new WishlistAdapter(wishlistItems, getContext());
        wishlistAdapter.setOnWishlistListener(new WishlistAdapter.OnWishlistListener() {
            @Override
            public void onProductClick(Product product) {
                Intent intent = new Intent(getContext(), ProductDetailActivity.class);
                intent.putExtra("product_id", product.getId());
                startActivity(intent);
            }

            @Override
            public void onBuyClick(Product product) {
                Intent intent = new Intent(getContext(), AddToCartActivity.class);
                intent.putExtra("product_id", product.getId());
                startActivity(intent);
            }

            @Override
            public void onRemoveClick(Product product) {
                wishlistManager.removeFromWishlist(product);
                wishlistAdapter.notifyDataSetChanged();
                updateEmptyState();
                if (getContext() != null) {
                    Toast.makeText(getContext(), "Đã bỏ khỏi yêu thích", Toast.LENGTH_SHORT).show();
                }
            }
        });
        recyclerWishlist.setAdapter(wishlistAdapter);
        updateEmptyState();
    }

    private void loadWishlistFromFirebase() {
        firestoreRepository.fetchProducts(new FirestoreRepository.ProductsCallback() {
            @Override
            public void onSuccess(List<Product> products) {
                if (!isAdded()) return;
                wishlistManager.syncFromDatabase(products);
                if (wishlistAdapter != null) wishlistAdapter.notifyDataSetChanged();
                updateEmptyState();
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded()) return;
                if (getContext() != null) {
                    Toast.makeText(getContext(), "Lỗi tải sản phẩm yêu thích: " + errorMessage, Toast.LENGTH_LONG).show();
                }
                updateEmptyState();
            }
        });
    }

    private void setupListeners() {
        if (btnContinueShopping != null) {
            btnContinueShopping.setOnClickListener(v -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).navigateToHome();
                }
            });
        }
    }

    private void updateEmptyState() {
        if (wishlistManager == null) return;
        boolean isEmpty = wishlistManager.getWishlistItems().isEmpty();
        if (recyclerWishlist != null) recyclerWishlist.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        if (emptyState != null) emptyState.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (wishlistAdapter != null) {
            wishlistAdapter.notifyDataSetChanged();
        }
        updateEmptyState();
    }
}
