package com.doubao.exifgps;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 坐标 → 地名（photon/OSM，返回中文原生名，无需 key） */
final class Geo {

    private static final Map<String, String> CACHE = new HashMap<>();

    private Geo() {
    }

    static String reverse(double lat, double lon) {
        String key = String.format(Locale.US, "%.4f,%.4f", lat, lon);
        synchronized (CACHE) {
            if (CACHE.containsKey(key)) return CACHE.get(key);
        }

        String out = null;
        HttpURLConnection c = null;
        try {
            URL u = new URL(String.format(Locale.US,
                    "https://photon.komoot.io/reverse?limit=1&lat=%.6f&lon=%.6f", lat, lon));
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setRequestProperty("User-Agent", "ExifGpsWriter/1.8");

            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();

            JSONObject root = new JSONObject(new String(bo.toByteArray(), StandardCharsets.UTF_8));
            JSONArray fs = root.optJSONArray("features");
            if (fs != null && fs.length() > 0) {
                JSONObject p = fs.getJSONObject(0).optJSONObject("properties");
                if (p != null) {
                    List<String> parts = new ArrayList<>();
                    put(parts, p.optString("state", ""));
                    put(parts, p.optString("city", ""));
                    put(parts, p.optString("county", ""));
                    put(parts, p.optString("district", ""));
                    put(parts, p.optString("street", ""));
                    put(parts, p.optString("name", ""));
                    if (!parts.isEmpty()) out = join(parts);
                }
            }
        } catch (Exception ignore) {
        } finally {
            if (c != null) try { c.disconnect(); } catch (Exception ignore) {}
        }

        synchronized (CACHE) {
            CACHE.put(key, out);
        }
        return out;
    }

    private static void put(List<String> parts, String v) {
        if (v == null) return;
        v = v.trim();
        if (v.isEmpty()) return;
        if (parts.contains(v)) return;
        parts.add(v);
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String s : parts) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(s);
        }
        return sb.toString();
    }
}
