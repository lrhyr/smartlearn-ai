package chapter9;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 数据层：负责用户、知识库、会话、消息的持久化。
 * 演示版采用 TSV 文本存储，接口与 JDBC 版 DAO 保持一致，便于替换为 MySQL。
 */
public class Store {

    public static class User {
        public int id;
        public String username, password, realName;
        public int role;              // 0 学生 1 教师 2 管理员
    }

    public static class Knowledge {
        public int id;
        public String title, category, content, author, updated;
    }

    public static class ChatSession {
        public int id, userId;
        public String title, createdAt;
    }

    public static class Message {
        public int id, sessionId;
        public String role, content, refs, createdAt;
    }

    static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    static Path dir;
    static List<User> users = new ArrayList<>();
    static List<Knowledge> knowledge = new ArrayList<>();
    static List<ChatSession> sessions = new ArrayList<>();
    static List<Message> messages = new ArrayList<>();
    static int kSeq = 1, sSeq = 1, mSeq = 1;

    public static synchronized void init() throws IOException {
        String base = System.getProperty("data.dir", "data");
        dir = Paths.get(base);
        Files.createDirectories(dir);
        if (Files.exists(dir.resolve("knowledge.tsv"))) {
            load();
        } else {
            seed();
            save();
        }
    }

    /* ---------------- 读写 ---------------- */

    static String now() {
        return LocalDateTime.now().format(FMT);
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "");
    }

    static String unesc(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 't') sb.append('\t');
                else if (n == 'n') sb.append('\n');
                else sb.append(n);
            } else sb.append(c);
        }
        return sb.toString();
    }

    static String join(Object... parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append('\t');
            sb.append(esc(String.valueOf(parts[i])));
        }
        return sb.toString();
    }

    static String[] split(String line) {
        String[] raw = line.split("\t", -1);
        String[] out = new String[raw.length];
        for (int i = 0; i < raw.length; i++) out[i] = unesc(raw[i]);
        return out;
    }

    static void save() throws IOException {
        List<String> u = new ArrayList<>();
        for (User x : users) u.add(join(x.id, x.username, x.password, x.realName, x.role));
        Files.write(dir.resolve("users.tsv"), u, StandardCharsets.UTF_8);

        List<String> k = new ArrayList<>();
        for (Knowledge x : knowledge) k.add(join(x.id, x.title, x.category, x.content, x.author, x.updated));
        Files.write(dir.resolve("knowledge.tsv"), k, StandardCharsets.UTF_8);

        List<String> s = new ArrayList<>();
        for (ChatSession x : sessions) s.add(join(x.id, x.userId, x.title, x.createdAt));
        Files.write(dir.resolve("sessions.tsv"), s, StandardCharsets.UTF_8);

        List<String> m = new ArrayList<>();
        for (Message x : messages) m.add(join(x.id, x.sessionId, x.role, x.content, x.refs, x.createdAt));
        Files.write(dir.resolve("messages.tsv"), m, StandardCharsets.UTF_8);
    }

    static void load() throws IOException {
        users.clear(); knowledge.clear(); sessions.clear(); messages.clear();
        for (String line : Files.readAllLines(dir.resolve("users.tsv"), StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            String[] f = split(line);
            User u = new User();
            u.id = Integer.parseInt(f[0]); u.username = f[1]; u.password = f[2];
            u.realName = f[3]; u.role = Integer.parseInt(f[4]);
            users.add(u);
        }
        for (String line : Files.readAllLines(dir.resolve("knowledge.tsv"), StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            String[] f = split(line);
            Knowledge k = new Knowledge();
            k.id = Integer.parseInt(f[0]); k.title = f[1]; k.category = f[2];
            k.content = f[3]; k.author = f[4]; k.updated = f[5];
            knowledge.add(k);
            kSeq = Math.max(kSeq, k.id + 1);
        }
        if (Files.exists(dir.resolve("sessions.tsv"))) {
            for (String line : Files.readAllLines(dir.resolve("sessions.tsv"), StandardCharsets.UTF_8)) {
                if (line.isBlank()) continue;
                String[] f = split(line);
                ChatSession s = new ChatSession();
                s.id = Integer.parseInt(f[0]); s.userId = Integer.parseInt(f[1]);
                s.title = f[2]; s.createdAt = f[3];
                sessions.add(s);
                sSeq = Math.max(sSeq, s.id + 1);
            }
        }
        if (Files.exists(dir.resolve("messages.tsv"))) {
            for (String line : Files.readAllLines(dir.resolve("messages.tsv"), StandardCharsets.UTF_8)) {
                if (line.isBlank()) continue;
                String[] f = split(line);
                Message m = new Message();
                m.id = Integer.parseInt(f[0]); m.sessionId = Integer.parseInt(f[1]);
                m.role = f[2]; m.content = f[3]; m.refs = f[4]; m.createdAt = f[5];
                messages.add(m);
                mSeq = Math.max(mSeq, m.id + 1);
            }
        }
    }

    /* ---------------- 业务方法 ---------------- */

    public static User auth(String username, String password) {
        for (User u : users) {
            if (u.username.equals(username) && u.password.equals(password)) return u;
        }
        return null;
    }

    public static User user(int id) {
        for (User u : users) if (u.id == id) return u;
        return null;
    }

    public static List<Knowledge> knowledge(String q, String category) throws IOException {
        String kw = q == null ? "" : q.trim().toLowerCase();
        String c = category == null ? "" : category.trim();
        return knowledge.stream()
                .filter(k -> c.isEmpty() || k.category.equals(c))
                .filter(k -> kw.isEmpty()
                        || k.title.toLowerCase().contains(kw)
                        || k.content.toLowerCase().contains(kw))
                .sorted((a, b) -> Integer.compare(b.id, a.id))
                .collect(Collectors.toList());
    }

    public static Knowledge knowledge(int id) {
        for (Knowledge k : knowledge) if (k.id == id) return k;
        return null;
    }

    public static synchronized int saveKnowledge(int id, String title, String category, String content, String author)
            throws IOException {
        Knowledge k;
        if (id > 0 && (k = knowledge(id)) != null) {
            k.title = title; k.category = category; k.content = content; k.updated = now();
        } else {
            k = new Knowledge();
            k.id = kSeq++;
            k.title = title; k.category = category; k.content = content;
            k.author = author; k.updated = now();
            knowledge.add(k);
        }
        save();
        return k.id;
    }

    public static synchronized void deleteKnowledge(int id) throws IOException {
        knowledge.removeIf(k -> k.id == id);
        save();
    }

    public static synchronized int createSession(int userId, String title) throws IOException {
        ChatSession s = new ChatSession();
        s.id = sSeq++; s.userId = userId;
        s.title = title.length() > 24 ? title.substring(0, 24) + "…" : title;
        s.createdAt = now();
        sessions.add(s);
        save();
        return s.id;
    }

    public static synchronized void addMessage(int sessionId, String role, String content, String refs)
            throws IOException {
        Message m = new Message();
        m.id = mSeq++; m.sessionId = sessionId; m.role = role;
        m.content = content; m.refs = refs == null ? "" : refs; m.createdAt = now();
        messages.add(m);
        save();
    }

    public static synchronized void deleteSession(int id) throws IOException {
        sessions.removeIf(s -> s.id == id);
        messages.removeIf(m -> m.sessionId == id);
        save();
    }

    public static List<ChatSession> sessions(int userId) {
        return sessions.stream()
                .filter(s -> s.userId == userId)
                .sorted((a, b) -> Integer.compare(b.id, a.id))
                .collect(Collectors.toList());
    }

    public static List<Message> messages(int sessionId) {
        return messages.stream().filter(m -> m.sessionId == sessionId)
                .sorted(Comparator.comparingInt(m -> m.id)).collect(Collectors.toList());
    }

    public static int countMessages(int sessionId) {
        return (int) messages.stream().filter(m -> m.sessionId == sessionId).count();
    }

    public static int countSessions(int userId) {
        return (int) sessions.stream().filter(s -> s.userId == userId).count();
    }

    public static int countKnowledge() {
        return knowledge.size();
    }

    public static int countAllMessages() {
        return messages.size();
    }

    /* ---------------- JSON ---------------- */

    public static String json(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    public static String knowledgeJson(List<Knowledge> rows) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < rows.size(); i++) {
            Knowledge k = rows.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"id\":").append(k.id)
              .append(",\"title\":").append(json(k.title))
              .append(",\"category\":").append(json(k.category))
              .append(",\"content\":").append(json(k.content))
              .append(",\"author\":").append(json(k.author))
              .append(",\"updated\":").append(json(k.updated))
              .append('}');
        }
        return sb.append(']').toString();
    }

    public static String sessionsJson(List<ChatSession> rows) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < rows.size(); i++) {
            ChatSession s = rows.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"id\":").append(s.id)
              .append(",\"title\":").append(json(s.title))
              .append(",\"createdAt\":").append(json(s.createdAt))
              .append(",\"count\":").append(countMessages(s.id))
              .append('}');
        }
        return sb.append(']').toString();
    }

    public static String messagesJson(List<Message> rows) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < rows.size(); i++) {
            Message m = rows.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"id\":").append(m.id)
              .append(",\"role\":").append(json(m.role))
              .append(",\"content\":").append(json(m.content))
              .append(",\"refs\":").append(json(m.refs))
              .append(",\"createdAt\":").append(json(m.createdAt))
              .append('}');
        }
        return sb.append(']').toString();
    }

    /* ---------------- 初始数据 ---------------- */

    static void seed() {
        User admin = new User();
        admin.id = 1; admin.username = "admin"; admin.password = "123456";
        admin.realName = "李睿涵"; admin.role = 2;
        User stu = new User();
        stu.id = 2; stu.username = "student"; stu.password = "123456";
        stu.realName = "王小明"; stu.role = 0;
        users.add(admin); users.add(stu);

        add("Servlet 的请求转发与重定向", "Servlet",
                "请求转发使用 request.getRequestDispatcher(\"目标\").forward(request, response)，整个过程只有一次请求，"
                + "浏览器地址栏不变，request 域中的数据可以共享，目标地址只能是本站点内部资源。\n"
                + "重定向使用 response.sendRedirect(\"目标\")，服务器返回 302 状态码和 Location 响应头，"
                + "由浏览器重新发起一次请求，地址栏会改变，request 域数据失效，需要借助 session 传递数据，目标地址可以是任意 URL。\n"
                + "实际开发中，登录成功后跳转通常使用重定向，避免用户刷新页面造成表单重复提交；查询后展示数据通常使用请求转发。");
        add("JDBC 访问数据库的五个步骤", "JDBC",
                "1. 加载驱动：Class.forName(\"com.mysql.cj.jdbc.Driver\")；\n"
                + "2. 获取连接：DriverManager.getConnection(url, user, password)，URL 中建议带上 "
                + "useUnicode=true&characterEncoding=utf-8；\n"
                + "3. 创建 PreparedStatement：conn.prepareStatement(sql)，用 ? 占位；\n"
                + "4. 执行并处理结果集：executeQuery 返回 ResultSet，用 next() 遍历；\n"
                + "5. 释放资源：按 ResultSet、Statement、Connection 的顺序关闭，推荐使用 try-with-resources。");
        add("PreparedStatement 与 SQL 注入", "JDBC",
                "PreparedStatement 会把 SQL 语句预编译，参数通过 setString、setInt 等方法单独传入，"
                + "数据库不会把参数当成 SQL 代码执行，因此可以防止 SQL 注入。\n"
                + "例如登录查询应写成 select * from student where user_name=? and password=?，"
                + "而不是用字符串拼接用户输入。拼接方式下输入 ' or '1'='1 即可绕过验证，属于典型的安全漏洞。");
        add("JSP 页面指令与九大内置对象", "JSP",
                "page 指令用于声明页面属性，常用写法：<%@ page language=\"java\" contentType=\"text/html; charset=UTF-8\" pageEncoding=\"UTF-8\" %>，"
                + "它决定了响应类型、字符集和源文件编码，是避免中文乱码的关键。\n"
                + "JSP 九大内置对象包括 request、response、session、application、out、page、pageContext、config、exception。"
                + "其中 request 代表一次请求，session 代表一次会话，application 代表整个 Web 应用。");
        add("Session 与 Cookie 的区别", "Servlet",
                "Cookie 保存在浏览器端，数据量小、不安全，可以设置过期时间；Session 保存在服务器端，"
                + "浏览器只保存一个会话 ID（JSESSIONID），通过 Cookie 或 URL 重写回传。\n"
                + "登录成功后通常把用户对象放入 session，例如 session.setAttribute(\"account\", user)，"
                + "后续页面通过 session.getAttribute(\"account\") 获取；用户退出时调用 session.invalidate() 销毁会话。");
        add("MVC 设计模式在 JavaWeb 中的落地", "MVC",
                "MVC 把系统分为三层：Model（JavaBean + DAO）负责数据与业务，View（JSP）负责展示，"
                + "Controller（Servlet）负责接收请求、调用业务并选择视图。\n"
                + "典型的请求流程是：浏览器提交表单 → Servlet 接收参数 → 调用 Service/DAO 访问数据库 → "
                + "把结果放入 request 或 session → 转发或重定向到 JSP → JSP 渲染输出。分层的价值在于职责单一，"
                + "修改页面不影响业务逻辑，修改数据库访问不影响页面。");
        add("数据库连接池的作用与配置", "JDBC",
                "每次请求都新建数据库连接开销很大，连接池在应用启动时预先创建一批连接并重复使用，"
                + "可以显著降低响应时间、限制最大并发连接数，避免数据库被打满。\n"
                + "常见实现有 Druid、HikariCP、C3P0。核心参数包括初始连接数 initialSize、最大连接数 maxActive、"
                + "获取连接超时 maxWait。使用后必须及时归还连接，否则会造成连接泄漏。");
        add("中文乱码的五个排查环节", "JavaWeb",
                "中文乱码通常出现在五个环节：\n"
                + "1. JSP 源文件编码：pageEncoding 要与文件实际编码一致；\n"
                + "2. 请求编码：POST 请求先 setCharacterEncoding(\"UTF-8\") 再 getParameter；\n"
                + "3. 响应编码：response.setContentType(\"text/html;charset=UTF-8\")；\n"
                + "4. 数据库连接：URL 中加 useUnicode=true&characterEncoding=utf-8；\n"
                + "5. 建库建表：字符集使用 utf8mb4。五处统一后即可彻底解决乱码。");
        add("Filter 过滤器与统一编码", "Servlet",
                "Filter 可以在请求到达 Servlet 之前、响应返回浏览器之前做统一处理，常用于编码设置、登录校验、日志记录。\n"
                + "实现方式是编写类实现 javax.servlet.Filter 接口，在 doFilter 中处理逻辑后调用 chain.doFilter(request, response) 放行，"
                + "并在 web.xml 或用 @WebFilter 注解配置拦截路径。一个 EncodingFilter 就能解决全站编码问题。");
        add("大模型 RAG 检索增强生成原理", "AI",
                "RAG（Retrieval-Augmented Generation）把知识库检索与大模型生成结合起来：先把文档切成片段并向量化存入向量库，"
                + "用户提问时把问题同样向量化，计算余弦相似度取出最相关的 Top-K 片段，再把这些片段和问题一起拼成 Prompt 交给大模型，"
                + "让模型基于给定资料作答并标注出处。\n"
                + "相比直接提问，RAG 可以显著降低幻觉、让答案可溯源，并且知识更新只需更新知识库，不必重新训练模型。");
        kSeq = knowledge.size() + 1;
    }

    static void add(String title, String category, String content) {
        Knowledge k = new Knowledge();
        k.id = kSeq++;
        k.title = title;
        k.category = category;
        k.content = content;
        k.author = "李睿涵";
        k.updated = now();
        knowledge.add(k);
    }
}
