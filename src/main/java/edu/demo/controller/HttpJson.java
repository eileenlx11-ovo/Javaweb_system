package edu.demo.controller;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import edu.demo.service.ApiException;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class HttpJson {
    static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private HttpJson() {}

    static String cookie(HttpServletRequest req, String name) {
        String value = null;
        if (req.getCookies() != null) {
            for (Cookie cookie : req.getCookies()) {
                if (cookie.getName().equals(name)) {
                    if (value != null) return null;
                    value = cookie.getValue();
                }
            }
        }
        return value;
    }

    static void setCookie(HttpServletRequest req, HttpServletResponse res, String name, String value, int age) {
        Cookie cookie = new Cookie(name, value);
        cookie.setPath(req.getContextPath().isEmpty() ? "/" : req.getContextPath());
        cookie.setHttpOnly(true);
        cookie.setSecure(req.isSecure());
        cookie.setMaxAge(age);
        res.addCookie(cookie);
    }

    static void keys(JsonObject object, String... allowed) {
        if (!new HashSet<>(Arrays.asList(allowed)).containsAll(object.keySet())) bad("请求包含不支持的字段。");
    }

    static String string(JsonObject object, String key, int max) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) bad("请填写有效的 " + key + "。");
        String text = value.getAsString();
        if (text.isBlank() || text.length() > max) bad(key + " 不能为空或过长。");
        return text;
    }

    static String optString(JsonObject object, String key, int max) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) return "";
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) bad(key + " 必须为文本。");
        String text = value.getAsString().trim();
        if (text.length() > max) bad(key + " 长度超出限制。");
        return text;
    }

    static String optionalPassword(JsonObject object, String key) {
        var value = object.get(key);
        if (value == null || value.isJsonNull()) return "";
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) bad(key + " 必须为文本。");
        return value.getAsString().isEmpty() ? "" : string(object, key, 64);
    }

    static boolean optBool(JsonObject object, String key, boolean def) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) return def;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) bad(key + " 必须为布尔值。");
        return value.getAsBoolean();
    }

    static int integer(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) bad(key + " 必须为数字。");
        try { return value.getAsBigDecimal().intValueExact(); } catch (NumberFormatException | ArithmeticException e) { bad(key + " 必须为整数。"); return 0; }
    }

    static int optInt(JsonObject object, String key, int def) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) return def;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) bad(key + " 必须为数字。");
        try { return value.getAsBigDecimal().intValueExact(); } catch (NumberFormatException | ArithmeticException e) { bad(key + " 必须为整数。"); return def; }
    }

    static long longVal(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) bad(key + " 必须为时间戳数字。");
        try { return value.getAsBigDecimal().longValueExact(); } catch (NumberFormatException | ArithmeticException e) { bad(key + " 必须为长整型。"); return 0; }
    }

    static String parameter(HttpServletRequest req, String name, int max) {
        String[] values = req.getParameterValues(name);
        if (values == null) return "";
        if (values.length != 1 || values[0].length() > max) bad("查询参数不正确。");
        return values[0].trim();
    }

    static void bad(String message) { throw new ApiException(400, "invalid_request", message); }

    static JsonObject body(HttpServletRequest req) throws IOException {
        String type = req.getContentType();
        if (type == null || !type.split(";")[0].trim().equalsIgnoreCase("application/json")) {
            throw new ApiException(415, "json_required", "请使用 application/json 提交请求。");
        }
        byte[] bytes = req.getInputStream().readNBytes(65537);
        if (bytes.length > 65536) throw new ApiException(413, "request_too_large", "请求内容过长。");
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
            JsonReader reader = new JsonReader(new StringReader(text));
            reader.setStrictness(Strictness.STRICT);
            if (reader.peek() != JsonToken.BEGIN_OBJECT) bad("JSON 请求必须是对象。");
            JsonObject result = readValue(reader, 0).getAsJsonObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) bad("JSON 后不能附带其他内容。");
            return result;
        } catch (JsonParseException | IllegalStateException | IOException e) {
            throw new ApiException(400, "invalid_json", "JSON 格式不正确，请检查请求内容。");
        }
    }

    private static JsonElement readValue(JsonReader reader, int depth) throws IOException {
        if (depth > 64) bad("JSON 嵌套层数过多。");
        if (reader.peek() == JsonToken.BEGIN_OBJECT) {
            reader.beginObject();
            JsonObject object = new JsonObject();
            while (reader.hasNext()) {
                String key = reader.nextName();
                if (object.has(key)) bad("JSON 字段不能重复。");
                object.add(key, readValue(reader, depth + 1));
            }
            reader.endObject();
            return object;
        }
        if (reader.peek() == JsonToken.BEGIN_ARRAY) {
            reader.beginArray();
            JsonArray array = new JsonArray();
            while (reader.hasNext()) array.add(readValue(reader, depth + 1));
            reader.endArray();
            return array;
        }
        return JsonParser.parseReader(reader);
    }

    static void send(HttpServletResponse res, int status, Object body, boolean head) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json;charset=UTF-8");
        if (!head) res.getWriter().write(JSON.toJson(body));
    }

    static void failure(HttpServletRequest req, HttpServletResponse res, Exception e) throws IOException {
        AuditContext audit = AuditContext.of(req);
        if (e instanceof ApiException problem) {
            audit.detail = problem.getMessage();
            error(res, problem.status, problem.code, problem.getMessage());
        } else if (AppContext.databaseFailure(e)) {
            audit.detail = "数据库操作异常";
            req.getServletContext().log("数据库请求失败", e);
            error(res, 503, "database_unavailable", "数据服务暂时不可用，请稍后再试。");
        } else {
            audit.detail = "系统内部异常";
            req.getServletContext().log("API 请求失败", e);
            error(res, 500, "server_error", "系统暂时无法处理操作，请稍后再试。");
        }
    }

    static void clearCookies(HttpServletRequest req, HttpServletResponse res) {
        setCookie(req, res, "STUDENT_SESSION", "", 0);
        setCookie(req, res, "REMEMBER_STUDENT", "", 0);
    }

    static void error(HttpServletResponse res, int status, String code, String message) throws IOException {
        if (status == 401) res.setHeader("WWW-Authenticate", "Session realm=\"student-registration\"");
        send(res, status, Map.of("error", Map.of("status", status, "code", code, "message", message)), false);
    }
}
