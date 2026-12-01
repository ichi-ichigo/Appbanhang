package com.example.appbanhang.smartcard.ui;

import android.os.Bundle;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.smartcard.service.JavaCardBridgeClient;
import org.json.JSONObject;

/** Pairing data stays in noBackupFilesDir, never in activity saved state or logs. */
public final class JavaCardConnectionActivity extends AppCompatActivity {
    @Override public void onCreate(Bundle state){
        super.onCreate(state);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);int pad=(int)(20*getResources().getDisplayMetrics().density);layout.setPadding(pad,pad,pad,pad);
        Button back=new Button(this);back.setText("← Quay lại");back.setOnClickListener(v->finish());layout.addView(back);
        TextView title=new TextView(this);title.setText("Kết nối JCIDE");title.setTextSize(21);layout.addView(title);
        TextView description=new TextView(this);description.setText("Trên máy tính, chạy RUN_SIMULATOR.bat, giữ JCIDE mở và kết nối điện thoại qua USB. Nếu chưa ghép nối, nhập mã do máy tính cấp.");layout.addView(description);
        EditText url=new EditText(this);url.setSingleLine(true);url.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);url.setText(JavaCardBridgeClient.configuredUrl(this));url.setHint("http://127.0.0.1:17891");layout.addView(url);
        EditText token=new EditText(this);token.setSaveEnabled(false);token.setSingleLine(true);token.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);token.setHint("Mã ghép nối từ máy tính");layout.addView(token);
        Button save=new Button(this);save.setText("Lưu và kiểm tra kết nối");layout.addView(save);
        TextView result=new TextView(this);layout.addView(result);setContentView(layout);
        save.setOnClickListener(v->{
            try{JavaCardBridgeClient.configure(this,url.getText().toString().trim(),token.getText().toString().trim());token.setText("");save.setEnabled(false);
                new JavaCardBridgeClient(this,FirebaseHelper.getAuth()).request(new JSONObject().put("kind","health"),false,new JavaCardBridgeClient.Callback(){
                    public void onSuccess(JSONObject response){save.setEnabled(true);result.setText("Đã kết nối JCIDE trên máy tính.");}
                    public void onError(JavaCardBridgeClient.Error error){save.setEnabled(true);result.setText(error.getMessage());}
                });
            }catch(Exception e){result.setText(e.getMessage());}
        });
    }
}
