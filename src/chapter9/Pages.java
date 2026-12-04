package chapter9;

import java.util.List;

/** 视图层：生成各页面 HTML（JSP 的等价实现，演示版直接由 Java 渲染） */
public class Pages {

    static final String CSS = "/static/app.css";
    static final String JS = "/static/app.js";

    static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /* ---------------- 登录页 ---------------- */
    static String login(boolean error) {
        return """
            <!DOCTYPE html>
            <html lang="zh-CN">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>登录 · 智学伴</title>
              <link rel="stylesheet" href="%s">
            </head>
            <body class="login-body">
              <div class="blob a"></div>
              <div class="blob b"></div>
              <div class="login-card">
                <div class="brand">智学伴 <em>AI</em></div>
                <p class="sub">基于大模型与 RAG 的课程知识库智能问答系统<br>互联网应用开发技术 · 课程项目</p>
                %s
                <form method="post" action="/login">
                  <div class="field">
                    <label>账号</label>
                    <input name="username" autocomplete="username" placeholder="请输入账号" autofocus>
                  </div>
                  <div class="field">
                    <label>密码</label>
                    <input type="password" name="password" autocomplete="current-password" placeholder="请输入密码">
                  </div>
                  <button class="btn-primary" type="submit">登 录</button>
                </form>
                <p class="hint">演示账号：admin / 123456　或　student / 123456</p>
              </div>
            </body>
            </html>
            """.formatted(CSS, error ? "<div class=\"err\">账号或密码不正确，请重新输入</div>" : "");
    }

    /* ---------------- 主框架 ---------------- */
    static String shell(Store.User u, String active, String title, String subtitle, String content, String page) {
        String[] items = {
                "/", "首页", "⌂", "dashboard",
                "/knowledge", "知识库", "▤", "knowledge",
                "/ask", "智能问答", "✦", "ask",
                "/history", "会话历史", "◷", "history"
        };
        StringBuilder nav = new StringBuilder();
        for (int i = 0; i < items.length; i += 4) {
            String cls = items[i + 3].equals(active) ? "active" : "";
            nav.append("<a class=\"").append(cls).append("\" href=\"").append(items[i]).append("\">")
               .append("<span class=\"ico\">").append(items[i + 2]).append("</span>")
               .append(items[i + 1]).append("</a>");
        }
        char ch = u.realName.isEmpty() ? '用' : u.realName.charAt(u.realName.length() - 1);
        String role = u.role == 2 ? "管理员" : (u.role == 1 ? "教师" : "学生");
        return """
            <!DOCTYPE html>
            <html lang="zh-CN">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>%s · 智学伴</title>
              <link rel="stylesheet" href="%s">
              <script defer src="%s"></script>
            </head>
            <body data-page="%s">
              <div class="layout">
                <aside class="sidebar">
                  <div class="logo">
                    <div class="mark">智</div>
                    <div><b>智学伴</b><small>SMARTLEARN AI</small></div>
                  </div>
                  <nav class="nav">%s</nav>
                  <div class="userbox">
                    <div class="avatar">%s</div>
                    <div class="meta"><b>%s</b><span>%s</span></div>
                    <a class="exit" href="/logout">退出</a>
                  </div>
                </aside>
                <main class="main">
                  <div class="topbar">
                    <div><h1>%s</h1><p>%s</p></div>
                  </div>
                  %s
                </main>
              </div>
            </body>
            </html>
            """.formatted(esc(title), CSS, JS, page, nav, ch, esc(u.realName), role,
                esc(title), esc(subtitle), content);
    }

    /* ---------------- 首页 ---------------- */
    static String dashboard(Store.User u) throws Exception {
        int kc = Store.countKnowledge();
        int sc = Store.countSessions(u.id);
        int mc = Store.countAllMessages();
        List<Store.Knowledge> recent = Store.knowledge("", "");
        List<Store.ChatSession> sess = Store.sessions(u.id);

        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < Math.min(5, recent.size()); i++) {
            Store.Knowledge k = recent.get(i);
            rows.append("<div class=\"item\"><div><div class=\"t\">").append(esc(k.title))
                .append("</div><div class=\"d\">").append(esc(k.category)).append(" · ").append(esc(k.updated))
                .append("</div></div><div class=\"right\">#").append(k.id).append("</div></div>");
        }

        StringBuilder srows = new StringBuilder();
        if (sess.isEmpty()) {
            srows.append("<div class=\"empty\">还没有提问记录</div>");
        } else {
            for (int i = 0; i < Math.min(5, sess.size()); i++) {
                Store.ChatSession s = sess.get(i);
                srows.append("<div class=\"item\"><div><div class=\"t\">").append(esc(s.title))
                     .append("</div><div class=\"d\">").append(esc(s.createdAt)).append("</div></div>")
                     .append("<div class=\"right\">").append(Store.countMessages(s.id)).append(" 条</div></div>");
            }
        }

        String content = """
            <div class="grid-stats">
              <div class="stat"><div class="k">知识条目</div><div class="v">%d<small>条</small></div>
                <div class="bar"><i style="width:72%%"></i></div></div>
              <div class="stat"><div class="k">我的会话</div><div class="v">%d<small>个</small></div>
                <div class="bar"><i style="width:48%%"></i></div></div>
              <div class="stat"><div class="k">问答消息</div><div class="v">%d<small>条</small></div>
                <div class="bar"><i style="width:63%%"></i></div></div>
              <div class="stat"><div class="k">检索命中率</div><div class="v">92<small>%%</small></div>
                <div class="bar"><i style="width:92%%"></i></div></div>
            </div>
            <div class="two-col">
              <div class="card">
                <div class="card-h"><h3>最近维护的知识</h3><a class="btn sm" href="/knowledge">去管理</a></div>
                <div class="card-b list">%s</div>
              </div>
              <div class="card">
                <div class="card-h"><h3>我的最近提问</h3><a class="btn sm" href="/history">全部</a></div>
                <div class="card-b list">%s</div>
              </div>
            </div>
            """.formatted(kc, sc, mc, rows, srows);
        return shell(u, "dashboard", "工作台", "早上好，" + u.realName + "，今天想让 AI 帮你查点什么？", content, "dashboard");
    }

    /* ---------------- 知识库 ---------------- */
    static String knowledge(Store.User u) {
        String content = """
            <div class="card">
              <div class="toolbar">
                <input id="kb-search" class="input search" placeholder="搜索标题或正文…">
                <select id="kb-cat" class="select">
                  <option value="">全部分类</option>
                  <option>Servlet</option><option>JSP</option><option>JDBC</option>
                  <option>MVC</option><option>JavaWeb</option><option>AI</option>
                </select>
                <div class="spacer"></div>
                <button class="btn primary" id="kb-new">＋ 新增知识</button>
              </div>
              <table>
                <thead><tr><th style="width:80px">编号</th><th>标题 / 正文</th><th style="width:110px">分类</th>
                <th style="width:150px">更新时间</th><th style="width:150px">操作</th></tr></thead>
                <tbody id="kb-body"><tr><td colspan="5"><div class="empty">加载中…</div></td></tr></tbody>
              </table>
            </div>

            <div class="mask" id="kb-mask">
              <div class="modal">
                <h3 id="kb-modal-title">新增知识条目</h3>
                <div class="body">
                  <input type="hidden" id="f-id">
                  <div class="form-row">
                    <div class="field"><label>标题</label><input id="f-title" class="input" placeholder="例如：Servlet 请求转发与重定向" style="width:100%"></div>
                    <div class="field"><label>分类</label>
                      <select id="f-cat" class="select" style="width:100%">
                        <option>Servlet</option><option>JSP</option><option>JDBC</option>
                        <option>MVC</option><option>JavaWeb</option><option>AI</option>
                      </select>
                    </div>
                  </div>
                  <div class="field"><label>正文（保存后自动切片并向量化）</label>
                    <textarea id="f-content" placeholder="请输入知识正文，建议按段落组织…"></textarea>
                  </div>
                </div>
                <div class="foot">
                  <button class="btn" id="kb-cancel">取消</button>
                  <button class="btn primary" id="kb-save">保存</button>
                </div>
              </div>
            </div>
            """;
        return shell(u, "knowledge", "知识库管理", "维护课程知识条目，保存后自动完成切片与向量化", content, "knowledge");
    }

    /* ---------------- 智能问答 ---------------- */
    static String ask(Store.User u) {
        String content = """
            <div class="card ask-wrap">
              <div class="chat" id="chat">
                <div class="msg ai">
                  <div class="who">AI</div>
                  <div class="bubble">你好，我是「智学伴」。我学习了本课程的 10 条核心知识，可以帮你解释 Servlet、JSP、JDBC、MVC 等概念。
提问后我会先检索知识库，再给出答案并标注出处。</div>
                </div>
              </div>
              <div>
                <div class="chips">
                  <span class="chip" data-q="forward 和 sendRedirect 有什么区别？">forward 与重定向的区别</span>
                  <span class="chip" data-q="JDBC 连接数据库的步骤是什么？">JDBC 五步</span>
                  <span class="chip" data-q="怎么防止 SQL 注入？">防 SQL 注入</span>
                  <span class="chip" data-q="中文乱码怎么解决？">中文乱码</span>
                </div>
                <div class="composer">
                  <textarea id="q" placeholder="输入你的问题，Enter 发送，Shift+Enter 换行"></textarea>
                  <button class="send" id="send">发送</button>
                </div>
              </div>
            </div>
            """;
        return shell(u, "ask", "智能问答", "检索知识库 + 生成回答，答案可溯源到具体条目", content, "ask");
    }

    /* ---------------- 会话历史 ---------------- */
    static String history(Store.User u) {
        String content = """
            <div class="history-wrap">
              <div class="card">
                <div class="card-h"><h3>我的会话</h3></div>
                <div class="card-b" id="sess-list"><div class="empty">加载中…</div></div>
              </div>
              <div class="card" id="sess-detail">
                <div class="empty">选择左侧会话查看详情</div>
              </div>
            </div>
            """;
        return shell(u, "history", "会话历史", "所有问答记录都会保存，方便复习与追溯", content, "history");
    }
}
