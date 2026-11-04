package com.example.appbanhang.managers;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

public class AdminAccessManager {
    public static final String ROLE_SUPER_ADMIN = "super_admin";
    public static final String ROLE_ADMIN = "admin";
    
    private static AdminAccessManager instance;
    
    public static AdminAccessManager getInstance() {
        if (instance == null) {
            instance = new AdminAccessManager();
        }
        return instance;
    }
    
    public interface AdminCheckCallback {
        void onResult(boolean isAdmin);
    }

    public interface RoleCallback {
        void onSuccess(String role);
        void onError(String error);
    }

    public static void checkAdminAccess(AdminCheckCallback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        
        if (user == null) {
            if (callback != null) callback.onResult(false);
            return;
        }
        
        if (user.getEmail() != null && user.getEmail().equals("admin@gmail.com")) {
            if (callback != null) callback.onResult(true);
            return;
        }

        FirebaseFirestore.getInstance().collection("users").document(user.getUid()).get()
            .addOnSuccessListener(doc -> {
                String role = doc.getString("roleSnapshot");
                if (role == null) role = doc.getString("role");
                boolean isAdmin = "admin".equals(role) || "super_admin".equals(role);
                if (callback != null) callback.onResult(isAdmin);
            })
            .addOnFailureListener(e -> {
                if (callback != null) callback.onResult(false);
            });
    }

    public void resolveCurrentRole(boolean forceRefresh, RoleCallback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        
        if (user == null) {
            if (callback != null) callback.onError("Not logged in");
            return;
        }

        if (user.getEmail() != null && user.getEmail().equals("admin@gmail.com")) {
            if (callback != null) callback.onSuccess("super_admin");
            return;
        }

        FirebaseFirestore.getInstance().collection("users").document(user.getUid()).get()
            .addOnSuccessListener(doc -> {
                String role = doc.getString("roleSnapshot");
                if (role == null) role = doc.getString("role");
                if ("admin".equals(role) || "super_admin".equals(role)) {
                    if (callback != null) callback.onSuccess(role);
                } else {
                    if (callback != null) callback.onError("Not an admin");
                }
            })
            .addOnFailureListener(e -> {
                if (callback != null) callback.onError(e.getMessage());
            });
    }
    
    public boolean canManageOrders(String role) { return "admin".equals(role) || "staff".equals(role) || ROLE_SUPER_ADMIN.equals(role); }
    public boolean canManageInventory(String role) { return "admin".equals(role) || "staff".equals(role) || ROLE_SUPER_ADMIN.equals(role); }
    public boolean isAdminRole(String role) { return "admin".equals(role) || ROLE_SUPER_ADMIN.equals(role); }
    public String getRoleLabel(String role) { return role; }
}
