package com.example.appbanhang;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

/**
 * SmartEShop Home Screen Widget.
 *
 * Vì widget chạy ngoài process của app, nó KHÔNG thể dùng Firebase Auth/Firestore trực tiếp.
 * Dữ liệu được đọc từ SharedPreferences mà app ghi vào mỗi khi có thay đổi.
 *
 * App cần gọi CartWidget.notifyUpdate(context) sau khi:
 *  - Thêm/xóa sản phẩm trong giỏ hàng
 *  - Trạng thái đơn hàng thay đổi
 *  - Có voucher mới
 */
public class CartWidget extends AppWidgetProvider {

    public static final String PREFS_NAME = "SmartEShopWidget";
    public static final String KEY_CART_COUNT = "cart_count";
    public static final String KEY_ORDER_STATUS = "order_status";
    public static final String KEY_VOUCHER_INFO = "voucher_info";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int widgetId : appWidgetIds) {
            updateWidget(context, appWidgetManager, widgetId);
        }
    }

    /** Gọi phương thức này từ app để cập nhật tất cả widget trên màn hình chính */
    public static void notifyUpdate(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(
                new android.content.ComponentName(context, CartWidget.class));
        
        Intent intent = new Intent(context, CartWidget.class);
        intent.setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
        intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids);
        context.sendBroadcast(intent);
    }

    /** Lưu số sản phẩm trong giỏ vào SharedPreferences rồi cập nhật widget */
    public static void saveCartCount(Context context, int count) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putInt(KEY_CART_COUNT, count).apply();
        notifyUpdate(context);
    }

    /** Lưu trạng thái đơn hàng mới nhất */
    public static void saveOrderStatus(Context context, String orderId, String statusLabel) {
        String text = orderId != null
                ? "ORDER_" + orderId.substring(0, Math.min(6, orderId.length())).toUpperCase() + "::" + statusLabel
                : statusLabel;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_ORDER_STATUS, text).apply();
        notifyUpdate(context);
    }

    /** Lưu thông tin voucher đang chạy */
    public static void saveVoucherInfo(Context context, String voucherText) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_VOUCHER_INFO, voucherText).apply();
        notifyUpdate(context);
    }

    /** Xoa du lieu tren widget khi dang xuat */
    public static void clearWidget(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().clear().apply();
        notifyUpdate(context);
    }

    private static void updateWidget(Context context, AppWidgetManager manager, int widgetId) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_cart);

        com.google.firebase.auth.FirebaseUser user = com.example.appbanhang.firebase.FirebaseHelper.getAuth().getCurrentUser();
        boolean isLoggedIn = user != null;

        if (!isLoggedIn) {
            views.setViewVisibility(R.id.widget_main_container, android.view.View.GONE);
            views.setViewVisibility(R.id.widget_login_prompt, android.view.View.VISIBLE);

            Intent openIntent = new Intent(context, LoginActivity.class);
            openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pendingIntent = PendingIntent.getActivity(
                    context, 2, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(R.id.widget_open_login, pendingIntent);
            manager.updateAppWidget(widgetId, views);
            return;
        }

        views.setViewVisibility(R.id.widget_main_container, android.view.View.VISIBLE);
        views.setViewVisibility(R.id.widget_login_prompt, android.view.View.GONE);

        Context localizedContext = com.example.appbanhang.utils.LocaleHelper.applyLocale(context);

        // Doc du lieu tu SharedPreferences
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        int cartCount = prefs.getInt(KEY_CART_COUNT, 0);
        String oldOrderStatus = prefs.getString(KEY_ORDER_STATUS, localizedContext.getString(R.string.widget_no_orders));
        String oldVoucherInfo = prefs.getString(KEY_VOUCHER_INFO, localizedContext.getString(R.string.widget_no_vouchers));
        
        views.setTextViewText(R.id.widget_order_status, oldOrderStatus);
        views.setTextViewText(R.id.widget_voucher_info, oldVoucherInfo);

        // Cap nhat text cart
        views.setTextViewText(R.id.widget_cart_count, getCartCountText(localizedContext, cartCount));

        Intent intent = new Intent(context, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widget_open_app, pendingIntent);
        
        manager.updateAppWidget(widgetId, views);

        // 1. Fetch live Vouchers
        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("vouchers")
            .whereEqualTo("status", "ACTIVE")
            .get()
            .addOnSuccessListener(queryDocumentSnapshots -> {
                int count = queryDocumentSnapshots.size();
                Context locContext = com.example.appbanhang.utils.LocaleHelper.applyLocale(context);
                String newText = count > 0 
                        ? String.format(locContext.getString(R.string.widget_vouchers_format), count) 
                        : locContext.getString(R.string.widget_no_vouchers);
                if (!newText.equals(prefs.getString(KEY_VOUCHER_INFO, ""))) {
                    prefs.edit().putString(KEY_VOUCHER_INFO, newText).apply();
                    views.setTextViewText(R.id.widget_voucher_info, newText);
                    manager.updateAppWidget(widgetId, views);
                }
            });

        // 2. Fetch live Cart (so luong san pham trong gio hang)
        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("cart")
            .document(user.getUid())
            .collection("items")
            .get()
            .addOnSuccessListener(cartSnaps -> {
                int totalQuantity = 0;
                for (com.google.firebase.firestore.DocumentSnapshot doc : cartSnaps.getDocuments()) {
                    Long q = doc.getLong("quantity");
                    totalQuantity += (q != null ? q.intValue() : 1);
                }
                prefs.edit().putInt(KEY_CART_COUNT, totalQuantity).apply();
                Context locContext = com.example.appbanhang.utils.LocaleHelper.applyLocale(context);
                views.setTextViewText(R.id.widget_cart_count, getCartCountText(locContext, totalQuantity));
                manager.updateAppWidget(widgetId, views);
            });

        // 2. Fetch live Orders (phan loai Admin vs User)
        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("users")
            .document(user.getUid())
            .get()
            .addOnSuccessListener(userDoc -> {
                String role = userDoc.getString("role");
                boolean isAdmin = "admin".equals(role) || "manager".equals(role);
                
                if (isAdmin) {
                    // Admin: Lay don hang moi nhat bat ky
                    com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("orders")
                        .orderBy("updatedAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(1)
                        .get()
                        .addOnSuccessListener(orderSnaps -> {
                            if (!orderSnaps.isEmpty()) {
                                updateWidgetOrderView(context, manager, widgetId, views, prefs, orderSnaps.getDocuments().get(0));
                            }
                        });
                } else {
                    // User: Lay tat ca don hang cua user, roi sort tren RAM de tranh loi thieu index
                    com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("orders")
                        .whereEqualTo("userUid", user.getUid())
                        .get()
                        .addOnSuccessListener(orderSnaps -> {
                            if (!orderSnaps.isEmpty()) {
                                com.google.firebase.firestore.DocumentSnapshot latest = null;
                                java.util.Date latestDate = null;
                                for (com.google.firebase.firestore.DocumentSnapshot doc : orderSnaps.getDocuments()) {
                                    java.util.Date d = doc.getDate("updatedAt");
                                    if (d == null) d = doc.getDate("orderDate");
                                    if (d != null) {
                                        if (latestDate == null || d.after(latestDate)) {
                                            latestDate = d;
                                            latest = doc;
                                        }
                                    }
                                }
                                if (latest != null) {
                                    updateWidgetOrderView(context, manager, widgetId, views, prefs, latest);
                                }
                            }
                        });
                }
            });
    }

    private static String getCartCountText(Context context, int cartCount) {
        if (cartCount <= 0) {
            return context.getString(R.string.cart_empty_message);
        } else if (cartCount == 1) {
            return "1 " + context.getString(R.string.widget_product_singular);
        } else {
            return cartCount + " " + context.getString(R.string.widget_products_count);
        }
    }

    private static void updateWidgetOrderView(Context context, AppWidgetManager manager, int widgetId, RemoteViews views, SharedPreferences prefs, com.google.firebase.firestore.DocumentSnapshot orderDoc) {
        String orderCode = orderDoc.getString("orderCode");
        Object localOrderId = orderDoc.get("orderId");
        if (orderCode == null && localOrderId instanceof Number) {
            orderCode = "ORD-" + ((Number) localOrderId).intValue();
        }
        if (orderCode == null) {
            String id = orderDoc.getId();
            orderCode = "ORD-" + (id.length() > 8 ? id.substring(0, 8) : id).toUpperCase();
        }
        
        String statusStr = orderDoc.getString("status");
        if (statusStr == null) statusStr = orderDoc.getString("orderStatus");
        
        com.example.appbanhang.models.OrderStatus os = com.example.appbanhang.models.OrderStatus.fromFirestore(statusStr);
        String localizedStatus = os != null ? os.getLabel() : (statusStr != null ? statusStr : "—");
        
        Context localizedContext = com.example.appbanhang.utils.LocaleHelper.applyLocale(context);
        String orderStatusText = localizedContext.getString(R.string.account_orders).split(" ")[0] + " " + orderCode + " — " + localizedStatus;
        
        prefs.edit().putString(KEY_ORDER_STATUS, orderStatusText).apply();
        views.setTextViewText(R.id.widget_order_status, orderStatusText);
        manager.updateAppWidget(widgetId, views);
    }
}