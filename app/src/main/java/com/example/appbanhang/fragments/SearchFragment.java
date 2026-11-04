package com.example.appbanhang.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.appbanhang.ProductDetailActivity;
import com.example.appbanhang.R;
import com.example.appbanhang.adapters.ProductAdapter;
import com.example.appbanhang.firebase.FirestoreRepository;
import com.example.appbanhang.managers.WishlistManager;
import com.example.appbanhang.models.Product;
import com.example.appbanhang.utils.ProductDisplayUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class SearchFragment extends Fragment {

    private static final int PRODUCTS_PER_PAGE = 8;

    private EditText etSearch;
    private TextView txtResultCount;
    private TextView txtEmpty;
    private TextView txtSearchPageInfo;
    private Spinner spPriceSort;
    private RecyclerView recyclerProducts;
    private View searchPagination;
    private LinearLayout brandFilterContainer;
    private Button btnSearchPrevPage, btnSearchNextPage;

    private ProductAdapter productAdapter;
    private final List<Product> allProducts = new ArrayList<>();
    private final List<Product> filteredProducts = new ArrayList<>();
    private final List<Product> visibleProducts = new ArrayList<>();
    private String activeFilter = "ALL";
    private String priceSortMode = "DEFAULT";
    private int currentSearchPage = 0;

    private WishlistManager wishlistManager;
    private FirestoreRepository firestoreRepository;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_search, container, false);

        initializeManagers();
        initializeViews(view);
        setupProducts();
        setupListeners();

        return view;
    }

    private void initializeManagers() {
        wishlistManager = WishlistManager.getInstance();
        firestoreRepository = FirestoreRepository.getInstance();
    }

    private void initializeViews(View view) {
        etSearch = view.findViewById(R.id.et_search);
        txtResultCount = view.findViewById(R.id.txt_result_count);
        txtEmpty = view.findViewById(R.id.txt_empty);
        txtSearchPageInfo = view.findViewById(R.id.txt_search_page_info);
        spPriceSort = view.findViewById(R.id.spinner_price_sort);
        recyclerProducts = view.findViewById(R.id.recycler_search_products);
        searchPagination = view.findViewById(R.id.search_pagination);
        brandFilterContainer = view.findViewById(R.id.brand_filter_container);
        btnSearchPrevPage = view.findViewById(R.id.btn_search_prev_page);
        btnSearchNextPage = view.findViewById(R.id.btn_search_next_page);

        if (searchPagination != null) searchPagination.setVisibility(View.GONE);
        if (txtSearchPageInfo != null) txtSearchPageInfo.setText(getString(R.string.search_page_format, 0, 0));
        setPageButtonState(btnSearchPrevPage, false);
        setPageButtonState(btnSearchNextPage, false);
    }

    private void setupProducts() {
        if (getContext() == null || recyclerProducts == null) return;
        allProducts.clear();
        productAdapter = new ProductAdapter(visibleProducts, getContext());
        productAdapter.setOnProductClickListener(new ProductAdapter.OnProductClickListener() {
            @Override
            public void onProductClick(Product product) {
                Intent intent = new Intent(getContext(), ProductDetailActivity.class);
                intent.putExtra("product_id", product.getId());
                startActivity(intent);
            }

            @Override
            public void onFavoriteClick(Product product, boolean isFavorite) {
                if (wishlistManager != null) {
                    if (isFavorite) {
                        wishlistManager.addToWishlist(product);
                    } else {
                        wishlistManager.removeFromWishlistById(product.getId());
                    }
                }
                if (getContext() != null) {
                    Toast.makeText(
                            getContext(),
                            isFavorite ? getString(R.string.wishlist_added) : getString(R.string.wishlist_removed),
                            Toast.LENGTH_SHORT
                    ).show();
                }
            }
        });

        recyclerProducts.setLayoutManager(new GridLayoutManager(getContext(), 2));
        recyclerProducts.setNestedScrollingEnabled(true);
        recyclerProducts.setHasFixedSize(false);
        recyclerProducts.setAdapter(productAdapter);
        if (txtResultCount != null) txtResultCount.setText(R.string.search_loading_products);

        firestoreRepository.fetchProducts(new FirestoreRepository.ProductsCallback() {
            @Override
            public void onSuccess(List<Product> products) {
                if (!isAdded()) return;
                allProducts.clear();
                if (products != null) {
                    allProducts.addAll(products);
                }
                if (wishlistManager != null) {
                    wishlistManager.syncFromDatabase(allProducts);
                    for (Product product : allProducts) {
                        product.setFavorite(wishlistManager.isInWishlist(product.getId()));
                    }
                }
                setupBrandFilters();
                currentSearchPage = 0;
                applyFilter();
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded()) return;
                allProducts.clear();
                filteredProducts.clear();
                setupBrandFilters();
                currentSearchPage = 0;
                applyFilter();
                if (getContext() != null) {
                    Toast.makeText(getContext(), getString(R.string.search_load_error, errorMessage), Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void setupListeners() {
        if (etSearch != null) {
            etSearch.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    currentSearchPage = 0;
                    applyFilter();
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });
        }

        setupBrandFilters();
        setupPriceSort();
        setupPaginationButtons();
    }

    private void setupBrandFilters() {
        if (brandFilterContainer == null) return;

        Set<String> brands = new LinkedHashSet<>();
        for (Product product : allProducts) {
            String brand = normalizeBrand(product.getBrand());
            if (!brand.isEmpty()) {
                brands.add(brand);
            }
        }
        if (!"ALL".equals(activeFilter) && !containsBrand(brands, activeFilter)) {
            activeFilter = "ALL";
        }

        brandFilterContainer.removeAllViews();
        addBrandFilterButton(getString(R.string.search_filter_all), "ALL");
        for (String brand : brands) {
            addBrandFilterButton(brand, brand);
        }
        updateBrandFilterButtons();
    }

    private void addBrandFilterButton(String label, String filter) {
        if (getContext() == null || brandFilterContainer == null) return;
        Button button = new Button(getContext());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dpToPx(40)
        );
        params.setMargins(0, 0, dpToPx(8), 0);
        button.setLayoutParams(params);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setPadding(dpToPx(14), 0, dpToPx(14), 0);
        button.setText(label);
        button.setTag(filter);
        button.setAllCaps(false);
        button.setTextSize(13);
        button.setOnClickListener(v -> {
            activeFilter = filter;
            currentSearchPage = 0;
            updateBrandFilterButtons();
            applyFilter();
        });
        brandFilterContainer.addView(button);
    }

    private void updateBrandFilterButtons() {
        if (brandFilterContainer == null || getContext() == null) return;

        for (int i = 0; i < brandFilterContainer.getChildCount(); i++) {
            View child = brandFilterContainer.getChildAt(i);
            if (!(child instanceof Button)) continue;

            Button button = (Button) child;
            Object filter = button.getTag();
            boolean selected = filter instanceof String && isSameFilter(activeFilter, (String) filter);

            button.setBackgroundResource(selected ? R.drawable.button_brand_style : R.drawable.bg_chip);
            button.setTextColor(ContextCompat.getColor(
                    getContext(),
                    selected ? android.R.color.white : R.color.text_primary
            ));
        }
    }

    private void applyFilter() {
        if (etSearch == null) return;
        String query = etSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        filteredProducts.clear();

        for (Product product : allProducts) {
            if (matchesSearch(product, query) && matchesFilter(product)) {
                filteredProducts.add(product);
            }
        }

        sortFilteredProducts();
        updateSearchPage();

        boolean empty = filteredProducts.isEmpty();
        if (txtResultCount != null) txtResultCount.setText(getString(R.string.search_matching_products, filteredProducts.size()));
        if (txtEmpty != null) txtEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (recyclerProducts != null) recyclerProducts.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (searchPagination != null) searchPagination.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void setupPaginationButtons() {
        if (btnSearchPrevPage != null) {
            btnSearchPrevPage.setOnClickListener(v -> {
                if (currentSearchPage > 0) {
                    currentSearchPage--;
                    updateSearchPage();
                    if (recyclerProducts != null) recyclerProducts.scrollToPosition(0);
                }
            });
        }
        if (btnSearchNextPage != null) {
            btnSearchNextPage.setOnClickListener(v -> {
                int totalPages = getPageCount(filteredProducts.size());
                if (currentSearchPage < totalPages - 1) {
                    currentSearchPage++;
                    updateSearchPage();
                    if (recyclerProducts != null) recyclerProducts.scrollToPosition(0);
                }
            });
        }
    }

    private void updateSearchPage() {
        int totalProducts = filteredProducts.size();
        int totalPages = getPageCount(totalProducts);

        if (totalPages == 0) {
            currentSearchPage = 0;
        } else if (currentSearchPage >= totalPages) {
            currentSearchPage = totalPages - 1;
        }

        int start = currentSearchPage * PRODUCTS_PER_PAGE;
        int end = Math.min(start + PRODUCTS_PER_PAGE, totalProducts);

        visibleProducts.clear();
        if (start < end) {
            visibleProducts.addAll(filteredProducts.subList(start, end));
        }

        if (productAdapter != null) productAdapter.notifyDataSetChanged();
        updateSearchPaginationState(totalProducts, totalPages);
    }

    private int getPageCount(int totalProducts) {
        if (totalProducts <= 0) return 0;
        return (totalProducts + PRODUCTS_PER_PAGE - 1) / PRODUCTS_PER_PAGE;
    }

    private void updateSearchPaginationState(int totalProducts, int totalPages) {
        if (txtSearchPageInfo == null) return;
        int displayPage = totalProducts == 0 ? 0 : currentSearchPage + 1;
        txtSearchPageInfo.setText(getString(R.string.search_page_format, displayPage, totalPages));
        setPageButtonState(btnSearchPrevPage, currentSearchPage > 0);
        setPageButtonState(btnSearchNextPage, totalProducts > 0 && currentSearchPage < totalPages - 1);
    }

    private void setPageButtonState(Button button, boolean enabled) {
        if (button != null) {
            button.setEnabled(enabled);
            button.setAlpha(enabled ? 1f : 0.45f);
        }
    }

    private void setupPriceSort() {
        if (getContext() == null || spPriceSort == null) return;
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                getContext(),
                android.R.layout.simple_spinner_item,
                new String[]{
                        getString(R.string.sort_default),
                        getString(R.string.sort_low_high),
                        getString(R.string.sort_high_low)
                }
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spPriceSort.setAdapter(adapter);
        spPriceSort.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String nextSortMode;
                if (position == 1) {
                    nextSortMode = "LOW_HIGH";
                } else if (position == 2) {
                    nextSortMode = "HIGH_LOW";
                } else {
                    nextSortMode = "DEFAULT";
                }

                if (!nextSortMode.equals(priceSortMode)) {
                    priceSortMode = nextSortMode;
                    currentSearchPage = 0;
                    applyFilter();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void sortFilteredProducts() {
        if ("LOW_HIGH".equals(priceSortMode)) {
            filteredProducts.sort((first, second) -> Double.compare(first.getPrice(), second.getPrice()));
        } else if ("HIGH_LOW".equals(priceSortMode)) {
            filteredProducts.sort((first, second) -> Double.compare(second.getPrice(), first.getPrice()));
        }
    }

    private boolean matchesSearch(Product product, String query) {
        if (query.isEmpty()) return true;
        return contains(product.getName(), query)
                || contains(product.getBrand(), query)
                || contains(product.getCategory(), query)
                || contains(ProductDisplayUtils.category(product.getCategory()), query)
                || contains(product.getPromotion(), query)
                || contains(ProductDisplayUtils.promotion(product.getPromotion()), query);
    }

    private boolean matchesFilter(Product product) {
        return "ALL".equals(activeFilter) || isSameFilter(activeFilter, product.getBrand());
    }

    private boolean contains(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }

    private String normalizeBrand(String brand) {
        return brand == null ? "" : brand.trim();
    }

    private boolean isSameFilter(String first, String second) {
        return normalizeBrand(first).equalsIgnoreCase(normalizeBrand(second));
    }

    private boolean containsBrand(Set<String> brands, String brand) {
        for (String item : brands) {
            if (isSameFilter(item, brand)) return true;
        }
        return false;
    }

    private int dpToPx(int dp) {
        if (getContext() == null) return dp * 2;
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (wishlistManager != null && allProducts != null) {
            for (Product product : allProducts) {
                product.setFavorite(wishlistManager.isInWishlist(product.getId()));
            }
            if (productAdapter != null) productAdapter.notifyDataSetChanged();
        }
    }
}
