package com.example.appbanhang;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.appbanhang.adapters.AddressAdapter;
import com.example.appbanhang.firebase.FirestoreRepository;
import com.example.appbanhang.managers.AuthManager;
import com.example.appbanhang.models.Address;
import com.example.appbanhang.models.User;

import java.util.ArrayList;
import java.util.List;

public class AddressListActivity extends BaseActivity {
    private RecyclerView recyclerAddresses;
    private Button btnAddNewAddress;
    private ImageView btnBack;
    
    private AddressAdapter adapter;
    private List<Address> addressList = new ArrayList<>();
    
    private boolean isSelectionMode = false;
    private User currentUser;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_address_list);

        isSelectionMode = getIntent().getBooleanExtra("is_selection_mode", false);
        
        recyclerAddresses = findViewById(R.id.recycler_addresses);
        btnAddNewAddress = findViewById(R.id.btn_add_new_address);
        btnBack = findViewById(R.id.btn_back);
        
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }
        
        recyclerAddresses.setLayoutManager(new LinearLayoutManager(this));
        adapter = new AddressAdapter(this, addressList, new AddressAdapter.OnAddressClickListener() {
            public void onAddressSelected(Address address) {
                if (isSelectionMode) {
                    Intent resultIntent = new Intent();
                    resultIntent.putExtra("selected_address", address);
                    setResult(RESULT_OK, resultIntent);
                    finish();
                }
            }

            public void onEditClick(Address address) {
                Intent intent = new Intent(AddressListActivity.this, EditAddressActivity.class);
                intent.putExtra("address_to_edit", address);
                startActivity(intent);
            }

            public void onItemClick(Address address) {}

                    public void onDeleteClick(Address address) {
                new AlertDialog.Builder(AddressListActivity.this)
                        .setTitle(R.string.screen_info)
                        .setMessage("BĂ„â€Ă‚Â¡Ä‚â€Ă‚ÂºÄ‚â€Ă‚Â¡n cÄ‚â€Ă¢â‚¬ÂÄ‚â€Ă‚Â³ chĂ„â€Ă‚Â¡Ä‚â€Ă‚ÂºÄ‚â€Ă‚Â¯c chĂ„â€Ă‚Â¡Ä‚â€Ă‚ÂºÄ‚â€Ă‚Â¯n muĂ„â€Ă‚Â¡Ä‚â€Ă‚Â»Ä‚Â¢Ă¢â€Â¬Ă‹Å“n xoÄ‚â€Ă¢â‚¬ÂÄ‚â€Ă‚Â¡ Ă„â€Ă¢â‚¬ÂÄ‚Â¢Ă¢â€Â¬Ă‹Å“Ă„â€Ă‚Â¡Ä‚â€Ă‚Â»Ä‚Â¢Ă¢â€Â¬Ă‚Â¹a chĂ„â€Ă‚Â¡Ä‚â€Ă‚Â»Ä‚Â¢Ă¢â€Â¬Ă‚Â° nÄ‚â€Ă¢â‚¬ÂÄ‚â€Ă‚Â y?")
                        .setPositiveButton("XoÄ‚â€Ă¢â‚¬ÂÄ‚â€Ă‚Â¡", (dialog, which) -> deleteAddress(address))
                        .setNegativeButton("HuĂ„â€Ă‚Â¡Ä‚â€Ă‚Â»Ä‚â€Ă‚Â·", null)
                        .show();
            }
        });
        recyclerAddresses.setAdapter(adapter);
        
        btnAddNewAddress.setOnClickListener(v -> {
            Intent intent = new Intent(AddressListActivity.this, EditAddressActivity.class);
            startActivity(intent);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadAddresses();
    }

    private void loadAddresses() {
        currentUser = AuthManager.getInstance().getCurrentUser();
        if (currentUser != null) {
            addressList.clear();
            if (currentUser.getSavedAddresses() != null) {
                addressList.addAll(currentUser.getSavedAddresses());
            } else if (currentUser.getDefaultAddress() != null) {
                // Migrate legacy address
                Address legacy = currentUser.getDefaultAddress();
                addressList.add(legacy);
                currentUser.setSavedAddresses(new ArrayList<>());
                currentUser.getSavedAddresses().add(legacy);
                AuthManager.getInstance().updateCurrentUser(new AuthManager.AuthCallback() {
                    @Override
                    public void onSuccess(User result) {}
                    @Override
                    public void onError(String message) {}
                });
            }
            adapter.notifyDataSetChanged();
        }
    }

    private void deleteAddress(Address address) {
        if (currentUser != null && currentUser.getSavedAddresses() != null) {
            // Can't remove directly by reference easily since fields might differ slightly on serialization,
            // but since Address has ID, we can remove by ID
            for (int i = 0; i < currentUser.getSavedAddresses().size(); i++) {
                if (currentUser.getSavedAddresses().get(i).getId().equals(address.getId())) {
                    currentUser.getSavedAddresses().remove(i);
                    break;
                }
            }
            
            AuthManager.getInstance().updateCurrentUser(new AuthManager.AuthCallback() {
                @Override
                public void onSuccess(User result) {
                    Toast.makeText(AddressListActivity.this, "Ă„â€Ă¢â‚¬ÂÄ‚â€Ă‚ÂÄ‚â€Ă¢â‚¬ÂÄ‚â€Ă‚Â£ xoÄ‚â€Ă¢â‚¬ÂÄ‚â€Ă‚Â¡ Ă„â€Ă¢â‚¬ÂÄ‚Â¢Ă¢â€Â¬Ă‹Å“Ă„â€Ă‚Â¡Ä‚â€Ă‚Â»Ä‚Â¢Ă¢â€Â¬Ă‚Â¹a chĂ„â€Ă‚Â¡Ä‚â€Ă‚Â»Ä‚Â¢Ă¢â€Â¬Ă‚Â°", Toast.LENGTH_SHORT).show();
                    loadAddresses();
                }

                @Override
                public void onError(String message) {
                    Toast.makeText(AddressListActivity.this, "LĂ„â€Ă‚Â¡Ä‚â€Ă‚Â»Ä‚Â¢Ă¢â€Â¬Ă¢â‚¬Âi khi xoÄ‚â€Ă¢â‚¬ÂÄ‚â€Ă‚Â¡ Ă„â€Ă¢â‚¬ÂÄ‚Â¢Ă¢â€Â¬Ă‹Å“Ă„â€Ă‚Â¡Ä‚â€Ă‚Â»Ä‚Â¢Ă¢â€Â¬Ă‚Â¹a chĂ„â€Ă‚Â¡Ä‚â€Ă‚Â»Ä‚Â¢Ă¢â€Â¬Ă‚Â°", Toast.LENGTH_SHORT).show();
                }
            });
        }
    }
}

