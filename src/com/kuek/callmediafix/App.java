package com.kuek.callmediafix;

import android.app.Application;
import android.app.NotificationManager;

import com.kuek.callmediafix.kit.Kit;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // 1.1 posted its toggles on a separate "status" notification; they now live on the keep-alive one.
        getSystemService(NotificationManager.class).deleteNotificationChannel("status");
        Kit.decorator = KeyService::decorate;
        Kit.init(this, "Call Media Fix", KeyService.class, MainActivity.class);
    }
}
