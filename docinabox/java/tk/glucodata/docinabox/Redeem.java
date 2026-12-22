/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see Sugar.java). */
package tk.glucodata.docinabox;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Redeems a pairing code: POST /v1/device-pairing/redeem (no key). The server returns a device
 * token for this phone and this patient only, the first name the patient chose to show, and this
 * phone's own Nightscout address; the token is the Nightscout secret there.
 */
public final class Redeem {
    private Redeem() {}

    public abstract static class Result {}

    public static final class Ok extends Result {
        public final String token;
        public final String patientName;     // may be null: the patient chose no name
        public final String nightscoutUrl;
        /** The patient's account marker (32 lowercase hex), or null: tells two accounts apart. Never logged. */
        public final String accountMarker;

        Ok(String token, String patientName, String nightscoutUrl, String accountMarker) {
            this.token = token;
            this.patientName = patientName;
            this.nightscoutUrl = nightscoutUrl;
            this.accountMarker = accountMarker;
        }
    }

    /** The server said no (wrong, used or expired code; a code for the ring app). Do not retry. */
    public static final class Refused extends Result {
        public final String message;
        Refused(String message) { this.message = message; }
    }

    /** Network or server trouble: try again later. */
    public static final class TryLater extends Result {
        public final String reason;
        TryLater(String reason) { this.reason = reason; }
    }

    static String requestBody(String code, String deviceId, String model, String firmware) {
        try {
            return new JSONObject()
                    .put("code", code)
                    .put("device_id", deviceId)
                    .put("model", model)
                    .put("firmware", firmware)
                    .put("device_type", "cgm")
                    .toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Turns the server's answer into a result. Pure, so it is unit-tested. */
    static Result classify(int status, String body) {
        if (status == 201) {
            try {
                JSONObject o = new JSONObject(body);
                String token = o.optString("device_token", "");
                JSONObject ns = o.optJSONObject("nightscout");
                String url = ns == null ? null : PairingCode.serverOrNull(ns.optString("base_url", ""));
                if (!token.startsWith("dbx_d_") || url == null || !"cgm".equals(o.optString("device_type"))) {
                    return new Refused("This code is not for DocInABox Sugar. Make a new code on your DocInABox page.");
                }
                String name = o.isNull("patient_name") ? null : o.optString("patient_name", null);
                return new Ok(token, name == null || name.isEmpty() ? null : name, url, marker(o.opt("account_marker")));
            } catch (JSONException e) {
                return new TryLater("unexpected answer from the server");
            }
        }
        if (status == 404 || status == 409 || status == 422 || status == 429) {
            String detail = null;
            try {
                Object d = new JSONObject(body).opt("detail");
                if (d instanceof String) detail = (String) d;
            } catch (JSONException ignored) {
                // fall back below
            }
            if (detail == null || detail.isEmpty()) {
                detail = status == 429 ? "Too many attempts. Wait a few minutes and try again."
                        : "This pairing code is not valid. It may have expired or been used already.";
            }
            return new Refused(detail);
        }
        return status >= 500 ? new TryLater("server error " + status) : new Refused("The server refused the code (HTTP " + status + ").");
    }

    /** The account marker if it is exactly 32 lowercase hex characters; anything else is none. */
    static String marker(Object value) {
        return value instanceof String && ((String) value).matches("[0-9a-f]{32}") ? (String) value : null;
    }

    /** Blocking network call: run it off the main thread. */
    public static Result redeem(String server, String code, String deviceId, String model, String firmware) {
        // Every pairing request goes through here: QR, typed code and a server remembered by an older version.
        if (PairingCode.serverOrNull(server) == null) return new Refused(PairingCode.NOT_SECURE);
        HttpURLConnection c = null;
        try {
            byte[] body = requestBody(code, deviceId, model, firmware).getBytes(StandardCharsets.UTF_8);
            c = (HttpURLConnection) new URL(server + "/v1/device-pairing/redeem").openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            String ua = Sugar.userAgentOrNull();
            if (ua != null) c.setRequestProperty("User-Agent", ua);
            try (OutputStream out = c.getOutputStream()) {
                out.write(body);
            }
            int status = c.getResponseCode();
            InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
            return classify(status, in == null ? "" : read(in));
        } catch (Exception e) {
            return new TryLater(e.getClass().getSimpleName());
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String read(InputStream in) throws java.io.IOException {
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            int total = 0;
            while ((n = s.read(buf)) > 0 && total < 64 * 1024) {
                out.write(buf, 0, n);
                total += n;
            }
            return out.toString("UTF-8");
        }
    }
}
