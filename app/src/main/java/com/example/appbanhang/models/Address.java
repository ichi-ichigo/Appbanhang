package com.example.appbanhang.models;

import java.io.Serializable;

public class Address implements Serializable {
    private String id;
    private String userId;
    private String receiverName;
    private String phone;
    private String street;
    private String ward;
    private String district;
    private String city;
    private boolean isDefault;
    private double latitude;
    private double longitude;

    public Address() { }
    
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getReceiverName() { return receiverName; }
    public void setReceiverName(String receiverName) { this.receiverName = receiverName; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getStreet() { return street; }
    public void setStreet(String street) { this.street = street; }
    public String getWard() { return ward; }
    public void setWard(String ward) { this.ward = ward; }
    public String getDistrict() { return district; }
    public void setDistrict(String district) { this.district = district; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public boolean isDefault() { return isDefault; }
    public void setDefault(boolean isDefault) { this.isDefault = isDefault; }
    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }
    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }
    
    public String getFullAddress() { return street + ", " + ward + ", " + district + ", " + city; }
    public String getFullName() { return getReceiverName(); }
    public void setFullName(String name) { setReceiverName(name); }
    public String getPhoneNumber() { return getPhone(); }
    public void setPhoneNumber(String phone) { setPhone(phone); }
    public String getProvince() { return getCity(); }
    public void setProvince(String prov) { setCity(prov); }
    public String getPostalCode() { return ""; }
    public void setPostalCode(String p) {}
    public String getCountry() { return "VN"; }
    public void setCountry(String c) {}
}
