package com.example.appbanhang.models;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class User implements Serializable {
    private int id;
    private String email;
    private String name;
    private String avatar;
    private String role;
    private String phone;
    private boolean locked;
    private List<Address> savedAddresses = new ArrayList<>();

    public User() {}
    public User(String name, String email, String phone) { this.name = name; this.email = email; this.phone = phone; }
    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getAvatar() { return avatar; }
    public void setAvatar(String avatar) { this.avatar = avatar; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public boolean isLocked() { return locked; }
    public void setLocked(boolean locked) { this.locked = locked; }
    public List<Address> getSavedAddresses() { if(savedAddresses==null) savedAddresses=new ArrayList<>(); return savedAddresses; }
    public void setSavedAddresses(List<Address> savedAddresses) { this.savedAddresses = savedAddresses; }

    public String getFullName() { return name; }
    public void setFullName(String name) { this.name = name; }
    public String getPhoneNumber() { return phone; }
    public void setPhoneNumber(String phone) { this.phone = phone; }
    public boolean isValidId() { return id > 0; }

    public Address getDefaultAddress() {
        if (savedAddresses != null) {
            for (Address a : savedAddresses) if (a.isDefault()) return a;
            if (!savedAddresses.isEmpty()) return savedAddresses.get(0);
        }
        return null;
    }
}
