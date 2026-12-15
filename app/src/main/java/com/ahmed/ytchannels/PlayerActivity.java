package com.ahmed.ytchannels;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/**
 * Plays one video inside the app: a WebView showing the YouTube IFrame embed, so the
 * video never leaves the app and the YouTube app is not opened.
 */
public class PlayerActivity extends Activity {

    public static final String EXTRA_VIDEO_ID = "video_id";
    public static final String EXTRA_VIDEO_TITLE = "video_title";

    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);

        String videoId = "";
        String title = "";
        if (getIntent() != null) {
            String extra = getIntent().getStringExtra(EXTRA_VIDEO_ID);
            if (extra != null) {
                videoId = extra;
            }
            String extraTitle = getIntent().getStringExtra(EXTRA_VIDEO_TITLE);
            if (extraTitle != null) {
                title = extraTitle;
            }
        }
        videoId = sanitize(videoId);
        setTitle(title);

        webView = findViewById(R.id.webView);
        webView.setBackgroundColor(0xFF000000);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setAllowFileAccess(false);

        webView.setWebViewClient(new WebViewClient());
        webView.loadDataWithBaseURL(
                "https://www.youtube.com",
                buildHtml(videoId),
                "text/html",
                "utf-8",
                null);
    }

    private static String sanitize(String videoId) {
        if (videoId == null) {
            return "";
        }
        String clean = videoId.replaceAll("[^A-Za-z0-9_\\-]", "");
        if (clean.length() > 20) {
            clean = clean.substring(0, 20);
        }
        return clean;
    }

    private static String buildHtml(String videoId) {
        String src = "https://www.youtube.com/embed/" + videoId
                + "?autoplay=1&playsinline=1&rel=0";
        return "<!DOCTYPE html><html dir=\"rtl\"><head>"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
                + "<style>"
                + "html,body{margin:0;padding:0;background:#000000;height:100%;}"
                + ".wrap{position:relative;width:100%;padding-top:56.25%;}"
                + "iframe{position:absolute;top:0;left:0;width:100%;height:100%;border:0;}"
                + "</style></head><body>"
                + "<div class=\"wrap\">"
                + "<iframe src=\"" + src + "\" "
                + "allow=\"autoplay; encrypted-media; picture-in-picture\" "
                + "allowfullscreen frameborder=\"0\"></iframe>"
                + "</div></body></html>";
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.loadUrl("about:blank");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
