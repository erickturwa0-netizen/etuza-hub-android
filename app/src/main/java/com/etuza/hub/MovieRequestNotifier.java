package com.etuza.hub;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

public final class MovieRequestNotifier {
    private static final String BASE = "https://etuza-hub-v2.vercel.app/api/mobile/movie-requests";
    private static final String CHANNEL_ID = "etuza_movie_replies";
    private static final String PREFS = "MainActivity";
    private static final String SEEN_KEY = "movie_reply_notification_ids";
    private static final String INBOX_KEY = "movie_reply_inbox";
    private static final String UNREAD_KEY = "movie_reply_inbox_unread";

    private MovieRequestNotifier() { }

    public static synchronized boolean checkAndNotify(Context context, String deviceId) {
        if (deviceId == null || deviceId.trim().isEmpty()) return false;
        if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return true;
        }
        HttpURLConnection connection = null;
        try {
            ensureChannel(context);
            String encoded = java.net.URLEncoder.encode(deviceId, "UTF-8");
            connection = (HttpURLConnection) new URL(BASE + "?deviceId=" + encoded).openConnection();
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(15000);
            connection.setRequestProperty("Accept", "application/json");
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) return false;
            JSONObject result = new JSONObject(read(connection.getInputStream()));
            JSONArray replies = result.optJSONArray("replies");
            if (replies == null || replies.length() == 0) return true;

            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            Set<String> seen = new HashSet<>(prefs.getStringSet(SEEN_KEY, new HashSet<>()));
            JSONArray inbox = new JSONArray(prefs.getString(INBOX_KEY, "[]"));
            JSONArray ackIds = new JSONArray();
            boolean addedNewReply = false;
            for (int i = 0; i < replies.length(); i++) {
                JSONObject reply = replies.optJSONObject(i);
                if (reply == null) continue;
                String id = reply.optString("id", "");
                if (id.isEmpty()) continue;
                ackIds.put(id);
                if (seen.contains(id)) continue;
                String movie = reply.optString("movieTitle", "Movie request");
                String message = reply.optString("adminReply", "Admin amejibu ombi lako.");
                JSONObject saved = new JSONObject();
                saved.put("id", id);
                saved.put("movieTitle", movie);
                saved.put("adminReply", message);
                saved.put("repliedAt", reply.optString("repliedAt", ""));
                inbox.put(saved);
                while (inbox.length() > 30) {
                    JSONArray trimmed = new JSONArray();
                    for (int j = 1; j < inbox.length(); j++) trimmed.put(inbox.get(j));
                    inbox = trimmed;
                }
                addedNewReply = true;
                if (message.length() > 180) message = message.substring(0, 177) + "...";
                Intent open = new Intent(context, MainActivity.class);
                open.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                PendingIntent pending = PendingIntent.getActivity(context, id.hashCode(), open,
                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
                Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(context, CHANNEL_ID)
                    : new Notification.Builder(context);
                builder.setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle("ETUZA HUB • Jibu la ombi")
                    .setContentText(movie + ": " + message)
                    .setStyle(new Notification.BigTextStyle().bigText(movie + "\n" + message))
                    .setAutoCancel(true)
                    .setContentIntent(pending);
                if (Build.VERSION.SDK_INT < 26) builder.setPriority(Notification.PRIORITY_HIGH);
                NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
                manager.notify(id.hashCode(), builder.build());
                seen.add(id);
            }
            SharedPreferences.Editor editor = prefs.edit()
                .putStringSet(SEEN_KEY, seen)
                .putString(INBOX_KEY, inbox.toString());
            if (addedNewReply) editor.putBoolean(UNREAD_KEY, true);
            editor.apply();
            if (ackIds.length() > 0) acknowledge(deviceId, ackIds);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Movie request replies", NotificationManager.IMPORTANCE_HIGH);
                channel.setDescription("Majibu kutoka kwa admin kuhusu movie ulizoomba.");
                manager.createNotificationChannel(channel);
            }
        }
    }

    private static void acknowledge(String deviceId, JSONArray ids) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(BASE + "/ack").openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            JSONObject body = new JSONObject();
            body.put("deviceId", deviceId);
            body.put("requestIds", ids);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            connection.getResponseCode();
        } catch (Exception ignored) {
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String read(InputStream in) throws Exception {
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) out.write(buffer, 0, count);
            return out.toString("UTF-8");
        }
    }
}
