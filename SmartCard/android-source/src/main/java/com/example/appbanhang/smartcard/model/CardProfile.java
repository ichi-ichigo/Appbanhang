package com.example.appbanhang.smartcard.model;

import org.json.JSONObject;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Base64;

/** Personal information is serialized only inside the AES-GCM encrypted profile. */
public final class CardProfile {
    public static final String PUBLIC_LABEL = "Thành viên";
    public static final int MAX_PHOTO_BYTES = 8192;
    public String fullName = "";
    public String dateOfBirth = "";
    public String homeTown = "";
    public String phone = "";
    public String email = "";
    public String address = "";
    public String photoBase64 = "";

    public void validate() {
        fullName = clean(fullName, 120, "Họ tên");
        if (fullName.isEmpty()) throw new IllegalArgumentException("Vui lòng nhập họ tên.");
        dateOfBirth = clean(dateOfBirth, 10, "Ngày sinh");
        if (!dateOfBirth.isEmpty()) {
            try {
                LocalDate date = LocalDate.parse(dateOfBirth);
                if (date.isAfter(LocalDate.now()) || date.isBefore(LocalDate.of(1900, 1, 1))) {
                    throw new IllegalArgumentException("Ngày sinh phải từ năm 1900 đến hôm nay.");
                }
            } catch (DateTimeParseException error) {
                throw new IllegalArgumentException("Ngày sinh phải đúng định dạng yyyy-MM-dd.");
            }
        }
        homeTown = clean(homeTown, 120, "Quê quán");
        phone = clean(phone, 20, "Điện thoại");
        if (!phone.isEmpty() && !phone.matches("[+0-9 ()-]{6,20}")) {
            throw new IllegalArgumentException("Số điện thoại không hợp lệ.");
        }
        email = clean(email, 160, "Email");
        if (!email.isEmpty() && !email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw new IllegalArgumentException("Email không hợp lệ.");
        }
        address = clean(address, 500, "Địa chỉ");
        photoBase64 = clean(photoBase64, 11000, "Ảnh");
        if (!photoBase64.isEmpty()) {
            try {
                if (Base64.getDecoder().decode(photoBase64).length > MAX_PHOTO_BYTES) {
                    throw new IllegalArgumentException("Ảnh hồ sơ quá lớn.");
                }
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("Ảnh hồ sơ không hợp lệ hoặc quá lớn.");
            }
        }
    }

    public String toJson() throws Exception {
        validate();
        JSONObject json = new JSONObject();
        json.put("version", 2);
        json.put("fullName", fullName);
        json.put("dateOfBirth", dateOfBirth);
        json.put("homeTown", homeTown);
        json.put("phone", phone);
        json.put("email", email);
        json.put("address", address);
        json.put("photoBase64", photoBase64);
        return json.toString();
    }

    public static CardProfile fromJson(String plaintext) throws Exception {
        JSONObject json = new JSONObject(plaintext);
        CardProfile result = new CardProfile();
        result.fullName = json.optString("fullName", json.optString("holder", ""));
        result.dateOfBirth = json.optString("dateOfBirth", "");
        result.homeTown = json.optString("homeTown", "");
        result.phone = json.optString("phone", "");
        result.email = json.optString("email", "");
        result.address = json.optString("address", "");
        result.photoBase64 = json.optString("photoBase64", "");
        result.validate();
        return result;
    }

    private static String clean(String value, int maxLength, String label) {
        String result = value == null ? "" : value.trim();
        if (result.length() > maxLength) throw new IllegalArgumentException(label + " quá dài.");
        return result;
    }
}
