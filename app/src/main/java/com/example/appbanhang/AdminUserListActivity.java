package com.example.appbanhang;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.models.User;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.functions.FirebaseFunctions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AdminUserListActivity extends BaseActivity {
    private RecyclerView recyclerUsers;
    private View progressUsers;
    private UserAdapter adapter;
    private List<DocumentSnapshot> userDocs = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_user_list);

        findViewById(R.id.btn_admin_user_back).setOnClickListener(v -> finish());
        recyclerUsers = findViewById(R.id.recycler_users);
        progressUsers = findViewById(R.id.progress_users);

        adapter = new UserAdapter();
        recyclerUsers.setLayoutManager(new LinearLayoutManager(this));
        recyclerUsers.setAdapter(adapter);

        loadUsers();
    }

    private void loadUsers() {
        progressUsers.setVisibility(View.VISIBLE);
        FirebaseHelper.getFirestore().collection("users").get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    progressUsers.setVisibility(View.GONE);
                    userDocs.clear();
                    userDocs.addAll(queryDocumentSnapshots.getDocuments());
                    adapter.notifyDataSetChanged();
                })
                .addOnFailureListener(e -> {
                    progressUsers.setVisibility(View.GONE);
                    Toast.makeText(this, "Error loading users", Toast.LENGTH_SHORT).show();
                });
    }

    private class UserAdapter extends RecyclerView.Adapter<UserAdapter.ViewHolder> {
        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_admin_user, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            DocumentSnapshot doc = userDocs.get(position);
            User user = doc.toObject(User.class);
            if (user == null) return;

            String uid = doc.getId();
            holder.tvName.setText(user.getFullName() != null && !user.getFullName().isEmpty() ? user.getFullName() : getString(R.string.admin_user_unnamed));
            holder.tvEmail.setText(user.getEmail());

            if (user.isLocked()) {
                holder.tvStatus.setText(getString(R.string.admin_user_locked_status));
                holder.tvStatus.setVisibility(View.VISIBLE);
                holder.btnLock.setText(getString(R.string.admin_btn_unlock));
                holder.btnLock.setBackgroundColor(getResources().getColor(android.R.color.holo_green_dark));
            } else {
                holder.tvStatus.setVisibility(View.GONE);
                holder.btnLock.setText(getString(R.string.admin_btn_lock));
                holder.btnLock.setBackgroundColor(getResources().getColor(R.color.error));
            }

            // Lock / Unlock user
            holder.btnLock.setOnClickListener(v -> {
                boolean newLockedStatus = !user.isLocked();
                FirebaseHelper.getFirestore().collection("users").document(uid)
                        .update("isLocked", newLockedStatus)
                        .addOnSuccessListener(aVoid -> {
                            Toast.makeText(AdminUserListActivity.this, newLockedStatus ? getString(R.string.admin_user_lock_success) : getString(R.string.admin_user_unlock_success), Toast.LENGTH_SHORT).show();
                            loadUsers();
                        });
            });

            // Delete user
            holder.btnDelete.setOnClickListener(v -> {
                new AlertDialog.Builder(AdminUserListActivity.this)
                        .setTitle(getString(R.string.admin_user_delete_title))
                        .setMessage(getString(R.string.admin_user_delete_msg))
                        .setPositiveButton(getString(R.string.admin_btn_delete), (dialog, which) -> {
                            FirebaseHelper.getFirestore().collection("users").document(uid)
                                    .delete()
                                    .addOnSuccessListener(aVoid -> {
                                        Toast.makeText(AdminUserListActivity.this, getString(R.string.admin_user_delete_success), Toast.LENGTH_SHORT).show();
                                        loadUsers();
                                    });
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            });

            // Make Admin
            holder.btnMakeAdmin.setOnClickListener(v -> {
                new AlertDialog.Builder(AdminUserListActivity.this)
                        .setTitle(getString(R.string.admin_user_grant_title))
                        .setMessage(getString(R.string.admin_user_grant_msg))
                        .setPositiveButton(getString(R.string.admin_btn_grant_admin), (dialog, which) -> {
                            Map<String, Object> data = new HashMap<>();
                            data.put("uid", uid);
                            data.put("role", "admin");
                            
                            Toast.makeText(AdminUserListActivity.this, "Processing...", Toast.LENGTH_SHORT).show();
                            FirebaseFunctions.getInstance().getHttpsCallable("setStaffRole")
                                    .call(data)
                                    .addOnSuccessListener(result -> {
                                        Toast.makeText(AdminUserListActivity.this, getString(R.string.admin_user_grant_success), Toast.LENGTH_SHORT).show();
                                    })
                                    .addOnFailureListener(e -> {
                                        Toast.makeText(AdminUserListActivity.this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                                    });
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            });
        }

        @Override
        public int getItemCount() { return userDocs.size(); }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvName, tvEmail, tvStatus;
            Button btnLock, btnDelete, btnMakeAdmin;

            ViewHolder(View itemView) {
                super(itemView);
                tvName = itemView.findViewById(R.id.tv_user_name);
                tvEmail = itemView.findViewById(R.id.tv_user_email);
                tvStatus = itemView.findViewById(R.id.tv_user_status);
                btnLock = itemView.findViewById(R.id.btn_lock_user);
                btnDelete = itemView.findViewById(R.id.btn_delete_user);
                btnMakeAdmin = itemView.findViewById(R.id.btn_make_admin);
            }
        }
    }
}

