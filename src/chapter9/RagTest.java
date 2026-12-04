package chapter9;

import java.util.*;

public class RagTest {
    public static void main(String[] a) throws Exception {
        Store.init();
        String[] qs = {
            "forward 和 sendRedirect 有什么区别？",
            "JDBC 连接数据库的步骤是什么",
            "怎么防止 SQL 注入",
            "中文乱码怎么解决",
            "MVC 是什么",
            "连接池有什么用",
            "今天天气怎么样"
        };
        for (String q : qs) {
            List<Rag.Hit> hits = Rag.search(q, 3);
            System.out.println("Q: " + q);
            for (Rag.Hit h : hits) System.out.printf("   %.3f  %s%n", h.score, h.doc.title);
        }
    }
}
