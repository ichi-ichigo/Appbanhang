package com.example.appbanhang.smartcard.ui;

import android.app.Dialog;
import android.content.Context;
import android.view.WindowManager;
import android.widget.*;
import com.example.appbanhang.R;
import com.example.appbanhang.smartcard.model.VirtualCard;
import com.example.appbanhang.smartcard.service.*;
import org.json.JSONObject;

final class AppletSecurityDialog {
    static void show(Context context,VirtualCard card,Runnable refresh){
        Dialog dialog=new Dialog(context);dialog.setContentView(R.layout.dialog_smartcard_security_demo);dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ((TextView)dialog.findViewById(R.id.tvDemoCardId)).setText(card.getCardId()+" · "+card.getRuntimeEngine());
        ((TextView)dialog.findViewById(R.id.tvDemoAesInfo)).setText("Xử lý trong applet\nAES-256-CBC + HMAC-SHA256\nKDF: SHA-256 4096 vòng, salt và bí mật riêng của thẻ\nHồ sơ mã hóa: "+(card.getEncryptedProfile()==null?0:card.getEncryptedProfile().length())+" ký tự Base64");
        TextView rsa=dialog.findViewById(R.id.tvDemoRsaInfo);rsa.setText("RSA-2048 / SHA256withRSA\nAndroid chỉ nhận public key và chữ ký. Bản sao lưu simulator được mã hóa trên máy tính.\nPublic key fingerprint: "+card.getKeyFingerprint());
        TextView log=dialog.findViewById(R.id.tvApduLog);log.setText("Các nút dưới gửi APDU tới applet đang chạy trong JCIDE trên máy tính.");
        Button select=dialog.findViewById(R.id.btnApduSelect),verify=dialog.findViewById(R.id.btnApduVerify),balance=dialog.findViewById(R.id.btnApduBalance),auth=dialog.findViewById(R.id.btnCardRsaChallenge);
        String[] session={""};
        java.util.function.BiConsumer<String,String> send=(command,pin)->{
            select.setEnabled(false);verify.setEnabled(false);balance.setEnabled(false);auth.setEnabled(false);
            VirtualCardManager.getInstance().sendAppletDemo(card,command,pin,session[0],new JavaCardBridgeClient.Callback(){
                private void finish(){select.setEnabled(true);verify.setEnabled(true);balance.setEnabled(true);auth.setEnabled(true);refresh.run();}
                public void onSuccess(JSONObject result){finish();session[0]=result.optString("session","");String tx="SELECT".equals(command)?"00 A4 04 00 0A A00000006203010C0601 00":"VERIFY".equals(command)?"80 20 ... [mã thao tác và PIN đã che]":"80 50 00 00 00";
                    log.append("\n>> "+tx+"\n<< "+result.optString("data")+" "+result.optString("sw"));if("BALANCE".equals(command))log.append("\nSố dư: "+card.getBalance()+" đ");}
                public void onError(JavaCardBridgeClient.Error error){finish();session[0]="";log.append("\n"+command+": "+error.data.optString("sw",error.code)+"\n"+error.getMessage());}
            });
        };
        select.setOnClickListener(v->send.accept("SELECT",""));
        verify.setOnClickListener(v->new PinInputDialog(context).setTitleText("VERIFY PIN trên applet").setOnPinListener((pin,popup)->{popup.dismiss();send.accept("VERIFY",pin);}).show());
        balance.setOnClickListener(v->send.accept("BALANCE",""));
        auth.setOnClickListener(v->new PinInputDialog(context).setTitleText("Xác thực thẻ bằng RSA").setOnPinListener((pin,popup)->{auth.setEnabled(false);VirtualCardManager.getInstance().authenticateApplet(card,pin,new VirtualCardManager.SimpleCallback(){
            public void onSuccess(){popup.dismiss();auth.setEnabled(true);session[0]="";rsa.append("\nĐã kiểm tra chữ ký applet với nonce mới: THÀNH CÔNG");refresh.run();}
            public void onError(String message){auth.setEnabled(true);session[0]="";popup.showWarning(message);refresh.run();}
        });}).show());
        dialog.findViewById(R.id.btnCloseSecurityDialog).setOnClickListener(v->dialog.dismiss());dialog.show();dialog.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT);
    }
}
