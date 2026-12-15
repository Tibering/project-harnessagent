package com.project.harnessagent.parse.postprocess;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 把 PDF 原生图框合并进 V3 结果，只修正视觉块，不碰 OCR 文字/表格/公式。
 *
 * <p>规则：
 * - 一个 V3 chart/image 块里包含 >=2 个原生图框时，替换成多个 image 块
 * - 一个 V3 视觉块只对应 1 个原生图框时保留原样
 * - V3 完全没有视觉块时，把原生图框补成 image 块
 */
public final class FigureRegionMerger {

    private FigureRegionMerger() {
    }

    /** 返回新增/替换出来的图框数量。 */
    public static int merge(ObjectNode page, List<int[]> figures) {
        if (figures == null || figures.isEmpty()) {
            return 0;
        }
        JsonNode prunedNode = page.get("prunedResult");
        if (!(prunedNode instanceof ObjectNode pruned)) {
            return 0;
        }
        JsonNode list = pruned.get("parsing_res_list");
        if (!(list instanceof ArrayNode blocks)) {
            return 0;
        }

        List<Integer> remove = new ArrayList<>();
        List<PendingImage> add = new ArrayList<>();
        Set<Integer> used = new HashSet<>();

        for (int i = 0; i < blocks.size(); i++) {
            JsonNode block = blocks.get(i);
            String label = block.path("block_label").asText("");
            if (!"chart".equals(label) && !"image".equals(label) && !"figure".equals(label)) {
                continue;
            }
            int[] visual = bboxOf(block.path("block_bbox"));
            if (visual == null) {
                continue;
            }
            int parentOrder = block.path("block_order").asInt(Integer.MAX_VALUE);
            List<Integer> inside = new ArrayList<>();
            for (int f = 0; f < figures.size(); f++) {
                if (contains(visual, figures.get(f))) {
                    inside.add(f);
                }
            }
            if (inside.size() >= 2) {
                remove.add(i);
                for (int f : inside) {
                    add.add(new PendingImage(figures.get(f), parentOrder));
                    used.add(f);
                }
            }
        }

        for (int f = 0; f < figures.size(); f++) {
            if (!used.contains(f) && !insideAnyVisual(blocks, figures.get(f))) {
                add.add(new PendingImage(figures.get(f), Integer.MAX_VALUE));
            }
        }

        if (remove.isEmpty() && add.isEmpty()) {
            return 0;
        }
        for (int i = remove.size() - 1; i >= 0; i--) {
            blocks.remove((int) remove.get(i));
        }
        int seq = 0;
        for (PendingImage pending : add) {
            blocks.add(imageBlock(pending.box(), pending.order(), seq++));
        }
        return add.size();
    }

    private static boolean insideAnyVisual(ArrayNode blocks, int[] figure) {
        for (JsonNode block : blocks) {
            String label = block.path("block_label").asText("");
            if (!"chart".equals(label) && !"image".equals(label) && !"figure".equals(label)) {
                continue;
            }
            int[] visual = bboxOf(block.path("block_bbox"));
            if (visual != null && contains(visual, figure)) {
                return true;
            }
        }
        return false;
    }

    private static boolean contains(int[] outer, int[] inner) {
        double cx = (inner[0] + inner[2]) / 2.0;
        double cy = (inner[1] + inner[3]) / 2.0;
        return cx >= outer[0] && cx <= outer[2] && cy >= outer[1] && cy <= outer[3];
    }

    private static ObjectNode imageBlock(int[] box, int order, int seq) {
        ObjectNode block = JsonNodeFactory.instance.objectNode();
        block.put("block_label", "image");
        block.put("block_content", "图表区域 " + (seq + 1));
        block.put("block_id", -2000 - seq);
        block.put("block_order", order);
        ArrayNode bbox = block.putArray("block_bbox");
        for (int value : box) {
            bbox.add(value);
        }
        return block;
    }

    private static int[] bboxOf(JsonNode node) {
        if (node == null || !node.isArray() || node.size() < 4) {
            return null;
        }
        int[] box = new int[4];
        for (int i = 0; i < 4; i++) {
            box[i] = (int) Math.round(node.get(i).asDouble());
        }
        return box;
    }

    private record PendingImage(int[] box, int order) {
    }
}
