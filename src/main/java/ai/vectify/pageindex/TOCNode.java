package ai.vectify.pageindex;

import java.util.List;

public record TOCNode(String title, String nodeId, String summary, List<TOCNode> nodes) {

    public TOCNode {
        title = TextUtils.requireNonBlank(title, "title");
        nodeId = TextUtils.requireNonBlank(nodeId, "nodeId");
        summary = TextUtils.requireNonBlank(summary, "summary");
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
    }
}
