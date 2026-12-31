package com.nandhatech.nexusobe.diagram;

import com.nandhatech.nexusobe.config.DiagramProperties;
import com.nandhatech.nexusobe.diagram.DiagramModels.*;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.SlotContent;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.SubpartItem;
import com.nandhatech.nexusobe.dto.figure.FigureDtos.FactValueItem;
import com.nandhatech.nexusobe.service.ExamSlotValidatorService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Pure-Java Binary Search Tree / Binary Tree generator, tidy in-order layout,
 * exact traversal/height/search/insert solver, and question generator. No AI call required.
 */
@Component
public class TreeDiagramGenerator implements DiagramGenerator {

    private final DiagramProperties props;
    private final ExamSlotValidatorService validatorService;

    @Autowired
    public TreeDiagramGenerator(@Autowired(required = false) DiagramProperties props,
                                @Autowired(required = false) ExamSlotValidatorService validatorService) {
        this.props = props != null ? props : new DiagramProperties();
        this.validatorService = validatorService;
    }

    @Override
    public DiagramType type() {
        return DiagramType.TREE;
    }

    @Override
    public DiagramSpec buildSpec(DiagramRequest req) {
        long baseSeed = (req != null && req.seed != null) ? req.seed : System.currentTimeMillis();
        String kind = resolveTreeKind(req);
        int count = resolveCountByDifficulty(req != null ? req.difficulty : null, baseSeed);

        TreeSpec chosen = null;
        for (int attempt = 0; attempt < 30; attempt++) {
            Random rng = new Random(baseSeed + attempt * 31L);
            List<Integer> keys = pickDistinctKeys(count, rng);
            TreeNodeData root = "BST".equals(kind) ? buildBst(keys) : buildBinaryTree(keys);
            int h = computeHeightEdges(root);
            if ("BST".equals(kind) && h > 4 && attempt < 20) {
                continue; // Keep tree compact & visually balanced on A4 width
            }
            TreeSpec ts = new TreeSpec();
            ts.kind = kind;
            ts.keys = keys;
            ts.root = root;
            ts.levelOrderArray = computeLevelOrder(root);

            String sig = "TREE|" + kind + "|" + keys.stream().map(String::valueOf).collect(Collectors.joining(","));
            if (req != null && req.avoidSignatures != null && req.avoidSignatures.contains(sig) && attempt < 25) {
                continue;
            }
            chosen = ts;
            break;
        }

        if (chosen == null) {
            List<Integer> keys = pickDistinctKeys(count, new Random(baseSeed + 999L));
            chosen = new TreeSpec();
            chosen.kind = kind;
            chosen.keys = keys;
            chosen.root = "BST".equals(kind) ? buildBst(keys) : buildBinaryTree(keys);
            chosen.levelOrderArray = computeLevelOrder(chosen.root);
        }

        DiagramSpec spec = new DiagramSpec();
        spec.type = DiagramType.TREE;
        spec.templateId = chosen.kind;
        spec.title = "BST".equals(chosen.kind) ? "Binary Search Tree" : "Binary Tree";
        spec.difficulty = (req != null && req.difficulty != null) ? req.difficulty : 2;
        spec.seed = baseSeed;
        spec.fromBuiltInLibrary = true;
        spec.treeSpec = chosen;
        spec.signature = "TREE|" + chosen.kind + "|" + chosen.keys.stream().map(String::valueOf).collect(Collectors.joining(","));
        spec.suggestedAsks = "BST".equals(chosen.kind)
                ? List.of("TRAVERSALS", "HEIGHT_AND_LEAVES", "SEARCH_PATH", "INSERT_KEY", "DELETE_KEY")
                : List.of("TRAVERSALS", "HEIGHT_AND_LEAVES");
        return spec;
    }

    private String resolveTreeKind(DiagramRequest req) {
        if (req != null && req.templateId != null) {
            if ("BINARY_TREE".equalsIgnoreCase(req.templateId) || "BT".equalsIgnoreCase(req.templateId)) return "BINARY_TREE";
            if ("BST".equalsIgnoreCase(req.templateId)) return "BST";
        }
        if (req != null && req.topicHint != null && req.topicHint.toLowerCase(Locale.ROOT).contains("binary tree")
                && !req.topicHint.toLowerCase(Locale.ROOT).contains("search")) {
            return "BINARY_TREE";
        }
        return "BST";
    }

    private int resolveCountByDifficulty(Integer difficulty, long seed) {
        if (difficulty != null) {
            return switch (difficulty) {
                case 1 -> 7;
                case 3 -> 9;
                default -> 8;
            };
        }
        return 7 + (int) Math.floorMod(seed, 3); // 7..9
    }

    private List<Integer> pickDistinctKeys(int count, Random rng) {
        Set<Integer> seen = new LinkedHashSet<>();
        while (seen.size() < count) {
            seen.add(1 + rng.nextInt(99));
        }
        return new ArrayList<>(seen);
    }

    private TreeNodeData buildBst(List<Integer> keys) {
        TreeNodeData root = null;
        for (int k : keys) {
            root = insertBst(root, k);
        }
        return root;
    }

    private TreeNodeData insertBst(TreeNodeData node, int key) {
        if (node == null) {
            TreeNodeData n = new TreeNodeData();
            n.key = key;
            return n;
        }
        if (key < node.key) node.left = insertBst(node.left, key);
        else if (key > node.key) node.right = insertBst(node.right, key);
        return node;
    }

    private TreeNodeData buildBinaryTree(List<Integer> keys) {
        if (keys.isEmpty()) return null;
        List<TreeNodeData> nodes = new ArrayList<>();
        for (int k : keys) {
            TreeNodeData n = new TreeNodeData();
            n.key = k;
            nodes.add(n);
        }
        for (int i = 0; i < nodes.size(); i++) {
            int l = 2 * i + 1;
            int r = 2 * i + 2;
            if (l < nodes.size()) nodes.get(i).left = nodes.get(l);
            if (r < nodes.size()) nodes.get(i).right = nodes.get(r);
        }
        return nodes.get(0);
    }

    // ── Tidy In-Order Layout ─────────────────────────────────────────────────

    @Override
    public DiagramLayout buildLayout(DiagramSpec spec) {
        TreeNodeData root = spec.treeSpec.root;
        Map<TreeNodeData, Integer> inOrderX = new IdentityHashMap<>();
        Map<TreeNodeData, Integer> depthY = new IdentityHashMap<>();
        int[] rank = {0};
        assignInOrderAndDepth(root, 0, inOrderX, depthY, rank);

        int maxRank = Math.max(1, rank[0] - 1);
        int maxDepth = depthY.values().stream().mapToInt(Integer::intValue).max().orElse(0);

        double diam = 38.0;
        double xStep = Math.min(72.0, Math.max(46.0, (props.getCanvasMaxWidth() - 120.0) / Math.max(1, maxRank)));
        double yStep = Math.min(78.0, Math.max(58.0, (props.getCanvasMaxHeight() - 96.0) / Math.max(1, maxDepth)));
        int margin = props.getCanvasMargin();

        DiagramLayout layout = new DiagramLayout();
        Map<TreeNodeData, LayoutNode> placed = new IdentityHashMap<>();
        placeTreeNodes(root, inOrderX, depthY, margin + 16.0, margin + 12.0, xStep, yStep, diam, layout, placed);

        int[] eSeq = {0};
        addTreeEdges(root, placed, layout, eSeq);

        double maxX = layout.nodes.stream().mapToDouble(n -> n.x + n.width).max().orElse(400.0);
        double maxY = layout.nodes.stream().mapToDouble(n -> n.y + n.height).max().orElse(260.0);
        double rawW = maxX + margin + 16.0;
        double rawH = maxY + margin + 12.0;

        double scale = Math.min(1.0, Math.min(
                (props.getCanvasMaxWidth() - 2.0 * margin) / Math.max(1.0, rawW - 2.0 * margin),
                (props.getCanvasMaxHeight() - 2.0 * margin) / Math.max(1.0, rawH - 2.0 * margin)
        ));
        for (LayoutNode n : layout.nodes) {
            n.x = margin + (n.x - margin) * scale;
            n.y = margin + (n.y - margin) * scale;
            n.width *= scale;
            n.height *= scale;
        }
        for (LayoutEdge e : layout.edges) {
            for (Pt p : e.points) {
                p.x = margin + (p.x - margin) * scale;
                p.y = margin + (p.y - margin) * scale;
            }
        }
        layout.canvasWidth = Math.min(props.getCanvasMaxWidth(), Math.max(360.0, (rawW - 2.0 * margin) * scale + 2.0 * margin));
        layout.canvasHeight = Math.min(props.getCanvasMaxHeight(), Math.max(240.0, (rawH - 2.0 * margin) * scale + 2.0 * margin));
        return layout;
    }

    private void assignInOrderAndDepth(TreeNodeData n,
                                       int depth,
                                       Map<TreeNodeData, Integer> inOrderX,
                                       Map<TreeNodeData, Integer> depthY,
                                       int[] rank) {
        if (n == null) return;
        assignInOrderAndDepth(n.left, depth + 1, inOrderX, depthY, rank);
        inOrderX.put(n, rank[0]++);
        depthY.put(n, depth);
        assignInOrderAndDepth(n.right, depth + 1, inOrderX, depthY, rank);
    }

    private void placeTreeNodes(TreeNodeData n,
                                Map<TreeNodeData, Integer> inOrderX,
                                Map<TreeNodeData, Integer> depthY,
                                double ox,
                                double oy,
                                double xStep,
                                double yStep,
                                double diam,
                                DiagramLayout layout,
                                Map<TreeNodeData, LayoutNode> placed) {
        if (n == null) return;
        LayoutNode ln = new LayoutNode();
        ln.id = "tn_" + n.key;
        ln.kind = NodeKind.TREE_NODE;
        ln.x = ox + inOrderX.get(n) * xStep;
        ln.y = oy + depthY.get(n) * yStep;
        ln.width = diam;
        ln.height = diam;
        ln.label = String.valueOf(n.key);
        layout.nodes.add(ln);
        placed.put(n, ln);

        placeTreeNodes(n.left, inOrderX, depthY, ox, oy, xStep, yStep, diam, layout, placed);
        placeTreeNodes(n.right, inOrderX, depthY, ox, oy, xStep, yStep, diam, layout, placed);
    }

    private void addTreeEdges(TreeNodeData n, Map<TreeNodeData, LayoutNode> placed, DiagramLayout layout, int[] eSeq) {
        if (n == null) return;
        LayoutNode pNode = placed.get(n);
        for (TreeNodeData child : new TreeNodeData[]{n.left, n.right}) {
            if (child != null) {
                LayoutNode cNode = placed.get(child);
                LayoutEdge e = new LayoutEdge();
                e.id = "te_" + (++eSeq[0]);
                e.sourceId = pNode.id;
                e.targetId = cNode.id;
                e.arrow = false;
                e.styleHint = "tree";
                e.points.addAll(List.of(
                        new Pt(pNode.x + pNode.width / 2.0, pNode.y + pNode.height / 2.0),
                        new Pt(cNode.x + cNode.width / 2.0, cNode.y + cNode.height / 2.0)
                ));
                layout.edges.add(e);
                addTreeEdges(child, placed, layout, eSeq);
            }
        }
    }

    @Override
    public DiagramFacts buildFacts(DiagramSpec spec) {
        DiagramFacts facts = new DiagramFacts();
        TreeSpec ts = spec.treeSpec;
        if (ts == null) return facts;

        for (Integer k : ts.keys) {
            facts.labels.add(String.valueOf(k));
        }
        FactValueItem kindItem = new FactValueItem();
        kindItem.name = "Tree Type";
        kindItem.value = ts.kind;
        kindItem.unit = "nodes=" + ts.keys.size();
        facts.values.add(kindItem);

        if (ts.root != null) {
            FactValueItem rootItem = new FactValueItem();
            rootItem.name = "Root";
            rootItem.value = String.valueOf(ts.root.key);
            rootItem.unit = "";
            facts.values.add(rootItem);
        }

        facts.structure = ts.kind + " with " + ts.keys.size() + " keys; level-order sequence: "
                + ts.levelOrderArray.stream().map(String::valueOf).collect(Collectors.joining(", ")) + ".";
        return facts;
    }

    @Override
    public DiagramComputed computeAnswers(DiagramSpec spec) {
        DiagramComputed out = new DiagramComputed();
        TreeSpec ts = spec.treeSpec;
        if (ts == null || ts.root == null) return out;

        traverseInOrder(ts.root, out.inorder);
        traversePreOrder(ts.root, out.preorder);
        traversePostOrder(ts.root, out.postorder);
        out.levelOrder = computeLevelOrder(ts.root);
        out.height = computeHeightEdges(ts.root);
        out.leafCount = countLeaves(ts.root);

        // Search key (a leaf or lower node so path has multiple hops)
        Integer leafKey = findDeepestNodeKey(ts.root);
        out.searchKey = leafKey != null ? leafKey : ts.root.key;
        if ("BST".equals(ts.kind)) {
            TreeNodeData cur = ts.root;
            while (cur != null) {
                out.searchPath.add(cur.key);
                if (cur.key == out.searchKey) break;
                cur = out.searchKey < cur.key ? cur.left : cur.right;
            }
            int newKey = pickFreshKey(ts.keys, spec.seed);
            out.insertKey = newKey;
            out.insertDescription = describeBstInsert(ts.root, newKey);
            out.deleteKey = ts.root.key;
            out.deleteDescription = "Replace root " + ts.root.key + " with its in-order successor (minimum key in right subtree) or predecessor.";
        }

        out.answerKeySummary.put("inorder", out.inorder);
        out.answerKeySummary.put("preorder", out.preorder);
        out.answerKeySummary.put("postorder", out.postorder);
        out.answerKeySummary.put("height", out.height);
        out.answerKeySummary.put("leafCount", out.leafCount);
        return out;
    }

    @Override
    public SlotQuestionDraft buildQuestionDraft(DiagramSpec spec, DiagramComputed computed, DiagramRequest req) {
        SlotQuestionDraft draft = new SlotQuestionDraft();
        SlotContent sc = new SlotContent();
        String figRef = "Fig. " + (req != null && req.figureNumber > 0 ? req.figureNumber : 1);
        String kLevel = (req != null && req.bloomLevel != null && !req.bloomLevel.isBlank())
                ? req.bloomLevel.trim().toUpperCase(Locale.ROOT) : "K3";
        int totalMarks = (req != null && req.marks > 0) ? req.marks : 13;
        List<Integer> subMarks = (req != null && req.subMarks != null) ? req.subMarks : Collections.emptyList();
        boolean isBst = "BST".equalsIgnoreCase(spec.treeSpec.kind);
        String treeNoun = isBst ? "binary search tree" : "binary tree";

        if ("K1".equals(kLevel) || "K2".equals(kLevel)) {
            String verb = "K1".equals(kLevel) ? "List" : "Outline";
            sc.stem = verb + " the leaf nodes and determine the height of the " + treeNoun + " shown in " + figRef + ".";
            draft.answerText = "Height (edges) = " + computed.height + "; Leaf count = " + computed.leafCount + ".";
            draft.answerScheme.add(new AnswerSchemeEntry("Height = " + computed.height + ", Leaf count = " + computed.leafCount, totalMarks));
        } else if (subMarks.size() >= 2 || totalMarks >= 13) {
            List<Integer> splits = (subMarks.size() >= 2 && subMarks.stream().mapToInt(Integer::intValue).sum() == totalMarks)
                    ? subMarks
                    : List.of(totalMarks / 2, totalMarks - (totalMarks / 2));
            sc.stem = "";
            SubpartItem s1 = new SubpartItem();
            s1.marks = splits.get(0);
            s1.text = pickVerb(kLevel, "Compute") + " the in-order, pre-order, and post-order traversals of the " + treeNoun + " shown in " + figRef + ".";
            SubpartItem s2 = new SubpartItem();
            s2.marks = splits.get(1);
            if (isBst && computed.insertKey != null) {
                s2.text = pickVerb(kLevel, "Trace") + " searching for key " + computed.searchKey + " and inserting key " + computed.insertKey + " into the tree in " + figRef + ".";
            } else {
                s2.text = pickVerb(kLevel, "Find") + " the height, leaf count, and level-order traversal of the tree shown in " + figRef + ".";
            }
            sc.subparts.add(s1);
            sc.subparts.add(s2);

            draft.answerText = "(i) In-order: " + computed.inorder + "; Pre-order: " + computed.preorder + "; Post-order: " + computed.postorder + ". "
                    + (isBst && computed.insertKey != null
                        ? "(ii) Search " + computed.searchKey + " path: " + computed.searchPath + "; Insert " + computed.insertKey + ": " + computed.insertDescription
                        : "(ii) Height: " + computed.height + "; Leaves: " + computed.leafCount + "; Level-order: " + computed.levelOrder);
            draft.answerScheme.add(new AnswerSchemeEntry("In-order, Pre-order, and Post-order traversals", s1.marks));
            draft.answerScheme.add(new AnswerSchemeEntry(isBst ? "Search path and BST insertion" : "Tree height, leaves, and level-order", s2.marks));
        } else {
            sc.stem = pickVerb(kLevel, "Determine") + " the in-order and post-order traversals of the " + treeNoun + " shown in " + figRef + ".";
            draft.answerText = "In-order: " + computed.inorder + "; Post-order: " + computed.postorder + ".";
            int half = Math.max(1, totalMarks / 2);
            draft.answerScheme.add(new AnswerSchemeEntry("In-order traversal: " + computed.inorder, half));
            draft.answerScheme.add(new AnswerSchemeEntry("Post-order traversal: " + computed.postorder, totalMarks - half));
        }

        draft.content = sc;
        return draft;
    }

    private String pickVerb(String kLevel, String preferred) {
        if (validatorService == null) return preferred;
        List<String> permitted = validatorService.getPermittedVerbs(kLevel);
        if (permitted.contains(preferred.toLowerCase(Locale.ROOT))) return preferred;
        return permitted.isEmpty() ? preferred : Character.toUpperCase(permitted.get(0).charAt(0)) + permitted.get(0).substring(1);
    }

    private void traverseInOrder(TreeNodeData n, List<Integer> out) {
        if (n == null) return;
        traverseInOrder(n.left, out);
        out.add(n.key);
        traverseInOrder(n.right, out);
    }

    private void traversePreOrder(TreeNodeData n, List<Integer> out) {
        if (n == null) return;
        out.add(n.key);
        traversePreOrder(n.left, out);
        traversePreOrder(n.right, out);
    }

    private void traversePostOrder(TreeNodeData n, List<Integer> out) {
        if (n == null) return;
        traversePostOrder(n.left, out);
        traversePostOrder(n.right, out);
        out.add(n.key);
    }

    private List<Integer> computeLevelOrder(TreeNodeData root) {
        List<Integer> out = new ArrayList<>();
        if (root == null) return out;
        Deque<TreeNodeData> q = new ArrayDeque<>();
        q.add(root);
        while (!q.isEmpty()) {
            TreeNodeData cur = q.poll();
            out.add(cur.key);
            if (cur.left != null) q.add(cur.left);
            if (cur.right != null) q.add(cur.right);
        }
        return out;
    }

    private int computeHeightEdges(TreeNodeData n) {
        if (n == null) return -1;
        if (n.left == null && n.right == null) return 0;
        return 1 + Math.max(computeHeightEdges(n.left), computeHeightEdges(n.right));
    }

    private int countLeaves(TreeNodeData n) {
        if (n == null) return 0;
        if (n.left == null && n.right == null) return 1;
        return countLeaves(n.left) + countLeaves(n.right);
    }

    private Integer findDeepestNodeKey(TreeNodeData root) {
        List<Integer> lo = computeLevelOrder(root);
        return lo.isEmpty() ? null : lo.get(lo.size() - 1);
    }

    private int pickFreshKey(List<Integer> existing, long seed) {
        Set<Integer> used = new HashSet<>(existing);
        int base = (int) Math.floorMod(seed, 89) + 10;
        for (int i = 0; i < 99; i++) {
            int k = ((base + i) % 98) + 1;
            if (!used.contains(k)) return k;
        }
        return 99;
    }

    private String describeBstInsert(TreeNodeData root, int newKey) {
        TreeNodeData cur = root;
        while (cur != null) {
            if (newKey < cur.key) {
                if (cur.left == null) return "Insert " + newKey + " as left child of " + cur.key + ".";
                cur = cur.left;
            } else {
                if (cur.right == null) return "Insert " + newKey + " as right child of " + cur.key + ".";
                cur = cur.right;
            }
        }
        return "Insert " + newKey + " as root.";
    }
}
