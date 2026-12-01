package com.example.appbanhang.smartcard.service;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

/** Authenticated USB-loopback transport. PIN/profile bodies are never logged or saved. */
public final class JavaCardBridgeClient {
    public interface Callback { void onSuccess(JSONObject result); void onError(Error error); default boolean validate(JSONObject result){return true;} }
    public static final class Error extends Exception {
        public final String code;
        public final JSONObject data;
        Error(String code, JSONObject data) { super(message(code)); this.code=code; this.data=data; }
    }
    private static final ExecutorService IO=Executors.newFixedThreadPool(2);
    private static final SecureRandom RANDOM=new SecureRandom();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Context context;
    private final FirebaseAuth auth;
    private final String overrideUrl, overrideToken;
    public JavaCardBridgeClient(Context context,FirebaseAuth auth) { this(context,auth,null,null); }
    public JavaCardBridgeClient(Context context,FirebaseAuth auth,String url,String token) {
        this.context=context.getApplicationContext();this.auth=auth;overrideUrl=url;overrideToken=token;
    }
    private static AtomicFile file(Context context,String name) { return new AtomicFile(new File(context.getNoBackupFilesDir(),name)); }
    private static JSONObject read(AtomicFile file) {
        try { return new JSONObject(new String(file.readFully(),StandardCharsets.UTF_8)); } catch(Exception ignored) { return new JSONObject(); }
    }
    private static void write(AtomicFile file,JSONObject value) throws Exception {
        FileOutputStream out=file.startWrite();try {out.write(value.toString().getBytes(StandardCharsets.UTF_8));file.finishWrite(out);}catch(Exception e){file.failWrite(out);throw e;}
    }
    public static void configure(Context context,String url,String token) throws Exception {
        validateUrl(url);if(token==null||!token.matches("[A-Za-z0-9_-]{40,128}"))throw new IllegalArgumentException("Mã ghép nối chưa hợp lệ.");
        write(file(context,"javacard-connection.json"),new JSONObject().put("url",url).put("token",token));
    }
    public static String configuredUrl(Context context) { return read(file(context,"javacard-connection.json")).optString("url","http://127.0.0.1:17891"); }
    private static void validateUrl(String value) throws Exception {
        URI uri=new URI(value);
        if(!"http".equals(uri.getScheme())||!Arrays.asList("127.0.0.1","localhost","10.0.2.2").contains(uri.getHost())||uri.getPort()<1024||uri.getPort()>65535
                ||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null||!(uri.getPath().isEmpty()||"/".equals(uri.getPath())))throw new IllegalArgumentException("Dùng địa chỉ simulator qua USB: http://127.0.0.1:17891");
    }
    public void request(JSONObject body,boolean retainOperation,Callback callback) {
        FirebaseUser user=auth.getCurrentUser();if(user==null){callback.onError(new Error("AUTH_REQUIRED",new JSONObject()));return;}
        final String uid=user.getUid();
        user.getIdToken(false).addOnSuccessListener(token->IO.execute(()->{
            try {
                JSONObject result=execute(uid,token.getToken(),body,retainOperation,callback);
                main.post(()->{if(auth.getCurrentUser()!=null&&uid.equals(auth.getCurrentUser().getUid()))callback.onSuccess(result);else callback.onError(new Error("AUTH_REQUIRED",new JSONObject()));});
            }catch(Error e){main.post(()->callback.onError(e));}
            catch(Exception e){main.post(()->callback.onError(new Error("BRIDGE_UNAVAILABLE",new JSONObject())));}
        })).addOnFailureListener(e->callback.onError(new Error("AUTH_REQUIRED",new JSONObject())));
    }
    private JSONObject execute(String uid,String token,JSONObject body,boolean retained,Callback callback) throws Exception {
        String kind=body.getString("kind");
        String key=uid+"|"+kind+"|"+body.optString("cardId",body.optString("legacyCardId"))+"|"+body.optString("orderId")+"|"+body.optLong("amount",0);
        String operation;
        synchronized(JavaCardBridgeClient.class){operation=read(file(context,"javacard-operations.json")).optString(key,"");}
        if(retained&&!operation.isEmpty()){
            try {
                JSONObject status=post(token,new JSONObject().put("kind","operationStatus").put("operationId",operation));
                if("COMPLETED".equals(status.optString("operationState"))&&Arrays.asList("issue","migrate","topUp","pay","changePin","saveProfile","setStatus").contains(kind)){
                    if(!callback.validate(status))throw new Error("INVALID_CARD_SIGNATURE",status);clear(key,operation);return status;
                }
                if(Arrays.asList("COMPLETED","REJECTED").contains(status.optString("operationState"))){clear(key,operation);operation="";}
            }catch(Error error){if(!"OPERATION_NOT_FOUND".equals(error.code))throw error;}
        }
        if(operation.isEmpty())operation=newId();
        if(retained){synchronized(JavaCardBridgeClient.class){JSONObject pending=read(file(context,"javacard-operations.json"));pending.put(key,operation);write(file(context,"javacard-operations.json"),pending);}}
        body.put("operationId",operation);
        try {JSONObject result=post(token,body);if(!callback.validate(result))throw new Error("INVALID_CARD_SIGNATURE",result);if(retained)clear(key,operation);return result;}
        catch(Error error){if(retained&&definitive(error.code))clear(key,operation);throw error;}
    }
    private void clear(String key,String id)throws Exception {
        synchronized(JavaCardBridgeClient.class){JSONObject pending=read(file(context,"javacard-operations.json"));if(id.equals(pending.optString(key))){pending.remove(key);write(file(context,"javacard-operations.json"),pending);}}
    }
    private JSONObject post(String token,JSONObject body)throws Exception {
        JSONObject config=read(file(context,"javacard-connection.json"));
        String base=overrideUrl!=null?overrideUrl:config.optString("url","http://127.0.0.1:17891");
        String pair=overrideToken!=null?overrideToken:config.optString("token");
        if(pair.isEmpty())throw new Error("BRIDGE_PAIRING_REQUIRED",new JSONObject());validateUrl(base);
        HttpURLConnection connection=(HttpURLConnection)new URL(base.replaceAll("/$","")+"/v1/card").openConnection();
        connection.setConnectTimeout(8000);connection.setReadTimeout(75000);connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod("POST");connection.setDoOutput(true);connection.setRequestProperty("Content-Type","application/json; charset=utf-8");
        connection.setRequestProperty("Authorization","Bearer "+token);connection.setRequestProperty("x-smartcard-bridge",pair);
        try {
            try(OutputStream out=connection.getOutputStream()){out.write(body.toString().getBytes(StandardCharsets.UTF_8));}
            int code=connection.getResponseCode();InputStream stream=code>=200&&code<300?connection.getInputStream():connection.getErrorStream();
            if(stream==null)throw new Error("BRIDGE_UNAVAILABLE",new JSONObject());
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=stream){byte[] buffer=new byte[4096];for(int n;(n=in.read(buffer))!=-1;){bytes.write(buffer,0,n);if(bytes.size()>262144)throw new IOException();}}
            JSONObject result=new JSONObject(bytes.toString("UTF-8"));
            if(!result.optBoolean("ok"))throw new Error(result.optString("error","BRIDGE_UNAVAILABLE"),result);
            return result;
        }finally{connection.disconnect();}
    }
    private static String newId(){byte[] bytes=new byte[12];RANDOM.nextBytes(bytes);StringBuilder value=new StringBuilder();for(byte b:bytes)value.append(String.format(Locale.ROOT,"%02x",b&255));return value.toString();}
    private static boolean definitive(String code){return Arrays.asList("WRONG_PIN","CARD_BLOCKED","STALE_OPERATION","INSUFFICIENT_BALANCE","INVALID_AMOUNT","INVALID_PAYMENT","INVALID_ORDER","INVALID_VOUCHER","VOUCHER_EXPIRED","VOUCHER_EXHAUSTED","INVALID_PROFILE","PROFILE_NAME_REQUIRED","INVALID_BIRTH_DATE","INVALID_PHONE","INVALID_EMAIL","INVALID_PHOTO","INVALID_PIN","INVALID_CARD_DATA","NEW_PIN_MUST_DIFFER","PROFILE_TOO_LARGE","LEGACY_MIGRATION_REQUIRED").contains(code);}
    public static String message(String code){
        switch(code){
            case "AUTH_REQUIRED":return "Vui lòng đăng nhập lại.";
            case "BRIDGE_PAIRING_REQUIRED":return "Chưa ghép nối với máy tính. Mở Kết nối simulator để nhập mã ghép nối.";
            case "JCIDE_CARD_UNAVAILABLE":return "Chưa có thẻ đang chạy trong JCIDE. Chạy RUN_SIMULATOR.bat trên máy tính và giữ JCIDE mở.";
            case "JCIDE_READER_UNAVAILABLE":case "NATIVE_READER_NOT_FOUND":return "Chưa kết nối được thẻ JCIDE. Chạy lại RUN_SIMULATOR.bat trên máy tính.";
            case "GP_TOOL_NOT_INSTALLED":case "GP_TOOL_UNAVAILABLE":return "Máy tính còn thiếu công cụ cài thẻ. Chạy RUN_SIMULATOR.bat và làm theo hướng dẫn hiển thị.";
            case "GP_TOOL_INTEGRITY_FAILED":return "Công cụ cài thẻ trên máy tính không toàn vẹn. Chạy lại RUN_SIMULATOR.bat; nếu vẫn lỗi, liên hệ quản trị viên.";
            case "CHECKPOINT_UNSUPPORTED":return "Applet trong JCIDE chưa đúng phiên bản. Chạy lại RUN_SIMULATOR.bat để chuẩn bị thẻ.";
            case "WRONG_PIN":return "PIN không đúng.";
            case "CARD_BLOCKED":return "Thẻ đã bị khóa. Liên hệ quản trị viên để mở khóa.";
            case "INSUFFICIENT_BALANCE":return "Số dư thẻ không đủ.";
            case "LEGACY_MIGRATION_REQUIRED":return "Thẻ cũ cần chuyển sang applet bằng PIN của chủ thẻ.";
            case "CARD_IDENTITY_MISMATCH":case "CARD_STATE_LOST":case "CARD_IMAGE_CORRUPTED":case "CARD_BINDING_MISSING":
            case "NATIVE_ARCHIVE_KEY_MISSING":case "NATIVE_ARCHIVE_KEY_INVALID":case "NATIVE_RESTORE_RECOVERY_REQUIRED":case "NATIVE_RESTORE_MISMATCH":
            case "CHECKPOINT_SECRET_REQUIRED":case "CHECKPOINT_INVALID_MAC":case "CHECKPOINT_INVALID_IMAGE":case "CHECKPOINT_ALREADY_INITIALIZED":
            case "CHECKPOINT_INVALID_FIELD_LENGTH":case "CHECKPOINT_INVALID_FRAME":case "CHECKPOINT_INVALID_PADDING":case "CHECKPOINT_UNSUPPORTED_FIELD":
            case "CHECKPOINT_REJECTED_6982":case "CHECKPOINT_REJECTED_6985":return "Không xác nhận được bản lưu hoặc trạng thái thẻ. Giữ dữ liệu trên máy tính và liên hệ quản trị viên.";
            case "PROFILE_TOO_LARGE":return "Hồ sơ vượt giới hạn 1 KB của thẻ JCIDE. Rút ngắn thông tin hoặc bỏ ảnh rồi lưu lại.";
            case "DATABASE_PERMISSION_DENIED":return "Chưa có quyền đồng bộ thẻ. Kiểm tra cấu hình Firestore.";
            case "INVALID_PIN":case "NEW_PIN_MUST_DIFFER":return "PIN phải có 6 số; PIN mới phải khác PIN cũ.";
            case "VOUCHER_EXHAUSTED":case "INVALID_VOUCHER":case "VOUCHER_EXPIRED":return "Mã giảm giá không còn sử dụng được.";
            case "CARD_ACCESS_DENIED":return "Bạn không có quyền thao tác thẻ này.";
            default:return "Chưa xác nhận được kết quả. Giữ JCIDE mở, kiểm tra USB rồi thử lại để đối soát.";
        }
    }
}
