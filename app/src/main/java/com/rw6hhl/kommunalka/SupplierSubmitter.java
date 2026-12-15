package com.rw6hhl.kommunalka;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Отправка показаний на сайт поставщика через API СКЭ (lk.ske.ru). */
public final class SupplierSubmitter {
    private static final String API_URL = "https://lk.ske.ru/api";

    private SupplierSubmitter() {
    }

    public static class Result {
        public boolean ok;
        public String message = "";

        public Result(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private static String readStream(InputStream in) throws IOException {
        try {
            if (in == null) return "";
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int len;
            while ((len = in.read(buffer)) > 0) out.write(buffer, 0, len);
            return new String(out.toByteArray(), "UTF-8");
        } finally {
            if (in != null) in.close();
        }
    }

    private static String requestMessage(HttpURLConnection connection, int code) {
        try {
            InputStream in = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String text = readStream(in);
            if (text != null && text.trim().length() > 0) {
                try {
                    JSONObject data = new JSONObject(text);
                    for (String key : new String[]{"message", "error", "detail", "details"}) {
                        if (data.has(key) && !data.isNull(key)) {
                            return data.optString(key, text);
                        }
                    }
                } catch (Exception ignored) {
                }
                return text.length() > 300 ? text.substring(0, 300) : text;
            }
        } catch (Exception ignored) {
        }
        return "HTTP " + code;
    }

    private static HttpURLConnection open(String url, String method, String token) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(25000);
        connection.setReadTimeout(40000);
        connection.setRequestProperty("User-Agent", "Kommunalka-Android");
        connection.setRequestProperty("Accept", "application/json");
        if (token != null && token.length() > 0) {
            connection.setRequestProperty("Authorization", "Bearer " + token);
        }
        return connection;
    }

    private static String postJson(String url, String token, String body) throws IOException {
        HttpURLConnection connection = open(url, "POST", token);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        byte[] bytes = body.getBytes("UTF-8");
        connection.setFixedLengthStreamingMode(bytes.length);
        OutputStream out = connection.getOutputStream();
        try {
            out.write(bytes);
            out.flush();
        } finally {
            out.close();
        }
        int code = connection.getResponseCode();
        if (code == 401) {
            connection.disconnect();
            throw new IOException("Неверный логин или пароль СКЭ");
        }
        if (code < 200 || code >= 300) {
            String msg = requestMessage(connection, code);
            connection.disconnect();
            throw new IOException("СКЭ HTTP " + code + ": " + msg);
        }
        InputStream in = connection.getInputStream();
        try {
            return readStream(in);
        } finally {
            connection.disconnect();
        }
    }

    /** Отправляет текущее показание электроэнергии (однотарифный счётчик). */
    public static Result submitElectricity(Service service, String login, String password, double currentReading) {
        try {
            String username = login == null ? "" : login.trim();
            if (username.length() == 0) username = service.accountNumber;
            if (username.length() == 0) return new Result(false, "не указан лицевой счёт или логин");
            if (password == null || password.length() == 0) return new Result(false, "не указан пароль в «Настройках»");

            JSONObject authBody = new JSONObject();
            authBody.put("username", username);
            authBody.put("password", password);
            String authText = postJson(API_URL + "/auth/signin", null, authBody.toString());
            JSONObject auth = new JSONObject(authText);
            String token = auth.optString("token", "");
            if (token.length() == 0) return new Result(false, "СКЭ не вернул токен авторизации");
            Object idValue = auth.opt("id");
            if ((idValue == null || idValue == JSONObject.NULL) && auth.optJSONObject("user") != null) {
                idValue = auth.optJSONObject("user").opt("id");
            }
            if (idValue == null || idValue == JSONObject.NULL) return new Result(false, "СКЭ не вернул идентификатор пользователя");

            Date now = new Date();
            JSONObject payload = new JSONObject();
            payload.put("userId", String.valueOf(idValue));
            payload.put("period", new SimpleDateFormat("yyyyMMdd", Locale.US).format(now));
            payload.put("indicationDate", new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(now));
            payload.put("indicationValue", String.valueOf(Math.round(currentReading)));
            payload.put("indicationValueNight", "0");

            String resultText = postJson(API_URL + "/indications", token, payload.toString());
            String message = "Показание передано в СКЭ";
            try {
                JSONObject result = new JSONObject(resultText);
                if (result.has("message") && !result.isNull("message")) message = result.optString("message", message);
            } catch (Exception ignored) {
            }
            return new Result(true, message);
        } catch (IOException e) {
            String msg = e.getMessage() == null ? "ошибка сети" : e.getMessage();
            if (msg.contains("409") || msg.contains("INDICATION_ALREADY_EXISTS")) {
                return new Result(false, "показание за эти сутки уже передано");
            }
            if (msg.contains("INDICATION_DEADLINE")) {
                return new Result(false, "срок передачи показаний истёк");
            }
            if (msg.startsWith("СКЭ HTTP") || msg.startsWith("Неверный") || msg.startsWith("СКЭ не")) {
                return new Result(false, msg);
            }
            return new Result(false, "не удалось связаться с lk.ske.ru: " + msg);
        } catch (Exception e) {
            return new Result(false, "ошибка отправки в СКЭ: " + e.getMessage());
        }
    }
}
