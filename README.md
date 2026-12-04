# 智学伴 SmartLearn · 基于大模型与 RAG 的课程知识库智能问答系统

> 互联网应用开发技术 · 课程项目　|　JavaWeb MVC 分层 + 检索增强生成（RAG）+ SSE 流式输出

## 在线访问

🌐 **https://advantage-excitement-fastest-specialized.trycloudflare.com**

| 账号 | 密码 | 角色 |
|---|---|---|
| admin | 123456 | 管理员 |
| student | 123456 | 学生 |

> 该地址通过 Cloudflare Tunnel 映射到本机运行的 Java 服务。免费临时隧道（trycloudflare）没有可用性保证，Cloudflare 可能回收域名或隧道重启后地址会变化；如果打不开，请查看最新地址或联系作者重新生成。

![登录页](shots/user-01-login.png)

![工作台](shots/user-02-dashboard.png)

![智能问答](shots/user-05-ask.png)

## 一、功能

| 模块 | 功能 |
|---|---|
| 登录与鉴权 | 账号密码登录、Cookie + 服务端 Session、未登录跳转登录页、退出登录 |
| 知识库管理 | 知识条目**增、删、改、查**，按标题/正文搜索，按分类筛选，保存后自动切片并向量化 |
| 智能问答 | 问题向量化 → 余弦相似度检索 Top-K 片段 → 组织回答 → **SSE 流式逐字输出** → 标注引用出处 |
| 会话历史 | 自动保存问答记录，按会话查看 |
| 中文处理 | 全链路 UTF-8，中文标题、正文、问答内容均正常显示 |

## 二、本地运行

```powershell
cd smartlearn
javac -encoding UTF-8 -d classes src\chapter9\*.java
java -cp classes -Dport=8099 chapter9.App
```

浏览器打开 http://127.0.0.1:8099/login 。也可以直接双击 `run.ps1`。

## 三、代码结构（MVC 分层）

```
smartlearn/
├── src/chapter9/
│   ├── App.java        控制器：HTTP 路由、会话、SSE 流式输出（对应 Servlet）
│   ├── Pages.java      视图：生成各页面 HTML（对应 JSP）
│   ├── Store.java      模型：用户 / 知识 / 会话 / 消息的持久化与业务方法（对应 DAO）
│   ├── Rag.java        RAG：切片、向量化、余弦相似度检索、答案组织
│   └── RagTest.java    检索效果自测（可选）
├── web/
│   ├── app.css         界面样式
│   └── app.js          前端交互（表格、弹窗、EventSource 流式接收）
├── data/               运行后自动生成的数据文件（TSV）
├── shots/              界面截图
└── run.ps1             一键启动脚本
```

> 说明：演示环境没有 Tomcat / MySQL 服务，因此用 JDK 自带的 `HttpServer`
> 替代 Servlet 容器、用 TSV 文件替代数据库，**分层与业务逻辑与课程要求完全一致**。
> 迁移到真实环境时：`App.java` 的每个路由改写为 `HttpServlet`，`Store.java` 的方法改为
> JDBC 实现即可，其余代码不用动。

## 四、RAG 实现要点

1. **切片**：知识正文按段落切成约 300 字的片段；
2. **向量化**：英文按单词、中文按二元/三元字组做哈希，映射到 4096 维稀疏向量并归一化；
3. **检索**：问题同样向量化，与每个片段计算余弦相似度，同一文档取最高分片段，返回 Top-3；
4. **生成**：把命中片段组织成带出处的回答（未命中则明确提示"知识库暂未收录"）；
5. **流式输出**：回答按 4 个字符一段，通过 SSE 推给前端，前端用 `EventSource` 逐字渲染。

若配置了大模型 API Key，只需把 `Rag.compose()` 换成调用模型的实现，检索与流式输出的链路无需改动。
