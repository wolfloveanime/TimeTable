package com.ulan.timetable.utils;

import androidx.annotation.NonNull;

import com.ulan.timetable.model.SibsuGroup;
import com.ulan.timetable.model.SibsuSchedule;

import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Blocking HTTP client for {@code https://timetable.pallada.sibsau.ru/timetable/}. */
public final class SibsuTimetableClient {
    public static final String BASE_URL = "https://timetable.pallada.sibsau.ru";
    public static final String TIMETABLE_URL = BASE_URL + "/timetable/";
    public static final String SEARCH_SCHEDULE_URL = BASE_URL + "/ajax/search_schedule";
    public static final String SOURCE_NAME = "СибГУ: расписание занятий";

    private static final Charset UTF_8 = Charset.forName("UTF-8");
    private static final int CONNECT_TIMEOUT_MS = 30_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final String USER_AGENT = "TimeTable-SibSU-Importer/1";

    private final CookieManager cookieManager = new CookieManager();

    public SibsuTimetableClient() {
        cookieManager.setCookiePolicy(CookiePolicy.ACCEPT_ALL);
    }

    @NonNull
    public List<SibsuGroup> searchGroups(@NonNull String query) throws IOException {
        List<SibsuGroup> groups = new ArrayList<>();
        String trimmedQuery = query.trim();

        try {
            JSONObject params = new JSONObject();
            params.put("query", trimmedQuery);
            JSONObject request = new JSONObject();
            request.put("jsonrpc", "2.0");
            request.put("method", "call");
            request.put("params", params);

            String response = postJson(SEARCH_SCHEDULE_URL, request.toString());
            JSONObject responseObject = new JSONObject(response);
            Object result = responseObject.opt("result");
            if (result == null || result == JSONObject.NULL) {
                return groups;
            }

            JSONArray items;
            if (result instanceof JSONArray) {
                items = (JSONArray) result;
            } else {
                String resultString = result.toString().trim();
                if (resultString.isEmpty()) {
                    return groups;
                }
                items = new JSONArray(resultString);
            }

            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String name = item.optString("name", "").trim();
                int id = item.optInt("id", -1);
                if (!name.isEmpty() && id >= 0) {
                    groups.add(new SibsuGroup(id, name));
                }
            }
        } catch (org.json.JSONException e) {
            throw new IOException("Could not read SibSU group list", e);
        }
        return groups;
    }

    @NonNull
    public SibsuSchedule fetchSchedule(@NonNull SibsuGroup group) throws IOException {
        String scheduleUrl = resolveScheduleUrl(group);
        String html = httpGet(scheduleUrl);
        try {
            SibsuSchedule schedule = SibsuTimetableParser.parse(html);
            boolean teacherSchedule = scheduleUrl.contains("/timetable/professor/");
            return new SibsuSchedule(schedule.getFirstWeek(), schedule.getSecondWeek(),
                    schedule.getSession(), teacherSchedule);
        } catch (RuntimeException e) {
            throw new IOException("Could not parse SibSU schedule for " + group.getName(), e);
        }
    }

    @NonNull
    private String resolveScheduleUrl(@NonNull SibsuGroup group) throws IOException {
        String landingPage = httpGet(TIMETABLE_URL);
        Element csrfElement = Jsoup.parse(landingPage, TIMETABLE_URL)
                .selectFirst("input[name=csrf_token][type=hidden]");
        if (csrfElement == null || csrfElement.attr("value").isEmpty()) {
            throw new IOException("SibSU CSRF token was not found");
        }

        String form = "query=" + formEncode(group.getName())
                + "&search="
                + "&id=" + formEncode(Integer.toString(group.getId()))
                + "&csrf_token=" + formEncode(csrfElement.attr("value"));

        URL requestUrl;
        try {
            requestUrl = new URL(TIMETABLE_URL);
        } catch (java.net.MalformedURLException e) {
            throw new IOException(e);
        }

        HttpURLConnection connection = openConnection(requestUrl, "POST");
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
            connection.setRequestProperty("Referer", TIMETABLE_URL);
            byte[] body = form.getBytes(UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            OutputStream output = connection.getOutputStream();
            try {
                output.write(body);
            } finally {
                output.close();
            }

            int status = connection.getResponseCode();
            rememberCookies(requestUrl, connection);
            String location = connection.getHeaderField("Location");
            if (location == null || location.trim().isEmpty()) {
                throw new IOException("SibSU did not return a schedule address (HTTP " + status + ")");
            }

            URL resolvedUrl;
            try {
                resolvedUrl = new URL(requestUrl, location.trim());
            } catch (java.net.MalformedURLException e) {
                throw new IOException("Invalid SibSU schedule address", e);
            }

            String protocol = resolvedUrl.getProtocol();
            if ("http".equalsIgnoreCase(protocol)) {
                try {
                    resolvedUrl = new URL(resolvedUrl.toString().replaceFirst("^http://", "https://"));
                } catch (java.net.MalformedURLException e) {
                    throw new IOException("Invalid SibSU schedule address", e);
                }
            } else if (!"https".equalsIgnoreCase(protocol)) {
                throw new IOException("Unsupported SibSU schedule protocol");
            }

            String baseHost = requestUrl.getHost();
            if (!baseHost.equalsIgnoreCase(resolvedUrl.getHost())) {
                throw new IOException("SibSU returned a schedule address on another host");
            }
            return resolvedUrl.toString();
        } finally {
            connection.disconnect();
        }
    }

    @NonNull
    private String postJson(@NonNull String urlString, @NonNull String bodyString) throws IOException {
        URL url;
        try {
            url = new URL(urlString);
        } catch (java.net.MalformedURLException e) {
            throw new IOException(e);
        }

        HttpURLConnection connection = openConnection(url, "POST");
        try {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Accept", "application/json");
            byte[] body = bodyString.getBytes(UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            OutputStream output = connection.getOutputStream();
            try {
                output.write(body);
            } finally {
                output.close();
            }

            int status = connection.getResponseCode();
            rememberCookies(url, connection);
            if (status < 200 || status >= 300) {
                throw new IOException("SibSU HTTP " + status + " for " + urlString);
            }
            return readResponse(connection.getInputStream());
        } finally {
            connection.disconnect();
        }
    }

    @NonNull
    private String httpGet(@NonNull String urlString) throws IOException {
        URL url;
        try {
            url = new URL(urlString);
        } catch (java.net.MalformedURLException e) {
            throw new IOException(e);
        }

        HttpURLConnection connection = openConnection(url, "GET");
        try {
            connection.setRequestProperty("Accept", "text/html,application/json");
            int status = connection.getResponseCode();
            rememberCookies(url, connection);
            if (status < 200 || status >= 300) {
                throw new IOException("SibSU HTTP " + status + " for " + urlString);
            }
            return readResponse(connection.getInputStream());
        } finally {
            connection.disconnect();
        }
    }

    @NonNull
    private HttpURLConnection openConnection(@NonNull URL url, @NonNull String method) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("User-Agent", USER_AGENT);
        connection.setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9");
        applyCookies(url, connection);
        return connection;
    }

    private void applyCookies(@NonNull URL url, @NonNull HttpURLConnection connection) throws IOException {
        MapCookies cookies = readCookieHeader(url);
        if (!cookies.header.isEmpty()) {
            connection.setRequestProperty("Cookie", cookies.header);
        }
    }

    @NonNull
    private MapCookies readCookieHeader(@NonNull URL url) throws IOException {
        try {
            URI uri = url.toURI();
            List<String> values = cookieManager.get(uri, Collections.<String, List<String>>emptyMap())
                    .get("Cookie");
            if (values == null || values.isEmpty()) {
                return new MapCookies("");
            }
            StringBuilder result = new StringBuilder();
            for (String value : values) {
                if (result.length() > 0) {
                    result.append("; ");
                }
                result.append(value);
            }
            return new MapCookies(result.toString());
        } catch (URISyntaxException e) {
            throw new IOException(e);
        }
    }

    private void rememberCookies(@NonNull URL url, @NonNull HttpURLConnection connection) throws IOException {
        try {
            cookieManager.put(url.toURI(), connection.getHeaderFields());
        } catch (URISyntaxException e) {
            throw new IOException(e);
        }
    }

    @NonNull
    private static String formEncode(@NonNull String value) throws IOException {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IOException(e);
        }
    }

    @NonNull
    private static String readResponse(@NonNull InputStream inputStream) throws IOException {
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), UTF_8);
        } finally {
            inputStream.close();
        }
    }

    private static final class MapCookies {
        @NonNull
        final String header;

        MapCookies(@NonNull String header) {
            this.header = header;
        }
    }
}
