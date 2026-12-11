package com.etuza.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import android.webkit.WebView;
import android.webkit.WebSettings;
import android.webkit.WebViewClient;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ArrayList<JSONObject> items = new ArrayList<>();
    private LinearLayout list;
    private TextView status;
    private EditText search;
    private String deviceId;

    private int bg = Color.rgb(10, 14, 24);
    private int panel = Color.rgb(22, 29, 44);
    private int accent = Color.rgb(31, 190, 145);
    private int white = Color.WHITE;
    private int muted = Color.rgb(170, 181, 199);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        deviceId = getPreferences(MODE_PRIVATE).getString("device_id", null);
        if (deviceId == null) {
            deviceId = UUID.randomUUID().toString();
            getPreferences(MODE_PRIVATE).edit().putString("device_id", deviceId).apply();
        }
        buildHome();
        loadCatalog();
    }

    private void buildHome() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(8));
        root.setBackgroundColor(bg);

        TextView brand = new TextView(this);
        brand.setText("ETUZA HUB");
        brand.setTextColor(white);
        brand.setTextSize(26);
        brand.setTypeface(null, 1);
        root.addView(brand);

        TextView sub = new TextView(this);
        sub.setText("Movies • Downloads • Files");
        sub.setTextColor(muted);
        sub.setTextSize(13);
        root.addView(sub);

        search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("Tafuta movie au file...");
        search.setHintTextColor(muted);
        search.setTextColor(white);
        search.setPadding(dp(14), 0, dp(14), 0);
        search.setBackgroundColor(panel);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(48));
        sp.topMargin = dp(18);
        root.addView(search, sp);

        status = new TextView(this);
        status.setTextColor(muted);
        status.setTextSize(13);
        status.setPadding(0, dp(14), 0, dp(10));
        root.addView(status);

        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            public void onTextChanged(CharSequence s, int st, int before, int count) { renderItems(s.toString()); }
            public void afterTextChanged(android.text.Editable e) {}
        });
        setContentView(root);
    }

    private void loadCatalog() {
        status.setText("Inaunganisha na ETUZA HUB...");
        io.execute(() -> {
            try {
                String base = BuildConfig.HUB_API_BASE_URL;
                HttpURLConnection c = (HttpURLConnection) new URL(base + "/catalog").openConnection();
                c.setConnectTimeout(12000);
                c.setReadTimeout(15000);
                c.setRequestProperty("Accept", "application/json");
                c.setRequestProperty("apikey", BuildConfig.HUB_API_KEY);
                int code = c.getResponseCode();
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                String body = read(c.getInputStream());
                JSONObject obj = new JSONObject(body);
                JSONArray arr = obj.optJSONArray("items");
                if (arr == null && obj.has("content")) arr = obj.optJSONArray("content");
                if (arr == null) arr = new JSONArray();
                items.clear();
                for (int i = 0; i < arr.length(); i++) items.add(arr.getJSONObject(i));
                runOnUiThread(() -> {
                    status.setText(items.size() + " items zinapatikana");
                    renderItems("");
                });
                c.disconnect();
            } catch (Exception e) {
                runOnUiThread(() -> status.setText("Maudhui hayajapakiwa. Backend ya ETUZA HUB inahitaji kuunganishwa."));
            }
        });
    }

    private void renderItems(String query) {
        if (list == null) return;
        list.removeAllViews();
        int shown = 0;
        for (JSONObject item : items) {
            String title = item.optString("title", "Untitled");
            String desc = item.optString("description", "");
            String hay = (title + " " + desc).toLowerCase();
            if (!hay.contains(query.toLowerCase())) continue;
            shown++;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(15), dp(13), dp(15), dp(13));
            card.setBackgroundColor(panel);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.bottomMargin = dp(10);
            list.addView(card, cp);

            String coverUrl = item.optString("coverUrl", "");
            if (!coverUrl.isEmpty() && coverUrl.startsWith("https://")) {
                ImageView cover = new ImageView(this);
                cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                LinearLayout.LayoutParams coverParams = new LinearLayout.LayoutParams(-1, dp(165));
                coverParams.bottomMargin = dp(10);
                card.addView(cover, 0, coverParams);
                loadCover(coverUrl, cover);
            }

            TextView name = new TextView(this);
            name.setText(title);
            name.setTextColor(white);
            name.setTextSize(17);
            name.setTypeface(null, 1);
            card.addView(name);

            TextView detail = new TextView(this);
            detail.setText(desc.isEmpty() ? item.optString("type", "Content") : desc);
            detail.setTextColor(muted);
            detail.setTextSize(13);
            detail.setPadding(0, dp(5), 0, dp(12));
            card.addView(detail);

            Button play = new Button(this);
            String itemType = item.optString("type", "");
            play.setText(itemType.equalsIgnoreCase("file") ? "PAKUA"
                : itemType.equalsIgnoreCase("image") ? "TAZAMA PICHA" : "CHEZA VIDEO");
            play.setTextColor(white);
            play.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));
            card.addView(play);
            play.setOnClickListener(v -> askForCode(item));
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText(items.isEmpty() ? "Karibu ETUZA HUB. Maudhui yataonekana yakishapakiwa na admin." : "Hakuna kilichopatikana.");
            empty.setTextColor(muted);
            empty.setPadding(dp(4), dp(18), dp(4), dp(18));
            list.addView(empty);
        }
    }

    private void askForCode(JSONObject item) {
        String savedToken = SecureTokenStore.get(this);
        if (savedToken != null && !savedToken.isEmpty()) {
            verifyAccess(item, "", savedToken);
            return;
        }
        showCodeDialog(item, "Weka access code ili kuendelea.");
    }

    private void showCodeDialog(JSONObject item, String message) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("Weka access code");
        new AlertDialog.Builder(this)
            .setTitle("Access Code")
            .setMessage(message)
            .setView(input)
            .setNegativeButton("Ghairi", null)
            .setPositiveButton("Thibitisha", (d, w) -> verifyCode(item, input.getText().toString().trim()))
            .show();
    }

    private void verifyCode(JSONObject item, String code) {
        if (code.isEmpty()) { toast("Tafadhali weka access code."); return; }
        verifyAccess(item, code, null);
    }

    private void verifyAccess(JSONObject item, String code, String savedToken) {
        status.setText("Inathibitisha access...");
        io.execute(() -> {
            HttpURLConnection c = null;
            try {
                String base = BuildConfig.HUB_API_BASE_URL;
                c = (HttpURLConnection) new URL(base + "/verify").openConnection();
                c.setRequestMethod("POST");
                c.setConnectTimeout(12000);
                c.setReadTimeout(15000);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("Accept", "application/json");
                c.setRequestProperty("apikey", BuildConfig.HUB_API_KEY);
                JSONObject payload = new JSONObject();
                payload.put("contentId", item.optString("id"));
                payload.put("deviceId", deviceId);
                if (savedToken != null) payload.put("deviceToken", savedToken);
                else payload.put("code", code);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }
                int response = c.getResponseCode();
                String body = read(response >= 200 && response < 300 ? c.getInputStream() : c.getErrorStream());
                JSONObject result = new JSONObject(body);
                boolean ok = response >= 200 && response < 300 && result.optBoolean("valid", false);
                boolean needsCode = result.optBoolean("needsCode", false);
                runOnUiThread(() -> {
                    if (ok) {
                        String token = result.optString("deviceToken", "");
                        if (!token.isEmpty()) SecureTokenStore.save(this, token);
                        String remaining = result.optString("remainingText", "");
                        status.setText(remaining.isEmpty() ? "Access imethibitishwa" : "Access: " + remaining + " imebaki");
                        if (savedToken == null && !remaining.isEmpty()) toast("Access imeruhusiwa. Muda uliobaki: " + remaining);
                        performAction(item, result);
                    } else if (savedToken != null && needsCode) {
                        SecureTokenStore.clear(this);
                        status.setText("Access code inahitajika");
                        showCodeDialog(item, result.optString("message", "Muda wa access umeisha. Weka code mpya."));
                    } else {
                        status.setText("Access code haijakubaliwa");
                        toast(result.optString("message", "Access code haijakubaliwa."));
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    status.setText("Imeshindikana kuthibitisha access.");
                    toast("Huduma ya access code haipatikani kwa sasa.");
                });
            } finally { if (c != null) c.disconnect(); }
        });
    }

    private void performAction(JSONObject item, JSONObject authorization) {
        String type = item.optString("type", "");
        String telegramPostUrl = authorization.optString("telegramPostUrl", "");
        String imageUrl = authorization.optString("imageUrl", "");
        String download = authorization.optString("downloadUrl", "");
        String stream = authorization.optString("streamUrl", "");

        if ("image".equalsIgnoreCase(type) && !imageUrl.isEmpty()) {
            showImageInApp(item.optString("title", "ETUZA HUB image"), imageUrl);
        } else if ("movie".equalsIgnoreCase(type) && !stream.isEmpty()) {
            playVideoInApp(item.optString("title", "ETUZA HUB video"), stream);
        } else if ("file".equalsIgnoreCase(type) && !download.isEmpty()) {
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(download));
            req.setTitle(item.optString("title", "ETUZA HUB download"));
            req.setDescription("Inapakua kutoka ETUZA HUB");
            String mimeType = authorization.optString("mimeType", "");
            if (!mimeType.isEmpty()) req.setMimeType(mimeType);
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            String fileName = authorization.optString("fileName", "");
            if (fileName.isEmpty()) fileName = safeName(item.optString("title", "etuza-file"));
            else fileName = safeName(fileName);
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
            ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(req);
            toast("Download imeanza.");
        } else if (!telegramPostUrl.isEmpty()) {
            showTelegramEmbed(item.optString("title", "ETUZA HUB"), telegramPostUrl);
        } else {
            toast("Link ya media haijapatikana baada ya kuthibitisha access.");
        }
    }

    private void showTelegramEmbed(String title, String postUrl) {
        Uri uri = Uri.parse(postUrl);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase();
        String[] parts = uri.getPath() == null ? new String[0] : uri.getPath().split("/");
        String channel = parts.length >= 3 ? parts[1] : "";
        String messageId = parts.length >= 3 ? parts[2] : "";
        if (!(host.equals("t.me") || host.equals("www.t.me") || host.equals("telegram.me"))
                || !channel.matches("[A-Za-z0-9_]+") || !messageId.matches("[0-9]+")) {
            toast("Hii link si public Telegram post inayoweza ku-embed.");
            return;
        }

        Dialog dialog = new Dialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        root.setPadding(dp(10), dp(10), dp(10), dp(10));

        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(white);
        heading.setTextSize(16);
        heading.setTypeface(null, 1);
        heading.setPadding(dp(4), dp(4), dp(4), dp(8));
        root.addView(heading);

        WebView web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setBackgroundColor(bg);
        web.setWebViewClient(new WebViewClient());
        web.setDownloadListener((downloadUrl, userAgent, contentDisposition, mimeType, contentLength) -> {
            if (downloadUrl == null || !downloadUrl.startsWith("https://")) {
                toast("Telegram download link si salama.");
                return;
            }
            try {
                DownloadManager.Request request = new DownloadManager.Request(Uri.parse(downloadUrl));
                request.setTitle(itemTitleForDownload(title));
                request.setDescription("Inapakua kutoka Telegram kwa internet ya simu yako");
                request.setMimeType(mimeType);
                request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                String name = android.webkit.URLUtil.guessFileName(downloadUrl, contentDisposition, mimeType);
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName(name));
                String cookie = android.webkit.CookieManager.getInstance().getCookie(downloadUrl);
                if (cookie != null && !cookie.isEmpty()) request.addRequestHeader("Cookie", cookie);
                ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(request);
                toast("Download ya Telegram imeanza.");
            } catch (Exception e) {
                toast("Imeshindikana kuanzisha download ya Telegram.");
            }
        });
        String post = channel + "/" + messageId;
        String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width, initial-scale=1.0'>" +
            "<style>body{margin:0;padding:8px;background:#0a0e18;color:#fff;font-family:Arial,sans-serif}" +
            ".telegram-post{max-width:100%;margin:0 auto}</style></head><body>" +
            "<script async src='https://telegram.org/js/telegram-widget.js?22' " +
            "data-telegram-post='" + post + "' data-width='100%' data-userpic='false' data-dark='1'></script>" +
            "</body></html>";
        web.loadDataWithBaseURL("https://telegram.org/", html, "text/html", "UTF-8", null);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));

        Button open = new Button(this);
        open.setText("FUNGUA TELEGRAM POST");
        open.setTextColor(white);
        open.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));
        open.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(postUrl))); }
            catch (Exception e) { toast("Imeshindikana kufungua Telegram post."); }
        });
        root.addView(open);

        dialog.setContentView(root);
        dialog.setOnDismissListener(d -> web.destroy());
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.black);
            dialog.getWindow().setLayout(-1, dp(560));
        }
    }

    private void playVideoInApp(String title, String url) {
        if (url == null || !url.startsWith("https://")) {
            toast("Video link si salama au haipo.");
            return;
        }
        Dialog dialog = new Dialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(12));
        root.setBackgroundColor(Color.BLACK);

        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(white);
        heading.setTextSize(16);
        heading.setPadding(0, 0, 0, dp(10));
        root.addView(heading);

        VideoView video = new VideoView(this);
        root.addView(video, new LinearLayout.LayoutParams(-1, dp(230)));
        dialog.setContentView(root);
        dialog.setOnDismissListener(d -> video.stopPlayback());
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.black);
            dialog.getWindow().setLayout(-1, -2);
        }

        MediaController controls = new MediaController(this);
        controls.setAnchorView(video);
        video.setMediaController(controls);
        video.setVideoURI(Uri.parse(url));
        video.setOnPreparedListener(player -> {
            player.setOnVideoSizeChangedListener((mp, width, height) -> controls.setAnchorView(video));
            video.start();
        });
        video.setOnErrorListener((player, what, extra) -> {
            toast("Video imeshindwa kucheza. Jaribu tena au hakikisha format inasaidiwa.");
            dialog.dismiss();
            return true;
        });
    }

    private void showImageInApp(String title, String url) {
        if (url == null || !url.startsWith("https://")) {
            toast("Picha link si salama au haipo.");
            return;
        }
        Dialog dialog = new Dialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(12));
        root.setBackgroundColor(bg);

        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(white);
        heading.setTextSize(16);
        heading.setPadding(0, 0, 0, dp(10));
        root.addView(heading);

        ProgressBar progress = new ProgressBar(this);
        root.addView(progress, new LinearLayout.LayoutParams(-2, dp(48)));

        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setAdjustViewBounds(true);
        image.setMinimumHeight(dp(220));
        root.addView(image, new LinearLayout.LayoutParams(-1, dp(380)));

        dialog.setContentView(root);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.black);
            dialog.getWindow().setLayout(-1, -2);
        }

        io.execute(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty("Accept", "image/*");
                Bitmap bitmap = BitmapFactory.decodeStream(connection.getInputStream());
                if (bitmap == null) throw new IOException("Invalid image");
                runOnUiThread(() -> {
                    if (!isFinishing()) {
                        progress.setVisibility(View.GONE);
                        image.setImageBitmap(bitmap);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!isFinishing()) {
                        dialog.dismiss();
                        toast("Imeshindikana kupakia picha.");
                    }
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private String itemTitleForDownload(String title) {
        return title == null || title.trim().isEmpty() ? "ETUZA HUB Telegram download" : title.trim();
    }

    private void loadCover(String url, ImageView target) {
        io.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                Bitmap bitmap = BitmapFactory.decodeStream(c.getInputStream());
                runOnUiThread(() -> target.setImageBitmap(bitmap));
            } catch (Exception ignored) {
            } finally { if (c != null) c.disconnect(); }
        });
    }

    private String safeName(String s) { return s.replaceAll("[^a-zA-Z0-9._-]", "_"); }
    private String read(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[4096]; int n;
        while ((n = in.read(b)) != -1) out.write(b, 0, n);
        in.close();
        return out.toString("UTF-8");
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
    private int dp(int n) { return (int)(n * getResources().getDisplayMetrics().density + 0.5f); }
    @Override protected void onDestroy() { super.onDestroy(); io.shutdown(); }
}
