package com.project.harnessagent.parse.postprocess;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 后处理结束后统一页内顺序：
 * 先按 block_order，再按 bbox 的 top/left，最后重写为 1..N。
 * 这样兜底插入的 image block 不会因为 order=0 跑到页首或页尾。
 */
public final class BlockOrderNormalizer {

    private BlockOrderNormalizer() {
    }

    public static void normalize(ObjectNode page) {
        JsonNode pruned = page.get("prunedResult");
        if (!(pruned instanceof ObjectNode prunedObject)) {
            return;
        }
        JsonNode list = prunedObject.get("parsing_res_list");
        if (!(list instanceof ArrayNode blocks) || blocks.isEmpty()) {
            return;
        }

        List<JsonNode> sorted = new ArrayList<>(blocks.size());
        for (JsonNode block : blocks) {
            sorted.add(block);
        }
        sorted.sort(Comparator
                .comparingInt(BlockOrderNormalizer::order)
                .thenComparingInt(BlockOrderNormalizer::top)
                .thenComparingInt(BlockOrderNormalizer::left));

        blocks.removeAll();
        for (int i = 0; i < sorted.size(); i++) {
            JsonNode block = sorted.get(i);
            if (block instanceof ObjectNode object) {
                object.put("block_order", i + 1);
            }
            blocks.add(block);
        }
    }

    private static int order(JsonNode block) {
        JsonNode order = block.get("block_order");
        return order == null || !order.isNumber() ? Integer.MAX_VALUE : order.asInt();
    }

    private static int top(JsonNode block) {
        int[] bbox = bbox(block);
        return bbox == null ? Integer.MAX_VALUE : bbox[1];
    }

    private static int left(JsonNode block) {
        int[] bbox = bbox(block);
        return bbox == null ? Integer.MAX_VALUE : bbox[0];
    }

    private static int[] bbox(JsonNode block) {
        JsonNode node = block.get("block_bbox");
        if (node == null || !node.isArray() || node.size() < 4) {
            return null;
        }
        int[] box = new int[4];
        for (int i = 0; i < 4; i++) {
            box[i] = (int) Math.round(node.get(i).asDouble());
        }
        return box;
    }
}
