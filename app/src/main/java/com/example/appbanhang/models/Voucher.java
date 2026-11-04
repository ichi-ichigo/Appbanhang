package com.example.appbanhang.models;

import com.google.firebase.firestore.PropertyName;
import java.util.Date;

public class Voucher {
    private String docId;
    
    @PropertyName("code")
    private String code;
    
    @PropertyName("title")
    private String title;
    
    @PropertyName("discountType")
    private String type;
    
    @PropertyName("discountValue")
    private double value;
    
    @PropertyName("minOrderAmount")
    private double minOrder;
    
    @PropertyName("maxDiscount")
    private double maxDiscount;
    
    @PropertyName("validFrom")
    private Date startDate;
    
    @PropertyName("validUntil")
    private Date endDate;
    
    @PropertyName("maxUsage")
    private long usageLimit;
    
    @PropertyName("usageCount")
    private long usedCount;
    
    @PropertyName("status")
    private String status;
    
    @PropertyName("description")
    private String description;

    public Voucher() {
    }

    @com.google.firebase.firestore.Exclude
    public String getDocId() { return docId; }
    @com.google.firebase.firestore.Exclude
    public void setDocId(String docId) { this.docId = docId; }

    @PropertyName("code")
    public String getCode() { return code; }
    @PropertyName("code")
    public void setCode(String code) { this.code = code; }

    @PropertyName("title")
    public String getTitle() { return title; }
    @PropertyName("title")
    public void setTitle(String title) { this.title = title; }

    @PropertyName("discountType")
    public String getType() { return type; }
    @PropertyName("discountType")
    public void setType(String type) { this.type = type; }

    @PropertyName("discountValue")
    public double getValue() { return value; }
    @PropertyName("discountValue")
    public void setValue(double value) { this.value = value; }

    @PropertyName("minOrderAmount")
    public double getMinOrder() { return minOrder; }
    @PropertyName("minOrderAmount")
    public void setMinOrder(double minOrder) { this.minOrder = minOrder; }

    @PropertyName("maxDiscount")
    public double getMaxDiscount() { return maxDiscount; }
    @PropertyName("maxDiscount")
    public void setMaxDiscount(double maxDiscount) { this.maxDiscount = maxDiscount; }

    @PropertyName("validFrom")
    public Date getStartDate() { return startDate; }
    @PropertyName("validFrom")
    public void setStartDate(Date startDate) { this.startDate = startDate; }

    @PropertyName("validUntil")
    public Date getEndDate() { return endDate; }
    @PropertyName("validUntil")
    public void setEndDate(Date endDate) { this.endDate = endDate; }

    @PropertyName("maxUsage")
    public long getUsageLimit() { return usageLimit; }
    @PropertyName("maxUsage")
    public void setUsageLimit(long usageLimit) { this.usageLimit = usageLimit; }

    @PropertyName("usageCount")
    public long getUsedCount() { return usedCount; }
    @PropertyName("usageCount")
    public void setUsedCount(long usedCount) { this.usedCount = usedCount; }

    @PropertyName("status")
    public String getStatus() { return status; }
    @PropertyName("status")
    public void setStatus(String status) { this.status = status; }

    // Used by CartActivity to check if voucher is active
    @com.google.firebase.firestore.Exclude
    public boolean isActive() {
        return "ACTIVE".equalsIgnoreCase(this.status);
    }

    @PropertyName("description")
    public String getDescription() { return description; }
    @PropertyName("description")
    public void setDescription(String description) { this.description = description; }
}
