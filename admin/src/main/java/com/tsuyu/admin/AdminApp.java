package com.tsuyu.admin;

import android.app.Application;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AdminApp extends Application {
    private static AdminApp instance;
    public final ExecutorService io = Executors.newCachedThreadPool();

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            android.util.Log.e("TsuyuAdmin", "Uncaught exception", throwable);
        });
    }

    public static AdminApp get() {
        return instance;
    }
}
