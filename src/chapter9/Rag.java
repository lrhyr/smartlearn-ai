package chapter9;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 检索增强生成（RAG）的本地实现：
 * 1) 把知识条目按段落切成 200~300 字的片段；
 * 2) 用「英文单词 + 中文字符二元/三元组」构造稀疏向量，计算余弦相似度；
 * 3) 取 Top-K 片段（同一文档只保留得分最高的一段），组织成带出处的回答。
 */
public class Rag {

    public static class Hit {
        public Store.Knowledge doc;
        public String text;
        public double score;

        Hit(Store.Knowledge doc, String text, double score) {
            this.doc = doc;
            this.text = text;
            this.score = score;
        }
    }

    static final int DIM = 4096;
    static final Pattern ASCII = Pattern.compile("[a-z0-9_]+");

    static void add(double[] v, String token, double weight) {
        v[Math.floorMod(token.hashCode(), DIM)] += weight;
    }

    public static double[] vector(String text) {
        double[] v = new double[DIM];
        String t = text.toLowerCase(Locale.ROOT);

        Matcher m = ASCII.matcher(t);
        while (m.find()) add(v, "w:" + m.group(), 2.6);

        StringBuilder cjk = new StringBuilder();
        for (char c : t.toCharArray()) {
            if (c >= 0x4e00 && c <= 0x9fff) cjk.append(c);
            else cjk.append(' ');
        }
        for (String seg : cjk.toString().split("\\s+")) {
            if (seg.isEmpty()) continue;
            for (int i = 0; i + 2 <= seg.length(); i++) {
                add(v, seg.substring(i, i + 2), 1.0);
            }
            for (int i = 0; i + 3 <= seg.length(); i++) {
                add(v, seg.substring(i, i + 3), 1.4);
            }
        }

        double norm = 0;
        for (double x : v) norm += x * x;
        norm = Math.sqrt(norm);
        if (norm > 0) for (int i = 0; i < DIM; i++) v[i] /= norm;
        return v;
    }

    public static double cosine(double[] a, double[] b) {
        double dot = 0;
        for (int i = 0; i < DIM; i++) dot += a[i] * b[i];
        return dot;
    }

    /** 按段落切分，每段约 200~300 字 */
    public static List<String> chunk(String content) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String para : content.split("\n")) {
            String p = para.trim();
            if (p.isEmpty()) continue;
            if (p.length() > 320) {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
                for (int i = 0; i < p.length(); i += 280) {
                    out.add(p.substring(i, Math.min(p.length(), i + 280)));
                }
                continue;
            }
            if (cur.length() + p.length() > 300 && cur.length() > 0) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            if (cur.length() > 0) cur.append('\n');
            cur.append(p);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    /** 检索与问题最相关的 Top-K 片段，同一文档只保留得分最高的一段 */
    public static List<Hit> search(String question, int topK) throws Exception {
        double[] qv = vector(question);
        Map<Integer, Hit> best = new HashMap<>();
        for (Store.Knowledge doc : Store.knowledge("", "")) {
            String boost = doc.title + "\n" + doc.title + "\n";
            for (String c : chunk(doc.content)) {
                double s = cosine(qv, vector(boost + c));
                Hit old = best.get(doc.id);
                if (old == null || s > old.score) best.put(doc.id, new Hit(doc, c, s));
            }
        }
        List<Hit> all = new ArrayList<>(best.values());
        all.sort((a, b) -> Double.compare(b.score, a.score));
        return all.subList(0, Math.min(topK, all.size()));
    }

    /** 没有大模型时，用检索结果组织一段可读的回答 */
    public static String compose(String question, List<Hit> hits) {
        Hit top = hits.get(0);
        StringBuilder sb = new StringBuilder();
        sb.append("根据知识库检索到的内容，关于「").append(question).append("」，可以这样理解：\n\n");
        sb.append(trim(top.text, 300));
        if (hits.size() > 1 && hits.get(1).score > 0.18) {
            Hit second = hits.get(1);
            sb.append("\n\n另外，《").append(second.doc.title).append("》中还提到：");
            sb.append(trim(second.text, 120));
        }
        sb.append("\n\n以上内容摘自课程知识库，点击下方引用可以回到条目原文核对。");
        return sb.toString();
    }

    static String trim(String text, int max) {
        String t = text.replace("\n", " ").trim();
        return t.length() <= max ? t : t.substring(0, max) + "……";
    }
}
