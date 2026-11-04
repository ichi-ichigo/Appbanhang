package com.example.appbanhang.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.example.appbanhang.ProductDetailActivity;
import com.example.appbanhang.R;
import com.example.appbanhang.adapters.BannerAdapter;
import com.example.appbanhang.adapters.ProductAdapter;
import com.example.appbanhang.firebase.FirestoreRepository;
import com.example.appbanhang.managers.WishlistManager;
import com.example.appbanhang.models.Banner;
import com.example.appbanhang.models.Product;
import com.example.appbanhang.utils.DataProvider;

import java.util.ArrayList;
import java.util.List;

public class HomeFragment extends Fragment {

    private static final int PRODUCTS_PER_PAGE = 8;

    private ViewPager2 bannerViewPager;
    private View bannerContainer;
    private LinearLayout dotsIndicator;
    private RecyclerView recyclerProducts;
    private Button btnHomePrevPage, btnHomeNextPage;
    private TextView txtHomePageInfo;
    private ProgressBar progressBar;

    private WishlistManager wishlistManager;
    private FirestoreRepository firestoreRepository;
    private List<Product> productList = new ArrayList<>();
    private final List<Product> pagedProductList = new ArrayList<>();
    private ProductAdapter productAdapter;
    private int currentHomePage = 0;
    private List<Banner> bannerList;
    private Handler bannerHandler;
    private Runnable bannerRunnable;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_home, container, false);

        initializeViews(view);
        initializeManagers();
        setupRecyclerView();
        fetchData();

        return view;
    }

    private void initializeViews(View view) {
        bannerViewPager = view.findViewById(R.id.banner_view_pager);
        bannerContainer = view.findViewById(R.id.banner_container);
        dotsIndicator = view.findViewById(R.id.dots_indicator);
        recyclerProducts = view.findViewById(R.id.recycler_products);
        progressBar = view.findViewById(R.id.progress_bar);
        btnHomePrevPage = view.findViewById(R.id.btn_home_prev_page);
        btnHomeNextPage = view.findViewById(R.id.btn_home_next_page);
        txtHomePageInfo = view.findViewById(R.id.txt_home_page_info);

        txtHomePageInfo.setText("Trang 0/0");
        setPageButtonState(btnHomePrevPage, false);
        setPageButtonState(btnHomeNextPage, false);

        btnHomePrevPage.setOnClickListener(v -> {
            if (currentHomePage > 0) {
                currentHomePage--;
                updateHomePage();
                recyclerProducts.post(() -> recyclerProducts.scrollToPosition(0));
            }
        });

        btnHomeNextPage.setOnClickListener(v -> {
            int totalPages = getPageCount(productList == null ? 0 : productList.size());
            if (currentHomePage < totalPages - 1) {
                currentHomePage++;
                updateHomePage();
                recyclerProducts.post(() -> recyclerProducts.scrollToPosition(0));
            }
        });
    }

    private void initializeManagers() {
        wishlistManager = WishlistManager.getInstance();
        firestoreRepository = FirestoreRepository.getInstance();
        bannerHandler = new Handler(Looper.getMainLooper());
    }

    private void fetchData() {
        if (progressBar != null) {
            progressBar.setVisibility(View.VISIBLE);
        }

        firestoreRepository.fetchBanners(new FirestoreRepository.BannersCallback() {
            @Override
            public void onSuccess(List<Banner> banners) {
                if (!isAdded()) return;
                bannerList = banners.isEmpty() ? DataProvider.getBanners() : banners;
                setupBannerCarousel();
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded()) return;
                bannerList = DataProvider.getBanners();
                setupBannerCarousel();
            }
        });

        firestoreRepository.fetchProducts(new FirestoreRepository.ProductsCallback() {
            @Override
            public void onSuccess(List<Product> products) {
                if (!isAdded()) return;
                if (progressBar != null) progressBar.setVisibility(View.GONE);
                productList = products == null ? java.util.Collections.emptyList() : products;
                currentHomePage = 0;
                setupRecyclerView();
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded()) return;
                if (progressBar != null) progressBar.setVisibility(View.GONE);
                productList = java.util.Collections.emptyList();
                currentHomePage = 0;
                if (getContext() != null) {
                    Toast.makeText(getContext(), "Lỗi tải sản phẩm: " + errorMessage, Toast.LENGTH_LONG).show();
                }
                setupRecyclerView();
            }
        });
    }

    private void setupBannerCarousel() {
        if (bannerList == null || bannerList.isEmpty() || bannerContainer == null || getContext() == null) {
            if (bannerContainer != null) bannerContainer.setVisibility(View.GONE);
            return;
        }
        bannerContainer.setVisibility(View.VISIBLE);
        bannerViewPager.setAdapter(new BannerAdapter(bannerList, getContext()));
        setupDotsIndicator();
        startBannerAutoScroll();
    }

    private void setupDotsIndicator() {
        if (dotsIndicator == null || getContext() == null) return;
        dotsIndicator.removeAllViews();
        for (int i = 0; i < bannerList.size(); i++) {
            android.widget.ImageView dot = new android.widget.ImageView(getContext());
            dot.setImageResource(i == 0 ? android.R.drawable.presence_online : android.R.drawable.presence_offline);
            dot.setScaleX(0.6f);
            dot.setScaleY(0.6f);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(5, 0, 5, 0);
            dotsIndicator.addView(dot, params);
        }
        bannerViewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                updateDotsIndicator(position);
            }
        });
    }

    private void updateDotsIndicator(int position) {
        if (dotsIndicator == null) return;
        for (int i = 0; i < dotsIndicator.getChildCount(); i++) {
            android.widget.ImageView dot = (android.widget.ImageView) dotsIndicator.getChildAt(i);
            if (dot != null) {
                dot.setImageResource(i == position ? android.R.drawable.presence_online : android.R.drawable.presence_offline);
            }
        }
    }

    private void startBannerAutoScroll() {
        if (bannerList == null || bannerList.isEmpty()) return;
        stopBannerAutoScroll();
        bannerRunnable = new Runnable() {
            @Override
            public void run() {
                if (bannerViewPager != null && bannerList != null && !bannerList.isEmpty()) {
                    int nextItem = (bannerViewPager.getCurrentItem() + 1) % bannerList.size();
                    bannerViewPager.setCurrentItem(nextItem, true);
                    bannerHandler.postDelayed(this, 5000);
                }
            }
        };
        bannerHandler.postDelayed(bannerRunnable, 5000);
    }

    private void stopBannerAutoScroll() {
        if (bannerHandler != null && bannerRunnable != null) {
            bannerHandler.removeCallbacks(bannerRunnable);
        }
    }

    private void setupRecyclerView() {
        if (recyclerProducts == null || getContext() == null) return;
        recyclerProducts.setLayoutManager(new GridLayoutManager(getContext(), 2));
        recyclerProducts.setNestedScrollingEnabled(false);
        recyclerProducts.setHasFixedSize(false);

        if (wishlistManager != null) {
            wishlistManager.syncFromDatabase(productList);
            for (Product product : productList) {
                product.setFavorite(wishlistManager.isInWishlist(product.getId()));
            }
        }

        if (productAdapter == null) {
            productAdapter = new ProductAdapter(pagedProductList, getContext());
            productAdapter.setOnProductClickListener(new ProductAdapter.OnProductClickListener() {
                @Override
                public void onProductClick(Product product) {
                    Intent intent = new Intent(getContext(), ProductDetailActivity.class);
                    putProductExtras(intent, product);
                    startActivity(intent);
                }

                @Override
                public void onFavoriteClick(Product product, boolean isFavorite) {
                    if (wishlistManager != null) {
                        if (isFavorite) wishlistManager.addToWishlist(product);
                        else wishlistManager.removeFromWishlistById(product.getId());
                    }
                    if (getContext() != null) {
                        Toast.makeText(getContext(),
                                isFavorite ? "Đã thêm vào yêu thích" : "Đã bỏ khỏi yêu thích",
                                Toast.LENGTH_SHORT).show();
                    }
                }
            });
            recyclerProducts.setAdapter(productAdapter);
        }

        updateHomePage();
    }

    private void updateHomePage() {
        int totalProducts = productList == null ? 0 : productList.size();
        int totalPages = getPageCount(totalProducts);

        if (totalPages == 0) {
            currentHomePage = 0;
        } else if (currentHomePage >= totalPages) {
            currentHomePage = totalPages - 1;
        }

        int start = currentHomePage * PRODUCTS_PER_PAGE;
        int end = Math.min(start + PRODUCTS_PER_PAGE, totalProducts);

        pagedProductList.clear();
        if (start < end) {
            pagedProductList.addAll(productList.subList(start, end));
        }

        if (productAdapter != null) {
            productAdapter.notifyDataSetChanged();
        }

        updateHomePaginationState(totalProducts, totalPages);
    }

    private int getPageCount(int totalProducts) {
        if (totalProducts <= 0) {
            return 0;
        }
        return (totalProducts + PRODUCTS_PER_PAGE - 1) / PRODUCTS_PER_PAGE;
    }

    private void updateHomePaginationState(int totalProducts, int totalPages) {
        if (txtHomePageInfo == null) return;
        int displayPage = totalProducts == 0 ? 0 : currentHomePage + 1;
        txtHomePageInfo.setText("Trang " + displayPage + "/" + totalPages);
        setPageButtonState(btnHomePrevPage, currentHomePage > 0);
        setPageButtonState(btnHomeNextPage, totalProducts > 0 && currentHomePage < totalPages - 1);
    }

    private void setPageButtonState(Button button, boolean enabled) {
        if (button != null) {
            button.setEnabled(enabled);
            button.setAlpha(enabled ? 1f : 0.45f);
        }
    }

    private void putProductExtras(Intent intent, Product product) {
        intent.putExtra("product_id", product.getId());
        intent.putExtra("productId", product.getId());
        intent.putExtra("productName", product.getName());
        intent.putExtra("productCategory", product.getCategory());
        intent.putExtra("productPrice", product.getPrice());
        intent.putExtra("productImage", product.getImageUrl());
        intent.putExtra("productDescription", product.getDescription());
        intent.putExtra("productRating", product.getRating());
        intent.putExtra("productBrand", product.getBrand());
    }

    @Override
    public void onPause() {
        super.onPause();
        stopBannerAutoScroll();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (bannerViewPager != null && bannerList != null && !bannerList.isEmpty()) {
            startBannerAutoScroll();
        }
        if (wishlistManager != null && productList != null) {
            for (Product product : productList) {
                product.setFavorite(wishlistManager.isInWishlist(product.getId()));
            }
            if (productAdapter != null) {
                productAdapter.notifyDataSetChanged();
            }
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        stopBannerAutoScroll();
    }
}
