package com.etuza.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.database.Cursor;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.common.MediaMetadata;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import android.content.ComponentName;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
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
import java.util.concurrent.TimeUnit;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

public class MainActivity extends Activity {
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler playerHandler = new Handler(Looper.getMainLooper());
    private final Handler downloadHandler = new Handler(Looper.getMainLooper());
    private static final String OFFLINE_DOWNLOADS_KEY = "offline_movie_downloads";
    private static final String UPDATE_DOWNLOAD_ID_KEY = "app_update_download_id";
    private static final String UPDATE_VERSION_KEY = "app_update_version";
    private static final String UPDATE_FALLBACK_URL_KEY = "app_update_fallback_url";
    private AlertDialog updateProgressDialog;
    private ProgressBar updateProgressBar;
    private TextView updateProgressText;
    private final Runnable updateProgressPoll = new Runnable() {
        @Override public void run() {
            refreshUpdateDownloadProgress();
        }
    };
    private static final int REQUEST_STORAGE_PERMISSION = 7201;
    private PendingMovieDownload pendingMovieDownload;
    private final ArrayList<JSONObject> items = new ArrayList<>();
    private LinearLayout list;
    private TextView status;
    private EditText search;
    private LinearLayout categoryBar;
    private LinearLayout bannerRow;
    private HorizontalScrollView bannerScroll;
    private LinearLayout bannerDots;
    private int bannerPosition = 0;
    private final Handler bannerHandler = new Handler(Looper.getMainLooper());
    private final Runnable bannerAutoSlide = new Runnable() {
        @Override public void run() {
            if (isFinishing() || bannerScroll == null || bannerRow == null || bannerRow.getChildCount() < 2) return;
            bannerPosition = (bannerPosition + 1) % bannerRow.getChildCount();
            bannerScroll.smoothScrollTo(dp(320) * bannerPosition, 0);
            updateBannerDots();
            bannerHandler.postDelayed(this, 5000L);
        }
    };
    private LinearLayout appRoot;
    private ScrollView homeScroll;
    private String selectedCategory = "all";
    private String deviceId;
    private View notificationDot;
    private final Runnable movieReplyPoll = new Runnable() {
        @Override public void run() {
            if (deviceId != null && !isFinishing()) {
                io.execute(() -> {
                    MovieRequestNotifier.checkAndNotify(MainActivity.this, deviceId);
                    runOnUiThread(() -> refreshMovieNotificationBadge());
                });
                downloadHandler.postDelayed(this, 60000L);
            }
        }
    };

    private int bg = Color.rgb(5, 19, 13);
    private int panel = Color.rgb(9, 33, 23);
    private int accent = Color.rgb(46, 209, 122);
    private int white = Color.rgb(240, 250, 242);
    private int muted = Color.rgb(148, 178, 161);

    private static final class PendingMovieDownload {
        final String url;
        final String title;
        final String mimeType;
        final String requestedFileName;
        final String contentId;

        PendingMovieDownload(String url, String title, String mimeType, String requestedFileName, String contentId) {
            this.url = url;
            this.title = title;
            this.mimeType = mimeType;
            this.requestedFileName = requestedFileName;
            this.contentId = contentId;
        }
    }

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
        checkForAppUpdate(false);
        requestMovieNotificationPermission();
        scheduleMovieReplyWorker();
    }

    private void buildHome() {
        appRoot = new LinearLayout(this);
        appRoot.setOrientation(LinearLayout.VERTICAL);
        appRoot.setBackgroundColor(bg);

        homeScroll = new ScrollView(this);
        homeScroll.setFillViewport(true);
        homeScroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(18), dp(20), dp(20));
        homeScroll.addView(content);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setOrientation(LinearLayout.HORIZONTAL);
        content.addView(top, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout brandBlock = new LinearLayout(this);
        brandBlock.setOrientation(LinearLayout.VERTICAL);
        top.addView(brandBlock, new LinearLayout.LayoutParams(0, -2, 1));
        TextView brand = new TextView(this);
        android.text.SpannableString logo = new android.text.SpannableString("ETUZA HUB");
        logo.setSpan(new android.text.style.ForegroundColorSpan(Color.rgb(158,245,194)), 0, 5, 0);
        logo.setSpan(new android.text.style.ForegroundColorSpan(accent), 6, 9, 0);
        brand.setText(logo);
        brand.setTextSize(25);
        brand.setLetterSpacing(0.04f);
        brand.setTypeface(null, 1);
        brandBlock.addView(brand);
        TextView sub = new TextView(this);
        sub.setText("DISCOVER YOUR NEXT FAVOURITE");
        sub.setTextColor(muted);
        sub.setTextSize(10);
        sub.setLetterSpacing(0.10f);
        LinearLayout.LayoutParams subP = new LinearLayout.LayoutParams(-2, -2);
        subP.topMargin = dp(3);
        brandBlock.addView(sub, subP);

        TextView refresh = navIcon("↻", 24);
        top.addView(refresh, new LinearLayout.LayoutParams(dp(42), dp(42)));
        refresh.setOnClickListener(v -> loadCatalog());
        FrameLayout bellContainer = new FrameLayout(this);
        LinearLayout.LayoutParams bellP = new LinearLayout.LayoutParams(dp(42), dp(42));
        bellP.leftMargin = dp(8);
        top.addView(bellContainer, bellP);
        TextView bellButton = navIcon("🔔", 18);
        bellContainer.addView(bellButton, new FrameLayout.LayoutParams(-1, -1));
        notificationDot = new View(this);
        notificationDot.setBackground(roundBg(Color.rgb(255, 74, 92), 8));
        FrameLayout.LayoutParams dotP = new FrameLayout.LayoutParams(dp(9), dp(9), Gravity.TOP | Gravity.RIGHT);
        dotP.topMargin = dp(5);
        dotP.rightMargin = dp(5);
        bellContainer.addView(notificationDot, dotP);
        notificationDot.setVisibility(View.GONE);
        bellButton.setOnClickListener(v -> showMovieRepliesDialog());

        TextView profileButton = navIcon("◉", 21);
        LinearLayout.LayoutParams profileP = new LinearLayout.LayoutParams(dp(42), dp(42));
        profileP.leftMargin = dp(8);
        top.addView(profileButton, profileP);
        profileButton.setOnClickListener(v -> showProfileDialog());

        TextView welcome = new TextView(this);
        welcome.setText("Gundua unachokipenda");
        welcome.setTextColor(white);
        welcome.setTextSize(22);
        welcome.setTypeface(null, 1);
        LinearLayout.LayoutParams welcomeP = new LinearLayout.LayoutParams(-1, -2);
        welcomeP.topMargin = dp(20);
        content.addView(welcome, welcomeP);

        search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("⌕  Search movies, games, series…");
        search.setHintTextColor(muted);
        search.setTextColor(white);
        search.setTextSize(13);
        search.setPadding(dp(15), 0, dp(15), 0);
        search.setBackground(roundBg(panel, 14));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(46));
        sp.topMargin = dp(14);
        content.addView(search, sp);

        bannerScroll = new HorizontalScrollView(this);
        bannerScroll.setHorizontalScrollBarEnabled(false);
        bannerScroll.setClipToPadding(false);
        bannerRow = new LinearLayout(this);
        bannerRow.setOrientation(LinearLayout.HORIZONTAL);
        bannerScroll.addView(bannerRow);
        LinearLayout.LayoutParams bannerP = new LinearLayout.LayoutParams(-1, dp(220));
        bannerP.topMargin = dp(14);
        content.addView(bannerScroll, bannerP);
        bannerDots = new LinearLayout(this);
        bannerDots.setOrientation(LinearLayout.HORIZONTAL);
        bannerDots.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams bannerDotsP = new LinearLayout.LayoutParams(-1, dp(18));
        content.addView(bannerDots, bannerDotsP);
        bannerScroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (bannerRow != null && bannerRow.getChildCount() > 0) {
                bannerPosition = Math.max(0, Math.min(bannerRow.getChildCount() - 1, Math.round((float) scrollX / dp(320))));
                updateBannerDots();
            }
        });
        bannerScroll.setOnTouchListener((v, event) -> {
            if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) bannerHandler.removeCallbacks(bannerAutoSlide);
            else if (event.getAction() == android.view.MotionEvent.ACTION_UP || event.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                bannerHandler.removeCallbacks(bannerAutoSlide);
                bannerHandler.postDelayed(bannerAutoSlide, 6500L);
            }
            return false;
        });

        TextView categoriesTitle = sectionHeading("Browse categories");
        LinearLayout.LayoutParams ct = new LinearLayout.LayoutParams(-1, -2);
        ct.topMargin = dp(22);
        content.addView(categoriesTitle, ct);
        HorizontalScrollView categoryScroll = new HorizontalScrollView(this);
        categoryScroll.setHorizontalScrollBarEnabled(false);
        categoryBar = new LinearLayout(this);
        categoryBar.setOrientation(LinearLayout.HORIZONTAL);
        categoryScroll.addView(categoryBar);
        LinearLayout.LayoutParams catP = new LinearLayout.LayoutParams(-1, dp(42));
        catP.topMargin = dp(8);
        content.addView(categoryScroll, catP);
        addCategory("All", "all");
        addCategory("Movies", "movie");
        addCategory("Tanzania", "tanzania_movie");
        addCategory("Other Movies", "other_movie");
        addCategory("TV Series", "tv_series");
        addCategory("Android Games", "android_game");
        addCategory("PC Games", "pc_game");
        addCategory("Files", "file");

        TextView requestMovie = new TextView(this);
        requestMovie.setText("＋  OMBA MOVIE / FILAMU");
        requestMovie.setTextColor(Color.rgb(8, 13, 22));
        requestMovie.setTextSize(13);
        requestMovie.setTypeface(null, 1);
        requestMovie.setGravity(Gravity.CENTER);
        requestMovie.setBackground(roundBg(accent, 14));
        LinearLayout.LayoutParams requestMovieP = new LinearLayout.LayoutParams(-1, dp(46));
        requestMovieP.topMargin = dp(14);
        content.addView(requestMovie, requestMovieP);
        requestMovie.setOnClickListener(v -> showMovieRequestDialog());

        status = new TextView(this);
        status.setText("Inaunganisha na ETUZA HUB...");
        status.setTextColor(muted);
        status.setTextSize(11);
        LinearLayout.LayoutParams statusP = new LinearLayout.LayoutParams(-1, -2);
        statusP.topMargin = dp(12);
        content.addView(status, statusP);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listP = new LinearLayout.LayoutParams(-1, -2);
        listP.topMargin = dp(8);
        content.addView(list, listP);

        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            public void onTextChanged(CharSequence s, int st, int before, int count) { renderItems(s.toString()); }
            public void afterTextChanged(android.text.Editable e) {}
        });

        appRoot.addView(homeScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bottomNavigation = buildBottomNavigation();
        appRoot.addView(bottomNavigation, new LinearLayout.LayoutParams(-1, dp(76)));
        setContentView(appRoot);
    }

    private TextView navIcon(String symbol, int size) {
        TextView view = new TextView(this);
        view.setText(symbol);
        view.setTextColor(white);
        view.setTextSize(size);
        view.setGravity(Gravity.CENTER);
        view.setBackground(roundBg(panel, 14));
        return view;
    }

    private TextView sectionHeading(String value) {
        TextView heading = new TextView(this);
        heading.setText(value);
        heading.setTextColor(white);
        heading.setTextSize(17);
        heading.setTypeface(null, 1);
        return heading;
    }

    private LinearLayout buildBottomNavigation() {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setBackgroundColor(Color.BLACK);
        nav.setElevation(dp(10));
        nav.setOnApplyWindowInsetsListener((view, insets) -> {
            int bottomInset = insets.getSystemWindowInsetBottom();
            view.setPadding(0, dp(6), 0, bottomInset);
            ViewGroup.LayoutParams params = view.getLayoutParams();
            if (params != null) {
                params.height = dp(76) + bottomInset;
                view.setLayoutParams(params);
            }
            return insets;
        });
        String[] icons = {"⌂", "⌕", "↓", "◉"};
        String[] labels = {"Home", "Search", "Downloads", "Profile"};
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
            TextView icon = new TextView(this);
            icon.setText(icons[i]);
            icon.setTextColor(i == 0 ? accent : muted);
            icon.setTextSize(25);
            icon.setTypeface(null, android.graphics.Typeface.BOLD);
            icon.setGravity(Gravity.CENTER);
            item.addView(icon);
            TextView label = new TextView(this);
            label.setText(labels[i]);
            label.setTextColor(i == 0 ? Color.rgb(158,245,194) : muted);
            label.setTextSize(11);
            label.setTypeface(null, android.graphics.Typeface.BOLD);
            label.setPadding(0, dp(2), 0, 0);
            label.setGravity(Gravity.CENTER);
            item.addView(label);
            item.setOnClickListener(v -> {
                if (index == 0) {
                    selectedCategory = "all";
                    renderItems(search == null ? "" : search.getText().toString());
                    homeScroll.smoothScrollTo(0, 0);
                } else if (index == 1) {
                    homeScroll.smoothScrollTo(0, dp(280));
                    search.requestFocus();
                    ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE))
                        .showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                } else if (index == 2) {
                    showOfflineDownloadsDialog();
                } else {
                    showProfileDialog();
                }
            });
        }
        return nav;
    }

    private synchronized void addLog(String level, String message) {
        try {
            android.content.SharedPreferences prefs = getPreferences(MODE_PRIVATE);
            JSONArray logs = new JSONArray(prefs.getString("app_logs", "[]"));
            JSONObject entry = new JSONObject();
            entry.put("time", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(new java.util.Date()));
            entry.put("level", level);
            entry.put("message", message);
            logs.put(entry);
            JSONArray trimmed = new JSONArray();
            int start = Math.max(0, logs.length() - 150);
            for (int i = start; i < logs.length(); i++) trimmed.put(logs.getJSONObject(i));
            prefs.edit().putString("app_logs", trimmed.toString()).apply();
        } catch (Exception ignored) { }
    }


    // Checks the public GitHub latest-release endpoint. APK downloads themselves are
    // delegated to Android DownloadManager so they survive Activity/process shutdown.
    private void checkForAppUpdate(boolean manual) {
        io.execute(() -> {
            HttpURLConnection connection = null;
            try {
                URL endpoint = new URL("https://api.github.com/repos/erickturwa0-netizen/etuza-hub-android/releases/latest");
                connection = (HttpURLConnection) endpoint.openConnection();
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(15000);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "ETUZA-HUB-Android");
                int response = connection.getResponseCode();
                if (response < 200 || response >= 300) throw new IOException("GitHub HTTP " + response);
                JSONObject release = new JSONObject(read(connection.getInputStream()));
                String tag = release.optString("tag_name", "").trim();
                String version = tag.startsWith("v") ? tag.substring(1) : tag;
                if (version.isEmpty() || compareAppVersions(version, BuildConfig.VERSION_NAME) <= 0) {
                    runOnUiThread(() -> {
                        if (manual && !isFinishing()) toast("ETUZA HUB tayari iko kwenye toleo jipya.");
                    });
                    return;
                }
                JSONArray assets = release.optJSONArray("assets");
                String apkUrl = "";
                String deltaUrl = "";
                String expectedApkSha256 = "";
                String deltaName = "app-release-from-v" + BuildConfig.VERSION_NAME + ".etp";
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject asset = assets.optJSONObject(i);
                        if (asset == null) continue;
                        String assetName = asset.optString("name", "");
                        if ("app-release.apk".equalsIgnoreCase(assetName)) {
                            apkUrl = asset.optString("browser_download_url", "");
                            expectedApkSha256 = asset.optString("digest", "").replace("sha256:", "");
                        } else if (deltaName.equalsIgnoreCase(assetName)) {
                            deltaUrl = asset.optString("browser_download_url", "");
                        }
                    }
                }
                if (!apkUrl.startsWith("https://")) throw new IOException("APK asset haipo kwenye release " + tag);
                if (!deltaUrl.startsWith("https://")) deltaUrl = "";
                String notes = release.optString("body", "").trim();
                if (notes.isEmpty()) notes = "Maboresho ya utendaji, marekebisho ya hitilafu na masasisho ya ETUZA HUB.";
                final String finalVersion = version;
                final String finalNotes = notes;
                final String finalApkUrl = apkUrl;
                final String finalDeltaUrl = deltaUrl;
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) showAppUpdateDialog(finalVersion, finalNotes, finalApkUrl, finalDeltaUrl);
                });
            } catch (Exception e) {
                addLog("WARNING", "Update check imeshindwa: " + e.getClass().getSimpleName());
                if (manual) runOnUiThread(() -> {
                    if (!isFinishing()) toast("Imeshindikana kuangalia update. Jaribu tena ukiwa na internet.");
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private int compareAppVersions(String latest, String current) {
        String[] a = latest.replaceFirst("^[vV]", "").split("[.-]");
        String[] b = current.replaceFirst("^[vV]", "").split("[.-]");
        int count = Math.max(a.length, b.length);
        for (int i = 0; i < count; i++) {
            int av = 0, bv = 0;
            try { if (i < a.length) av = Integer.parseInt(a[i].replaceAll("[^0-9].*$", "")); } catch (Exception ignored) { }
            try { if (i < b.length) bv = Integer.parseInt(b[i].replaceAll("[^0-9].*$", "")); } catch (Exception ignored) { }
            if (av != bv) return Integer.compare(av, bv);
        }
        return 0;
    }

    private void showAppUpdateDialog(String version, String notes, String apkUrl, String deltaUrl) {
        long activeId = getPreferences(MODE_PRIVATE).getLong(UPDATE_DOWNLOAD_ID_KEY, -1L);
        if (activeId > 0L) {
            showSavedUpdateProgress(activeId);
            return;
        }
        String message = "UPDATE INAHITAJIKA\nToleo jipya: v" + version + "\nToleo lako: v" + BuildConfig.VERSION_NAME +
            "\n\nMAELEZO YA UPDATE\n" + notes +
            "\n\nLazima usasishe ETUZA HUB kabla ya kuendelea. Download itaanza baada ya kubonyeza UPDATE.";
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("ETUZA HUB • UPDATE MUHIMU")
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton(deltaUrl.isEmpty() ? "UPDATE FULL APK" : "UPDATE (DELTA PATCH)",
                (d, which) -> startAppUpdateDownload(version, deltaUrl.isEmpty() ? apkUrl : deltaUrl, apkUrl))
            .create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
    }

    private void startAppUpdateDownload(String version, String apkUrl, String fallbackUrl) {
        try {
            if (!apkUrl.startsWith("https://")) throw new IOException("APK URL si salama");
            DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (manager == null) throw new IOException("DownloadManager haipatikani");
            boolean isDelta = apkUrl.toLowerCase(java.util.Locale.ROOT).endsWith(".etp");
            String fileName = "etuza-hub-update-" + safeName(version) + (isDelta ? ".etp" : ".apk");
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(apkUrl));
            request.setTitle("ETUZA HUB v" + version);
            request.setDescription("Inapakua update ya ETUZA HUB. Itaendelea background.");
            request.setMimeType(isDelta ? "application/octet-stream" : "application/vnd.android.package-archive");
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI | DownloadManager.Request.NETWORK_MOBILE);
            request.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, fileName);
            long id = manager.enqueue(request);
            getPreferences(MODE_PRIVATE).edit()
                .putLong(UPDATE_DOWNLOAD_ID_KEY, id)
                .putString(UPDATE_VERSION_KEY, version)
                .putString(UPDATE_FALLBACK_URL_KEY, fallbackUrl == null ? "" : fallbackUrl)
                .apply();
            addLog("INFO", "APK update download imeanzishwa: v" + version + "; id=" + id);
            showSavedUpdateProgress(id);
        } catch (Exception e) {
            addLog("ERROR", "APK update download haikuanza: " + e.getClass().getSimpleName());
            toast("Imeshindikana kuanzisha update. Jaribu tena.");
        }
    }

    private void showSavedUpdateProgress(long downloadId) {
        if (isFinishing() || isDestroyed()) return;
        if (updateProgressDialog != null && updateProgressDialog.isShowing()) {
            refreshUpdateDownloadProgress();
            return;
        }
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(8));
        TextView heading = new TextView(this);
        String version = getPreferences(MODE_PRIVATE).getString(UPDATE_VERSION_KEY, "");
        heading.setText("ETUZA HUB v" + version);
        heading.setTextColor(white);
        heading.setTextSize(16);
        heading.setTypeface(null, 1);
        content.addView(heading);
        updateProgressText = new TextView(this);
        updateProgressText.setText("Inaandaa download...");
        updateProgressText.setTextColor(muted);
        updateProgressText.setPadding(0, dp(12), 0, dp(8));
        content.addView(updateProgressText);
        updateProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        updateProgressBar.setMax(100);
        updateProgressBar.setProgress(0);
        content.addView(updateProgressBar, new LinearLayout.LayoutParams(-1, dp(8)));
        updateProgressDialog = new AlertDialog.Builder(this)
            .setTitle("Inapakua Update")
            .setView(content)
            .setPositiveButton("SAKINISHA", (d, w) -> installDownloadedUpdate(downloadId))
            .create();
        updateProgressDialog.setCancelable(false);
        updateProgressDialog.setCanceledOnTouchOutside(false);
        updateProgressDialog.setOnDismissListener(d -> {
            downloadHandler.removeCallbacks(updateProgressPoll);
            updateProgressDialog = null;
            updateProgressBar = null;
            updateProgressText = null;
        });
        updateProgressDialog.show();
        updateProgressDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        refreshUpdateDownloadProgress();
    }

    private void refreshUpdateDownloadProgress() {
        if (updateProgressDialog == null || !updateProgressDialog.isShowing()) return;
        long id = getPreferences(MODE_PRIVATE).getLong(UPDATE_DOWNLOAD_ID_KEY, -1L);
        if (id <= 0L) return;
        DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        Cursor cursor = null;
        try {
            cursor = manager.query(new DownloadManager.Query().setFilterById(id));
            if (cursor == null || !cursor.moveToFirst()) {
                updateProgressText.setText("Download haipatikani. Angalia notification za simu.");
                return;
            }
            int statusColumn = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS);
            int statusValue = cursor.getInt(statusColumn);
            long total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            long downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            if (statusValue == DownloadManager.STATUS_SUCCESSFUL) {
                updateProgressBar.setProgress(100);
                updateProgressText.setText("100% • Download imekamilika. Bonyeza SAKINISHA kuendelea.");
                updateProgressDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                downloadHandler.removeCallbacks(updateProgressPoll);
                return;
            }
            if (statusValue == DownloadManager.STATUS_FAILED) {
                int reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                updateProgressText.setText("Download imeshindwa (code " + reason + "). Unaweza kujaribu tena.");
                updateProgressDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                downloadHandler.removeCallbacks(updateProgressPoll);
                getPreferences(MODE_PRIVATE).edit().remove(UPDATE_DOWNLOAD_ID_KEY).remove(UPDATE_VERSION_KEY).apply();
                return;
            }
            if (total > 0L) {
                int percent = (int) Math.min(100L, (downloaded * 100L) / total);
                updateProgressBar.setProgress(percent);
                updateProgressText.setText(percent + "% • " + android.text.format.Formatter.formatShortFileSize(this, downloaded) +
                    " / " + android.text.format.Formatter.formatShortFileSize(this, total));
            } else {
                updateProgressText.setText("Inapakua... " + android.text.format.Formatter.formatShortFileSize(this, downloaded));
            }
            if (statusValue == DownloadManager.STATUS_PAUSED) {
                updateProgressText.setText(updateProgressText.getText() + "\nImesimama kwa muda; Android itajaribu kuendelea.");
            }
            updateProgressDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            downloadHandler.removeCallbacks(updateProgressPoll);
            downloadHandler.postDelayed(updateProgressPoll, 700L);
        } catch (Exception e) {
            updateProgressText.setText("Inasoma maendeleo ya download...");
            downloadHandler.removeCallbacks(updateProgressPoll);
            downloadHandler.postDelayed(updateProgressPoll, 1200L);
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private void installDownloadedUpdate(long downloadId) {
        try {
            DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            Uri apkUri = manager.getUriForDownloadedFile(downloadId);
            if (apkUri == null) {
                toast("Update haijakamilika kupakuliwa bado.");
                return;
            }
            String savedVersion = getPreferences(MODE_PRIVATE).getString(UPDATE_VERSION_KEY, "");
            String savedName = "etuza-hub-update-" + safeName(savedVersion) + ".etp";
            File deltaFile = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), savedName);
            if (deltaFile.exists()) {
                File patchedApk = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "etuza-hub-patched-" + safeName(savedVersion) + ".apk");
                applyDeltaPatchWithProgress(deltaFile, patchedApk);
                return;
            }
            if (android.os.Build.VERSION.SDK_INT >= 26 &&
                    !getPackageManager().canRequestPackageInstalls()) {
                toast("Ruhusu ETUZA HUB kusakinisha update kwenye ukurasa unaofunguka.");
                Intent permission = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()));
                startActivity(permission);
                return;
            }
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(apkUri, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(install);
        } catch (Exception e) {
            String fallback = getPreferences(MODE_PRIVATE).getString(UPDATE_FALLBACK_URL_KEY, "");
            String version = getPreferences(MODE_PRIVATE).getString(UPDATE_VERSION_KEY, "");
            if (fallback.startsWith("https://") && !version.isEmpty()) {
                getPreferences(MODE_PRIVATE).edit().remove(UPDATE_DOWNLOAD_ID_KEY).apply();
                toast("Patch haikufaa. Inahamia kupakua APK kamili...");
                startAppUpdateDownload(version, fallback, "");
            } else {
                addLog("ERROR", "APK installer haikufunguka: " + e.getClass().getSimpleName());
                toast("Imeshindikana kufungua kisakinishi cha Android.");
            }
        }
    }

    private void applyDeltaPatchWithProgress(File deltaFile, File patchedApk) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(12));
        updateProgressText = new TextView(this);
        updateProgressText.setText("0% • Inaandaa Delta Patch...");
        updateProgressText.setTextColor(white);
        content.addView(updateProgressText);
        updateProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        updateProgressBar.setMax(100);
        updateProgressBar.setProgress(0);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(-1, dp(10));
        barParams.topMargin = dp(12);
        content.addView(updateProgressBar, barParams);
        updateProgressDialog = new AlertDialog.Builder(this)
            .setTitle("Inasakinisha Delta Patch")
            .setView(content)
            .create();
        updateProgressDialog.setCancelable(false);
        updateProgressDialog.setCanceledOnTouchOutside(false);
        updateProgressDialog.show();

        io.execute(() -> {
            try {
                DeltaUpdate.apply(getPackageCodePath(), deltaFile.getAbsolutePath(), patchedApk.getAbsolutePath(),
                    (written, total) -> runOnUiThread(() -> {
                        if (updateProgressBar == null || updateProgressText == null) return;
                        int percent = total > 0L ? (int)Math.min(100L, (written * 100L) / total) : 0;
                        updateProgressBar.setProgress(percent);
                        updateProgressText.setText(percent + "% • Inatengeneza APK (" +
                            android.text.format.Formatter.formatShortFileSize(this, written) +
                            (total > 0L ? " / " + android.text.format.Formatter.formatShortFileSize(this, total) : "") + ")");
                    }));
                runOnUiThread(() -> {
                    if (updateProgressBar != null) updateProgressBar.setProgress(100);
                    if (updateProgressText != null) updateProgressText.setText("100% • Patch imekamilika. Inafungua kisakinishi...");
                    if (updateProgressDialog != null && updateProgressDialog.isShowing()) updateProgressDialog.dismiss();
                    updateProgressDialog = null;
                    updateProgressBar = null;
                    updateProgressText = null;
                    installApkFile(patchedApk);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (updateProgressDialog != null && updateProgressDialog.isShowing()) updateProgressDialog.dismiss();
                    updateProgressDialog = null;
                    updateProgressBar = null;
                    updateProgressText = null;
                    String fallback = getPreferences(MODE_PRIVATE).getString(UPDATE_FALLBACK_URL_KEY, "");
                    String version = getPreferences(MODE_PRIVATE).getString(UPDATE_VERSION_KEY, "");
                    if (fallback.startsWith("https://") && !version.isEmpty()) {
                        getPreferences(MODE_PRIVATE).edit().remove(UPDATE_DOWNLOAD_ID_KEY).apply();
                        toast("Delta Patch imeshindwa. Inapakua APK kamili...");
                        startAppUpdateDownload(version, fallback, "");
                    } else {
                        toast("Patch imeshindwa. Tafadhali jaribu tena.");
                    }
                });
            }
        });
    }

    private void installApkFile(File apkFile) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                toast("Ruhusu ETUZA HUB kusakinisha update kwenye Settings.");
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
                return;
            }
            Uri uri = androidx.core.content.FileProvider.getUriForFile(this,
                getPackageName() + ".fileprovider", apkFile);
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(uri, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(install);
        } catch (Exception e) {
            addLog("ERROR", "Delta APK installer failed: " + e.getClass().getSimpleName());
            toast("Patch imekamilika lakini installer haikufunguka.");
        }
    }

    private void resumeAppUpdateUi() {
        android.content.SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        String targetVersion = prefs.getString(UPDATE_VERSION_KEY, "");
        if (!targetVersion.isEmpty() && compareAppVersions(BuildConfig.VERSION_NAME, targetVersion) >= 0) {
            prefs.edit().remove(UPDATE_DOWNLOAD_ID_KEY).remove(UPDATE_VERSION_KEY).apply();
            return;
        }
        long id = prefs.getLong(UPDATE_DOWNLOAD_ID_KEY, -1L);
        if (id <= 0L) return;
        showSavedUpdateProgress(id);
    }

    private void checkReleaseHistory() {
        io.execute(() -> {
            HttpURLConnection connection = null;
            try {
                URL endpoint = new URL("https://api.github.com/repos/erickturwa0-netizen/etuza-hub-android/releases?per_page=10");
                connection = (HttpURLConnection) endpoint.openConnection();
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(15000);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "ETUZA-HUB-Android");
                int code = connection.getResponseCode();
                if (code < 200 || code >= 300) throw new IOException("GitHub HTTP " + code);
                JSONArray releases = new JSONArray(read(connection.getInputStream()));
                StringBuilder details = new StringBuilder("Installed: v").append(BuildConfig.VERSION_NAME).append("\n\n");
                for (int i = 0; i < releases.length(); i++) {
                    JSONObject item = releases.optJSONObject(i);
                    if (item == null || item.optBoolean("draft") || item.optBoolean("prerelease")) continue;
                    details.append(item.optString("tag_name", "Release")).append(" • ")
                        .append(item.optString("published_at", "").replace("T", " ").replace("Z", " UTC")).append("\n")
                        .append(item.optString("name", "")).append("\n");
                    String body = item.optString("body", "").trim();
                    if (!body.isEmpty()) details.append(body).append("\n");
                    details.append("\n--------------------\n\n");
                }
                String result = details.toString();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    ScrollView scroll = new ScrollView(this);
                    TextView text = new TextView(this);
                    text.setText(result);
                    text.setTextColor(white);
                    text.setTextSize(13);
                    text.setPadding(dp(16), dp(12), dp(16), dp(12));
                    scroll.addView(text);
                    new AlertDialog.Builder(this).setTitle("ETUZA HUB • RELEASE HISTORY")
                        .setView(scroll).setPositiveButton("Funga", null)
                        .setNeutralButton("Fungua GitHub", (d, w) -> startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://github.com/erickturwa0-netizen/etuza-hub-android/releases")))).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("Imeshindikana kupata release history. Angalia internet."));
            } finally { if (connection != null) connection.disconnect(); }
        });
    }

    private void showProfileDialog() {
        String token = SecureTokenStore.get(this);
        String shortDevice = deviceId == null ? "Haijapatikana" :
            (deviceId.length() > 12 ? deviceId.substring(0, 8) + "…" + deviceId.substring(deviceId.length() - 4) : deviceId);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(8), dp(18), dp(8));
        TextView appName = new TextView(this);
        appName.setText("ETUZA HUB");
        appName.setTextColor(white);
        appName.setTextSize(20);
        appName.setTypeface(null, 1);
        box.addView(appName);
        TextView details = new TextView(this);
        details.setText("Toleo: v" + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")\n" +
            "Kifaa: " + shortDevice + "\n" +
            "Access: " + ((token != null && !token.isEmpty()) ? "Imethibitishwa" : "Haijawekwa"));
        details.setTextColor(muted);
        details.setTextSize(13);
        details.setPadding(0, dp(10), 0, dp(14));
        box.addView(details);

        Button checkUpdate = new Button(this);
        checkUpdate.setText("CHECK UPDATE");
        checkUpdate.setTextColor(white);
        checkUpdate.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));
        box.addView(checkUpdate, new LinearLayout.LayoutParams(-1, dp(48)));

        Button releases = new Button(this);
        releases.setText("RELEASE CHECK");
        releases.setTextColor(white);
        releases.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(45, 67, 57)));
        LinearLayout.LayoutParams releasesP = new LinearLayout.LayoutParams(-1, dp(48));
        releasesP.topMargin = dp(8);
        box.addView(releases, releasesP);

        Button logs = new Button(this);
        logs.setText("APP LOGS");
        logs.setTextColor(white);
        logs.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(45, 67, 57)));
        LinearLayout.LayoutParams logsP = new LinearLayout.LayoutParams(-1, dp(48));
        logsP.topMargin = dp(8);
        box.addView(logs, logsP);

        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Profile")
            .setView(box)
            .setPositiveButton("Funga", null)
            .create();
        checkUpdate.setOnClickListener(v -> { dialog.dismiss(); checkForAppUpdate(true); });
        releases.setOnClickListener(v -> { dialog.dismiss(); checkReleaseHistory(); });
        logs.setOnClickListener(v -> { dialog.dismiss(); showLogsDialog(); });
        dialog.show();
    }


    private void refreshMovieNotificationBadge() {
        if (notificationDot == null) return;
        boolean unread = getPreferences(MODE_PRIVATE).getBoolean("movie_reply_inbox_unread", false);
        notificationDot.setVisibility(unread ? View.VISIBLE : View.GONE);
    }

    private void showMovieRepliesDialog() {
        JSONArray inbox;
        try {
            inbox = new JSONArray(getPreferences(MODE_PRIVATE).getString("movie_reply_inbox", "[]"));
        } catch (Exception e) {
            inbox = new JSONArray();
        }
        LinearLayout entries = new LinearLayout(this);
        entries.setOrientation(LinearLayout.VERTICAL);
        entries.setPadding(dp(14), dp(10), dp(14), dp(10));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(entries);
        if (inbox.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText("Bado hujapata majibu ya maombi yako ya movie.");
            empty.setTextColor(muted);
            empty.setTextSize(13);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(30), dp(20), dp(30));
            entries.addView(empty);
        } else {
            for (int i = inbox.length() - 1; i >= 0; i--) {
                JSONObject item = inbox.optJSONObject(i);
                if (item == null) continue;
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(dp(12), dp(10), dp(12), dp(10));
                card.setBackground(roundBg(panel, 13));
                LinearLayout.LayoutParams cardP = new LinearLayout.LayoutParams(-1, -2);
                cardP.bottomMargin = dp(9);
                entries.addView(card, cardP);
                TextView movie = new TextView(this);
                movie.setText(item.optString("movieTitle", "Movie request"));
                movie.setTextColor(accent);
                movie.setTextSize(14);
                movie.setTypeface(null, 1);
                card.addView(movie);
                TextView reply = new TextView(this);
                reply.setText(item.optString("adminReply", ""));
                reply.setTextColor(white);
                reply.setTextSize(13);
                reply.setPadding(0, dp(6), 0, 0);
                card.addView(reply);
                TextView date = new TextView(this);
                date.setText(item.optString("repliedAt", ""));
                date.setTextColor(muted);
                date.setTextSize(10);
                date.setPadding(0, dp(6), 0, 0);
                card.addView(date);
            }
        }
        getPreferences(MODE_PRIVATE).edit().putBoolean("movie_reply_inbox_unread", false).apply();
        refreshMovieNotificationBadge();
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Majibu ya Maombi")
            .setView(scroll)
            .setPositiveButton("Funga", null)
            .create();
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, dp(500));
    }

    private void showMovieRequestDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(4));
        TextView hint = new TextView(this);
        hint.setText("Andika jina la movie unayotaka tuiongeze ETUZA HUB.");
        hint.setTextColor(muted);
        hint.setTextSize(13);
        box.addView(hint);
        EditText title = new EditText(this);
        title.setSingleLine(true);
        title.setHint("Jina la movie");
        title.setHintTextColor(muted);
        title.setTextColor(white);
        title.setPadding(dp(12), 0, dp(12), 0);
        title.setBackground(roundBg(panel, 12));
        LinearLayout.LayoutParams titleP = new LinearLayout.LayoutParams(-1, dp(48));
        titleP.topMargin = dp(12);
        box.addView(title, titleP);
        EditText details = new EditText(this);
        details.setHint("Maelezo zaidi (hiari)");
        details.setHintTextColor(muted);
        details.setTextColor(white);
        details.setGravity(Gravity.TOP);
        details.setMinLines(3);
        details.setMaxLines(4);
        details.setPadding(dp(12), dp(10), dp(12), dp(10));
        details.setBackground(roundBg(panel, 12));
        LinearLayout.LayoutParams detailsP = new LinearLayout.LayoutParams(-1, dp(96));
        detailsP.topMargin = dp(10);
        box.addView(details, detailsP);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Omba Movie")
            .setView(box)
            .setNegativeButton("Ghairi", null)
            .setPositiveButton("TUMA OMBI", null)
            .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String movieTitle = title.getText().toString().trim();
            String extra = details.getText().toString().trim();
            if (movieTitle.length() < 2) { title.setError("Weka jina la movie"); return; }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            sendMovieRequest(movieTitle, extra, dialog);
        }));
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, -2);
    }

    private void sendMovieRequest(String movieTitle, String details, AlertDialog dialog) {
        io.execute(() -> {
            HttpURLConnection connection = null;
            try {
                URL endpoint = new URL("https://etuza-hub-v2.vercel.app/api/mobile/movie-requests");
                connection = (HttpURLConnection) endpoint.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(15000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setRequestProperty("Accept", "application/json");
                JSONObject payload = new JSONObject();
                payload.put("deviceId", deviceId);
                payload.put("movieTitle", movieTitle);
                payload.put("details", details);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }
                int code = connection.getResponseCode();
                String response = read(code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream());
                JSONObject result = new JSONObject(response);
                if (code < 200 || code >= 300) throw new IOException(result.optString("error", "Ombi halijatumwa."));
                runOnUiThread(() -> {
                    if (!isFinishing()) {
                        dialog.dismiss();
                        toast("Ombi lako limetumwa! Jibu likifika utaarifiwa kwa notification.");
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!isFinishing()) {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                        toast("Ombi halikutumwa. Angalia internet kisha ujaribu tena.");
                    }
                });
                addLog("ERROR", "Movie request failed: " + e.getClass().getSimpleName());
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private void requestMovieNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7210);
        }
    }

    private void scheduleMovieReplyWorker() {
        if (deviceId == null) return;
        androidx.work.Data input = new androidx.work.Data.Builder().putString("device_id", deviceId).build();
        Constraints constraints = new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        PeriodicWorkRequest work = new PeriodicWorkRequest.Builder(MovieRequestWorker.class, 15, TimeUnit.MINUTES)
            .setConstraints(constraints).setInputData(input).build();
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("etuza-movie-replies", ExistingPeriodicWorkPolicy.KEEP, work);
    }


    private void showLogsDialog() {
        JSONArray logs;
        try {
            logs = new JSONArray(getPreferences(MODE_PRIVATE).getString("app_logs", "[]"));
        } catch (Exception e) {
            logs = new JSONArray();
        }
        StringBuilder output = new StringBuilder();
        for (int i = logs.length() - 1; i >= 0; i--) {
            JSONObject item = logs.optJSONObject(i);
            if (item == null) continue;
            output.append("[").append(item.optString("time")).append("] ")
                .append(item.optString("level")).append("  ")
                .append(item.optString("message")).append("\n\n");
        }
        if (output.length() == 0) output.append("Hakuna logs bado. Matukio ya app yataonekana hapa.");
        TextView content = new TextView(this);
        content.setText(output.toString());
        content.setTextColor(white);
        content.setTextSize(12);
        content.setTypeface(android.graphics.Typeface.MONOSPACE);
        content.setTextIsSelectable(true);
        content.setPadding(dp(14), dp(12), dp(14), dp(12));
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("ETUZA HUB • Logs")
            .setView(scroll)
            .setPositiveButton("Funga", null)
            .setNegativeButton("Futa Logs", (d, w) -> {
                getPreferences(MODE_PRIVATE).edit().remove("app_logs").apply();
                addLog("INFO", "Logs zimefutwa na mtumiaji");
                toast("Logs zimefutwa.");
            })
            .create();
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, dp(520));
    }

    private android.graphics.drawable.GradientDrawable roundBg(int color, int radius) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private void addCategory(String label, String value) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextSize(12);
        chip.setTypeface(null, 1);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(17), 0, dp(17), 0);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(36));
        p.rightMargin = dp(8);
        categoryBar.addView(chip, p);
        chip.setTag(value);
        updateCategoryChip(chip, value);
        chip.setOnClickListener(v -> {
            selectedCategory = value;
            for (int i = 0; i < categoryBar.getChildCount(); i++) {
                TextView c = (TextView) categoryBar.getChildAt(i);
                updateCategoryChip(c, (String) c.getTag());
            }
            renderItems(search == null ? "" : search.getText().toString());
        });
    }

    private void updateCategoryChip(TextView chip, String value) {
        boolean selected = selectedCategory.equals(value);
        chip.setTextColor(selected ? Color.rgb(8, 13, 22) : muted);
        chip.setBackground(roundBg(selected ? accent : panel, 22));
    }

    private void loadCatalog() {
        addLog("INFO", "Inapakia catalog");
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
                    addLog("SUCCESS", "Catalog imepakiwa; items=" + items.size());
                    renderItems("");
                });
                c.disconnect();
            } catch (Exception e) {
                addLog("ERROR", "Catalog imeshindwa: " + e.getClass().getSimpleName());
                runOnUiThread(() -> status.setText("Maudhui hayajapakiwa. Backend ya ETUZA HUB inahitaji kuunganishwa."));
            }
        });
    }

    private void renderItems(String query) {
        if (list == null) return;
        list.removeAllViews();
        ArrayList<JSONObject> visible = new ArrayList<>();
        for (JSONObject item : items) {
            String title = item.optString("title", "Untitled");
            String desc = item.optString("description", "");
            String type = item.optString("type", "").toLowerCase();
            String category = item.optString("category", type).toLowerCase();
            String subCategory = item.optString("subCategory", "").toLowerCase();
            String hay = (title + " " + desc).toLowerCase();
            if (!hay.contains(query.toLowerCase())) continue;
            if (!selectedCategory.equals("all") && !selectedCategory.equals(type) &&
                    !selectedCategory.equals(category) && !selectedCategory.equals(subCategory)) continue;
            visible.add(item);
        }
        java.util.Collections.sort(visible, (left, right) -> Boolean.compare(
            right.optBoolean("isTrending", false), left.optBoolean("isTrending", false)));
        renderHeroBanners();

        if (visible.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(34), dp(20), dp(34));
            empty.setBackground(roundBg(panel, 18));
            TextView icon = new TextView(this);
            icon.setText("✦");
            icon.setTextColor(accent);
            icon.setTextSize(30);
            empty.addView(icon);
            TextView message = new TextView(this);
            message.setText(items.isEmpty() ? "Karibu ETUZA HUB\nMaudhui yataonekana hapa admin akiyapakia." : "Hakuna kilichopatikana.\nJaribu neno au kundi jingine.");
            message.setGravity(Gravity.CENTER);
            message.setTextColor(muted);
            message.setTextSize(13);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
            mp.topMargin = dp(8);
            empty.addView(message, mp);
            list.addView(empty);
            return;
        }

        if (!query.trim().isEmpty() || !selectedCategory.equals("all")) {
            addPosterCarousel("Search results", visible);
            return;
        }

        ArrayList<JSONObject> trending = new ArrayList<>();
        ArrayList<JSONObject> games = new ArrayList<>();
        ArrayList<JSONObject> remaining = new ArrayList<>();
        for (JSONObject item : visible) {
            String type = item.optString("type", "").toLowerCase();
            String sub = item.optString("subCategory", "").toLowerCase();
            if (item.optBoolean("isTrending", false)) trending.add(item);
            if ("game".equals(type) || "android_game".equals(sub) || "pc_game".equals(sub)) games.add(item);
            if (!item.optBoolean("isTrending", false) &&
                    !"game".equals(type) && !"android_game".equals(sub) && !"pc_game".equals(sub)) remaining.add(item);
        }
        if (!trending.isEmpty()) addPosterCarousel("Trending now", trending);
        if (!games.isEmpty()) addPosterCarousel("Games for every device", games);
        if (!remaining.isEmpty()) addPosterCarousel("Explore more", remaining);
        if (trending.isEmpty() && games.isEmpty() && remaining.isEmpty()) addPosterCarousel("All titles", visible);
    }

    private void addPosterCarousel(String title, ArrayList<JSONObject> entries) {
        TextView heading = sectionHeading(title);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = dp(18);
        list.addView(heading, hp);
        HorizontalScrollView horizontal = new HorizontalScrollView(this);
        horizontal.setHorizontalScrollBarEnabled(false);
        horizontal.setClipToPadding(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        horizontal.addView(row);
        LinearLayout.LayoutParams rowP = new LinearLayout.LayoutParams(-1, -2);
        rowP.topMargin = dp(10);
        list.addView(horizontal, rowP);
        for (JSONObject item : entries) addPosterCard(row, item);
    }

    private void addPosterCard(LinearLayout row, JSONObject item) {
        String title = item.optString("title", "Untitled");
        String type = item.optString("type", "content").toLowerCase();
        String sub = item.optString("subCategory", "").toLowerCase();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(0, 0, 0, dp(8));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(112), -2);
        cp.rightMargin = dp(10);
        row.addView(card, cp);

        FrameLayout art = new FrameLayout(this);
        art.setBackground(roundBg(Color.rgb(18, 56, 36), 12));
        art.setClipToOutline(true);
        card.addView(art, new LinearLayout.LayoutParams(-1, dp(158)));
        String coverUrl = item.optString("coverUrl", "");
        if (!coverUrl.isEmpty() && coverUrl.startsWith("https://")) {
            ImageView cover = new ImageView(this);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.addView(cover, new FrameLayout.LayoutParams(-1, -1));
            loadCover(coverUrl, cover);
        } else {
            TextView symbol = new TextView(this);
            symbol.setText("▶");
            symbol.setTextColor(Color.rgb(158,245,194));
            symbol.setTextSize(32);
            symbol.setGravity(Gravity.CENTER);
            art.addView(symbol, new FrameLayout.LayoutParams(-1, -1));
        }
        View shade = new View(this);
        shade.setBackgroundColor(Color.argb(115, 5, 19, 13));
        FrameLayout.LayoutParams shadeP = new FrameLayout.LayoutParams(-1, dp(48), Gravity.BOTTOM);
        art.addView(shade, shadeP);

        TextView name = new TextView(this);
        name.setText(title);
        name.setTextColor(white);
        name.setTextSize(12);
        name.setTypeface(null, 1);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, dp(34));
        np.topMargin = dp(7);
        card.addView(name, np);

        TextView category = new TextView(this);
        String label = "movie".equals(type) ? ("tanzania_movie".equals(sub) ? "TANZANIA" : "MOVIE")
            : "tv_series".equals(type) ? "TV SERIES" : "game".equals(type) ? ("pc_game".equals(sub) ? "PC GAME" : "GAME")
            : "image".equals(type) ? "PHOTO" : "FILE";
        category.setText(label);
        category.setTextColor(Color.rgb(158,245,194));
        category.setTextSize(8);
        category.setLetterSpacing(0.08f);
        card.addView(category);
        card.setOnClickListener(v -> askForCode(item, "play"));
        if ("movie".equals(type)) {
            TextView download = new TextView(this);
            download.setText("↓ DOWNLOAD");
            download.setTextColor(accent);
            download.setTextSize(9);
            download.setTypeface(null, 1);
            download.setGravity(Gravity.CENTER);
            download.setBackground(roundBg(panel, 8));
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, dp(30));
            dp.topMargin = dp(6);
            card.addView(download, dp);
            download.setOnClickListener(v -> askForCode(item, "download"));
        }
    }

    private void renderHeroBanners() {
        if (bannerRow == null) return;
        bannerHandler.removeCallbacks(bannerAutoSlide);
        bannerPosition = 0;
        if (bannerScroll != null) bannerScroll.scrollTo(0, 0);
        if (bannerDots != null) bannerDots.removeAllViews();
        bannerRow.removeAllViews();
        ArrayList<JSONObject> banners = new ArrayList<>();
        for (JSONObject item : items) {
            if (!item.optString("heroBannerText", "").trim().isEmpty()) banners.add(item);
        }
        java.util.Collections.sort(banners, (a, b) -> Integer.compare(
            a.optInt("heroBannerOrder", Integer.MAX_VALUE), b.optInt("heroBannerOrder", Integer.MAX_VALUE)));
        if (banners.isEmpty()) {
            for (JSONObject item : items) {
                String type = item.optString("type", "").toLowerCase();
                if ("movie".equals(type) || "tv_series".equals(type)) banners.add(item);
                if (banners.size() >= 5) break;
            }
        }
        if (banners.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("ETUZA ORIGINAL  •  BURUDANI YAKO SEHEMU MOJA\nKaribu ETUZA HUB");
            empty.setTextColor(white);
            empty.setTextSize(18);
            empty.setTypeface(null, 1);
            empty.setGravity(Gravity.CENTER_VERTICAL);
            empty.setPadding(dp(20), 0, dp(20), 0);
            empty.setBackground(roundBg(Color.rgb(18, 56, 36), 18));
            bannerRow.addView(empty, new LinearLayout.LayoutParams(dp(310), -1));
            return;
        }
        for (JSONObject item : banners) {
            FrameLayout banner = new FrameLayout(this);
            banner.setBackground(roundBg(Color.rgb(18, 56, 36), 18));
            banner.setClipToOutline(true);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(310), -1);
            bp.rightMargin = dp(10);
            bannerRow.addView(banner, bp);
            String coverUrl = item.optString("coverUrl", "");
            if (!coverUrl.isEmpty() && coverUrl.startsWith("https://")) {
                ImageView image = new ImageView(this);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                banner.addView(image, new FrameLayout.LayoutParams(-1, -1));
                loadCover(coverUrl, image);
            }
            View overlay = new View(this);
            overlay.setBackgroundColor(Color.argb(175, 5, 19, 13));
            banner.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout details = new LinearLayout(this);
            details.setOrientation(LinearLayout.VERTICAL);
            details.setGravity(Gravity.BOTTOM);
            details.setPadding(dp(18), dp(16), dp(18), dp(16));
            FrameLayout.LayoutParams detailsP = new FrameLayout.LayoutParams(-1, -1);
            banner.addView(details, detailsP);
            TextView tag = new TextView(this);
            tag.setText(item.optString("heroBannerText", "ETUZA ORIGINAL  •  FEATURED").toUpperCase());
            tag.setTextColor(accent);
            tag.setTextSize(9);
            tag.setTypeface(null, 1);
            details.addView(tag);
            TextView name = new TextView(this);
            name.setText(item.optString("title", "ETUZA HUB"));
            name.setTextColor(white);
            name.setTextSize(25);
            name.setTypeface(null, 1);
            name.setMaxLines(2);
            LinearLayout.LayoutParams nameP = new LinearLayout.LayoutParams(-1, -2);
            nameP.topMargin = dp(8);
            details.addView(name, nameP);
            TextView meta = new TextView(this);
            meta.setText(item.optString("description", "Movies  •  Series  •  Games"));
            meta.setTextColor(Color.rgb(158,245,194));
            meta.setTextSize(10);
            meta.setMaxLines(1);
            LinearLayout.LayoutParams metaP = new LinearLayout.LayoutParams(-1, -2);
            metaP.topMargin = dp(4);
            details.addView(meta, metaP);
            TextView play = new TextView(this);
            play.setText("▶  PLAY NOW");
            play.setTextColor(bg);
            play.setTextSize(11);
            play.setTypeface(null, 1);
            play.setGravity(Gravity.CENTER);
            play.setBackground(roundBg(accent, 11));
            LinearLayout.LayoutParams playP = new LinearLayout.LayoutParams(dp(112), dp(38));
            playP.topMargin = dp(12);
            details.addView(play, playP);
            play.setOnClickListener(v -> askForCode(item, "play"));
            banner.setOnClickListener(v -> askForCode(item, "play"));
        }
        updateBannerDots();
        if (banners.size() > 1) bannerHandler.postDelayed(bannerAutoSlide, 5000L);
    }

    private void updateBannerDots() {
        if (bannerDots == null || bannerRow == null) return;
        bannerDots.removeAllViews();
        for (int i = 0; i < bannerRow.getChildCount(); i++) {
            View dot = new View(this);
            dot.setBackground(roundBg(i == bannerPosition ? accent : Color.rgb(67, 91, 76), 6));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(i == bannerPosition ? 18 : 6), dp(6));
            p.leftMargin = dp(3);
            p.rightMargin = dp(3);
            bannerDots.addView(dot, p);
        }
    }

    private void addContentCard(LinearLayout row, JSONObject item) {
        String title = item.optString("title", "Untitled");
        String type = item.optString("type", "content").toLowerCase();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(9), dp(9), dp(9), dp(10));
        card.setBackground(roundBg(panel, 17));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
        cp.rightMargin = dp(7);
        cp.leftMargin = dp(2);
        row.addView(card, cp);
        String coverUrl = item.optString("coverUrl", "");
        FrameLayout art = new FrameLayout(this);
        art.setBackground(roundBg(Color.rgb(35, 45, 64), 12));
        art.setClipToOutline(true);
        card.addView(art, new LinearLayout.LayoutParams(-1, dp(132)));
        if (!coverUrl.isEmpty() && coverUrl.startsWith("https://")) {
            ImageView cover = new ImageView(this);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.addView(cover, new FrameLayout.LayoutParams(-1, -1));
            loadCover(coverUrl, cover);
        } else {
            TextView symbol = new TextView(this);
            symbol.setText(type.equals("movie") ? "▶" : type.equals("image") ? "▧" : "↓");
            symbol.setTextColor(accent);
            symbol.setTextSize(36);
            symbol.setGravity(Gravity.CENTER);
            art.addView(symbol, new FrameLayout.LayoutParams(-1, -1));
        }
        TextView typeLabel = new TextView(this);
        typeLabel.setText(type.equals("movie") ? "FILAMU" : type.equals("image") ? "PICHA" : "FILE");
        typeLabel.setTextColor(accent);
        typeLabel.setTextSize(9);
        typeLabel.setTypeface(null, 1);
        typeLabel.setLetterSpacing(0.1f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = dp(10);
        card.addView(typeLabel, tlp);
        TextView name = new TextView(this);
        name.setText(title);
        name.setTextColor(white);
        name.setTextSize(14);
        name.setTypeface(null, 1);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, dp(42));
        np.topMargin = dp(4);
        card.addView(name, np);
        TextView action = new TextView(this);
        action.setText(type.equals("file") ? "PAKUA  ↓" : type.equals("image") ? "TAZAMA  ↗" : "CHEZA  ▶");
        action.setTextColor(Color.rgb(8, 13, 22));
        action.setTextSize(11);
        action.setTypeface(null, 1);
        action.setGravity(Gravity.CENTER);
        action.setBackground(roundBg(accent, 10));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, dp(38));
        ap.topMargin = dp(8);
        card.addView(action, ap);

        String primaryAction = type.equals("file") ? "download" : "play";
        if ("movie".equals(type)) {
            TextView downloadAction = new TextView(this);
            downloadAction.setText("PAKUA  ⬇");
            downloadAction.setTextColor(accent);
            downloadAction.setTextSize(11);
            downloadAction.setTypeface(null, 1);
            downloadAction.setGravity(Gravity.CENTER);
            downloadAction.setBackground(roundBg(Color.rgb(35, 45, 64), 10));
            LinearLayout.LayoutParams downloadP = new LinearLayout.LayoutParams(-1, dp(38));
            downloadP.topMargin = dp(7);
            card.addView(downloadAction, downloadP);
            downloadAction.setOnClickListener(v -> askForCode(item, "download"));
        }
        card.setOnClickListener(v -> askForCode(item, primaryAction));
        action.setOnClickListener(v -> askForCode(item, primaryAction));
    }

    private void askForCode(JSONObject item, String requestedAction) {
        String savedToken = SecureTokenStore.get(this);
        if (savedToken != null && !savedToken.isEmpty()) {
            verifyAccess(item, "", savedToken, requestedAction);
            return;
        }
        // Ask the server first: when access-code enforcement is OFF, it will
        // approve access without prompting the user for a code.
        verifyAccess(item, "", null, requestedAction);
    }

    private void showCodeDialog(JSONObject item, String message, String requestedAction) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("Weka access code");
        new AlertDialog.Builder(this)
            .setTitle("Access Code")
            .setMessage(message)
            .setView(input)
            .setNegativeButton("Ghairi", null)
            .setPositiveButton("Thibitisha", (d, w) ->
                verifyCode(item, input.getText().toString().trim(), requestedAction))
            .show();
    }

    private void verifyCode(JSONObject item, String code, String requestedAction) {
        if (code.isEmpty()) { toast("Tafadhali weka access code."); return; }
        verifyAccess(item, code, null, requestedAction);
    }

    private void verifyAccess(JSONObject item, String code, String savedToken, String requestedAction) {
        addLog("INFO", "Inathibitisha access ya content");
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
                payload.put("deviceLabel", (android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL).trim());
                payload.put("action", requestedAction == null ? "" : requestedAction);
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
                        addLog("SUCCESS", "Access imethibitishwa");
                        performAction(item, result, requestedAction);
                    } else if (savedToken != null && needsCode) {
                        SecureTokenStore.clear(this);
                        status.setText("Access code inahitajika");
                        showCodeDialog(item, result.optString("message", "Muda wa access umeisha. Weka code mpya."), requestedAction);
                    } else if (needsCode) {
                        status.setText("Access code inahitajika");
                        showCodeDialog(item, result.optString("message", "Weka access code ili kuendelea."), requestedAction);
                    } else {
                        addLog("WARNING", "Access imekataliwa; HTTP=" + response);
                        status.setText("Access code haijakubaliwa");
                        toast(result.optString("message", "Access code haijakubaliwa."));
                    }
                });
            } catch (Exception e) {
                addLog("ERROR", "Access request imeshindwa: " + e.getClass().getSimpleName());
                runOnUiThread(() -> {
                    status.setText("Imeshindikana kuthibitisha access.");
                    toast("Huduma ya access code haipatikani kwa sasa.");
                });
            } finally { if (c != null) c.disconnect(); }
        });
    }

    private void performAction(JSONObject item, JSONObject authorization, String requestedAction) {
        String type = item.optString("type", "");
        String telegramPostUrl = authorization.optString("telegramPostUrl", "");
        String imageUrl = authorization.optString("imageUrl", "");
        String download = authorization.optString("downloadUrl", "");
        String stream = authorization.optString("streamUrl", "");
        String mimeType = authorization.optString("mimeType", item.optString("mimeType", ""));

        if ("image".equalsIgnoreCase(type) && !imageUrl.isEmpty()) {
            showImageInApp(item.optString("title", "ETUZA HUB image"), imageUrl);
        } else if ("movie".equalsIgnoreCase(type) && !stream.isEmpty()) {
            if ("download".equalsIgnoreCase(requestedAction)) {
                enqueueMovieDownload(item, stream, mimeType,
                    authorization.optString("fileName", item.optString("fileName", "")));
            } else {
                playVideoInApp(item.optString("title", "ETUZA HUB video"), stream, mimeType);
            }
        } else if ("file".equalsIgnoreCase(type) && !download.isEmpty()) {
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(download));
            req.setTitle(item.optString("title", "ETUZA HUB download"));
            req.setDescription("Inapakua kutoka ETUZA HUB");
            String downloadMimeType = authorization.optString("mimeType", "");
            if (!downloadMimeType.isEmpty()) req.setMimeType(downloadMimeType);
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            String fileName = authorization.optString("fileName", "");
            if (fileName.isEmpty()) fileName = safeName(item.optString("title", "etuza-file"));
            else fileName = safeName(fileName);
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
            ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(req);
            addLog("INFO", "Download imeanzishwa");
            toast("Download imeanza.");
        } else if (!telegramPostUrl.isEmpty()) {
            showTelegramEmbed(item.optString("title", "ETUZA HUB"), telegramPostUrl);
        } else {
            toast("Link ya media haijapatikana baada ya kuthibitisha access.");
        }
    }

    private void enqueueMovieDownload(JSONObject item, String url, String mimeType, String requestedFileName) {
        if (url == null || !url.startsWith("https://")) {
            toast("Kiungo cha download hakipatikani.");
            return;
        }
        PendingMovieDownload pending = new PendingMovieDownload(
            url,
            item.optString("title", "ETUZA HUB video"),
            mimeType == null ? "" : mimeType,
            requestedFileName == null ? "" : requestedFileName,
            item.optString("id", "")
        );
        if (android.os.Build.VERSION.SDK_INT <= 28 &&
                checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingMovieDownload = pending;
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
                REQUEST_STORAGE_PERMISSION);
            return;
        }
        startMovieDownload(pending);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_STORAGE_PERMISSION) return;
        PendingMovieDownload pending = pendingMovieDownload;
        pendingMovieDownload = null;
        if (grantResults.length > 0 &&
                grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED && pending != null) {
            startMovieDownload(pending);
        } else {
            toast("Ruhusa ya kuhifadhi video kwenye simu haijatolewa.");
        }
    }

    private void startMovieDownload(PendingMovieDownload pending) {
        try {
            DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (manager == null) throw new IOException("Download service haipatikani");
            String fileName = buildMovieFileName(pending);
            if (android.os.Build.VERSION.SDK_INT <= 28) {
                File folder = new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "ETUZA HUB");
                if (!folder.exists() && !folder.mkdirs() && !folder.isDirectory()) {
                    throw new IOException("Folder ya kuhifadhi haikuundwa");
                }
            }

            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(pending.url));
            request.setTitle(itemTitleForDownload(pending.title));
            request.setDescription("Inahifadhi kwenye Movies/ETUZA HUB kwa kucheza offline");
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI | DownloadManager.Request.NETWORK_MOBILE);
            request.setAllowedOverRoaming(false);
            if (pending.mimeType != null && !pending.mimeType.isEmpty()) request.setMimeType(pending.mimeType);
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_MOVIES, "ETUZA HUB/" + fileName);

            long downloadId = manager.enqueue(request);
            JSONObject record = new JSONObject();
            record.put("id", downloadId);
            record.put("contentId", pending.contentId);
            record.put("title", pending.title);
            record.put("mimeType", pending.mimeType);
            record.put("fileName", fileName);
            saveOfflineDownload(record);
            addLog("INFO", "Video download imeanzishwa; id=" + downloadId + "; file=" + fileName);
            toast("Download imeanza. Itaendelea hata ukifunga app.");
            showDownloadProgressDialog(downloadId, pending.title);
        } catch (Exception e) {
            addLog("ERROR", "Video download haikuanzishwa: " + e.getClass().getSimpleName());
            toast("Imeshindikana kuanzisha download. Hakikisha simu ina nafasi ya kutosha.");
        }
    }

    private String buildMovieFileName(PendingMovieDownload pending) {
        String candidate = pending.requestedFileName == null ? "" : pending.requestedFileName.trim();
        if (candidate.isEmpty()) candidate = pending.title == null ? "etuza-video" : pending.title.trim();
        candidate = candidate.replaceAll("[^A-Za-z0-9._-]", "_");
        if (candidate.isEmpty() || candidate.equals(".") || candidate.equals("..")) candidate = "etuza-video";

        int dot = candidate.lastIndexOf('.');
        String extension = dot > 0 && candidate.length() - dot <= 10
            ? candidate.substring(dot + 1).toLowerCase(java.util.Locale.US) : "";
        String base = extension.isEmpty() ? candidate : candidate.substring(0, dot);
        if (extension.isEmpty() && pending.mimeType != null && !pending.mimeType.isEmpty()) {
            extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(pending.mimeType);
        }
        if (extension == null || extension.isEmpty()) extension = "mp4";
        String contentTag = pending.contentId == null || pending.contentId.length() < 8
            ? Long.toString(System.currentTimeMillis()) : pending.contentId.substring(0, 8);
        return safeName(base) + "_" + contentTag + "." + safeName(extension);
    }

    private synchronized void saveOfflineDownload(JSONObject record) {
        try {
            JSONArray current = new JSONArray(getPreferences(MODE_PRIVATE).getString(OFFLINE_DOWNLOADS_KEY, "[]"));
            JSONArray updated = new JSONArray();
            long id = record.optLong("id", -1L);
            for (int i = 0; i < current.length(); i++) {
                JSONObject existing = current.optJSONObject(i);
                if (existing != null && existing.optLong("id", -2L) != id) updated.put(existing);
            }
            updated.put(record);
            getPreferences(MODE_PRIVATE).edit().putString(OFFLINE_DOWNLOADS_KEY, updated.toString()).apply();
        } catch (Exception e) {
            addLog("ERROR", "Taarifa za offline download hazijahifadhiwa");
        }
    }

    private JSONArray readOfflineDownloads() {
        try {
            return new JSONArray(getPreferences(MODE_PRIVATE).getString(OFFLINE_DOWNLOADS_KEY, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private synchronized void removeOfflineDownload(long downloadId) {
        JSONArray current = readOfflineDownloads();
        JSONArray updated = new JSONArray();
        for (int i = 0; i < current.length(); i++) {
            JSONObject record = current.optJSONObject(i);
            if (record != null && record.optLong("id", -1L) != downloadId) updated.put(record);
        }
        getPreferences(MODE_PRIVATE).edit().putString(OFFLINE_DOWNLOADS_KEY, updated.toString()).apply();
    }

    private void showDownloadProgressDialog(long downloadId, String title) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(8));
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(white);
        heading.setTextSize(15);
        heading.setTypeface(null, 1);
        box.addView(heading);

        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setIndeterminate(true);
        LinearLayout.LayoutParams progressP = new LinearLayout.LayoutParams(-1, dp(12));
        progressP.topMargin = dp(16);
        box.addView(progress, progressP);

        TextView details = new TextView(this);
        details.setText("Inaandaa download...");
        details.setTextColor(muted);
        details.setTextSize(12);
        LinearLayout.LayoutParams detailsP = new LinearLayout.LayoutParams(-1, -2);
        detailsP.topMargin = dp(10);
        box.addView(details, detailsP);

        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Inapakua video")
            .setView(box)
            .setNegativeButton("Endelea nyuma", null)
            .setPositiveButton("Ghairi download", null)
            .create();

        final Runnable[] updater = new Runnable[1];
        updater[0] = () -> {
            if (!dialog.isShowing()) return;
            DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (manager == null) {
                details.setText("Download inaendelea kwenye huduma ya simu.");
                downloadHandler.postDelayed(updater[0], 1200L);
                return;
            }
            android.database.Cursor cursor = null;
            boolean finished = false;
            try {
                cursor = manager.query(new DownloadManager.Query().setFilterById(downloadId));
                if (cursor != null && cursor.moveToFirst()) {
                    int state = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                    long downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                    long total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                    if (total > 0L) {
                        int percent = (int) Math.min(100L, Math.max(0L, downloaded * 100L / total));
                        progress.setIndeterminate(false);
                        progress.setProgress(percent);
                        details.setText(percent + "%  •  " +
                            android.text.format.Formatter.formatFileSize(this, downloaded) + " / " +
                            android.text.format.Formatter.formatFileSize(this, total));
                    } else {
                        progress.setIndeterminate(true);
                        details.setText("Imepakuliwa: " +
                            android.text.format.Formatter.formatFileSize(this, Math.max(0L, downloaded)));
                    }

                    if (state == DownloadManager.STATUS_SUCCESSFUL) {
                        finished = true;
                        progress.setIndeterminate(false);
                        progress.setProgress(100);
                        details.setText("Imekamilika. Video ipo kwenye Movies/ETUZA HUB na inaweza kuchezwa offline.");
                        addLog("SUCCESS", "Video download imekamilika; id=" + downloadId);
                        toast("Video imehifadhiwa kwenye simu.");
                    } else if (state == DownloadManager.STATUS_FAILED) {
                        finished = true;
                        details.setText("Download imeshindwa. Hakikisha intaneti na nafasi ya simu kisha jaribu tena.");
                        addLog("ERROR", "Video download imeshindwa; id=" + downloadId);
                    } else if (state == DownloadManager.STATUS_PAUSED) {
                        details.setText("Download imesimama kwa muda. Itaendelea mtandao utakaporudi.");
                    }
                } else {
                    details.setText("Hali ya download haipatikani.");
                }
            } catch (Exception e) {
                details.setText("Inaendelea kupakua...");
            } finally {
                if (cursor != null) cursor.close();
            }
            if (!finished) downloadHandler.postDelayed(updater[0], 1000L);
        };

        dialog.setOnDismissListener(d -> downloadHandler.removeCallbacks(updater[0]));
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, -2);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (manager != null) manager.remove(downloadId);
            removeOfflineDownload(downloadId);
            downloadHandler.removeCallbacks(updater[0]);
            dialog.dismiss();
            toast("Download imeghairiwa.");
        });
        downloadHandler.post(updater[0]);
    }

    private boolean isDownloadedUriReadable(Uri uri) {
        if (uri == null) return false;
        if ("file".equalsIgnoreCase(uri.getScheme())) {
            return uri.getPath() != null && new File(uri.getPath()).isFile();
        }
        try (android.os.ParcelFileDescriptor descriptor = getContentResolver().openFileDescriptor(uri, "r")) {
            return descriptor != null;
        } catch (Exception e) {
            return false;
        }
    }

    private void showOfflineDownloadsDialog() {
        DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        LinearLayout entries = new LinearLayout(this);
        entries.setOrientation(LinearLayout.VERTICAL);
        entries.setPadding(dp(14), dp(12), dp(14), dp(12));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(entries);

        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Download Zangu")
            .setView(scroll)
            .setPositiveButton("Funga", null)
            .create();

        if (manager == null) {
            TextView unavailable = new TextView(this);
            unavailable.setText("Huduma ya downloads haipatikani kwenye simu hii.");
            unavailable.setTextColor(muted);
            entries.addView(unavailable);
        } else {
            JSONArray records = readOfflineDownloads();
            java.util.ArrayList<Long> staleIds = new java.util.ArrayList<>();
            int visibleCount = 0;
            for (int i = 0; i < records.length(); i++) {
                JSONObject record = records.optJSONObject(i);
                if (record == null) continue;
                long id = record.optLong("id", -1L);
                if (id < 0L) continue;
                android.database.Cursor cursor = null;
                int state = -1;
                try {
                    cursor = manager.query(new DownloadManager.Query().setFilterById(id));
                    if (cursor != null && cursor.moveToFirst()) {
                        state = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                    }
                } catch (Exception ignored) {
                } finally {
                    if (cursor != null) cursor.close();
                }

                String title = record.optString("title", "ETUZA HUB video");
                String mimeType = record.optString("mimeType", "video/mp4");
                Uri localUri = state == DownloadManager.STATUS_SUCCESSFUL ? manager.getUriForDownloadedFile(id) : null;
                if (state == DownloadManager.STATUS_SUCCESSFUL && !isDownloadedUriReadable(localUri)) {
                    // The file was removed outside the app (for example in File Manager).
                    manager.remove(id);
                    staleIds.add(id);
                    continue;
                }
                if (state < 0) {
                    staleIds.add(id);
                    continue;
                }

                LinearLayout entry = new LinearLayout(this);
                entry.setOrientation(LinearLayout.VERTICAL);
                entry.setPadding(dp(12), dp(10), dp(12), dp(10));
                entry.setBackground(roundBg(panel, 14));
                LinearLayout.LayoutParams entryP = new LinearLayout.LayoutParams(-1, -2);
                entryP.bottomMargin = dp(10);
                entries.addView(entry, entryP);

                TextView name = new TextView(this);
                name.setText(title);
                name.setTextColor(white);
                name.setTextSize(14);
                name.setTypeface(null, 1);
                entry.addView(name);

                TextView detail = new TextView(this);
                detail.setTextColor(muted);
                detail.setTextSize(11);
                LinearLayout.LayoutParams detailP = new LinearLayout.LayoutParams(-1, -2);
                detailP.topMargin = dp(4);
                entry.addView(detail, detailP);

                LinearLayout actions = new LinearLayout(this);
                actions.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams actionsP = new LinearLayout.LayoutParams(-1, -2);
                actionsP.topMargin = dp(8);
                entry.addView(actions, actionsP);

                if (state == DownloadManager.STATUS_SUCCESSFUL && localUri != null) {
                    visibleCount++;
                    detail.setText("Imepakuliwa • Ipo kwenye Movies/ETUZA HUB • Inachezwa offline");
                    Button play = new Button(this);
                    play.setText("CHEZA OFFLINE");
                    play.setTextSize(10);
                    play.setTextColor(Color.rgb(8, 13, 22));
                    play.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));
                    actions.addView(play, new LinearLayout.LayoutParams(0, dp(44), 1));
                    Button remove = new Button(this);
                    remove.setText("ONDOA");
                    remove.setTextSize(10);
                    LinearLayout.LayoutParams removeP = new LinearLayout.LayoutParams(0, dp(44), 1);
                    removeP.leftMargin = dp(6);
                    actions.addView(remove, removeP);
                    play.setOnClickListener(v -> {
                        dialog.dismiss();
                        playVideoInApp(title, localUri.toString(), mimeType);
                    });
                    remove.setOnClickListener(v -> {
                        manager.remove(id);
                        removeOfflineDownload(id);
                        dialog.dismiss();
                        showOfflineDownloadsDialog();
                    });
                } else if (state == DownloadManager.STATUS_PENDING ||
                        state == DownloadManager.STATUS_RUNNING || state == DownloadManager.STATUS_PAUSED) {
                    visibleCount++;
                    detail.setText(state == DownloadManager.STATUS_PAUSED ? "Imesimama kwa muda" : "Download inaendelea");
                    Button progressButton = new Button(this);
                    progressButton.setText("ANGALIA PROGRESS");
                    progressButton.setTextSize(10);
                    actions.addView(progressButton, new LinearLayout.LayoutParams(0, dp(44), 1));
                    Button cancelButton = new Button(this);
                    cancelButton.setText("GHAIRI");
                    cancelButton.setTextSize(10);
                    LinearLayout.LayoutParams cancelP = new LinearLayout.LayoutParams(0, dp(44), 1);
                    cancelP.leftMargin = dp(6);
                    actions.addView(cancelButton, cancelP);
                    progressButton.setOnClickListener(v -> {
                        dialog.dismiss();
                        showDownloadProgressDialog(id, title);
                    });
                    cancelButton.setOnClickListener(v -> {
                        manager.remove(id);
                        removeOfflineDownload(id);
                        dialog.dismiss();
                        showOfflineDownloadsDialog();
                    });
                } else if (state == DownloadManager.STATUS_FAILED) {
                    visibleCount++;
                    detail.setText("Download haikukamilika.");
                    Button remove = new Button(this);
                    remove.setText("ONDOA");
                    actions.addView(remove, new LinearLayout.LayoutParams(-1, dp(42)));
                    remove.setOnClickListener(v -> {
                        manager.remove(id);
                        removeOfflineDownload(id);
                        dialog.dismiss();
                        showOfflineDownloadsDialog();
                    });
                }
            }
            for (Long staleId : staleIds) removeOfflineDownload(staleId);
            if (visibleCount == 0) {
                TextView empty = new TextView(this);
                empty.setText("Bado hujapakua video. Ukibonyeza PAKUA kwenye filamu, itaonekana hapa na unaweza kuicheza bila intaneti.");
                empty.setTextColor(muted);
                empty.setTextSize(13);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(dp(20), dp(32), dp(20), dp(32));
                entries.addView(empty);
            }
        }

        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, dp(560));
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

    private void playVideoInApp(String title, String url, String mimeType) {
        addLog("INFO", "Media3 player imefunguliwa");
        Uri mediaUri = url == null ? null : Uri.parse(url);
        String mediaScheme = mediaUri == null ? "" : String.valueOf(mediaUri.getScheme());
        boolean isRemoteHttps = "https".equalsIgnoreCase(mediaScheme);
        boolean isLocalMedia = "content".equalsIgnoreCase(mediaScheme) || "file".equalsIgnoreCase(mediaScheme);
        if (!isRemoteHttps && !isLocalMedia) {
            toast("Kiungo cha video si salama au hakipatikani.");
            return;
        }

        final int originalOrientation = getRequestedOrientation();
        final boolean[] fullscreenMode = {false};
        final boolean[] landscapeMode = {false};
        final boolean[] dialogDismissed = {false};
        final int[] retryCount = {0};
        final long[] resumePosition = {0L};
        final long[] idleSince = {0L};
        final boolean[] firstReady = {true};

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

        PlayerView playerView = new PlayerView(this);
        playerView.setBackgroundColor(Color.BLACK);
        playerView.setUseController(true);
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
        playerView.setKeepContentOnPlayerReset(true);
        LinearLayout.LayoutParams playerParams = new LinearLayout.LayoutParams(-1, dp(240));
        root.addView(playerView, playerParams);

        Button fullscreenButton = new Button(this);
        fullscreenButton.setText("Fungua video FULL SCREEN");
        fullscreenButton.setTextColor(Color.WHITE);
        fullscreenButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));
        fullscreenButton.setAllCaps(false);
        root.addView(fullscreenButton, new LinearLayout.LayoutParams(-1, dp(48)));
        fullscreenButton.setOnClickListener(v -> {
            if (dialog.getWindow() == null) return;
            fullscreenMode[0] = !fullscreenMode[0];
            if (fullscreenMode[0]) {
                heading.setVisibility(View.GONE);
                root.setPadding(0, 0, 0, 0);
                playerParams.height = 0;
                playerParams.weight = 1f;
                playerView.setLayoutParams(playerParams);
                fullscreenButton.setText("Rudi kwenye player");
                dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
                dialog.getWindow().setLayout(-1, -1);
            } else {
                heading.setVisibility(View.VISIBLE);
                root.setPadding(dp(12), dp(12), dp(12), dp(12));
                playerParams.height = dp(240);
                playerParams.weight = 0f;
                playerView.setLayoutParams(playerParams);
                fullscreenButton.setText("Fungua video FULL SCREEN");
                dialog.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
                dialog.getWindow().setLayout(-1, -2);
            }
        });

        Button rotateButton = new Button(this);
        rotateButton.setText("Zungusha FULL SCREEN  ↻");
        rotateButton.setTextColor(Color.WHITE);
        rotateButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(24, 67, 50)));
        rotateButton.setAllCaps(false);
        root.addView(rotateButton, new LinearLayout.LayoutParams(-1, dp(46)));
        rotateButton.setOnClickListener(v -> {
            if (!landscapeMode[0]) {
                landscapeMode[0] = true;
                if (!fullscreenMode[0]) fullscreenButton.performClick();
                setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
                rotateButton.setText("Rudisha PORTRAIT  ↺");
            } else {
                landscapeMode[0] = false;
                if (fullscreenMode[0]) fullscreenButton.performClick();
                setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                rotateButton.setText("Zungusha FULL SCREEN  ↻");
            }
        });

        TextView errorMessage = new TextView(this);
        errorMessage.setText("Video imeshindwa kupakiwa. Angalia internet kisha ujaribu tena.");
        errorMessage.setTextColor(Color.WHITE);
        errorMessage.setTextSize(13);
        errorMessage.setPadding(dp(10), dp(12), dp(10), dp(8));
        errorMessage.setVisibility(View.GONE);
        root.addView(errorMessage);

        Button retryButton = new Button(this);
        retryButton.setText("Jaribu Tena");
        retryButton.setVisibility(View.GONE);
        root.addView(retryButton);

        DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory()
            .setUserAgent("ETUZA HUB Android/1.0.7")
            .setConnectTimeoutMs(25000)
            .setReadTimeoutMs(90000)
            .setAllowCrossProtocolRedirects(true);
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
            .setBufferDurationsMs(20000, 90000, 2000, 5000)
            .build();

        final ExoPlayer[] localPlayer = {null};
        final MediaController[] remoteController = {null};
        final Player[] playbackPlayer = {null};

        MediaItem.Builder mediaItemBuilder = new MediaItem.Builder()
            .setUri(url)
            .setMediaMetadata(new MediaMetadata.Builder()
                .setTitle(title)
                .setArtist("ETUZA HUB")
                .build());
        if (mimeType != null && !mimeType.trim().isEmpty() &&
                !"application/octet-stream".equalsIgnoreCase(mimeType.trim())) {
            mediaItemBuilder.setMimeType(mimeType.trim());
        }
        MediaItem mediaItem = mediaItemBuilder.build();

        if (isLocalMedia) {
            androidx.media3.datasource.DataSource.Factory localFactory =
                new androidx.media3.datasource.DefaultDataSource.Factory(this, httpFactory);
            localPlayer[0] = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(localFactory))
                .setLoadControl(loadControl)
                .build();
            playbackPlayer[0] = localPlayer[0];
            playerView.setPlayer(localPlayer[0]);
        }

        dialog.setContentView(root);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.black);
            dialog.getWindow().setLayout(-1, -2);
        }

        Runnable preparePlayback = () -> {
            Player player = playbackPlayer[0];
            if (!dialog.isShowing() || player == null) return;
            errorMessage.setVisibility(View.GONE);
            retryButton.setVisibility(View.GONE);
            player.setMediaItem(mediaItem);
            player.prepare();
            if (resumePosition[0] > 0L) player.seekTo(resumePosition[0]);
            player.play();
        };

        Player.Listener playbackListener = new Player.Listener() {
            @Override public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY && firstReady[0]) {
                    firstReady[0] = false;
                    addLog("SUCCESS", "Video imeanza kucheza kupitia Media3");
                    idleSince[0] = 0L;
                }
                if (playbackState == Player.STATE_BUFFERING) {
                    addLog("INFO", "Video inaendelea ku-buffer; background playback service active");
                }
                if (playbackState == Player.STATE_ENDED) {
                    addLog("INFO", "Video imefika mwisho");
                }
            }

            @Override public void onPlayerError(PlaybackException error) {
                Player player = playbackPlayer[0];
                addLog("WARNING", "Media3 playback error; retry=" + retryCount[0]);
                if (player != null) resumePosition[0] = Math.max(0L, player.getCurrentPosition());
                if (retryCount[0] < 3) {
                    retryCount[0]++;
                    addLog("INFO", "Video retry " + retryCount[0] + "/3");
                    long delayMs = 1800L * retryCount[0];
                    playerHandler.postDelayed(() -> {
                        Player current = playbackPlayer[0];
                        if (dialog.isShowing() && current != null) {
                            current.setMediaItem(mediaItem);
                            current.prepare();
                            if (resumePosition[0] > 0L) current.seekTo(resumePosition[0]);
                            current.play();
                        }
                    }, delayMs);
                } else {
                    addLog("ERROR", "Video playback imeshindwa baada ya retries 3");
                    errorMessage.setVisibility(View.VISIBLE);
                    retryButton.setVisibility(View.VISIBLE);
                }
            }
        };

        if (localPlayer[0] != null) {
            localPlayer[0].addListener(playbackListener);
        }

        final Runnable[] idleMonitor = {null};
        idleMonitor[0] = () -> {
            if (!dialog.isShowing()) return;
            Player player = playbackPlayer[0];
            // Do not treat an active remote buffer as an idle player. This is important
            // when Android moves ETUZA HUB behind another app while the stream is loading.
            if (player == null || player.isPlaying() ||
                    (player.getPlayWhenReady() && player.getPlaybackState() == Player.STATE_BUFFERING)) {
                idleSince[0] = 0L;
            } else {
                long now = android.os.SystemClock.elapsedRealtime();
                if (idleSince[0] == 0L) idleSince[0] = now;
                if (now - idleSince[0] >= 10 * 60 * 1000L) {
                    dialog.dismiss();
                    return;
                }
            }
            playerHandler.postDelayed(idleMonitor[0], 15000L);
        };

        dialog.setOnDismissListener(d -> {
            dialogDismissed[0] = true;
            playerHandler.removeCallbacks(idleMonitor[0]);
            playerView.setPlayer(null);
            if (remoteController[0] != null) {
                try {
                    remoteController[0].pause();
                    remoteController[0].clearMediaItems();
                    remoteController[0].release();
                } catch (Exception ignored) { }
                remoteController[0] = null;
            }
            if (localPlayer[0] != null) {
                localPlayer[0].release();
                localPlayer[0] = null;
            }
            if (landscapeMode[0]) setRequestedOrientation(originalOrientation);
        });

        retryButton.setOnClickListener(v -> {
            retryCount[0] = 0;
            resumePosition[0] = 0L;
            if (playbackPlayer[0] != null) {
                preparePlayback.run();
            } else {
                errorMessage.setText("Inaunganisha tena na huduma ya video...");
                errorMessage.setVisibility(View.VISIBLE);
                retryButton.setVisibility(View.GONE);
                if (isRemoteHttps && !dialogDismissed[0]) {
                    SessionToken token = new SessionToken(this, new ComponentName(this, PlaybackService.class));
                    ListenableFuture<MediaController> retryFuture =
                        new MediaController.Builder(this, token).buildAsync();
                    retryFuture.addListener(() -> {
                        try {
                            MediaController controller = retryFuture.get();
                            if (dialogDismissed[0]) {
                                controller.release();
                                return;
                            }
                            remoteController[0] = controller;
                            playbackPlayer[0] = controller;
                            playerView.setPlayer(controller);
                            controller.addListener(playbackListener);
                            preparePlayback.run();
                        } catch (Exception e) {
                            addLog("ERROR", "Kushindwa kuunganisha playback service tena");
                            errorMessage.setText("Bado imeshindikana kuunganisha. Angalia internet ujaribu tena.");
                            errorMessage.setVisibility(View.VISIBLE);
                            retryButton.setVisibility(View.VISIBLE);
                        }
                    }, command -> playerHandler.post(command));
                }
            }
        });

        if (isRemoteHttps) {
            SessionToken sessionToken = new SessionToken(this, new ComponentName(this, PlaybackService.class));
            ListenableFuture<MediaController> controllerFuture =
                new MediaController.Builder(this, sessionToken).buildAsync();
            controllerFuture.addListener(() -> {
                try {
                    MediaController controller = controllerFuture.get();
                    if (dialogDismissed[0]) {
                        controller.release();
                        return;
                    }
                    remoteController[0] = controller;
                    playbackPlayer[0] = controller;
                    playerView.setPlayer(controller);
                    controller.addListener(playbackListener);
                    preparePlayback.run();
                    addLog("SUCCESS", "Background media session imeunganishwa");
                } catch (Exception e) {
                    addLog("ERROR", "Playback service haijaunganishwa: " + e.getClass().getSimpleName());
                    errorMessage.setVisibility(View.VISIBLE);
                    retryButton.setVisibility(View.VISIBLE);
                }
            }, command -> playerHandler.post(command));
        } else {
            preparePlayback.run();
        }

        playerHandler.postDelayed(idleMonitor[0], 15000L);
    }

    private void showImageInApp(String title, String url) {
        addLog("INFO", "Image viewer imefunguliwa");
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
    @Override protected void onPause() {
        bannerHandler.removeCallbacks(bannerAutoSlide);
        downloadHandler.removeCallbacks(updateProgressPoll);
        downloadHandler.removeCallbacks(movieReplyPoll);
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        downloadHandler.removeCallbacks(movieReplyPoll);
        downloadHandler.post(movieReplyPoll);
        refreshMovieNotificationBadge();
        if (bannerRow != null && bannerRow.getChildCount() > 1) {
            bannerHandler.removeCallbacks(bannerAutoSlide);
            bannerHandler.postDelayed(bannerAutoSlide, 5000L);
        }
        resumeAppUpdateUi();
    }
    @Override protected void onDestroy() {
        bannerHandler.removeCallbacksAndMessages(null);
        downloadHandler.removeCallbacks(movieReplyPoll);
        playerHandler.removeCallbacksAndMessages(null);
        downloadHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
        io.shutdown();
    }
}
