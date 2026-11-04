package com.example.appbanhang;

import android.content.Context;
import androidx.appcompat.app.AppCompatActivity;
import com.example.appbanhang.utils.LocaleHelper;

public class BaseActivity extends AppCompatActivity {
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.applyLocale(newBase));
    }
}
