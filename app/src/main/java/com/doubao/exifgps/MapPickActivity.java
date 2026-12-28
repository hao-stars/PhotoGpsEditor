package com.doubao.exifgps;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public class MapPickActivity extends Activity {

    private WebView web;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#E8E8E8"));

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);

        web.addJavascriptInterface(new Bridge(), "AndroidBridge");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                Intent i = getIntent();
                goTo(i.getDoubleExtra("lat", 39.0842),
                        i.getDoubleExtra("lon", 117.2009),
                        i.getFloatExtra("zoom", 12f));
                String q = i.getStringExtra("q");
                if (q != null && !q.trim().isEmpty()) {
                    final String kw = q.trim();
                    new Thread(() -> doSearch(kw)).start();
                }
            }
        });

        setContentView(web, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        web.loadUrl("file:///android_asset/map.html");
    }

    @Override
    public void onBackPressed() {
        setResult(RESULT_CANCELED);
        finish();
    }

    private void goTo(double lat, double lon, float zoom) {
        String js = String.format(java.util.Locale.US, "setPos(%.6f, %.6f, %.1f)", lat, lon, zoom);
        web.evaluateJavascript(js, null);
    }

    class Bridge {
        @JavascriptInterface
        public void onPick(final double lat, final double lon) {
            runOnUiThread(() -> {
                Intent d = new Intent();
                d.putExtra("lat", lat);
                d.putExtra("lon", lon);
                setResult(RESULT_OK, d);
                finish();
            });
        }

        @JavascriptInterface
        public void search(final String keyword) {
            new Thread(() -> doSearch(keyword)).start();
        }
    }

    private void doSearch(String keyword) {
        try {
            String url = "https://photon.komoot.io/api/?limit=3&q="
                    + java.net.URLEncoder.encode(keyword, "UTF-8");
            java.net.HttpURLConnection c =
                    (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(9000);
            c.setReadTimeout(9000);
            c.setRequestProperty("User-Agent", "ExifGpsWriter/1.0 (Android)");
            java.io.InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            String body = bo.toString("UTF-8");

            org.json.JSONObject root = new org.json.JSONObject(body);
            org.json.JSONArray feats = root.optJSONArray("features");
            if (feats == null || feats.length() == 0) {
                callJs("searchFail('没搜到这个地名')");
                return;
            }
            org.json.JSONObject f0 = feats.getJSONObject(0);
            org.json.JSONArray co = f0.getJSONObject("geometry").getJSONArray("coordinates");
            double lon = co.getDouble(0);
            double lat = co.getDouble(1);

            org.json.JSONObject props = f0.optJSONObject("properties");
            StringBuilder label = new StringBuilder();
            if (props != null) {
                String nm = props.optString("name", "");
                String city = props.optString("city", "");
                String state = props.optString("state", "");
                if (!nm.isEmpty()) label.append(nm);
                if (!city.isEmpty() && !city.equals(nm)) label.append(" ").append(city);
                if (!state.isEmpty() && !state.equals(city)) label.append(" ").append(state);
            }
            callJs("showSearchResult(" + lat + ", " + lon + ", "
                    + org.json.JSONObject.quote(label.toString()) + ")");
        } catch (Exception e) {
            callJs("searchFail('搜索不可用，直接在地图上点选')");
        }
    }

    private void callJs(String js) {
        runOnUiThread(() -> web.evaluateJavascript(js, null));
    }
}
