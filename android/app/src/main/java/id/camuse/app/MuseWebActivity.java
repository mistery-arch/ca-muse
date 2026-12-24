package id.camuse.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Browser internal untuk muse.ai.
 *
 * Trafik halaman ini adalah trafik aplikasi CA Muse sendiri, sehingga
 * split tunneling hide.me mode "Use VPN" untuk CA Muse mencakupnya.
 * Aplikasi tidak membaca/menyimpan password, token, cookie, atau isi chat,
 * dan tidak menyuntikkan script apa pun ke halaman.
 */
public class MuseWebActivity extends Activity {
    public static final String EXTRA_ACCOUNT = "account_name";
    public static final String EXTRA_PROFILE_ID = "profile_id";
    public static final String EXTRA_USE_DEFAULT_PROFILE = "use_default_profile";
    public static final String EXTRA_URL = "url";
    private static final int REQ_FILE_CHOOSER = 2001;

    private WebView webView;
    private CookieManager cookieManager;
    private ProgressBar progress;
    private LinearLayout errorBox;
    private TextView errorText;
    private ValueCallback<Uri[]> fileCallback;
    private String startUrl = "https://muse.ai";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String account = getIntent().getStringExtra(EXTRA_ACCOUNT);
        String profileId = getIntent().getStringExtra(EXTRA_PROFILE_ID);
        boolean useDefaultProfile = getIntent().getBooleanExtra(
                EXTRA_USE_DEFAULT_PROFILE, false);
        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url != null && url.startsWith("https://")) startUrl = url;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#050816"));

        // Bilah atas: kembali, judul akun, refresh, tutup.
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        bar.setBackgroundColor(Color.parseColor("#0B1026"));

        Button back = barButton("‹");
        back.setContentDescription("Kembali");
        back.setOnClickListener(v -> goBack());
        bar.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(10), 0, dp(10), 0);
        TextView title = new TextView(this);
        title.setText(account != null && !account.isEmpty() ? account : "Muse");
        title.setTextColor(Color.WHITE);
        title.setTextSize(17);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        titles.addView(title);
        TextView subtitle = new TextView(this);
        subtitle.setText(useDefaultProfile
                ? "muse.ai • sesi lama/bersama"
                : "muse.ai • sesi terpisah");
        subtitle.setTextColor(Color.parseColor("#9AA7C7"));
        subtitle.setTextSize(12);
        titles.addView(subtitle);
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button refresh = barButton("↻");
        refresh.setContentDescription("Muat ulang");
        refresh.setOnClickListener(v -> {
            hideError();
            webView.reload();
        });
        bar.addView(refresh);

        Button close = barButton("✕");
        close.setContentDescription("Tutup");
        close.setOnClickListener(v -> finish());
        bar.addView(close);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4)));

        FrameLayout frame = new FrameLayout(this);
        webView = new WebView(this);
        cookieManager = CookieManager.getInstance();
        if (!useDefaultProfile) {
            if (!WebProfileManager.isMultiProfileSupported()) {
                Toast.makeText(this, "WebView tidak mendukung sesi terpisah",
                        Toast.LENGTH_LONG).show();
                finish();
                return;
            }
            // Wajib sebelum settings/client/restore/load: profil ini yang
            // menentukan cookie, storage, dan service worker WebView.
            cookieManager = WebProfileManager.attachProfile(webView, profileId)
                    .getCookieManager();
        }
        frame.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        errorBox = new LinearLayout(this);
        errorBox.setOrientation(LinearLayout.VERTICAL);
        errorBox.setGravity(Gravity.CENTER);
        errorBox.setPadding(dp(28), dp(28), dp(28), dp(28));
        errorBox.setBackgroundColor(Color.parseColor("#050816"));
        errorText = new TextView(this);
        errorText.setTextColor(Color.WHITE);
        errorText.setTextSize(16);
        errorText.setGravity(Gravity.CENTER);
        errorBox.addView(errorText);
        Button retry = new Button(this);
        retry.setText("Coba lagi");
        retry.setAllCaps(false);
        retry.setOnClickListener(v -> {
            hideError();
            webView.reload();
        });
        LinearLayout.LayoutParams retryLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        retryLp.topMargin = dp(16);
        errorBox.addView(retry, retryLp);
        errorBox.setVisibility(View.GONE);
        frame.addView(errorBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        setupWebView();
        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(startUrl);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private Button barButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(20);
        b.setTextColor(Color.parseColor("#22D3EE"));
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setMinWidth(dp(48));
        b.setMinimumWidth(dp(48));
        return b;
    }

    private void setupWebView() {
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSafeBrowsingEnabled(true);
        // User-agent bawaan WebView dipakai apa adanya (tidak dipalsukan).

        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, true);

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }

            @Override
            public boolean onShowFileChooser(WebView view,
                                             ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent intent = params.createIntent();
                try {
                    startActivityForResult(intent, REQ_FILE_CHOOSER);
                } catch (Exception e) {
                    fileCallback = null;
                    Toast.makeText(MuseWebActivity.this,
                            "Tidak ada aplikasi pemilih file", Toast.LENGTH_LONG).show();
                    return false;
                }
                return true;
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                Uri uri = request.getUrl();
                String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.US);
                if ("https".equals(scheme) && isTrustedHost(uri.getHost())) {
                    hideError();
                    return false; // tetap di WebView
                }
                if ("https".equals(scheme) || "http".equals(scheme)) {
                    askExternal(uri);
                    return true;
                }
                // mailto:, tel:, intent: dan skema lain diserahkan ke aplikasi sistem.
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception e) {
                    Toast.makeText(MuseWebActivity.this,
                            "Tidak ada aplikasi untuk tautan ini", Toast.LENGTH_LONG).show();
                }
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request.isForMainFrame()) {
                    showError("Halaman gagal dimuat. Periksa koneksi internet/VPN, "
                            + "lalu coba lagi.");
                }
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler,
                                           SslError error) {
                handler.cancel(); // sertifikat bermasalah tidak pernah dilewati
                showError("Koneksi aman (SSL) bermasalah, halaman dihentikan demi "
                        + "keamanan. Periksa jaringan/VPN lalu coba lagi.");
            }
        });

        webView.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent,
                                        String contentDisposition, String mimeType,
                                        long contentLength) {
                enqueueDownload(url, userAgent, contentDisposition, mimeType);
            }
        });
    }

    /** Host Muse dan alur login resmi yang boleh tetap di dalam WebView. */
    private boolean isTrustedHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.US);
        return h.equals("muse.ai") || h.endsWith(".muse.ai")
                || h.equals("agent.meta.ai")
                || h.equals("accounts.google.com")
                || h.equals("oauth2.googleapis.com")
                || h.equals("appleid.apple.com")
                || h.equals("accounts.meta.com")
                || h.equals("www.facebook.com") || h.equals("facebook.com")
                || h.equals("login.microsoftonline.com")
                || h.equals("login.live.com");
    }

    /** Ringkasan tautan tanpa query: host + path dipotong, agar dialog
     *  tidak dipenuhi URL OAuth panjang dan tombol selalu terlihat. */
    private String shortUrl(Uri uri) {
        String host = uri.getHost() != null ? uri.getHost() : "";
        String path = uri.getPath() != null ? uri.getPath() : "";
        String shown = host + path;
        if (shown.length() > 80) shown = shown.substring(0, 80) + "…";
        return shown;
    }

    private void askExternal(Uri uri) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(16), dp(24), dp(8));

        TextView link = new TextView(this);
        link.setText(shortUrl(uri));
        link.setTextSize(14);
        link.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(link);

        TextView explain = new TextView(this);
        explain.setText("\nTautan ini bukan muse.ai. Tetap di dalam CA Muse "
                + "agar sesi profil dan VPN tidak pindah, atau buka di browser luar?");
        explain.setTextSize(14);
        box.addView(explain);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Tautan di luar Muse")
                .setView(box)
                .setCancelable(true)
                .create();

        Button stay = new Button(this);
        stay.setText("Tetap di sini");
        stay.setAllCaps(false);
        stay.setOnClickListener(v -> {
            dialog.dismiss();
            hideError();
            webView.loadUrl(uri.toString());
        });
        LinearLayout.LayoutParams stayLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stayLp.topMargin = dp(16);
        box.addView(stay, stayLp);

        Button outside = new Button(this);
        outside.setText("Browser luar");
        outside.setAllCaps(false);
        outside.setOnClickListener(v -> {
            dialog.dismiss();
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (Exception e) {
                Toast.makeText(this, "Tidak ada browser untuk membuka tautan",
                        Toast.LENGTH_LONG).show();
            }
        });
        box.addView(outside, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button cancel = new Button(this);
        cancel.setText("Batal");
        cancel.setAllCaps(false);
        cancel.setOnClickListener(v -> dialog.dismiss());
        box.addView(cancel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.show();
    }

    private void enqueueDownload(String url, String userAgent,
                                 String contentDisposition, String mimeType) {
        try {
            String name = URLUtil.guessFileName(url, contentDisposition, mimeType);
            name = sanitizeFileName(name);
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
            request.setTitle(name);
            request.setDescription("Unduhan dari muse.ai di CA Muse");
            if (mimeType != null) request.setMimeType(mimeType);
            if (userAgent != null) request.addRequestHeader("User-Agent", userAgent);
            String cookie = cookieManager.getCookie(url);
            if (cookie != null) request.addRequestHeader("Cookie", cookie);
            request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            dm.enqueue(request);
            Toast.makeText(this, "Mengunduh " + name, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Unduhan gagal dimulai", Toast.LENGTH_LONG).show();
        }
    }

    private String sanitizeFileName(String name) {
        if (name == null || name.trim().isEmpty()) return "unduhan-muse";
        String clean = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (clean.startsWith(".")) clean = clean.substring(1);
        if (clean.isEmpty()) clean = "unduhan-muse";
        if (clean.length() > 120) clean = clean.substring(0, 120);
        return clean;
    }

    private void showError(String message) {
        errorText.setText(message);
        errorBox.setVisibility(View.VISIBLE);
        progress.setVisibility(View.GONE);
    }

    private void hideError() {
        errorBox.setVisibility(View.GONE);
    }

    private void goBack() {
        if (webView.canGoBack()) {
            hideError();
            webView.goBack();
        } else {
            finish();
        }
    }

    @Override
    public void onBackPressed() {
        goBack();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE_CHOOSER && fileCallback != null) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int count = data.getClipData().getItemCount();
                    result = new Uri[count];
                    for (int i = 0; i < count; i++) {
                        result[i] = data.getClipData().getItemAt(i).getUri();
                    }
                } else if (data.getData() != null) {
                    result = new Uri[]{data.getData()};
                }
            }
            fileCallback.onReceiveValue(result);
            fileCallback = null;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        webView.saveState(outState);
    }

    @Override
    protected void onPause() {
        if (cookieManager != null) cookieManager.flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (fileCallback != null) {
            fileCallback.onReceiveValue(null);
            fileCallback = null;
        }
        if (webView != null) {
            webView.stopLoading();
            webView.destroy();
        }
        super.onDestroy();
    }
}
