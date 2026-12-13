package com.etuza.hub;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

public class MovieRequestWorker extends Worker {
    public MovieRequestWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        String deviceId = getInputData().getString("device_id");
        if (deviceId == null || deviceId.isEmpty()) {
            deviceId = getApplicationContext()
                .getSharedPreferences("MainActivity", Context.MODE_PRIVATE)
                .getString("device_id", null);
        }
        if (deviceId == null || deviceId.isEmpty()) return Result.success();
        return MovieRequestNotifier.checkAndNotify(getApplicationContext(), deviceId)
            ? Result.success() : Result.retry();
    }
}
