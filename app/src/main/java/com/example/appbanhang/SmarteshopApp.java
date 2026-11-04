package com.example.appbanhang;

import android.app.Application;

public class SmarteshopApp extends Application {
    private static SmarteshopApp instance;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
    }

    public static SmarteshopApp getInstance() {
        return instance;
    }
}
