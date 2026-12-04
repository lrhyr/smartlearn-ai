package chapter9;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * 控制层 + 启动类。
 * 演示版用 JDK 自带的 HttpServer 替代 Tomcat，路由分发等价于 web.xml 中的 servlet-mapping。
 */
public class App {

    static final int PORT = Integer.parseInt(System.getProperty("port", "8099"));
    static final boolean DEMO = Boolean.getBoolean("demo");
    static final Map<String, Integer> SESSIONS = new ConcurrentHashMap<>();
    static Path webDir = Paths.get(System.getProperty("web.dir", "web"));

    public static void main(String[] args) throws Exception {
        Store.init();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
        server.createContext("/", App::handle);
        server.setExecutor(Executors.newFixedThreadPool(16));
        server.start();
        System.out.println("SMARTLEARN_READY http://127.0.0.1:" + PORT + "/login");
        System.out.flush();
    }

    static void handle(HttpExchange ex) {
        try {
            route(ex);
        } catch (Exception e) {
            e.printStackTrace();
            try {
                send(ex, 500, "text/plain; charset=utf-8", "服务器内部错误：" + e);
            } catch (Exception ignore) {
            }
        } finally {
            ex.close();
        }
    }

    /* ---------------- 路由 ---------------- */

    static void route(HttpExchange ex) throws Exception {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        Map<String, String> q = query(ex.getRequestURI().getRawQuery());

        if (path.startsWith("/static/")) {
            staticFile(ex, path.substring(8));
            return;
        }

        if (path.equals("/login")) {
            if ("POST".equals(method)) {
                Map<String, String> f = form(ex);
                Store.User u = Store.auth(f.getOrDefault("username", ""), f.getOrDefault("password", ""));
                if (u == null) {
                    redirect(ex, "/login?e=1");
                    return;
                }
                String sid = UUID.randomUUID().toString().replace("-", "");
                SESSIONS.put(sid, u.id);
                ex.getResponseHeaders().add("Set-Cookie", "SL_SID=" + sid + "; Path=/; HttpOnly");
                redirect(ex, "/");
                return;
            }
            send(ex, 200, "text/html; charset=utf-8", Pages.login(q.containsKey("e")));
            return;
        }

        if (path.equals("/logout")) {
            String sid = cookie(ex, "SL_SID");
            if (sid != null) SESSIONS.remove(sid);
            ex.getResponseHeaders().add("Set-Cookie", "SL_SID=; Path=/; Max-Age=0");
            redirect(ex, "/login");
            return;
        }

        Integer uid = currentUser(ex);
        if (uid == null && DEMO) uid = 1;              // 演示模式：自动以管理员身份进入
        if (uid == null) {
            redirect(ex, "/login");
            return;
        }
        Store.User u = Store.user(uid);
        if (u == null) {
            redirect(ex, "/login");
            return;
        }

        switch (path) {
            case "/":
                send(ex, 200, "text/html; charset=utf-8", Pages.dashboard(u));
                break;
            case "/knowledge":
                send(ex, 200, "text/html; charset=utf-8", Pages.knowledge(u));
                break;
            case "/ask":
                send(ex, 200, "text/html; charset=utf-8", Pages.ask(u));
                break;
            case "/history":
                send(ex, 200, "text/html; charset=utf-8", Pages.history(u));
                break;
            case "/api/knowledge":
                send(ex, 200, "application/json; charset=utf-8",
                        Store.knowledgeJson(Store.knowledge(q.get("q"), q.get("category"))));
                break;
            case "/api/knowledge/save": {
                Map<String, String> f = form(ex);
                int id = parseInt(f.get("id"), 0);
                Store.saveKnowledge(id, f.getOrDefault("title", ""), f.getOrDefault("category", "其他"),
                        f.getOrDefault("content", ""), u.realName);
                send(ex, 200, "application/json; charset=utf-8", "{\"ok\":true}");
                break;
            }
            case "/api/knowledge/delete": {
                Map<String, String> f = form(ex);
                Store.deleteKnowledge(parseInt(f.get("id"), 0));
                send(ex, 200, "application/json; charset=utf-8", "{\"ok\":true}");
                break;
            }
            case "/api/sessions":
                send(ex, 200, "application/json; charset=utf-8", Store.sessionsJson(Store.sessions(uid)));
                break;
            case "/api/messages":
                send(ex, 200, "application/json; charset=utf-8",
                        Store.messagesJson(Store.messages(parseInt(q.get("sid"), 0))));
                break;
            case "/api/session/delete": {
                Map<String, String> f = form(ex);
                Store.deleteSession(parseInt(f.get("id"), 0));
                send(ex, 200, "application/json; charset=utf-8", "{\"ok\":true}");
                break;
            }
            case "/api/ask":
                streamAsk(ex, q.getOrDefault("q", ""), parseInt(q.get("sid"), 0), uid);
                break;
            default:
                send(ex, 404, "text/plain; charset=utf-8", "404 Not Found");
        }
    }

    /* ---------------- 流式问答 ---------------- */

    static void streamAsk(HttpExchange ex, String question, int sid, int uid) throws Exception {
        ex.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        ex.getResponseHeaders().set("Connection", "keep-alive");
        ex.sendResponseHeaders(200, 0);
        OutputStream os = ex.getResponseBody();

        if (question.isBlank()) {
            writeEvent(os, "data: [DONE]\n\n");
            return;
        }

        if (sid <= 0) sid = Store.createSession(uid, question);
        Store.addMessage(sid, "user", question, null);
        writeEvent(os, "event: meta\ndata: " + sid + "\n\n");

        List<Rag.Hit> hits = Rag.search(question, 3);
        boolean hit = !hits.isEmpty() && hits.get(0).score > 0.06;
        String answer;
        if (!hit) {
            answer = "抱歉，知识库里暂时没有收录与这个问题相关的内容。你可以换一种问法，"
                    + "或者联系管理员在「知识库管理」中补充相应条目。";
        } else {
            answer = Rag.compose(question, hits);
            StringBuilder refs = new StringBuilder();
            int used = (hits.size() > 1 && hits.get(1).score > 0.18) ? 2 : 1;
            for (int i = 0; i < used; i++) {
                if (i > 0) refs.append("||");
                refs.append(hits.get(i).doc.title);
            }
            writeEvent(os, "event: cites\ndata: " + refs + "\n\n");
        }

        Store.addMessage(sid, "assistant", answer, null);

        String flat = answer.replace("\r", "");
        for (int i = 0; i < flat.length(); ) {
            int step = Math.min(4, flat.length() - i);
            String piece = flat.substring(i, i + step).replace("\n", "\\n");
            writeEvent(os, "data: " + piece + "\n\n");
            i += step;
            Thread.sleep(12);
        }
        writeEvent(os, "data: [DONE]\n\n");
        os.flush();
    }

    static void writeEvent(OutputStream os, String s) throws IOException {
        os.write(s.getBytes(StandardCharsets.UTF_8));
        os.flush();
    }

    /* ---------------- 工具 ---------------- */

    static Integer currentUser(HttpExchange ex) {
        String sid = cookie(ex, "SL_SID");
        return sid == null ? null : SESSIONS.get(sid);
    }

    static String cookie(HttpExchange ex, String name) {
        List<String> hs = ex.getRequestHeaders().get("Cookie");
        if (hs == null) return null;
        for (String h : hs) {
            for (String part : h.split(";")) {
                String[] kv = part.trim().split("=", 2);
                if (kv.length == 2 && kv[0].equals(name)) return kv[1];
            }
        }
        return null;
    }

    static Map<String, String> query(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null || raw.isEmpty()) return m;
        for (String kv : raw.split("&")) {
            String[] p = kv.split("=", 2);
            if (p.length == 2) m.put(decode(p[0]), decode(p[1]));
        }
        return m;
    }

    static Map<String, String> form(HttpExchange ex) throws IOException {
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        return query(body);
    }

    static String decode(String s) {
        try {
            return URLDecoder.decode(s, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return s;
        }
    }

    static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return def;
        }
    }

    static void send(HttpExchange ex, int code, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(b);
        }
    }

    static void redirect(HttpExchange ex, String to) throws IOException {
        ex.getResponseHeaders().add("Location", to);
        ex.sendResponseHeaders(302, -1);
    }

    static void staticFile(HttpExchange ex, String name) throws IOException {
        Path p = webDir.resolve(name).normalize();
        if (!p.startsWith(webDir) || !Files.exists(p)) {
            send(ex, 404, "text/plain; charset=utf-8", "404");
            return;
        }
        String type = name.endsWith(".css") ? "text/css; charset=utf-8"
                : name.endsWith(".js") ? "application/javascript; charset=utf-8"
                : "application/octet-stream";
        byte[] b = Files.readAllBytes(p);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "max-age=60");
        ex.sendResponseHeaders(200, b.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(b);
        }
    }
}
