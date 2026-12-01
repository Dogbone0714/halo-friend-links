package io.github.dogbone0714.friendlinks.vo;

import java.util.List;

/**
 * 宇宙網絡圖資料。
 *
 * <p>節點種類：self（本站，宇宙中心）、friend（已收錄友站）、discovered（多位朋友共同連到、
 * 但還不是本站友站的網站）。</p>
 *
 * <p>連線種類：mutual（雙向互連）、oneway（只有單方連向另一方）、unknown（尚未檢查）。</p>
 */
public record GraphVo(Node self, List<Node> nodes, List<Edge> edges, Stats stats) {

    public record Node(String id, String label, String url, String host, String logo,
                       String kind, String backlink, String group, int degree) {
    }

    public record Edge(String source, String target, String kind) {
    }

    public record Stats(int friends, int mutual, int oneWay, int unknown, int unreachable,
                        int friendToFriend, int discovered) {
    }
}
