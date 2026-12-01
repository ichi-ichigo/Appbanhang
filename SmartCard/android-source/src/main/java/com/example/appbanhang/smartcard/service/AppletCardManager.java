package com.example.appbanhang.smartcard.service;

import android.content.Context;
import com.example.appbanhang.smartcard.crypto.*;
import com.example.appbanhang.smartcard.model.*;
import com.example.appbanhang.smartcard.util.CardQrCode;
import com.google.firebase.auth.*;
import com.google.firebase.firestore.*;
import com.google.gson.Gson;
import org.json.JSONObject;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import static com.example.appbanhang.smartcard.service.VirtualCardManager.*;

/** The Android adapter only forwards APDUs through the bridge and verifies public signatures. */
final class AppletCardManager {
    private final FirebaseFirestore db; private final FirebaseAuth auth; private final JavaCardBridgeClient bridge;
    private static final Gson JSON=new Gson();
    AppletCardManager(Context context,FirebaseFirestore db,FirebaseAuth auth,JavaCardBridgeClient bridge){this.db=db;this.auth=auth;this.bridge=bridge;}
    private String uid(){return auth.getCurrentUser()==null?"":auth.getCurrentUser().getUid();}
    private static VirtualCard card(JSONObject object){return JSON.fromJson(object.toString(),VirtualCard.class);}
    private static JSONObject body(String kind,String id){try{return new JSONObject().put("kind",kind).put("cardId",id);}catch(Exception impossible){throw new IllegalStateException(impossible);}}
    private static void update(VirtualCard target,JSONObject result){JSONObject value=result.optJSONObject("card");if(value==null)value=result.optJSONObject("legacyCard");if(value!=null&&target!=null)target.copyFrom(card(value));}
    private boolean ensureApplet(VirtualCard value,String pin,Runnable resume,java.util.function.Consumer<String> fail){
        if(value==null){fail.accept("Không tìm thấy thẻ.");return false;}
        if(value.isJavaCard())return true;
        migrate(value,pin,new CardCallback(){public void onSuccess(VirtualCard upgraded){value.copyFrom(upgraded);resume.run();}public void onNotFound(){fail.accept("Không tìm thấy thẻ.");}public void onError(String message){fail.accept(message);}});
        return false;
    }
    private void lookup(String id,CardCallback callback){
        db.collection("javacard_cards").document(id).get(Source.SERVER).addOnSuccessListener(doc->{
            if(!doc.exists()){legacy(id,callback);return;}
            VirtualCard value=doc.toObject(VirtualCard.class);
            bridge.request(body("read",id),false,new JavaCardBridgeClient.Callback(){public void onSuccess(JSONObject result){callback.onSuccess(card(result.optJSONObject("card")));}public void onError(JavaCardBridgeClient.Error error){callback.onError(error.getMessage());}});
        }).addOnFailureListener(e->callback.onError("Chưa đọc được thẻ. Kiểm tra Internet và quyền truy cập."));
    }
    private void legacy(String id,CardCallback callback){db.collection("virtual_cards").document(id).get(Source.SERVER).addOnSuccessListener(doc->{VirtualCard value=doc.toObject(VirtualCard.class);if(value==null){callback.onNotFound();return;}db.collection("javacard_owners").document(value.getCustomerId()).get(Source.SERVER).addOnSuccessListener(owner->{if(owner.exists())lookup(owner.getString("cardId"),callback);else callback.onSuccess(value);}).addOnFailureListener(e->callback.onError("Chưa đọc được liên kết thẻ mới."));}).addOnFailureListener(e->callback.onError("Không có quyền đọc thẻ hoặc chưa có Internet."));}
    void getCurrent(CardCallback callback){
        if(uid().isEmpty()){callback.onError("Vui lòng đăng nhập.");return;}
        db.collection("javacard_owners").document(uid()).get(Source.SERVER).addOnSuccessListener(owner->{
            if(owner.exists()){lookup(owner.getString("cardId"),callback);return;}
            db.collection("virtual_cards").whereEqualTo("customerId",uid()).limit(1).get(Source.SERVER).addOnSuccessListener(items->{if(items.isEmpty())callback.onNotFound();else callback.onSuccess(items.getDocuments().get(0).toObject(VirtualCard.class));}).addOnFailureListener(e->callback.onError("Chưa đọc được thẻ cũ."));
        }).addOnFailureListener(e->callback.onError("Chưa đọc được liên kết thẻ. Kiểm tra Internet."));
    }
    void getById(String payload,CardCallback callback){try{lookup(CardQrCode.parseCardId(payload),callback);}catch(Exception e){callback.onError("Mã thẻ/QR không hợp lệ.");}}
    void issue(String name,String pin,CardCallback callback){try{create(body("issue","").put("holderName",name).put("pin",pin),null,callback);}catch(Exception e){callback.onError("Tên và PIN chưa hợp lệ.");}}
    void migrate(VirtualCard old,String pin,CardCallback callback){try{create(new JSONObject().put("kind","migrate").put("legacyCardId",old.getCardId()).put("pin",pin),old,callback);}catch(Exception e){callback.onError("Không tạo được yêu cầu chuyển thẻ.");}}
    private void create(JSONObject request,VirtualCard old,CardCallback callback){bridge.request(request,true,new JavaCardBridgeClient.Callback(){public void onSuccess(JSONObject result){callback.onSuccess(card(result.optJSONObject("card")));}public void onError(JavaCardBridgeClient.Error error){update(old,error.data);callback.onError(error.getMessage());}});}
    void verify(VirtualCard target,String pin,String newPin,VerifyCallback callback){
        if(!ensureApplet(target,pin,()->verify(target,pin,newPin,callback),callback::onError))return;
        JSONObject request=body(newPin==null?"verify":"changePin",target.getCardId());
        try{request.put("pin",pin);if(newPin!=null)request.put("newPin",newPin);}catch(Exception e){callback.onError("PIN không hợp lệ.");return;}
        bridge.request(request,true,new JavaCardBridgeClient.Callback(){
            public void onSuccess(JSONObject result){update(target,result);callback.onResult(new PinVerificationResult(PinVerificationResult.Status.SUCCESS,Math.max(0,target.getMaxAttempts()-target.getFailedAttempts()),"Thành công."));}
            public void onError(JavaCardBridgeClient.Error error){update(target,error.data);if(Arrays.asList("WRONG_PIN","CARD_BLOCKED").contains(error.code))callback.onResult(new PinVerificationResult("CARD_BLOCKED".equals(error.code)?PinVerificationResult.Status.CARD_LOCKED:PinVerificationResult.Status.WRONG_PIN,Math.max(0,target.getMaxAttempts()-target.getFailedAttempts()),error.getMessage()));else callback.onError(error.getMessage());}
        });
    }
    void profile(VirtualCard target,String pin,CardProfile replacement,ProfileCallback callback){
        if(!ensureApplet(target,pin,()->profile(target,pin,replacement,callback),callback::onError))return;
        try{
            JSONObject request=body(replacement==null?"loadProfile":"saveProfile",target.getCardId()).put("pin",pin);
            if(replacement!=null)request.put("profile",new JSONObject(replacement.toJson()));
            bridge.request(request,true,new JavaCardBridgeClient.Callback(){
                public void onSuccess(JSONObject result){update(target,result);if(replacement!=null){profile(target,pin,null,callback);return;}try{callback.onSuccess(CardProfile.fromJson(result.getJSONObject("profile").toString()));}catch(Exception e){callback.onError("Không đọc được hồ sơ trả về từ thẻ.");}}
                public void onError(JavaCardBridgeClient.Error error){update(target,error.data);callback.onError(error.getMessage());}
            });
        }catch(Exception e){callback.onError(e.getMessage());}
    }
    void wallet(VirtualCard target,String pin,long amount,String orderId,Map<String,Object> order,TransactionCallback callback){
        if(!ensureApplet(target,pin,()->wallet(target,pin,amount,orderId,order,callback),callback::onError))return;
        try{
            JSONObject request=body(order==null?"topUp":"pay",target.getCardId()).put("pin",pin).put("amount",amount);
            if(order!=null)request.put("orderId",orderId).put("order",new JSONObject(JSON.toJson(order)));
            bridge.request(request,true,new JavaCardBridgeClient.Callback(){
                public boolean validate(JSONObject result){try{CardTransaction tx=JSON.fromJson(result.getJSONObject("transaction").toString(),CardTransaction.class);return target.getCardId().equals(tx.getCardId())&&tx.getAmount()==amount&&(order==null?"".equals(tx.getOrderId()):orderId.equals(tx.getOrderId()))&&RsaSignatureService.verifyTransaction(tx,target.getRsaPublicKey());}catch(Exception invalid){return false;}}
                public void onSuccess(JSONObject result){
                    update(target,result);CardTransaction tx=JSON.fromJson(result.optJSONObject("transaction").toString(),CardTransaction.class);
                    callback.onSuccess(tx,target);
                }
                public void onError(JavaCardBridgeClient.Error error){update(target,error.data);callback.onError(error.getMessage());}
            });
        }catch(Exception e){callback.onError("Không tạo được giao dịch.");}
    }
    void history(String id,TransactionListCallback callback){
        db.collection("javacard_cards").document(id).get(Source.SERVER).addOnSuccessListener(doc->{
            String collection=doc.exists()?"javacard_transactions":"card_transactions";
            db.collection(collection).whereEqualTo("cardId",id).whereEqualTo("customerId",uid()).get(Source.SERVER).addOnSuccessListener(items->{
                List<CardTransaction> transactions=new ArrayList<>();for(DocumentSnapshot item:items)transactions.add(item.toObject(CardTransaction.class));
                String predecessor=doc.getString("predecessorCardId");
                if(predecessor!=null&&!predecessor.isEmpty())db.collection("card_transactions").whereEqualTo("cardId",predecessor).whereEqualTo("customerId",uid()).get(Source.SERVER).addOnSuccessListener(old->{for(DocumentSnapshot item:old)transactions.add(item.toObject(CardTransaction.class));finishHistory(transactions,callback);}).addOnFailureListener(e->callback.onError("Chưa tải được lịch sử thẻ cũ."));
                else finishHistory(transactions,callback);
            }).addOnFailureListener(e->callback.onError("Chưa tải được lịch sử giao dịch."));
        }).addOnFailureListener(e->callback.onError("Chưa đọc được thẻ."));
    }
    private void finishHistory(List<CardTransaction> items,TransactionListCallback callback){items.removeIf(Objects::isNull);items.sort((a,b)->Long.compare(b.getTimestamp(),a.getTimestamp()));callback.onSuccess(new ArrayList<>(items.subList(0,Math.min(50,items.size()))));}
    void allCards(CardListCallback callback){
        db.collection("javacard_cards").get(Source.SERVER).addOnSuccessListener(newCards->db.collection("virtual_cards").get(Source.SERVER).addOnSuccessListener(old->{
            List<VirtualCard> cards=new ArrayList<>();Set<String> migrated=new HashSet<>();for(DocumentSnapshot doc:newCards){VirtualCard c=doc.toObject(VirtualCard.class);cards.add(c);migrated.add(c.getPredecessorCardId());}
            for(DocumentSnapshot doc:old){if(!migrated.contains(doc.getId()))cards.add(doc.toObject(VirtualCard.class));}cards.sort((a,b)->Long.compare(b.getIssuedAt(),a.getIssuedAt()));callback.onSuccess(cards);
        }).addOnFailureListener(e->callback.onError("Chưa tải được thẻ cũ."))).addOnFailureListener(e->callback.onError("Chưa tải được danh sách thẻ."));
    }
    void status(String id,String status,SimpleCallback callback){
        db.collection("javacard_cards").document(id).get(Source.SERVER).addOnSuccessListener(doc->{
            if(!doc.exists()){Map<String,Object> change=new HashMap<>();change.put("status",status);change.put("failedAttempts",0);change.put("lockedAt","BLOCKED".equals(status)?System.currentTimeMillis():0L);change.put("updatedAt",System.currentTimeMillis());db.collection("virtual_cards").document(id).update(change).addOnSuccessListener(v->callback.onSuccess()).addOnFailureListener(e->callback.onError("Không cập nhật được thẻ cũ."));return;}
            try{bridge.request(body("setStatus",id).put("status",status),true,new JavaCardBridgeClient.Callback(){public void onSuccess(JSONObject result){callback.onSuccess();}public void onError(JavaCardBridgeClient.Error error){callback.onError(error.getMessage());}});}catch(Exception e){callback.onError("Trạng thái không hợp lệ.");}
        }).addOnFailureListener(e->callback.onError("Không đọc được thẻ."));
    }
    void challenge(VirtualCard target,String pin,SimpleCallback callback){
        if(!ensureApplet(target,pin,()->challenge(target,pin,callback),callback::onError))return;
        try{
            byte[] nonce=new byte[32];new SecureRandom().nextBytes(nonce);
            bridge.request(body("authenticate",target.getCardId()).put("pin",pin).put("challenge",Base64.getEncoder().encodeToString(nonce)),true,new JavaCardBridgeClient.Callback(){
                public void onSuccess(JSONObject result){update(target,result);try{
                    JSONObject proof=result.getJSONObject("proof");byte[] data=Base64.getDecoder().decode(proof.getString("signedPayload"));
                    ByteBuffer expected=ByteBuffer.allocate(48).put(new byte[]{'S','C','A',1});
                    String hex=target.getCardId().substring(5);for(int i=0;i<24;i+=2)expected.put((byte)Integer.parseInt(hex.substring(i,i+2),16));expected.put(nonce);
                    Signature verifier=Signature.getInstance("SHA256withRSA");verifier.initVerify(RsaSignatureService.decodePublicKey(target.getRsaPublicKey()));verifier.update(data);
                    if(!Arrays.equals(data,expected.array())||!verifier.verify(Base64.getDecoder().decode(proof.getString("signature"))))throw new Exception();callback.onSuccess();
                }catch(Exception e){callback.onError("Chữ ký thử thách RSA không hợp lệ.");}}
                public void onError(JavaCardBridgeClient.Error error){update(target,error.data);callback.onError(error.getMessage());}
            });
        }catch(Exception e){callback.onError("Không tạo được thử thách RSA.");}
    }
    void demo(VirtualCard target,String command,String pin,String session,JavaCardBridgeClient.Callback callback){
        try{bridge.request(body("demo",target.getCardId()).put("command",command).put("pin",pin).put("session",session),"VERIFY".equals(command),new JavaCardBridgeClient.Callback(){public void onSuccess(JSONObject result){update(target,result);callback.onSuccess(result);}public void onError(JavaCardBridgeClient.Error error){update(target,error.data);callback.onError(error);}});}catch(Exception e){callback.onError(new JavaCardBridgeClient.Error("INVALID_CARD_DATA",new JSONObject()));}
    }
}
